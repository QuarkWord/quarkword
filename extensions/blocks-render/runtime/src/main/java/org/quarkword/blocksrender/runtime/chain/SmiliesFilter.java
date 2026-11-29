package org.quarkword.blocksrender.runtime.chain;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.OptionStore;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.Smilies;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's {@code convert_smilies} on {@code the_content}, priority 20, last: smiley codes become their emoji or
 * an image under {@code siteurl/wp-includes/images/smilies/} when the site's {@code use_smilies} option is truthy
 * (a missing option counts as WordPress's default, on). The options are read for the context's site.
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
                imageBase(options.find(site, "siteurl").map(SmiliesFilter::text).orElse(""));
        Smilies smilies = byBase.get(base);
        if (smilies == null) {
            if (byBase.size() >= CACHED_BASES) {
                byBase.clear();
            }
            smilies = byBase.computeIfAbsent(base, Smilies::wordPress);
        }
        return smilies.apply(html);
    }

    /** {@code includes_url('images/smilies/')}: the site URL without trailing slashes, the path, escaped as a URL. */
    static String imageBase(String siteurl) {
        int end = siteurl.length();
        while (end > 0 && (siteurl.charAt(end - 1) == '/' || siteurl.charAt(end - 1) == '\\')) {
            end--;
        }
        return Kses.wordPress().escUrl(siteurl.substring(0, end) + IMAGES);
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
