package org.quarkword.lib.phpjson;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.JsonSerializable;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.jsontype.TypeSerializer;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.POJONode;
import java.io.IOException;
import java.util.Iterator;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * PHP's {@code json_encode} and {@code json_decode($text, true)} for decoded values, as WordPress calls them
 * ({@code wp_json_encode} and the {@code json_encode} calls of its filters and blocks). A value is taken as {@code
 * json_decode($text, true)} gives it: an object whose keys are {@code "0"}, {@code "1"}, ... in order is a PHP list
 * and is written as a JSON list, an empty object is written as {@code []}, other keys keep their order, an integer
 * beyond 64 bits is the float PHP reads it as.
 */
public final class PhpJson {

    /** The {@code json_encode} flags WordPress passes. */
    public enum Flag {
        /** {@code JSON_UNESCAPED_SLASHES}: {@code /} as it is instead of {@code \/}. */
        UNESCAPED_SLASHES,
        /** {@code JSON_HEX_TAG}: {@code <} and {@code >} as the escapes of code points 003C and 003E. */
        HEX_TAG,
        /** {@code JSON_HEX_AMP}: {@code &} as the escape of code point 0026. */
        HEX_AMP,
        /** {@code JSON_HEX_APOS}: {@code '} as the escape of code point 0027. */
        HEX_APOS,
        /** {@code JSON_HEX_QUOT}: {@code "} as the escape of code point 0022 instead of a backslash and the quote. */
        HEX_QUOT,
        /**
         * {@code JSON_UNESCAPED_UNICODE}: characters outside ASCII as they are, except the line terminators U+2028
         * and U+2029, which stay escaped unless {@link #UNESCAPED_LINE_TERMINATORS} is set too.
         */
        UNESCAPED_UNICODE,
        /**
         * {@code JSON_UNESCAPED_LINE_TERMINATORS}: with {@link #UNESCAPED_UNICODE}, U+2028 and U+2029 as they are;
         * alone it changes nothing.
         */
        UNESCAPED_LINE_TERMINATORS
    }

    /**
     * The value of the node {@link #emptyObject()} gives; no other node holds it. Jackson writes it as an empty object,
     * so a tree holding it still prints with {@code toString()}.
     */
    private static final class EmptyObject extends JsonSerializable.Base {
        @Override
        public void serialize(JsonGenerator gen, SerializerProvider serializers) throws IOException {
            gen.writeStartObject();
            gen.writeEndObject();
        }

        @Override
        public void serializeWithType(JsonGenerator gen, SerializerProvider serializers, TypeSerializer typeSer)
                throws IOException {
            serialize(gen, serializers);
        }

        @Override
        public String toString() {
            return "{}";
        }
    }

    private static final JsonNode EMPTY_OBJECT = JsonNodeFactory.instance.pojoNode(new EmptyObject());

    /** PHP's {@code json_decode} depth argument; 511 nested containers decode, 512 do not. */
    public static final int DEPTH = 512;

    /**
     * What {@code json_decode} gave: the value, or the message {@code json_last_error_msg} gives when the text is not
     * decodable ({@code "Syntax error"}, {@code "Maximum stack depth exceeded"}, {@code "Single unpaired UTF-16
     * surrogate in unicode escape"}, {@code "Control character error, possibly incorrectly encoded"}, {@code "State
     * mismatch (invalid or malformed JSON)"} for a closing bracket of the other kind). A decoded JSON {@code null} is a
     * present {@code NullNode}.
     */
    public record Decoded(Optional<JsonNode> value, Optional<String> error) {
        public Decoded {
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(error, "error");
        }
    }

    private PhpJson() {}

    /**
     * The encoded text, or empty where PHP's {@code json_encode} returns {@code false} (NaN, an infinity, 513 nested
     * containers). The default flags (an empty set) are PHP's: {@code /} written as {@code \/}, {@code <}, {@code >}
     * and {@code &} as they are, every character outside ASCII as the six-character escape of its code point with
     * lower-case hex digits (two for a character outside the basic plane), control characters as {@code \b},
     * {@code \f}, {@code \n}, {@code \r}, {@code \t} or such an escape, and a float as PHP prints it with
     * {@code serialize_precision} -1 (the shortest digits that read back the same, {@code 2.0} as {@code 2},
     * {@code -0.0} as {@code -0}, {@code 1e25} as {@code 1.0e+25}). A lone surrogate, which a PHP string cannot hold,
     * is written as its escape, whatever the flags. {@link #emptyObject()} is written as {@code {}} and counts as one
     * nested container.
     *
     * @throws IllegalArgumentException for a node that is not a JSON value (a POJO node other than
     *     {@link #emptyObject()}, or a binary node)
     */
    public static Optional<String> encode(JsonNode value, Set<Flag> flags) {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(flags, "flags");
        return PhpJsonWriter.encode(value, flags);
    }

    /**
     * {@code json_decode($text, true)}: objects keep their first key position and their last value for a repeated key,
     * integers that do not fit in 64 bits and numbers beyond the float range decode as floats ({@code 1e999} is
     * infinity), {@code -0} is the integer 0, top-level scalars and {@code null} decode, keys, strings and numbers of
     * any length decode, and a lone surrogate escape, a byte order mark or more than 511 nested containers are
     * undecodable. The text is read without recursion on its depth.
     */
    public static Decoded decode(String text) {
        Objects.requireNonNull(text, "text");
        return new PhpJsonDecoder(text).decode();
    }

    /**
     * A PHP object without public properties, such as a closure, which {@code json_encode} writes as {@code {}} (an
     * empty PHP array is written as {@code []}). The node is a {@code POJONode}; {@link #encode} writes it and no other
     * POJO node. The same immutable node is returned each time.
     */
    public static JsonNode emptyObject() {
        return EMPTY_OBJECT;
    }

    /** Whether {@code v} is the node of {@link #emptyObject()}. */
    public static boolean isEmptyObject(JsonNode v) {
        Objects.requireNonNull(v, "v");
        return v instanceof POJONode pojo && pojo.getPojo() instanceof EmptyObject;
    }

    /** PHP's {@code array_is_list}: an array whose keys are 0 to n-1 in order; false for anything but an array. */
    public static boolean isList(JsonNode v) {
        Objects.requireNonNull(v, "v");
        if (v.isArray()) {
            return true;
        }
        if (!v.isObject()) {
            return false;
        }
        int i = 0;
        for (Iterator<String> names = v.fieldNames(); names.hasNext(); i++) {
            if (!names.next().equals(Integer.toString(i))) {
                return false;
            }
        }
        return true;
    }
}
