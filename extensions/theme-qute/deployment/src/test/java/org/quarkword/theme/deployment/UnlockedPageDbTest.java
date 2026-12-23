package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;

/**
 * The post-password cookie of the request decides on a block theme's page whether a protected post shows its content,
 * on both databases: the page notes its render context, with the posts the visitor's cookie unlocks, before its blocks
 * render. Without the cookie the post shows WordPress's password form; with the cookie the postpass action set for its
 * password, its content.
 */
class UnlockedPageDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> PageSites.theme(jar, "qwcanvas", Map.of()),
                    UnlockedPageDbTest.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    @Test
    void theRequestsCookieUnlocksThePagesPost() throws Exception {
        PageSites.Site site = sites().site("qwcanvas");
        Jdbc.update(dataSource, "update qw_post set password = 'pw1' where id = ?", site.first.value());
        String locked = site.get(SINGLE, "").text();
        assertThat(locked).contains("post-password-form").doesNotContain("Hello &#8220;quoted&#8221;");
        byte[] body = "post_password=pw1".getBytes(StandardCharsets.UTF_8);
        RawHttp.Answer set = RawHttp.send(
                server,
                site.domain,
                "POST",
                "/wp-login.php?action=postpass",
                "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: " + body.length + "\r\n",
                body);
        String cookie = set.header("set-cookie");
        assertThat(cookie).isNotNull();
        String open = site.get(SINGLE, "Cookie: " + cookie.substring(0, cookie.indexOf(';')) + "\r\n")
                .text();
        assertThat(open).contains("Hello &#8220;quoted&#8221; world").doesNotContain("post-password-form");
    }

    // ---- the fixture

    @TestHTTPResource("/")
    URL server;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
