package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.runtime.ResolutionLog;
import org.quarkword.persistence.runtime.OptionWrites;

/**
 * The block style registry of each site's resolved global styles, on both databases: the styles the theme's code
 * declares, then those its style partials register (by slug or the kebab case of the title, in the order of their
 * paths), each site its own theme's. A partial that does not decode, one without {@code version} and one whose name
 * holds a space register nothing, and each is logged once per build of the theme's data; a child theme's partial
 * replaces the parent's of the same file name; a partial whose styles name only a declared style of its block type
 * registers, because the first listing of the partials sees the declared styles.
 *
 * <p>Each registry is WordPress 7.1.3's for the same theme files with the same style declared at {@code init}, read
 * after its theme data was built.
 */
class RegistryDbTest {

    static final String A = "qwgs-db-a";
    static final String PARTIALS = "qwgs-db-partials";
    static final String KID = "qwgs-db-partials-kid";

    static final int THREADS = 8;
    static final int REQUESTS = 400;

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(RegistryDbTest.class)
            .setLogRecordPredicate(record -> record.getLoggerName().equals(ResolutionLog.class.getName())
                    && record.getMessage().startsWith("Theme " + PARTIALS))
            .assertLogRecords(records -> assertThat(records)
                    .extracting(record -> record.getMessage())
                    .containsExactlyInAnyOrder(
                            "Theme " + PARTIALS + ": Error when decoding a JSON file at path themes/" + PARTIALS
                                    + "/styles/blocks/broken.json: Syntax error",
                            "Theme " + PARTIALS + ": The file themes/" + PARTIALS
                                    + "/styles/blocks/old.json has no \"version\" and is read as holding no data",
                            "Theme " + PARTIALS + ": Block style name must not contain any spaces.",
                            "Theme " + KID + ": Error when decoding a JSON file at path themes/" + PARTIALS
                                    + "/styles/blocks/broken.json: Syntax error",
                            "Theme " + KID + ": The file themes/" + PARTIALS
                                    + "/styles/blocks/old.json has no \"version\" and is read as holding no data",
                            "Theme " + KID + ": Block style name must not contain any spaces."));

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** The site's block style registry, as a visitor's request reads it. */
    static Map<String, List<String>> registry(SiteId site) throws Exception {
        return Styles.current(site).blockStyleRegistry();
    }

    @Test
    void registryFollowsEachSitesTheme() throws Exception {
        SiteId first = TestData.site(dataSource, A);
        SiteId second = TestData.site(dataSource, PARTIALS);
        List<Callable<Object>> readers = new ArrayList<>();
        for (int thread = 0; thread < THREADS; thread++) {
            int offset = thread;
            readers.add(() -> {
                int wrong = 0;
                for (int request = 0; request < REQUESTS / THREADS; request++) {
                    boolean odd = (request + offset) % 2 == 1;
                    SiteId site = odd ? second : first;
                    boolean same = Identities.onSite(site, Identities.anonymous(), () -> {
                        Map<String, List<String>> registry =
                                bean(GlobalStyles.class).current().blockStyleRegistry();
                        return odd
                                ? registry.equals(Map.of(
                                        "core/quote",
                                        List.of("qwgs-db-fancy", "db-fancy-only"),
                                        "core/group",
                                        List.of("db-card")))
                                : registry.isEmpty();
                    });
                    if (!same) {
                        wrong++;
                    }
                }
                return wrong;
            });
        }
        assertThat(Races.run(readers)).containsOnly(0);

        // the first site switches to the child theme: its next answer is the child's, the second site's stays
        Styles.asSystem(first, () -> bean(OptionWrites.class).set(first, "stylesheet", TextNode.valueOf(KID), null));
        assertThat(registry(first))
                .containsExactly(
                        Map.entry("core/quote", List.of("qwgs-db-fancy", "db-fancy-only")),
                        Map.entry("core/group", List.of("kid-card")));
        assertThat(registry(second))
                .containsExactly(
                        Map.entry("core/quote", List.of("qwgs-db-fancy", "db-fancy-only")),
                        Map.entry("core/group", List.of("db-card")));
        // and back: nothing registered on its first theme
        Styles.asSystem(first, () -> bean(OptionWrites.class).set(first, "stylesheet", TextNode.valueOf(A), null));
        assertThat(registry(first)).isEmpty();
    }

    @Test
    void brokenPartialsRegisterNothingAndWarnOnce() throws Exception {
        SiteId site = TestData.site(dataSource, PARTIALS);
        Map<String, List<String>> registry = registry(site);
        // the undecodable partial, the one without version and the spaced slug register nothing; the card does
        assertThat(registry.get("core/group")).containsExactly("db-card");
        assertThat(registry).containsOnlyKeys("core/quote", "core/group");
        // the site's styles and front styles build all the same, and a second site reads the same theme data
        FrontStyles front = Styles.front(site, "http://example.org");
        assertThat(front).isNotNull();
        SiteId other = TestData.site(dataSource, PARTIALS);
        assertThat(registry(other)).isEqualTo(registry);
        // each answer is a copy
        assertThat(registry(site)).isNotSameAs(registry).isEqualTo(registry);
    }

    @Test
    void hb2ChildFileReplacesTheParents() throws Exception {
        SiteId kid = TestData.site(dataSource, KID);
        // the child's card.json registers its own title; the parent's file of the same name is not read
        assertThat(registry(kid))
                .containsExactly(
                        Map.entry("core/quote", List.of("qwgs-db-fancy", "db-fancy-only")),
                        Map.entry("core/group", List.of("kid-card")));
    }

    @Test
    void declaredStylesKeepAPartialsVariation() throws Exception {
        SiteId site = TestData.site(dataSource, PARTIALS);
        // a partial whose styles name only the theme's declared quote style registers: its variation of the declared
        // style survived the first listing
        assertThat(registry(site).get("core/quote")).containsExactly("qwgs-db-fancy", "db-fancy-only");
    }
}
