package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.posts.PostException;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code templateTerms}, the template-part block's read of a part's theme and area: a visitor reads a published
 * part's {@code wp_theme} and {@code wp_template_part_area} terms, which {@code postTerms} refuses them; a draft and a
 * private part are refused; another taxonomy is refused whoever asks; a part of another site, and a missing post, is
 * {@code invalid_post}.
 */
class TemplateTermsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.multisite(TemplateTermsDbTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Terms terms;

    @Test
    void aVisitorReadsAPublishedPartsThemeAndArea() throws Exception {
        SiteId site = TestData.site(dataSource);
        PostId part = part(site, "publish", "header");
        assertThat(read(site, part, "wp_theme")).containsExactly("qwclassic");
        assertThat(read(site, part, "wp_template_part_area")).containsExactly("header");
        // two areas, in name order
        PostId two = part(site, "publish", "two");
        TestData.assign(
                dataSource,
                site,
                two,
                TestData.term(dataSource, site, "wp_template_part_area", "Footer", "footer", null));
        assertThat(read(site, two, "wp_template_part_area")).containsExactly("footer", "two");
        // the same reads through postTerms are refused: that read asks the taxonomy's capability
        for (String taxonomy : List.of("wp_theme", "wp_template_part_area")) {
            assertThatThrownBy(() ->
                            Identities.onSite(site, Identities.anonymous(), () -> terms.postTerms(part, taxonomy)))
                    .isInstanceOf(UnauthorizedException.class);
        }
    }

    @Test
    void aPartTheVisitorMayNotReadIsRefused() throws Exception {
        SiteId site = TestData.site(dataSource);
        for (String status : List.of("draft", "private")) {
            PostId hidden = part(site, status, "header");
            assertThatThrownBy(() -> read(site, hidden, "wp_template_part_area"))
                    .isInstanceOf(UnauthorizedException.class);
        }
    }

    @Test
    void onlyTheTwoTemplateTaxonomies() throws Exception {
        SiteId site = TestData.site(dataSource);
        PostId part = part(site, "publish", "header");
        for (String taxonomy : List.of("category", "post_tag", "post_format", "wp_pattern_category", "nope")) {
            assertThatThrownBy(() ->
                            Identities.onSite(site, Identities.system(), () -> terms.templateTerms(part, taxonomy)))
                    .isInstanceOfSatisfying(
                            TermException.class,
                            refused -> assertThat(refused.code()).isEqualTo("invalid_taxonomy"));
        }
    }

    @Test
    void anotherSitesPartIsInvalid() throws Exception {
        SiteId site = TestData.site(dataSource);
        SiteId other = TestData.site(dataSource);
        PostId foreign = part(other, "publish", "header");
        assertThat(read(other, foreign, "wp_template_part_area")).containsExactly("header");
        assertThatThrownBy(() -> read(site, foreign, "wp_template_part_area"))
                .isInstanceOfSatisfying(
                        PostException.class,
                        refused -> assertThat(refused.code()).isEqualTo("invalid_post"));
        assertThatThrownBy(() -> read(site, PostId.of(Long.MAX_VALUE), "wp_theme"))
                .isInstanceOfSatisfying(
                        PostException.class,
                        refused -> assertThat(refused.code()).isEqualTo("invalid_post"));
    }

    /** A template part of {@code status} on {@code site}, of theme {@code qwclassic} and area {@code area}. */
    private PostId part(SiteId site, String status, String area) {
        PostId post = TestData.post(dataSource, site, "wp_template_part", status, area, area);
        TestData.assign(dataSource, site, post, termOf(site, "wp_theme", "qwclassic"));
        TestData.assign(dataSource, site, post, termOf(site, "wp_template_part_area", area));
        return post;
    }

    private org.quarkword.core.TermId termOf(SiteId site, String taxonomy, String slug) {
        long found = Jdbc.count(
                dataSource,
                "select count(*) from qw_term where site_id = ? and taxonomy = ? and slug = ?",
                site.value(),
                taxonomy,
                slug);
        return found == 0
                ? TestData.term(dataSource, site, taxonomy, slug, slug, null)
                : org.quarkword.core.TermId.of(Jdbc.count(
                        dataSource,
                        "select id from qw_term where site_id = ? and taxonomy = ? and slug = ?",
                        site.value(),
                        taxonomy,
                        slug));
    }

    /** The slugs a visitor reads through {@code templateTerms}. */
    private List<String> read(SiteId site, PostId post, String taxonomy) throws Exception {
        return Identities.onSite(site, Identities.anonymous(), () -> terms.templateTerms(post, taxonomy)).stream()
                .map(TermSnapshot::slug)
                .toList();
    }
}
