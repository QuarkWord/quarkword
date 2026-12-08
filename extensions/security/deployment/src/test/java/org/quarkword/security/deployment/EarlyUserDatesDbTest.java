package org.quarkword.security.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.UserId;
import org.quarkword.security.runtime.UserProfileRepository;

/**
 * A user's dates before the Gregorian calendar's start read back as written on both databases, and saves of the
 * profile that do not touch them leave them alone.
 */
class EarlyUserDatesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = SecurityApp.with(EarlyUserDatesDbTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    UserProfileRepository profiles;

    @Test
    void aLastLoginInTheYear1000StaysPut() {
        UserId user = TestData.profile(dataSource, "early");
        Instant login = Instant.parse("1000-01-01T00:00:00Z");
        QuarkusTransaction.requiringNew().run(() -> profiles.findById(user.value()).lastLoginAt = login);
        for (int save = 1; save <= 2; save++) {
            String name = "Early " + save;
            QuarkusTransaction.requiringNew().run(() -> {
                var profile = profiles.findById(user.value());
                assertThat(profile.lastLoginAt).isEqualTo(login);
                profile.displayName = name;
            });
        }
        String sql = TestDb.kind().equals("postgresql")
                ? "select to_char(last_login_at at time zone 'UTC', 'YYYY-MM-DD HH24:MI:SS') from qw_user_profile"
                        + " where id = ?"
                : "select date_format(last_login_at, '%Y-%m-%d %H:%i:%s') from qw_user_profile where id = ?";
        assertThat(Jdbc.strings(dataSource, sql, user.value())).containsExactly("1000-01-01 00:00:00");
    }
}
