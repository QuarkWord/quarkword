package org.quarkword.blocksrender.runtime.supports.wrapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.supports.Supports;
import org.quarkword.blocksrender.supports.FluidTypography;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleOptions;
import org.quarkword.lib.wpstyleengine.StyleResult;

/**
 * WordPress's {@code typography} support. Each feature of {@code supports.typography} (an object) is on when its key
 * is truthy and its serialization is not skipped. A present {@code fontSize} or {@code fontFamily} attribute is a
 * preset (class names only, an empty slug included) and wins over the custom value; a custom font size goes through
 * fluid typography; font family, style, weight, text decoration, text transform and letter spacing accept the legacy
 * {@code var:preset|<property>|<slug>} form ({@link #presetInlineValue}); line height, text columns, writing mode and
 * text indent are used as they are. {@code textAlign} gives only the class {@code has-text-align-<value>}. The CSS
 * comes from the style engine; nothing is stored.
 */
@ApplicationScoped
@Priority(700)
public class TypographySupport implements WrapperSupport {

    private static final Logger LOG = Logger.getLogger(TypographySupport.class);
    private static final StyleOptions OPTIONS = StyleOptions.defaults().withConvertVarsToClassnames(true);

    private final FluidTypography fluid;

    @Inject
    public TypographySupport(FluidTypography fluid) {
        this.fluid = Objects.requireNonNull(fluid, "fluid");
    }

    @Override
    public String name() {
        return "typography";
    }

    /**
     * WordPress's {@code wp_typography_get_preset_inline_style_value}: a value holding {@code var:preset|<property>|}
     * becomes {@code var(--wp--preset--<property>--<slug>);}, the slug being the text after the last {@code |},
     * kebab-cased; the result keeps its trailing {@code ;}. A PHP-empty value ({@code null}, {@code ""}, {@code "0"})
     * and any other text come back unchanged.
     */
    public static String presetInlineValue(String value, String property) {
        if (value == null || value.isEmpty() || "0".equals(value)) {
            return value;
        }
        if (!value.contains("var:preset|" + property + "|")) {
            return value;
        }
        String slug = value.substring(value.lastIndexOf('|') + 1);
        return "var(--wp--preset--" + property + "--" + StyleEngine.toKebabCase(slug) + ");";
    }

    @Override
    public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
        JsonNode supports = type.supports().get("typography");
        if (Supports.phpEmpty(supports)) {
            return Map.of();
        }
        Optional<BlockType> registered = Optional.of(type);
        if (Supports.skipSerialization(registered, "typography", null)) {
            return Map.of();
        }
        JsonNode style = preparedAttributes.get("style");
        JsonNode typography = StyleValues.at(style, "typography");
        ObjectNode values = JsonNodeFactory.instance.objectNode();
        Feature on = (key, skipName) -> supports.isObject()
                && Supports.truthy(supports.get(key))
                && !Supports.skipSerialization(registered, "typography", skipName);

        if (on.test("fontSize", "fontSize")) {
            if (preparedAttributes.has("fontSize")) {
                values.put("fontSize", "var:preset|font-size|" + PhpStrings.concat(preparedAttributes.get("fontSize")));
            } else {
                put(values, "fontSize", fluidSize(StyleValues.at(typography, "fontSize")));
            }
        }
        if (on.test("__experimentalFontFamily", "fontFamily")) {
            if (preparedAttributes.has("fontFamily")) {
                values.put(
                        "fontFamily",
                        "var:preset|font-family|" + PhpStrings.concat(preparedAttributes.get("fontFamily")));
            } else {
                put(values, "fontFamily", legacyPreset(StyleValues.at(typography, "fontFamily"), "font-family"));
            }
        }
        if (on.test("__experimentalFontStyle", "fontStyle")) {
            put(values, "fontStyle", legacyPreset(StyleValues.at(typography, "fontStyle"), "font-style"));
        }
        if (on.test("__experimentalFontWeight", "fontWeight")) {
            put(values, "fontWeight", legacyPreset(StyleValues.at(typography, "fontWeight"), "font-weight"));
        }
        if (on.test("lineHeight", "lineHeight")) {
            put(values, "lineHeight", StyleValues.at(typography, "lineHeight"));
        }
        JsonNode textAlign = null;
        if (on.test("textAlign", "textAlign")) {
            textAlign = StyleValues.at(typography, "textAlign");
            put(values, "textAlign", textAlign);
        }
        if (on.test("textColumns", "textColumns")) {
            put(values, "textColumns", StyleValues.at(typography, "textColumns"));
        }
        if (on.test("__experimentalTextDecoration", "textDecoration")) {
            put(
                    values,
                    "textDecoration",
                    legacyPreset(StyleValues.at(typography, "textDecoration"), "text-decoration"));
        }
        if (on.test("__experimentalTextTransform", "textTransform")) {
            put(values, "textTransform", legacyPreset(StyleValues.at(typography, "textTransform"), "text-transform"));
        }
        if (on.test("__experimentalLetterSpacing", "letterSpacing")) {
            put(values, "letterSpacing", legacyPreset(StyleValues.at(typography, "letterSpacing"), "letter-spacing"));
        }
        if (on.test("__experimentalWritingMode", "writingMode")) {
            put(values, "writingMode", StyleValues.at(typography, "writingMode"));
        }
        if (on.test("textIndent", "textIndent")) {
            put(values, "textIndent", StyleValues.at(typography, "textIndent"));
        }

        StyleResult result = StyleEngine.getStyles(StyleValues.group("typography", values), OPTIONS);
        String classes = result.classnames();
        if (textAlign != null) {
            String alignClass = "has-text-align-" + PhpStrings.concat(textAlign);
            classes = classes.isEmpty() ? alignClass : classes + " " + alignClass;
        }
        return StyleValues.classAndStyle(classes, result.css());
    }

    /**
     * The custom font size through {@code wp_get_typography_font_size_value}: its fluid {@code clamp()}, or the value
     * itself (as its JSON node, so a number stays a number) when fluid typography leaves it alone.
     */
    private JsonNode fluidSize(JsonNode size) {
        if (size == null) {
            return null;
        }
        if (size.isContainerNode()) {
            // not a size: fluid typography gives it back, and it renders nothing
            return size;
        }
        ObjectNode preset = JsonNodeFactory.instance.objectNode();
        preset.set("size", size);
        Optional<String> value = fluid.fontSizeValue(preset, null);
        if (value.isEmpty()) {
            return null;
        }
        if (value.get().equals(PhpStrings.concat(size))) {
            return size;
        }
        return JsonNodeFactory.instance.textNode(value.get());
    }

    /**
     * {@link #presetInlineValue} on a style value: text is converted, any other scalar comes back unchanged (it
     * renders nothing); a non-empty array, where WordPress stops with a type error, is left out (an empty one is
     * PHP-empty and renders nothing in both).
     */
    private static JsonNode legacyPreset(JsonNode value, String property) {
        if (value == null) {
            return null;
        }
        if (value.isTextual()) {
            return JsonNodeFactory.instance.textNode(presetInlineValue(value.textValue(), property));
        }
        if (value.isContainerNode()) {
            LOG.debugf("typography: a %s value is not text; it is left out", property);
            return null;
        }
        return value;
    }

    private static void put(ObjectNode values, String key, JsonNode value) {
        if (value != null) {
            values.set(key, value);
        }
    }

    @FunctionalInterface
    private interface Feature {
        boolean test(String supportKey, String skipName);
    }
}
