package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.ViewportMediaQueries;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * WordPress's {@code wp_render_block_visibility_support}, for registered blocks only (an unregistered block is never
 * hidden). A parsed {@code metadata.blockVisibility} of exactly {@code false} hides the block (its output becomes
 * {@code ""}) whatever the type's {@code visibility} support says. Otherwise, for a type whose {@code visibility}
 * support is not off, a non-empty {@code blockVisibility.viewport} map hides the block at each viewport size whose value
 * is exactly {@code false} and which the theme's viewport media queries know ({@code mobile}, {@code tablet},
 * {@code desktop}): in key order, each size stores the rule {@code .wp-block-hidden-<size>{display:none !important}}
 * inside its media query in the {@code block-supports} store; non-empty content gets the classes on its first tag, and
 * every {@code IMG} from that tag on gets {@code fetchpriority="auto"}.
 */
@ApplicationScoped
@Priority(SupportOrder.VISIBILITY)
public class VisibilityFilter implements BlockOutputFilter {

    static final String CLASS_PREFIX = "wp-block-hidden-";

    private static final List<String> FEATURE = List.of("visibility");

    private final GlobalSettings settings;
    private final ViewportMediaQueries viewports;
    private final TypeSupports supports = new TypeSupports();

    @Inject
    public VisibilityFilter(GlobalSettings settings, ViewportMediaQueries viewports) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.viewports = Objects.requireNonNull(viewports, "viewports");
    }

    /** The filter with WordPress's own viewport media queries ({@link DefaultViewportMediaQueries}). */
    public VisibilityFilter(GlobalSettings settings) {
        this(settings, new DefaultViewportMediaQueries());
    }

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        Optional<JsonNode> typeSupports = supports.of(block.type());
        if (typeSupports.isEmpty()) {
            return content;
        }
        JsonNode visibility = parsed.attribute("metadata", "blockVisibility");
        if (visibility == null) {
            return content;
        }
        if (visibility.isBoolean() && !visibility.booleanValue()) {
            return "";
        }
        if (!Supports.hasSupport(typeSupports.get(), FEATURE, true)) {
            return content;
        }
        if (!visibility.isContainerNode() || visibility.isEmpty()) {
            return content;
        }
        JsonNode viewport = visibility.isObject() ? visibility.get("viewport") : null;
        if (viewport == null || !viewport.isContainerNode() || viewport.isEmpty() || !viewport.isObject()) {
            return content;
        }
        Map<String, String> queries = new LinkedHashMap<>();
        viewports
                .of(SettingsSnapshot.of(scope, settings).setting("viewport").orElse(null), true)
                .forEach((key, query) -> queries.put(key.substring(1), query));
        List<String> hidden = new ArrayList<>();
        for (Map.Entry<String, JsonNode> e : viewport.properties()) {
            JsonNode value = e.getValue();
            if (value.isBoolean() && !value.booleanValue() && queries.containsKey(e.getKey())) {
                hidden.add(e.getKey());
            }
        }
        if (hidden.isEmpty()) {
            return content;
        }
        Collections.sort(hidden);
        List<CssRuleEntry> rules = new ArrayList<>(hidden.size());
        StringBuilder classes = new StringBuilder();
        for (String size : hidden) {
            String name = CLASS_PREFIX + size;
            rules.add(CssRuleEntry.of("." + name, Map.of("display", "none !important"), queries.get(size)));
            if (classes.length() > 0) {
                classes.append(' ');
            }
            classes.append(name);
        }
        StyleEngine.stylesheetFromCssRules(
                rules,
                StylesheetOptions.defaults()
                        .withContext(scope.styleStores(), "block-supports")
                        .withPrettify(false));
        if (content.isEmpty()) {
            return content;
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag()) {
            return content;
        }
        processor.addClass(classes.toString());
        if ("IMG".equals(processor.getTag())) {
            processor.setAttribute("fetchpriority", "auto");
        }
        while (processor.nextTag("img")) {
            processor.setAttribute("fetchpriority", "auto");
        }
        return processor.getUpdatedHtml();
    }
}
