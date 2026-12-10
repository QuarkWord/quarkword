package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpkses.Kses;

/** The facts of a playlist track that do not depend on where the attachment is stored. */
final class TrackFacts {

    /** The keys of {@code wp_get_attachment_id3_keys} in its display context, in WordPress's order. */
    static final List<String> ID3_KEYS = List.of("artist", "album", "genre", "year", "length_formatted");

    private static final Kses KSES = Kses.wordPress();

    private TrackFacts() {}

    /**
     * The id3 keys of {@code metadata} whose value is not empty as PHP's {@code empty()} reads it, in WordPress's key
     * order, each with its stored value.
     */
    static ObjectNode meta(JsonNode metadata) {
        ObjectNode meta = JsonNodeFactory.instance.objectNode();
        if (metadata == null || !metadata.isObject()) {
            return meta;
        }
        for (String key : ID3_KEYS) {
            JsonNode value = metadata.get(key);
            if (!phpEmpty(value)) {
                meta.set(key, value.deepCopy());
            }
        }
        return meta;
    }

    /**
     * PHP's {@code empty()} of a decoded metadata value: absent, {@code null}, {@code false}, a zero number, {@code ""},
     * {@code "0"} and an empty array are empty.
     */
    static boolean phpEmpty(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return true;
        }
        if (value.isBoolean()) {
            return !value.booleanValue();
        }
        if (value.isNumber()) {
            return value.isIntegralNumber() ? value.bigIntegerValue().signum() == 0 : value.doubleValue() == 0;
        }
        if (value.isTextual()) {
            String text = value.textValue();
            return text.isEmpty() || text.equals("0");
        }
        return value.isContainerNode() && value.isEmpty();
    }

    /**
     * A metadata dimension as PHP's {@code is_int} counts it: an integer that fits; empty for anything else. WordPress's
     * playlist uses any non-empty value, a text {@code "1000"} included; the core blocks module's README lists that
     * difference (its D29).
     */
    static OptionalInt dimension(JsonNode value) {
        return value != null && value.isIntegralNumber() && value.canConvertToInt()
                ? OptionalInt.of(value.intValue())
                : OptionalInt.empty();
    }

    /**
     * {@code wp_get_attachment_link(id)} of an audio or video attachment, which has no image at {@code thumbnail}: a
     * link to {@code fileUrl} around the raw {@code title}, or the escaped {@code fileName} when the title is blank;
     * WordPress's {@code Missing Attachment} without a file URL.
     */
    static String link(String fileUrl, String title, String fileName) {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(fileName, "fileName");
        if (fileUrl == null || fileUrl.isEmpty()) {
            return "Missing Attachment";
        }
        String text = title;
        if (Formatting.phpTrim(text).isEmpty()) {
            text = Kses.escAttr(MediaRenderMedia.withoutExtension(fileName));
        }
        return "<a href='" + KSES.escUrl(fileUrl) + "'>" + text + "</a>";
    }
}
