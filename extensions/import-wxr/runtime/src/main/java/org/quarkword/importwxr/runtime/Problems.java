package org.quarkword.importwxr.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.quarkword.importwxr.ImportProblem;

/**
 * A job's problems: at most a configured number are kept, the rest are only counted, and {@link #list} ends with one
 * marker giving that count. Slots can be {@linkplain #reserve reserved} for problems that are known early and added
 * last, such as what the reader repaired in the file: other problems then leave them free. Not thread-safe: a job's
 * run owns it.
 */
public final class Problems {

    /** The code of the marker that stands for the problems that were not kept. */
    public static final String TOO_MANY = "quarkword_import_too_many_problems";

    private final int max;

    private final List<ImportProblem> kept;

    private long dropped;

    /** Slots kept free for {@link #addReserved}; not stored, set again by each run. */
    private int reserved;

    Problems(int max, List<ImportProblem> kept, long dropped) {
        if (max < 0) {
            throw new IllegalArgumentException("max must not be negative");
        }
        this.max = max;
        this.kept = new ArrayList<>(kept);
        this.dropped = dropped;
    }

    /** No problems yet, keeping at most {@code max}. */
    public static Problems empty(int max) {
        return new Problems(max, List.of(), 0);
    }

    /** Adds a problem; past the limit, less the reserved slots, it is only counted. */
    public void add(ImportProblem problem) {
        Objects.requireNonNull(problem, "problem");
        if (kept.size() < max - reserved) {
            kept.add(problem);
        } else {
            dropped++;
        }
    }

    /**
     * Keeps {@code slots} slots (at most the limit) free for {@link #addReserved}, from now on: problems added with
     * {@link #add} are only counted once the slots that are left are reached. Replaces an earlier reservation.
     */
    public void reserve(int slots) {
        if (slots < 0) {
            throw new IllegalArgumentException("slots must not be negative");
        }
        reserved = Math.min(slots, max);
    }

    /** Adds a problem a slot was reserved for, using up that slot; past the limit it is only counted. */
    public void addReserved(ImportProblem problem) {
        Objects.requireNonNull(problem, "problem");
        if (kept.size() < max) {
            kept.add(problem);
        } else {
            dropped++;
        }
        if (reserved > 0) {
            reserved--;
        }
    }

    /** The problems kept, then the marker when some were not. */
    public List<ImportProblem> list() {
        if (dropped == 0) {
            return List.copyOf(kept);
        }
        List<ImportProblem> all = new ArrayList<>(kept);
        all.add(marker(dropped));
        return List.copyOf(all);
    }

    /** How many problems were added, kept or not. */
    public long count() {
        return kept.size() + dropped;
    }

    long dropped() {
        return dropped;
    }

    List<ImportProblem> kept() {
        return List.copyOf(kept);
    }

    int max() {
        return max;
    }

    Problems copy() {
        Problems copy = new Problems(max, kept, dropped);
        copy.reserved = reserved;
        return copy;
    }

    void restore(Problems from) {
        kept.clear();
        kept.addAll(from.kept);
        dropped = from.dropped;
        reserved = from.reserved;
    }

    static ImportProblem marker(long dropped) {
        return ImportProblem.of(TOO_MANY, dropped + " more problems were not kept.");
    }
}
