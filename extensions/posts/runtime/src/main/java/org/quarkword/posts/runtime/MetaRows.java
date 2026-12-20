package org.quarkword.posts.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.persistence.runtime.JsonValues;

/**
 * Meta rows as WordPress's meta functions treat them, on a post's meta object (key to array of values). Values compare
 * by value; keys keep their order.
 */
public final class MetaRows {

    private MetaRows() {}

    /** A key WordPress accepts: not empty and not "0". */
    public static boolean validKey(String key) {
        return !PostRules.phpEmpty(key);
    }

    /**
     * Whether only the system identity may write {@code key}, as WordPress's {@code is_protected_meta} decides: of the
     * key's UTF-8 bytes only printable ASCII ({@code 0x20}-{@code 0x7E}) and the bytes that are letters in Latin-1
     * ({@code 0xAA}, {@code 0xB5}, {@code 0xBA}, {@code 0xC0}-{@code 0xD6}, {@code 0xD8}-{@code 0xF6},
     * {@code 0xF8}-{@code 0xFF}) count, and the key is protected when the first byte that counts is an underscore. So a
     * control character, a tab or DEL does not hide a leading underscore, and neither does a character all of whose
     * bytes are skipped (most of the Hebrew block, {@code U+05C0}-{@code U+05FF}); a character with a counted byte
     * does ({@code é}, a zero-width space, any CJK character), as does a space. The rule depends on no locale.
     */
    public static boolean protectedKey(String key) {
        byte[] bytes = key.getBytes(StandardCharsets.UTF_8);
        for (byte b : bytes) {
            int value = b & 0xFF;
            if (value >= 0x20 && value <= 0x7E) {
                return value == '_';
            }
            if (latin1Letter(value)) {
                return false;
            }
        }
        return false;
    }

    /** Whether the byte {@code value} is a letter as a Latin-1 character. */
    private static boolean latin1Letter(int value) {
        return value == 0xAA
                || value == 0xB5
                || value == 0xBA
                || (value >= 0xC0 && value <= 0xFF && value != 0xD7 && value != 0xF7);
    }

    /** A copy of a stored meta value; anything that is not an object counts as no meta. */
    public static ObjectNode copy(JsonNode meta) {
        return meta != null && meta.isObject() ? ((ObjectNode) meta).deepCopy() : JsonNodeFactory.instance.objectNode();
    }

    /** The values of {@code key}, in order (copies). */
    public static List<JsonNode> values(JsonNode meta, String key) {
        List<JsonNode> values = new ArrayList<>();
        JsonNode list = meta == null ? null : meta.get(key);
        if (list != null && list.isArray()) {
            list.forEach(value -> values.add(value.deepCopy()));
        }
        return values;
    }

    /** {@code add_post_meta}: appends the value; with {@code unique}, refused when the key has values. */
    public static boolean add(ObjectNode meta, String key, JsonNode value, boolean unique) {
        JsonNode list = meta.get(key);
        if (unique && list != null && list.isArray() && !list.isEmpty()) {
            return false;
        }
        ArrayNode values = list != null && list.isArray() ? (ArrayNode) list : meta.putArray(key);
        values.add(value.deepCopy());
        return true;
    }

    /**
     * {@code update_post_meta}: adds the value when the key has none; otherwise every value of the key becomes
     * {@code value}. Returns false when nothing changed.
     */
    public static boolean update(ObjectNode meta, String key, JsonNode value) {
        JsonNode list = meta.get(key);
        if (list == null || !list.isArray() || list.isEmpty()) {
            return add(meta, key, value, false);
        }
        boolean changed = false;
        ArrayNode values = (ArrayNode) list;
        for (int i = 0; i < values.size(); i++) {
            if (!JsonValues.sameValue(values.get(i), value)) {
                values.set(i, value.deepCopy());
                changed = true;
            }
        }
        return changed;
    }

    private static boolean meansEveryValue(JsonNode value) {
        return value == null
                || value.isNull()
                || (value.isTextual() && value.textValue().isEmpty())
                || (value.isBoolean() && !value.booleanValue());
    }

    /** {@code delete_post_meta} of every value of {@code key}. */
    public static boolean delete(ObjectNode meta, String key) {
        return meta.remove(key) != null;
    }

    /**
     * {@code delete_post_meta} of the values of {@code key} equal to {@code value}; an emptied key goes too. As in
     * WordPress, a value that is null (Java or JSON), the empty string or false deletes every value of the key.
     */
    public static boolean delete(ObjectNode meta, String key, JsonNode value) {
        if (meansEveryValue(value)) {
            return delete(meta, key);
        }
        JsonNode list = meta.get(key);
        if (list == null || !list.isArray()) {
            return false;
        }
        ArrayNode kept = JsonNodeFactory.instance.arrayNode();
        list.forEach(existing -> {
            if (!JsonValues.sameValue(existing, value)) {
                kept.add(existing);
            }
        });
        if (kept.size() == list.size()) {
            return false;
        }
        if (kept.isEmpty()) {
            meta.remove(key);
        } else {
            meta.set(key, kept);
        }
        return true;
    }
}
