package org.quarkword.theme.runtime.head;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.quarkword.core.SiteContext;
import org.quarkword.front.FrontFlags;
import org.quarkword.front.runtime.CurrentPage;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * WordPress's robots meta ({@code wp_robots}), at priority 1: the directives of an ordered map, built in WordPress's
 * order.
 *
 * <ol>
 *   <li>A site whose record is not public (search engines discouraged): {@code noindex}, {@code nofollow}.
 *   <li>An embed or a search: {@code noindex}, then {@code follow} on a public site or {@code nofollow}.
 *   <li>A public site: {@code max-image-preview:large}.
 *   <li>A request whose query string has {@code replytocom}, or both {@code unapproved} and {@code moderation-hash}
 *       (any value, an empty one included): {@code noindex}, then {@code follow} or {@code nofollow} as above.
 * </ol>
 *
 * A directive set twice keeps its first place. Each prints as its name ({@code noindex}) or as {@code name:value},
 * joined with {@code ", "}, in {@code <meta name='robots' content='...' />} and a line feed, the content
 * attribute-escaped; an empty map prints nothing. A draft preview has no directive of its own.
 */
@ApplicationScoped
public class RobotsMeta implements HeadContributor {

    static final PagePosition POSITION = new PagePosition(1, 20);

    @Inject
    SiteContext site;

    @Inject
    CurrentPage currentPage;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        boolean open = site.site().publicFlag() != 0;
        FrontFlags flags = page.request().flags();
        Map<String, String> robots = new LinkedHashMap<>();
        if (!open) {
            noRobots(robots, open);
        }
        if (flags.embed() || flags.search()) {
            noRobots(robots, open);
        }
        if (open) {
            robots.putIfAbsent("max-image-preview", "large");
        }
        Map<String, Object> get = query();
        if (get.containsKey("replytocom") || (get.containsKey("unapproved") && get.containsKey("moderation-hash"))) {
            noRobots(robots, open);
        }
        if (robots.isEmpty()) {
            return "";
        }
        List<String> directives = new ArrayList<>(robots.size());
        robots.forEach((name, value) -> directives.add(value.isEmpty() ? name : name + ":" + value));
        return "<meta name='robots' content='" + Kses.escAttr(String.join(", ", directives)) + "' />\n";
    }

    /** {@code wp_robots_no_robots}: {@code noindex}, then {@code follow} on a public site, else {@code nofollow}. */
    private static void noRobots(Map<String, String> robots, boolean open) {
        robots.putIfAbsent("noindex", "");
        robots.putIfAbsent(open ? "follow" : "nofollow", "");
    }

    /** The request's query string as PHP's {@code $_GET} reads it; empty outside a front-end page. */
    private Map<String, Object> query() {
        ArcContainer container = Arc.container();
        if (container == null || !container.requestContext().isActive()) {
            return Map.of();
        }
        return currentPage
                .page()
                .map(current -> PhpUrls.parseStr(PhpUrls.bytes(current.entry().rawQuery())))
                .orElse(Map.of());
    }
}
