package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.GalleryQuery;
import org.quarkword.blocksrender.RenderMedia.ImageSource;
import org.quarkword.blocksrender.RenderMedia.MediaTrack;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.UrlOptions;
import org.quarkword.core.OptionStore;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.coreblocks.PlaylistTemplates;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpshortcode.Shortcode;
import org.quarkword.lib.wpshortcode.ShortcodeAttributes;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostSnapshot;

/**
 * WordPress's {@code [playlist]} shortcode, {@code wp_playlist_shortcode}: the audio (or, for any other {@code type},
 * video) attachments an {@code ids} (or {@code include}) list names, or the children of a post (by default the
 * current one), as WordPress's player markup with a {@code <noscript>} list of links and the tracks as JSON. Without
 * JavaScript only the empty player and the links show; the player itself comes from WordPress's scripts.
 *
 * <p>The children of a post are shown only to a viewer with {@code read_post} on it (so never to a logged-out
 * visitor, as in WordPress) and only when its password is not required for the request. A post of another site, or
 * one the viewer may not see, shows nothing. An {@code id} names a post only when it is an integer above 0 or a text of
 * ASCII digits, and an {@code ids} list naming no id shows nothing, so a garbled value never lists attachments of the
 * whole site.
 *
 * <p>The first playlist of a request that shows tracks queues the style {@code wp-mediaelement} and the script
 * {@code wp-playlist} and adds WordPress's playlist templates ({@link PlaylistTemplates}) to the footer, once; the
 * mark is a slot of the request's render scope. The track JSON is written as WordPress's {@code wp_json_encode} with
 * {@code JSON_HEX_TAG | JSON_UNESCAPED_SLASHES} writes it: {@code <} and {@code >} as <code>&#92;u003C</code> and
 * <code>&#92;u003E</code>, so no title closes the script. There is no {@code post_playlist} filter and no feed form.
 */
@ApplicationScoped
public class PlaylistShortcode implements ShortcodeProvider {

    static final String NAME = "playlist";

    /** WordPress's padding and border around the player, taken off the theme's content width. */
    private static final int OUTER = 22;

    private static final int DEFAULT_WIDTH = 640;
    private static final int DEFAULT_HEIGHT = 360;
    private static final int ICON_WIDTH = 48;
    private static final int ICON_HEIGHT = 64;
    private static final String ICONS = "/wp-includes/images/media/";

    /** The orderby keys WordPress's query knows, with the key each sorts by; {@code null} for a key with no order here. */
    private static final Map<String, OrderKey> KEYS = keys();

    private final BlockRenders renders;
    private final RenderMedia media;
    private final ThemeSupports theme;
    private final PostPermissions permissions;
    private final RenderChains chains;
    private final PlaylistTemplates templates;
    private final OptionStore options;

    @Inject
    public PlaylistShortcode(
            BlockRenders renders,
            RenderMedia media,
            ThemeSupports theme,
            PostPermissions permissions,
            RenderChains chains,
            PlaylistTemplates templates,
            OptionStore options) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.media = Objects.requireNonNull(media, "media");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.permissions = Objects.requireNonNull(permissions, "permissions");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.templates = Objects.requireNonNull(templates, "templates");
        this.options = Objects.requireNonNull(options, "options");
    }

    @Override
    public Map<String, ShortcodeHandler> shortcodes() {
        return Map.of(NAME, (shortcode, context) -> render(shortcode));
    }

    /** The scope's mark that the playlist's scripts, style and templates are queued for this request. */
    private static final class Loaded {
        boolean loaded;
    }

    /** The shortcode's markup in the current render scope; {@code ""} when it shows no track. */
    String render(Shortcode shortcode) {
        Objects.requireNonNull(shortcode, "shortcode");
        RenderScope scope = renders.scope();
        ShortcodeAttributes attributes = shortcode.attributes();

        String ids = attributes.get("ids").orElse(null);
        boolean listed = !phpEmpty(ids);
        String orderby = attributes.get("orderby").orElse(null);
        if (listed && phpEmpty(orderby)) {
            orderby = "post__in";
        } else if (orderby == null) {
            orderby = "menu_order ID";
        }
        String include = listed ? ids : attributes.get("include").orElse("");
        String order = attributes.get("order").orElse("ASC");
        String type = "audio".equals(attributes.get("type").orElse("audio")) ? "audio" : "video";
        String style = attributes.get("style").orElse("light");

        List<MediaTrack> tracks;
        if (!phpEmpty(include)) {
            List<Long> found = new ArrayList<>();
            for (long id : idList(include)) {
                if (id > 0) {
                    found.add(id);
                }
            }
            if (found.isEmpty()) {
                // WordPress queries with no list (attachments of the whole site) or with only 0 (none)
                return "";
            }
            tracks = media.mediaTracks(
                    new GalleryQuery(Optional.of(found), 0, List.of(), order(orderby, order, true), false, false),
                    type);
        } else {
            long parent = attributes
                    .get("id")
                    .map(id -> PhpValues.positiveId(TextNode.valueOf(id)))
                    .orElseGet(() -> scope.currentPost()
                            .map(RenderPost::id)
                            .map(PostId::value)
                            .orElse(0L));
            if (parent <= 0 || !readable(scope, parent)) {
                return "";
            }
            List<Long> excluded = new ArrayList<>();
            String exclude = attributes.get("exclude").orElse("");
            if (!phpEmpty(exclude)) {
                for (long id : idList(exclude)) {
                    if (id > 0) {
                        excluded.add(id);
                    }
                }
            }
            tracks = media.mediaTracks(
                    new GalleryQuery(Optional.empty(), parent, excluded, order(orderby, order, false), false, false),
                    type);
        }
        if (tracks.isEmpty()) {
            return "";
        }

        OptionalInt contentWidth = theme.contentWidth();
        boolean themed = contentWidth.isPresent() && contentWidth.getAsInt() != 0;
        long themeWidth = themed ? (long) contentWidth.getAsInt() - OUTER : DEFAULT_WIDTH;
        JsonNode themeHeight = themed
                ? DoubleNode.valueOf(round(DEFAULT_HEIGHT * themeWidth / (double) DEFAULT_WIDTH))
                : LongNode.valueOf(DEFAULT_HEIGHT);

        ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.put("type", type);
        data.put("tracklist", validateBoolean(attributes.get("tracklist")));
        data.put("tracknumbers", validateBoolean(attributes.get("tracknumbers")));
        data.put("images", validateBoolean(attributes.get("images")));
        data.put("artists", validateBoolean(attributes.get("artists")));
        boolean images = attributes.get("images").map(v -> !phpEmpty(v)).orElse(true);
        String iconBase = null;
        StringBuilder links = new StringBuilder();
        var list = data.putArray("tracks");
        for (MediaTrack track : tracks) {
            ObjectNode item = list.addObject();
            String url = track.fileUrl();
            item.set("src", url.isEmpty() ? BooleanNode.FALSE : TextNode.valueOf(url));
            // the stored type (README D30); WordPress reads the file URL's extension
            item.set("type", url.isEmpty() ? BooleanNode.FALSE : TextNode.valueOf(track.mimeType()));
            item.put("title", track.title());
            item.put("caption", track.caption());
            item.put("description", track.description());
            item.set("meta", track.meta());
            if (track.hasMetadata() && type.equals("video")) {
                long width;
                long height;
                // a stored width or height that is not an integer is none here (README D29); WordPress uses it
                if (nonZero(track.width()) && nonZero(track.height())) {
                    width = track.width().getAsInt();
                    height = track.height().getAsInt();
                    themeHeight = DoubleNode.valueOf(round(height * themeWidth / (double) width));
                } else {
                    width = DEFAULT_WIDTH;
                    height = DEFAULT_HEIGHT;
                }
                ObjectNode dimensions = item.putObject("dimensions");
                dimensions.putObject("original").put("width", width).put("height", height);
                ObjectNode resized = dimensions.putObject("resized");
                resized.put("width", themeWidth);
                resized.set("height", themeHeight);
            }
            if (images) {
                if (track.thumbnailId() != 0) {
                    track.image().ifPresent(image -> item.set("image", source(image)));
                    track.thumb().ifPresent(thumb -> item.set("thumb", source(thumb)));
                } else {
                    if (iconBase == null) {
                        iconBase = iconBase(scope.renderContext());
                    }
                    // the stored type's kind (README D30); WordPress reads the stored file's extension first
                    String icon = iconBase + (track.mimeType().startsWith("video/") ? "video" : "audio") + ".svg";
                    item.set("image", icon(icon));
                    item.set("thumb", icon(icon));
                }
            }
            links.append("<li>").append(track.link()).append("</li>");
        }

        Loaded loaded = scope.slot(Loaded.class, Loaded::new);
        if (!loaded.loaded) {
            loaded.loaded = true;
            scope.assets().enqueueStyle("wp-mediaelement");
            scope.assets().enqueueScript("wp-playlist");
            templates.html().ifPresent(scope.assets()::addFooterMarkup);
        }

        String json = PhpJsonEncode.tryEncode(data)
                .map(PlaylistShortcode::hexTagUnescapedSlashes)
                .orElse("");
        StringBuilder out = new StringBuilder();
        out.append("<div class=\"wp-playlist wp-")
                .append(type)
                .append("-playlist wp-playlist-")
                .append(Kses.escAttr(style))
                .append("\">\n\t");
        if (type.equals("audio")) {
            out.append("\t\t<div class=\"wp-playlist-current-item\"></div>\n\t");
        }
        out.append("\t<")
                .append(type)
                .append(" controls=\"controls\" preload=\"none\" width=\"")
                .append(themeWidth)
                .append("\"\n\t\t");
        if (type.equals("video")) {
            out.append(" height=\"").append(phpInt(themeHeight)).append('"');
        }
        out.append("\t></")
                .append(type)
                .append(">\n\t<div class=\"wp-playlist-next\"></div>\n\t<div class=\"wp-playlist-prev\"></div>\n"
                        + "\t<noscript>\n\t<ol>\n\t\t")
                .append(links)
                .append("\t</ol>\n\t</noscript>\n\t<script type=\"application/json\" class=\"wp-playlist-script\">")
                .append(json)
                .append("</script>\n</div>\n\t");
        return out.toString();
    }

    /**
     * Whether the viewer may see the children of {@code parent}: it is a post of this site the viewer may see, on
     * which the viewer has {@code read_post}, and whose password, if it has one, the request gave.
     */
    private boolean readable(RenderScope scope, long parent) {
        Optional<PostSnapshot> post = scope.post(PostId.of(parent));
        return post.isPresent() && permissions.can("read_post", post.get()) && !chains.passwordRequired(post.get());
    }

    /** {@code includes_url('images/media/')}: the site URL with the request's scheme, then the icons' folder. */
    private String iconBase(RenderContext context) {
        String siteurl = options.find(context.site(), "siteurl")
                .filter(JsonNode::isTextual)
                .map(JsonNode::textValue)
                .orElse("");
        return UrlOptions.withScheme(UrlOptions.untrailingslashit(siteurl), context.secure()) + ICONS;
    }

    private static ObjectNode source(ImageSource image) {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        node.put("src", image.url());
        node.put("width", image.width());
        node.put("height", image.height());
        return node;
    }

    private static ObjectNode icon(String url) {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        node.put("src", url);
        node.put("width", ICON_WIDTH);
        node.put("height", ICON_HEIGHT);
        return node;
    }

    private static boolean nonZero(OptionalInt value) {
        return value.isPresent() && value.getAsInt() != 0;
    }

    /** PHP's {@code round}: the nearest integer, halves away from zero, of the double's exact value. */
    static double round(double value) {
        if (!Double.isFinite(value)) {
            return value;
        }
        double rounded = new BigDecimal(value).setScale(0, RoundingMode.HALF_UP).doubleValue();
        return rounded == 0 && value < 0 ? -0.0 : rounded;
    }

    /** PHP's {@code (int)} of the player height, a whole number here. */
    private static long phpInt(JsonNode height) {
        return height.isIntegralNumber() ? height.longValue() : (long) height.doubleValue();
    }

    /**
     * WordPress's {@code wp_validate_boolean} of an attribute, {@code true} when it is absent: {@code false} for
     * {@code ""}, {@code "0"} and {@code false} in any ASCII case; {@code true} otherwise.
     */
    static boolean validateBoolean(Optional<String> value) {
        if (value.isEmpty()) {
            return true;
        }
        String text = value.get();
        return !phpEmpty(text) && !asciiLower(text).equals("false");
    }

    /**
     * The JSON {@link PhpJsonEncode} writes, as {@code JSON_HEX_TAG | JSON_UNESCAPED_SLASHES} writes it: {@code \/}
     * as {@code /}, and {@code <} and {@code >} (only ever inside a string) as <code>&#92;u003C</code> and
     * <code>&#92;u003E</code>.
     */
    static String hexTagUnescapedSlashes(String json) {
        StringBuilder out = new StringBuilder(json.length() + 16);
        int n = json.length();
        for (int i = 0; i < n; i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < n) {
                char next = json.charAt(i + 1);
                if (next == '/') {
                    out.append('/');
                } else {
                    out.append(c).append(next);
                }
                i++;
            } else if (c == '<') {
                out.append("\\u003C");
            } else if (c == '>') {
                out.append("\\u003E");
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** PHP's {@code empty()} of a string: {@code ""} or {@code "0"}. */
    private static boolean phpEmpty(String text) {
        return text == null || text.isEmpty() || text.equals("0");
    }

    /**
     * WordPress's {@code wp_parse_id_list}: the pieces between runs of commas and white space (space, tab, line feed,
     * vertical tab, form feed, carriage return), each as {@code absint} reads it (PHP's {@code (int)} of the text,
     * then its absolute value; -1 for the one integer that has none), duplicates dropped, in first-seen order.
     */
    static List<Long> idList(String text) {
        Set<Long> ids = new LinkedHashSet<>();
        int n = text.length();
        int i = 0;
        while (i < n) {
            while (i < n && isListSeparator(text.charAt(i))) {
                i++;
            }
            int start = i;
            while (i < n && !isListSeparator(text.charAt(i))) {
                i++;
            }
            if (i > start) {
                long value = PhpValues.toLong(TextNode.valueOf(text.substring(start, i)));
                ids.add(value == Long.MIN_VALUE ? -1 : Math.abs(value));
            }
        }
        return new ArrayList<>(ids);
    }

    private static boolean isListSeparator(char c) {
        return c == ',' || c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
    }

    /**
     * The order of WordPress's attachment query for {@code orderby} and {@code order}: {@code none} alone orders
     * nothing; {@code post__in} alone orders by the id list ({@code list}); {@code post__in} without one,
     * {@code post_parent__in} or {@code post_name__in} alone order by date ascending; otherwise the value is
     * URL-decoded ({@code +} and {@code %20} are spaces) and split on spaces into the keys WordPress knows
     * (case-sensitive, with their {@code post_} forms), each in the direction ({@code ASC} in any ASCII case, anything
     * else descending), unknown ones skipped, and by date when none is known. Rows that tie come by id, as
     * WordPress's database gives them. This is the gallery shortcode's reading of the same arguments.
     */
    static List<PostOrder> order(String orderby, String order, boolean list) {
        boolean ascending = asciiLower(order).equals("asc");
        List<PostOrder> keys = new ArrayList<>();
        if ("post__in".equals(orderby) && list) {
            keys.add(new PostOrder(OrderKey.POST_IN, true));
        } else if ("post__in".equals(orderby) || "post_parent__in".equals(orderby) || "post_name__in".equals(orderby)) {
            keys.add(new PostOrder(OrderKey.DATE, true));
        } else if (!"none".equals(orderby)) {
            boolean known = false;
            String decoded = urldecode(orderby);
            int n = decoded.length();
            int i = 0;
            while (i < n) {
                while (i < n && decoded.charAt(i) == ' ') {
                    i++;
                }
                int start = i;
                while (i < n && decoded.charAt(i) != ' ') {
                    i++;
                }
                if (i == start) {
                    continue;
                }
                String token = decoded.substring(start, i);
                if ("post__in".equals(token)) {
                    if (list) {
                        keys.add(new PostOrder(OrderKey.POST_IN, ascending));
                        known = true;
                    }
                } else if (KEYS.containsKey(token)) {
                    known = true;
                    OrderKey key = KEYS.get(token);
                    if (key != null) {
                        keys.add(new PostOrder(key, ascending));
                    }
                }
            }
            if (!known) {
                keys.add(new PostOrder(OrderKey.DATE, ascending));
            }
        }
        keys.add(new PostOrder(OrderKey.ID, true));
        return keys;
    }

    /** PHP 8's {@code strtolower}: ASCII letters only. */
    private static String asciiLower(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return out.toString();
    }

    /**
     * PHP's {@code urldecode}: {@code +} is a space and {@code %} with two hex digits the byte they name (kept as the
     * character of that value, which no key holds); any other {@code %} stays.
     */
    static String urldecode(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (c == '+') {
                out.append(' ');
            } else if (c == '%' && i + 2 < n && hex(text.charAt(i + 1)) >= 0 && hex(text.charAt(i + 2)) >= 0) {
                out.append((char) (hex(text.charAt(i + 1)) * 16 + hex(text.charAt(i + 2))));
                i += 2;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static int hex(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        return c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
    }

    private static Map<String, OrderKey> keys() {
        Map<String, OrderKey> keys = new LinkedHashMap<>();
        keys.put("ID", OrderKey.ID);
        keys.put("menu_order", OrderKey.MENU_ORDER);
        keys.put("comment_count", null);
        keys.put("rand", null);
        Map<String, OrderKey> named = new LinkedHashMap<>();
        named.put("author", OrderKey.AUTHOR);
        named.put("title", OrderKey.TITLE);
        named.put("name", OrderKey.NAME);
        named.put("type", OrderKey.TYPE);
        named.put("date", OrderKey.DATE);
        named.put("modified", OrderKey.MODIFIED);
        named.put("parent", OrderKey.PARENT);
        named.forEach((name, key) -> {
            keys.put(name, key);
            keys.put("post_" + name, key);
        });
        return Collections.unmodifiableMap(keys);
    }
}
