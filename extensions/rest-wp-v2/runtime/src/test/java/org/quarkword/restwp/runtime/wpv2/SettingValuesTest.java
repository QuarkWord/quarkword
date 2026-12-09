package org.quarkword.restwp.runtime.wpv2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.restwp.SettingDefinition;

/**
 * How settings are held in the option table, and which option names a setting may have.
 */
class SettingValuesTest {

    @Test
    void booleansAreStoredAsPhpStoresThem() {
        assertThat(SettingValues.stored(BooleanNode.TRUE)).isEqualTo(TextNode.valueOf("1"));
        assertThat(SettingValues.stored(BooleanNode.FALSE)).isEqualTo(TextNode.valueOf(""));
        assertThat(SettingValues.stored(IntNode.valueOf(5))).isEqualTo(IntNode.valueOf(5));
    }

    @Test
    void namesStartingWithQpAreRefusedAtRegistration() {
        assertThatThrownBy(() -> definition("qw_x", "blogname"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("qw_x");
        assertThatThrownBy(() -> definition("x", "qw_features"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("qw_features");
        assertThatThrownBy(() -> new SettingDefinition(
                        "x", "x", "date", Optional.empty(), JsonNodeFactory.instance.objectNode(), true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("date");
        assertThat(definition("x", "y").restName()).isEqualTo("x");
    }

    private static SettingDefinition definition(String restName, String optionName) {
        return new SettingDefinition(
                restName, optionName, "string", Optional.empty(), JsonNodeFactory.instance.objectNode(), true);
    }
}
