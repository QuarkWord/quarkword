package org.quarkword.importwxr.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import java.util.Map;
import java.util.UUID;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.persistence.runtime.SiteDefaults;

/** Rows written with plain JDBC: profiles, sites with their defaults, memberships and options. */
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

    /** Gives a member other roles. */
    public static void roles(AgroalDataSource dataSource, SiteId site, UserId user, String roles) {
        Jdbc.update(
                dataSource,
                "update qw_site_membership set roles = " + TestDb.json() + " where site_id = ? and user_id = ?",
                roles,
                site.value(),
                user.value());
    }

    /** A new site on its own domain with the options WordPress gives a new site. */
    public static SiteId site(AgroalDataSource dataSource) {
        String domain = "import-" + UUID.randomUUID() + ".test";
        Jdbc.update(dataSource, "insert into qw_site (domain, path, name) values (?, '/', 'import')", domain);
        SiteId site = SiteId.of(Jdbc.count(dataSource, "select id from qw_site where domain = ?", domain));
        for (Map.Entry<String, JsonNode> option :
                SiteDefaults.forNewSite("import").entrySet()) {
            siteOption(dataSource, site, option.getKey(), option.getValue().toString());
        }
        return site;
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

    /** A job row written past the service, in {@code state}, with {@code activeSite} as its active marker. */
    public static long job(AgroalDataSource dataSource, SiteId site, UserId user, String state, Long activeSite) {
        String name = "job-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_import_job (site_id, user_id, state, phase, source_name, options, counts, problems,"
                        + " active_site_id, created_at) values (?, ?, ?, 'AUTHORS', ?, " + TestDb.json() + ", "
                        + TestDb.json() + ", " + TestDb.json() + ", ?, " + TestDb.now() + ")",
                site.value(),
                user == null ? null : user.value(),
                state,
                name,
                "{}",
                "{}",
                "[]",
                activeSite);
        return Jdbc.count(dataSource, "select id from qw_import_job where source_name = ?", name);
    }

    /** A map row written past the service. */
    public static void mapRow(
            AgroalDataSource dataSource, SiteId site, String source, String kind, String oldKey, Long job) {
        Jdbc.update(
                dataSource,
                "insert into qw_import_map (site_id, source, source_hash, kind, old_key, new_id, job_id, created)"
                        + " values (?, ?, ?, ?, ?, 1, ?, true)",
                site.value(),
                source,
                org.quarkword.importwxr.runtime.ImportMap.hash(source),
                kind,
                oldKey,
                job);
    }
}
