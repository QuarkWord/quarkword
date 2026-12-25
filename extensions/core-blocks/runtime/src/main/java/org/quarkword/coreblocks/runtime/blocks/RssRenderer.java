package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.posts.LinkBuilder;

/**
 * {@code core/rss}. QuarkWord fetches no outbound feed (README D72), so the block writes nothing, with one exception
 * that needs no fetch: a {@code feedURL} naming the site itself. When the {@code feedURL} text, without its trailing
 * slashes and backslashes (WordPress's {@code untrailingslashit}), is exactly {@code home_url()} or {@code site_url()},
 * it writes WordPress's notice {@link #OWN_SITE_NOTICE}, with no wrapper attributes, as WordPress does before any
 * fetch. The comparison is exact: another scheme, letter case, host, path or query does not match. A {@code feedURL}
 * the type drops (not a text) is the default {@code ""}, which names no site.
 */
@ApplicationScoped
public class RssRenderer implements BlockRenderer {

    static final String NAME = "core/rss";

    /** WordPress's notice for a feed address that is the site's own. */
    static final String OWN_SITE_NOTICE = "<div class=\"components-placeholder\"><div class=\"notice notice-error\">"
            + "Adding an RSS feed to this site\u2019s homepage is not supported, as it could lead to a loop that slows"
            + " down your site. Try using another block, like the <strong>Latest Posts</strong> block, to list posts"
            + " from the site.</div></div>";

    private final LinkBuilder links;

    @Inject
    public RssRenderer(LinkBuilder links) {
        this.links = Objects.requireNonNull(links, "links");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        JsonNode feedUrl = context.attributes().get("feedURL");
        if (feedUrl == null || !feedUrl.isTextual()) {
            return "";
        }
        String address = untrailingslashit(feedUrl.textValue());
        if (address.equals(links.siteUrl()) || address.equals(links.home())) {
            return OWN_SITE_NOTICE;
        }
        return "";
    }

    /** WordPress's {@code untrailingslashit}: {@code text} without the slashes and backslashes it ends with. */
    static String untrailingslashit(String text) {
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '/' || text.charAt(end - 1) == '\\')) {
            end--;
        }
        return text.substring(0, end);
    }
}
