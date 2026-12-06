package org.quarkword.lib.phpserialize;

/**
 * A value in the PHP {@code serialize()} data model.
 *
 * <p>Values are immutable. The tree is produced by {@link PhpSerialize#parse(byte[])} and consumed
 * by {@link PhpSerialize#serialize(PhpValue)}. No implementation ever instantiates a class named in
 * the data.
 */
public sealed interface PhpValue
        permits PhpNull,
                PhpBool,
                PhpInt,
                PhpFloat,
                PhpString,
                PhpArray,
                PhpObject,
                PhpCustomObject,
                PhpReference,
                PhpEnum {

    /**
     * Converts to plain Java objects: {@code null}, {@link Boolean}, {@link Long}, {@link Double},
     * {@link String}, {@link java.util.List} (for list-shaped arrays) or {@link java.util.LinkedHashMap}
     * with {@link String} keys (for other arrays and objects). Back-references become copies of their targets,
     * within the limit of {@link ParseOptions#DEFAULTS}.
     *
     * @throws PhpSerializeException see {@link #toJavaObject(ParseOptions)}
     */
    default Object toJavaObject() {
        return toJavaObject(ParseOptions.DEFAULTS);
    }

    /**
     * As {@link #toJavaObject()}, with the copies made for back-references limited to {@link
     * ParseOptions#maxExpandedBytes()} of {@code options}.
     *
     * @throws PhpSerializeException for a reference cycle, and when the copies made for back-references would hold
     *     more bytes than the limit, be too many or nest too deep; nothing is copied past the limit
     */
    default Object toJavaObject(ParseOptions options) {
        return PhpConversions.toJavaObject(this, options.maxExpandedBytes());
    }

    /**
     * Renders this value as compact JSON text. Back-references become copies of their targets, within the limit of
     * {@link ParseOptions#DEFAULTS}.
     *
     * @throws PhpSerializeException see {@link #toJson(ParseOptions)}
     */
    default String toJson() {
        return toJson(ParseOptions.DEFAULTS);
    }

    /**
     * As {@link #toJson()}, with the copies made for back-references limited to {@link
     * ParseOptions#maxExpandedBytes()} of {@code options}.
     *
     * @throws PhpSerializeException as {@link #toJavaObject(ParseOptions)}
     */
    default String toJson(ParseOptions options) {
        return PhpJson.write(this, options.maxExpandedBytes());
    }
}
