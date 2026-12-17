package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.quarkword.core.SiteId;
import org.quarkword.importwxr.ImportSource;

/**
 * What the item tests share: the exports, WordPress's recorded imports of them, small exports written on the spot,
 * and reads of the posts, their terms and their map rows an import left behind.
 */
public final class ItemWorld {

    /** An export of date, status, slug and parent shapes, and WordPress's database after importing it once and twice. */
    public static final Path F2 = Path.of("src/test/resources/wxr/fixture-f2.xml");

    /** An export of item shapes: dates, statuses, types, parents, ids, authors, fields, terms and meta. */
    public static final Path EDGE = Path.of("src/test/resources/wxr/items-edge.xml");

    /**
     * An export of items without ids that are alike, item terms whose slug sanitises to nothing, guids, and dates in
     * an hour Europe/Paris skips; WordPress's database after importing it once and twice is recorded.
     */
    public static final Path FIX = Path.of("src/test/resources/wxr/items-fix.xml");

    /** An export of markup in every field a save filters, and WordPress's database after two network imports. */
    public static final Path KSES = Path.of("src/test/resources/wxr/kses.xml");

    /** The base site URL of {@link #EDGE}. */
    public static final String EDGE_SOURCE = "http://items.example.test";

    private static final String RUNS = "src/test/resources/wordpress/";

    private ItemWorld() {}

    /** A post as stored; dates as {@code YYYY-MM-DD HH:MM:SS} in UTC, {@code publishedAt} null while the date floats. */
    public record Post(
            long id,
            String type,
            String status,
            String slug,
            String title,
            String content,
            String excerpt,
            Long author,
            Long parent,
            int menuOrder,
            String publishedAt,
            String modifiedAt,
            String commentStatus,
            String pingStatus,
            String password,
            boolean sticky,
            String guid,
            JsonNode meta) {}

    /** A post's map row. */
    public record Row(String key, long post, boolean created, JsonNode pending, Long job) {}

    public static ImportSource f2() {
        return new ImportSource.Upload(F2, "fixture-f2.xml");
    }

    public static ImportSource edge() {
        return new ImportSource.Upload(EDGE, "items-edge.xml");
    }

    public static ImportSource fix() {
        return new ImportSource.Upload(FIX, "items-fix.xml");
    }

    public static ImportSource kses() {
        return new ImportSource.Upload(KSES, "kses.xml");
    }

    /** A recorded WordPress run, by the name of its file: {@code r4}, {@code f2a}, {@code items-edge} and so on. */
    public static JsonNode wordpress(String run) {
        return TermWorld.json(Path.of(RUNS + run + ".json"));
    }

    /** The posts of a recorded run by id. */
    public static Map<Long, JsonNode> wordpressPosts(JsonNode run) {
        Map<Long, JsonNode> posts = new LinkedHashMap<>();
        for (JsonNode post : run.path("posts")) {
            posts.put(post.path("ID").asLong(), post);
        }
        return posts;
    }

    /** The post of a recorded run with this title; there must be exactly one. */
    public static JsonNode wordpressPost(JsonNode run, String title) {
        List<JsonNode> found = new ArrayList<>();
        for (JsonNode post : run.path("posts")) {
            if (post.path("post_title").asText().equals(title)) {
                found.add(post);
            }
        }
        assertThat(found).as("WordPress's posts titled %s", title).hasSize(1);
        return found.get(0);
    }

    /** The meta rows a recorded run holds for a post, in order: each a key and the stored text, or null. */
    public static List<Map.Entry<String, String>> wordpressMeta(JsonNode run, long post) {
        List<Map.Entry<String, String>> meta = new ArrayList<>();
        for (JsonNode row : run.path("postmeta")) {
            if (row.path("post_id").asLong() == post) {
                JsonNode value = row.path("meta_value");
                meta.add(new java.util.AbstractMap.SimpleImmutableEntry<>(
                        row.path("meta_key").asText(), value.isNull() ? null : value.asText()));
            }
        }
        return meta;
    }

    /** The terms a recorded run gives a post, as {@code <taxonomy>/<slug>}, sorted. */
    public static List<String> wordpressTerms(JsonNode run, long post) {
        List<String> terms = new ArrayList<>();
        for (JsonNode row : run.path("relationships")) {
            if (row.path("object_id").asLong() == post) {
                terms.add(row.path("taxonomy").asText() + "/" + row.path("slug").asText());
            }
        }
        terms.sort(null);
        return terms;
    }

    /** The lines a recorded run printed, without markup and with the entities it prints decoded. */
    public static List<String> wordpressLines(JsonNode run) {
        List<String> lines = new ArrayList<>();
        for (String line : run.path("output").asText().split("\n")) {
            String text = line.replace("&#8220;", "“")
                    .replace("&#8221;", "”")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&amp;", "&");
            int error = text.indexOf("</code></p></div>");
            lines.add(error < 0 ? text : text.substring(error + "</code></p></div>".length()));
        }
        return lines;
    }

    /**
     * The site's posts by id, in id order, without the fallback navigation menu a whole import makes when it ends
     * ({@link #fallbackMenu}): what the export's items left, as WordPress's importer leaves them.
     */
    public static Map<Long, Post> posts(AgroalDataSource dataSource, SiteId site) {
        Map<Long, Post> posts = everyPost(dataSource, site);
        posts.values().removeIf(ItemWorld::fallbackMenu);
        return posts;
    }

    /**
     * Whether {@code post} is the fallback navigation menu an import makes when the site has no published menu: the
     * published {@code wp_navigation} "Navigation" holding a page list.
     */
    public static boolean fallbackMenu(Post post) {
        return post.type().equals("wp_navigation")
                && post.status().equals("publish")
                && post.title().equals("Navigation")
                && post.slug().startsWith("navigation")
                && post.content().equals("<!-- wp:page-list /-->");
    }

    /** Every post of the site by id, in id order, the fallback navigation menu included. */
    public static Map<Long, Post> everyPost(AgroalDataSource dataSource, SiteId site) {
        Map<Long, Post> posts = new LinkedHashMap<>();
        for (Object[] row : Jdbc.rows(
                dataSource,
                "select id, type, status, slug, title, content, excerpt, author_id, parent_id, menu_order, "
                        + TestDb.utcText("published_at") + ", " + TestDb.utcText("modified_at")
                        + ", comment_status, ping_status, password, sticky, guid, meta from qw_post where site_id = ?"
                        + " order by id",
                site.value())) {
            Post post = new Post(
                    ((Number) row[0]).longValue(),
                    (String) row[1],
                    (String) row[2],
                    (String) row[3],
                    (String) row[4],
                    (String) row[5],
                    (String) row[6],
                    row[7] == null ? null : ((Number) row[7]).longValue(),
                    row[8] == null ? null : ((Number) row[8]).longValue(),
                    ((Number) row[9]).intValue(),
                    (String) row[10],
                    (String) row[11],
                    (String) row[12],
                    (String) row[13],
                    (String) row[14],
                    truth(row[15]),
                    (String) row[16],
                    TermWorld.json((String) row[17]));
            posts.put(post.id(), post);
        }
        return posts;
    }

    /** The site's post with this title; there must be exactly one. */
    public static Post post(AgroalDataSource dataSource, SiteId site, String title) {
        List<Post> found = posts(dataSource, site).values().stream()
                .filter(post -> post.title().equals(title))
                .toList();
        assertThat(found).as("posts titled %s", title).hasSize(1);
        return found.get(0);
    }

    /** The post's terms as {@code <taxonomy>/<slug>}, sorted. */
    public static List<String> terms(AgroalDataSource dataSource, long post) {
        return Jdbc.strings(
                dataSource,
                "select concat(t.taxonomy, '/', t.slug) from qw_term_assignment a join qw_term t on t.id = a.term_id"
                        + " where a.post_id = ? order by 1",
                post);
    }

    /** The site's post rows of every source by old key, in the order they were written. */
    public static Map<String, Row> rows(AgroalDataSource dataSource, SiteId site) {
        Map<String, Row> found = new LinkedHashMap<>();
        for (Object[] row : Jdbc.rows(
                dataSource,
                "select old_key, new_id, created, pending, job_id from qw_import_map where site_id = ?"
                        + " and kind = 'post' order by id",
                site.value())) {
            String key = (String) row[0];
            found.put(
                    key,
                    new Row(
                            key,
                            ((Number) row[1]).longValue(),
                            truth(row[2]),
                            row[3] == null ? null : TermWorld.json((String) row[3]),
                            row[4] == null ? null : ((Number) row[4]).longValue()));
        }
        return found;
    }

    /** The address of a site that has no stored URL of its own: its record's domain, over http. */
    public static String siteUrl(AgroalDataSource dataSource, SiteId site) {
        return "http://"
                + Jdbc.strings(dataSource, "select domain from qw_site where id = ?", site.value())
                        .get(0);
    }

    /** Removes every post of every site: ids are the network's, and a test's posts would hold the next test's. */
    public static void clean(AgroalDataSource dataSource) {
        Jdbc.update(dataSource, "delete from qw_post");
    }

    private static boolean truth(Object value) {
        return value instanceof Boolean flag ? flag : ((Number) value).intValue() != 0;
    }

    // small exports

    /** An export of {@code source} with these items and one author, alice, as an upload would leave it. */
    public static ImportSource export(String source, CharSequence... items) {
        StringBuilder export = new StringBuilder();
        export.append("<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n")
                .append("<rss version=\"2.0\" xmlns:excerpt=\"http://wordpress.org/export/1.2/excerpt/\"")
                .append(" xmlns:content=\"http://purl.org/rss/1.0/modules/content/\"")
                .append(" xmlns:dc=\"http://purl.org/dc/elements/1.1/\"")
                .append(" xmlns:wp=\"http://wordpress.org/export/1.2/\">\n<channel>\n")
                .append("<title>Items</title>\n<wp:wxr_version>1.2</wp:wxr_version>\n")
                .append("<wp:base_site_url>")
                .append(source)
                .append("</wp:base_site_url>\n<wp:base_blog_url>")
                .append(source)
                .append("</wp:base_blog_url>\n")
                .append("<wp:author><wp:author_id>2</wp:author_id><wp:author_login><![CDATA[alice]]></wp:author_login>")
                .append("<wp:author_email><![CDATA[alice@example.test]]></wp:author_email>")
                .append("<wp:author_display_name><![CDATA[Alice]]></wp:author_display_name>")
                .append("<wp:author_first_name><![CDATA[]]></wp:author_first_name>")
                .append("<wp:author_last_name><![CDATA[]]></wp:author_last_name></wp:author>\n");
        for (CharSequence item : items) {
            export.append(item).append('\n');
        }
        export.append("</channel>\n</rss>\n");
        try {
            Path directory = Files.createDirectories(Path.of("target", "import-uploads"));
            Path file = directory.resolve(UUID.randomUUID() + ".xml");
            return new ImportSource.Upload(Files.writeString(file, export, StandardCharsets.UTF_8), "items.xml");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A published post by alice, dated 2020-01-02 03:04:05 (01:04:05 GMT); {@code more} goes into the item as it is. */
    public static String item(Long id, String title, CharSequence more) {
        return item(id, "post", "publish", title, "content of " + title, more);
    }

    /** An item of {@code type} with {@code status}; a null id writes no id. */
    public static String item(Long id, String type, String status, String title, String content, CharSequence more) {
        return "<item><title>" + cdata(title) + "</title><dc:creator><![CDATA[alice]]></dc:creator>"
                + "<content:encoded>" + cdata(content) + "</content:encoded><excerpt:encoded><![CDATA[]]>"
                + "</excerpt:encoded>" + (id == null ? "" : "<wp:post_id>" + id + "</wp:post_id>")
                + "<wp:post_date><![CDATA[2020-01-02 03:04:05]]></wp:post_date>"
                + "<wp:post_date_gmt><![CDATA[2020-01-02 01:04:05]]></wp:post_date_gmt>"
                + "<wp:comment_status><![CDATA[open]]></wp:comment_status>"
                + "<wp:ping_status><![CDATA[open]]></wp:ping_status>"
                + "<wp:status>" + cdata(status) + "</wp:status><wp:post_type>" + cdata(type) + "</wp:post_type>"
                + more + "</item>";
    }

    public static String meta(String key, String value) {
        return "<wp:postmeta><wp:meta_key>" + cdata(key) + "</wp:meta_key><wp:meta_value>" + cdata(value)
                + "</wp:meta_value></wp:postmeta>";
    }

    public static String term(String domain, String nicename, String name) {
        return "<category domain=\"" + domain + "\" nicename=\"" + nicename + "\">" + cdata(name) + "</category>";
    }

    public static String parent(long id) {
        return "<wp:post_parent>" + id + "</wp:post_parent>";
    }

    public static String cdata(String text) {
        return "<![CDATA[" + text.replace("]]>", "]]]]><![CDATA[>") + "]]>";
    }
}
