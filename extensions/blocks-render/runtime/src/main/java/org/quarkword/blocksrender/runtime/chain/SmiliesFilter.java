package org.quarkword.blocksrender.runtime.chain;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.blocksrender.runtime.CachedOptionReads;
import org.quarkword.blocksrender.runtime.UrlOptions;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.OptionStore;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.WordPressPriority;
import org.quarkword.core.runtime.RequestOptionCache;
import org.quarkword.lib.wpformatting.Smilies;

/**
 * WordPress's {@code convert_smilies} on {@code the_content}, priority 20, last: smiley codes become their emoji or
 * an image under {@code siteurl/wp-includes/images/smilies/} when the site's {@code use_smilies} option is truthy
 * (a missing option counts as WordPress's default, on). The site URL takes the rendering's scheme, {@code https} when
 * the rendering is served over HTTPS and {@code http} otherwise, whatever its stored scheme. The options are read for
 * the context's site.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 20 - 0)
public class SmiliesFilter implements ContentFilter {

    private static final String IMAGES = "/wp-includes/images/smilies/";
    private static final int CACHED_BASES = 64;

    private final CachedOptionReads options;
    private final Map<String, Smilies> byBase = new ConcurrentHashMap<>();

    /** Reading the store on every call. */
    public SmiliesFilter(OptionStore options) {
        this.options = new CachedOptionReads(options, null);
    }

    /** Reading through the request's option cache in a request. */
    @Inject
    public SmiliesFilter(OptionStore options, Instance<RequestOptionCache> cache) {
        this.options = new CachedOptionReads(options, cache);
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        Objects.requireNonNull(html, "html");
        Objects.requireNonNull(ctx, "ctx");
        SiteId site = ctx.site();
        if (!options.find(site, "use_smilies").map(SmiliesFilter::truthy).orElse(true)) {
            return html;
        }
        String base =
                imageBase(options.find(site, "siteurl").map(SmiliesFilter::text).orElse(""), ctx.secure());
        Smilies smilies = byBase.get(base);
        if (smilies == null) {
            if (byBase.size() >= CACHED_BASES) {
                byBase.clear();
            }
            smilies = byBase.computeIfAbsent(
                    base, raw -> Smilies.builder().rawImageBaseUrl(raw).build());
        }
        return smilies.apply(html);
    }

    /**
     * {@code includes_url('images/smilies/')}, unescaped: the stored site URL without its trailing slashes and
     * backslashes (as {@code get_option} gives it), with its scheme set (see {@link UrlOptions#withScheme}), the path
     * appended after a slash. Each smiley image's whole URL is escaped with {@code esc_url}, as WordPress escapes it.
     */
    static String imageBase(String siteurl, boolean secure) {
        return UrlOptions.withScheme(UrlOptions.untrailingslashit(siteurl), secure) + IMAGES;
    }

    /**
     * PHP truthiness of an option value: {@code false}, {@code 0}, {@code ""}, {@code "0"} and empty containers are
     * false.
     */
    static boolean truthy(JsonNode value) {
        if (value.isNull() || value.isMissingNode()) {
            return false;
        }
        if (value.isBoolean()) {
            return value.booleanValue();
        }
        if (value.isNumber()) {
            return value.doubleValue() != 0;
        }
        if (value.isTextual()) {
            String text = value.textValue();
            return !text.isEmpty() && !text.equals("0");
        }
        return !value.isEmpty();
    }

    private static String text(JsonNode value) {
        return value.isValueNode() ? value.asText() : "";
    }
}
