package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.ConfiguredThemeSupports;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermField;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * A database template part's theme, on both databases, as WordPress 7.1.3 matches it (its php runs, with the
 * stylesheet's name put in): the part's {@code wp_theme} term is found by its name, ignoring case, whatever its slug.
 * The stylesheet here is {@code Divi}, a name that is not its own slug ({@code divi}).
 */
class TemplatePartThemeDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            TemplatePartThemeDbTest.class,
            CoreRenders.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final String DIV = "<div class=\"wp-block-template-part\">";

    /** The active stylesheet {@code Divi}; every other answer is the default theme's. */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class DiviTheme implements ThemeSupports {

        private final ThemeSupports configured;

        @Inject
        public DiviTheme(BlocksRenderConfig config) {
            this.configured = new ConfiguredThemeSupports(config);
        }

        @Override
        public boolean has(String feature) {
            return configured.has(feature);
        }

        @Override
        public boolean has(String feature, String argument) {
            return configured.has(feature, argument);
        }

        @Override
        public OptionalInt contentWidth() {
            return configured.contentWidth();
        }

        @Override
        public String stylesheet() {
            return "Divi";
        }

        @Override
        public boolean blockTheme() {
            return configured.blockTheme();
        }
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    Terms terms;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void thePartsThemeIsMatchedByName() throws Exception {
        // a part stored with the theme Divi, as WordPress stores it (the term named Divi, slugged divi)
        fixtures.templatePart("Divi", "named", null, "NAMED", "publish");
        // a term named Divi under another slug, a term named DIVI, and a term slugged divi under another name
        PostSnapshot odd = bare("odd", "ODD");
        PostSnapshot upper = bare("upper", "UPPER");
        PostSnapshot slugOnly = bare("slugonly", "SLUG");
        TermSnapshot divi = sites.call(
                        PostFixtures.MAIN, () -> system.call(() -> terms.findBy("wp_theme", TermField.NAME, "Divi")))
                .orElseThrow();
        TermSnapshot oddTerm =
                create(TermChanges.builder().name("Divi").slug("zz-other").build());
        TermSnapshot upperTerm =
                create(TermChanges.builder().name("DIVI").slug("zz-upper").build());
        TermSnapshot otherTerm =
                create(TermChanges.builder().name("Other").slug("zz-divi").build());
        assign(odd, oddTerm);
        assign(upper, upperTerm);
        assign(slugOnly, otherTerm);
        assertThat(divi.slug()).isEqualTo("divi");
        String html = CoreRenders.doBlocks(
                        rendering,
                        "[named]" + tp("named") + "[odd]" + tp("odd") + "[upper]" + tp("upper") + "[slugonly]"
                                + tp("slugonly") + "[end]",
                        Optional.empty())
                .html();
        // php: a term named as the stylesheet renders, in any case and whatever its slug; another name does not
        assertThat(html)
                .isEqualTo("[named]" + DIV + "NAMED</div>[odd]" + DIV + "ODD</div>[upper]" + DIV + "UPPER</div>"
                        + "[slugonly][end]");
        // the theme attribute itself must still be the stylesheet exactly
        assertThat(CoreRenders.doBlocks(
                                rendering,
                                "<!-- wp:template-part {\"slug\":\"named\",\"theme\":\"divi\"} /-->[end]",
                                Optional.empty())
                        .html())
                .isEqualTo("[end]");
    }

    private static String tp(String slug) {
        return "<!-- wp:template-part {\"slug\":\"" + slug + "\"} /-->";
    }

    /** A published part named {@code slug} without any term. */
    private PostSnapshot bare(String slug, String content) throws Exception {
        return fixtures.create(PostChanges.builder()
                .type("wp_template_part")
                .status("publish")
                .title(slug)
                .slug(slug)
                .content(content));
    }

    private TermSnapshot create(TermChanges changes) throws Exception {
        TermSnapshot made = sites.call(PostFixtures.MAIN, () -> system.call(() -> terms.create("wp_theme", changes)));
        undo.add(made);
        return made;
    }

    private void assign(PostSnapshot post, TermSnapshot term) throws Exception {
        sites.call(
                PostFixtures.MAIN,
                () -> system.call(
                        () -> terms.setPostTerms(post.id(), "wp_theme", List.of(TermRef.id(term.id())), false)));
    }

    private final List<TermSnapshot> undo = new java.util.ArrayList<>();

    @AfterEach
    void deleteTerms() throws Exception {
        for (TermSnapshot term : undo) {
            sites.call(PostFixtures.MAIN, () -> system.call(() -> terms.delete(term.id(), "wp_theme")));
        }
        undo.clear();
    }
}
