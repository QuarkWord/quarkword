package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The global stylesheet as WordPress's callers compose it from the merged theme.json data: {@code
 * wp_get_global_stylesheet}, the front end's {@code global-styles} inline items ({@code wp_enqueue_global_styles} and
 * {@code wp_add_global_styles_for_blocks}) and the global styles entries of the block editor settings.
 *
 * <p>{@code merged} is always the merged data of every origin with the theme's file URIs already resolved ({@link
 * ThemeFileUris#resolve}), as WordPress's callers read it. Every method is pure: the same data and facts give the same
 * text, and nothing is cached.
 */
public final class GlobalStylesheet {

    /** The origins whose presets the global stylesheet prints: the blocks origin's never do. */
    private static final Set<Origin> ORIGINS =
            Collections.unmodifiableSet(EnumSet.of(Origin.DEFAULT, Origin.THEME, Origin.CUSTOM));

    /** The types written when none are asked for. */
    private static final Set<StylesheetType> DEFAULT_TYPES = Collections.unmodifiableSet(
            EnumSet.of(StylesheetType.VARIABLES, StylesheetType.STYLES, StylesheetType.PRESETS));

    private static final String CORE_PREFIX = "core/";

    private static final String BLOCK_HANDLE_PREFIX = "wp-block-";

    private GlobalStylesheet() {}

    /**
     * A stylesheet with the notices WordPress raises while writing it ({@code _doing_it_wrong} and the like), in the
     * order raised.
     *
     * @param css the stylesheet
     * @param warnings the notices
     */
    public record Css(String css, List<String> warnings) {

        public Css {
            Objects.requireNonNull(css, "css");
            warnings = List.copyOf(warnings);
        }
    }

    /**
     * The inline items of the front end's {@code global-styles} stylesheet, with the notices raised while writing them.
     *
     * @param parts the items in order: none, or the main item followed by the block items
     * @param warnings the notices
     */
    public record Parts(List<String> parts, List<String> warnings) {

        public Parts {
            parts = List.copyOf(parts);
            warnings = List.copyOf(warnings);
        }
    }

    /**
     * The global styles entries of the block editor settings, with the notices raised while writing them.
     *
     * @param entries the entries in order
     * @param warnings the notices
     */
    public record EditorEntries(List<EditorStyle> entries, List<String> warnings) {

        public EditorEntries {
            entries = List.copyOf(entries);
            warnings = List.copyOf(warnings);
        }
    }

    /**
     * {@code wp_get_global_stylesheet($types)}: no types are the variables, the styles and the presets; the variables
     * are written in a call of their own, then the other types; the preset origins are default, theme and custom; the
     * base layout rules only for a theme that is neither a block theme nor has a {@code theme.json}; no layout rules
     * when the theme disables them.
     */
    public static Css of(ThemeJson merged, Set<StylesheetType> types, CallerFacts facts) {
        Objects.requireNonNull(merged, "merged");
        Objects.requireNonNull(types, "types");
        Objects.requireNonNull(facts, "facts");
        List<String> warnings = new ArrayList<>();
        String css = write(merged, types, facts, false, warnings);
        return new Css(css, warnings);
    }

    /**
     * The inline items of the front end's {@code global-styles} stylesheet as {@code wp_enqueue_global_styles} leaves
     * them. The first item is one text: the global stylesheet without the block nodes (core's block-node filter), then
     * for a block theme the customizer CSS trimmed (after a line feed unless the trimmed text is {@code ""} or {@code
     * "0"}) and the root custom CSS. When that text is empty or {@code "0"} (empty to PHP) there are no items at all.
     * Each further item is one non-empty block chunk ({@link #blockChunks}); when block assets load on demand, a chunk
     * of a {@code core/} block is added only when {@code queued} accepts the block's style handle ({@code
     * wp-block-<name>}). Each item is stored
     * as {@code wp_add_inline_style} stores it: an item holding {@code </style>} (in any case) raises a notice, loses
     * the tags around the text from its first {@code <style ...>} to its last {@code </style>}, and is trimmed.
     *
     * @param customizerCss what {@code wp_get_custom_css()} returns ({@code ""} for none)
     * @param onDemand {@code wp_should_load_block_assets_on_demand()}
     * @param queued whether a style handle is in the style queue
     */
    public static Parts frontParts(
            ThemeJson merged, CallerFacts facts, String customizerCss, boolean onDemand, Predicate<String> queued) {
        Objects.requireNonNull(merged, "merged");
        Objects.requireNonNull(facts, "facts");
        Objects.requireNonNull(customizerCss, "customizerCss");
        Objects.requireNonNull(queued, "queued");
        List<String> warnings = new ArrayList<>();
        StringBuilder first = new StringBuilder(write(merged, DEFAULT_TYPES, facts, true, warnings));
        if (facts.blockTheme()) {
            String customizer = Viewports.trim(customizerCss);
            if (!customizer.isEmpty() && !customizer.equals("0")) {
                first.append('\n');
            }
            first.append(customizer);
            first.append(write(merged, EnumSet.of(StylesheetType.CUSTOM_CSS), facts, true, warnings));
        }
        List<String> parts = new ArrayList<>();
        if (first.isEmpty() || "0".contentEquals(first)) {
            return new Parts(parts, warnings);
        }
        parts.add(inlineItem(first.toString(), warnings));
        eachChunk(merged, facts, warnings, chunk -> {
            if (!onDemand || !chunk.blockName().startsWith(CORE_PREFIX) || queued.test(handle(chunk.blockName()))) {
                parts.add(inlineItem(chunk.css(), warnings));
            }
        });
        return new Parts(parts, warnings);
    }

    /**
     * The rules of every block style node of the merged data ({@code get_styles_block_nodes}, each written by {@code
     * get_styles_for_block}) in node order, the empty ones left out. Each block pseudo class, custom state, viewport
     * and element is a node of its own. The notices raised while writing them come with {@link #frontParts}.
     */
    public static List<BlockChunk> blockChunks(ThemeJson merged, CallerFacts facts) {
        Objects.requireNonNull(merged, "merged");
        Objects.requireNonNull(facts, "facts");
        List<BlockChunk> out = new ArrayList<>();
        eachChunk(merged, facts, new ArrayList<>(), out::add);
        return out;
    }

    /**
     * The global styles entries of the block editor settings ({@code isGlobalStyles} true), each its own stylesheet
     * call: the variables ({@code presets}), the preset classes ({@code presets}) and the styles ({@code theme}), each
     * left out when empty, then the root custom CSS ({@code user}), always present.
     */
    public static EditorEntries editorEntries(ThemeJson merged, CallerFacts facts) {
        Objects.requireNonNull(merged, "merged");
        Objects.requireNonNull(facts, "facts");
        List<String> warnings = new ArrayList<>();
        List<EditorStyle> entries = new ArrayList<>();
        String[][] kinds = {{"variables", "presets"}, {"presets", "presets"}, {"styles", "theme"}};
        for (String[] kind : kinds) {
            StylesheetType type = type(kind[0]);
            String css = write(merged, EnumSet.of(type), facts, false, warnings);
            if (!css.isEmpty()) {
                entries.add(new EditorStyle(css, kind[1], true));
            }
        }
        entries.add(new EditorStyle(
                write(merged, EnumSet.of(StylesheetType.CUSTOM_CSS), facts, false, warnings), "user", true));
        return new EditorEntries(entries, warnings);
    }

    private static StylesheetType type(String key) {
        for (StylesheetType type : StylesheetType.values()) {
            if (type.key().equals(key)) {
                return type;
            }
        }
        throw new IllegalArgumentException(key);
    }

    private static String write(
            ThemeJson merged,
            Set<StylesheetType> asked,
            CallerFacts facts,
            boolean excludeBlockNodes,
            List<String> warnings) {
        Set<StylesheetType> types = asked.isEmpty() ? EnumSet.copyOf(DEFAULT_TYPES) : EnumSet.copyOf(asked);
        StylesheetOptions options = StylesheetOptions.defaults()
                .withBaseLayoutStyles(!facts.blockTheme() && !facts.hasThemeJson())
                .withDisableLayoutStyles(facts.disableLayoutStyles())
                .withExcludeBlockNodes(excludeBlockNodes);
        StringBuilder css = new StringBuilder();
        if (types.remove(StylesheetType.VARIABLES)) {
            css.append(merged.stylesheet(EnumSet.of(StylesheetType.VARIABLES), ORIGINS, options, warnings));
        }
        if (!types.isEmpty()) {
            css.append(merged.stylesheet(types, ORIGINS, options, warnings));
        }
        return css.toString();
    }

    private static void eachChunk(
            ThemeJson merged, CallerFacts facts, List<String> warnings, Consumer<BlockChunk> sink) {
        StylesheetOptions options = StylesheetOptions.defaults().withDisableLayoutStyles(facts.disableLayoutStyles());
        JsonNode settings = merged.settings();
        for (StyleNode node : merged.styleNodes(false, false)) {
            List<String> path = node.path();
            if (path.size() < 3 || !path.get(1).equals("blocks")) {
                continue;
            }
            String css = BlockRules.forNode(merged, node, options, settings, warnings);
            if (!css.isEmpty()) {
                sink.accept(new BlockChunk(node.name() != null ? node.name() : path.get(2), css));
            }
        }
    }

    /** The notice {@code wp_add_inline_style} raises for a text holding a closing style tag. */
    static final String STYLE_TAG_NOTICE =
            "Do not pass <code>&lt;style&gt;</code> tags to <code>wp_add_inline_style()</code>.";

    private static final String STYLE_OPEN = "<style";

    private static final String STYLE_CLOSE = "</style>";

    /**
     * An inline item as {@code wp_add_inline_style} stores it: a text holding {@code </style>} (ASCII letters in any
     * case) raises a notice, then the text from its first {@code <style} through that tag's {@code >} to its last
     * {@code </style>} keeps only what lies between the two tags (nothing when no {@code </style>} follows the
     * {@code >}), and the whole text is trimmed as PHP trims.
     */
    static String inlineItem(String data, List<String> warnings) {
        int last = lastIndexOfAscii(data, STYLE_CLOSE);
        if (last < 0) {
            return data;
        }
        warnings.add(STYLE_TAG_NOTICE);
        String out = data;
        int open = indexOfAscii(data, STYLE_OPEN);
        if (open >= 0) {
            int close = data.indexOf('>', open + STYLE_OPEN.length());
            if (close >= 0 && last >= close + 1) {
                out = data.substring(0, open)
                        + data.substring(close + 1, last)
                        + data.substring(last + STYLE_CLOSE.length());
            }
        }
        return Viewports.trim(out);
    }

    private static int indexOfAscii(String text, String lower) {
        for (int i = 0; i + lower.length() <= text.length(); i++) {
            if (matchesAscii(text, i, lower)) {
                return i;
            }
        }
        return -1;
    }

    private static int lastIndexOfAscii(String text, String lower) {
        for (int i = text.length() - lower.length(); i >= 0; i--) {
            if (matchesAscii(text, i, lower)) {
                return i;
            }
        }
        return -1;
    }

    /** Whether the text holds {@code lower} at {@code at}, ASCII letters compared without case. */
    private static boolean matchesAscii(String text, int at, String lower) {
        for (int k = 0; k < lower.length(); k++) {
            char c = text.charAt(at + k);
            if (c >= 'A' && c <= 'Z') {
                c = (char) (c + ('a' - 'A'));
            }
            if (c != lower.charAt(k)) {
                return false;
            }
        }
        return true;
    }

    /** The block's style handle: {@code wp-block-} and the name with every {@code core/} removed. */
    private static String handle(String blockName) {
        StringBuilder name = new StringBuilder();
        int from = 0;
        int at;
        while ((at = blockName.indexOf(CORE_PREFIX, from)) >= 0) {
            name.append(blockName, from, at);
            from = at + CORE_PREFIX.length();
        }
        name.append(blockName, from, blockName.length());
        return BLOCK_HANDLE_PREFIX + name;
    }
}
