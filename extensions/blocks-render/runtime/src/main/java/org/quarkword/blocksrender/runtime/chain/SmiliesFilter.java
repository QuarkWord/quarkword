package org.quarkword.blocksrender.runtime.chain;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.blocksrender.runtime.UrlOptions;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.OptionStore;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.WordPressPriority;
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

    private final OptionStore options;
    private final Map<String, Smilies> byBase = new ConcurrentHashMap<>();

    @Inject
    public SmiliesFilter(OptionStore options) {
        this.options = Objects.requireNonNull(options, "options");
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
     * backslashes (as {@code get_option} gives it), with its scheme set (see {@link #withScheme}), the path appended
     * after a slash. Each smiley image's whole URL is escaped with {@code esc_url}, as WordPress escapes it.
     */
    static String imageBase(String siteurl, boolean secure) {
        return withScheme(UrlOptions.untrailingslashit(siteurl), secure) + IMAGES;
    }

    /**
     * WordPress's {@code set_url_scheme} for a site URL: PHP's {@code trim}, {@code http:} before a URL that starts
     * with {@code //}, then a leading scheme of ASCII letters, digits and underscores followed by {@code ://} replaced
     * by {@code https} when {@code secure}, else {@code http}; any other text keeps its start.
     */
    static String withScheme(String url, boolean secure) {
        String trimmed = phpTrim(url);
        if (trimmed.startsWith("//")) {
            trimmed = "http:" + trimmed;
        }
        int end = 0;
        while (end < trimmed.length() && word(trimmed.charAt(end))) {
            end++;
        }
        if (end == 0 || !trimmed.startsWith("://", end)) {
            return trimmed;
        }
        return (secure ? "https" : "http") + trimmed.substring(end);
    }

    private static boolean word(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    /** PHP's {@code trim}: spaces, tabs, line feeds, carriage returns, NULs and vertical tabs at both ends. */
    private static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && trimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && trimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == '\u000B';
    }

    /** PHP truthiness of an option value: {@code false}, {@code 0}, {@code ""}, {@code "0"} and empty containers are false. */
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
