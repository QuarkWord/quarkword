package org.quarkword.importwxr.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.quarkword.core.SiteId;
import org.quarkword.importwxr.ImportSource;

/**
 * What the attachment tests share: the fixture export pointed at the {@link FixtureServer}, attachment items written
 * on the spot, and reads of the stored files, the media rows and the map rows' data an import left behind.
 */
public final class AttachmentWorld {

    /** Where the test applications keep their media files, relative to the module. */
    public static final Path MEDIA = Path.of("target/media");

    private AttachmentWorld() {}

    /** A media row. */
    public record Media(long post, String key, String mimeType, String altText, String processing, JsonNode sizes) {}

    /** The fixture export with its attachment URLs on {@code server}; {@code more} items go in before its end. */
    public static ImportSource fixture(FixtureServer server, CharSequence... more) {
        try {
            String text = server.here(Files.readString(AuthorWorld.FIXTURE, StandardCharsets.UTF_8));
            int end = text.lastIndexOf("</channel>");
            StringBuilder export = new StringBuilder(text.substring(0, end));
            for (CharSequence item : more) {
                export.append(item).append('\n');
            }
            export.append(text, end, text.length());
            return file(export, "fixture-main.xml");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * An export WordPress's importer was recorded with ({@code src/test/resources/wxr/<name>.xml}, its run in
     * {@code wordpress/<name>.json}), with its attachment URLs on {@code server}.
     */
    public static ImportSource recorded(FixtureServer server, String name) {
        try {
            Path export = Path.of("src/test/resources/wxr/" + name + ".xml");
            return file(server.here(Files.readString(export, StandardCharsets.UTF_8)), name + ".xml");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The files a recorded run left in WordPress's uploads folder, as paths under it, sorted. */
    public static List<String> wordpressFiles(JsonNode run) {
        List<String> files = new ArrayList<>();
        run.path("files").forEach(file -> files.add(file.asText().substring("uploads/".length())));
        files.sort(null);
        return files;
    }

    /** The titles of the attachments a recorded run printed as failed, in its order. */
    public static List<String> wordpressFailed(JsonNode run) {
        List<String> titles = new ArrayList<>();
        String start = "Failed to import Media \u201C";
        for (String line : ItemWorld.wordpressLines(run)) {
            if (line.startsWith(start)) {
                titles.add(line.substring(start.length(), line.lastIndexOf('\u201D')));
            }
        }
        return titles;
    }

    /** The base site URL of {@link #fixture}. */
    public static String source(FixtureServer server) {
        return server.here(AuthorWorld.SOURCE);
    }

    private static ImportSource file(CharSequence export, String name) throws IOException {
        Path directory = Files.createDirectories(Path.of("target", "import-uploads"));
        Path file = directory.resolve(UUID.randomUUID() + ".xml");
        return new ImportSource.Upload(Files.writeString(file, export, StandardCharsets.UTF_8), name);
    }

    /**
     * An attachment item by alice, dated 2020-01-02 03:04:05 (the same time in GMT), with the status {@code inherit};
     * a null {@code url} writes no attachment URL, a null {@code guid} no guid; {@code more} goes into the item as it
     * is.
     */
    public static String attachment(Long id, String title, String url, String guid, CharSequence more) {
        return attachmentOn("2020-01-02 03:04:05", id, title, url, guid, more);
    }

    /** As {@link #attachment}, dated {@code date}, local and GMT alike. */
    public static String attachmentOn(String date, Long id, String title, String url, String guid, CharSequence more) {
        return "<item><title>" + ItemWorld.cdata(title) + "</title><dc:creator><![CDATA[alice]]></dc:creator>"
                + (guid == null ? "" : "<guid isPermaLink=\"false\">" + escaped(guid) + "</guid>")
                + "<content:encoded><![CDATA[]]></content:encoded><excerpt:encoded><![CDATA[]]></excerpt:encoded>"
                + (id == null ? "" : "<wp:post_id>" + id + "</wp:post_id>")
                + "<wp:post_date>" + ItemWorld.cdata(date) + "</wp:post_date>"
                + "<wp:post_date_gmt>" + ItemWorld.cdata(date) + "</wp:post_date_gmt>"
                + "<wp:comment_status><![CDATA[open]]></wp:comment_status>"
                + "<wp:ping_status><![CDATA[closed]]></wp:ping_status>"
                + "<wp:status><![CDATA[inherit]]></wp:status><wp:post_type><![CDATA[attachment]]></wp:post_type>"
                + (url == null ? "" : "<wp:attachment_url>" + ItemWorld.cdata(url) + "</wp:attachment_url>")
                + more + "</item>";
    }

    private static String escaped(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** The folder the storage keeps a site's files in. */
    public static Path folder(SiteId site) {
        return site.value() == 1 ? MEDIA : MEDIA.resolve("sites").resolve(Long.toString(site.value()));
    }

    /**
     * Empties the site's folder in the storage: the build folder keeps the files of earlier runs, whose sites had the
     * same ids.
     */
    public static void clear(SiteId site) {
        Path folder = folder(site);
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(folder)) {
            for (Path file : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Puts a file into the site's storage past the media library, as a script copying it there would. */
    public static void place(SiteId site, String path, byte[] bytes) {
        try {
            Path file = folder(site).resolve(path);
            Files.createDirectories(file.getParent());
            Files.write(file, bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The files the storage holds for the site, as paths under its folder, sorted. */
    public static List<String> files(SiteId site) {
        Path folder = folder(site);
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(folder)) {
            return walk.filter(Files::isRegularFile)
                    .map(file -> folder.relativize(file).toString().replace('\\', '/'))
                    .filter(path -> !path.startsWith("sites/") && !path.startsWith(".tmp/"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The site's media rows by post id. */
    public static Map<Long, Media> media(AgroalDataSource dataSource, SiteId site) {
        Map<Long, Media> rows = new LinkedHashMap<>();
        for (Object[] row : Jdbc.rows(
                dataSource,
                "select post_id, storage_key, mime_type, alt_text, processing, sizes from qw_media where site_id = ?"
                        + " order by post_id",
                site.value())) {
            long post = ((Number) row[0]).longValue();
            rows.put(
                    post,
                    new Media(
                            post,
                            (String) row[1],
                            (String) row[2],
                            (String) row[3],
                            (String) row[4],
                            TermWorld.json((String) row[5])));
        }
        return rows;
    }

    /** The data of the site's post rows by old key; rows without data are left out. */
    public static Map<String, JsonNode> data(AgroalDataSource dataSource, SiteId site) {
        Map<String, JsonNode> data = new LinkedHashMap<>();
        for (Object[] row : Jdbc.rows(
                dataSource,
                "select old_key, data from qw_import_map where site_id = ? and kind = 'post' and data is not null"
                        + " order by id",
                site.value())) {
            data.put((String) row[0], TermWorld.json((String) row[1]));
        }
        return data;
    }

    /** The texts of a JSON array. */
    public static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        array.forEach(node -> texts.add(node.asText()));
        return texts;
    }

    /** The path of a stored file's key under the site's folder: the key without {@code sites/<id>/}. */
    public static String path(SiteId site, String key) {
        String prefix = "sites/" + site.value() + "/";
        return key.startsWith(prefix) ? key.substring(prefix.length()) : key;
    }
}
