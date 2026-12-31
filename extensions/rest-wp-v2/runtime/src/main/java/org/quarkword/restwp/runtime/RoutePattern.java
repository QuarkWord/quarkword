package org.quarkword.restwp.runtime;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A route pattern in WordPress's form, matched without regular expressions: literal text and the named groups
 * {@code (?P<name>[\d]+)} (ASCII digits), {@code (?P<name>[\w-]+)} and {@code (?P<name>[a-zA-Z0-9_-]+)} (ASCII
 * letters, digits, {@code _} and {@code -}), at most one group per path segment; and two groups that fill whole path
 * segments: {@code (?P<name>[a-z0-9-]+/[a-z0-9-]+)} (exactly two segments of ASCII letters, digits and {@code -},
 * captured with the {@code /} between them) and WordPress's stylesheet group
 * {@code (?P<name>[^\/:<>\*\?"\|]+(?:\/[^\/:<>\*\?"\|]+)?)} (one or two segments of any characters but
 * {@code / : < > * ? " |}, captured with the inner {@code /}); and two classes that hold {@code /} themselves, so
 * that their group takes any number of whole path segments, empty ones included, as long as it is not empty: the
 * global styles id {@code (?P<name>[\/\d+]+)} (ASCII digits, {@code +} and {@code /}) and the variations stylesheet
 * {@code (?P<name>[\/\s%\w\.\(\)\[\]\@_\-]+)} (ASCII letters, digits, {@code _}, white space as the route
 * expressions know it, {@code % . ( ) [ ] @ -} and {@code /}); and WordPress's template id
 * {@code (?P<name>([^\/:<>\*\?"\|]+(?:\/[^\/:<>\*\?"\|]+)?)[\/\w%-]+)}, which takes any number of whole
 * segments too: a theme name of one segment, or two joined by one {@code /}, of any characters but
 * {@code / : < > * ? " |}, then a run of at least one of {@code / % - _}, ASCII letters and digits (so the value ends
 * with such a character). A pattern has at most one group whose width in segments varies (a stylesheet group or one
 * of these three). Matching walks the path's segments once, without backtracking:
 * within a segment the group runs from the end of the literal prefix to the start of the literal suffix, which is the
 * only place the greedy group of the expression can end, and the segments a group of varying width takes follow from
 * how many the path has, so the work is linear in the path. Literals and classes compare ignoring ASCII case, as
 * WordPress's case-insensitive route expressions do; like their {@code $}, the end of the pattern also matches before
 * one final line feed, which a group ending the pattern takes as one of its characters when its value may end with
 * one (as its greedy class does).
 */
public final class RoutePattern {

    private static final String GROUP = "(?P<";

    /** The characters a stylesheet group refuses (besides {@code /}, which separates its segments). */
    private static final String NOT_IN_STYLESHEET = ":<>*?\"|";

    /** The characters a variations stylesheet group takes besides letters, digits, {@code _} and white space. */
    private static final String IN_STYLESHEETS = "%.()[]@-";

    /** A group's character class, by the text that follows its name in the pattern. */
    private enum Kind {
        DIGITS("[\\d]+)", false, false),
        WORD("[\\w-]+)", false, false),
        NAMESPACE("[a-zA-Z0-9_-]+)", false, false),
        PAIR("[a-z0-9-]+/[a-z0-9-]+)", true, false),
        STYLESHEET("[^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)", true, false),
        IDS("[\\/\\d+]+)", true, true),
        STYLESHEETS("[\\/\\s%\\w\\.\\(\\)\\[\\]\\@_\\-]+)", true, true),
        TEMPLATE_ID("([^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)[\\/\\w%-]+)", true, true);

        final String text;

        /** Whether the group fills whole path segments, more than one possibly. */
        final boolean segments;

        /** Whether the group's class holds {@code /}: it takes any number of segments, empty ones among them. */
        final boolean open;

        Kind(String text, boolean segments, boolean open) {
            this.text = text;
            this.segments = segments;
            this.open = open;
        }

        /** Whether the number of path segments the group takes depends on the path. */
        boolean varies() {
            return this == STYLESHEET || open;
        }

        /** Whether {@code c} belongs to one segment of the group. */
        boolean accepts(char c) {
            boolean digit = c >= '0' && c <= '9';
            boolean letter = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
            return switch (this) {
                case DIGITS -> digit;
                case WORD, NAMESPACE -> digit || letter || c == '_' || c == '-';
                case PAIR -> digit || letter || c == '-';
                case STYLESHEET -> c != '/' && NOT_IN_STYLESHEET.indexOf(c) < 0;
                case IDS -> digit || c == '+';
                case TEMPLATE_ID -> c != '/' && NOT_IN_STYLESHEET.indexOf(c) < 0;
                case STYLESHEETS ->
                    digit
                            || letter
                            || c == '_'
                            || IN_STYLESHEETS.indexOf(c) >= 0
                            || c == ' '
                            || (c >= '\t' && c <= '\r');
            };
        }

        /** Whether the group's value may end with {@code c}. */
        boolean mayEndWith(char c) {
            return this == TEMPLATE_ID ? inTemplateTail(c) : accepts(c);
        }

        /**
         * Whether {@code path} from {@code start} to {@code end}, whose characters this group accepts one by one, is
         * a whole value of the group. Only the template id has a shape beyond its characters: a theme name (one
         * segment, or two joined by one {@code /}, of any characters but {@code / : < > * ? " |}), then at least one
         * character of {@code / % - _}, ASCII letters and digits; the expression can split the value there in some
         * way exactly when it can at the earliest place its final run of such characters allows, which the check tries.
         */
        boolean holds(String path, int start, int end, long[] examined) {
            if (this != TEMPLATE_ID) {
                return true;
            }
            int tail = end;
            while (tail > start && inTemplateTail(path.charAt(tail - 1))) {
                examined[0]++;
                tail--;
            }
            if (tail == end || end - start < 2) {
                return false;
            }
            int firstSlash = path.indexOf('/', start);
            if (firstSlash >= end) {
                firstSlash = -1;
            }
            // the theme name in one segment: it runs from the start to the tail (at least one character)
            int nameEnd = Math.max(tail, start + 1);
            if (nameEnd <= (firstSlash < 0 ? end - 1 : firstSlash)) {
                return true;
            }
            // in two segments: the first ends at the first '/', the second is not empty and leaves the tail a character
            if (firstSlash <= start) {
                return false;
            }
            int secondSlash = path.indexOf('/', firstSlash + 1);
            if (secondSlash < 0 || secondSlash > end) {
                secondSlash = end;
            }
            int secondEnd = Math.max(tail, firstSlash + 2);
            return secondEnd <= Math.min(secondSlash, end - 1);
        }

        /** The characters of the template id's last part: {@code / % - _}, ASCII letters and digits. */
        private static boolean inTemplateTail(char c) {
            return (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || c == '_'
                    || c == '/'
                    || c == '%'
                    || c == '-';
        }
    }

    /** A literal part, or a group when {@code name} is set. */
    private record Part(String literal, String name, Kind kind) {}

    /**
     * One path segment of the pattern: a literal, or a literal prefix, one group and a literal suffix ({@code name}
     * set); a group of whole segments has neither prefix nor suffix and stands for all its path segments.
     */
    private record Segment(String prefix, String name, Kind kind, String suffix) {}

    private final String key;
    private final String template;
    private final List<Segment> segments;

    /**
     * The group among the segments whose width in path segments varies: a stylesheet group (one or two) or a group of
     * a class that holds {@code /} (one or more); null when there is none.
     */
    private final Kind variable;

    /** The path segments the pattern takes at least. */
    private final int width;

    private RoutePattern(String key, String template, List<Part> parts) {
        this.key = key;
        this.template = template;
        this.segments = segments(parts);
        int least = 0;
        Kind varying = null;
        for (Segment segment : segments) {
            least += segment.kind() == Kind.PAIR ? 2 : 1;
            if (segment.kind() != null && segment.kind().varies()) {
                varying = segment.kind();
            }
        }
        this.width = least;
        this.variable = varying;
    }

    /** The parts cut at each {@code /}; parsing allows at most one group per segment. */
    private static List<Segment> segments(List<Part> parts) {
        List<Segment> segments = new ArrayList<>();
        StringBuilder prefix = new StringBuilder();
        StringBuilder suffix = new StringBuilder();
        String name = null;
        Kind kind = null;
        for (Part part : parts) {
            if (part.name() != null) {
                name = part.name();
                kind = part.kind();
                continue;
            }
            String literal = part.literal();
            for (int i = 0; i < literal.length(); i++) {
                char c = literal.charAt(i);
                if (c == '/') {
                    segments.add(new Segment(prefix.toString(), name, kind, suffix.toString()));
                    prefix.setLength(0);
                    suffix.setLength(0);
                    name = null;
                    kind = null;
                } else {
                    (name == null ? prefix : suffix).append(c);
                }
            }
        }
        segments.add(new Segment(prefix.toString(), name, kind, suffix.toString()));
        return List.copyOf(segments);
    }

    /**
     * The route {@code pattern} below {@code namespace}; both are trimmed of slashes and joined as WordPress joins
     * them ({@code /namespace/pattern}).
     *
     * @throws IllegalArgumentException when either holds anything but literal text and the supported groups, or a
     *     group of whole segments shares a segment or follows another group of varying width
     */
    public static RoutePattern parse(String namespace, String pattern) {
        String ns = trimSlashes(namespace);
        String below = trimSlashes(pattern);
        String full = ns.isEmpty() ? "/" + below : below.isEmpty() ? "/" + ns : "/" + ns + "/" + below;
        for (int i = 0; i < ns.length(); i++) {
            if (!literal(ns.charAt(i)) && ns.charAt(i) != '.') {
                throw new IllegalArgumentException("unsupported route pattern: " + namespace);
            }
        }
        List<Part> parts = new ArrayList<>();
        Set<String> names = new HashSet<>();
        StringBuilder template = new StringBuilder();
        StringBuilder text = new StringBuilder();
        boolean groupInSegment = false;
        boolean varying = false;
        int i = 0;
        while (i < full.length()) {
            char c = full.charAt(i);
            if (c == '(') {
                int nameEnd = full.indexOf('>', i);
                if (!full.startsWith(GROUP, i) || nameEnd < 0) {
                    throw unsupported(pattern);
                }
                String name = full.substring(i + GROUP.length(), nameEnd);
                if (name.isEmpty() || !groupName(name) || !names.add(name)) {
                    throw unsupported(pattern);
                }
                Kind kind = null;
                for (Kind candidate : Kind.values()) {
                    if (full.startsWith(candidate.text, nameEnd + 1)) {
                        kind = candidate;
                        break;
                    }
                }
                if (kind == null) {
                    throw unsupported(pattern);
                }
                int next = nameEnd + 1 + kind.text.length();
                if (kind.segments
                        && (full.charAt(i - 1) != '/'
                                || (next < full.length() && full.charAt(next) != '/')
                                || (kind.varies() && varying))) {
                    // a group of whole segments fills them; two groups of varying width would leave their widths open
                    throw unsupported(pattern);
                }
                varying |= kind.varies();
                i = next;
                if (groupInSegment) {
                    throw new IllegalArgumentException("unsupported route pattern: " + pattern
                            + " (two groups in one path segment could make matching take quadratic time)");
                }
                groupInSegment = true;
                if (!text.isEmpty()) {
                    parts.add(new Part(text.toString(), null, null));
                    text.setLength(0);
                }
                parts.add(new Part(null, name, kind));
                template.append('{').append(name).append('}');
                continue;
            }
            if (!literal(c) && !(c == '.' && i <= ns.length())) {
                throw unsupported(pattern);
            }
            if (c == '/') {
                groupInSegment = false;
            }
            text.append(c);
            template.append(c);
            i++;
        }
        if (!text.isEmpty()) {
            parts.add(new Part(text.toString(), null, null));
        }
        return new RoutePattern(full, template.toString(), List.copyOf(parts));
    }

    private static IllegalArgumentException unsupported(String pattern) {
        return new IllegalArgumentException("unsupported route pattern: " + pattern);
    }

    private static boolean literal(char c) {
        return asciiLetterOrDigit(c) || c == '/' || c == '-' || c == '_';
    }

    private static boolean groupName(String name) {
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!asciiLetterOrDigit(c) && c != '_') {
                return false;
            }
        }
        return !(name.charAt(0) >= '0' && name.charAt(0) <= '9');
    }

    private static boolean asciiLetterOrDigit(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
    }

    static String trimSlashes(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && text.charAt(start) == '/') {
            start++;
        }
        while (end > start && text.charAt(end - 1) == '/') {
            end--;
        }
        return text.substring(start, end);
    }

    /** WordPress's key for the route: its full pattern, such as {@code /wp/v2/categories/(?P<id>[\d]+)}. */
    public String key() {
        return key;
    }

    /** The route with its groups as {@code {name}}, such as {@code /wp/v2/categories/{id}}. */
    public String template() {
        return template;
    }

    /** The groups' values when {@code path} matches the whole pattern; empty otherwise. */
    public Optional<Map<String, String>> match(String path) {
        return match(path, new long[1]);
    }

    /**
     * {@link #match(String)}, adding to {@code examined[0]} the path characters looked at. Each segment of the path
     * is found once and checked once, without backtracking: the group of a segment ends where the segment's literal
     * suffix begins, and a group of varying width takes as many segments as the path has beyond the pattern's least
     * (a stylesheet group at most one more), so the work is linear (at most a few looks per character).
     */
    Optional<Map<String, String>> match(String path, long[] examined) {
        int length = path.length();
        // like the route expressions' $, the end also matches before one final line feed, which only a final group
        // whose class holds one takes (no literal matches one)
        Kind ending = segments.get(segments.size() - 1).kind();
        boolean lineFeedInGroup = ending != null && ending.mayEndWith('\n');
        if (length > 0 && path.charAt(length - 1) == '\n' && !lineFeedInGroup) {
            length--;
        }
        int extra = 0;
        if (variable != null) {
            int count = 1;
            for (int i = 0; i < length; i++) {
                examined[0]++;
                if (path.charAt(i) == '/') {
                    count++;
                }
            }
            extra = count - width;
            if (extra < 0 || (variable == Kind.STYLESHEET && extra > 1)) {
                return Optional.empty();
            }
        }
        int[] bounds = new int[segments.size() * 2];
        int at = 0;
        for (int index = 0; index < segments.size(); index++) {
            Segment segment = segments.get(index);
            int pieces = segment.kind() == Kind.PAIR
                    ? 2
                    : segment.kind() != null && segment.kind().varies() ? 1 + extra : 1;
            int end = at;
            for (int piece = 0; piece < pieces; piece++) {
                int start = end;
                while (end < length && path.charAt(end) != '/') {
                    examined[0]++;
                    end++;
                }
                // a segment of a group may be empty only when its class holds '/' (the whole group may not)
                if (segment.kind() != null && segment.kind().segments && !segment.kind().open && end == start) {
                    return Optional.empty();
                }
                if (piece < pieces - 1) {
                    if (end == length) {
                        return Optional.empty();
                    }
                    end++;
                }
            }
            boolean last = index == segments.size() - 1;
            if (last != (end == length)) {
                return Optional.empty();
            }
            String prefix = segment.prefix();
            if (segment.name() == null) {
                if (end - at != prefix.length() || !sameAscii(path, at, prefix, examined)) {
                    return Optional.empty();
                }
            } else {
                String suffix = segment.suffix();
                int groupStart = at + prefix.length();
                int groupEnd = end - suffix.length();
                if (groupEnd <= groupStart
                        || !sameAscii(path, at, prefix, examined)
                        || !sameAscii(path, groupEnd, suffix, examined)) {
                    return Optional.empty();
                }
                for (int i = groupStart; i < groupEnd; i++) {
                    examined[0]++;
                    char c = path.charAt(i);
                    // a '/' inside a group of whole segments separates its segments (each found non-empty above)
                    if (!(c == '/' && segment.kind().segments)
                            && !segment.kind().accepts(c)) {
                        return Optional.empty();
                    }
                }
                if (!segment.kind().holds(path, groupStart, groupEnd, examined)) {
                    return Optional.empty();
                }
                bounds[index * 2] = groupStart;
                bounds[index * 2 + 1] = groupEnd;
            }
            at = end + 1;
        }
        Map<String, String> groups = new LinkedHashMap<>();
        for (int index = 0; index < segments.size(); index++) {
            Segment segment = segments.get(index);
            if (segment.name() != null) {
                groups.put(segment.name(), path.substring(bounds[index * 2], bounds[index * 2 + 1]));
            }
        }
        return Optional.of(groups);
    }

    /**
     * Whether {@code path} holds {@code literal} at {@code at}, ASCII letters compared ignoring case and every other
     * character exactly (a non-ASCII letter never stands for an ASCII one, as in the route expressions).
     */
    private static boolean sameAscii(String path, int at, String literal, long[] examined) {
        for (int i = 0; i < literal.length(); i++) {
            examined[0]++;
            char a = path.charAt(at + i);
            char b = literal.charAt(i);
            if (a != b && lowerAscii(a) != lowerAscii(b)) {
                return false;
            }
        }
        return true;
    }

    private static char lowerAscii(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + 32) : c;
    }

    @Override
    public String toString() {
        return key;
    }
}
