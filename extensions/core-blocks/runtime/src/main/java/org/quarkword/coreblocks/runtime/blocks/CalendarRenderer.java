package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.core.SiteContext;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleOptions;
import org.quarkword.lib.wpstyleengine.StyleResult;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostArchives;
import org.quarkword.security.QuarkWordPrincipal;

/**
 * {@code core/calendar}, as WordPress's render callback writes it from {@code get_calendar} (see {@link CalendarTable}
 * for the table):
 *
 * <ul>
 *   <li>Without any published post of type {@code post} the block writes nothing, or, for a logged-in user,
 *       {@code <div>The calendar block is hidden because there are no published posts.</div>}. The check reads the
 *       posts once per request (D57).
 *   <li>The month is the request's: its {@code monthnum} and {@code year}, its {@code w} with {@code m}, its {@code m},
 *       else the current month in the site's time zone. The block's {@code month} and {@code year} replace the
 *       request's {@code monthnum} and {@code year} only when both are set and the permalink structure holds both
 *       {@code %year%} and {@code %monthnum%}. A REST request has no main query: only its query string's {@code w}
 *       is read there ({@code RenderContext.queryParameter}), as WordPress reads {@code $_GET['w']}.
 *   <li>The text and background colours go to the table, not the wrapper: a preset ({@code textColor},
 *       {@code backgroundColor}) as its class names, else the custom value of {@code style.color} through the style
 *       engine, its declaration in a {@code style} attribute right after {@code <table}; a link colour adds
 *       {@code has-link-color}. A custom value that would add a CSS declaration counts as absent (D58).
 *   <li>The week starts on the {@code start_of_week} option's day, read as PHP's {@code (int)}; a value so large that
 *       PHP's integer arithmetic overflows counts as Sunday (D63).
 * </ul>
 *
 * The table is kept for the rest of the request by the month it shows, as WordPress keeps it in its object cache for
 * the request; a post saved, trashed, restored or deleted in the request, and a new {@code start_of_week} or
 * {@code gmt_offset}, forget it ({@link CalendarCacheWrites}).
 */
@ApplicationScoped
public class CalendarRenderer implements BlockRenderer {

    static final String NAME = "core/calendar";

    static final String NO_POSTS = "<div>The calendar block is hidden because there are no published posts.</div>";

    private static final StyleOptions STYLE = StyleOptions.defaults().withConvertVarsToClassnames(true);

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final PostArchives archives;
    private final LinkBuilder links;
    private final SiteContext site;
    private final QuarkWordClock clock;
    private final CalendarCacheWrites writes;
    private final Instance<CurrentIdentityAssociation> identities;

    @Inject
    public CalendarRenderer(
            BlockRenders renders,
            BlockWrapper wrapper,
            PostArchives archives,
            LinkBuilder links,
            SiteContext site,
            QuarkWordClock clock,
            CalendarCacheWrites writes,
            Instance<CurrentIdentityAssociation> identities) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.archives = Objects.requireNonNull(archives, "archives");
        this.links = Objects.requireNonNull(links, "links");
        this.site = Objects.requireNonNull(site, "site");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.writes = Objects.requireNonNull(writes, "writes");
        this.identities = Objects.requireNonNull(identities, "identities");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        RenderScope scope = renders.scope();
        boolean cached = Arc.container().requestContext().isActive();
        if (cached) {
            // the request's writes from now on forget what the calendar keeps
            writes.watch();
        }
        CalendarCache cache = CalendarCache.of(scope);
        if (!cache.hasPosts(() -> archives.hasPublishedPosts("post"), cached)) {
            return loggedIn() ? NO_POSTS : "";
        }
        Optional<MainQuery> main = scope.mainQuery();
        JsonNode[] values = {queryVar(main, "monthnum"), queryVar(main, "year")};
        String structure = site.options().string("permalink_structure", "");
        if (structure.contains("%monthnum%") && structure.contains("%year%")) {
            JsonNode month = attributes.get("month");
            JsonNode yearAttribute = attributes.get("year");
            if (month != null && !month.isNull() && yearAttribute != null && !yearAttribute.isNull()) {
                values = new JsonNode[] {month, yearAttribute};
            }
        }
        JsonNode monthnum = values[0];
        JsonNode year = values[1];
        String m = main.flatMap(query -> query.queryVar("m"))
                .map(CalendarRenderer::digits)
                .orElse("");
        // the query string's w: the page's, or, in a REST request (which has no main query), the REST request's
        long w = main.isPresent()
                ? week(main.get().get().get("w"))
                : week(scope.renderContext().queryParameter("w").orElse(null));
        List<String> key = List.of(m, keyText(monthnum), keyText(year), Long.toString(w));
        String table = cache.table(
                key,
                () -> {
                    LocalDate today = LocalDate.ofInstant(clock.now(), site.zone());
                    return CalendarTable.month(monthnum, year, w, m, today)
                            .or(() -> CalendarTable.month(
                                    MissingNode.getInstance(), MissingNode.getInstance(), w, m, today))
                            .map(shown -> CalendarTable.markup(
                                    shown, weekBegins(), today, CalendarTable.Reads.of(archives, links)))
                            .orElse("");
                },
                cached);
        return "<div " + wrapper.attributes() + ">" + coloured(table, attributes) + "</div>";
    }

    /** The table with the block's colours: the inline style after {@code <table}, the class names after its class. */
    static String coloured(String table, ObjectNode attributes) {
        JsonNode style = attributes.get("style");
        JsonNode color = style != null && style.isObject() ? style.get("color") : null;
        ObjectNode colors = JsonNodeFactory.instance.objectNode();
        colors.set("text", color(attributes.get("textColor"), color, "text"));
        colors.set("background", color(attributes.get("backgroundColor"), color, "background"));
        ObjectNode styles = JsonNodeFactory.instance.objectNode();
        styles.set("color", colors);
        StyleResult result = StyleEngine.getStyles(styles, STYLE);
        String inline = result.css().isEmpty() ? "" : " style=\"" + Kses.escAttr(result.css()) + "\"";
        String classes = result.classnames().isEmpty() ? "" : " " + Kses.escAttr(result.classnames());
        if (linkColor(style)) {
            classes += " has-link-color";
        }
        return table.replace("<table", "<table" + inline)
                .replace("class=\"wp-calendar-table", "class=\"wp-calendar-table" + classes);
    }

    /**
     * The colour of one kind: the preset's {@code var:preset|color|<slug>} when the block names one, else the custom
     * value of {@code style.color.<kind>} as it is; null when there is none, or when the custom value would end its
     * declaration and start another (D58).
     */
    private static JsonNode color(JsonNode preset, JsonNode custom, String kind) {
        if (preset != null && !preset.isNull() && !preset.isMissingNode()) {
            return TextNode.valueOf("var:preset|color|" + PhpValues.phpString(preset));
        }
        JsonNode value = custom != null && custom.isObject() ? custom.get(kind) : null;
        if (value == null) {
            return null;
        }
        if (value.isTextual() && !CssValues.staysOneDeclaration(value.textValue())) {
            return null;
        }
        return value;
    }

    /** Whether the block sets {@code style.elements.link.color.text}, as PHP's {@code isset} sees it. */
    private static boolean linkColor(JsonNode style) {
        JsonNode node = style;
        for (String key : new String[] {"elements", "link", "color", "text"}) {
            if (node == null || !node.isObject()) {
                return false;
            }
            node = node.get(key);
        }
        return node != null && !node.isNull();
    }

    /**
     * PHP's {@code (int)} of the {@code start_of_week} option ({@code false}, so 0, when it is missing); a value whose
     * week arithmetic would overflow PHP's integers counts as 0 (Sunday).
     */
    private long weekBegins() {
        long value = PhpValues.toLong(site.options().get("start_of_week").orElse(null));
        return value > Long.MAX_VALUE - 7 || value < Long.MIN_VALUE + 7 ? 0 : value;
    }

    /** A month value as the cache key holds it: PHP's text of it, empty when it is absent. */
    private static String keyText(JsonNode value) {
        return value.isMissingNode() ? "" : PhpValues.phpString(value);
    }

    /** The main query's variable {@code name} as WordPress's global holds it; absent without a main query. */
    private static JsonNode queryVar(Optional<MainQuery> main, String name) {
        return main.flatMap(query -> query.queryVar(name))
                .<JsonNode>map(TextNode::valueOf)
                .orElse(MissingNode.getInstance());
    }

    /** PHP's {@code (int) $_GET['w']}: a text by its leading number, a list 1 unless empty; 0 when absent. */
    static long week(Object value) {
        if (value instanceof String text) {
            return PhpValues.toLong(TextNode.valueOf(text));
        }
        if (value instanceof Map<?, ?> list) {
            return list.isEmpty() ? 0 : 1;
        }
        return 0;
    }

    /** The digits of {@code m}, as WordPress keeps them. */
    private static String digits(String m) {
        StringBuilder out = new StringBuilder(m.length());
        for (int i = 0; i < m.length(); i++) {
            char c = m.charAt(i);
            if (c >= '0' && c <= '9') {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** Whether the viewer is a logged-in user. */
    private boolean loggedIn() {
        if (!Arc.container().requestContext().isActive() || !identities.isResolvable()) {
            return false;
        }
        SecurityIdentity identity = identities.get().getIdentity();
        return identity != null
                && !identity.isAnonymous()
                && QuarkWordPrincipal.of(identity).isPresent();
    }

    /**
     * What the calendar keeps for one request: whether the site has a published post, and each table by the month
     * values it was made for. One per request, a slot of its render scope.
     */
    static final class CalendarCache {

        private final Map<List<String>, String> tables = new HashMap<>();

        private Boolean hasPosts;

        static CalendarCache of(RenderScope scope) {
            return Objects.requireNonNull(scope, "scope").slot(CalendarCache.class, CalendarCache::new);
        }

        boolean hasPosts(BooleanSupplier read, boolean keep) {
            if (hasPosts == null || !keep) {
                hasPosts = read.getAsBoolean();
            }
            return hasPosts;
        }

        String table(List<String> key, Supplier<String> make, boolean keep) {
            if (!keep) {
                return make.get();
            }
            String kept = tables.get(key);
            if (kept == null) {
                kept = make.get();
                tables.put(key, kept);
            }
            return kept;
        }

        /** Forgets every table. */
        void forgetTables() {
            tables.clear();
        }

        /** Forgets every table and whether the site has a published post. */
        void forget() {
            tables.clear();
            hasPosts = null;
        }
    }
}
