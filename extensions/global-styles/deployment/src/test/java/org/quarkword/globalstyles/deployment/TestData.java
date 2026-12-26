package org.quarkword.globalstyles.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.persistence.runtime.SiteDefaults;

/** Rows written with plain JDBC, past every service and event: profiles, sites, options, posts and theme terms. */
public final class TestData {

    /** The main site, which the persistence migrations create. */
    public static final SiteId MAIN = SiteId.of(1);

    private TestData() {}

    public static UserId profile(AgroalDataSource dataSource, String label) {
        String subject = label + "-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)",
                subject,
                label,
                "n-" + UUID.randomUUID().toString().replace("-", "").substring(0, 30));
        return UserId.of(Jdbc.count(dataSource, "select id from qw_user_profile where subject = ?", subject));
    }

    /** A membership with {@code roles}, a JSON array such as {@code ["editor"]}. */
    public static void member(AgroalDataSource dataSource, SiteId site, UserId user, String roles) {
        Jdbc.update(
                dataSource,
                "insert into qw_site_membership (site_id, user_id, roles, capabilities) values (?, ?, " + TestDb.json()
                        + ", '{}')",
                site.value(),
                user.value(),
                roles);
    }

    /** A new site on its own domain with the options WordPress gives a new site; no {@code stylesheet} option. */
    public static SiteId site(AgroalDataSource dataSource) {
        String domain = "styles-" + UUID.randomUUID() + ".test";
        Jdbc.update(dataSource, "insert into qw_site (domain, path, name) values (?, '/', 'styles')", domain);
        SiteId site = SiteId.of(Jdbc.count(dataSource, "select id from qw_site where domain = ?", domain));
        for (Map.Entry<String, JsonNode> option :
                SiteDefaults.forNewSite("styles").entrySet()) {
            siteOption(dataSource, site, option.getKey(), option.getValue().toString());
        }
        return site;
    }

    /** A site with {@code stylesheet} as its {@code stylesheet} option, written past the options service. */
    public static SiteId site(AgroalDataSource dataSource, String stylesheet) {
        SiteId site = site(dataSource);
        siteOption(dataSource, site, "stylesheet", "\"" + stylesheet + "\"");
        return site;
    }

    /** Deletes a site that holds only options (as {@link #site} leaves it). */
    public static void deleteSite(AgroalDataSource dataSource, SiteId site) {
        Jdbc.update(dataSource, "delete from qw_option where site_id = ?", site.value());
        Jdbc.update(dataSource, "delete from qw_site where id = ?", site.value());
    }

    public static void siteOption(AgroalDataSource dataSource, SiteId site, String name, String json) {
        Jdbc.update(dataSource, "delete from qw_option where site_id = ? and name = ?", site.value(), name);
        Jdbc.update(
                dataSource,
                "insert into qw_option (site_id, name, value, autoload) values (?, ?, " + TestDb.json() + ", true)",
                site.value(),
                name,
                json);
    }

    /**
     * A global styles post of {@code status} holding {@code content}, dated {@code date} (its modification date too),
     * in the {@code wp_theme} term named {@code theme} (made when the site has none of that name).
     */
    public static PostId stylesPost(
            AgroalDataSource dataSource, SiteId site, String theme, String status, String date, String content) {
        String guid = "guid-" + UUID.randomUUID();
        Timestamp at = Timestamp.from(Instant.parse(date));
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at, published_at,"
                        + " modified_at, comment_status, ping_status, guid) values (?, 'wp_global_styles', ?, ?,"
                        + " 'Custom Styles', ?, '', ?, ?, ?, 'closed', 'closed', ?)",
                site.value(),
                status,
                "wp-global-styles-" + UUID.randomUUID(),
                content,
                at,
                at,
                at,
                guid);
        PostId post = PostId.of(Jdbc.count(dataSource, "select id from qw_post where guid = ?", guid));
        assign(dataSource, site, post, themeTerm(dataSource, site, theme));
        return post;
    }

    /** The site's {@code wp_theme} term named {@code name} exactly, made when missing. */
    public static TermId themeTerm(AgroalDataSource dataSource, SiteId site, String name) {
        List<String> found = Jdbc.strings(
                dataSource,
                "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and name = ?",
                site.value(),
                name);
        if (!found.isEmpty()) {
            return TermId.of(Long.parseLong(found.get(0)));
        }
        String slug = "t-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description)"
                        + " values (?, 'wp_theme', ?, ?, null, '')",
                site.value(),
                name,
                slug);
        return TermId.of(Jdbc.count(
                dataSource,
                "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = ?",
                site.value(),
                slug));
    }

    /** An assignment row written past the service; counts are not touched. */
    public static void assign(AgroalDataSource dataSource, SiteId site, PostId post, TermId term) {
        Jdbc.update(
                dataSource,
                "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                site.value(),
                post.value(),
                term.value());
    }

    /** The ids of the site's global styles posts, of any status, by id. */
    public static List<Long> stylesPosts(AgroalDataSource dataSource, SiteId site) {
        return Jdbc.strings(
                        dataSource,
                        "select id from qw_post where site_id = ? and type = 'wp_global_styles' order by id",
                        site.value())
                .stream()
                .map(Long::valueOf)
                .toList();
    }
}
