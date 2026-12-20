package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code findForBinding}, the term data binding source's read, on both databases: a term of a publicly queryable
 * taxonomy for anyone; a term of any other taxonomy, shown in REST or not, only for a member of the site (a subscriber
 * included), never for a visitor or a user who is a member of another site only; nothing for an unknown taxonomy, an
 * id of another taxonomy, a missing id or another site's term, and never a refusal.
 */
class BindingReadsDbTest {

    @Taxonomy(key = "secret", objectTypes = "post", publicly = false, hierarchical = true)
    static class Secret {}

    @Taxonomy(key = "shown", objectTypes = "post", publicly = false, restBase = "shown")
    static class Shown {}

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.multisite(BindingReadsDbTest.class, Secret.class, Shown.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Terms terms;

    private SiteId site;

    private SecurityIdentity subscriber;

    private SecurityIdentity outsider;

    @BeforeEach
    void newSite() {
        site = TestData.site(dataSource);
        UserId member = TestData.profile(dataSource, "subscriber");
        TestData.member(dataSource, site, member, "[\"subscriber\"]");
        subscriber = Identities.user(member);
        UserId elsewhere = TestData.profile(dataSource, "outsider");
        TestData.member(dataSource, TestData.site(dataSource), elsewhere, "[\"administrator\"]");
        outsider = Identities.user(elsewhere);
    }

    private Optional<TermSnapshot> read(SecurityIdentity who, TermId term, String taxonomy) throws Exception {
        return Identities.onSite(site, who, () -> terms.findForBinding(term, taxonomy));
    }

    @Test
    void aPubliclyQueryableTaxonomysTermIsReadByAnyone() throws Exception {
        TermId news = TestData.term(dataSource, site, "category", "News", "news", null);
        for (SecurityIdentity who : List.of(Identities.anonymous(), subscriber, outsider)) {
            assertThat(read(who, news, "category")).map(TermSnapshot::slug).contains("news");
        }
    }

    @Test
    void anyOtherTaxonomysTermNeedsAMemberOfTheSite() throws Exception {
        TermId hidden = TestData.term(dataSource, site, "secret", "Hidden", "hidden", null);
        TermId shown = TestData.term(dataSource, site, "shown", "Shown", "shown-term", null);
        for (SecurityIdentity who : List.of(Identities.anonymous(), outsider)) {
            assertThat(read(who, hidden, "secret")).isEmpty();
            assertThat(read(who, shown, "shown")).isEmpty();
        }
        assertThat(read(subscriber, hidden, "secret")).map(TermSnapshot::name).contains("Hidden");
        assertThat(read(subscriber, shown, "shown")).map(TermSnapshot::name).contains("Shown");
        // the ordinary read asks the taxonomy's assign_terms of the subscriber, and lets a visitor read a REST one
        assertThatThrownBy(() -> Identities.onSite(site, subscriber, () -> terms.find(hidden, "secret")))
                .isInstanceOf(ForbiddenException.class);
        assertThat(Identities.onSite(site, Identities.anonymous(), () -> terms.find(shown, "shown")))
                .isPresent();
        assertThatThrownBy(() -> Identities.onSite(site, Identities.anonymous(), () -> terms.find(hidden, "secret")))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void nothingElseIsReadAndNothingIsRefused() throws Exception {
        TermId news = TestData.term(dataSource, site, "category", "News", "news", null);
        SiteId other = TestData.site(dataSource);
        TermId foreign = TestData.term(dataSource, other, "category", "Foreign", "foreign", null);
        for (SecurityIdentity who : List.of(Identities.anonymous(), subscriber, Identities.system())) {
            assertThat(read(who, news, "nope")).isEmpty();
            assertThat(read(who, news, "post_tag")).isEmpty();
            assertThat(read(who, TermId.of(Long.MAX_VALUE), "category")).isEmpty();
            assertThat(read(who, foreign, "category")).isEmpty();
        }
        assertThat(Identities.onSite(other, Identities.anonymous(), () -> terms.findForBinding(foreign, "category")))
                .map(TermSnapshot::slug)
                .contains("foreign");
    }
}
