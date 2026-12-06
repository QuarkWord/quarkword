package org.quarkword.security.deployment;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.is;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import io.vertx.core.Vertx;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.persistence.SiteScope;
import org.quarkword.security.Capabilities;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.RunAs;
import org.quarkword.security.SystemIdentity;

/**
 * Running work as a stored user on a single site: the user's capabilities (an administrator keeps markup a filtered
 * user loses), the identity's roles, the identity restored afterwards, and the places where running as a user is
 * refused.
 */
class RunAsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            SecurityApp.with(RunAsDbTest.class, TestData.class, Identities.class, RunAsResource.class);

    static final SiteId MAIN = SiteId.of(1);

    static final String SCRIPTED = "<p>kept</p><script>alert(1)</script>";

    @Path("/it/run-as")
    public static class RunAsResource {

        @Inject
        RunAs runAs;

        @Inject
        @DataSource("quarkword")
        AgroalDataSource dataSource;

        @GET
        public String become() {
            UserId user = TestData.profile(dataSource, "http");
            try {
                runAs.call(user, () -> "ran");
                return "ran";
            } catch (IllegalStateException refused) {
                return refused.getMessage();
            } catch (Exception other) {
                return other.toString();
            }
        }
    }

    @Inject
    RunAs runAs;

    @Inject
    SystemIdentity system;

    @Inject
    Capabilities capabilities;

    @Inject
    SiteScope scope;

    @Inject
    Vertx vertx;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private UserId member(String roles) {
        UserId user = TestData.profile(dataSource, "run-as");
        TestData.member(dataSource, MAIN, user, roles, "{}");
        return user;
    }

    /** The content as the posts module saves it for the current identity: kses unless it holds unfiltered_html. */
    private String saved(String content) {
        return capabilities.can("unfiltered_html") ? content : Kses.wordPress().post(content);
    }

    private static SecurityIdentity current() {
        return Arc.container().instance(CurrentIdentityAssociation.class).get().getIdentity();
    }

    @Test
    void adminOnSingleSiteHasUnfilteredHtml() throws Exception {
        UserId admin = member("[\"administrator\"]");
        assertThat(runAs.call(admin, () -> capabilities.can("unfiltered_html"))).isTrue();
        assertThat(runAs.call(admin, () -> capabilities.can("import"))).isTrue();
        assertThat(runAs.call(admin, () -> capabilities.can("create_users"))).isTrue();
        assertThat(runAs.call(admin, () -> saved(SCRIPTED))).isEqualTo(SCRIPTED);
    }

    @Test
    void anAuthorIsFilteredAndCannotImport() throws Exception {
        UserId author = member("[\"author\"]");
        assertThat(runAs.call(author, () -> capabilities.can("unfiltered_html")))
                .isFalse();
        assertThat(runAs.call(author, () -> capabilities.can("import"))).isFalse();
        assertThat(runAs.call(author, () -> capabilities.can("publish_posts"))).isTrue();
        assertThat(runAs.call(author, () -> saved(SCRIPTED)))
                .startsWith("<p>kept</p>")
                .doesNotContain("<script");
    }

    @Test
    void theIdentityIsTheUsersWithTheirRolesOnTheSite() throws Exception {
        UserId editor = member("[\"editor\"]");
        String subject = TestData.subject(dataSource, editor);
        SecurityIdentity identity = runAs.call(editor, RunAsDbTest::current);
        assertThat(identity.isAnonymous()).isFalse();
        assertThat(identity.getPrincipal().getName()).isEqualTo(subject);
        assertThat(QuarkWordPrincipal.of(identity)).contains(new QuarkWordPrincipal(editor, subject));
        assertThat(identity.getRoles()).containsExactly("editor");
        assertThat(SystemIdentity.isSystem(identity)).isFalse();
        assertThat(capabilities.can(identity, "edit_others_posts", Optional.empty()))
                .isTrue();
    }

    @Test
    void insideASiteScopeTheScopesSiteIsUsed() throws Exception {
        UserId admin = member("[\"administrator\"]");
        assertThat(scope.call(MAIN, () -> runAs.call(admin, () -> capabilities.can("manage_options"))))
                .isTrue();
        assertThat(scope.call(MAIN, () -> runAs.call(admin, () -> current().getRoles())))
                .containsExactly("administrator");
    }

    @Test
    void aUserWhoIsNoMemberHoldsNothingButExist() throws Exception {
        UserId stranger = TestData.profile(dataSource, "stranger");
        assertThat(runAs.call(stranger, () -> capabilities.can("read"))).isFalse();
        assertThat(runAs.call(stranger, () -> capabilities.can("exist"))).isTrue();
        assertThat(runAs.call(stranger, () -> current().getRoles())).isEmpty();
    }

    @Test
    void restoresIdentityOnThrow() {
        UserId admin = member("[\"administrator\"]");
        Requests.run(() -> {
            assertThat(current().isAnonymous()).isTrue();
            assertThatThrownBy(() -> runAs.call(admin, () -> {
                        throw new java.io.IOException("io failed");
                    }))
                    .isInstanceOf(java.io.IOException.class)
                    .hasMessage("io failed");
            assertThat(current().isAnonymous()).isTrue();
            assertThatThrownBy(() -> runAs.call(admin, () -> {
                        throw new IllegalArgumentException("work failed");
                    }))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("work failed");
            assertThat(current().isAnonymous()).isTrue();
        });
    }

    @Test
    void withoutARequestContextOneIsActivatedForTheWork() throws Exception {
        UserId admin = member("[\"administrator\"]");
        assertThat(Arc.container().requestContext().isActive()).isFalse();
        assertThat(runAs.call(admin, () -> Arc.container().requestContext().isActive()))
                .isTrue();
        assertThat(Arc.container().requestContext().isActive()).isFalse();
    }

    @Test
    void theSystemMayRunWorkAsAUserAndIsRestoredAfterwards() throws Exception {
        UserId admin = member("[\"administrator\"]");
        SecurityIdentity[] seen = new SecurityIdentity[2];
        system.call(() -> {
            seen[0] = runAs.call(admin, RunAsDbTest::current);
            seen[1] = current();
            return null;
        });
        assertThat(QuarkWordPrincipal.of(seen[0]).map(QuarkWordPrincipal::user)).contains(admin);
        assertThat(SystemIdentity.isSystem(seen[1])).isTrue();
    }

    @Test
    void runningAsTheSameUserAgainNests() throws Exception {
        UserId admin = member("[\"administrator\"]");
        assertThat(runAs.call(admin, () -> runAs.call(admin, () -> capabilities.can("unfiltered_html"))))
                .isTrue();
        SecurityIdentity[] seen = new SecurityIdentity[3];
        runAs.call(admin, () -> {
            seen[0] = current();
            seen[1] = runAs.call(admin, RunAsDbTest::current);
            seen[2] = current();
            return null;
        });
        assertThat(seen[1]).isNotSameAs(seen[0]);
        assertThat(QuarkWordPrincipal.of(seen[1]).map(QuarkWordPrincipal::user)).contains(admin);
        assertThat(seen[2]).isSameAs(seen[0]);
    }

    @Test
    void anotherAuthenticatedIdentityIsRefused() {
        UserId admin = member("[\"administrator\"]");
        UserId other = member("[\"administrator\"]");
        assertThatThrownBy(() -> runAs.call(admin, () -> runAs.call(other, () -> "ran")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("work runs as a user only where nobody or the system is authenticated");
        UserId user = TestData.profile(dataSource, "token");
        assertThatThrownBy(() -> Identities.as(Identities.user(user, TestData.subject(dataSource, user)), () -> {
                    try {
                        return runAs.call(admin, () -> "ran");
                    } catch (RuntimeException e) {
                        throw e;
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("work runs as a user only where nobody or the system is authenticated");
    }

    @Test
    void anUnknownUserIsRefusedBeforeTheWorkRuns() {
        boolean[] ran = {false};
        assertThatThrownBy(() -> runAs.call(UserId.of(Long.MAX_VALUE), () -> ran[0] = true))
                .isInstanceOf(RunAs.UnknownUserException.class)
                .hasMessage("no user has the id " + Long.MAX_VALUE);
        assertThat(ran[0]).isFalse();
    }

    @Test
    void refusedInsideAnHttpRequest() {
        given().get("/it/run-as").then().statusCode(200).body(is("work cannot run as a user inside an HTTP request"));
    }

    @Test
    void refusedOnAnEventLoopThread() throws Exception {
        UserId admin = member("[\"administrator\"]");
        CompletableFuture<String> answer = new CompletableFuture<>();
        vertx.runOnContext(ignored -> {
            try {
                answer.complete(runAs.call(admin, () -> "ran"));
            } catch (Exception refused) {
                answer.complete(refused.getClass().getSimpleName() + ": " + refused.getMessage());
            }
        });
        assertThat(answer.get(30, TimeUnit.SECONDS))
                .isEqualTo("IllegalStateException: work cannot run as a user on an event-loop thread");
    }
}
