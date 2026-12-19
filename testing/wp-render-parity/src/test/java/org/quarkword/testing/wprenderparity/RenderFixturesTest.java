package org.quarkword.testing.wprenderparity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RenderFixturesTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void baseLoads() {
        RenderFixtures base = RenderFixtures.load("base");
        assertThat(base.users())
                .extracting(RenderFixtures.User::ref)
                .containsExactly("alice", "bob", "carol", "reader");
        assertThat(base.users().get(0).role()).isEqualTo("administrator");
        assertThat(base.terms())
                .filteredOn(t -> t.taxonomy().equals("category"))
                .extracting(RenderFixtures.Term::name)
                .containsExactly("Uncategorized", "News", "Europe", "Empty Cat", "Zeta");
        assertThat(base.terms())
                .filteredOn(t -> t.taxonomy().equals("post_tag"))
                .extracting(RenderFixtures.Term::name)
                .containsExactly("Cars", "Paint", "Food");
        assertThat(base.posts())
                .filteredOn(p -> p.type().equals("post"))
                .extracting(RenderFixtures.Post::ref)
                .containsExactly(
                        "alpha", "bravo", "charlie", "delta", "echo", "foxtrot", "golf", "hotel", "india", "juliet",
                        "mike", "classic", "kilo", "lima");
        assertThat(base.posts())
                .filteredOn(p -> p.type().equals("page"))
                .extracting(RenderFixtures.Post::title)
                .startsWith("Parent Page", "Child A", "Child B", "Other Page");
        assertThat(base.attachments())
                .filteredOn(a -> a.ref().equals("photo"))
                .singleElement()
                .satisfies(a -> {
                    assertThat(a.alt()).isEqualTo("Alt \"text\"");
                    assertThat(a.mimeType()).isEqualTo("image/jpeg");
                    assertThat(a.width()).isEqualTo(2000);
                    assertThat(a.height()).isEqualTo(1500);
                    assertThat(a.bytes()).startsWith((byte) 0xFF, (byte) 0xD8);
                });
        assertThat(base.navMenus()).isEmpty();
        assertThat(base.timezone()).isEqualTo("UTC");
        assertThat(base.permalinkStructure()).isEmpty();
        assertThat(base.options()).containsKeys("posts_per_page", "start_of_week", "date_format", "gmt_offset");

        // The cast of the base site, as WordPress was given it.
        RenderFixtures.Post charlie = base.post("charlie");
        assertThat(charlie.sticky()).isTrue();
        assertThat(charlie.authorRef()).contains("carol");
        assertThat(base.post("alpha").authorRef()).contains("alice");
        assertThat(base.post("delta").format()).contains("aside");
        assertThat(base.post("echo").password()).contains("pw");
        assertThat(base.post("foxtrot").status()).isEqualTo("private");
        assertThat(base.post("golf").status()).isEqualTo("draft");
        assertThat(base.post("lima").status()).isEqualTo("future");
        assertThat(base.post("childa").parentRef()).contains("parent");
        assertThat(base.post("childa").menuOrder()).isEqualTo(2);
        assertThat(base.post("childb").menuOrder()).isEqualTo(1);
        assertThat(base.posts()).filteredOn(RenderFixtures.Post::sticky).hasSize(1);

        // Every ref resolves, and ids are unique and from 1001.
        Set<String> refs = base.refs();
        for (RenderFixtures.Post p : base.posts()) {
            assertThat(refs).containsAll(p.termRefs());
            p.authorRef().ifPresent(r -> assertThat(refs).contains(r));
            p.parentRef().ifPresent(r -> assertThat(refs).contains(r));
            p.thumbnailRef().ifPresent(r -> assertThat(refs).contains(r));
        }
        base.terms().forEach(t -> t.parentRef().ifPresent(r -> assertThat(refs).contains(r)));
        List<Long> ids = new ArrayList<>(base.fixedIds().values());
        assertThat(ids)
                .hasSize(34)
                .doesNotHaveDuplicates()
                .allSatisfy(id -> assertThat(id).isGreaterThanOrEqualTo(1001));
        assertThat(base.post("alpha").id()).isEqualTo(1001);
    }

    @Test
    void baseHoldsTheContentFixtures() {
        RenderFixtures base = RenderFixtures.load("base");
        Map<String, Long> ids = base.fixedIds();
        assertThat(ids)
                .containsEntry("img-a", 1101L)
                .containsEntry("img-b", 1102L)
                .containsEntry("img-c", 1103L)
                .containsEntry("doc-pdf", 1104L)
                .containsEntry("clip-mp4", 1105L)
                .containsEntry("tone-wav", 1106L)
                .containsEntry("song-mp3", 1107L)
                .containsEntry("clip-mp4b", 1108L)
                .containsEntry("gallery-host", 1110L)
                .containsEntry("featured-host", 1111L)
                .containsEntry("plain-host", 1112L)
                .containsEntry("notes-host", 1113L)
                .containsEntry("notes-locked", 1114L)
                .containsEntry("playlist-host", 1115L)
                .containsEntry("playlist-draft", 1116L);
        assertThat(new HashSet<>(ids.values())).hasSameSizeAs(ids.values());

        // the hosts are pages, so the home, category and search results of the other cases do not change
        for (String host : List.of(
                "gallery-host",
                "featured-host",
                "plain-host",
                "notes-host",
                "notes-locked",
                "playlist-host",
                "playlist-draft")) {
            RenderFixtures.Post post = base.post(host);
            assertThat(post.type()).as(host).isEqualTo("page");
            assertThat(post.title() + post.content()).as(host).doesNotContain("Hotel");
        }
        assertThat(base.attachments())
                .allSatisfy(a -> assertThat(a.title() + a.caption() + a.alt())
                        .as(a.ref())
                        .doesNotContain("Hotel"));
        assertThat(base.post("featured-host").thumbnailRef()).contains("img-a");
        assertThat(base.post("plain-host").thumbnailRef()).isEmpty();
        assertThat(base.post("notes-locked").password()).contains("pw");
        assertThat(base.post("playlist-draft").status()).isEqualTo("draft");
        // the footnotes meta is the JSON text WordPress stores, not an array
        for (String host : List.of("notes-host", "notes-locked")) {
            JsonNode footnotes = base.post(host).meta().get("footnotes");
            assertThat(footnotes.isTextual()).as(host).isTrue();
            assertThat(footnotes.textValue())
                    .isEqualTo("[{\"id\":\"f1\",\"content\":\"Note <em>one</em>\"},"
                            + "{\"id\":\"f2\",\"content\":\"Two <script>alert(1)</script>"
                            + "<a href=\\\"javascript:x\\\">l</a>\"}]");
        }

        RenderFixtures.Attachment a = attachment(base, "img-a");
        assertThat(a.mimeType()).isEqualTo("image/jpeg");
        assertThat(a.width()).isEqualTo(1200);
        assertThat(a.height()).isEqualTo(800);
        assertThat(a.alt()).isEqualTo("Alt A");
        assertThat(a.caption()).isEqualTo("Cap A <script>x</script>");
        assertThat(a.parentRef()).contains("gallery-host");
        RenderFixtures.Attachment b = attachment(base, "img-b");
        assertThat(b.title()).isEqualTo("B");
        assertThat(b.width()).isEqualTo(800);
        assertThat(b.height()).isEqualTo(1200);
        assertThat(b.parentRef()).contains("gallery-host");
        assertThat(b.dateLocal()).isGreaterThan(a.dateLocal());
        RenderFixtures.Attachment c = attachment(base, "img-c");
        assertThat(c.mimeType()).isEqualTo("image/png");
        assertThat(c.parentRef()).isEmpty();
        assertThat(attachment(base, "doc-pdf").mimeType()).isEqualTo("application/pdf");
        RenderFixtures.Attachment clip = attachment(base, "clip-mp4");
        assertThat(clip.mimeType()).isEqualTo("video/mp4");
        assertThat(clip.width()).isEqualTo(640);
        assertThat(clip.height()).isEqualTo(360);
        assertThat(clip.parentRef()).contains("playlist-host");
        assertThat(attachment(base, "tone-wav").mimeType()).isEqualTo("audio/wav");
        assertThat(attachment(base, "tone-wav").parentRef()).contains("playlist-host");
        RenderFixtures.Attachment song = attachment(base, "song-mp3");
        assertThat(song.mimeType()).isEqualTo("audio/mpeg");
        assertThat(song.tags()).containsOnlyKeys("artist", "album");
        assertThat(song.parentRef()).isEmpty();
        RenderFixtures.Attachment clipB = attachment(base, "clip-mp4b");
        assertThat(clipB.width()).isEqualTo(320);
        assertThat(clipB.height()).isEqualTo(240);
        assertThat(clipB.parentRef()).contains("playlist-draft");
        assertThat(base.users())
                .filteredOn(u -> u.ref().equals("reader"))
                .singleElement()
                .extracting(RenderFixtures.User::role)
                .isEqualTo("subscriber");
    }

    private static RenderFixtures.Attachment attachment(RenderFixtures fixtures, String ref) {
        return fixtures.attachments().stream()
                .filter(a -> a.ref().equals(ref))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void singularLoads() {
        RenderFixtures f = RenderFixtures.load("singular");
        assertThat(f.timezone()).isEqualTo("Europe/Paris");
        assertThat(f.permalinkStructure()).isEqualTo("/%year%/%monthnum%/%postname%/");
        assertThat(f.post("orphan").authorRef()).isEmpty();
        assertThat(f.post("modified").modifiedLocal()).contains("2026-02-02 09:30:00");
        assertThat(f.post("main").thumbnailRef()).contains("photo");
        assertThat(f.post("deadthumb").meta()).containsKey("_thumbnail_id");
        assertThat(f.attachments())
                .extracting(RenderFixtures.Attachment::mimeType)
                .containsExactly("image/jpeg", "image/png");
        assertThat(f.attachments().get(1).parentRef()).contains("main");
        assertThat(f.users().get(1).firstName()).isEqualTo("Bob");
        assertThat(f.user("bob").description()).startsWith("Bio <em>line</em>");
        assertThat(new HashSet<>(f.fixedIds().values())).hasSize(35);

        // the hosts of the post blocks: a custom type with an archive and a hierarchical taxonomy of its own
        assertThat(f.postTypes()).singleElement().satisfies(t -> {
            assertThat(t.name()).isEqualTo("book");
            assertThat(t.label()).isEqualTo("Book <i>Archives</i>");
            assertThat(t.hierarchical()).isFalse();
            assertThat(t.isPublic()).isTrue();
            assertThat(t.showInRest()).isTrue();
            assertThat(t.hasArchive()).contains("books");
        });
        assertThat(f.taxonomies()).singleElement().satisfies(t -> {
            assertThat(t.name()).isEqualTo("genre");
            assertThat(t.objectTypes()).containsExactly("book");
            assertThat(t.hierarchical()).isTrue();
            assertThat(t.isPublic()).isTrue();
            assertThat(t.showInRest()).isTrue();
        });
        assertThat(f.term("scifi").name()).isEqualTo("Sci & Fi");
        assertThat(f.term("scifi").parentRef()).contains("fiction");
        assertThat(f.post("dune").type()).isEqualTo("book");
        assertThat(f.post("dune").termRefs()).containsExactly("scifi");
        assertThat(f.post("nogenre").termRefs()).isEmpty();
        assertThat(f.post("emptybody").content()).isEmpty();
        assertThat(f.post("cdata").content()).contains("<p>a]]>b</p>");
        assertThat(f.post("secretimg").password()).contains("secret");
        assertThat(f.post("secretimg").content()).contains("<img src=\"http://example.org/secret.jpg\"/>");
        assertThat(f.post("inpass").content())
                .contains("<!-- wp:post-excerpt {\"excerptLength\":4} /-->")
                .contains("wp-image-{id:photo}");
        assertThat(f.post("pg_locked_root").status()).isEqualTo("private");
        assertThat(f.post("pg_locked_root").title()).isEqualTo("Grand & Co");
        assertThat(f.post("pg_under_locked").parentRef()).contains("pg_locked_root");
        assertThat(f.post("mutual_a").content()).endsWith("<!-- wp:post-content /-->");
        assertThat(f.post("mutual_b").content()).endsWith("<!-- wp:post-content /-->");
        // a user deleted without reassigning the post it wrote
        assertThat(f.user("gone").deleted()).isTrue();
        assertThat(f.post("ghostly").authorRef()).contains("gone");
        assertThat(f.fixedIds())
                .containsEntry("dune", 1030L)
                .containsEntry("nogenre", 1031L)
                .containsEntry("emptybody", 1032L)
                .containsEntry("cdata", 1033L)
                .containsEntry("secretimg", 1034L)
                .containsEntry("inpass", 1035L)
                .containsEntry("pg_locked_root", 1036L)
                .containsEntry("pg_under_locked", 1037L)
                .containsEntry("mutual_a", 1038L)
                .containsEntry("mutual_b", 1039L)
                .containsEntry("ghostly", 1040L);
        // every new post sits in 2025, before every date the other posts use
        assertThat(f.posts())
                .filteredOn(p -> p.id() >= 1030)
                .allMatch(p -> p.dateLocal().startsWith("2025-"));
        // and no two at the same moment, so no case depends on how equal dates are ordered
        assertThat(f.posts())
                .filteredOn(p -> p.id() >= 1030)
                .extracting(RenderFixtures.Post::dateLocal)
                .doesNotHaveDuplicates();
    }

    @Test
    void everyKindOfContent() {
        RenderFixtures f = RenderFixtures.load("org/quarkword/testing/wprenderparity/kinds.json");
        assertThat(f.posts())
                .extracting(RenderFixtures.Post::type)
                .containsExactly(
                        "page", "post", "wp_block", "wp_navigation", "wp_template_part", "wp_template", "book");
        RenderFixtures.Post header = f.post("header");
        assertThat(header.slug()).contains("header");
        assertThat(header.theme()).contains("twentytwentyfive");
        assertThat(header.area()).contains("header");
        assertThat(f.post("hello").authorRef()).contains("writer");
        assertThat(f.post("about").authorRef()).contains("admin");
        RenderFixtures.NavMenu menu = f.navMenus().get(0);
        assertThat(menu.locations()).containsExactly("primary");
        assertThat(menu.items())
                .extracting(RenderFixtures.MenuItem::ref)
                .containsExactly("item-about", "item-news", "item-out");
        assertThat(menu.items().get(1).parentRef()).contains("item-about");
        assertThat(menu.items().get(1).title()).isEmpty();
        assertThat(f.fixedIds())
                .containsEntry("item-out", 1010L)
                .containsEntry("logo", 1007L)
                .doesNotContainKey("news");
        assertThat(f.refs()).contains("primary", "news", "writer");
        assertThat(f.attachment("logo").caption()).isEqualTo("The <em>logo</em>");

        // Custom post types and taxonomies.
        assertThat(f.postTypes()).singleElement().satisfies(t -> {
            assertThat(t.name()).isEqualTo("book");
            assertThat(t.label()).isEqualTo("Books");
            assertThat(t.isPublic()).isTrue();
            assertThat(t.showInRest()).isTrue();
            assertThat(t.hierarchical()).isFalse();
            assertThat(t.rewrite()).contains("books-item");
            assertThat(t.hasArchive()).contains("books");
        });
        assertThat(f.taxonomies()).extracting(RenderFixtures.Taxonomy::name).containsExactly("genre", "shelf");
        RenderFixtures.Taxonomy shelf = f.taxonomies().get(1);
        assertThat(shelf.label()).isEqualTo("shelf");
        assertThat(shelf.isPublic()).isFalse();
        assertThat(shelf.showInRest()).isFalse();
        assertThat(shelf.objectTypes()).containsExactly("book", "post");
        assertThat(f.term("scifi").parentRef()).contains("fiction");
        assertThat(f.post("dune").type()).isEqualTo("book");
        assertThat(f.post("dune").termRefs()).containsExactly("scifi", "top");
        assertThat(f.allPostTypes()).contains("post", "book");

        // A deleted author.
        assertThat(f.user("gone").deleted()).isTrue();
        assertThat(f.post("dune").authorRef()).contains("gone");

        // Audio and video.
        assertThat(f.attachment("song").mimeType()).isEqualTo("audio/mpeg");
        assertThat(f.attachment("song").tags()).containsEntry("title", "Song").containsEntry("artist", "Band");
        assertThat(f.attachment("song").bytes()).startsWith((byte) 'I', (byte) 'D', (byte) '3');
        assertThat(f.attachment("clip").mimeType()).isEqualTo("video/mp4");
        assertThat(f.attachment("clip").width()).isEqualTo(640);
        assertThat(f.attachment("clip").height()).isEqualTo(360);
        assertThat(f.attachment("clip").bytes()).hasSizeGreaterThan(8);
        assertThat(f.attachment("tone").mimeType()).isEqualTo("audio/wav");
        assertThat(f.attachment("tone").bytes()).startsWith((byte) 'R', (byte) 'I', (byte) 'F', (byte) 'F');
    }

    @Test
    void refusesBrokenCustomContent() throws Exception {
        String kinds = FixtureJson.resource("org/quarkword/testing/wprenderparity/kinds.json");
        assertThat(RenderFixtures.parse(kinds, "kinds").post("dune").id()).isEqualTo(1011);
        refused(kinds, "/postTypes/0/name", "page", "WordPress's own");
        refused(kinds, "/postTypes/0/name", "a-very-long-post-type-name", "name");
        refused(kinds, "/postTypes/0/rewrite", "/books", "rewrite");
        refused(kinds, "/postTypes/0/public", "yes", "public");
        refused(kinds, "/taxonomies/0/name", "book", "also a post type");
        refused(kinds, "/taxonomies/0/name", "category", "WordPress's own");
        refused(kinds, "/taxonomies/0/objectTypes/0", "movie", "objectTypes");
        refused(kinds, "/taxonomies/1/objectTypes", new String[0], "objectTypes");
        refused(kinds, "/terms/4/parentRef", "fiction", "hierarchical");
        refused(kinds, "/terms/3/parentRef", "news", "same taxonomy");
        refused(kinds, "/posts/6/termRefs/0", "news", "not for book");
        refused(kinds, "/posts/1/termRefs/0", "fiction", "not for post");
        refused(kinds, "/posts/6/type", "movie", "type");
        refused(kinds, "/users/0/deleted", true, "not deleted");
        refused(kinds, "/attachments/1/tags", Map.of("lyrics", "x"), "ID3");
        refused(kinds, "/attachments/0/tags", Map.of("title", "x"), "ID3");
        refused(kinds, "/attachments/2/fixture", "mp4", "fixture");
        refused(kinds, "/attachments/2/fileName", "clip.mov", "fileName");
        refused(kinds, "/posts/6/id", 2000, "1999");
    }

    @Test
    void idPlaceholders() {
        RenderFixtures f = RenderFixtures.load("org/quarkword/testing/wprenderparity/kinds.json");
        Map<String, Long> side = new java.util.HashMap<>(f.fixedIds());
        side.put("news", 3L);
        side.put("writer", 2L);
        assertThat(RenderFixtures.resolveIds("[{id:news}] ?p={id:hello} {id:writer}", side))
                .isEqualTo("[3] ?p=1002 2");
        assertThat(RenderFixtures.resolveIds("{id: news} {id:} {id:news", side)).isEqualTo("{id: news} {id:} {id:news");
        assertThatThrownBy(() -> RenderFixtures.resolveIds("{id:nobody}", side))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nobody");
        // A string that is only a placeholder becomes the number; others are replaced inside the text.
        JsonNode options = RenderFixtures.resolveIds(JSON.valueToTree(f.options()), side);
        assertThat(options.get("page_on_front").isIntegralNumber()).isTrue();
        assertThat(options.get("page_on_front").asLong()).isEqualTo(1001);
        assertThat(options.get("default_category").asLong()).isEqualTo(3);
        assertThat(options.get("qw_note").asText()).isEqualTo("news is 3, about is 1001");
        assertThat(options.get("blogname").asText()).isEqualTo("A & B");
    }

    @Test
    void refusesBrokenFixtures() throws Exception {
        String good = """
                {"timezone":"UTC","permalinkStructure":"",
                 "users":[{"ref":"a","login":"a","role":"administrator","displayName":"A"}],
                 "terms":[{"ref":"c","taxonomy":"category","name":"C","slug":"c"}],
                 "posts":[{"ref":"p","id":1001,"title":"P","dateLocal":"2026-01-01 00:00:00","termRefs":["c"]}],
                 "attachments":[{"ref":"m","id":1002,"fixture":"gif:2x2","fileName":"m.gif","title":"M",
                   "dateLocal":"2026-01-01 00:00:00"}]}
                """;
        RenderFixtures ok = RenderFixtures.parse(good, "good");
        assertThat(ok.attachment("m").mimeType()).isEqualTo("image/gif");

        refused(good, "/unknownKey", "x", "unknown key unknownKey");
        refused(good, "/users/0/role", "editor", "first user");
        refused(good, "/users/0/role", "root", "role");
        refused(good, "/posts/0/id", 1000, "1001");
        refused(good, "/posts/0/id", 1002, "id 1002");
        refused(good, "/posts/0/ref", "c", "ref c");
        refused(good, "/posts/0/ref", "Bad Ref", "ref");
        refused(good, "/posts/0/type", "book", "type");
        refused(good, "/posts/0/status", "trash", "status");
        refused(good, "/posts/0/dateLocal", "2026-02-30 00:00:00", "dateLocal");
        refused(good, "/posts/0/termRefs/0", "m", "term");
        refused(good, "/posts/0/authorRef", "c", "user");
        refused(good, "/posts/0/parentRef", "p", "itself");
        refused(good, "/posts/0/thumbnailRef", "p", "attachment");
        refused(good, "/posts/0/format", "poem", "format");
        refused(good, "/posts/0/content", "{id:ghost}", "ghost");
        refused(good, "/posts/0/menuOrder", "1", "menuOrder");
        refused(good, "/posts/0/sticky", "yes", "sticky");
        refused(good, "/posts/0/theme", "twentytwentyfive", "theme");
        refused(good, "/terms/0/taxonomy", "genre", "taxonomy");
        refused(good, "/terms/0/parentRef", "c", "itself");
        refused(good, "/attachments/0/fixture", "jpeg:0x10", "fixture");
        refused(good, "/attachments/0/fixture", "svg:1x1", "fixture");
        refused(good, "/attachments/0/fileName", "a/m.gif", "fileName");
        refused(good, "/attachments/0/fileName", "m.png", "fileName");
        refused(good, "/permalinkStructure", "%postname%", "permalinkStructure");
        refused(good, "/timezone", "", "timezone");
        refused(good, "/options", "x", "options");
        refused("[]", "", null, "object");
        refused("{", "", null, "JSON");
    }

    @Test
    void refusesBrokenStructure() {
        String cyclic = """
                {"timezone":"UTC","permalinkStructure":"",
                 "users":[{"ref":"a","login":"a","role":"administrator","displayName":"A"}],
                 "posts":[{"ref":"p","id":1001,"type":"page","dateLocal":"2026-01-01 00:00:00","parentRef":"q"},
                          {"ref":"q","id":1002,"type":"page","dateLocal":"2026-01-01 00:00:00","parentRef":"p"}]}
                """;
        assertThatThrownBy(() -> RenderFixtures.parse(cyclic, "cyclic"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cycle");
        String template = """
                {"timezone":"UTC","permalinkStructure":"",
                 "users":[{"ref":"a","login":"a","role":"administrator","displayName":"A"}],
                 "posts":[{"ref":"t","id":1001,"type":"wp_template","dateLocal":"2026-01-01 00:00:00"}]}
                """;
        assertThatThrownBy(() -> RenderFixtures.parse(template, "template"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("theme");
        String sticky = """
                {"timezone":"UTC","permalinkStructure":"",
                 "users":[{"ref":"a","login":"a","role":"administrator","displayName":"A"}],
                 "posts":[{"ref":"t","id":1001,"type":"page","sticky":true,"dateLocal":"2026-01-01 00:00:00"}]}
                """;
        assertThatThrownBy(() -> RenderFixtures.parse(sticky, "sticky"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("sticky");
        String menu = """
                {"timezone":"UTC","permalinkStructure":"",
                 "users":[{"ref":"a","login":"a","role":"administrator","displayName":"A"}],
                 "navMenus":[{"ref":"m","name":"M","items":[{"ref":"i","id":1001,"url":"/x","objectRef":"a"}]}]}
                """;
        assertThatThrownBy(() -> RenderFixtures.parse(menu, "menu"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("url or objectRef");
        assertThatThrownBy(() -> RenderFixtures.load("missing"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("missing");
        assertThatThrownBy(() -> RenderFixtures.parse("{\"timezone\":\"UTC\",\"permalinkStructure\":\"\"}", "nobody"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("user");
    }

    private static void refused(String json, String pointer, Object value, String message) throws Exception {
        String text = json;
        if (value != null) {
            JsonNode tree = JSON.readTree(json);
            int slash = pointer.lastIndexOf('/');
            JsonNode parent = tree.at(pointer.substring(0, slash));
            String key = pointer.substring(slash + 1);
            if (parent.isArray()) {
                ((com.fasterxml.jackson.databind.node.ArrayNode) parent)
                        .set(Integer.parseInt(key), JSON.valueToTree(value));
            } else {
                ((ObjectNode) parent).set(key, JSON.valueToTree(value));
            }
            text = JSON.writeValueAsString(tree);
        }
        String input = text;
        assertThatThrownBy(() -> RenderFixtures.parse(input, "test"))
                .as("%s = %s", pointer, value)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(message);
    }

    @Test
    void patternsAreRead() throws Exception {
        String two = """
                {"timezone":"UTC","permalinkStructure":"",
                 "users":[{"ref":"a","login":"a","role":"administrator","displayName":"A"}],
                 "patterns":[{"name":"qw-test/one","title":"One","content":"<!-- wp:paragraph --><p>1</p><!-- /wp:paragraph -->"},
                             {"name":"qw-test/two","title":"Two","content":""}]}
                """;
        RenderFixtures f = RenderFixtures.parse(two, "two");
        assertThat(f.patterns())
                .containsExactly(
                        new RenderFixtures.Pattern(
                                "qw-test/one", "One", "<!-- wp:paragraph --><p>1</p><!-- /wp:paragraph -->"),
                        new RenderFixtures.Pattern("qw-test/two", "Two", ""));
        assertThat(RenderFixtures.parse("""
                {"timezone":"UTC","permalinkStructure":"",
                 "users":[{"ref":"a","login":"a","role":"administrator","displayName":"A"}]}
                """, "none").patterns()).isEmpty();

        refused(two, "/patterns/0/name", null, "test.patterns[0].name: is required", p -> p.remove("name"));
        refused(two, "/patterns/1/name", "qw-test/one", "test.patterns[1].name: qw-test/one is registered twice");
        refused(two, "/patterns/0/content", 5, "test.patterns[0].content: must be a string");
        refused(two, "/patterns/0/title", null, "test.patterns[0].title: is required", p -> p.remove("title"));
        refused(two, "/patterns/0/name", "", "test.patterns[0].name: must be <namespace>/<name>");
        refused(two, "/patterns/0/name", "Qw Test/One", "test.patterns[0].name: must be <namespace>/<name>");
        refused(two, "/patterns/0/name", "one", "test.patterns[0].name: must be <namespace>/<name>");
        refused(two, "/patterns/0/name", "qw-test/", "test.patterns[0].name: must be <namespace>/<name>");
        refused(two, "/patterns/0/content", "{id:a}", "test.patterns[0].content: no {id:<ref>} placeholder");
        refused(two, "/patterns/0/slug", "x", "test.patterns[0]: unknown key slug");
        refused(two, "/patterns", "x", "test.patterns: must be an array of objects");
    }

    /** {@link #refused(String, String, Object, String)} with the object holding {@code pointer} edited by {@code edit}. */
    private static void refused(
            String json, String pointer, Object value, String message, java.util.function.Consumer<ObjectNode> edit)
            throws Exception {
        JsonNode tree = JSON.readTree(json);
        edit.accept((ObjectNode) tree.at(pointer.substring(0, pointer.lastIndexOf('/'))));
        String input = JSON.writeValueAsString(tree);
        assertThatThrownBy(() -> RenderFixtures.parse(input, "test"))
                .as("%s", pointer)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(message);
    }

    @Test
    void metaKeysAreRead() throws Exception {
        String two = """
                {"timezone":"UTC","permalinkStructure":"",
                 "users":[{"ref":"a","login":"a","role":"administrator","displayName":"A"}],
                 "metaKeys":[{"key":"qw_one","subtype":"post","type":"string","single":true,"showInRest":true,
                              "default":"Def"},
                             {"key":"qw_two","subtype":""}]}
                """;
        RenderFixtures f = RenderFixtures.parse(two, "two");
        assertThat(f.metaKeys())
                .containsExactly(
                        new RenderFixtures.MetaKey(
                                "qw_one", "post", "string", true, true, Optional.of(JSON.readTree("\"Def\""))),
                        new RenderFixtures.MetaKey("qw_two", "", "string", false, false, Optional.empty()));
        assertThat(RenderFixtures.parse("""
                {"timezone":"UTC","permalinkStructure":"",
                 "users":[{"ref":"a","login":"a","role":"administrator","displayName":"A"}]}
                """, "none").metaKeys()).isEmpty();

        refused(two, "/metaKeys/0/key", null, "test.metaKeys[0].key: is required", k -> k.remove("key"));
        refused(two, "/metaKeys/0/key", "", "test.metaKeys[0].key: must not be empty or \"0\"");
        refused(two, "/metaKeys/0/key", "0", "test.metaKeys[0].key: must not be empty or \"0\"");
        refused(two, "/metaKeys/0/key", 5, "test.metaKeys[0].key: must be a string");
        refused(two, "/metaKeys/0/type", "array", "test.metaKeys[0].type: must be one of");
        refused(two, "/metaKeys/0/type", "text", "test.metaKeys[0].type: must be one of");
        refused(two, "/metaKeys/0/subtype", "book", "test.metaKeys[0].subtype: must be \"\" or a post type");
        refused(two, "/metaKeys/0/single", "yes", "test.metaKeys[0].single: must be true or false");
        refused(two, "/metaKeys/0/single", 1, "test.metaKeys[0].single: must be true or false");
        refused(two, "/metaKeys/0/showInRest", "true", "test.metaKeys[0].showInRest: must be true or false");
        refused(two, "/metaKeys/0/default", List.of("a"), "test.metaKeys[0].default: must be a string");
        refused(two, "/metaKeys/0/default", 5, "test.metaKeys[0].default: must be a string");
        refused(two, "/metaKeys/0/label", "x", "test.metaKeys[0]: unknown key label");
        refused(two, "/metaKeys", "x", "test.metaKeys: must be an array of objects");
        // a key registered twice for one type, or both for every type and for one type, as QuarkWord refuses it
        refused(
                two,
                "/metaKeys/1/key",
                "qw_one",
                "test.metaKeys[1].key: qw_one is registered for every type and for post");
        refused(two, "/metaKeys/1/key", null, "test.metaKeys[1].key: qw_one is registered twice for post", k -> {
            k.put("key", "qw_one");
            k.put("subtype", "post");
        });
        refused(two, "/metaKeys/0/key", null, "test.metaKeys[1].key: qw_two is registered twice for every type", k -> {
            k.put("key", "qw_two");
            k.put("subtype", "");
        });
    }

    @Test
    void baseMetaKeys() {
        assertThat(RenderFixtures.load("base").metaKeys())
                .extracting(
                        RenderFixtures.MetaKey::key,
                        RenderFixtures.MetaKey::subtype,
                        RenderFixtures.MetaKey::single,
                        RenderFixtures.MetaKey::showInRest,
                        k -> k.defaultValue().map(JsonNode::textValue).orElse(null))
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("qw_pub", "post", true, true, null),
                        org.assertj.core.groups.Tuple.tuple("qw_hidden", "post", true, false, null),
                        org.assertj.core.groups.Tuple.tuple("_qw_prot", "post", true, true, null),
                        org.assertj.core.groups.Tuple.tuple("qw_pageonly", "page", true, true, null),
                        org.assertj.core.groups.Tuple.tuple("qw_every", "", true, true, null),
                        org.assertj.core.groups.Tuple.tuple("qw_url", "post", true, true, null),
                        org.assertj.core.groups.Tuple.tuple("qw_multi", "post", false, true, null),
                        org.assertj.core.groups.Tuple.tuple("qw_dflt", "post", true, true, "Def"));
        assertThat(RenderFixtures.load("base").metaKeys())
                .allMatch(k -> k.type().equals("string"));
    }

    @Test
    void basePatterns() {
        assertThat(RenderFixtures.load("base").patterns())
                .containsExactly(
                        new RenderFixtures.Pattern(
                                "qw-test/greeting",
                                "Greeting",
                                "<!-- wp:paragraph -->\n<p>\"Hi\" -- :)</p>\n<!-- /wp:paragraph -->"),
                        new RenderFixtures.Pattern(
                                "qw-test/ring-a",
                                "Ring A",
                                "<!-- wp:paragraph -->\n<p>a</p>\n<!-- /wp:paragraph -->\n\n"
                                        + "<!-- wp:pattern {\"slug\":\"qw-test/ring-b\"} /-->"),
                        new RenderFixtures.Pattern(
                                "qw-test/ring-b",
                                "Ring B",
                                "<!-- wp:paragraph -->\n<p>b</p>\n<!-- /wp:paragraph -->\n\n"
                                        + "<!-- wp:pattern {\"slug\":\"qw-test/ring-a\"} /-->"));
    }

    @Test
    void optionalFieldsDefault() {
        RenderFixtures f = RenderFixtures.load("base");
        RenderFixtures.Post parent = f.post("parent");
        assertThat(parent.status()).isEqualTo("publish");
        assertThat(parent.excerpt()).isEmpty();
        assertThat(parent.password()).isEqualTo(Optional.empty());
        assertThat(parent.termRefs()).isEmpty();
        assertThat(parent.meta()).isEmpty();
        assertThat(parent.modifiedLocal()).isEmpty();
        assertThat(f.user("bob").email()).isEmpty();
        assertThat(f.term("news").description()).isEqualTo("News desc line one.\n\nSecond para & more.");
    }
}
