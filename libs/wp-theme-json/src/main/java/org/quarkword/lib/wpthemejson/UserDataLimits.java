package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Caps QuarkWord applies to theme.json data where WordPress has none. Two kinds:
 *
 * <ul>
 *   <li>{@code maxSpacingScaleSteps} applies whenever a document is built through an environment holding these
 *       limits: a spacing scale above it is read as absent and the document reports a warning (see
 *       {@link ThemeJson#warnings()}); WordPress itself would build it, or run out of memory trying;
 *   <li>{@code maxPresetsPerList} and {@code maxDepth} apply to the user's styles through {@link #check}, before the
 *       data is read: the caller rejects data above them (and logs the reason) where WordPress accepts it.
 * </ul>
 *
 * Every cap is on by default: {@link #defaults()} holds the documented defaults; {@link #none()} turns every cap
 * off, as WordPress runs. A cap of 0 means no cap.
 *
 * @param maxSpacingScaleSteps the most {@code steps} a spacing scale may ask for
 * @param maxPresetsPerList the most items one preset list of the user's styles may hold (per origin key when the
 *     list is keyed by origin)
 * @param maxDepth the most nested arrays (objects and lists) the user's styles may hold, the document itself counting
 *     as one
 */
public record UserDataLimits(long maxSpacingScaleSteps, int maxPresetsPerList, int maxDepth) {

    /** The default cap on spacing scale steps: two million (about one million sizes). */
    public static final long DEFAULT_MAX_SPACING_SCALE_STEPS = 2_000_000L;

    /** The default cap on the items of one preset list of the user's styles: one thousand. */
    public static final int DEFAULT_MAX_PRESETS_PER_LIST = 1_000;

    /** The default cap on the nesting of the user's styles: 64 arrays. */
    public static final int DEFAULT_MAX_DEPTH = 64;

    private static final UserDataLimits DEFAULTS =
            new UserDataLimits(DEFAULT_MAX_SPACING_SCALE_STEPS, DEFAULT_MAX_PRESETS_PER_LIST, DEFAULT_MAX_DEPTH);
    private static final UserDataLimits NONE = new UserDataLimits(0, 0, 0);

    /**
     * @throws IllegalArgumentException for a negative cap
     */
    public UserDataLimits {
        if (maxSpacingScaleSteps < 0) {
            throw new IllegalArgumentException("maxSpacingScaleSteps must not be negative: " + maxSpacingScaleSteps);
        }
        if (maxPresetsPerList < 0) {
            throw new IllegalArgumentException("maxPresetsPerList must not be negative: " + maxPresetsPerList);
        }
        if (maxDepth < 0) {
            throw new IllegalArgumentException("maxDepth must not be negative: " + maxDepth);
        }
    }

    /** This cap on spacing scale steps, the other caps at their defaults. */
    public UserDataLimits(long maxSpacingScaleSteps) {
        this(maxSpacingScaleSteps, DEFAULT_MAX_PRESETS_PER_LIST, DEFAULT_MAX_DEPTH);
    }

    /** These caps on preset lists and nesting, the spacing scale cap at its default. */
    public UserDataLimits(int maxPresetsPerList, int maxDepth) {
        this(DEFAULT_MAX_SPACING_SCALE_STEPS, maxPresetsPerList, maxDepth);
    }

    /** The documented default caps. */
    public static UserDataLimits defaults() {
        return DEFAULTS;
    }

    /** No caps: every document is read as WordPress reads it. */
    public static UserDataLimits none() {
        return NONE;
    }

    /**
     * Whether the user's styles (the decoded content of the user's global styles post, any shape) are within the
     * caps on nesting and preset lists: empty when they are, else the first reason found, naming the path (keys
     * joined with {@code .}). Preset lists are those of the root settings and of each block's settings, flat or keyed
     * by origin.
     */
    public Optional<String> check(JsonNode userData) {
        Objects.requireNonNull(userData, "userData");
        if (maxDepth > 0) {
            Optional<String> deep = deepest(userData);
            if (deep.isPresent()) {
                return deep;
            }
        }
        if (maxPresetsPerList > 0) {
            JsonNode settings = PhpArrays.get(userData, "settings");
            Optional<String> root = presetLists(settings, List.of("settings"));
            if (root.isPresent()) {
                return root;
            }
            JsonNode blocks = PhpArrays.get(settings, "blocks");
            if (PhpArrays.isArray(blocks)) {
                for (Map.Entry<String, JsonNode> block :
                        PhpArrays.asObject(blocks).properties()) {
                    Optional<String> found =
                            presetLists(block.getValue(), List.of("settings", "blocks", block.getKey()));
                    if (found.isPresent()) {
                        return found;
                    }
                }
            }
        }
        return Optional.empty();
    }

    /** True when a spacing scale with this many steps is above the cap. */
    boolean spacingScaleStepsAbove(double steps) {
        return maxSpacingScaleSteps > 0 && !(steps <= maxSpacingScaleSteps);
    }

    /** The first array nested deeper than the cap, found without recursion. */
    private Optional<String> deepest(JsonNode data) {
        record Step(JsonNode node, int depth, Step parent, String key) {}
        Deque<Step> work = new ArrayDeque<>();
        work.push(new Step(data, 1, null, null));
        while (!work.isEmpty()) {
            Step step = work.pop();
            if (!PhpArrays.isArray(step.node())) {
                continue;
            }
            if (step.depth() > maxDepth) {
                List<String> keys = new ArrayList<>();
                for (Step s = step; s.parent() != null; s = s.parent()) {
                    keys.add(0, s.key());
                }
                return Optional.of("the user's styles nest more than " + maxDepth + " arrays at "
                        + (keys.isEmpty() ? "the top level" : printable(keys)));
            }
            List<Map.Entry<String, JsonNode>> entries = new ArrayList<>();
            PhpArrays.asObject(step.node()).fields().forEachRemaining(entries::add);
            for (int i = entries.size() - 1; i >= 0; i--) {
                Map.Entry<String, JsonNode> e = entries.get(i);
                if (PhpArrays.isArray(e.getValue())) {
                    work.push(new Step(e.getValue(), step.depth() + 1, step, e.getKey()));
                }
            }
        }
        return Optional.empty();
    }

    /** The first preset list of one settings node holding more items than the cap. */
    private Optional<String> presetLists(JsonNode settings, List<String> prefix) {
        if (!PhpArrays.isArray(settings)) {
            return Optional.empty();
        }
        for (String[] kind : Sanitizer.PRESETS) {
            JsonNode presets = PhpArrays.getPath(settings, kind);
            if (!PhpArrays.isArray(presets)) {
                continue;
            }
            List<String> path = new ArrayList<>(prefix);
            path.addAll(List.of(kind));
            if (PhpArrays.hasIndexZero(presets)) {
                if (presets.size() > maxPresetsPerList) {
                    return Optional.of(tooMany(path, presets.size()));
                }
                continue;
            }
            for (Iterator<Map.Entry<String, JsonNode>> it =
                            PhpArrays.asObject(presets).fields();
                    it.hasNext(); ) {
                Map.Entry<String, JsonNode> origin = it.next();
                if (PhpArrays.isArray(origin.getValue()) && origin.getValue().size() > maxPresetsPerList) {
                    List<String> keyed = new ArrayList<>(path);
                    keyed.add(origin.getKey());
                    return Optional.of(tooMany(keyed, origin.getValue().size()));
                }
            }
        }
        return Optional.empty();
    }

    private String tooMany(List<String> path, int size) {
        return printable(path) + " holds " + size + " presets, more than " + maxPresetsPerList;
    }

    /** The longest key a reason prints; a longer key is cut there and marked with {@code ...}. */
    static final int REASON_KEY_LENGTH = 64;

    /**
     * A path as a reason prints it, safe to log: keys joined with {@code .}, each cut to {@value #REASON_KEY_LENGTH}
     * characters, control characters (below U+0020, and U+007F) written as backslash-u escapes.
     */
    static String printable(List<String> path) {
        StringBuilder out = new StringBuilder();
        for (String key : path) {
            if (!out.isEmpty()) {
                out.append('.');
            }
            int end = Math.min(key.length(), REASON_KEY_LENGTH);
            for (int i = 0; i < end; i++) {
                char c = key.charAt(i);
                if (c < 0x20 || c == 0x7f) {
                    out.append(String.format(java.util.Locale.ROOT, "\\u%04X", (int) c));
                } else {
                    out.append(c);
                }
            }
            if (key.length() > REASON_KEY_LENGTH) {
                out.append("...");
            }
        }
        return out.toString();
    }
}
