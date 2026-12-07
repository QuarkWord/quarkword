package org.quarkword.importwxr.deployment;

import io.agroal.api.AgroalDataSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.quarkword.core.SiteId;
import org.quarkword.importwxr.runtime.ImportMap;

/**
 * What the tests of the fix-ups share: the text post 100 of the fixture export ends with, the counts the terms
 * store, everything a site holds as text, and posts and map rows written straight into the tables, as the items of a
 * large export would have left them.
 */
public final class FixupWorld {

    private static final Path POST_100 = Path.of("src/test/resources/expected/post-100.html");

    private FixupWorld() {}

    /**
     * The content post 100 of the fixture export ends with: its links moved to {@code siteUrl}, the photo's URLs to
     * its new file under {@code uploads} (which ends with a slash), named {@code stem} and {@code .png}, and the ids
     * of the photo, of attachment 20 and of the reusable block as given.
     */
    public static String post100(
            String siteUrl, String uploads, String stem, long photo, long attachment20, long block) {
        try {
            return Files.readString(POST_100, StandardCharsets.UTF_8)
                    .replace("{SITE}", siteUrl)
                    .replace("{UPLOADS}", uploads)
                    .replace("{STEM}", stem)
                    .replace("{PHOTO}", Long.toString(photo))
                    .replace("{ATT20}", Long.toString(attachment20))
                    .replace("{REF}", Long.toString(block));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The stored count of each term of the site, by {@code <taxonomy>/<slug>}. */
    public static Map<String, Long> counts(AgroalDataSource dataSource, SiteId site) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Object[] row : Jdbc.rows(
                dataSource, "select taxonomy, slug, count from qw_term where site_id = ? order by id", site.value())) {
            counts.put(row[0] + "/" + row[1], ((Number) row[2]).longValue());
        }
        return counts;
    }

    /** How many published posts each term of the site is assigned to, attachments left out, by term. */
    public static Map<String, Long> published(AgroalDataSource dataSource, SiteId site) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Object[] row : Jdbc.rows(
                dataSource,
                "select t.taxonomy, t.slug, (select count(*) from qw_term_assignment a join qw_post p"
                        + " on p.id = a.post_id where a.term_id = t.id and p.status = 'publish'"
                        + " and p.type <> 'attachment') from qw_term t where t.site_id = ? order by t.id",
                site.value())) {
            counts.put(row[0] + "/" + row[1], ((Number) row[2]).longValue());
        }
        return counts;
    }

    /**
     * Every row the site has in the tables an import writes, as text, and its stored files with their sizes: two of
     * these are equal exactly when nothing of the site changed.
     */
    public static List<String> everything(AgroalDataSource dataSource, SiteId site) {
        List<String> all = new ArrayList<>();
        for (String table : List.of(
                "qw_post", "qw_term", "qw_term_assignment", "qw_media", "qw_import_map", "qw_site_membership")) {
            String order = table.equals("qw_media") ? "post_id" : table.equals("qw_site_membership") ? "user_id" : "id";
            for (Object[] row : Jdbc.rows(
                    dataSource, "select * from " + table + " where site_id = ? order by " + order, site.value())) {
                all.add(table + " " + Arrays.toString(row));
            }
        }
        for (String file : AttachmentWorld.files(site)) {
            try {
                all.add("file " + file + " "
                        + Files.size(AttachmentWorld.folder(site).resolve(file)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return all;
    }

    /** The pending marks left on the site's map rows, of any kind, as {@code <kind> <old key> <marks>}. */
    public static List<String> pending(AgroalDataSource dataSource, SiteId site) {
        List<String> marks = new ArrayList<>();
        for (Object[] row : Jdbc.rows(
                dataSource,
                "select kind, old_key, pending from qw_import_map where site_id = ? and pending is not null"
                        + " order by id",
                site.value())) {
            marks.add(row[0] + " " + row[1] + " " + row[2]);
        }
        return marks;
    }

    /** The phase and position a job stands at, as {@code <phase> <position>}. */
    public static String stands(AgroalDataSource dataSource, long job) {
        Object[] row = Jdbc.rows(dataSource, "select phase, position from qw_import_job where id = ?", job)
                .get(0);
        return row[0] + " " + row[1];
    }

    /** A post to write straight into the table. */
    public record SeedPost(long id, String type, String status, String title, String content, Long parent) {}

    /** A map row to write straight into the table; {@code data} and {@code pending} are JSON texts or null. */
    public record SeedRow(String kind, String oldKey, long newId, boolean created, String data, String pending) {}

    /** Writes the posts of {@code site}. */
    public static void posts(AgroalDataSource dataSource, SiteId site, List<SeedPost> posts) {
        List<Object[]> rows = new ArrayList<>(posts.size());
        for (SeedPost post : posts) {
            rows.add(new Object[] {
                post.id(),
                site.value(),
                post.type(),
                post.status(),
                post.title(),
                post.content(),
                post.parent(),
                "seeded-" + post.id()
            });
        }
        Jdbc.batch(
                dataSource,
                "insert into qw_post (id, site_id, type, status, title, content, excerpt, parent_id, created_at,"
                        + " modified_at, comment_status, ping_status, guid) values (?, ?, ?, ?, ?, ?, '', ?, "
                        + TestDb.now() + ", " + TestDb.now() + ", 'open', 'open', ?)",
                rows);
    }

    /**
     * Writes map rows of {@code source} for the job on {@code site}. A created post's row is marked for the rewrite of
     * its texts, as the import marks it, unless its marks already say.
     */
    public static void rows(AgroalDataSource dataSource, SiteId site, String source, long job, List<SeedRow> rows) {
        String hash = ImportMap.hash(source);
        List<Object[]> values = new ArrayList<>(rows.size());
        for (SeedRow row : rows) {
            String pending = row.pending();
            if (row.kind().equals("post") && row.created() && (pending == null || !pending.contains("\"text\""))) {
                pending = pending == null ? "{\"text\":true}" : pending.replaceFirst("}$", ",\"text\":true}");
            }
            values.add(new Object[] {
                site.value(),
                source,
                hash,
                row.kind(),
                row.oldKey(),
                row.newId(),
                job,
                row.created(),
                row.data(),
                pending
            });
        }
        Jdbc.batch(
                dataSource,
                "insert into qw_import_map (site_id, source, source_hash, kind, old_key, new_id, job_id, created,"
                        + " data, pending) values (?, ?, ?, ?, ?, ?, ?, ?, " + TestDb.json() + ", " + TestDb.json()
                        + ")",
                values);
    }
}
