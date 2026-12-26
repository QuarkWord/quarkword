package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.ForbiddenException;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.UserId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.PostImports.MetaEntry;
import org.quarkword.posts.PostLookups;
import org.quarkword.posts.PostSaved;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTextReplaced;
import org.quarkword.posts.Posts;
import org.quarkword.posts.SaveFilters;
import org.quarkword.posts.StickyChanged;

/**
 * The importer's writes below the posts service: meta of any key, sticky on any post, and the parent and text
 * backfills, which leave the modification date alone and fire no save event (so no revision is made).
 */
class PostImportsDbTest {

    @ApplicationScoped
    static class Recorder {
        final List<String> seen = new CopyOnWriteArrayList<>();

        /** Read through methods: the injected client proxy does not share the bean's fields. */
        List<String> seen() {
            return seen;
        }

        void clear() {
            seen.clear();
        }

        void saved(@Observes PostSaved event) {
            seen.add("saved " + event.post().id().value());
        }

        void sticky(@Observes StickyChanged event) {
            seen.add("sticky " + event.id().value() + "=" + event.sticky());
        }

        final List<String> replaced = new CopyOnWriteArrayList<>();

        List<String> replaced() {
            return replaced;
        }

        void replaced(@Observes PostTextReplaced event) {
            replaced.add(event.post().value() + " " + event.type() + " site "
                    + event.site().value());
        }
    }

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(PostImportsDbTest.class, Recorder.class);

    static final LocalDateTime DATE = LocalDateTime.parse("2020-01-02T03:04:05");

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    @Inject
    PostImports imports;

    @Inject
    PostLookups lookups;

    @Inject
    Recorder recorder;

    UserId admin;
    UserId editor;
    UserId contributor;

    @BeforeEach
    void setUp() {
        admin = TestData.memberOfMain(dataSource, "administrator");
        editor = TestData.memberOfMain(dataSource, "editor");
        contributor = TestData.memberOfMain(dataSource, "contributor");
    }

    private <T> T asAdmin(Callable<T> work) throws Exception {
        return Identities.onSite(TestData.MAIN, Identities.user(admin), work);
    }

    private void asAdmin(Runnable work) throws Exception {
        asAdmin(() -> {
            work.run();
            return null;
        });
    }

    private PostSnapshot post(PostChanges.Builder changes) throws Exception {
        return asAdmin(() -> posts.create(changes.date(DATE).build()));
    }

    private PostSnapshot post(String type, String title) throws Exception {
        return post(PostChanges.builder().type(type).title(title).status("publish"));
    }

    private PostSnapshot find(PostId id) throws Exception {
        return asAdmin(() -> posts.find(id).orElseThrow());
    }

    private static MetaEntry entry(String key, String value) {
        return new MetaEntry(key, TextNode.valueOf(value));
    }

    private static List<JsonNode> texts(String... values) {
        return List.of(values).stream()
                .map(value -> (JsonNode) TextNode.valueOf(value))
                .toList();
    }

    @Test
    void protectedMetaIsAddedInOrderWithDuplicates() throws Exception {
        PostSnapshot hello = post(
                PostChanges.builder().type("post").slug("hello").title("Hello").status("publish"));
        int added = asAdmin(() -> imports.addMeta(
                hello.id(), List.of(entry("_wp_old_slug", "old-hello"), entry("dup", "1"), entry("dup", "1")), false));
        assertThat(added).isEqualTo(3);
        PostSnapshot stored = find(hello.id());
        assertThat(stored.meta("dup")).containsExactlyElementsOf(texts("1", "1"));
        assertThat(stored.meta("_wp_old_slug")).containsExactlyElementsOf(texts("old-hello"));
        // the old slug is read as the old-slug redirects read it
        assertThat(asAdmin(() -> lookups.firstByOldSlug("post", "old-hello", PostLookups.DateParts.NONE)))
                .contains(hello.id());
        assertThat(stored.modifiedAt()).isEqualTo(hello.modifiedAt());
    }

    @Test
    void skipIdenticalAddsOnlyNewValues() throws Exception {
        PostSnapshot post = post("post", "Twice");
        List<MetaEntry> rows = List.of(entry("_wp_old_slug", "old-twice"), entry("dup", "1"), entry("dup", "1"));
        asAdmin(() -> imports.addMeta(post.id(), rows, true));
        List<MetaEntry> again =
                List.of(entry("_wp_old_slug", "old-twice"), entry("dup", "1"), entry("dup", "1"), entry("x", "2"));
        assertThat(asAdmin(() -> imports.addMeta(post.id(), again, true))).isEqualTo(1);
        PostSnapshot stored = find(post.id());
        // the rows of one call are compared with the values held before it: the file's own duplicates are kept
        assertThat(stored.meta("dup")).containsExactlyElementsOf(texts("1", "1"));
        assertThat(stored.meta("_wp_old_slug")).containsExactlyElementsOf(texts("old-twice"));
        assertThat(stored.meta("x")).containsExactlyElementsOf(texts("2"));
        // without the option every row is added again, as WordPress's importer adds it
        assertThat(asAdmin(() -> imports.addMeta(post.id(), rows, false))).isEqualTo(3);
        assertThat(find(post.id()).meta("dup")).hasSize(4);
    }

    @Test
    void skipIdenticalComparesValuesAsWordPressStoresThem() throws Exception {
        PostSnapshot post = post("post", "Stored text");
        asAdmin(() -> imports.addMeta(
                post.id(), List.of(entry("n", "1"), new MetaEntry("b", BooleanNode.TRUE), entry("d", "1.5")), false));
        // WordPress stores every value as text: the number 1 is "1", true is "1", and 1.5 is "1.5"
        assertThat(asAdmin(() -> imports.addMeta(
                        post.id(),
                        List.of(
                                new MetaEntry("n", IntNode.valueOf(1)),
                                entry("b", "1"),
                                new MetaEntry("d", DoubleNode.valueOf(1.5)),
                                new MetaEntry("n", IntNode.valueOf(2))),
                        true)))
                .isEqualTo(1);
        assertThat(find(post.id()).meta("n")).containsExactly(TextNode.valueOf("1"), IntNode.valueOf(2));
    }

    @Test
    void registeredKeysAreSanitizedForTheCaller() throws Exception {
        // an administrator whose own entry denies unfiltered_html, as a site administrator of a network is
        UserId filtered = TestData.profile(dataSource, "filtered");
        Jdbc.update(
                dataSource,
                "insert into qw_site_membership (site_id, user_id, roles, capabilities) values (?, ?, " + TestDb.json()
                        + ", " + TestDb.json() + ")",
                TestData.MAIN.value(),
                filtered.value(),
                "[\"administrator\"]",
                "{\"unfiltered_html\": false}");
        String footnotes = "[{\"content\":\"<script>alert(1)</script><a onclick=\\\"x()\\\">n</a>\",\"id\":\"a\"}]";
        PostSnapshot post = post("post", "Footnotes");
        Identities.onSite(
                TestData.MAIN,
                Identities.user(filtered),
                () -> imports.addMeta(
                        post.id(),
                        List.of(entry("footnotes", footnotes), entry("_other", "<script>x</script>")),
                        false));
        PostSnapshot stored = find(post.id());
        // WordPress 7.1.3 stores [{"id":"a","content":"alert(1)<a>n<\/a>"}] for the same caller
        assertThat(stored.meta("footnotes"))
                .containsExactly(TextNode.valueOf("[{\"id\":\"a\",\"content\":\"alert(1)<a>n<\\/a>\"}]"));
        // a key nobody registered is stored as given, as WordPress stores it
        assertThat(stored.meta("_other")).containsExactlyElementsOf(texts("<script>x</script>"));
        // a caller with unfiltered_html keeps the footnotes as given
        PostSnapshot kept = post("post", "Footnotes kept");
        asAdmin(() -> imports.addMeta(kept.id(), List.of(entry("footnotes", footnotes)), false));
        assertThat(find(kept.id()).meta("footnotes")).containsExactlyElementsOf(texts(footnotes));
        // the pattern sync status is a text field
        PostSnapshot pattern = post("wp_block", "Pattern");
        asAdmin(() -> imports.replaceMeta(pattern.id(), "wp_pattern_sync_status", texts(" <b>unsynced</b> ")));
        assertThat(find(pattern.id()).meta("wp_pattern_sync_status")).containsExactlyElementsOf(texts("unsynced"));
    }

    @Test
    void filteredForcesTheSaveFiltersForTheWork() throws Exception {
        // an administrator of a single site: nothing this caller saves is filtered
        String title = "T <script>alert(1)</script><b onclick=\"x()\">bold</b>";
        String content = "<!-- wp:paragraph {\"style\":{\"css\":\"color:red\"}} -->\n<p onclick=\"x()\">c</p>\n"
                + "<!-- /wp:paragraph -->\n<script>alert(1)</script>";
        String excerpt = "E <script>alert(1)</script>";
        String footnotes =
                "[{\"id\":\"A1 b\",\"content\":\"note <script>alert(1)</script><b onclick=\\\"x()\\\">b</b>\"}]";
        PostChanges.Builder changes = PostChanges.builder()
                .title(title)
                .content(content)
                .excerpt(excerpt)
                .password("pw<script>")
                .status("publish")
                .date(DATE);
        PostSnapshot plain = asAdmin(() -> posts.create(changes.build()));
        assertThat(plain.title()).isEqualTo(title);
        assertThat(plain.content()).isEqualTo(content);

        // inside the forced filters every save is filtered, as WordPress filters an import in a network
        PostSnapshot forced = asAdmin(() -> imports.filtered(() -> {
            assertThat(imports.saveFilters()).isEqualTo(new SaveFilters(true, true));
            PostSnapshot created = posts.create(changes.build());
            imports.addMeta(
                    created.id(), List.of(entry("footnotes", footnotes), entry("other", "<script>x</script>")), false);
            // a nested call keeps the filters, and leaves them on when it ends
            assertThat(imports.filtered(() -> imports.saveFilters().kses())).isTrue();
            assertThat(imports.saveFilters().kses()).isTrue();
            // the duplicate check compares the title as these saves store it
            assertThat(lookups.exists(TestData.MAIN, title, Optional.of(DATE), "post"))
                    .contains(created.id());
            return created;
        }));
        PostSnapshot stored = find(forced.id());
        assertThat(stored.title()).isEqualTo("T alert(1)<b>bold</b>");
        // the block's custom CSS goes although the caller holds edit_css
        assertThat(stored.content()).isEqualTo("<!-- wp:paragraph -->\n<p>c</p>\n<!-- /wp:paragraph -->\nalert(1)");
        assertThat(stored.excerpt()).isEqualTo("E alert(1)");
        // WordPress 7.1.3 stores this for a forced import of the same value
        assertThat(stored.meta("footnotes"))
                .containsExactly(TextNode.valueOf("[{\"id\":\"a1b\",\"content\":\"note alert(1)<b>b<\\/b>\"}]"));
        // what the filters do not reach: any other meta value, and the password
        assertThat(stored.meta("other")).containsExactlyElementsOf(texts("<script>x</script>"));
        assertThat(stored.password()).isEqualTo("pw<script>");

        // the filters end with the work: the caller's saves are its own again, the lookup too
        assertThat(asAdmin(() -> imports.saveFilters())).isEqualTo(SaveFilters.NONE);
        PostSnapshot after =
                asAdmin(() -> posts.create(changes.title(title + " after").build()));
        assertThat(after.content()).isEqualTo(content);
        assertThat(asAdmin(() -> lookups.exists(TestData.MAIN, title, Optional.of(DATE), "post")))
                .contains(plain.id());
        // also when the work throws
        assertThatThrownBy(() -> asAdmin(() -> imports.filtered(() -> {
                    throw new IllegalStateException("stopped");
                })))
                .isInstanceOf(IllegalStateException.class);
        assertThat(asAdmin(() -> imports.saveFilters())).isEqualTo(SaveFilters.NONE);
    }

    @Test
    void forcingTheFiltersNeedsTheImportCapability() throws Exception {
        assertThatThrownBy(() ->
                        Identities.onSite(TestData.MAIN, Identities.user(editor), () -> imports.filtered(() -> "work")))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("import");
        assertThatThrownBy(() -> Identities.onSite(TestData.MAIN, Identities.user(editor), imports::saveFilters))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("import");
        // an editor's own saves are unfiltered on a single site, and stay so
        PostSnapshot post = Identities.onSite(
                TestData.MAIN,
                Identities.user(editor),
                () -> posts.create(PostChanges.builder()
                        .title("By an editor")
                        .content("<script>x</script>")
                        .build()));
        assertThat(post.content()).isEqualTo("<script>x</script>");
    }

    @Test
    void emptyAndZeroKeysAreSkipped() throws Exception {
        PostSnapshot post = post("post", "Keys");
        assertThat(asAdmin(() ->
                        imports.addMeta(post.id(), List.of(entry("", "a"), entry("0", "b"), entry("k", "c")), false)))
                .isEqualTo(1);
        assertThat(find(post.id()).meta()).containsOnlyKeys("k");
    }

    @Test
    void replaceMetaReplacesEveryValueOfAnyKey() throws Exception {
        PostSnapshot post = post("post", "Featured");
        asAdmin(() -> imports.addMeta(
                post.id(),
                List.of(entry("_thumbnail_id", "10"), entry("_thumbnail_id", "10"), entry("a", "1")),
                false));
        asAdmin(() ->
                imports.replaceMeta(post.id(), "_thumbnail_id", List.of(IntNode.valueOf(12), IntNode.valueOf(12))));
        assertThat(find(post.id()).meta("_thumbnail_id")).containsExactly(IntNode.valueOf(12), IntNode.valueOf(12));
        asAdmin(() -> imports.replaceMeta(post.id(), "_thumbnail_id", List.of()));
        assertThat(find(post.id()).meta()).containsOnlyKeys("a");
    }

    @Test
    void stickOnAPageAndAPasswordPost() throws Exception {
        PostSnapshot page = post("page", "Sticky page");
        PostSnapshot locked = post(PostChanges.builder()
                .type("post")
                .title("Locked")
                .status("publish")
                .password("secret"));
        recorder.clear();
        asAdmin(() -> imports.stick(page.id()));
        asAdmin(() -> imports.stick(locked.id()));
        asAdmin(() -> imports.stick(locked.id()));
        assertThat(find(page.id()).sticky()).isTrue();
        assertThat(find(locked.id()).sticky()).isTrue();
        assertThat(find(locked.id()).password()).isEqualTo("secret");
        assertThat(recorder.seen())
                .containsExactly(
                        "sticky " + page.id().value() + "=true",
                        "sticky " + locked.id().value() + "=true");
        // a sticky page can be unstuck again
        assertThat(asAdmin(() -> posts.unstick(page.id()))).isTrue();
        assertThat(find(page.id()).sticky()).isFalse();
    }

    @Test
    void setParentWritesNoRevision() throws Exception {
        PostSnapshot parent = post("page", "Parent");
        PostSnapshot child = post("page", "Child");
        recorder.clear();
        asAdmin(() -> imports.setParent(child.id(), parent.id()));
        PostSnapshot stored = find(child.id());
        assertThat(stored.parent()).contains(parent.id());
        assertThat(stored.modifiedAt()).isEqualTo(child.modifiedAt());
        // no save event: the revisions module makes revisions from save events only
        assertThat(recorder.seen()).isEmpty();
    }

    @Test
    void aParentOfAnotherSiteIsRefused() throws Exception {
        PostSnapshot child = post("page", "Orphan");
        PostId elsewhere = TestData.post(dataSource, TestData.site(dataSource), "page", "publish", "far", "Far");
        assertThatThrownBy(() -> asAdmin(() -> imports.setParent(child.id(), elsewhere)))
                .isInstanceOf(PostException.class)
                .extracting(error -> ((PostException) error).code())
                .isEqualTo("invalid_parent");
        assertThat(find(child.id()).parent()).isEmpty();
    }

    @Test
    void replaceTextKeepsScriptsAndModified() throws Exception {
        PostSnapshot post = post(PostChanges.builder()
                .type("post")
                .title("Script")
                .content("before")
                .status("publish")
                .author(contributor.value()));
        recorder.clear();
        asAdmin(() -> imports.replaceText(post.id(), "<script>x</script><p onclick=\"y\">z</p>", "<script>e</script>"));
        PostSnapshot stored = find(post.id());
        assertThat(stored.content()).isEqualTo("<script>x</script><p onclick=\"y\">z</p>");
        assertThat(stored.excerpt()).isEqualTo("<script>e</script>");
        assertThat(stored.modifiedAt()).isEqualTo(post.modifiedAt());
        assertThat(recorder.seen()).isEmpty();
    }

    @Test
    void replaceTextAnnouncesOnlyAChange() throws Exception {
        PostSnapshot post = post(PostChanges.builder()
                .type("page")
                .title("Backfilled")
                .content("before")
                .excerpt("short")
                .status("publish"));
        recorder.replaced().clear();
        // the same texts: written, not announced
        asAdmin(() -> imports.replaceText(post.id(), "before", "short"));
        assertThat(recorder.replaced()).isEmpty();
        // a new content, then a new excerpt: each announced once, with the post's type
        asAdmin(() -> imports.replaceText(post.id(), "after", "short"));
        assertThat(recorder.replaced()).containsExactly(post.id().value() + " page site 1");
        asAdmin(() -> imports.replaceText(post.id(), "after", "longer"));
        assertThat(recorder.replaced())
                .containsExactly(post.id().value() + " page site 1", post.id().value() + " page site 1");
        // a refused call announces nothing
        recorder.replaced().clear();
        assertThatThrownBy(() -> Identities.onSite(TestData.MAIN, Identities.user(contributor), () -> {
                    imports.replaceText(post.id(), "refused", "refused");
                    return null;
                }))
                .isInstanceOf(ForbiddenException.class);
        assertThat(recorder.replaced()).isEmpty();
        assertThat(find(post.id()).content()).isEqualTo("after");
    }

    @Test
    void withoutImportCapabilityRefused() throws Exception {
        PostSnapshot post = post("post", "Guarded");
        PostSnapshot parent = post("post", "Guard parent");
        List<Callable<Object>> writes = List.of(
                () -> imports.addMeta(post.id(), List.of(entry("a", "1")), false),
                () -> {
                    imports.replaceMeta(post.id(), "a", texts("2"));
                    return null;
                },
                () -> {
                    imports.stick(post.id());
                    return null;
                },
                () -> {
                    imports.setParent(post.id(), parent.id());
                    return null;
                },
                () -> {
                    imports.replaceText(post.id(), "c", "e");
                    return null;
                });
        for (Callable<Object> write : writes) {
            assertThatThrownBy(() -> Identities.onSite(TestData.MAIN, Identities.user(editor), write))
                    .isInstanceOf(ForbiddenException.class)
                    .hasMessageContaining("import");
        }
        PostSnapshot stored = find(post.id());
        assertThat(stored.meta()).isEmpty();
        assertThat(stored.sticky()).isFalse();
        assertThat(stored.parent()).isEmpty();
        assertThat(stored.content()).isEqualTo(post.content());
    }

    @Test
    void aPostOfAnotherSiteIsInvalid() throws Exception {
        PostId elsewhere = TestData.post(dataSource, TestData.site(dataSource), "post", "publish", "far", "Far");
        assertThatThrownBy(() -> asAdmin(() -> imports.addMeta(
                        elsewhere, List.of(new MetaEntry("a", JsonNodeFactory.instance.textNode("1"))), false)))
                .isInstanceOf(PostException.class)
                .extracting(error -> ((PostException) error).code())
                .isEqualTo("invalid_post");
        assertThatThrownBy(() -> asAdmin(() -> imports.stick(elsewhere)))
                .isInstanceOf(PostException.class)
                .extracting(error -> ((PostException) error).code())
                .isEqualTo("invalid_post");
    }
}
