package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;
import org.quarkword.blocksrender.supports.ViewportMediaQueries;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.posts.SanitizeTitle;

/**
 * WordPress's {@code wp_render_layout_support_flag}: the layout classes of a block whose type supports layout
 * ({@code supports.layout} or {@code supports.__experimentalLayout}), and the container rules of its layout in the
 * request's {@code block-supports} store.
 *
 * <p>The used layout is the block's {@code layout} attribute when it is set (even {@code {}}), else the type's default
 * layout; a truthy {@code inherit} or {@code contentSize} makes it {@code constrained}. The classes, in order:
 * {@code has-global-padding} (root padding aware alignments on a constrained layout), {@code is-<orientation>},
 * {@code is-content-justification-<justifyContent>} and {@code is-nowrap} (from the attribute only, never the type's
 * default), the layout type's class, the container class {@code wp-container-<block>-is-layout-<hash>} when the layout
 * stored any CSS (unless the theme declares {@code disable-layout-styles}), and {@code wp-block-<name>-<layout class>}.
 * The hash is that of {@code wp_unique_id_from_values} on the used layout, the gap support, the sanitised gap, the
 * gap skip, the gap fallback and the spacing style, so equal layouts share one class and one rule. The classes go on
 * the inner wrapper ({@link InnerWrapper}): the first tag from the first one on whose class the wrapper's class is a
 * substring; on the first tag when there is no wrapper. A block without layout support and without a style attribute
 * is returned before the settings are read.
 *
 * <p>Before them, any block whose {@code style.layout} (or a breakpoint's {@code layout}) holds child keys gets its child
 * layout class on the first tag ({@link ChildLayout}), and the theme's {@code @mobile} and {@code @tablet} breakpoints
 * add their container overrides and gaps to the hash and the store ({@link ResponsiveLayout}).
 */
@ApplicationScoped
@Priority(SupportOrder.LAYOUT)
public class LayoutFilter implements BlockOutputFilter {

    private static final Logger LOG = Logger.getLogger(LayoutFilter.class);

    private static final String STYLE_PREFIX = "is-style-";
    private static final String DEFAULT_GAP = "0.5em";
    private static final List<String> LAYOUT = List.of("layout");
    private static final List<String> EXPERIMENTAL_LAYOUT = List.of("__experimentalLayout");

    private static final int MAX_REMEMBERED = 4096;
    private static final int MAX_REMEMBERED_LENGTH = 200;

    private final Map<String, String> sanitizedNames = new ConcurrentHashMap<>();
    private final Map<BlockType, JsonNode> typeSupports = new ConcurrentHashMap<>();
    private final GlobalSettings settings;
    private final ThemeSupports theme;
    private final RegisteredBlockStyles blockStyles;
    private final ViewportMediaQueries viewports;

    @Inject
    public LayoutFilter(
            GlobalSettings settings,
            ThemeSupports theme,
            RegisteredBlockStyles blockStyles,
            ViewportMediaQueries viewports) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.blockStyles = Objects.requireNonNull(blockStyles, "blockStyles");
        this.viewports = Objects.requireNonNull(viewports, "viewports");
    }

    /** The filter with WordPress's own viewport media queries ({@link DefaultViewportMediaQueries}). */
    public LayoutFilter(GlobalSettings settings, ThemeSupports theme, RegisteredBlockStyles blockStyles) {
        this(settings, theme, blockStyles, new DefaultViewportMediaQueries());
    }

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        Optional<BlockType> type = block.type();
        JsonNode supports = type.map(this::supports).orElse(null);
        boolean supportsLayout = supports != null
                && (Supports.hasSupport(supports, LAYOUT, false)
                        || Supports.hasSupport(supports, EXPERIMENTAL_LAYOUT, false));
        ObjectNode attributes = parsed.attributes();
        JsonNode style = attributes.get("style");
        if (!supportsLayout && Supports.phpEmpty(style)) {
            return content;
        }
        SettingsSnapshot snapshot = SettingsSnapshot.of(scope, settings);
        Map<String, String> queries = viewportQueries(scope, snapshot);
        JsonNode child = LayoutStyle.at(style, "layout");
        if (!supportsLayout && Supports.phpEmpty(child) && !ResponsiveLayout.hasViewportChild(style, queries)) {
            return content;
        }
        List<String> outerClasses = ChildLayout.outerClasses(parsed, style, queries, scope.styleStores());
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag()) {
            return content;
        }
        outerClasses.forEach(processor::addClass);
        if (!supportsLayout) {
            return processor.getUpdatedHtml();
        }
        List<String> classes = layoutClasses(parsed, supports, attributes, style, snapshot, queries, scope);
        Optional<String> wrapper = InnerWrapper.find(parsed);
        if (wrapper.isPresent()) {
            boolean found;
            do {
                String classValue = processor.getAttribute("class");
                found = classValue != null && classValue.contains(wrapper.get());
            } while (!found && processor.nextTag());
        }
        classes.forEach(processor::addClass);
        return processor.getUpdatedHtml();
    }

    private List<String> layoutClasses(
            Block parsed,
            JsonNode supports,
            ObjectNode attributes,
            JsonNode style,
            SettingsSnapshot snapshot,
            Map<String, String> queries,
            RenderScope scope) {
        String name = parsed.name();
        JsonNode fallbackLayout = LayoutStyle.at(LayoutStyle.at(supports, "layout"), "default");
        if (Supports.phpEmpty(fallbackLayout)) {
            fallbackLayout = LayoutStyle.at(LayoutStyle.at(supports, "__experimentalLayout"), "default");
            if (fallbackLayout == null) {
                fallbackLayout = JsonNodeFactory.instance.objectNode();
            }
        }
        JsonNode attributeLayout = attributes.get("layout");
        JsonNode used = Supports.isSet(attributeLayout) ? attributeLayout : fallbackLayout;
        if (used.isObject()) {
            ObjectNode copy = ((ObjectNode) used).deepCopy();
            if (Supports.truthy(copy.get("inherit")) || Supports.truthy(copy.get("contentSize"))) {
                copy.put("type", "constrained");
            }
            used = copy;
        }
        JsonNode usedType = LayoutStyle.at(used, "type");

        List<String> classes = new ArrayList<>();
        if (Supports.truthy(snapshot.setting("useRootPaddingAwareAlignments").orElse(null))
                && usedType != null
                && usedType.isTextual()
                && "constrained".equals(usedType.textValue())) {
            classes.add("has-global-padding");
        }
        attributeClass(classes, "is-", attributeLayout, "orientation", name);
        attributeClass(classes, "is-content-justification-", attributeLayout, "justifyContent", name);
        JsonNode flexWrap = LayoutStyle.at(attributeLayout, "flexWrap");
        if (flexWrap != null && flexWrap.isTextual() && "nowrap".equals(flexWrap.textValue())) {
            classes.add("is-nowrap");
        }
        if (usedType != null && usedType.isContainerNode()) {
            LOG.debugf("wp_render_layout_support_flag: the layout type of %s is not a string", name);
        }
        String layoutClass = LayoutDefinitions.className(usedType);
        if (!layoutClass.isEmpty()) {
            classes.add(sanitized(layoutClass));
        }

        if (!theme.has("disable-layout-styles")) {
            JsonNode spacing = LayoutStyle.at(style, "spacing");
            JsonNode gap = GapValues.sanitize(LayoutStyle.at(spacing, "blockGap"));
            JsonNode fallback = LayoutStyle.at(
                    LayoutStyle.at(LayoutStyle.at(supports, "spacing"), "blockGap"), "__experimentalDefault");
            if (fallback == null) {
                fallback = TextNode.valueOf(DEFAULT_GAP);
            }
            JsonNode globalGap = globalGap(name, attributes.get("className"), snapshot);
            if (globalGap != null) {
                fallback = globalGap;
            }
            boolean skipGap = Supports.skipSerialization(supports, "spacing", "blockGap");
            boolean hasGapSupport =
                    Supports.isSet(snapshot.setting("spacing", "blockGap").orElse(null));

            ArrayNode input = JsonNodeFactory.instance.arrayNode();
            input.add(used);
            input.add(hasGapSupport);
            input.add(gap == null ? NullNode.getInstance() : gap);
            input.add(skipGap);
            input.add(fallback);
            input.add(spacing == null ? NullNode.getInstance() : spacing);
            ResponsiveLayout.appendHashInput(input, style, queries);
            String containerClass = WpIds.fromValues(input, "wp-container-" + sanitized(name) + "-is-layout-");
            String css = LayoutStyle.of(
                    "." + containerClass,
                    used,
                    hasGapSupport,
                    gap,
                    skipGap,
                    fallback,
                    spacing,
                    LayoutStyle.LayoutOptions.NONE,
                    scope.styleStores());
            boolean responsive = ResponsiveLayout.apply(
                    "." + containerClass,
                    used,
                    style,
                    hasGapSupport,
                    gap,
                    skipGap,
                    fallback,
                    spacing,
                    queries,
                    scope.styleStores());
            if (!css.isEmpty() || responsive) {
                classes.add(containerClass);
            }
        }
        classes.add("wp-block-" + blockClassName(name) + "-" + layoutClass);
        return classes;
    }

    /** {@code prefix + sanitize_title(value)} for a truthy {@code layout[key]} of the attribute. */
    private void attributeClass(List<String> classes, String prefix, JsonNode layout, String key, String name) {
        JsonNode value = LayoutStyle.at(layout, key);
        if (!Supports.truthy(value)) {
            return;
        }
        if (value.isContainerNode()) {
            // WordPress's sanitize_title stops with a type error on an array
            LOG.debugf("wp_render_layout_support_flag: the layout %s of %s is not a string", key, name);
            return;
        }
        String text = PhpText.scalar(value);
        // short values (the editor's justify and orientation words) repeat across blocks: remember them
        classes.add(prefix + (text.length() <= MAX_REMEMBERED_LENGTH ? sanitized(text) : SanitizeTitle.of(text)));
    }

    /**
     * The gap fallback the theme's global styles give the block: a registered block style variation's
     * {@code spacing.blockGap}, else the block's, else the root one; {@code null} when none is set.
     */
    private JsonNode globalGap(String name, JsonNode className, SettingsSnapshot snapshot) {
        if (className != null && className.isTextual() && className.textValue().contains(STYLE_PREFIX)) {
            String variation = variation(name, className.textValue());
            if (variation != null) {
                JsonNode gap = set(snapshot.style("blocks", name, "variations", variation, "spacing", "blockGap"));
                if (gap != null) {
                    return gap;
                }
            }
        }
        JsonNode blockGap = set(snapshot.style("blocks", name, "spacing", "blockGap"));
        return blockGap != null ? blockGap : set(snapshot.style("spacing", "blockGap"));
    }

    /** The first {@code is-style-<v>} class (classes split on single spaces) naming a registered style but default. */
    private String variation(String name, String classNames) {
        int start = 0;
        while (start <= classNames.length()) {
            int space = classNames.indexOf(' ', start);
            int end = space < 0 ? classNames.length() : space;
            String token = classNames.substring(start, end);
            if (token.startsWith(STYLE_PREFIX)) {
                String variation = token.substring(STYLE_PREFIX.length());
                if (!"default".equals(variation) && blockStyles.has(name, variation)) {
                    return variation;
                }
            }
            if (space < 0) {
                break;
            }
            start = space + 1;
        }
        return null;
    }

    /**
     * {@code sanitize_title} of a layout class, a registered block's name or a short layout attribute value,
     * remembered (at most {@value #MAX_REMEMBERED} texts of at most {@value #MAX_REMEMBERED_LENGTH} characters for the
     * attribute values): the function is costly enough to matter once per block.
     */
    private String sanitized(String text) {
        String known = sanitizedNames.get(text);
        if (known != null) {
            return known;
        }
        String value = SanitizeTitle.of(text);
        if (sanitizedNames.size() < MAX_REMEMBERED) {
            sanitizedNames.putIfAbsent(text, value);
        }
        return value;
    }

    /**
     * The type's {@code supports}, read only: {@code BlockType.supports()} copies the tree on every call, so the copy
     * of each registered type (a bounded set) is kept.
     */
    private JsonNode supports(BlockType type) {
        JsonNode known = typeSupports.get(type);
        if (known != null) {
            return known;
        }
        JsonNode value = type.supports();
        if (typeSupports.size() < MAX_REMEMBERED) {
            typeSupports.putIfAbsent(type, value);
        }
        return value;
    }

    /**
     * The theme's viewport media queries (no desktop entry), read once per request from {@code settings.viewport}: the
     * responsive passes and the child layout use them.
     */
    private Map<String, String> viewportQueries(RenderScope scope, SettingsSnapshot snapshot) {
        return scope.slot(
                        ViewportQueries.class,
                        () -> new ViewportQueries(Collections.unmodifiableMap(
                                viewports.of(snapshot.setting("viewport").orElse(null), false))))
                .queries();
    }

    /** The request's viewport media queries, as a scope slot. */
    private record ViewportQueries(Map<String, String> queries) {}

    private static JsonNode set(Optional<JsonNode> value) {
        return value.filter(Supports::isSet).orElse(null);
    }

    /** The block part of {@code wp-block-<name>-<layout class>}: a core block's name, else the name with dashes. */
    static String blockClassName(String name) {
        int slash = name.indexOf('/');
        if (slash < 0) {
            return name;
        }
        if ("core".equals(name.substring(0, slash))) {
            return name.substring(name.lastIndexOf('/') + 1);
        }
        return name.replace('/', '-');
    }
}
