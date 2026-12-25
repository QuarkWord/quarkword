package org.quarkword.theme.runtime.footer;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.runtime.configuration.ConfigurationException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.core.SiteContext;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.front.FrontUrls;
import org.quarkword.lib.phpurl.ParsedUrl;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.theme.FooterContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;
import org.quarkword.theme.runtime.ThemeConfig;

/**
 * WordPress's speculation rules ({@code wp_print_speculation_rules} at {@code wp_footer} priority 10, the first
 * callback of that priority): a visitor's page of a site with pretty permalinks tells the browser which same-site links
 * it may fetch ({@code prefetch}) or render ({@code prerender}) ahead. A logged-in viewer's page and a site whose
 * {@code permalink_structure} is empty print none.
 *
 * <p>The one {@code document} rule matches every link under the home path, except the paths of the site's
 * {@code wp-*.php} files and {@code wp-admin}, of the uploads, the content and plugins folders, of the active theme and
 * of its parent, links with a query string, {@code rel="nofollow"} links and links marked {@code .no-<mode>} (and, for
 * {@code prerender}, {@code .no-prefetch}). Each path is the path of its URL as PHP's {@code parse_url} reads it, with
 * the characters URL patterns read specially ({@code \ + * ? : { } ( )}) escaped with a backslash and, when it holds a
 * colon, wrapped in {@code {}}; a path listed twice is listed once. The mode and eagerness come from
 * {@code quarkword.theme.speculation.mode} and {@code .eagerness}; {@code auto} is WordPress's default
 * ({@code prefetch}, {@code conservative}). The rule prints as WordPress prints it: JSON with {@code <} and {@code >}
 * written <code>&#92;u003C</code> and <code>&#92;u003E</code>, slashes as they are and every character outside ASCII as
 * a <code>&#92;uXXXX</code> escape.
 */
@ApplicationScoped
public class SpeculationRules implements FooterContributor {

    /** The configuration key of the mode. */
    public static final String MODE_KEY = "quarkword.theme.speculation.mode";

    /** The configuration key of the eagerness. */
    public static final String EAGERNESS_KEY = "quarkword.theme.speculation.eagerness";

    static final PagePosition POSITION = new PagePosition(10, 0);

    private static final List<String> MODES = List.of("auto", "prefetch", "prerender");
    private static final List<String> EAGERNESS = List.of("auto", "conservative", "moderate", "eager");

    /** The characters a URL pattern reads specially, escaped in a path. */
    private static final String SPECIAL = "\\+*?:{}()";

    @Inject
    FrontUrls urls;

    @Inject
    SiteContext site;

    @Inject
    ThemeConfig config;

    /** Observing the start creates the bean, so a value that is not a mode or an eagerness fails the start. */
    void start(@Observes StartupEvent started) {
        mode(config.speculation().mode());
        eagerness(config.speculation().eagerness());
    }

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    /** The rules of {@code page}; {@code ""} outside a request, where no page is printed. */
    @Override
    public String footer(PageContext page) {
        ArcContainer container = Arc.container();
        if (container == null || !container.requestContext().isActive()) {
            return "";
        }
        if (page.viewer() != null && page.viewer().user().isPresent()) {
            return "";
        }
        if (site.options().string("permalink_structure", "").isEmpty()) {
            return "";
        }
        ActiveTheme theme = page.theme().active();
        return printed(
                urls.home() + "/",
                page.siteUrl(),
                theme.stylesheetDirectoryUri(page.siteUrl()),
                theme.templateDirectoryUri(page.siteUrl()),
                mode(config.speculation().mode()),
                eagerness(config.speculation().eagerness()));
    }

    /**
     * The printed rule: {@code <script type="speculationrules">}, a line feed, the JSON, a line feed and
     * {@code </script>} with a line feed; {@code ""} when the JSON cannot be written.
     *
     * @param homeUrl the home URL with its trailing slash ({@code home_url('/')})
     * @param siteUrl the site URL without a trailing slash; the content folder is its {@code /wp-content}
     * @param stylesheetDirectory the active theme's directory URL
     * @param templateDirectory its parent's directory URL, the same for a theme without a parent
     * @param mode {@code prefetch} or {@code prerender}
     * @param eagerness {@code conservative}, {@code moderate} or {@code eager}
     */
    public static String printed(
            String homeUrl,
            String siteUrl,
            String stylesheetDirectory,
            String templateDirectory,
            String mode,
            String eagerness) {
        String content = siteUrl + "/wp-content";
        Set<String> excluded = new LinkedHashSet<>();
        excluded.add(prefixed("/wp-*.php", siteUrl + "/"));
        excluded.add(prefixed("/wp-admin/*", siteUrl + "/"));
        excluded.add(prefixed("/*", content + "/uploads"));
        excluded.add(prefixed("/*", content));
        excluded.add(prefixed("/*", content + "/plugins"));
        excluded.add(prefixed("/*", stylesheetDirectory));
        excluded.add(prefixed("/*", templateDirectory));
        excluded.add(prefixed("/*\\?(.+)", homeUrl));

        JsonNodeFactory json = JsonNodeFactory.instance;
        ArrayNode and = json.arrayNode();
        and.addObject().put("href_matches", prefixed("/*", homeUrl));
        ArrayNode paths = and.addObject().putObject("not").putArray("href_matches");
        excluded.forEach(paths::add);
        and.addObject().putObject("not").put("selector_matches", "a[rel~=\"nofollow\"]");
        and.addObject().putObject("not").put("selector_matches", ".no-" + mode + ", .no-" + mode + " a");
        if (mode.equals("prerender")) {
            and.addObject().putObject("not").put("selector_matches", ".no-prefetch, .no-prefetch a");
        }
        ObjectNode rule = json.objectNode();
        rule.put("source", "document");
        rule.putObject("where").set("and", and);
        rule.put("eagerness", eagerness);
        ObjectNode rules = json.objectNode();
        rules.putArray(mode).add(rule);
        return PhpJsonEncode.tryEncode(rules, true, true)
                .map(text -> "<script type=\"speculationrules\">\n" + text + "\n</script>\n")
                .orElse("");
    }

    /**
     * {@code pattern} under the path of {@code url}: the path with a trailing slash, its special characters escaped
     * and, when it holds a colon, wrapped in braces before that slash; then the pattern without its leading slashes.
     */
    static String prefixed(String pattern, String url) {
        // parse_url reads the URL's UTF-8 bytes
        String path = PhpUrls.parseUrl(PhpUrls.bytes(url))
                .flatMap(ParsedUrl::path)
                .map(PhpUrls::text)
                .orElse("");
        String base = escaped(PhpUrls.trailingslashit(path));
        if (base.indexOf(':') >= 0) {
            base = "{" + PhpUrls.untrailingslashit(base) + "}/";
        }
        int start = 0;
        while (start < pattern.length() && pattern.charAt(start) == '/') {
            start++;
        }
        return base + pattern.substring(start);
    }

    private static String escaped(String path) {
        StringBuilder out = new StringBuilder(path.length() + 8);
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (SPECIAL.indexOf(c) >= 0) {
                out.append('\\');
            }
            out.append(c);
        }
        return out.toString();
    }

    /**
     * The mode of {@code value}: {@code prefetch} for {@code auto}.
     *
     * @throws ConfigurationException for a value that is not a mode
     */
    public static String mode(String value) {
        if (value == null || !MODES.contains(value)) {
            throw new ConfigurationException(
                    MODE_KEY + " must be auto, prefetch or prerender, not " + value, Set.of(MODE_KEY));
        }
        return value.equals("auto") ? "prefetch" : value;
    }

    /**
     * The eagerness of {@code value}: {@code conservative} for {@code auto}.
     *
     * @throws ConfigurationException for a value that is not an eagerness, {@code immediate} included
     */
    public static String eagerness(String value) {
        if (value == null || !EAGERNESS.contains(value)) {
            throw new ConfigurationException(
                    EAGERNESS_KEY + " must be auto, conservative, moderate or eager, not " + value,
                    Set.of(EAGERNESS_KEY));
        }
        return value.equals("auto") ? "conservative" : value;
    }
}
