package org.quarkword.importwxr.runtime;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * What a job created or matched ({@link #add}) and what it left out on purpose ({@link #skip}), by kind, in the order
 * the kinds first came up. Not thread-safe: a job's run owns it.
 */
public final class Counts {

    private final Map<String, Long> counts;

    private final Map<String, Long> skipped;

    Counts(Map<String, Long> counts, Map<String, Long> skipped) {
        this.counts = new LinkedHashMap<>(counts);
        this.skipped = new LinkedHashMap<>(skipped);
    }

    public static Counts empty() {
        return new Counts(Map.of(), Map.of());
    }

    /** Adds one to {@code kind}. */
    public void add(String kind) {
        add(kind, 1);
    }

    public void add(String kind, long n) {
        counts.merge(Objects.requireNonNull(kind, "kind"), n, Long::sum);
    }

    /** Adds one to the skipped {@code kind}. */
    public void skip(String kind) {
        skip(kind, 1);
    }

    public void skip(String kind, long n) {
        skipped.merge(Objects.requireNonNull(kind, "kind"), n, Long::sum);
    }

    /** The count of {@code kind}; 0 when it never came up. */
    public long count(String kind) {
        return counts.getOrDefault(kind, 0L);
    }

    public long skipped(String kind) {
        return skipped.getOrDefault(kind, 0L);
    }

    public Map<String, Long> counts() {
        return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(counts));
    }

    public Map<String, Long> skipped() {
        return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(skipped));
    }

    Counts copy() {
        return new Counts(counts, skipped);
    }

    void restore(Counts from) {
        counts.clear();
        counts.putAll(from.counts);
        skipped.clear();
        skipped.putAll(from.skipped);
    }
}
