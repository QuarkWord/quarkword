package org.quarkword.persistence.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.persistence.runtime.SiteEntity;
import org.quarkword.persistence.runtime.SiteRepository;

/**
 * An {@code Instant} column round-trips exactly on both databases, whatever its year: a date before the Gregorian
 * calendar's start (15 October 1582) reads back as written and stays put through later saves of the row, and binds as
 * a query parameter to the same stored value.
 */
class EarlyDatesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = DbApp.with(EarlyDatesDbTest.class);

    private static final List<Instant> DATES = List.of(
            Instant.parse("1000-01-01T00:00:00Z"),
            Instant.parse("1582-10-04T12:00:00Z"),
            Instant.parse("1582-10-15T00:00:00Z"),
            Instant.parse("2026-12-08T09:30:15.123456Z"),
            Instant.parse("9999-12-31T23:59:59Z"));

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    SiteRepository sites;

    @Test
    void datesOfAnyYearReadBackAsWrittenAndSurviveSaves() {
        for (Instant date : DATES) {
            long id = QuarkusTransaction.requiringNew().call(() -> {
                SiteEntity site = SiteEntity.create("early-" + UUID.randomUUID() + ".test", "/", "Early", date);
                sites.persist(site);
                return site.id;
            });
            for (int save = 1; save <= 2; save++) {
                int round = save;
                QuarkusTransaction.requiringNew().run(() -> {
                    SiteEntity site = sites.findById(id);
                    assertThat(site.registeredAt)
                            .as("read before save %d of %s", round, date)
                            .isEqualTo(date);
                    site.name = "Early " + round;
                });
            }
            assertThat(stored(id)).as("stored text of %s", date).isEqualTo(text(date));
            long matching = QuarkusTransaction.requiringNew()
                    .call(() -> sites.count("id = ?1 and registeredAt = ?2", id, date));
            assertThat(matching).as("parameter equal to %s", date).isEqualTo(1);
        }
    }

    /** The stored value as UTC text, read past Hibernate. */
    private String stored(long id) {
        String sql = TestDb.kind().equals("postgresql")
                ? "select to_char(registered_at at time zone 'UTC', 'YYYY-MM-DD HH24:MI:SS.US') from qw_site where id = ?"
                : "select date_format(registered_at, '%Y-%m-%d %H:%i:%s.%f') from qw_site where id = ?";
        return Jdbc.strings(dataSource, sql, id).getFirst();
    }

    private static String text(Instant date) {
        String plain = date.toString().replace('T', ' ').replace("Z", "");
        int dot = plain.indexOf('.');
        String fraction = dot < 0 ? "" : plain.substring(dot + 1);
        String seconds = dot < 0 ? plain : plain.substring(0, dot);
        return seconds + "." + (fraction + "000000").substring(0, 6);
    }
}
