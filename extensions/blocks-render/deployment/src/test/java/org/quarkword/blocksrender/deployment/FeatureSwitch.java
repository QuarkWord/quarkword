package org.quarkword.blocksrender.deployment;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.quarkword.persistence.SiteScopedNativeSql;

/**
 * Turns the main site's media feature off past the services (its {@code qw_features} option), for
 * {@link MediaFeatureOffDbTest}; it names the site in its SQL.
 */
@SiteScopedNativeSql
final class FeatureSwitch {

    private FeatureSwitch() {}

    static void mediaOff(DataSource dataSource) throws SQLException {
        String json = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement delete =
                    connection.prepareStatement("delete from qw_option where site_id = 1 and name = 'qw_features'")) {
                delete.executeUpdate();
            }
            try (PreparedStatement insert = connection.prepareStatement(
                    "insert into qw_option (site_id, name, value, autoload) values (1, 'qw_features', " + json
                            + ", true)")) {
                insert.setString(1, "{\"media\": false}");
                insert.executeUpdate();
            }
        }
    }
}
