package org.quarkword.security.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.persistence.SiteScope;
import org.quarkword.security.Capabilities;
import org.quarkword.security.RunAs;

/**
 * Running work as a stored user in a network: a site administrator is filtered and cannot create users, as on a
 * WordPress network, while a network administrator keeps markup; outside the site's scope the checks are not for that
 * site.
 */
class RunAsMultisiteDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            SecurityApp.multisite(RunAsMultisiteDbTest.class, TestData.class, Identities.class);

    static final String SCRIPTED = "<p>kept</p><script>alert(1)</script>";

    @Inject
    RunAs runAs;

    @Inject
    Capabilities capabilities;

    @Inject
    SiteScope scope;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** The content as the posts module saves it for the current identity: kses unless it holds unfiltered_html. */
    private String saved(String content) {
        return capabilities.can("unfiltered_html") ? content : Kses.wordPress().post(content);
    }

    private <T> T on(SiteId site, UserId user, java.util.concurrent.Callable<T> work) throws Exception {
        return scope.call(site, () -> runAs.call(user, work));
    }

    @Test
    void siteAdminOnNetworkIsFiltered() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId admin = TestData.profile(dataSource, "site-admin");
        TestData.member(dataSource, site, admin, "[\"administrator\"]", "{}");

        assertThat(on(site, admin, () -> capabilities.can("import"))).isTrue();
        assertThat(on(site, admin, () -> capabilities.can("manage_options"))).isTrue();
        assertThat(on(site, admin, () -> capabilities.can("unfiltered_html"))).isFalse();
        assertThat(on(site, admin, () -> capabilities.can("create_users"))).isFalse();
        assertThat(on(site, admin, () -> saved(SCRIPTED)))
                .startsWith("<p>kept</p>")
                .doesNotContain("<script");
    }

    @Test
    void aNetworkAdministratorKeepsMarkupOnEverySite() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId admin = TestData.profile(dataSource, "network-admin");
        TestData.networkAdmin(dataSource, admin);

        assertThat(on(site, admin, () -> capabilities.can("unfiltered_html"))).isTrue();
        assertThat(on(site, admin, () -> capabilities.can("create_users"))).isTrue();
        assertThat(on(site, admin, () -> saved(SCRIPTED))).isEqualTo(SCRIPTED);
    }

    @Test
    void outsideTheSitesScopeASiteAdministratorHoldsNoneOfItsRights() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId admin = TestData.profile(dataSource, "unscoped-admin");
        TestData.member(dataSource, site, admin, "[\"administrator\"]", "{}");
        UserId network = TestData.profile(dataSource, "unscoped-network-admin");
        TestData.networkAdmin(dataSource, network);

        assertThat(runAs.call(admin, () -> capabilities.can("create_users"))).isFalse();
        assertThat(runAs.call(admin, () -> capabilities.can("manage_options"))).isFalse();
        assertThat(runAs.call(network, () -> capabilities.can("create_users"))).isTrue();
    }
}
