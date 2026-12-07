package org.quarkword.importwxr.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.lib.wxr.WxrProblem;

/**
 * The report phase: the last thing a job adds to what it tells. The counts, the skipped kinds and the problems of the
 * earlier phases are in the job already, stored batch by batch; here the job adds what the reader had to repair or
 * noticed in the file, each with its line and column: a character XML does not allow, a bare {@code &}, an unknown
 * namespace, a file that ends before its document does. Its code is {@code wxr:} and the kind, in lower case. The
 * reader keeps the first thousand and a marker for the rest.
 *
 * <p>Their slots are reserved from the start of every run ({@link #reserve}), so the problems of the earlier phases
 * never crowd them out. When they are more than the job keeps, the ones that say the reading stopped (a file cut off,
 * broken XML) and the reader's own marker go first.
 *
 * <p>The phase's position is 1 once they are added, so a job that is resumed here does not add them twice.
 */
@ApplicationScoped
public class ReportStep implements ImportStep {

    /** The start of the code of a problem the reader found in the file, before the kind. */
    static final String WXR = "wxr:";

    /** The longest text of such a problem. */
    static final int MAX_DETAIL = 300;

    /** The repairs that say where and why the reading stopped: kept first when not all can be. */
    private static final Set<WxrProblem.Kind> STOPPED =
            EnumSet.of(WxrProblem.Kind.TRUNCATED, WxrProblem.Kind.MALFORMED, WxrProblem.Kind.TOO_MANY_PROBLEMS);

    @Override
    public ImportPhase phase() {
        return ImportPhase.REPORT;
    }

    @Override
    public void run(ImportContext context) {
        if (context.position() > 0) {
            return;
        }
        List<WxrProblem> repairs = context.firstPass().repairs();
        if (repairs.isEmpty()) {
            return;
        }
        List<WxrProblem> ordered = repairs;
        if (repairs.size() > context.problems().max()) {
            ordered = new ArrayList<>(repairs.size());
            for (WxrProblem repair : repairs) {
                if (STOPPED.contains(repair.kind())) {
                    ordered.add(repair);
                }
            }
            for (WxrProblem repair : repairs) {
                if (!STOPPED.contains(repair.kind())) {
                    ordered.add(repair);
                }
            }
        }
        List<WxrProblem> added = ordered;
        context.batch(1, () -> {
            for (WxrProblem repair : added) {
                context.problems().addReserved(problem(repair));
            }
            return null;
        });
    }

    /**
     * Keeps a slot of the job's problems for each repair of the file, unless the job is past adding them: called once
     * the file has been read, before any phase runs.
     */
    static void reserve(ImportContext context) {
        if (context.phase().ordinal() > ImportPhase.REPORT.ordinal()
                || (context.phase() == ImportPhase.REPORT && context.position() > 0)) {
            return;
        }
        context.problems().reserve(context.firstPass().repairs().size());
    }

    static ImportProblem problem(WxrProblem repair) {
        String detail = repair.detail() == null ? "" : repair.detail();
        return new ImportProblem(
                WXR + repair.kind().name().toLowerCase(Locale.ROOT),
                repair.line(),
                repair.column(),
                Optional.empty(),
                detail.length() > MAX_DETAIL ? detail.substring(0, MAX_DETAIL) : detail);
    }
}
