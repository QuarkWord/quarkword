package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.BlockAttributes;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.PreparedAttributes;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.supports.wrapper.ColorsSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.PhpStrings;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.core.Filters;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpkses.Kses;

/**
 * {@code get_block_wrapper_attributes} over the block the render scope says is being rendered: its type from the
 * registry, its attributes prepared against the registry's schema (the supports' attributes included), and every
 * {@link WrapperSupport} bean asked in priority order, higher first. Without a render scope at all, or between
 * blocks, there is no block to render and only the extras print.
 */
@ApplicationScoped
public class DefaultBlockWrapper implements BlockWrapper {

    private static final List<String> MERGED = List.of("style", "class", "id", "aria-label");

    private final Function<String, Optional<BlockType>> types;
    private final Function<BlockType, ObjectNode> schemas;
    private final List<WrapperSupport> supports;
    private final Kses kses = Kses.wordPress();

    @Inject
    public DefaultBlockWrapper(BlockTypeRegistry registry, @All List<InstanceHandle<WrapperSupport>> supports) {
        this(registry::find, registry::attributes, Filters.ordered(supports));
    }

    /**
     * A wrapper over {@code types} (the registered type of a name), {@code schemas} (a type's attribute schema with
     * the supports' attributes) and {@code supports} in the order they are asked.
     */
    public DefaultBlockWrapper(
            Function<String, Optional<BlockType>> types,
            Function<BlockType, ObjectNode> schemas,
            List<WrapperSupport> supports) {
        this.types = Objects.requireNonNull(types, "types");
        this.schemas = Objects.requireNonNull(schemas, "schemas");
        this.supports = List.copyOf(supports);
    }

    @Override
    public String attributes() {
        return attributes(Map.of());
    }

    @Override
    public String attributes(Map<String, ?> extra) {
        return attributes(extra, false);
    }

    @Override
    public String attributesWithColors(Map<String, ?> extra) {
        return attributes(extra, true);
    }

    @Override
    public Map<String, String> colorsSupport(ObjectNode attributes) {
        Objects.requireNonNull(attributes, "attributes");
        Map<String, String> out = new LinkedHashMap<>();
        COLORS.apply(colorType("core/null", JsonNodeFactory.instance.objectNode()), attributes)
                .forEach((name, value) -> {
                    if (value != null && !value.isEmpty()) {
                        out.put(name, value);
                    }
                });
        return out;
    }

    /** The colour support WordPress applies when a type's {@code supports.color} is {@code true}. */
    private static final ColorsSupport COLORS = new ColorsSupport();

    /** A type named {@code name} with {@code supports} and {@code supports.color} set to {@code true}. */
    private static BlockType colorType(String name, ObjectNode supports) {
        ObjectNode forced = supports.deepCopy();
        forced.put("color", true);
        return BlockType.builder(name).supports(forced).build();
    }

    private String attributes(Map<String, ?> extra, boolean withColors) {
        Objects.requireNonNull(extra, "extra");
        Map<String, String> fresh = applyBlockSupports(withColors);
        if (fresh.isEmpty() && extra.isEmpty()) {
            return "";
        }
        Map<String, String> merged = new LinkedHashMap<>();
        for (String name : MERGED) {
            String own = fresh.getOrDefault(name, "");
            String given = extra.containsKey(name) ? scalarOrEmpty(extra.get(name)) : "";
            if (own.isEmpty() && given.isEmpty()) {
                continue;
            }
            merged.put(
                    name,
                    switch (name) {
                        case "style" -> mergeStyle(own, given);
                        case "class" -> mergeClass(given, own);
                        default -> given.isEmpty() ? own : given;
                    });
        }
        for (Map.Entry<String, ?> entry : extra.entrySet()) {
            if (MERGED.contains(entry.getKey())) {
                continue;
            }
            String value = PhpStrings.scalar(entry.getValue());
            if (value != null) {
                merged.put(entry.getKey(), value);
            }
        }
        StringBuilder out = new StringBuilder();
        merged.forEach((name, value) -> {
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(name).append("=\"").append(Kses.escAttr(value)).append('"');
        });
        return out.toString();
    }

    @Override
    public Map<String, String> applyBlockSupports() {
        return applyBlockSupports(false);
    }

    /**
     * The supports' values; with {@code withColors} the colour support is asked as if the type's {@code supports.color}
     * were {@code true}.
     */
    private Map<String, String> applyBlockSupports(boolean withColors) {
        Optional<Block> block = blockToRender();
        if (block.isEmpty() || block.get().name() == null) {
            return Map.of();
        }
        Optional<BlockType> type = types.apply(block.get().name());
        if (type.isEmpty()) {
            return Map.of();
        }
        ObjectNode prepared = prepared(block.get(), type.get());
        BlockType colored = withColors ? colorType(type.get().name(), type.get().supports()) : null;
        Map<String, String> out = new LinkedHashMap<>();
        for (WrapperSupport support : supports) {
            Map<String, String> added = support.apply(
                    colored != null && COLORS.name().equals(support.name()) ? colored : type.get(), prepared);
            if (added == null) {
                continue;
            }
            added.forEach((name, value) -> {
                if (value == null) {
                    return;
                }
                String held = out.get(name);
                out.put(name, held == null || held.isEmpty() ? value : held + " " + value);
            });
        }
        return out;
    }

    /**
     * The block's attributes prepared for its type, as WordPress's {@code apply_block_supports} prepares them on each
     * call; in a render scope, the node the block's render prepared, or the one prepared here last for the same block
     * ({@link PreparedAttributes}), so a large attribute is not copied and checked again (the supports only read it).
     */
    private ObjectNode prepared(Block block, BlockType type) {
        RenderScope scope;
        try {
            scope = ScopeAccess.current();
        } catch (IllegalStateException noScope) {
            scope = null;
        }
        if (scope == null) {
            return BlockAttributes.prepareTaking(type, block.attributes(), schemas.apply(type));
        }
        return PreparedAttributes.of(
                scope, block, type, () -> BlockAttributes.prepareTaking(type, block.attributes(), schemas.apply(type)));
    }

    /** The block being rendered; empty between blocks and when no render scope is active at all. */
    private static Optional<Block> blockToRender() {
        try {
            return ScopeAccess.current().blockToRender();
        } catch (IllegalStateException noScope) {
            return Optional.empty();
        }
    }

    private static String scalarOrEmpty(Object value) {
        String text = PhpStrings.scalar(value);
        return text == null ? "" : text;
    }

    /** The support CSS, then the extra CSS, each trimmed and without trailing semicolons, through safecss. */
    private String mergeStyle(String own, String given) {
        List<String> parts = new ArrayList<>(2);
        for (String side : List.of(own, given)) {
            String part = stripSemicolons(phpTrim(side));
            if (!part.isEmpty() && !"0".equals(part)) {
                parts.add(part);
            }
        }
        return kses.safeCss(String.join(";", parts));
    }

    /** The extra classes, then the support classes, split on ASCII white space, each token once. */
    private static String mergeClass(String given, String own) {
        LinkedHashSet<String> tokens = new LinkedHashSet<>();
        splitWhitespace(given, tokens);
        splitWhitespace(own, tokens);
        return String.join(" ", tokens);
    }

    private static void splitWhitespace(String text, LinkedHashSet<String> into) {
        int start = -1;
        for (int i = 0; i < text.length(); i++) {
            if (isPcreSpace(text.charAt(i))) {
                if (start >= 0) {
                    into.add(text.substring(start, i));
                    start = -1;
                }
            } else if (start < 0) {
                start = i;
            }
        }
        if (start >= 0) {
            into.add(text.substring(start));
        }
    }

    /**
     * PCRE's {@code \s} without the {@code u} flag: space, tab, line feed, vertical tab, form feed, carriage return.
     */
    private static boolean isPcreSpace(char ch) {
        return ch == ' ' || ch == '\t' || ch == '\n' || ch == 0x0B || ch == '\f' || ch == '\r';
    }

    /** PHP's {@code trim()} with its default character list. */
    private static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isPhpTrimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && isPhpTrimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean isPhpTrimmed(char ch) {
        return ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == 0 || ch == 0x0B;
    }

    private static String stripSemicolons(String text) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == ';') {
            end--;
        }
        return text.substring(0, end);
    }
}
