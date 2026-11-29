package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.Objects;
import org.quarkword.lib.phpserialize.PhpArray;
import org.quarkword.lib.phpserialize.PhpBool;
import org.quarkword.lib.phpserialize.PhpFloat;
import org.quarkword.lib.phpserialize.PhpInt;
import org.quarkword.lib.phpserialize.PhpNull;
import org.quarkword.lib.phpserialize.PhpSerialize;
import org.quarkword.lib.phpserialize.PhpString;
import org.quarkword.lib.phpserialize.PhpValue;
import org.quarkword.lib.wpblocks.Block;

/**
 * A parsed block as PHP holds it after {@code parse_blocks} and the {@code render_block_data} filters: the array
 * {@code blockName}, {@code attrs}, {@code innerBlocks}, {@code innerHTML}, {@code innerContent}, then the keys the
 * filters added ({@link Block#extras}), in that order. The supports hash this array: {@code _wp_get_presets_class_name}
 * takes the MD5 of PHP's {@code serialize()} of it, the custom-CSS class the first 8 hex digits of the MD5 of
 * {@code wp_json_encode()} of it ({@link #toJson} through {@code WpIds.fromValues}). Internal to blocks-render, no
 * compatibility promise.
 */
public final class ParsedBlocks {

    private static final String PRESETS_PREFIX = "wp-settings-";
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private ParsedBlocks() {}

    /**
     * The block as a PHP array: a free-form block has a {@code null} name; empty attributes are an empty array; a
     * JSON object is an array whose integer-looking keys PHP turns into integers; a JSON list keeps its positions; a
     * number is an integer when it is one that fits 64 bits and a float otherwise; a {@code null} content chunk
     * (an inner block's place) is PHP {@code null}; text is UTF-8.
     */
    public static PhpArray toPhp(Block block) {
        Objects.requireNonNull(block, "block");
        PhpArray.Builder out = PhpArray.builder();
        out.put("blockName", block.name() == null ? PhpNull.INSTANCE : PhpString.of(block.name()));
        out.put("attrs", toPhp(block.attributes()));
        PhpArray.Builder inner = PhpArray.builder();
        for (Block child : block.innerBlocks()) {
            inner.add(toPhp(child));
        }
        out.put("innerBlocks", inner.build());
        out.put("innerHTML", PhpString.of(block.innerHtml()));
        PhpArray.Builder content = PhpArray.builder();
        for (String chunk : block.innerContent()) {
            content.add(chunk == null ? PhpNull.INSTANCE : PhpString.of(chunk));
        }
        out.put("innerContent", content.build());
        for (Map.Entry<String, JsonNode> extra : block.extras().properties()) {
            out.put(extra.getKey(), toPhp(extra.getValue()));
        }
        return out.build();
    }

    /** A decoded JSON value as PHP's {@code json_decode($json, true)} holds it. */
    public static PhpValue toPhp(JsonNode node) {
        Objects.requireNonNull(node, "node");
        switch (node.getNodeType()) {
            case NULL, MISSING -> {
                return PhpNull.INSTANCE;
            }
            case BOOLEAN -> {
                return node.booleanValue() ? PhpBool.TRUE : PhpBool.FALSE;
            }
            case STRING -> {
                return PhpString.of(node.textValue());
            }
            case NUMBER -> {
                return number(node);
            }
            case ARRAY -> {
                PhpArray.Builder out = PhpArray.builder();
                for (JsonNode element : node) {
                    out.add(toPhp(element));
                }
                return out.build();
            }
            case OBJECT -> {
                PhpArray.Builder out = PhpArray.builder();
                for (Map.Entry<String, JsonNode> entry : node.properties()) {
                    out.put(entry.getKey(), toPhp(entry.getValue()));
                }
                return out.build();
            }
            default -> throw new IllegalArgumentException("not a JSON value: " + node.getNodeType());
        }
    }

    private static PhpValue number(JsonNode node) {
        if (node.isIntegralNumber()) {
            BigInteger value = node.bigIntegerValue();
            if (value.bitLength() < 64) {
                return new PhpInt(value.longValue());
            }
            // beyond PHP's integers: json_decode made it a float
            return new PhpFloat(value.doubleValue());
        }
        return new PhpFloat(node.doubleValue());
    }

    /**
     * The block as the JSON value WordPress encodes with {@code wp_json_encode} (the custom-CSS and states hashes):
     * the same keys in the same order as {@link #toPhp}, a free-form block's name as JSON null, the attributes as
     * parsed (their node types and key order kept: {@code 1.0} stays a double, {@code 1} an integer, {@code {}} an
     * empty object that the encoder writes as PHP's empty array), empty attributes as an empty array, an inner block's
     * place in {@code innerContent} as null, then the extras.
     */
    public static ObjectNode toJson(Block block) {
        Objects.requireNonNull(block, "block");
        ObjectNode out = JsonNodeFactory.instance.objectNode();
        if (block.name() == null) {
            out.putNull("blockName");
        } else {
            out.put("blockName", block.name());
        }
        ObjectNode attrs = block.attributes();
        out.set("attrs", attrs.isEmpty() ? out.arrayNode() : attrs);
        ArrayNode inner = out.putArray("innerBlocks");
        for (Block child : block.innerBlocks()) {
            inner.add(toJson(child));
        }
        out.put("innerHTML", block.innerHtml());
        ArrayNode content = out.putArray("innerContent");
        for (String chunk : block.innerContent()) {
            if (chunk == null) {
                content.addNull();
            } else {
                content.add(chunk);
            }
        }
        out.setAll(block.extras());
        return out;
    }

    /** {@code _wp_get_presets_class_name(block)}: {@code wp-settings-} and the MD5 of {@code serialize($block)}. */
    public static String presetsClass(Block block) {
        return PRESETS_PREFIX + md5Hex(PhpSerialize.serialize(toPhp(block)));
    }

    static String md5Hex(byte[] bytes) {
        MessageDigest md5;
        try {
            md5 = MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        byte[] digest = md5.digest(bytes);
        StringBuilder out = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            out.append(HEX[(b >> 4) & 0xF]).append(HEX[b & 0xF]);
        }
        return out.toString();
    }
}
