package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.blocksrender.supports.ViewportMediaQueries;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpstyleengine.CssDeclarations;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * WordPress's {@code wp_render_block_states_support}, the last block support of {@code render_block}: a registered
 * block with a name, content that is not PHP-empty and a non-empty {@code style} attribute (as parsed) gets the rules
 * of {@link StateRules} for its pseudo states ({@code core/button} and {@code core/navigation-link}) and the theme's
 * {@code @mobile} and {@code @tablet} breakpoints ({@link ViewportMediaQueries}, without the desktop one).
 *
 * <p>When there are rules, the block's class is {@code wp-states-} plus the first 8 hex digits of the MD5 of the JSON
 * of {@code {"blockName", "rules"}} ({@link WpIds#fromValues}), so equal states on blocks of one type share the class
 * and their rules. Each rule is stored in the {@code block-supports} store under
 * {@link StateSelector#build(String, String, String)} of the class, in its media query: its text declarations flagged
 * {@code !important} (the flag prints only on a declaration that keeps a value and holds no {@code ;}; other values
 * are left out), with {@code background-image: unset} added when there is a {@code background-color} but no
 * {@code background} and no {@code background-image}; then, not important, {@code border-style: solid} when a border
 * colour or width is set and no {@code border-style} is, and the same for each side (top, right, bottom, left) whose
 * colour or width is not PHP-empty when neither {@code border-style} nor that side's style is set. The class goes on
 * the first tag; content without a tag keeps its rules. Styles with the same JSON text are worked
 * out once per request.
 */
@ApplicationScoped
@Priority(SupportOrder.STATES)
public class StatesFilter implements BlockOutputFilter {

    static final String PREFIX = "wp-states-";

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final String STORE = "block-supports";
    private static final List<String> SIDES = List.of("top", "right", "bottom", "left");
    private static final int MAX_REMEMBERED = 4096;

    private final GlobalSettings settings;
    private final ViewportMediaQueries viewports;
    private final Map<BlockType, TypeSelectors> known = new ConcurrentHashMap<>();

    @Inject
    public StatesFilter(GlobalSettings settings, ViewportMediaQueries viewports) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.viewports = Objects.requireNonNull(viewports, "viewports");
    }

    /** The filter with WordPress's own viewport media queries ({@link DefaultViewportMediaQueries}). */
    public StatesFilter(GlobalSettings settings) {
        this(settings, new DefaultViewportMediaQueries());
    }

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        Optional<BlockType> type = block.type();
        String name = parsed.name();
        if (type.isEmpty() || name == null || name.isEmpty() || content.isEmpty() || "0".equals(content)) {
            return content;
        }
        JsonNode style = parsed.attribute("style");
        if (style == null || !style.isObject() || !mayHaveStates(style, name)) {
            return content;
        }
        Memo memo = scope.slot(Memo.class, Memo::new);
        Memo.Key key = new Memo.Key(this, type.get(), name, style.toString());
        Memo.Result result = memo.results.get(key);
        if (result == null) {
            LinkedHashMap<String, String> queries = memo.queries.computeIfAbsent(
                    this,
                    f -> viewports.of(
                            SettingsSnapshot.of(scope, settings)
                                    .setting("viewport")
                                    .orElse(null),
                            false));
            result = compute(type.get(), name, style, queries);
            memo.remember(key, result);
        }
        if (result.className() == null) {
            return content;
        }
        StyleEngine.stylesheetFromCssRules(
                result.entries(),
                StylesheetOptions.defaults()
                        .withContext(scope.styleStores(), STORE)
                        .withPrettify(false));
        String className = result.className();
        return Supports.firstTag(content, processor -> processor.addClass(className));
    }

    /**
     * Whether {@code style} has a key the states read: a breakpoint ({@code @mobile}, {@code @tablet}) or, for the
     * blocks that have them, a pseudo state; other styles skip the settings and the rules altogether.
     */
    private static boolean mayHaveStates(JsonNode style, String name) {
        if (style.has("@mobile") || style.has("@tablet")) {
            return true;
        }
        if (StateRules.PSEUDO_BLOCKS.contains(name)) {
            for (String state : StateRules.PSEUDO_STATES) {
                if (style.has(state)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The class and the rule entries of a block's states; no class when there are no rules. */
    private Memo.Result compute(BlockType type, String name, JsonNode style, LinkedHashMap<String, String> queries) {
        TypeSelectors selectors = selectors(type);
        List<StateRules.Rule> rules =
                StateRules.collect(selectors.name(), selectors.selectors(), selectors.root(), style, queries);
        if (rules.isEmpty()) {
            return Memo.Result.NONE;
        }
        ObjectNode data = NODES.objectNode();
        data.put("blockName", name);
        ArrayNode list = data.putArray("rules");
        for (StateRules.Rule rule : rules) {
            list.add(rule.toJson());
        }
        String className = WpIds.fromValues(data, PREFIX);
        return new Memo.Result(className, entries("." + className, rules));
    }

    /** Each rule's important declarations and its fallback border styles, in order. */
    private static List<CssRuleEntry> entries(String base, List<StateRules.Rule> rules) {
        List<CssRuleEntry> entries = new ArrayList<>(rules.size() * 2);
        for (StateRules.Rule rule : rules) {
            ObjectNode declarations = rule.declarations();
            JsonNode selector = rule.selector();
            String text = selector.isTextual() ? selector.textValue() : null;
            String full = StateSelector.build(base, text, rule.state());
            CssDeclarations.Builder important = CssDeclarations.builder();
            for (Map.Entry<String, JsonNode> e : declarations.properties()) {
                JsonNode value = e.getValue();
                if (value.isTextual()) {
                    important.add(e.getKey(), value.textValue(), true);
                }
            }
            if (set(declarations, "background-color")
                    && !set(declarations, "background")
                    && !set(declarations, "background-image")) {
                important.add("background-image", "unset", true);
            }
            entries.add(CssRuleEntry.of(full, important.build(), rule.rulesGroup()));
            Map<String, String> fallback = fallbackBorder(declarations);
            if (!fallback.isEmpty()) {
                entries.add(CssRuleEntry.of(full, fallback, rule.rulesGroup()));
            }
        }
        return List.copyOf(entries);
    }

    /** The border styles a rule without its own gets: {@code solid} where a colour or width is set. */
    static Map<String, String> fallbackBorder(ObjectNode declarations) {
        Map<String, String> fallback = new LinkedHashMap<>();
        boolean globalStyle = set(declarations, "border-style");
        if (!globalStyle && (set(declarations, "border-color") || set(declarations, "border-width"))) {
            fallback.put("border-style", "solid");
        }
        for (String side : SIDES) {
            String prefix = "border-" + side + "-";
            if (!globalStyle
                    && !set(declarations, prefix + "style")
                    && (Supports.truthy(declarations.get(prefix + "color"))
                            || Supports.truthy(declarations.get(prefix + "width")))) {
                fallback.put(prefix + "style", "solid");
            }
        }
        return fallback;
    }

    private static boolean set(ObjectNode declarations, String property) {
        return Supports.isSet(declarations.get(property));
    }

    /** A type's name, {@code selectors} and root selector, read once per type (the type copies them per call). */
    private TypeSelectors selectors(BlockType type) {
        TypeSelectors value = known.get(type);
        if (value != null) {
            return value;
        }
        value = new TypeSelectors(type.name(), type.selectors(), BlockSelectors.root(type));
        if (known.size() < MAX_REMEMBERED) {
            known.putIfAbsent(type, value);
        }
        return value;
    }

    private record TypeSelectors(String name, JsonNode selectors, JsonNode root) {}

    /**
     * The request's states work (one per render scope): each filter's viewport media queries, read once, and the
     * class and rule entries of the styles met so far, so equal states on many blocks are worked out once. Bounded:
     * past {@value #MAX_RESULTS} styles the remembered ones are forgotten.
     */
    static final class Memo {

        private static final int MAX_RESULTS = 1024;

        final Map<StatesFilter, LinkedHashMap<String, String>> queries = new HashMap<>();
        final Map<Key, Result> results = new HashMap<>();

        void remember(Key key, Result result) {
            if (results.size() >= MAX_RESULTS) {
                results.clear();
            }
            results.put(key, result);
        }

        /**
         * The filter, the type, the block name and the style object as JSON text: key order and number forms count, as
         * they do in the class hash and the rule order (a JSON value comparison would not see a different key order).
         */
        record Key(StatesFilter filter, BlockType type, String name, String style) {}

        /** The class ({@code null} when there are no rules) and the rule entries to store. */
        record Result(String className, List<CssRuleEntry> entries) {
            static final Result NONE = new Result(null, List.of());
        }
    }
}
