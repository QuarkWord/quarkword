package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.Optional;

/**
 * How a setting's value is held in the option table: true as "1" and false as "", and when a new value equals the
 * stored one. WordPress's sanitizing of the value ({@code sanitize_option}) is the persistence module's, which every
 * option write applies.
 */
public final class SettingValues {

    private SettingValues() {}

    /**
     * A value as WordPress's option table holds it: true as "1" and false as "" (which a boolean setting then reads as
     * null, as WordPress does); other values as they are.
     */
    public static JsonNode stored(JsonNode value) {
        if (value.isBoolean()) {
            return TextNode.valueOf(value.booleanValue() ? "1" : "");
        }
        return value;
    }

    /**
     * Whether {@code value} would be stored as {@code stored} already is: scalars compared as the option table's text
     * (true "1", false and null "", numbers as PHP prints them), anything else compared whole.
     */
    public static boolean sameStoredValue(JsonNode stored, JsonNode value) {
        Optional<String> left = databaseText(stored);
        Optional<String> right = databaseText(stored(value));
        return left.isPresent() && right.isPresent() ? left.get().equals(right.get()) : stored.equals(stored(value));
    }

    private static Optional<String> databaseText(JsonNode value) {
        if (value.isNull()) {
            return Optional.of("");
        }
        if (value.isBoolean()) {
            return Optional.of(value.booleanValue() ? "1" : "");
        }
        if (value.isIntegralNumber()) {
            return Optional.of(value.bigIntegerValue().toString());
        }
        if (value.isTextual()) {
            return Optional.of(value.textValue());
        }
        return Optional.empty();
    }
}
