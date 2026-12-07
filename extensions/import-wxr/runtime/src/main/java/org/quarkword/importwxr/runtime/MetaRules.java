package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.quarkword.core.UserId;
import org.quarkword.lib.phpserialize.MaybeUnserializeResult;
import org.quarkword.lib.phpserialize.ParseOptions;
import org.quarkword.lib.phpserialize.PhpArray;
import org.quarkword.lib.phpserialize.PhpCustomObject;
import org.quarkword.lib.phpserialize.PhpEnum;
import org.quarkword.lib.phpserialize.PhpFloat;
import org.quarkword.lib.phpserialize.PhpObject;
import org.quarkword.lib.phpserialize.PhpSerializeException;
import org.quarkword.lib.phpserialize.PhpValue;
import org.quarkword.lib.wxr.WxrMeta;
import org.quarkword.persistence.runtime.JsonValues;
import org.quarkword.posts.PostImports;

/**
 * How the meta rows of an export become stored meta: which keys get a row, and what a value is stored as.
 *
 * <p>A value is plain text as it is, and serialized PHP as the JSON of what it holds ({@link #value}). A key that is
 * empty, {@code 0} or longer than {@value #MAX_KEY} characters gets no row, as in WordPress.
 *
 * <p>Post meta follows WordPress's importer further ({@link #postMeta}): the rows of {@code _edit_lock},
 * {@code _wp_attached_file}, {@code _wp_attachment_metadata} and {@code _wp_font_face_file} are left out; an
 * {@code _edit_last} row names the user its author was mapped to, and is left out when the export lists no such
 * author; a {@code _thumbnail_id} row that names a post is not a row here but the item's featured image, for the
 * caller to map. Term meta keeps every key.
 */
final class MetaRules {

    /** The longest meta key WordPress's column holds; a longer key is left out, as WordPress leaves it out. */
    static final int MAX_KEY = 255;

    /**
     * The most characters a stored meta value holds, texts and names together, and the longest name of a field in
     * it: the JSON reader the rows of the database go through reads no text beyond 20,000,000 characters and no name
     * beyond 50,000, so more could be written but never read again.
     */
    static final int MAX_TEXT = 16 * 1024 * 1024;

    static final int MAX_NAME = 32 * 1024;

    /** The key of the user who last edited a post: its value is an author's id in the export. */
    static final String EDIT_LAST = "_edit_last";

    /** The key of a post's featured image: its value is a post's id in the export. */
    static final String THUMBNAIL = "_thumbnail_id";

    /** The keys WordPress's importer never imports for a post: a lock, and what an attachment's file gives again. */
    private static final Set<String> DROPPED =
            Set.of("_edit_lock", "_wp_attached_file", "_wp_attachment_metadata", "_wp_font_face_file");

    private static final ObjectMapper JSON = new ObjectMapper();

    /** How serialized meta is written out: the copies made for back-references hold no more than a value may. */
    private static final ParseOptions EXPANSION = ParseOptions.PHP_COMPATIBLE.withMaxExpandedBytes(MAX_TEXT);

    private MetaRules() {}

    /**
     * The meta of one item.
     *
     * @param entries the rows to add, in the export's order
     * @param thumbnail the export's id of the post that is the item's featured image, when a {@code _thumbnail_id}
     *     row names one; of several such rows the last counts
     * @param leftOut the keys of the rows whose value cannot be stored, in the export's order
     */
    record PostRows(List<PostImports.MetaEntry> entries, OptionalLong thumbnail, List<String> leftOut) {

        PostRows {
            entries = List.copyOf(entries);
            leftOut = List.copyOf(leftOut);
        }
    }

    /**
     * The rows a post gets from its item's {@code meta}.
     *
     * @param authorsByOldId the user of each author id the export lists
     */
    static PostRows postMeta(List<WxrMeta> meta, Map<Long, UserId> authorsByOldId) {
        List<PostImports.MetaEntry> entries = new ArrayList<>(meta.size());
        List<String> leftOut = new ArrayList<>();
        OptionalLong thumbnail = OptionalLong.empty();
        for (WxrMeta row : meta) {
            String key = row.key();
            if (!key(key) || DROPPED.contains(key)) {
                continue;
            }
            String text = row.value() == null ? "" : row.value();
            if (key.equals(EDIT_LAST)) {
                // WordPress reads the value as a number and looks the author up; an author it does not know: no row
                UserId user = authorsByOldId.get(phpInt(text));
                if (user != null) {
                    entries.add(new PostImports.MetaEntry(key, LongNode.valueOf(user.value())));
                }
                continue;
            }
            if (key.equals(THUMBNAIL)) {
                long post = phpInt(text);
                if (post > 0) {
                    thumbnail = OptionalLong.of(post);
                    continue;
                }
            }
            Optional<JsonNode> value = value(row);
            if (value.isPresent()) {
                entries.add(new PostImports.MetaEntry(key, value.get()));
            } else {
                leftOut.add(key);
            }
        }
        return new PostRows(entries, thumbnail, leftOut);
    }

    /** Whether a meta key gets a row: not empty, not {@code 0} and no longer than {@value #MAX_KEY} characters. */
    static boolean key(String key) {
        return key != null && !key.isEmpty() && !key.equals("0") && key.codePointCount(0, key.length()) <= MAX_KEY;
    }

    /**
     * A meta value as stored: plain text as it is; serialized PHP as the JSON of what it holds, an object as a JSON
     * object whatever its class, a back-reference as a copy of what it points at. The text stays as it is when it
     * looks serialized but cannot be read, and when it holds what JSON or a stored value cannot keep: PHP's null as
     * the whole value, an enum or a custom-serialized object (whose class no site here has), a number that is not
     * finite or beyond a double, more than {@value JsonValues#MAX_DEPTH} levels, a name longer than
     * {@value #MAX_NAME} characters, more than {@value #MAX_TEXT} characters in all, or back-references whose
     * copies would hold more than that many bytes. Empty when not even the text can be stored: it is longer than
     * that.
     */
    static Optional<JsonNode> value(WxrMeta meta) {
        if (meta.unserialized() instanceof MaybeUnserializeResult.Parsed parsed && plainData(parsed.value())) {
            try {
                Object plain = parsed.value().toJavaObject(EXPANSION);
                if (fits(plain, 0, new long[] {MAX_TEXT})) {
                    return Optional.of(JsonValues.requireStorable(JSON.valueToTree(plain)));
                }
            } catch (PhpSerializeException | IllegalArgumentException unstorable) {
                // a reference that loops or multiplies, or more than a stored value takes: the text stays what it is
            }
        }
        String text = meta.value() == null ? "" : meta.value();
        if (text.length() > MAX_TEXT) {
            return Optional.empty();
        }
        try {
            return Optional.of(JsonValues.requireStorable(TextNode.valueOf(text)));
        } catch (IllegalArgumentException unstorable) {
            return Optional.empty();
        }
    }

    /**
     * Text read as PHP reads a number at its start ({@code intval}): blanks are skipped, then a sign and the digits
     * that follow count, with a fraction or an exponent cut off toward zero. Text that does not start with a number
     * is 0; a number beyond 64 bits is the largest or smallest there is, and one beyond any double is 0.
     */
    static long phpInt(String text) {
        int length = text.length();
        int i = 0;
        while (i < length && phpBlank(text.charAt(i))) {
            i++;
        }
        int start = i;
        if (i < length && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digitsFrom = i;
        i = digits(text, i);
        boolean whole = i > digitsFrom;
        boolean decimal = false;
        if (i < length && text.charAt(i) == '.') {
            int fractionEnd = digits(text, i + 1);
            if (whole || fractionEnd > i + 1) {
                decimal = true;
                i = fractionEnd;
            }
        }
        if (!whole && !decimal) {
            return 0;
        }
        if (i < length && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int exponent = i + 1;
            if (exponent < length && (text.charAt(exponent) == '+' || text.charAt(exponent) == '-')) {
                exponent++;
            }
            int exponentEnd = digits(text, exponent);
            if (exponentEnd > exponent) {
                decimal = true;
                i = exponentEnd;
            }
        }
        String number = text.substring(start, i);
        if (!decimal && number.length() <= 19) {
            try {
                return Long.parseLong(number);
            } catch (NumberFormatException beyondLong) {
                // read as PHP reads it then: as a floating-point number
            }
        }
        double parsed = Double.parseDouble(number);
        return Double.isInfinite(parsed) ? 0 : (long) parsed;
    }

    private static int digits(String text, int from) {
        int i = from;
        while (i < text.length() && text.charAt(i) >= '0' && text.charAt(i) <= '9') {
            i++;
        }
        return i;
    }

    /** The blanks PHP skips before a number: space, tab, line feed, carriage return, vertical tab and form feed. */
    private static boolean phpBlank(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0x0B || c == '\f';
    }

    /** Whether JSON keeps everything the value holds: no enum, no custom-serialized object, no number but finite ones. */
    private static boolean plainData(PhpValue root) {
        Deque<PhpValue> pending = new ArrayDeque<>();
        pending.push(root);
        while (!pending.isEmpty()) {
            switch (pending.pop()) {
                case PhpEnum named -> {
                    return false;
                }
                case PhpCustomObject custom -> {
                    return false;
                }
                case PhpFloat number -> {
                    if (!Double.isFinite(number.value())) {
                        return false;
                    }
                }
                case PhpArray array -> array.entries().values().forEach(pending::push);
                case PhpObject object -> pending.push(object.properties());
                default -> {}
            }
        }
        return true;
    }

    /**
     * Whether a value read from serialized PHP, as plain lists, maps and scalars, nests no deeper than a stored value
     * may and holds no more characters than {@code budget[0]}, which it counts down; a text a back-reference repeats
     * counts every time.
     */
    private static boolean fits(Object value, int depth, long[] budget) {
        budget[0]--;
        if (value instanceof String text) {
            budget[0] -= text.length();
        } else if (value instanceof List<?> list) {
            if (depth >= JsonValues.MAX_DEPTH) {
                return false;
            }
            for (Object element : list) {
                if (!fits(element, depth + 1, budget)) {
                    return false;
                }
            }
        } else if (value instanceof Map<?, ?> map) {
            if (depth >= JsonValues.MAX_DEPTH) {
                return false;
            }
            for (Map.Entry<?, ?> field : map.entrySet()) {
                String name = (String) field.getKey();
                budget[0] -= name.length();
                if (name.length() > MAX_NAME || !fits(field.getValue(), depth + 1, budget)) {
                    return false;
                }
            }
        }
        return budget[0] >= 0;
    }

    /** A whole number as a JSON column reads it back: an int when it fits one, a long otherwise. */
    static JsonNode number(long value) {
        return value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE
                ? IntNode.valueOf((int) value)
                : LongNode.valueOf(value);
    }
}
