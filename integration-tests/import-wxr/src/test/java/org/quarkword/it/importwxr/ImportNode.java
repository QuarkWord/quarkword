package org.quarkword.it.importwxr;

import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/**
 * Another process of the packaged application under test, launched the way the first one was packaged: the runner jar
 * under {@code target} with the JVM flags of {@code quarkus.test.arg-line} ({@code -XX:TieredStopAtLevel=1} when it
 * is blank), or the native executable. It listens on a free port of localhost, shares the first process's Dev Services
 * database and Keycloak through the given properties, runs under the profile
 * {@code quarkus.test.integration-test-profile} names when it is set, reads the test database from
 * {@code QUARKWORD_TEST_DB}, and logs to {@code target/<name>.log}, whose first line is the command. {@link #start}
 * returns once its REST API answers. {@link #kill} ends it as a crash does, without letting it stop: on Linux the
 * process gets SIGKILL. {@link #close} stops it, as does a shutdown hook should the test JVM die first.
 */
final class ImportNode implements AutoCloseable {

    private static final Duration START_LIMIT = Duration.ofSeconds(120);

    private static final Duration STEP = Duration.ofMillis(500);

    private static final Duration STOP_LIMIT = Duration.ofSeconds(30);

    private static final int LOG_TAIL = 40;

    private static final Path TARGET = Path.of("target");

    private final Process process;

    private final int port;

    private final Path log;

    private final Thread hook;

    private ImportNode(Process process, int port, Path log) {
        this.process = process;
        this.port = port;
        this.log = log;
        this.hook = new Thread(process::destroyForcibly, "import-node-shutdown");
        Runtime.getRuntime().addShutdownHook(hook);
    }

    /** Starts a process named {@code name} (its log's name) with {@code properties} as system properties. */
    static ImportNode start(String name, Map<String, String> properties) throws IOException {
        Properties artifact = new Properties();
        try (InputStream in = Files.newInputStream(TARGET.resolve("quarkus-artifact.properties"))) {
            artifact.load(in);
        }
        String type = artifact.getProperty("type");
        String path = artifact.getProperty("path");
        int port = freePort();
        List<String> command = new ArrayList<>();
        if ("jar".equals(type)) {
            command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
            command.addAll(jvmFlags());
            command.addAll(systemProperties(port, properties));
            command.add("-jar");
            command.add(TARGET.resolve(path).toString());
        } else if ("native".equals(type)) {
            command.add(TARGET.resolve(path).toString());
            command.addAll(systemProperties(port, properties));
        } else {
            throw new IllegalStateException("cannot launch artifact type " + type);
        }
        Path log = TARGET.resolve(name + ".log");
        Files.writeString(log, "command: " + String.join(" ", command) + System.lineSeparator());
        ProcessBuilder builder = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()));
        String db = System.getenv("QUARKWORD_TEST_DB");
        builder.environment().put("QUARKWORD_TEST_DB", db == null ? "postgresql" : db);
        ImportNode node = new ImportNode(builder.start(), port, log);
        node.awaitReady();
        return node;
    }

    int port() {
        return port;
    }

    /** Ends the process at once, as a crash does: it runs no shutdown of its own. */
    void kill() throws InterruptedException {
        process.destroyForcibly();
        if (!process.waitFor(STOP_LIMIT.toSeconds(), TimeUnit.SECONDS)) {
            fail("the node did not end after it was killed\n" + logTail());
        }
        removeHook();
    }

    @Override
    public void close() {
        removeHook();
        if (!process.isAlive()) {
            return;
        }
        process.destroy();
        try {
            if (!process.waitFor(STOP_LIMIT.toSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }

    private void removeHook() {
        try {
            Runtime.getRuntime().removeShutdownHook(hook);
        } catch (IllegalStateException shuttingDown) {
            // the JVM is already shutting down: the hook runs by itself
        }
    }

    private static List<String> jvmFlags() {
        String argLine = System.getProperty("quarkus.test.arg-line");
        if (argLine == null || argLine.isBlank()) {
            return List.of("-XX:TieredStopAtLevel=1");
        }
        List<String> flags = new ArrayList<>();
        for (String flag : argLine.trim().split(" ")) {
            if (!flag.isEmpty()) {
                flags.add(flag);
            }
        }
        return flags;
    }

    private static List<String> systemProperties(int port, Map<String, String> properties) {
        List<String> arguments = new ArrayList<>();
        arguments.add("-Dquarkus.http.port=" + port);
        arguments.add("-Dquarkus.http.host=localhost");
        properties.forEach((key, value) -> arguments.add("-D" + key + "=" + value));
        String profile = System.getProperty("quarkus.test.integration-test-profile");
        if (profile != null && !profile.isBlank()) {
            arguments.add("-Dquarkus.profile=" + profile);
        }
        return arguments;
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private void awaitReady() throws IOException {
        Instant deadline = Instant.now().plus(START_LIMIT);
        while (Instant.now().isBefore(deadline)) {
            if (!process.isAlive()) {
                fail("the node exited with " + process.exitValue() + "\n" + logTail());
            }
            if (answers()) {
                return;
            }
            try {
                Thread.sleep(STEP.toMillis());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                close();
                throw new IllegalStateException("interrupted while the node started", interrupted);
            }
        }
        close();
        fail("the node did not answer within " + START_LIMIT.toSeconds() + " s\n" + logTail());
    }

    private boolean answers() {
        try {
            HttpURLConnection connection = (HttpURLConnection)
                    URI.create("http://localhost:" + port + "/wp-json/").toURL().openConnection();
            connection.setConnectTimeout((int) STEP.toMillis());
            connection.setReadTimeout((int) STEP.toMillis());
            try {
                return connection.getResponseCode() == 200;
            } finally {
                connection.disconnect();
            }
        } catch (IOException notYet) {
            return false;
        }
    }

    String logTail() {
        try {
            if (!Files.exists(log)) {
                return "(no log)";
            }
            List<String> lines = Files.readAllLines(log);
            int from = Math.max(0, lines.size() - LOG_TAIL);
            return String.join("\n", lines.subList(from, lines.size()));
        } catch (IOException e) {
            return "(the log could not be read: " + e + ")";
        }
    }
}
