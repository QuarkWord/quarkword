package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;

class SchemaDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(SchemaDbTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Test
    void theImportBandRunsAfterTheTaxonomyBand() {
        assertThat(Jdbc.strings(
                        dataSource,
                        "select script from qw_schema_history where success = true and type = 'SQL'"
                                + " order by installed_rank"))
                .containsSubsequence(
                        "db/quarkword/" + TestDb.kind() + "/V5_001__taxonomy_create_tables.sql",
                        "db/quarkword/" + TestDb.kind() + "/V8_001__import_create_tables.sql");
    }

    @Test
    void tablesAndUniqueKey() {
        SiteId site = TestData.site(dataSource);
        long job = TestData.job(dataSource, site, null, "DONE", null);
        TestData.mapRow(dataSource, site, "http://old.example.test", "post", "100", job);
        assertThatThrownBy(() -> TestData.mapRow(dataSource, site, "http://old.example.test", "post", "100", null))
                .satisfies(failure -> assertThat(Failures.messages(failure)).contains("qw_import_map_uq"));
        // another kind, source or site is another key
        TestData.mapRow(dataSource, site, "http://old.example.test", "term", "100", job);
        TestData.mapRow(dataSource, site, "http://other.example.test", "post", "100", job);
        TestData.mapRow(dataSource, TestData.MAIN, "http://old.example.test", "post", "100", null);
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_import_map where site_id = ?", site.value()))
                .isEqualTo(3);

        Jdbc.update(dataSource, "delete from qw_site where id = ?", site.value());
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_import_map where site_id = ?", site.value()))
                .isZero();
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_import_job where site_id = ?", site.value()))
                .isZero();
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_import_map where site_id = ? and source = ?",
                        TestData.MAIN.value(),
                        "http://old.example.test"))
                .isEqualTo(1);
        Jdbc.update(
                dataSource,
                "delete from qw_import_map where site_id = ? and source = ?",
                TestData.MAIN.value(),
                "http://old.example.test");
    }

    @Test
    void aSiteHasOneActiveJob() {
        SiteId site = TestData.site(dataSource);
        TestData.job(dataSource, site, null, "QUEUED", site.value());
        assertThatThrownBy(() -> TestData.job(dataSource, site, null, "RUNNING", site.value()))
                .satisfies(failure -> assertThat(Failures.messages(failure)).contains("qw_import_job_active_uq"));
        // ended jobs hold no marker, however many there are
        TestData.job(dataSource, site, null, "DONE", null);
        TestData.job(dataSource, site, null, "FAILED", null);
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_import_job where site_id = ?", site.value()))
                .isEqualTo(3);
        Jdbc.update(dataSource, "delete from qw_site where id = ?", site.value());
    }

    @Test
    void aDeletedProfileLeavesItsJobsWithoutUserAndADeletedJobItsMapRows() {
        SiteId site = TestData.site(dataSource);
        UserId user = TestData.profile(dataSource, "gone");
        long job = TestData.job(dataSource, site, user, "DONE", null);
        TestData.mapRow(dataSource, site, "http://old.example.test", "author", "gone", job);
        Jdbc.update(dataSource, "delete from qw_user_profile where id = ?", user.value());
        assertThat(Jdbc.strings(dataSource, "select user_id from qw_import_job where id = ?", job))
                .containsExactly((String) null);
        Jdbc.update(dataSource, "delete from qw_import_job where id = ?", job);
        assertThat(Jdbc.strings(dataSource, "select job_id from qw_import_map where site_id = ?", site.value()))
                .containsExactly((String) null);
        Jdbc.update(dataSource, "delete from qw_site where id = ?", site.value());
    }

    @Test
    void theJsonColumnsHoldOnlyJson() {
        SiteId site = TestData.site(dataSource);
        assertThatThrownBy(() -> Jdbc.update(
                        dataSource,
                        "insert into qw_import_job (site_id, state, phase, source_name, options, counts, problems,"
                                + " created_at) values (?, 'DONE', 'AUTHORS', 'x', " + TestDb.json() + ", '{}', '[]', "
                                + TestDb.now() + ")",
                        site.value(),
                        "not json"))
                .satisfies(failure -> assertThat(Failures.messages(failure))
                        .contains(
                                TestDb.kind().equals("mysql")
                                        ? "qw_import_job_options_json"
                                        : "invalid input syntax for type json"));
        Jdbc.update(dataSource, "delete from qw_site where id = ?", site.value());
    }
}
