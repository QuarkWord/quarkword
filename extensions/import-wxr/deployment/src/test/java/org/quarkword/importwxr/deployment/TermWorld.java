package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.quarkword.core.SiteId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportSource;

/**
 * What the term tests share: the exports, WordPress's recorded imports of them, small exports written on the spot, and
 * reads of the terms and map rows an import left behind.
 */
public final class TermWorld {

    /** An export of term shapes, and WordPress's database after importing it into a site that had five terms. */
    public static final Path EDGE = Path.of("src/test/resources/wxr/terms-edge.xml");

    public static final Path EDGE_WORDPRESS = Path.of("src/test/resources/wordpress/terms-edge.json");

    /** The base site URL of {@link #EDGE}. */
    public static final String EDGE_SOURCE = "http://terms.example.test";

    private static final ObjectMapper JSON = new ObjectMapper();

    private TermWorld() {}

    /** A term as stored. */
    public record Term(
            long id, String taxonomy, String slug, String name, String description, Long parent, JsonNode meta) {}

    /** A term's map row. */
    public record Row(String key, long term, boolean created, JsonNode pending) {}

    public static ImportSource edge() {
        return new ImportSource.Upload(EDGE, "terms-edge.xml");
    }

    public static JsonNode json(Path file) {
        try {
            return JSON.readTree(file.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The site's terms by {@code <taxonomy>/<slug>}, in id order. */
    public static Map<String, Term> terms(AgroalDataSource dataSource, SiteId site) {
        Map<String, Term> terms = new LinkedHashMap<>();
        for (Object[] row : Jdbc.rows(
                dataSource,
                "select id, taxonomy, slug, name, description, parent_id, meta from qw_term where site_id = ?"
                        + " order by id",
                site.value())) {
            Term term = new Term(
                    ((Number) row[0]).longValue(),
                    (String) row[1],
                    (String) row[2],
                    (String) row[3],
                    (String) row[4],
                    row[5] == null ? null : ((Number) row[5]).longValue(),
                    json((String) row[6]));
            assertThat(terms.put(term.taxonomy() + "/" + term.slug(), term))
                    .as("one term per taxonomy and slug")
                    .isNull();
        }
        return terms;
    }

    /** The slug of the term's parent, or null for a top-level term. */
    public static String parentSlug(Map<String, Term> terms, Term term) {
        if (term.parent() == null) {
            return null;
        }
        return terms.values().stream()
                .filter(other -> other.id() == term.parent())
                .map(Term::slug)
                .findFirst()
                .orElseThrow();
    }

    /** The site's term rows of every source by old key, in the order they were written. */
    public static Map<String, Row> rows(AgroalDataSource dataSource, SiteId site) {
        Map<String, Row> found = new LinkedHashMap<>();
        for (Object[] row : Jdbc.rows(
                dataSource,
                "select old_key, new_id, created, pending from qw_import_map where site_id = ? and kind = 'term'"
                        + " order by id",
                site.value())) {
            String key = (String) row[0];
            found.put(
                    key,
                    new Row(
                            key,
                            ((Number) row[1]).longValue(),
                            row[2] instanceof Boolean created ? created : ((Number) row[2]).intValue() != 0,
                            row[3] == null ? null : json((String) row[3])));
        }
        return found;
    }

    /** How many terms the site has in each taxonomy. */
    public static Map<String, Long> counts(AgroalDataSource dataSource, SiteId site) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Term term : terms(dataSource, site).values()) {
            counts.merge(term.taxonomy(), 1L, Long::sum);
        }
        return counts;
    }

    /** Waits until the job has ended, up to {@code wait}, and answers its state. */
    public static String awaitEnd(AgroalDataSource dataSource, ImportId id, Duration wait) throws InterruptedException {
        long deadline = System.nanoTime() + wait.toNanos();
        while (System.nanoTime() < deadline
                && List.of("QUEUED", "RUNNING").contains(AuthorWorld.state(dataSource, id))) {
            Thread.sleep(50);
        }
        return AuthorWorld.state(dataSource, id);
    }

    // small exports

    /** An export of {@code source} with these term definitions and no item, as an upload would leave it. */
    public static ImportSource export(String source, CharSequence... definitions) {
        StringBuilder export = new StringBuilder();
        export.append("<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n")
                .append("<rss version=\"2.0\" xmlns:wp=\"http://wordpress.org/export/1.2/\">\n<channel>\n")
                .append("<title>Terms</title>\n<wp:wxr_version>1.2</wp:wxr_version>\n")
                .append("<wp:base_site_url>")
                .append(source)
                .append("</wp:base_site_url>\n<wp:base_blog_url>")
                .append(source)
                .append("</wp:base_blog_url>\n");
        for (CharSequence definition : definitions) {
            export.append(definition).append('\n');
        }
        export.append("</channel>\n</rss>\n");
        try {
            Path directory = Files.createDirectories(Path.of("target", "import-uploads"));
            Path file = directory.resolve(UUID.randomUUID() + ".xml");
            return new ImportSource.Upload(Files.writeString(file, export, StandardCharsets.UTF_8), "terms.xml");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static String category(Long id, String nicename, String parent, String name) {
        return category(id, nicename, parent, name, null, List.of());
    }

    /** A category; {@code meta} holds keys and values in turn. */
    public static String category(
            Long id, String nicename, String parent, String name, String description, List<String> meta) {
        return "<wp:category>" + (id == null ? "" : "<wp:term_id>" + id + "</wp:term_id>")
                + "<wp:category_nicename>" + cdata(nicename) + "</wp:category_nicename><wp:category_parent>"
                + cdata(parent) + "</wp:category_parent><wp:cat_name>" + cdata(name) + "</wp:cat_name>"
                + (description == null
                        ? ""
                        : "<wp:category_description>" + cdata(description) + "</wp:category_description>")
                + meta(meta) + "</wp:category>";
    }

    public static String tag(Long id, String slug, String name) {
        return "<wp:tag>" + (id == null ? "" : "<wp:term_id>" + id + "</wp:term_id>") + "<wp:tag_slug>" + cdata(slug)
                + "</wp:tag_slug><wp:tag_name>" + cdata(name) + "</wp:tag_name></wp:tag>";
    }

    public static String term(Long id, String taxonomy, String slug, String parent, String name) {
        return term(id, taxonomy, slug, parent, name, List.of());
    }

    public static String term(Long id, String taxonomy, String slug, String parent, String name, List<String> meta) {
        return "<wp:term>" + (id == null ? "" : "<wp:term_id>" + id + "</wp:term_id>") + "<wp:term_taxonomy>"
                + cdata(taxonomy) + "</wp:term_taxonomy><wp:term_slug>" + cdata(slug)
                + "</wp:term_slug><wp:term_parent>" + cdata(parent) + "</wp:term_parent><wp:term_name>" + cdata(name)
                + "</wp:term_name>" + meta(meta) + "</wp:term>";
    }

    private static String meta(List<String> pairs) {
        StringBuilder meta = new StringBuilder();
        for (int i = 0; i + 1 < pairs.size(); i += 2) {
            meta.append("<wp:termmeta><wp:meta_key>")
                    .append(cdata(pairs.get(i)))
                    .append("</wp:meta_key><wp:meta_value>")
                    .append(cdata(pairs.get(i + 1)))
                    .append("</wp:meta_value></wp:termmeta>");
        }
        return meta.toString();
    }

    private static String cdata(String text) {
        return "<![CDATA[" + text.replace("]]>", "]]]]><![CDATA[>") + "]]>";
    }

    /** The terms of a recorded WordPress run by {@code <taxonomy>/<slug>}. */
    public static Map<String, JsonNode> wordpressTerms(JsonNode run) {
        Map<String, JsonNode> terms = new LinkedHashMap<>();
        for (JsonNode term : run.path("terms")) {
            terms.put(term.path("taxonomy").asText() + "/" + term.path("slug").asText(), term);
        }
        return terms;
    }

    /** The slug of a recorded term's parent, or null for a top-level term. */
    public static String wordpressParentSlug(JsonNode run, JsonNode term) {
        String parent = term.path("parent").asText();
        if (parent.equals("0")) {
            return null;
        }
        for (JsonNode other : run.path("terms")) {
            if (other.path("term_id").asText().equals(parent)) {
                return other.path("slug").asText();
            }
        }
        throw new AssertionError("the run has no term " + parent);
    }

    /** The meta rows a recorded run holds for a term, in order: each a key and the stored text, or null. */
    public static List<Map.Entry<String, String>> wordpressMeta(JsonNode run, JsonNode term) {
        List<Map.Entry<String, String>> meta = new ArrayList<>();
        for (JsonNode row : run.path("termmeta")) {
            if (row.path("term_id").asText().equals(term.path("term_id").asText())) {
                JsonNode value = row.path("meta_value");
                meta.add(new java.util.AbstractMap.SimpleImmutableEntry<>(
                        row.path("meta_key").asText(), value.isNull() ? null : value.asText()));
            }
        }
        return meta;
    }
}
