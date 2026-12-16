package org.quarkword.coreblocks.deployment;

import io.quarkus.hibernate.orm.PersistenceUnitExtension;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import org.hibernate.resource.jdbc.spi.StatementInspector;

/**
 * Records the statements QuarkWord's persistence unit sends while a test records them (shared by the test and the bean
 * Hibernate calls). A test class adds it to its archive to see what a render reads and writes.
 */
@PersistenceUnitExtension("quarkword")
@ApplicationScoped
public class SqlStatements implements StatementInspector {

    private static final AtomicBoolean RECORDING = new AtomicBoolean();

    private static final List<String> STATEMENTS = new CopyOnWriteArrayList<>();

    @Override
    public String inspect(String sql) {
        if (RECORDING.get()) {
            STATEMENTS.add(sql);
        }
        return sql;
    }

    /** Forgets what was recorded and records from now on. */
    public static void start() {
        STATEMENTS.clear();
        RECORDING.set(true);
    }

    /** Stops recording and answers what was recorded, in order. */
    public static List<String> stop() {
        RECORDING.set(false);
        return List.copyOf(STATEMENTS);
    }
}
