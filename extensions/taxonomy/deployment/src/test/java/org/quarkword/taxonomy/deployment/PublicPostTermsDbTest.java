package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.builder.BuildContext;
import io.quarkus.builder.BuildStep;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.core.deployment.spi.TaxonomyBuildItem;
import org.quarkword.posts.PostException;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code publicPostTerms}, the post-class read of a post's terms: a visitor reads a published post's terms of any public
 * taxonomy, queryable or not; a taxonomy that is not public gives none, even queryable and in REST; a draft and a
 * private post are refused, and a missing post is {@code invalid_post}.
 */
class PublicPostTermsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.multisite(PublicPostTermsDbTest.class)
            .addBuildChainCustomizer(chain -> chain.addBuildStep(new BuildStep() {
                        @Override
                        public void execute(BuildContext context) {
                            // public, but neither publicly queryable nor in REST
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("genre", List.of("post"))
                                    .publicly(true)
                                    .publiclyQueryable(false)
                                    .showInRest(false)
                                    .build()));
                            // not public, but publicly queryable and in REST
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("ledger", List.of("post"))
                                    .publicly(false)
                                    .publiclyQueryable(true)
                                    .showInRest(true)
                                    .build()));
                        }
                    })
                    .produces(TaxonomyBuildItem.class)
                    .build());

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Terms terms;

    @Test
    void aVisitorReadsAPublishedPostsTermsOfEveryPublicTaxonomy() throws Exception {
        SiteId site = TestData.site(dataSource);
        PostId published = tagged(site, "publish");
        PostId draft = tagged(site, "draft");
        PostId secret = tagged(site, "private");
        assertThat(read(site, published, "genre")).containsExactly("genre-term");
        // the same read through postTerms is refused: that read follows the REST rule
        assertThatThrownBy(() ->
                        Identities.onSite(site, Identities.anonymous(), () -> terms.postTerms(published, "genre")))
                .isInstanceOf(UnauthorizedException.class);
        assertThat(read(site, published, "ledger")).isEmpty();
        for (PostId hidden : List.of(draft, secret)) {
            assertThatThrownBy(() -> read(site, hidden, "genre")).isInstanceOf(UnauthorizedException.class);
        }
        assertThatThrownBy(() -> read(site, PostId.of(Long.MAX_VALUE), "genre"))
                .isInstanceOfSatisfying(
                        PostException.class,
                        refused -> assertThat(refused.code()).isEqualTo("invalid_post"));
    }

    /** A post of {@code status} holding a term of each taxonomy. */
    private PostId tagged(SiteId site, String status) throws Exception {
        PostId post = TestData.post(dataSource, site, "post", status, "", "A " + status + " post");
        for (String taxonomy : List.of("genre", "ledger")) {
            TermId term = termOf(site, taxonomy);
            Identities.onSite(
                    site,
                    Identities.system(),
                    () -> terms.setPostTerms(post, taxonomy, List.of(TermRef.id(term)), false));
        }
        return post;
    }

    private TermId termOf(SiteId site, String taxonomy) {
        long found = Jdbc.count(
                dataSource, "select count(*) from qw_term where site_id = ? and taxonomy = ?", site.value(), taxonomy);
        String slug = taxonomy + "-term";
        return found == 0
                ? TestData.term(dataSource, site, taxonomy, taxonomy + " term", slug, null)
                : TermId.of(Jdbc.count(
                        dataSource,
                        "select id from qw_term where site_id = ? and taxonomy = ?",
                        site.value(),
                        taxonomy));
    }

    /** The slugs a visitor reads through {@code publicPostTerms}. */
    private List<String> read(SiteId site, PostId post, String taxonomy) throws Exception {
        return Identities.onSite(site, Identities.anonymous(), () -> terms.publicPostTerms(post, taxonomy)).stream()
                .map(TermSnapshot::slug)
                .toList();
    }
}
