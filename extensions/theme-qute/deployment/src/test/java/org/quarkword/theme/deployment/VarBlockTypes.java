package org.quarkword.theme.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;

/**
 * The test block types of the {@code qwvar*} themes: {@code qw/box}, without a style, and {@code qw/boxed}, whose
 * style is the handle {@code qw-boxed-css}. Each renders one {@code div} whose class is its generated class name
 * followed by its {@code className} attribute, as the PHP twins' render callbacks write it.
 */
public final class VarBlockTypes {

    private VarBlockTypes() {}

    /** The two block types, each with a string {@code className} attribute. */
    @ApplicationScoped
    public static class Types implements BlockTypeProvider {

        @Override
        public List<BlockType> blockTypes() {
            return List.of(
                    BlockType.builder("qw/box").attributes(attributes()).build(),
                    BlockType.builder("qw/boxed")
                            .attributes(attributes())
                            .styleHandles(List.of("qw-boxed-css"))
                            .build());
        }

        private static ObjectNode attributes() {
            ObjectNode attributes = JsonNodeFactory.instance.objectNode();
            attributes.putObject("className").put("type", "string");
            return attributes;
        }
    }

    /** {@code qw/box}: {@code <div class="wp-block-qw-box ...">box</div>}. */
    @ApplicationScoped
    public static class BoxRenderer implements BlockRenderer {

        @Override
        public String blockName() {
            return "qw/box";
        }

        @Override
        public String render(BlockRenderContext context) {
            return box("wp-block-qw-box", context.attributes(), "box");
        }
    }

    /** {@code qw/boxed}: {@code <div class="wp-block-qw-boxed ...">boxed</div>}. */
    @ApplicationScoped
    public static class BoxedRenderer implements BlockRenderer {

        @Override
        public String blockName() {
            return "qw/boxed";
        }

        @Override
        public String render(BlockRenderContext context) {
            return box("wp-block-qw-boxed", context.attributes(), "boxed");
        }
    }

    static String box(String generated, ObjectNode attributes, String text) {
        JsonNode className = attributes.path("className");
        String classes = (generated + " " + (className.isTextual() ? className.textValue() : "")).strip();
        return "<div class=\"" + attribute(classes) + "\">" + text + "</div>";
    }

    /** The text escaped for a double-quoted attribute value. */
    private static String attribute(String text) {
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#039;");
    }
}
