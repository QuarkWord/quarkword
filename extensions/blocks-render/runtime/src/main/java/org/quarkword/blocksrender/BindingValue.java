package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.quarkword.core.runtime.PhpValues;

/**
 * The value a {@link BlockBindingSource} gives, typed as the PHP value a WordPress source returns: no value (PHP
 * {@code null}, the saved value stays), a text, an integer, a float or a boolean, or a list or map WordPress cannot
 * write into a block ({@link Unusable}), which also keeps the saved value.
 */
public sealed interface BindingValue
        permits BindingValue.None,
                BindingValue.Text,
                BindingValue.Int,
                BindingValue.Decimal,
                BindingValue.Bool,
                BindingValue.Unusable {

    /** No value: the binding keeps the saved attribute. */
    BindingValue NONE = new None();

    /** A text; {@code null} is {@link #NONE}. */
    static BindingValue text(String value) {
        return value == null ? NONE : new Text(value);
    }

    /** A PHP integer. */
    static BindingValue integer(long value) {
        return new Int(value);
    }

    /** A PHP float. */
    static BindingValue decimal(double value) {
        return new Decimal(value);
    }

    /** A PHP boolean. */
    static BindingValue bool(boolean value) {
        return new Bool(value);
    }

    /** A value WordPress cannot write into a block (a PHP array or object), described for the warning. */
    static BindingValue unusable(String what) {
        return new Unusable(what == null ? "a value" : what);
    }

    /**
     * A JSON value as PHP's {@code json_decode} types it: {@code null} (or no node) is {@link #NONE}, a string a text,
     * an integral number an integer (one beyond a 64-bit integer a float), any other number a float, a boolean a
     * boolean, and a list or a map {@link Unusable}.
     */
    static BindingValue of(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return NONE;
        }
        if (value.isTextual()) {
            return new Text(value.textValue());
        }
        if (value.isBoolean()) {
            return new Bool(value.booleanValue());
        }
        if (value.isIntegralNumber() && value.canConvertToLong()) {
            return new Int(value.longValue());
        }
        if (value.isNumber()) {
            return new Decimal(value.doubleValue());
        }
        if (value.isArray()) {
            return new Unusable("a list");
        }
        if (value.isObject()) {
            return new Unusable("a map");
        }
        return new Unusable("a value JSON cannot carry");
    }

    /**
     * The value as PHP writes it as a string: a text as it is, {@code true} as {@code "1"}, {@code false} as
     * {@code ""}, an integer in decimal and a float as PHP 8 prints it ({@code 1.5}, {@code 1}, {@code -0},
     * {@code 1.0E+20}).
     *
     * @throws IllegalStateException for {@link #NONE} and an {@link Unusable} value, which never reach a block
     */
    String phpString();

    /**
     * The value as a node of the block's attributes: a text, long, double or boolean node.
     *
     * @throws IllegalStateException for {@link #NONE} and an {@link Unusable} value, which never reach a block
     */
    JsonNode node();

    /** No value. */
    record None() implements BindingValue {
        @Override
        public String phpString() {
            throw new IllegalStateException("no binding value");
        }

        @Override
        public JsonNode node() {
            throw new IllegalStateException("no binding value");
        }
    }

    /** A text. */
    record Text(String value) implements BindingValue {
        public Text {
            if (value == null) {
                throw new IllegalArgumentException("a text value is not null; use BindingValue.NONE");
            }
        }

        @Override
        public String phpString() {
            return value;
        }

        @Override
        public JsonNode node() {
            return TextNode.valueOf(value);
        }
    }

    /** A PHP integer. */
    record Int(long value) implements BindingValue {
        @Override
        public String phpString() {
            return Long.toString(value);
        }

        @Override
        public JsonNode node() {
            return LongNode.valueOf(value);
        }
    }

    /** A PHP float. */
    record Decimal(double value) implements BindingValue {
        @Override
        public String phpString() {
            return PhpValues.floatString(value);
        }

        @Override
        public JsonNode node() {
            return DoubleNode.valueOf(value);
        }
    }

    /** A PHP boolean. */
    record Bool(boolean value) implements BindingValue {
        @Override
        public String phpString() {
            return value ? "1" : "";
        }

        @Override
        public JsonNode node() {
            return BooleanNode.valueOf(value);
        }
    }

    /** A list, a map or another value WordPress cannot write into a block: the saved value stays. */
    record Unusable(String what) implements BindingValue {
        public Unusable {
            if (what == null) {
                throw new IllegalArgumentException("describe the unusable value");
            }
        }

        @Override
        public String phpString() {
            throw new IllegalStateException("an unusable binding value (" + what + ")");
        }

        @Override
        public JsonNode node() {
            throw new IllegalStateException("an unusable binding value (" + what + ")");
        }
    }
}
