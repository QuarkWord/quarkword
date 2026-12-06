package org.quarkword.importwxr.runtime;

import java.util.Objects;
import org.quarkword.core.SiteId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportState;

/** A job that is ending without finishing, as its {@link ImportAbortHook}s see it. */
public final class AbortContext {

    /** What runs a hook's work as the system: the job's run. */
    interface SystemWork {
        <T> T asSystem(AbortContext context, ImportContext.Work<T> work);
    }

    private final SystemWork system;

    private final ImportId id;

    private final SiteId site;

    final int version;

    private final ImportState state;

    AbortContext(SystemWork system, ImportId id, SiteId site, int version, ImportState state) {
        this.system = system;
        this.id = id;
        this.site = site;
        this.version = version;
        this.state = state;
    }

    public ImportId id() {
        return id;
    }

    public SiteId site() {
        return site;
    }

    /** {@code FAILED} or {@code CANCELLED}. */
    public ImportState state() {
        return state;
    }

    /**
     * Runs {@code work} bound to the site as the system, in a transaction of its own, while the job is still this
     * worker's.
     *
     * @throws ImportStopped (lost) when another worker took the job over
     */
    public <T> T asSystem(ImportContext.Work<T> work) {
        Objects.requireNonNull(work, "work");
        return system.asSystem(this, work);
    }
}
