package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.ViewportMediaQueries;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * WordPress's {@code render_block} filter of the navigation at priority 11, after every block support: it carries the
 * navigation's responsive layout and states classes to the lists inside it, which repeat the navigation's look.
 *
 * <ol>
 *   <li><b>Per-breakpoint layout.</b> For each of the theme's viewport breakpoints in order ({@code @mobile}, then
 *       {@code @tablet}; {@link ViewportMediaQueries}, without the desktop one) whose saved {@code style.<breakpoint>}
 *       holds a {@code layout} that is a non-empty object or list, the saved {@code layout} (when it is an object)
 *       merged with that one, the breakpoint's keys winning, gives five custom properties, stored in the
 *       {@code block-supports} styles under
 *       {@code .wp-block-navigation.C,.wp-block-navigation.wp-block-navigation__container.C} in the breakpoint's media
 *       query. {@code C} is {@code wp-block-navigation-<n>}, taken from the request's {@code wp_unique_id} sequence
 *       once, at the first such breakpoint.
 *   <li><b>Classes.</b> {@code C} is added to the navigation's own element. Then each later element whose class
 *       holds {@code wp-block-navigation__container} gets {@code C} and the navigation's states class: the first
 *       {@code wp-states-<8 lowercase hex digits>} in the navigation's own class, bounded by a character that is not an
 *       ASCII letter, digit or underscore or by an end (the states class is not added to an element whose class holds
 *       one such already, the same or another). The walk stops at the first element whose class holds
 *       {@code wp-block-navigation} but not the container class (a nested navigation).
 * </ol>
 *
 * Without either class the markup is returned unchanged; markup that is empty (a navigation that writes nothing) is
 * not looked at and takes no id.
 */
@ApplicationScoped
@ForBlock(NavigationRenderer.NAME)
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 11)
public class NavigationContainerFilter implements BlockOutputFilter {

    static final String CLASS_PREFIX = "wp-block-navigation-";
    static final String CONTAINER = "wp-block-navigation__container";
    static final String NAVIGATION = "wp-block-navigation";
    static final String STATES_PREFIX = "wp-states-";

    private static final String STORE = "block-supports";
    private static final int STATES_DIGITS = 8;

    private static final Map<String, String> JUSTIFICATIONS = Map.of(
            "left", "flex-start",
            "right", "flex-end",
            "center", "center",
            "space-between", "space-between");

    private final ViewportMediaQueries viewports;

    @Inject
    public NavigationContainerFilter(ViewportMediaQueries viewports) {
        this.viewports = Objects.requireNonNull(viewports, "viewports");
    }

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (content.isEmpty()) {
            return content;
        }
        String layoutClass = storeLayouts(parsed, scope);
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag()) {
            return content;
        }
        String states = statesClass(processor.getAttribute("class"));
        if (layoutClass == null && states == null) {
            return content;
        }
        if (layoutClass != null) {
            processor.addClass(layoutClass);
        }
        while (processor.nextTag()) {
            if (processor.hasClass(CONTAINER)) {
                if (layoutClass != null) {
                    processor.addClass(layoutClass);
                }
                if (states != null && statesClass(processor.getAttribute("class")) == null) {
                    processor.addClass(states);
                }
            } else if (processor.hasClass(NAVIGATION)) {
                break;
            }
        }
        return processor.getUpdatedHtml();
    }

    /**
     * The layout properties of each breakpoint with a layout, stored in the request's {@code block-supports} styles,
     * and the class they are stored under; null when no breakpoint has a layout.
     */
    private String storeLayouts(Block parsed, RenderScope scope) {
        JsonNode style = parsed.attribute("style");
        if (style == null
                || !style.isObject()
                || !hasLayout(style.get("@mobile")) && !hasLayout(style.get("@tablet"))) {
            return null;
        }
        JsonNode base = parsed.attribute("layout");
        String className = null;
        List<CssRuleEntry> entries = new ArrayList<>(2);
        for (Map.Entry<String, String> query : viewports.current(false).entrySet()) {
            JsonNode breakpoint = style.get(query.getKey());
            if (!hasLayout(breakpoint)) {
                continue;
            }
            if (className == null) {
                className = scope.uniqueId(CLASS_PREFIX);
            }
            entries.add(CssRuleEntry.of(
                    "." + NAVIGATION + "." + className + ",." + NAVIGATION + "." + CONTAINER + "." + className,
                    properties(base, breakpoint.get("layout")),
                    query.getValue()));
        }
        if (className == null) {
            return null;
        }
        StyleEngine.stylesheetFromCssRules(
                entries,
                StylesheetOptions.defaults()
                        .withContext(scope.styleStores(), STORE)
                        .withPrettify(false));
        return className;
    }

    /** Whether {@code breakpoint} is an object whose {@code layout} is a non-empty object or list. */
    private static boolean hasLayout(JsonNode breakpoint) {
        if (breakpoint == null || !breakpoint.isObject()) {
            return false;
        }
        JsonNode layout = breakpoint.get("layout");
        return layout != null && layout.isContainerNode() && !layout.isEmpty();
    }

    /**
     * The five layout properties of {@code base} (counted only when it is an object) merged with {@code viewport}:
     * the justification of {@code justifyContent} ({@code left}, {@code right}, {@code center} and
     * {@code space-between}; anything else as {@code left}), the direction of {@code orientation} ({@code vertical}
     * a column, anything else a row), the wrap of {@code flexWrap} ({@code nowrap}, anything else {@code wrap}), and
     * the main and cross axis alignment that follow from them.
     */
    private static Map<String, String> properties(JsonNode base, JsonNode viewport) {
        String justifyContent = merged(base, viewport, "justifyContent");
        String justification = justifyContent == null ? null : JUSTIFICATIONS.get(justifyContent);
        if (justification == null) {
            justification = "flex-start";
        }
        boolean vertical = "vertical".equals(merged(base, viewport, "orientation"));
        boolean nowrap = "nowrap".equals(merged(base, viewport, "flexWrap"));
        String justify;
        String align;
        if (vertical) {
            justify = justification.equals("flex-start") ? "initial" : justification;
            align = justification.equals("center") || justification.equals("flex-end") ? justification : "flex-start";
        } else {
            justify = justification;
            align = "center";
        }
        Map<String, String> out = new LinkedHashMap<>();
        out.put("--navigation-layout-justification-setting", justification);
        out.put("--navigation-layout-direction", vertical ? "column" : "row");
        out.put("--navigation-layout-wrap", nowrap ? "nowrap" : "wrap");
        out.put("--navigation-layout-justify", justify);
        out.put("--navigation-layout-align", align);
        return out;
    }

    /**
     * The text of {@code key} in {@code viewport} when it has the key (even as null), else in {@code base} when that
     * is an object; null when the value found is not text.
     */
    private static String merged(JsonNode base, JsonNode viewport, String key) {
        JsonNode value;
        if (viewport.isObject() && viewport.has(key)) {
            value = viewport.get(key);
        } else if (base != null && base.isObject()) {
            value = base.get(key);
        } else {
            value = null;
        }
        return value != null && value.isTextual() ? value.textValue() : null;
    }

    /**
     * The first {@code wp-states-} followed by 8 lowercase hex digits in {@code className}, with a character that is
     * not an ASCII letter, digit or underscore (or an end) on each side; null when there is none.
     */
    static String statesClass(String className) {
        if (className == null) {
            return null;
        }
        int length = STATES_PREFIX.length() + STATES_DIGITS;
        int from = 0;
        while (true) {
            int at = className.indexOf(STATES_PREFIX, from);
            if (at < 0 || at + length > className.length()) {
                return null;
            }
            if ((at == 0 || !word(className.charAt(at - 1)))
                    && hexDigits(className, at + STATES_PREFIX.length())
                    && (at + length == className.length() || !word(className.charAt(at + length)))) {
                return className.substring(at, at + length);
            }
            from = at + 1;
        }
    }

    private static boolean hexDigits(String text, int from) {
        for (int i = from; i < from + STATES_DIGITS; i++) {
            char c = text.charAt(i);
            if (!(c >= '0' && c <= '9' || c >= 'a' && c <= 'f')) {
                return false;
            }
        }
        return true;
    }

    private static boolean word(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_';
    }
}
