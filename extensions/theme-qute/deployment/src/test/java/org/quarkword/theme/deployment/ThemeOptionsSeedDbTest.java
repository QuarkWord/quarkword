package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.runtime.ThemeOptionsSeed;

/**
 * Every site's options name its active theme, as WordPress's installer leaves them after switching to the default
 * theme: {@code stylesheet} and {@code template} as plain texts, autoloaded, and nothing else (no
 * {@code current_theme}, no theme mods). The main site gets them at start-up, a new site when it is created, an
 * existing site without them at the next start-up; a site that has a {@code stylesheet} option keeps it. The default
 * theme here is the child theme qwa-child2, so its template is its parent qwa-block.
 */
class ThemeOptionsSeedDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(ThemeOptionsSeedDbTest.class, Jdbc.class)
            .overrideConfigKey("quarkword.theme.directories", ThemeApp.root("valid"))
            .overrideConfigKey("quarkword.theme.default", "qwa-child2");

    static final ObjectMapper JSON = new ObjectMapper();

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
    ThemeOptionsSeed seed;

    @Inject
    SystemIdentity system;

    /** The site's theme options as name=JSON|autoload, in name order; theme mods and current_theme included. */
    private List<String> themeOptions(SiteId site) {
        List<String> found = new ArrayList<>();
        for (List<Object> row : Jdbc.rows(
                dataSource,
                "select name, value, autoload from qw_option where site_id = ? and (name in ('stylesheet', 'template',"
                        + " 'current_theme', 'theme_switched') or name like 'theme_mods_%' or name like 'mods_%')"
                        + " order by name",
                site.value())) {
            Object autoload = row.get(2);
            boolean on = autoload instanceof Boolean flag ? flag : ((Number) autoload).intValue() != 0;
            try {
                found.add(row.get(0) + "=" + JSON.readTree(String.valueOf(row.get(1))) + "|" + on);
            } catch (JsonProcessingException e) {
                throw new AssertionError(e);
            }
        }
        return found;
    }

    /** Creates a site as the system does. */
    private SiteId create(String path, String title) throws Exception {
        return system.call(() -> sites.create(NewSite.of(domain(), path, title)).id());
    }

    private static String domain() {
        return "seed-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
    }

    @Test
    void theMainSiteHasTheDefaultThemeFromTheStart() throws Exception {
        assertThat(themeOptions(SiteId.of(1)))
                .containsExactly("stylesheet=\"qwa-child2\"|true", "template=\"qwa-block\"|true");
    }

    @Test
    void aNewSiteGetsTheDefaultTheme() throws Exception {
        SiteId site = create("/", "New");
        assertThat(themeOptions(site)).containsExactly("stylesheet=\"qwa-child2\"|true", "template=\"qwa-block\"|true");
        SiteId sub = create("/blog/", "Blog");
        assertThat(themeOptions(sub)).containsExactly("stylesheet=\"qwa-child2\"|true", "template=\"qwa-block\"|true");
    }

    @Test
    void anExistingSiteWithoutThemOptionsGetsThemAtStartUpAndAStoredThemeIsKept() throws Exception {
        SiteId bare = create("/", "Bare");
        SiteId chosen = create("/", "Chosen");
        SiteId onlyStylesheet = create("/", "Only");
        SiteId archived = create("/", "Archived");
        scope.run(bare, () -> {
            options.delete(bare, "stylesheet");
            options.delete(bare, "template");
        });
        scope.run(chosen, () -> {
            options.set(chosen, "stylesheet", TextNode.valueOf("qwa-classic"), false);
            options.set(chosen, "template", TextNode.valueOf("qwa-classic"), false);
        });
        scope.run(onlyStylesheet, () -> {
            options.set(onlyStylesheet, "stylesheet", TextNode.valueOf("qwa-gone"), true);
            options.delete(onlyStylesheet, "template");
        });
        scope.run(archived, () -> {
            options.delete(archived, "stylesheet");
            options.delete(archived, "template");
        });
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_site set archived = ?, deleted = ? where id = ?",
                        true,
                        true,
                        archived.value()))
                .isEqualTo(1);
        assertThat(themeOptions(bare)).isEmpty();

        seed.seedEverySite();

        assertThat(themeOptions(bare)).containsExactly("stylesheet=\"qwa-child2\"|true", "template=\"qwa-block\"|true");
        assertThat(themeOptions(archived))
                .containsExactly("stylesheet=\"qwa-child2\"|true", "template=\"qwa-block\"|true");
        assertThat(themeOptions(chosen))
                .containsExactly("stylesheet=\"qwa-classic\"|false", "template=\"qwa-classic\"|false");
        assertThat(themeOptions(onlyStylesheet)).containsExactly("stylesheet=\"qwa-gone\"|true");
        assertThat(themeOptions(SiteId.of(1)))
                .containsExactly("stylesheet=\"qwa-child2\"|true", "template=\"qwa-block\"|true");

        seed.seedEverySite();
        assertThat(themeOptions(bare)).containsExactly("stylesheet=\"qwa-child2\"|true", "template=\"qwa-block\"|true");
    }
}
