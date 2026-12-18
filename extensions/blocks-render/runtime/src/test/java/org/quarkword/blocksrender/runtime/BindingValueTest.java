package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.POJONode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.BindingValue;

/**
 * A source's value typed as PHP types it: JSON values as {@code json_decode} gives them, and the string WordPress
 * writes for each into rich text (WordPress 7.1.3, a paragraph's content bound to a source returning the value).
 */
class BindingValueTest {

    private static BindingValue of(String json) {
        return BindingValue.of(TestBlocks.json(json, JsonNode.class));
    }

    @Test
    void ofTypesJsonAsPhpDecodesIt() {
        assertThat(BindingValue.of(null)).isSameAs(BindingValue.NONE);
        assertThat(of("null")).isSameAs(BindingValue.NONE);
        assertThat(of("\"x\"")).isEqualTo(new BindingValue.Text("x"));
        assertThat(of("5")).isEqualTo(new BindingValue.Int(5));
        assertThat(of("-5")).isEqualTo(new BindingValue.Int(-5));
        assertThat(of("9223372036854775807")).isEqualTo(new BindingValue.Int(Long.MAX_VALUE));
        // one beyond a 64-bit integer is a float to PHP
        assertThat(of("9223372036854775808")).isEqualTo(new BindingValue.Decimal(9.223372036854775808E18));
        assertThat(of("1.5")).isEqualTo(new BindingValue.Decimal(1.5));
        assertThat(of("1.0")).isEqualTo(new BindingValue.Decimal(1.0));
        assertThat(of("true")).isEqualTo(new BindingValue.Bool(true));
        assertThat(of("false")).isEqualTo(new BindingValue.Bool(false));
        assertThat(of("[]")).isEqualTo(new BindingValue.Unusable("a list"));
        assertThat(of("[\"a\"]")).isEqualTo(new BindingValue.Unusable("a list"));
        assertThat(of("{}")).isEqualTo(new BindingValue.Unusable("a map"));
        assertThat(BindingValue.of(new POJONode(new Object()))).isInstanceOf(BindingValue.Unusable.class);
        assertThat(BindingValue.text(null)).isSameAs(BindingValue.NONE);
    }

    @Test
    void phpStringIsWhatWordPressWrites() {
        // WordPress writes int 5, float 1.5, true and false so
        assertThat(of("5").phpString()).isEqualTo("5");
        assertThat(of("1.5").phpString()).isEqualTo("1.5");
        assertThat(of("true").phpString()).isEqualTo("1");
        assertThat(of("false").phpString()).isEqualTo("");
        assertThat(of("\"\"").phpString()).isEqualTo("");
        // 1e20, -0.0, 1.0, 2^63, 0.1 + 0.2 and -5 as WordPress writes them into a bound paragraph
        assertThat(of("1e20").phpString()).isEqualTo("1.0E+20");
        assertThat(of("-0.0").phpString()).isEqualTo("-0");
        assertThat(of("1.0").phpString()).isEqualTo("1");
        assertThat(of("9223372036854775808").phpString()).isEqualTo("9.2233720368548E+18");
        assertThat(of("0.30000000000000004").phpString()).isEqualTo("0.3");
        assertThat(of("-5").phpString()).isEqualTo("-5");
    }

    @Test
    void nodesAreTheAttributeValues() {
        assertThat(of("\"x\"").node()).isEqualTo(TextNode.valueOf("x"));
        assertThat(of("5").node()).isEqualTo(LongNode.valueOf(5));
        assertThat(of("1.5").node()).isEqualTo(DoubleNode.valueOf(1.5));
        assertThat(of("false").node()).isEqualTo(BooleanNode.FALSE);
        assertThatThrownBy(BindingValue.NONE::node).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> of("[]").phpString()).isInstanceOf(IllegalStateException.class);
    }
}
