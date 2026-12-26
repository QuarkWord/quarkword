package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CoreThemeJsonTest {

    private Path root;

    @BeforeEach
    void folder() throws IOException {
        root = Files.createDirectories(Path.of("target", "core-theme-json-" + UUID.randomUUID()));
    }

    @AfterEach
    void cleanUp() throws IOException {
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    @Test
    void theFileIsReadAsItsBytesHoldIt() throws IOException {
        byte[] bytes = ("{\"version\":3,\"settings\":{\"custom\":{\"qwgs\":\"caf" + (char) 0xE9 + "\"}}}\n")
                .getBytes(StandardCharsets.UTF_8);
        write(bytes);

        assertThat(new CoreThemeJson(loader()).text()).contains(new String(bytes, StandardCharsets.UTF_8));
    }

    @Test
    void withoutTheCoreDataTheTextIsAbsent() throws IOException {
        assertThat(new CoreThemeJson(loader()).text()).isEmpty();
    }

    @Test
    void aFileOfFourMebibytesIsRead() throws IOException {
        write(padded(4_194_304));

        assertThat(new CoreThemeJson(loader()).text())
                .hasValueSatisfying(text -> assertThat(text).hasSize(4_194_304));
    }

    @Test
    void aLargerFileIsRefusedAsAbsent() throws IOException {
        write(padded(4_194_305));

        assertThat(new CoreThemeJson(loader()).text()).isEmpty();
    }

    /** A JSON object of exactly {@code size} bytes. */
    private static byte[] padded(int size) {
        byte[] bytes = new byte[size];
        java.util.Arrays.fill(bytes, (byte) ' ');
        bytes[0] = '{';
        bytes[size - 1] = '}';
        return bytes;
    }

    private void write(byte[] bytes) throws IOException {
        Path file = root.resolve(CoreThemeJson.RESOURCE);
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
    }

    private ClassLoader loader() throws IOException {
        return new URLClassLoader(new URL[] {root.toUri().toURL()}, null);
    }
}
