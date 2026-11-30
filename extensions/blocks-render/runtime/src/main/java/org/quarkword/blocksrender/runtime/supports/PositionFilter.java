package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpstyleengine.CssDeclarations;

/**
 * WordPress's {@code wp_render_position_support}: the sticky or fixed position of a block whose type supports
 * {@code position} and whose saved {@code style.position} is not PHP-empty.
 *
 * <p>Such a block always takes the next {@code wp_unique_id("wp-container-")} of the request, before its type is
 * looked at, so a type the theme does not allow still uses up a number. A type is allowed only when the theme's
 * {@code settings.position.sticky} (or {@code fixed}) is exactly {@code true}, and is compared exactly. An allowed
 * type gives the first tag the classes {@code wp-container-N} and {@code is-position-<type>}, and the
 * {@code block-supports} store one rule for {@code .wp-container-N}: each of {@code top}, {@code right},
 * {@code bottom} and {@code left} that is set, then {@code position} and {@code z-index:10}. The top offset is written
 * as {@code calc(<value> + var(--wp-admin--admin-bar--position-offset, 0px))}, the value as PHP interpolates it
 * ({@code "0"} and the integer {@code 0} as {@code 0px}); the other sides are kept when they are text, the style
 * engine's sanitiser being the only check when the store is printed.
 */
@ApplicationScoped
@Priority(SupportOrder.POSITION)
public class PositionFilter implements BlockOutputFilter {

    private static final Logger LOG = Logger.getLogger(PositionFilter.class);

    private static final List<String> POSITION = List.of("position");
    private static final List<String> SIDES = List.of("top", "right", "bottom", "left");
    private static final String STICKY = "sticky";
    private static final String FIXED = "fixed";
    private static final String STORE = "block-supports";

    private final GlobalSettings settings;
    private final TypeSupports supports = new TypeSupports();

    @Inject
    public PositionFilter(GlobalSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        Optional<JsonNode> typeSupports = supports.of(block.type());
        if (typeSupports.isEmpty() || !Supports.hasSupport(typeSupports.get(), POSITION, false)) {
            return content;
        }
        JsonNode position = at(parsed.attributes().get("style"), "position");
        if (Supports.phpEmpty(position)) {
            return content;
        }
        SettingsSnapshot snapshot = SettingsSnapshot.of(scope, settings);
        boolean sticky = isTrue(snapshot.setting("position", STICKY));
        boolean fixed = isTrue(snapshot.setting("position", FIXED));

        String className = scope.uniqueId("wp-container-");
        String selector = "." + className;
        JsonNode typeNode = at(position, "type");
        String type = typeNode != null && typeNode.isTextual() ? typeNode.textValue() : null;
        boolean allowed = (sticky && STICKY.equals(type)) || (fixed && FIXED.equals(type));
        if (!allowed) {
            return content;
        }

        // the rules WordPress gives wp_style_engine_get_stylesheet_from_css_rules share one selector, so they merge
        // into one entry of the block-supports store: the sides in order, then the position; only text values stay,
        // as the engine keeps them. The stylesheet that call returns is discarded by WordPress, so it is not built.
        CssDeclarations.Builder declarations = CssDeclarations.builder();
        for (String side : SIDES) {
            JsonNode value = at(position, side);
            if (value == null || value.isNull()) {
                continue;
            }
            if ("top".equals(side)) {
                declarations.add(
                        side, "calc(" + topValue(value) + " + var(--wp-admin--admin-bar--position-offset, 0px))");
            } else if (value.isTextual()) {
                declarations.add(side, value.textValue());
            }
        }
        declarations.add("position", type);
        declarations.add("z-index", "10");
        scope.styleStores().store(STORE).addRule(selector, declarations.build(), null);

        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag()) {
            return content;
        }
        processor.addClass(className);
        processor.addClass("is-position-" + type);
        return processor.getUpdatedHtml();
    }

    /** The top value as PHP interpolates it into the {@code calc()}: {@code "0"} and {@code 0} become {@code 0px}. */
    private static String topValue(JsonNode value) {
        if ((value.isTextual() && "0".equals(value.textValue()))
                || (value.isIntegralNumber()
                        && !value.isBigInteger()
                        && value.bigIntegerValue().signum() == 0)) {
            return "0px";
        }
        String text = PhpText.scalar(value);
        if (text == null) {
            // PHP's array to string conversion (a warning)
            LOG.debugf("wp_render_position_support: the top offset is an array");
            return "Array";
        }
        return text;
    }

    private static boolean isTrue(Optional<JsonNode> value) {
        return value.isPresent() && value.get().isBoolean() && value.get().booleanValue();
    }

    /** {@code node[key]} of an object, else {@code null} (PHP's {@code ??} on a string or list offset). */
    private static JsonNode at(JsonNode node, String key) {
        return node != null && node.isObject() ? node.get(key) : null;
    }
}
