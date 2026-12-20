package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermImports;
import org.quarkword.taxonomy.TermMeta;
import org.quarkword.taxonomy.TermMetaKey;
import org.quarkword.taxonomy.TermMetaKeyProvider;
import org.quarkword.taxonomy.TermUpdated;
import org.quarkword.taxonomy.Terms;

/**
 * Term meta through {@link TermMeta} (the caller's capabilities, protected keys for the system only) and through
 * {@link TermImports} (the {@code import} capability, every key), registered sanitizers on both paths, and the parent
 * backfill of an import.
 */
class TermMetaDbTest {

    static final ObjectMapper JSON = new ObjectMapper();

    @Taxonomy(key = "genre", objectTypes = "post", hierarchical = true)
    static class Genre {}

    @Taxonomy(key = "secret", objectTypes = "post", publicly = false)
    static class Secret {}

    /** Two registered keys: one for genres only, one for every taxonomy. */
    @ApplicationScoped
    static class Keys implements TermMetaKeyProvider {

        @Override
        public List<TermMetaKey> termMetaKeys() {
            return List.of(
                    new TermMetaKey(
                            "shout",
                            "genre",
                            (value, context) -> TextNode.valueOf(
                                    value.asText().toUpperCase(Locale.ROOT) + "/" + context.taxonomy())),
                    new TermMetaKey(
                            "trimmed",
                            "",
                            (value, context) -> TextNode.valueOf(value.asText().strip())));
        }
    }

    /** The parents of every term update announced: "term:before>after", 0 for none. */
    @ApplicationScoped
    static class Updates {
        final List<String> seen = new CopyOnWriteArrayList<>();

        List<String> seen() {
            return seen;
        }

        void updated(@Observes TermUpdated event) {
            seen.add(event.after().id().value() + ":" + parent(event.before().parent()) + ">"
                    + parent(event.after().parent()));
        }

        private static long parent(Optional<TermId> parent) {
            return parent.map(TermId::value).orElse(0L);
        }
    }

    @RegisterExtension
    static final QuarkusExtensionTest app =
            TaxonomyApp.multisite(TermMetaDbTest.class, Genre.class, Secret.class, Keys.class, Updates.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    TermMeta meta;

    @Inject
    TermImports imports;

    @Inject
    Terms terms;

    @Inject
    Updates updates;

    private SiteId site;
    private SecurityIdentity admin;
    private SecurityIdentity editor;
    private SecurityIdentity author;
    private TermId rock;

    @BeforeEach
    void newSite() {
        site = TestData.site(dataSource);
        admin = member("administrator");
        editor = member("editor");
        author = member("author");
        rock = TestData.term(dataSource, site, "genre", "Rock", "rock", null);
        updates.seen().clear();
    }

    private SecurityIdentity member(String role) {
        var user = TestData.profile(dataSource, role);
        TestData.member(dataSource, site, user, "[\"" + role + "\"]");
        return Identities.user(user);
    }

    private <T> T as(SecurityIdentity identity, Callable<T> work) throws Exception {
        return Identities.onSite(site, identity, work);
    }

    private static JsonNode json(String text) throws Exception {
        return JSON.readTree(text);
    }

    private static TermImports.MetaEntry entry(String key, JsonNode value) {
        return new TermImports.MetaEntry(key, value);
    }

    private Map<String, List<JsonNode>> all(TermId term) throws Exception {
        return as(Identities.system(), () -> meta.all(term));
    }

    private Long parentOf(TermId term) {
        List<String> parent = Jdbc.strings(dataSource, "select parent_id from qw_term where id = ?", term.value());
        return parent.get(0) == null ? null : Long.valueOf(parent.get(0));
    }

    @Test
    void addAndReadKeepsOrderAndJson() throws Exception {
        assertThat(as(admin, () -> meta.add(rock, "obj", json("{\"date\":\"2020-01-01\"}"), false)))
                .isTrue();
        assertThat(as(admin, () -> meta.add(rock, "color", TextNode.valueOf("red"), false)))
                .isTrue();
        assertThat(as(admin, () -> meta.add(rock, "obj", IntNode.valueOf(2), false)))
                .isTrue();
        Map<String, List<JsonNode>> stored = all(rock);
        assertThat(stored.keySet()).containsExactly("obj", "color");
        assertThat(stored.get("obj")).containsExactly(json("{\"date\":\"2020-01-01\"}"), IntNode.valueOf(2));
        assertThat(as(Identities.anonymous(), () -> meta.get(rock, "color"))).containsExactly(TextNode.valueOf("red"));
        assertThat(as(Identities.anonymous(), () -> meta.get(rock, "missing"))).isEmpty();
        // the stored text keeps the object as written
        assertThat(Jdbc.strings(dataSource, "select meta from qw_term where id = ?", rock.value())
                        .get(0)
                        .replace(" ", ""))
                .isEqualTo("{\"obj\":[{\"date\":\"2020-01-01\"},2],\"color\":[\"red\"]}");
    }

    @Test
    void uniqueAddKeepsTheFirstValueAndEmptyKeysAreRefused() throws Exception {
        assertThat(as(admin, () -> meta.add(rock, "color", TextNode.valueOf("red"), true)))
                .isTrue();
        assertThat(as(admin, () -> meta.add(rock, "color", TextNode.valueOf("blue"), true)))
                .isFalse();
        assertThat(as(admin, () -> meta.add(rock, "", TextNode.valueOf("x"), false)))
                .isFalse();
        assertThat(as(admin, () -> meta.add(rock, "0", TextNode.valueOf("x"), false)))
                .isFalse();
        assertThat(all(rock)).containsExactly(Map.entry("color", List.of(TextNode.valueOf("red"))));
    }

    @Test
    void deleteRemovesEveryValueOfTheKey() throws Exception {
        as(admin, () -> meta.add(rock, "color", TextNode.valueOf("red"), false));
        as(admin, () -> meta.add(rock, "color", TextNode.valueOf("blue"), false));
        as(admin, () -> meta.add(rock, "size", TextNode.valueOf("big"), false));
        assertThat(as(admin, () -> meta.delete(rock, "color"))).isTrue();
        assertThat(as(admin, () -> meta.delete(rock, "color"))).isFalse();
        assertThat(all(rock)).containsOnlyKeys("size");
    }

    @Test
    void importKeepsProtectedKeys() throws Exception {
        int added = as(
                admin,
                () -> imports.addMeta(
                        rock,
                        List.of(
                                entry("_edit_lock", TextNode.valueOf("123:1")),
                                entry("color", TextNode.valueOf("red")),
                                entry("", TextNode.valueOf("skipped")),
                                entry("0", TextNode.valueOf("skipped")),
                                entry("color", TextNode.valueOf("red")))));
        assertThat(added).isEqualTo(3);
        Map<String, List<JsonNode>> stored = all(rock);
        assertThat(stored.keySet()).containsExactly("_edit_lock", "color");
        assertThat(stored.get("_edit_lock")).containsExactly(TextNode.valueOf("123:1"));
        assertThat(stored.get("color")).containsExactly(TextNode.valueOf("red"), TextNode.valueOf("red"));
    }

    @Test
    void importRefusesAValueNestedTooDeepBeforeWriting() throws Exception {
        // one level deeper than storable values may be: refused before anything is written, the transaction usable
        JsonNode deep = TextNode.valueOf("leaf");
        for (int level = 0; level <= 64; level++) {
            deep = JSON.createArrayNode().add(deep);
        }
        JsonNode tooDeep = deep;
        int added = as(admin, () -> {
            assertThatThrownBy(() ->
                            imports.addMeta(rock, List.of(entry("ok", TextNode.valueOf("1")), entry("deep", tooDeep))))
                    .isInstanceOf(IllegalArgumentException.class);
            return imports.addMeta(rock, List.of(entry("after", TextNode.valueOf("1"))));
        });
        assertThat(added).isEqualTo(1);
        assertThat(all(rock)).containsOnlyKeys("after");
    }

    @Test
    void importOfAcceptedMetaLeavesOutWhatIsRefusedAndAddsTheRestAtOnce() throws Exception {
        JsonNode deep = TextNode.valueOf("leaf");
        for (int level = 0; level <= 64; level++) {
            deep = JSON.createArrayNode().add(deep);
        }
        TermImports.MetaEntry tooDeep = entry("deep", deep);
        TermImports.MetaEntry noValue = entry("none", JSON.nullNode());
        int versionBefore = Jdbc.strings(dataSource, "select version from qw_term where id = ?", rock.value()).stream()
                .mapToInt(Integer::parseInt)
                .sum();

        List<TermImports.MetaEntry> refused = as(
                admin,
                () -> imports.addAcceptedMeta(
                        rock,
                        List.of(
                                entry("color", TextNode.valueOf("red")),
                                tooDeep,
                                entry("", TextNode.valueOf("skipped")),
                                entry("_edit_lock", TextNode.valueOf("123:1")),
                                noValue,
                                entry("color", TextNode.valueOf("blue")))));

        // the refused entries come back in the order given; a key that is skipped is not one of them
        assertThat(refused).containsExactly(tooDeep, noValue);
        Map<String, List<JsonNode>> stored = all(rock);
        assertThat(stored.keySet()).containsExactly("color", "_edit_lock");
        assertThat(stored.get("color")).containsExactly(TextNode.valueOf("red"), TextNode.valueOf("blue"));
        // one write for all of them
        assertThat(Jdbc.strings(dataSource, "select version from qw_term where id = ?", rock.value()))
                .containsExactly(Integer.toString(versionBefore + 1));
        // nothing accepted: nothing written, nothing refused but the value
        assertThat(as(admin, () -> imports.addAcceptedMeta(rock, List.of(noValue))))
                .containsExactly(noValue);
        assertThat(as(admin, () -> imports.addAcceptedMeta(rock, List.of()))).isEmpty();
        assertThat(Jdbc.strings(dataSource, "select version from qw_term where id = ?", rock.value()))
                .containsExactly(Integer.toString(versionBefore + 1));
    }

    @Test
    void protectedKeyRefusedThroughTermMeta() throws Exception {
        assertThatThrownBy(() -> as(admin, () -> meta.add(rock, "_edit_lock", TextNode.valueOf("1"), false)))
                .isInstanceOf(ForbiddenException.class);
        // a leading character whose bytes WordPress skips (a Hebrew letter) does not hide the underscore
        assertThatThrownBy(() -> as(admin, () -> meta.add(rock, "\u05D0_hidden", TextNode.valueOf("1"), false)))
                .isInstanceOf(ForbiddenException.class);
        assertThat(all(rock)).isEmpty();
        // a zero-width space does, as in WordPress: that key is not protected
        assertThat(as(admin, () -> meta.add(rock, "\u200B_shown", TextNode.valueOf("1"), false)))
                .isTrue();
        assertThat(as(Identities.system(), () -> meta.delete(rock, "\u200B_shown")))
                .isTrue();
        assertThat(as(Identities.system(), () -> meta.add(rock, "_edit_lock", TextNode.valueOf("1"), false)))
                .isTrue();
        assertThatThrownBy(() -> as(admin, () -> meta.delete(rock, "_edit_lock")))
                .isInstanceOf(ForbiddenException.class);
        assertThat(all(rock)).containsOnlyKeys("_edit_lock");
    }

    @Test
    void writesNeedEditTermAndReadsFollowTheTaxonomy() throws Exception {
        assertThatThrownBy(() -> as(author, () -> meta.add(rock, "color", TextNode.valueOf("red"), false)))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(
                        () -> as(Identities.anonymous(), () -> meta.add(rock, "color", TextNode.valueOf("red"), false)))
                .isInstanceOf(UnauthorizedException.class);
        assertThat(as(editor, () -> meta.add(rock, "color", TextNode.valueOf("red"), false)))
                .isTrue();
        // a taxonomy that is neither publicly queryable nor in REST is read by those who may assign its terms
        TermId hidden = TestData.term(dataSource, site, "secret", "Hidden", "hidden", null);
        as(Identities.system(), () -> meta.add(hidden, "color", TextNode.valueOf("red"), false));
        assertThatThrownBy(() -> as(Identities.anonymous(), () -> meta.all(hidden)))
                .isInstanceOf(UnauthorizedException.class);
        assertThat(as(author, () -> meta.get(hidden, "color"))).containsExactly(TextNode.valueOf("red"));
    }

    @Test
    void aTermOfAnotherSiteIsInvalid() throws Exception {
        SiteId other = TestData.site(dataSource);
        TermId elsewhere = TestData.term(dataSource, other, "genre", "Jazz", "jazz", null);
        for (Callable<?> call : List.<Callable<?>>of(
                () -> meta.all(elsewhere),
                () -> meta.get(elsewhere, "color"),
                () -> meta.add(elsewhere, "color", TextNode.valueOf("red"), false),
                () -> meta.delete(elsewhere, "color"),
                () -> imports.addMeta(elsewhere, List.of(entry("color", TextNode.valueOf("red")))),
                () -> {
                    imports.setParent(elsewhere, rock);
                    return null;
                })) {
            assertThatThrownBy(() -> as(Identities.system(), call))
                    .isInstanceOfSatisfying(
                            TermException.class,
                            refused -> assertThat(refused.code()).isEqualTo("invalid_term"));
        }
    }

    @Test
    void registeredSanitizersRunOnBothPaths() throws Exception {
        TermId tag = TestData.term(dataSource, site, "post_tag", "Loud", "loud", null);
        assertThat(as(admin, () -> meta.add(rock, "shout", TextNode.valueOf("quiet"), false)))
                .isTrue();
        as(
                admin,
                () -> imports.addMeta(
                        rock,
                        List.of(
                                entry("shout", TextNode.valueOf("again")),
                                entry("trimmed", TextNode.valueOf("  spaced  ")))));
        as(
                admin,
                () -> imports.addMeta(
                        tag,
                        List.of(
                                entry("shout", TextNode.valueOf("as given")),
                                entry("trimmed", TextNode.valueOf("  spaced  ")))));
        assertThat(all(rock))
                .containsEntry("shout", List.of(TextNode.valueOf("QUIET/genre"), TextNode.valueOf("AGAIN/genre")))
                .containsEntry("trimmed", List.of(TextNode.valueOf("spaced")));
        // the genre key is not registered for tags; the key for every taxonomy is
        assertThat(all(tag))
                .containsEntry("shout", List.of(TextNode.valueOf("as given")))
                .containsEntry("trimmed", List.of(TextNode.valueOf("spaced")));
    }

    @Test
    void importNeedsTheImportCapability() throws Exception {
        TermId pop = TestData.term(dataSource, site, "genre", "Pop", "pop", null);
        assertThatThrownBy(() ->
                        as(editor, () -> imports.addMeta(rock, List.of(entry("_edit_lock", TextNode.valueOf("1"))))))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> as(editor, () -> {
                    imports.setParent(pop, rock);
                    return null;
                }))
                .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> as(Identities.anonymous(), () -> imports.addMeta(rock, List.of())))
                .isInstanceOf(UnauthorizedException.class);
        assertThat(all(rock)).isEmpty();
        assertThat(parentOf(pop)).isNull();
    }

    @Test
    void setParentBackfillsAParent() throws Exception {
        TermId kid = TestData.term(dataSource, site, "genre", "Kid", "kid", null);
        as(admin, () -> {
            imports.setParent(kid, rock);
            return null;
        });
        assertThat(parentOf(kid)).isEqualTo(rock.value());
        assertThat(as(admin, () -> terms.ancestors(kid, "genre"))).containsExactly(rock);
        assertThat(updates.seen()).containsExactly(kid.value() + ":0>" + rock.value());
    }

    @Test
    void setParentToTheParentItHasDoesNothing() throws Exception {
        TermId kid = TestData.term(dataSource, site, "genre", "Kid", "kid", rock);
        String version = Jdbc.strings(dataSource, "select version from qw_term where id = ?", kid.value())
                .get(0);
        as(admin, () -> {
            imports.setParent(kid, rock);
            return null;
        });
        assertThat(parentOf(kid)).isEqualTo(rock.value());
        assertThat(Jdbc.strings(dataSource, "select version from qw_term where id = ?", kid.value()))
                .containsExactly(version);
        assertThat(updates.seen()).isEmpty();
    }

    @Test
    void setParentRefusesCycles() throws Exception {
        TermId a = TestData.term(dataSource, site, "genre", "A", "a", null);
        TermId b = TestData.term(dataSource, site, "genre", "B", "b", a);
        TermId c = TestData.term(dataSource, site, "genre", "C", "c", b);
        for (TermId[] pair : List.of(new TermId[] {a, a}, new TermId[] {a, b}, new TermId[] {a, c})) {
            assertThatThrownBy(() -> as(admin, () -> {
                        imports.setParent(pair[0], pair[1]);
                        return null;
                    }))
                    .isInstanceOfSatisfying(
                            TermException.class,
                            refused -> assertThat(refused.code()).isEqualTo("term_parent_loop"));
        }
        assertThat(parentOf(a)).isNull();
        assertThat(parentOf(b)).isEqualTo(a.value());
        assertThat(parentOf(c)).isEqualTo(b.value());
    }

    @Test
    void setParentStaysInTheTaxonomyAndSite() throws Exception {
        TermId kid = TestData.term(dataSource, site, "genre", "Kid", "kid", null);
        TermId news = TestData.term(dataSource, site, "category", "News", "news", null);
        TermId tag = TestData.term(dataSource, site, "post_tag", "T", "t", null);
        TermId otherTag = TestData.term(dataSource, site, "post_tag", "U", "u", null);
        SiteId other = TestData.site(dataSource);
        TermId elsewhere = TestData.term(dataSource, other, "genre", "Jazz", "jazz", null);
        for (TermId parent : List.of(news, elsewhere, TermId.of(Long.MAX_VALUE))) {
            assertThatThrownBy(() -> as(admin, () -> {
                        imports.setParent(kid, parent);
                        return null;
                    }))
                    .isInstanceOfSatisfying(
                            TermException.class,
                            refused -> assertThat(refused.code()).isEqualTo("missing_parent"));
        }
        assertThatThrownBy(() -> as(admin, () -> {
                    imports.setParent(tag, otherTag);
                    return null;
                }))
                .isInstanceOfSatisfying(
                        TermException.class,
                        refused -> assertThat(refused.code()).isEqualTo("rest_taxonomy_not_hierarchical"));
        assertThat(parentOf(kid)).isNull();
        assertThat(parentOf(tag)).isNull();
    }
}
