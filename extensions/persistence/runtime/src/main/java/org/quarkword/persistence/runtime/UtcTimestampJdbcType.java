package org.quarkword.persistence.runtime;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.type.descriptor.ValueBinder;
import org.hibernate.type.descriptor.ValueExtractor;
import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.type.descriptor.java.JavaType;
import org.hibernate.type.descriptor.jdbc.BasicBinder;
import org.hibernate.type.descriptor.jdbc.BasicExtractor;
import org.hibernate.type.descriptor.jdbc.TimestampUtcAsOffsetDateTimeJdbcType;

/**
 * Every {@code Instant} column, read and written through java.time on both databases, in UTC. PostgreSQL's
 * {@code timestamp with time zone} takes an {@code OffsetDateTime}, as Hibernate binds it by default. MySQL's {@code
 * datetime} takes the UTC wall time as a {@code LocalDateTime}: Hibernate's default for it reads through {@code
 * java.sql.Timestamp}, whose calendar is Julian before 15 October 1582, so such a date came back days off the stored
 * one and every save wrote the shifted value again. Both paths use the proleptic Gregorian calendar, so a date reads
 * back exactly as it was written, whatever its year.
 */
public class UtcTimestampJdbcType extends TimestampUtcAsOffsetDateTimeJdbcType {

    @Override
    public <X> ValueBinder<X> getBinder(JavaType<X> javaType) {
        ValueBinder<X> standard = super.getBinder(javaType);
        return new BasicBinder<>(javaType, this) {
            @Override
            protected void doBind(PreparedStatement statement, X value, int index, WrapperOptions options)
                    throws SQLException {
                if (mysql(options)) {
                    statement.setObject(index, wall(javaType.unwrap(value, Instant.class, options)));
                } else {
                    standard.bind(statement, value, index, options);
                }
            }

            @Override
            protected void doBind(CallableStatement statement, X value, String name, WrapperOptions options)
                    throws SQLException {
                if (mysql(options)) {
                    statement.setObject(name, wall(javaType.unwrap(value, Instant.class, options)));
                } else {
                    standard.bind(statement, value, name, options);
                }
            }
        };
    }

    @Override
    public <X> ValueExtractor<X> getExtractor(JavaType<X> javaType) {
        ValueExtractor<X> standard = super.getExtractor(javaType);
        return new BasicExtractor<>(javaType, this) {
            @Override
            protected X doExtract(ResultSet rows, int index, WrapperOptions options) throws SQLException {
                return mysql(options)
                        ? fromWall(rows.getObject(index, LocalDateTime.class), options)
                        : standard.extract(rows, index, options);
            }

            @Override
            protected X doExtract(CallableStatement statement, int index, WrapperOptions options) throws SQLException {
                return mysql(options)
                        ? fromWall(statement.getObject(index, LocalDateTime.class), options)
                        : standard.extract(statement, index, options);
            }

            @Override
            protected X doExtract(CallableStatement statement, String name, WrapperOptions options)
                    throws SQLException {
                return mysql(options)
                        ? fromWall(statement.getObject(name, LocalDateTime.class), options)
                        : standard.extract(statement, name, options);
            }

            private X fromWall(LocalDateTime wall, WrapperOptions options) {
                return javaType.wrap(wall == null ? null : wall.toInstant(ZoneOffset.UTC), options);
            }
        };
    }

    private static boolean mysql(WrapperOptions options) {
        return options.getDialect() instanceof MySQLDialect;
    }

    /** The UTC wall time MySQL's {@code datetime} stores. */
    private static LocalDateTime wall(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
