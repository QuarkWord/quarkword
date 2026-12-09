package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.OptionStore;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.security.SystemIdentity;

/**
 * {@code https_migration_required} follows changes of the {@code home} option as WordPress's
 * {@code update_option_home} callback sets it (the rule and the observed moves recorded with php on
 * WordPress 7.1.3), on both databases, and the content chain then upgrades the insecure home URLs. Each site's flag
 * follows its own {@code home}.
 */
class HttpsMigrationDbTest {

    private static final String FLAG = "https_migration_required";
    private static final SiteId SITE = SiteId.of(1);

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(HttpsMigrationDbTest.class);

    @Inject
    Options options;

    @Inject
    OptionStore stored;

    @Inject
    SystemIdentity system;

    @Inject
    SiteScope scopes;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

    record Rendering() implements RenderContext {
        @Override
        public SiteId site() {
            return SITE;
        }
    }

    @BeforeEach
    void reset() {
        system.run(() -> {
            options.set("home", TextNode.valueOf("http://example.test"));
            options.set("siteurl", TextNode.valueOf("http://example.test"));
            options.delete(FLAG);
            options.delete("fresh_site");
        });
    }

    private Optional<JsonNode> flagAfter(String oldHome, String newHome) {
        system.run(() -> {
            options.set("home", TextNode.valueOf(oldHome));
            // a sentinel shows whether the move wrote or deleted the flag
            options.set(FLAG, TextNode.valueOf("unchanged"));
            options.set("home", TextNode.valueOf(newHome));
        });
        return flag();
    }

    /** The stored flag, read for the site as a request would. */
    private Optional<JsonNode> flag() {
        try {
            return system.call(() -> stored.find(SITE, FLAG));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void aMoveToHttpsSetsTheFlag() {
        assertThat(flagAfter("http://example.test", "https://example.test")).contains(BooleanNode.TRUE);
        assertThat(flagAfter("http://example.test", "https://example.test/")).contains(BooleanNode.TRUE);
        assertThat(flagAfter("http://example.test", "https://example.test//")).contains(BooleanNode.TRUE);
        assertThat(flagAfter("http://example.test/", "https://example.test")).contains(BooleanNode.TRUE);
        assertThat(flagAfter("http://example.test/a", "https://example.test/a")).contains(BooleanNode.TRUE);
        assertThat(flagAfter("http://example.test/http://x", "https://example.test/https://x"))
                .contains(BooleanNode.TRUE);
        // trailing backslashes count as slashes (php)
        assertThat(flagAfter("http://example.test\\", "https://example.test")).contains(BooleanNode.TRUE);
        // the option write sanitizes home as WordPress's sanitize_option does (the scheme in lower case, no blanks
        // around it) before the move is compared
        assertThat(flagAfter("http://example.test", "HTTPS://example.test")).contains(BooleanNode.TRUE);
        assertThat(flagAfter("HTTP://example.test", "https://example.test")).contains(BooleanNode.TRUE);
        assertThat(flagAfter("http://example.test", " https://example.test")).contains(BooleanNode.TRUE);
    }

    @Test
    void anyOtherMoveDeletesTheFlag() {
        assertThat(flagAfter("https://example.test", "http://example.test")).isEmpty();
        assertThat(flagAfter("https://example.test", "https://example.test/")).isEmpty();
        assertThat(flagAfter("http://example.test", "https://www.example.test")).isEmpty();
        assertThat(flagAfter("http://example.test", "https://example.test/https://x"))
                .isEmpty();
        assertThat(flagAfter("http://example.test", "http://example.org")).isEmpty();
        assertThat(flagAfter("http://example.test", "https://https://example.test"))
                .isEmpty();
    }

    @Test
    void aFreshSiteGetsFalseOverAnExistingFlagAndNothingElse() {
        system.run(() -> options.set("fresh_site", TextNode.valueOf("1")));
        assertThat(flagAfter("http://example.test", "https://example.test")).contains(BooleanNode.FALSE);
        system.run(() -> {
            options.set("home", TextNode.valueOf("http://example.test"));
            options.delete(FLAG);
            options.set("home", TextNode.valueOf("https://example.test"));
        });
        assertThat(flag()).isEmpty();
        // "0" is not truthy: the flag is set
        system.run(() -> options.set("fresh_site", TextNode.valueOf("0")));
        assertThat(flagAfter("http://example.test", "https://example.test")).contains(BooleanNode.TRUE);
    }

    @Test
    void addingDeletingOrRewritingHomeChangesNothing() {
        system.run(() -> {
            options.set(FLAG, TextNode.valueOf("unchanged"));
            options.set("home", TextNode.valueOf("http://example.test"));
            options.delete("home");
            options.add("home", TextNode.valueOf("https://example.test"), true);
            options.set("home", TextNode.valueOf("https://example.test"));
        });
        assertThat(flag()).contains(TextNode.valueOf("unchanged"));
    }

    @Test
    void theChainReplacesOnceHomeAndSiteurlAreSwitched() {
        String content = "<a href=\"http://example.test/x\">x</a>";
        assertThat(render(content)).isEqualTo(content);
        system.run(() -> {
            options.set("home", TextNode.valueOf("https://example.test"));
            options.set("siteurl", TextNode.valueOf("https://example.test"));
        });
        assertThat(flag()).contains(BooleanNode.TRUE);
        assertThat(render(content)).isEqualTo("<a href=\"https://example.test/x\">x</a>");
    }

    @Test
    void anotherSitesMoveSetsOnlyItsOwnFlag() throws Exception {
        SiteId other = otherSite();
        system.run(() -> options.set(FLAG, TextNode.valueOf("unchanged")));
        scopes.run(other, () -> {
            options.add("home", TextNode.valueOf("http://other.test"), true);
            options.add("siteurl", TextNode.valueOf("https://other.test"), true);
            options.set("home", TextNode.valueOf("https://other.test"));
        });
        assertThat(scopes.call(other, () -> stored.find(other, FLAG))).contains(BooleanNode.TRUE);
        assertThat(flag()).contains(TextNode.valueOf("unchanged"));
        // site 1 has its own flag removed and stays on http: its filter stays closed
        system.run(() -> options.delete(FLAG));
        String content = "<a href=\"http://example.test/x\">x</a> <a href=\"http://other.test/y\">y</a>";
        assertThat(render(content)).isEqualTo(content);
        assertThat(flag()).isEmpty();
    }

    /** A second site of the network, inserted as its row alone. */
    private SiteId otherSite() throws Exception {
        String domain = "https-" + UUID.randomUUID() + ".test";
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement insert =
                    connection.prepareStatement("insert into qw_site (domain, path, name) values (?, '/', 'other')")) {
                insert.setString(1, domain);
                insert.executeUpdate();
            }
            try (PreparedStatement select = connection.prepareStatement("select id from qw_site where domain = ?")) {
                select.setString(1, domain);
                try (ResultSet row = select.executeQuery()) {
                    row.next();
                    return SiteId.of(row.getLong(1));
                }
            }
        }
    }

    /** The insecure-URL step of the content chain alone. */
    private String render(String content) {
        ContentFilter insecure = Filters.ordered(handles).stream()
                .filter(filter -> filter.getClass().getSimpleName().startsWith("InsecureHomeUrlFilter"))
                .findFirst()
                .orElseThrow();
        try {
            return system.call(() -> insecure.apply(content, new Rendering()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
