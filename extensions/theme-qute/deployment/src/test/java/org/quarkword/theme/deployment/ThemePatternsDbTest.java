package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternCategory;
import org.quarkword.blocks.BlockPatternCategoryProvider;
import org.quarkword.blocks.BlockPatternCategoryRegistry;
import org.quarkword.blocks.BlockPatternProvider;
import org.quarkword.blocks.BlockPatternRegistry;
import org.quarkword.blocks.HeaderList;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.SiteId;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.testing.wpcoreblocks.CoreAssets;

/**
 * The active theme's patterns and pattern categories, on both databases: the pattern registry, the REST routes and the
 * pattern block answer what WordPress 7.1.3 registered, answered and rendered with PHP twins of the test themes active
 * ({@code qwpatterns}, and its child {@code qwpatternskid}): the theme's files in path order, the first file of a slug
 * kept, the child's files before the parent's and over them, the Qute patterns rendered for the site, the block-hooks
 * pass's markup (the active stylesheet stamped on template parts), the theme's categories after the others.
 *
 * <p>WordPress ran with a plugin registering on {@code init} a pattern under a name the theme has, a pattern of its own
 * and a category (here the provider bean {@link Plugin}), without the core patterns ({@code core-block-patterns}
 * removed, as {@code qwpatterns}' declaration removes it), and with the site name {@code Tom & "Jerry" <b>}. The host
 * is this test's own. This application has the core data, so the core categories' descriptions are WordPress's, those
 * of the data; {@code qwapiq} and {@code qwrv} keep the support, so their sites list the core patterns first.
 */
class ThemePatternsDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";

    static final String SITE_NAME = "Tom & \"Jerry\" <b>";

    /** The core patterns, which a site whose theme keeps {@code core-block-patterns} lists first. */
    static final List<String> CORE_PATTERNS = List.of(
            "core/query-standard-posts",
            "core/query-medium-posts",
            "core/query-small-posts",
            "core/query-grid-posts",
            "core/query-large-title-posts",
            "core/query-offset-posts",
            "core/navigation-overlay",
            "core/navigation-overlay-black-bg",
            "core/navigation-overlay-accent-bg",
            "core/navigation-overlay-centered",
            "core/navigation-overlay-centered-with-extras");

    /** The host of WordPress's run, replaced by each site's own. */
    static final String HOST = "http://example.org";

    /** The names of the core pattern categories, whose descriptions come from the core data. */
    static final Set<String> CORE_CATEGORIES = Set.of(
            "banner",
            "buttons",
            "columns",
            "text",
            "query",
            "featured",
            "call-to-action",
            "team",
            "testimonials",
            "services",
            "contact",
            "about",
            "portfolio",
            "gallery",
            "media",
            "videos",
            "audio",
            "posts",
            "footer",
            "header",
            "navigation");

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    ThemePatternsDbTest::themes,
                    ThemePatternsDbTest.class,
                    TestBearer.class,
                    TestBearer.Request.class,
                    Jdbc.class,
                    Plugin.class)
            .overrideConfigKey("quarkword.theme.default", "qwpatterns");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** The registry of {@code qwpatterns}, each pattern as {@link #line} writes it (WordPress's registry). */
    static final List<String> REGISTERED = List.of(
            "qwpatterns/full | Full Fields | desc=All the fields | vw=1200 | ins=false | cat=[text,fe"
                    + "atured,banner,qwp-unknown,query,buttons,qwp_page] | kw=[one,two,three] | bt=[core/group,"
                    + "core/template-part/header] | pt=[page,post] | tt=[front-page,404] | <!-- wp:paragraph --"
                    + "><p>a-full</p><!-- /wp:paragraph -->\n",
            "qwpatterns/bad slug! | Bad Slug | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt"
                    + "=- | <!-- wp:paragraph --><p>d-badslug</p><!-- /wp:paragraph -->\n",
            "qwpatterns/a[b]^c`d\\e | Bracket Slug | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt="
                    + "- | tt=- | <p>b</p>\n",
            "qwpatterns/ins-yes | Ins Yes | desc= | vw=- | ins=true | cat=- | kw=- | bt=- | pt=- | tt"
                    + "=- | <!-- wp:paragraph --><p>f-ins-yes</p><!-- /wp:paragraph -->\n",
            "qwpatterns/ins-true | Ins True | desc= | vw=- | ins=true | cat=- | kw=- | bt=- | pt=- | "
                    + "tt=- | <!-- wp:paragraph --><p>g-ins-true</p><!-- /wp:paragraph -->\n",
            "qwpatterns/ins-1 | Ins One | desc= | vw=- | ins=false | cat=- | kw=- | bt=- | pt=- | tt="
                    + "- | <!-- wp:paragraph --><p>h-ins-1</p><!-- /wp:paragraph -->\n",
            "qwpatterns/ins-0 | Ins Zero | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- |"
                    + " <!-- wp:paragraph --><p>i-ins-0</p><!-- /wp:paragraph -->\n",
            "qwpatterns/ins-false | Ins False | desc= | vw=- | ins=false | cat=- | kw=- | bt=- | pt=-"
                    + " | tt=- | <!-- wp:paragraph --><p>j-ins-false</p><!-- /wp:paragraph -->\n",
            "qwpatterns/vw-abc | VW abc | desc= | vw=0 | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- | "
                    + "<!-- wp:paragraph --><p>k-vw-abc</p><!-- /wp:paragraph -->\n",
            "qwpatterns/vw-0 | Plugin VW | desc=- | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- "
                    + "| <p>plugin</p>",
            "qwpatterns/dup | Dup First | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- | "
                    + "<!-- wp:paragraph --><p>m-dup</p><!-- /wp:paragraph -->\n",
            "qwpatterns/case | Upper Case Keys | desc= | vw=- | ins=- | cat=[Text] | kw=- | bt=- | pt"
                    + "=- | tt=- | <!-- wp:paragraph --><p>o-case</p><!-- /wp:paragraph -->\n",
            "core/query-standard-posts | Core Collide | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | "
                    + "pt=- | tt=- | <!-- wp:paragraph --><p>q-core-collide</p><!-- /wp:paragraph -->\n",
            "qwpatterns/comma | Commas, here | desc= | vw=- | ins=- | cat=[text,text] | kw=- | bt=- |"
                    + " pt=[wp_template] | tt=[single,single] | <!-- wp:paragraph --><p>r-comma</p><!-- /wp:par"
                    + "agraph -->\n",
            "qwpatterns/dynamic | Dynamic | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- "
                    + "| <p>Tom &amp; &quot;Jerry&quot; &lt;b&gt;</p>\n",
            "qwpatterns/nested | Nested | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- | "
                    + "<!-- wp:paragraph --><p>nested</p><!-- /wp:paragraph -->\n",
            "qwpatterns/sameline | Same Line | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt"
                    + "=- | <p>s</p>\n",
            "qwpatterns/spaces | Spaces In Lists | desc= | vw=- | ins=- | cat=[call,to-action,text] |"
                    + " kw=[two,words,x] | bt=- | pt=- | tt=- | <p>s</p>\n",
            "qwpatterns/part | With A Part | desc= | vw=- | ins=- | cat=[header] | kw=- | bt=- | pt=-"
                    + " | tt=- | <!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwpatterns\"} /-->\n\n<"
                    + "!-- wp:group {\"className\":\"qwp\\u002d\\u002dbox\",\"style\":{\"spacing\":[]}} -->\n<d"
                    + "iv class=\"wp-block-group qwp--box\"><!-- wp:paragraph --><p>in a group</p><!-- /wp:para"
                    + "graph --></div>\n<!-- /wp:group -->\n",
            "qwpatterns/asset | Asset | desc= | vw=- | ins=- | cat=[qwp_page] | kw=- | bt=- | pt=- | "
                    + "tt=- | <!-- wp:paragraph --><p><a href=\"http://example.org/wp-content/themes/qwpatterns"
                    + "/assets/a.png\">Tom &amp; &quot;Jerry&quot; &lt;b&gt;</a> http://example.org/</p><!-- /w"
                    + "p:paragraph -->\n",
            "qwplug/extra | Plugin Extra | desc=- | vw=- | ins=- | cat=[qwplug] | kw=- | bt=- | pt=- "
                    + "| tt=- | <p>extra</p>");

    /** The registry of {@code qwpatternskid}. */
    static final List<String> REGISTERED_KID = List.of(
            "qwpatterns/full | Child Full | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- "
                    + "| <p>child full</p>\n",
            "qwpatternskid/only | Child Only | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt"
                    + "=- | <p>child only</p>\n",
            "qwpatterns/bad slug! | Bad Slug | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt"
                    + "=- | <!-- wp:paragraph --><p>d-badslug</p><!-- /wp:paragraph -->\n",
            "qwpatterns/a[b]^c`d\\e | Bracket Slug | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt="
                    + "- | tt=- | <p>b</p>\n",
            "qwpatterns/ins-yes | Ins Yes | desc= | vw=- | ins=true | cat=- | kw=- | bt=- | pt=- | tt"
                    + "=- | <!-- wp:paragraph --><p>f-ins-yes</p><!-- /wp:paragraph -->\n",
            "qwpatterns/ins-true | Ins True | desc= | vw=- | ins=true | cat=- | kw=- | bt=- | pt=- | "
                    + "tt=- | <!-- wp:paragraph --><p>g-ins-true</p><!-- /wp:paragraph -->\n",
            "qwpatterns/ins-1 | Ins One | desc= | vw=- | ins=false | cat=- | kw=- | bt=- | pt=- | tt="
                    + "- | <!-- wp:paragraph --><p>h-ins-1</p><!-- /wp:paragraph -->\n",
            "qwpatterns/ins-0 | Ins Zero | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- |"
                    + " <!-- wp:paragraph --><p>i-ins-0</p><!-- /wp:paragraph -->\n",
            "qwpatterns/ins-false | Ins False | desc= | vw=- | ins=false | cat=- | kw=- | bt=- | pt=-"
                    + " | tt=- | <!-- wp:paragraph --><p>j-ins-false</p><!-- /wp:paragraph -->\n",
            "qwpatterns/vw-abc | VW abc | desc= | vw=0 | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- | "
                    + "<!-- wp:paragraph --><p>k-vw-abc</p><!-- /wp:paragraph -->\n",
            "qwpatterns/vw-0 | Plugin VW | desc=- | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- "
                    + "| <p>plugin</p>",
            "qwpatterns/dup | Dup First | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- | "
                    + "<!-- wp:paragraph --><p>m-dup</p><!-- /wp:paragraph -->\n",
            "qwpatterns/case | Upper Case Keys | desc= | vw=- | ins=- | cat=[Text] | kw=- | bt=- | pt"
                    + "=- | tt=- | <!-- wp:paragraph --><p>o-case</p><!-- /wp:paragraph -->\n",
            "core/query-standard-posts | Core Collide | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | "
                    + "pt=- | tt=- | <!-- wp:paragraph --><p>q-core-collide</p><!-- /wp:paragraph -->\n",
            "qwpatterns/comma | Commas, here | desc= | vw=- | ins=- | cat=[text,text] | kw=- | bt=- |"
                    + " pt=[wp_template] | tt=[single,single] | <!-- wp:paragraph --><p>r-comma</p><!-- /wp:par"
                    + "agraph -->\n",
            "qwpatterns/dynamic | Dynamic | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- "
                    + "| <p>Tom &amp; &quot;Jerry&quot; &lt;b&gt;</p>\n",
            "qwpatterns/nested | Nested | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt=- | "
                    + "<!-- wp:paragraph --><p>nested</p><!-- /wp:paragraph -->\n",
            "qwpatterns/sameline | Same Line | desc= | vw=- | ins=- | cat=- | kw=- | bt=- | pt=- | tt"
                    + "=- | <p>s</p>\n",
            "qwpatterns/spaces | Spaces In Lists | desc= | vw=- | ins=- | cat=[call,to-action,text] |"
                    + " kw=[two,words,x] | bt=- | pt=- | tt=- | <p>s</p>\n",
            "qwpatterns/part | With A Part | desc= | vw=- | ins=- | cat=[header] | kw=- | bt=- | pt=-"
                    + " | tt=- | <!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwpatternskid\"} /-->\n"
                    + "\n<!-- wp:group {\"className\":\"qwp\\u002d\\u002dbox\",\"style\":{\"spacing\":[]}} -->"
                    + "\n<div class=\"wp-block-group qwp--box\"><!-- wp:paragraph --><p>in a group</p><!-- /wp:"
                    + "paragraph --></div>\n<!-- /wp:group -->\n",
            "qwpatterns/asset | Asset | desc= | vw=- | ins=- | cat=[qwp_page] | kw=- | bt=- | pt=- | "
                    + "tt=- | <!-- wp:paragraph --><p><a href=\"http://example.org/wp-content/themes/qwpatterns"
                    + "/assets/a.png\">Tom &amp; &quot;Jerry&quot; &lt;b&gt;</a> http://example.org/</p><!-- /w"
                    + "p:paragraph -->\n",
            "qwplug/extra | Plugin Extra | desc=- | vw=- | ins=- | cat=[qwplug] | kw=- | bt=- | pt=- "
                    + "| tt=- | <p>extra</p>");

    /** {@code GET /wp/v2/block-patterns/patterns} with {@code qwpatterns} active. */
    static final String REST =
            "[{\"name\":\"qwpatterns/full\",\"title\":\"Full Fields\",\"content\":\"<!-- wp:paragraph"
                    + " --><p>a-full</p><!-- /wp:paragraph -->\\n\",\"description\":\"All the fields\",\"viewpo"
                    + "rt_width\":1200,\"inserter\":false,\"categories\":[\"text\",\"featured\",\"banner\",\"qw"
                    + "p-unknown\",\"posts\",\"call-to-action\",\"qwp_page\"],\"keywords\":[\"one\",\"two\",\"t"
                    + "hree\"],\"block_types\":[\"core/group\",\"core/template-part/header\"],\"post_types\":["
                    + "\"page\",\"post\"],\"template_types\":[\"front-page\",\"404\"]},{\"name\":\"qwpatterns/b"
                    + "ad slug!\",\"title\":\"Bad Slug\",\"content\":\"<!-- wp:paragraph --><p>d-badslug</p><!-"
                    + "- /wp:paragraph -->\\n\",\"description\":\"\"},{\"name\":\"qwpatterns/a[b]^c`d\\\\e\",\""
                    + "title\":\"Bracket Slug\",\"content\":\"<p>b</p>\\n\",\"description\":\"\"},{\"name\":\"q"
                    + "wpatterns/ins-yes\",\"title\":\"Ins Yes\",\"content\":\"<!-- wp:paragraph --><p>f-ins-ye"
                    + "s</p><!-- /wp:paragraph -->\\n\",\"description\":\"\",\"inserter\":true},{\"name\":\"qwp"
                    + "atterns/ins-true\",\"title\":\"Ins True\",\"content\":\"<!-- wp:paragraph --><p>g-ins-tr"
                    + "ue</p><!-- /wp:paragraph -->\\n\",\"description\":\"\",\"inserter\":true},{\"name\":\"qw"
                    + "patterns/ins-1\",\"title\":\"Ins One\",\"content\":\"<!-- wp:paragraph --><p>h-ins-1</p>"
                    + "<!-- /wp:paragraph -->\\n\",\"description\":\"\",\"inserter\":false},{\"name\":\"qwpatte"
                    + "rns/ins-0\",\"title\":\"Ins Zero\",\"content\":\"<!-- wp:paragraph --><p>i-ins-0</p><!--"
                    + " /wp:paragraph -->\\n\",\"description\":\"\"},{\"name\":\"qwpatterns/ins-false\",\"title"
                    + "\":\"Ins False\",\"content\":\"<!-- wp:paragraph --><p>j-ins-false</p><!-- /wp:paragraph"
                    + " -->\\n\",\"description\":\"\",\"inserter\":false},{\"name\":\"qwpatterns/vw-abc\",\"tit"
                    + "le\":\"VW abc\",\"content\":\"<!-- wp:paragraph --><p>k-vw-abc</p><!-- /wp:paragraph -->"
                    + "\\n\",\"description\":\"\",\"viewport_width\":0},{\"name\":\"qwpatterns/vw-0\",\"title\""
                    + ":\"Plugin VW\",\"content\":\"<p>plugin</p>\"},{\"name\":\"qwpatterns/dup\",\"title\":\"D"
                    + "up First\",\"content\":\"<!-- wp:paragraph --><p>m-dup</p><!-- /wp:paragraph -->\\n\",\""
                    + "description\":\"\"},{\"name\":\"qwpatterns/case\",\"title\":\"Upper Case Keys\",\"conten"
                    + "t\":\"<!-- wp:paragraph --><p>o-case</p><!-- /wp:paragraph -->\\n\",\"description\":\"\""
                    + ",\"categories\":[\"Text\"]},{\"name\":\"core/query-standard-posts\",\"title\":\"Core Col"
                    + "lide\",\"content\":\"<!-- wp:paragraph --><p>q-core-collide</p><!-- /wp:paragraph -->\\n"
                    + "\",\"description\":\"\"},{\"name\":\"qwpatterns/comma\",\"title\":\"Commas, here\",\"con"
                    + "tent\":\"<!-- wp:paragraph --><p>r-comma</p><!-- /wp:paragraph -->\\n\",\"description\":"
                    + "\"\",\"categories\":[\"text\",\"text\"],\"post_types\":[\"wp_template\"],\"template_type"
                    + "s\":[\"single\",\"single\"]},{\"name\":\"qwpatterns/dynamic\",\"title\":\"Dynamic\",\"co"
                    + "ntent\":\"<p>Tom &amp; &quot;Jerry&quot; &lt;b&gt;</p>\\n\",\"description\":\"\"},{\"nam"
                    + "e\":\"qwpatterns/nested\",\"title\":\"Nested\",\"content\":\"<!-- wp:paragraph --><p>nes"
                    + "ted</p><!-- /wp:paragraph -->\\n\",\"description\":\"\"},{\"name\":\"qwpatterns/sameline"
                    + "\",\"title\":\"Same Line\",\"content\":\"<p>s</p>\\n\",\"description\":\"\"},{\"name\":"
                    + "\"qwpatterns/spaces\",\"title\":\"Spaces In Lists\",\"content\":\"<p>s</p>\\n\",\"descri"
                    + "ption\":\"\",\"categories\":[\"call\",\"to-action\",\"text\"],\"keywords\":[\"two\",\"wo"
                    + "rds\",\"x\"]},{\"name\":\"qwpatterns/part\",\"title\":\"With A Part\",\"content\":\"<!--"
                    + " wp:template-part {\\\"slug\\\":\\\"header\\\",\\\"theme\\\":\\\"qwpatterns\\\"} /-->\\n"
                    + "\\n<!-- wp:group {\\\"className\\\":\\\"qwp\\\\u002d\\\\u002dbox\\\",\\\"style\\\":{\\\""
                    + "spacing\\\":[]}} -->\\n<div class=\\\"wp-block-group qwp--box\\\"><!-- wp:paragraph --><"
                    + "p>in a group</p><!-- /wp:paragraph --></div>\\n<!-- /wp:group -->\\n\",\"description\":"
                    + "\"\",\"categories\":[\"header\"]},{\"name\":\"qwpatterns/asset\",\"title\":\"Asset\",\"c"
                    + "ontent\":\"<!-- wp:paragraph --><p><a href=\\\"http://example.org/wp-content/themes/qwpa"
                    + "tterns/assets/a.png\\\">Tom &amp; &quot;Jerry&quot; &lt;b&gt;</a> http://example.org/</p"
                    + "><!-- /wp:paragraph -->\\n\",\"description\":\"\",\"categories\":[\"qwp_page\"]},{\"name"
                    + "\":\"qwplug/extra\",\"title\":\"Plugin Extra\",\"content\":\"<p>extra</p>\",\"categories"
                    + "\":[\"qwplug\"]}]";

    /** The same with {@code qwpatternskid} active. */
    static final String REST_KID =
            "[{\"name\":\"qwpatterns/full\",\"title\":\"Child Full\",\"content\":\"<p>child full</p>"
                    + "\\n\",\"description\":\"\"},{\"name\":\"qwpatternskid/only\",\"title\":\"Child Only\",\""
                    + "content\":\"<p>child only</p>\\n\",\"description\":\"\"},{\"name\":\"qwpatterns/bad slug"
                    + "!\",\"title\":\"Bad Slug\",\"content\":\"<!-- wp:paragraph --><p>d-badslug</p><!-- /wp:p"
                    + "aragraph -->\\n\",\"description\":\"\"},{\"name\":\"qwpatterns/a[b]^c`d\\\\e\",\"title\""
                    + ":\"Bracket Slug\",\"content\":\"<p>b</p>\\n\",\"description\":\"\"},{\"name\":\"qwpatter"
                    + "ns/ins-yes\",\"title\":\"Ins Yes\",\"content\":\"<!-- wp:paragraph --><p>f-ins-yes</p><!"
                    + "-- /wp:paragraph -->\\n\",\"description\":\"\",\"inserter\":true},{\"name\":\"qwpatterns"
                    + "/ins-true\",\"title\":\"Ins True\",\"content\":\"<!-- wp:paragraph --><p>g-ins-true</p><"
                    + "!-- /wp:paragraph -->\\n\",\"description\":\"\",\"inserter\":true},{\"name\":\"qwpattern"
                    + "s/ins-1\",\"title\":\"Ins One\",\"content\":\"<!-- wp:paragraph --><p>h-ins-1</p><!-- /w"
                    + "p:paragraph -->\\n\",\"description\":\"\",\"inserter\":false},{\"name\":\"qwpatterns/ins"
                    + "-0\",\"title\":\"Ins Zero\",\"content\":\"<!-- wp:paragraph --><p>i-ins-0</p><!-- /wp:pa"
                    + "ragraph -->\\n\",\"description\":\"\"},{\"name\":\"qwpatterns/ins-false\",\"title\":\"In"
                    + "s False\",\"content\":\"<!-- wp:paragraph --><p>j-ins-false</p><!-- /wp:paragraph -->\\n"
                    + "\",\"description\":\"\",\"inserter\":false},{\"name\":\"qwpatterns/vw-abc\",\"title\":\""
                    + "VW abc\",\"content\":\"<!-- wp:paragraph --><p>k-vw-abc</p><!-- /wp:paragraph -->\\n\","
                    + "\"description\":\"\",\"viewport_width\":0},{\"name\":\"qwpatterns/vw-0\",\"title\":\"Plu"
                    + "gin VW\",\"content\":\"<p>plugin</p>\"},{\"name\":\"qwpatterns/dup\",\"title\":\"Dup Fir"
                    + "st\",\"content\":\"<!-- wp:paragraph --><p>m-dup</p><!-- /wp:paragraph -->\\n\",\"descri"
                    + "ption\":\"\"},{\"name\":\"qwpatterns/case\",\"title\":\"Upper Case Keys\",\"content\":\""
                    + "<!-- wp:paragraph --><p>o-case</p><!-- /wp:paragraph -->\\n\",\"description\":\"\",\"cat"
                    + "egories\":[\"Text\"]},{\"name\":\"core/query-standard-posts\",\"title\":\"Core Collide\""
                    + ",\"content\":\"<!-- wp:paragraph --><p>q-core-collide</p><!-- /wp:paragraph -->\\n\",\"d"
                    + "escription\":\"\"},{\"name\":\"qwpatterns/comma\",\"title\":\"Commas, here\",\"content\""
                    + ":\"<!-- wp:paragraph --><p>r-comma</p><!-- /wp:paragraph -->\\n\",\"description\":\"\","
                    + "\"categories\":[\"text\",\"text\"],\"post_types\":[\"wp_template\"],\"template_types\":["
                    + "\"single\",\"single\"]},{\"name\":\"qwpatterns/dynamic\",\"title\":\"Dynamic\",\"content"
                    + "\":\"<p>Tom &amp; &quot;Jerry&quot; &lt;b&gt;</p>\\n\",\"description\":\"\"},{\"name\":"
                    + "\"qwpatterns/nested\",\"title\":\"Nested\",\"content\":\"<!-- wp:paragraph --><p>nested<"
                    + "/p><!-- /wp:paragraph -->\\n\",\"description\":\"\"},{\"name\":\"qwpatterns/sameline\","
                    + "\"title\":\"Same Line\",\"content\":\"<p>s</p>\\n\",\"description\":\"\"},{\"name\":\"qw"
                    + "patterns/spaces\",\"title\":\"Spaces In Lists\",\"content\":\"<p>s</p>\\n\",\"descriptio"
                    + "n\":\"\",\"categories\":[\"call\",\"to-action\",\"text\"],\"keywords\":[\"two\",\"words"
                    + "\",\"x\"]},{\"name\":\"qwpatterns/part\",\"title\":\"With A Part\",\"content\":\"<!-- wp"
                    + ":template-part {\\\"slug\\\":\\\"header\\\",\\\"theme\\\":\\\"qwpatternskid\\\"} /-->\\n"
                    + "\\n<!-- wp:group {\\\"className\\\":\\\"qwp\\\\u002d\\\\u002dbox\\\",\\\"style\\\":{\\\""
                    + "spacing\\\":[]}} -->\\n<div class=\\\"wp-block-group qwp--box\\\"><!-- wp:paragraph --><"
                    + "p>in a group</p><!-- /wp:paragraph --></div>\\n<!-- /wp:group -->\\n\",\"description\":"
                    + "\"\",\"categories\":[\"header\"]},{\"name\":\"qwpatterns/asset\",\"title\":\"Asset\",\"c"
                    + "ontent\":\"<!-- wp:paragraph --><p><a href=\\\"http://example.org/wp-content/themes/qwpa"
                    + "tterns/assets/a.png\\\">Tom &amp; &quot;Jerry&quot; &lt;b&gt;</a> http://example.org/</p"
                    + "><!-- /wp:paragraph -->\\n\",\"description\":\"\",\"categories\":[\"qwp_page\"]},{\"name"
                    + "\":\"qwplug/extra\",\"title\":\"Plugin Extra\",\"content\":\"<p>extra</p>\",\"categories"
                    + "\":[\"qwplug\"]}]";

    /** {@code GET /wp/v2/block-patterns/categories} with {@code qwpatterns} active. */
    static final String CATEGORIES =
            "[{\"name\":\"banner\",\"label\":\"Banners\",\"description\":\"Bold sections designed to "
                    + "showcase key content.\"},{\"name\":\"buttons\",\"label\":\"Buttons\",\"description\":\"P"
                    + "atterns that contain buttons and call to actions.\"},{\"name\":\"columns\",\"label\":\"C"
                    + "olumns\",\"description\":\"Multi-column patterns with more complex layouts.\"},{\"name\""
                    + ":\"text\",\"label\":\"Text\",\"description\":\"Patterns containing mostly text.\"},{\"na"
                    + "me\":\"query\",\"label\":\"Posts\",\"description\":\"Display your latest posts in lists,"
                    + " grids or other layouts.\"},{\"name\":\"featured\",\"label\":\"Featured\",\"description"
                    + "\":\"A set of high quality curated patterns.\"},{\"name\":\"call-to-action\",\"label\":"
                    + "\"Call to action\",\"description\":\"Sections whose purpose is to trigger a specific act"
                    + "ion.\"},{\"name\":\"team\",\"label\":\"Team\",\"description\":\"A variety of designs to "
                    + "display your team members.\"},{\"name\":\"testimonials\",\"label\":\"Testimonials\",\"de"
                    + "scription\":\"Share reviews and feedback about your brand/business.\"},{\"name\":\"servi"
                    + "ces\",\"label\":\"Services\",\"description\":\"Briefly describe what your business does "
                    + "and how you can help.\"},{\"name\":\"contact\",\"label\":\"Contact\",\"description\":\"D"
                    + "isplay your contact information.\"},{\"name\":\"about\",\"label\":\"About\",\"descriptio"
                    + "n\":\"Introduce yourself.\"},{\"name\":\"portfolio\",\"label\":\"Portfolio\",\"descripti"
                    + "on\":\"Showcase your latest work.\"},{\"name\":\"gallery\",\"label\":\"Gallery\",\"descr"
                    + "iption\":\"Different layouts for displaying images.\"},{\"name\":\"media\",\"label\":\"M"
                    + "edia\",\"description\":\"Different layouts containing video or audio.\"},{\"name\":\"vid"
                    + "eos\",\"label\":\"Videos\",\"description\":\"Different layouts containing videos.\"},{\""
                    + "name\":\"audio\",\"label\":\"Audio\",\"description\":\"Different layouts containing audi"
                    + "o.\"},{\"name\":\"posts\",\"label\":\"Posts\",\"description\":\"Display your latest post"
                    + "s in lists, grids or other layouts.\"},{\"name\":\"footer\",\"label\":\"Footers\",\"desc"
                    + "ription\":\"A variety of footer designs displaying information and site navigation.\"},{"
                    + "\"name\":\"header\",\"label\":\"Headers\",\"description\":\"A variety of header designs "
                    + "displaying your site title and navigation.\"},{\"name\":\"navigation\",\"label\":\"Navig"
                    + "ation\",\"description\":\"A variety of designs displaying site navigation.\"},{\"name\":"
                    + "\"qwplug\",\"label\":\"Plugin\"},{\"name\":\"qwp_page\",\"label\":\"Pages\",\"descriptio"
                    + "n\":\"Whole pages\"}]";

    /** The same with {@code qwpatternskid} active. */
    static final String CATEGORIES_KID =
            "[{\"name\":\"banner\",\"label\":\"Banners\",\"description\":\"Bold sections designed to "
                    + "showcase key content.\"},{\"name\":\"buttons\",\"label\":\"Buttons\",\"description\":\"P"
                    + "atterns that contain buttons and call to actions.\"},{\"name\":\"columns\",\"label\":\"C"
                    + "olumns\",\"description\":\"Multi-column patterns with more complex layouts.\"},{\"name\""
                    + ":\"text\",\"label\":\"Text\",\"description\":\"Patterns containing mostly text.\"},{\"na"
                    + "me\":\"query\",\"label\":\"Posts\",\"description\":\"Display your latest posts in lists,"
                    + " grids or other layouts.\"},{\"name\":\"featured\",\"label\":\"Featured\",\"description"
                    + "\":\"A set of high quality curated patterns.\"},{\"name\":\"call-to-action\",\"label\":"
                    + "\"Call to action\",\"description\":\"Sections whose purpose is to trigger a specific act"
                    + "ion.\"},{\"name\":\"team\",\"label\":\"Team\",\"description\":\"A variety of designs to "
                    + "display your team members.\"},{\"name\":\"testimonials\",\"label\":\"Testimonials\",\"de"
                    + "scription\":\"Share reviews and feedback about your brand/business.\"},{\"name\":\"servi"
                    + "ces\",\"label\":\"Services\",\"description\":\"Briefly describe what your business does "
                    + "and how you can help.\"},{\"name\":\"contact\",\"label\":\"Contact\",\"description\":\"D"
                    + "isplay your contact information.\"},{\"name\":\"about\",\"label\":\"About\",\"descriptio"
                    + "n\":\"Introduce yourself.\"},{\"name\":\"portfolio\",\"label\":\"Portfolio\",\"descripti"
                    + "on\":\"Showcase your latest work.\"},{\"name\":\"gallery\",\"label\":\"Gallery\",\"descr"
                    + "iption\":\"Different layouts for displaying images.\"},{\"name\":\"media\",\"label\":\"M"
                    + "edia\",\"description\":\"Different layouts containing video or audio.\"},{\"name\":\"vid"
                    + "eos\",\"label\":\"Videos\",\"description\":\"Different layouts containing videos.\"},{\""
                    + "name\":\"audio\",\"label\":\"Audio\",\"description\":\"Different layouts containing audi"
                    + "o.\"},{\"name\":\"posts\",\"label\":\"Posts\",\"description\":\"Display your latest post"
                    + "s in lists, grids or other layouts.\"},{\"name\":\"footer\",\"label\":\"Footers\",\"desc"
                    + "ription\":\"A variety of footer designs displaying information and site navigation.\"},{"
                    + "\"name\":\"header\",\"label\":\"Headers\",\"description\":\"A variety of header designs "
                    + "displaying your site title and navigation.\"},{\"name\":\"navigation\",\"label\":\"Navig"
                    + "ation\",\"description\":\"A variety of designs displaying site navigation.\"},{\"name\":"
                    + "\"qwplug\",\"label\":\"Plugin\"},{\"name\":\"qwpk_extra\",\"label\":\"Kid extras\"},{\"n"
                    + "ame\":\"qwp_page\",\"label\":\"Pages\",\"description\":\"Whole pages\"}]";

    /** A pattern block naming {@code qwpatterns/<slug>}, rendered with {@code qwpatterns} active, by slug. */
    static final Map<String, String> RENDERED = Map.ofEntries(
            Map.entry("full", "<p class=\"wp-block-paragraph\">a-full</p>\n"),
            Map.entry("dynamic", "<p>Tom &amp; &quot;Jerry&quot; &lt;b&gt;</p>\n"),
            Map.entry(
                    "asset",
                    "<p class=\"wp-block-paragraph\"><a href=\"http://example.org/wp-content/themes/qwpattern"
                            + "s/assets/a.png\">Tom &amp; &quot;Jerry&quot; &lt;b&gt;</a> http://example.org/</p>\n"),
            Map.entry(
                    "part",
                    "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwpatterns header<"
                            + "/p>\n</div>\n\n\n<div class=\"wp-block-group qwp--box\"><div class=\"wp-block-group__inn"
                            + "er-container is-layout-flow wp-block-group-is-layout-flow\"><p class=\"wp-block-paragrap"
                            + "h\">in a group</p></div></div>\n\n"),
            Map.entry("dup", "<p class=\"wp-block-paragraph\">m-dup</p>\n"),
            Map.entry("vw-0", "<p>plugin</p>"),
            Map.entry("nested", "<p class=\"wp-block-paragraph\">nested</p>\n"),
            Map.entry("missing", ""));

    /** The same with {@code qwpatternskid} active. */
    static final Map<String, String> RENDERED_KID = Map.ofEntries(
            Map.entry("full", "<p>child full</p>\n"),
            Map.entry("dynamic", "<p>Tom &amp; &quot;Jerry&quot; &lt;b&gt;</p>\n"),
            Map.entry(
                    "asset",
                    "<p class=\"wp-block-paragraph\"><a href=\"http://example.org/wp-content/themes/qwpattern"
                            + "s/assets/a.png\">Tom &amp; &quot;Jerry&quot; &lt;b&gt;</a> http://example.org/</p>\n"),
            Map.entry(
                    "part",
                    "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwpatterns header<"
                            + "/p>\n</div>\n\n\n<div class=\"wp-block-group qwp--box\"><div class=\"wp-block-group__inn"
                            + "er-container is-layout-flow wp-block-group-is-layout-flow\"><p class=\"wp-block-paragrap"
                            + "h\">in a group</p></div></div>\n\n"),
            Map.entry("dup", "<p class=\"wp-block-paragraph\">m-dup</p>\n"),
            Map.entry("vw-0", "<p>plugin</p>"),
            Map.entry("nested", "<p class=\"wp-block-paragraph\">nested</p>\n"),
            Map.entry("missing", ""));

    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwpatterns", "qwpatternskid", "qwapiq", "qwrv")) {
            Path root = Path.of(JAR_THEMES + theme);
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(Files::isRegularFile)
                        .forEach(file -> jar.addAsResource(
                                file.toFile(),
                                THEMES + theme + "/" + root.relativize(file).toString()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /**
     * A plugin's registrations on {@code init}: a pattern under a name {@code qwpatterns} has, a pattern of its own
     * and a category.
     */
    @ApplicationScoped
    public static class Plugin implements BlockPatternProvider, BlockPatternCategoryProvider {

        @Override
        public List<BlockPattern> patterns() {
            return List.of(
                    BlockPattern.builder("qwpatterns/vw-0", "Plugin VW", "<p>plugin</p>")
                            .build(),
                    BlockPattern.builder("qwplug/extra", "Plugin Extra", "<p>extra</p>")
                            .categories(List.of("qwplug"))
                            .build());
        }

        @Override
        public List<BlockPatternCategory> categories() {
            return List.of(new BlockPatternCategory("qwplug", Optional.of("Plugin"), Optional.empty()));
        }

        @Override
        public int order() {
            return 1000;
        }
    }

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    BlockPatternRegistry patterns;

    @Inject
    BlockPatternCategoryRegistry categories;

    @Inject
    BlockRenders renders;

    @Test
    void registryAsWordPress() throws Exception {
        SiteId site = site("qwpatterns", "qwpatterns");
        assertThat(registered(site)).containsExactlyElementsOf(withHost(REGISTERED, site));
        SiteId kid = site("qwpatternskid", "qwpatterns");
        assertThat(registered(kid)).containsExactlyElementsOf(withHost(REGISTERED_KID, kid));
        // a lookup finds what the list holds, the plugin's pattern over the theme's
        assertThat(inRequest(kid, () -> patterns.find("qwpatterns/full").map(ThemePatternsDbTest::line)))
                .contains(REGISTERED_KID.get(0));
        assertThat(inRequest(kid, () -> patterns.find("qwpatterns/vw-0").map(BlockPattern::title)))
                .contains("Plugin VW");
        assertThat(inRequest(site, () -> patterns.find("qwpatternskid/only"))).isEmpty();
        assertThat(inRequest(site, () -> patterns.find("qwpatterns/dup").map(BlockPattern::title)))
                .contains("Dup First");
        assertThat(inRequest(
                        kid,
                        () -> categories.all().stream()
                                .map(BlockPatternCategory::name)
                                .toList()))
                .endsWith("navigation", "qwplug", "qwpk_extra", "qwp_page");
    }

    /**
     * Pattern files in WordPress's order: a folder's files where the folder's name sorts, so {@code sub/a.html} is the
     * first file of {@code qwrv/dup}; nothing from {@code vendor/} or {@code node_modules/}; an infinite viewport width
     * is 0.
     */
    @Test
    void filesAsWordPressWalksThem() throws Exception {
        SiteId site = site("qwrv", "qwrv");
        // the core patterns first (qwrv keeps core-block-patterns), then the theme's files, then the plugin's
        List<String> expected = new ArrayList<>(CORE_PATTERNS.stream()
                .map(name -> name + " | " + coreTitle(name) + " | null")
                .toList());
        expected.addAll(List.of(
                "qwrv/dup | Sub dir A | null",
                "qwrv/subdash | Sub dash B | null",
                "qwrv/subdot | Sub dot | null",
                "qwrv/vwinf | VW inf | 0",
                "qwrv/vwninf | VW ninf | 0",
                "qwpatterns/vw-0 | Plugin VW | null",
                "qwplug/extra | Plugin Extra | null"));
        assertThat(inRequest(
                        site,
                        () -> patterns.all().stream()
                                .map(p -> p.name() + " | " + p.title() + " | "
                                        + p.viewportWidth().map(String::valueOf).orElse("null"))
                                .toList()))
                .containsExactlyElementsOf(expected);
    }

    @Test
    void restAsWordPress() throws Exception {
        for (String stylesheet : List.of("qwpatterns", "qwpatternskid")) {
            boolean kid = stylesheet.equals("qwpatternskid");
            SiteId site = site(stylesheet, "qwpatterns");
            long admin = administrator(site);
            Response answer = get(site, admin, "/wp-json/wp/v2/block-patterns/patterns");
            assertThat(answer.statusCode()).as(stylesheet).isEqualTo(200);
            assertThat(json(answer.asString()))
                    .as(stylesheet)
                    .isEqualTo(json((kid ? REST_KID : REST).replace(HOST, home(site))));
            Response listed = get(site, admin, "/wp-json/wp/v2/block-patterns/categories");
            assertThat(listed.statusCode()).as(stylesheet).isEqualTo(200);
            JsonNode answered = json(listed.asString());
            assertThat(categoriesWithoutCoreDescriptions(answered))
                    .as(stylesheet)
                    .isEqualTo(categoriesWithoutCoreDescriptions(json(kid ? CATEGORIES_KID : CATEGORIES)));
            JsonNode data = CoreAssets.json("data/core-pattern-categories.json");
            for (int i = 0; i < data.size(); i++) {
                assertThat(answered.get(i).get("description"))
                        .as(stylesheet + " " + data.get(i).get("name"))
                        .isEqualTo(data.get(i).get("description"));
            }
        }
    }

    @Test
    void patternBlockRendersThemePatterns() throws Exception {
        for (String stylesheet : List.of("qwpatterns", "qwpatternskid")) {
            SiteId site = site(stylesheet, "qwpatterns");
            Map<String, String> expected = stylesheet.equals("qwpatterns") ? RENDERED : RENDERED_KID;
            for (Map.Entry<String, String> entry : expected.entrySet()) {
                assertThat(inRequest(site, () -> renders.doBlocks(block(entry.getKey()))))
                        .as(stylesheet + " " + entry.getKey())
                        .isEqualTo(entry.getValue().replace(HOST, home(site)));
            }
        }
    }

    /** Two sites, one on the pattern theme and one on a theme without patterns, asked in turn from two threads. */
    @Test
    void eachSiteSeesItsThemesPatterns() throws Exception {
        SiteId withPatterns = site("qwpatterns", "qwpatterns");
        SiteId without = site("qwapiq", "qwapiq");
        long patternsAdmin = administrator(withPatterns);
        long withoutAdmin = administrator(without);
        List<String> themeNames = new ArrayList<>();
        json(REST).forEach(item -> themeNames.add(item.get("name").asText()));
        List<String> categoryNames = new ArrayList<>();
        json(CATEGORIES).forEach(item -> categoryNames.add(item.get("name").asText()));
        List<String> apiqNames = new ArrayList<>(CORE_PATTERNS);
        apiqNames.addAll(List.of("qwpatterns/vw-0", "qwplug/extra"));
        List<String> plainCategories =
                categoryNames.stream().filter(name -> !name.equals("qwp_page")).toList();
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(120), () -> {
                List<Future<?>> runs = new ArrayList<>();
                for (int thread = 0; thread < 2; thread++) {
                    int first = thread;
                    runs.add(threads.submit(() -> {
                        for (int i = 0; i < 100; i++) {
                            boolean mine = (i + first) % 2 == 0;
                            SiteId site = mine ? withPatterns : without;
                            long admin = mine ? patternsAdmin : withoutAdmin;
                            assertThat(names(get(site, admin, "/wp-json/wp/v2/block-patterns/patterns")))
                                    .isEqualTo(mine ? themeNames : apiqNames);
                            assertThat(names(get(site, admin, "/wp-json/wp/v2/block-patterns/categories")))
                                    .isEqualTo(mine ? categoryNames : plainCategories);
                            assertThat(inRequest(site, () -> renders.doBlocks(block("dynamic"))))
                                    .isEqualTo(mine ? RENDERED.get("dynamic") : "");
                        }
                        return null;
                    }));
                }
                for (Future<?> run : runs) {
                    run.get();
                }
            });
        } finally {
            threads.shutdownNow();
        }
    }

    // ---- helpers

    /** A pattern as WordPress's registry entry reads: name, title and each field, absent ones as {@code -}. */
    static String line(BlockPattern pattern) {
        return String.join(
                " | ",
                pattern.name(),
                pattern.title(),
                "desc=" + pattern.description().orElse("-"),
                "vw=" + pattern.viewportWidth().map(String::valueOf).orElse("-"),
                "ins=" + pattern.inserter().map(String::valueOf).orElse("-"),
                "cat=" + list(pattern.categories().map(HeaderList::values)),
                "kw=" + list(pattern.keywords().map(HeaderList::values)),
                "bt=" + list(pattern.blockTypes().map(HeaderList::values)),
                "pt=" + list(pattern.postTypes().map(HeaderList::values)),
                "tt=" + list(pattern.templateTypes().map(HeaderList::values)),
                pattern.content());
    }

    private static String list(Optional<List<String>> values) {
        return values.map(list -> "[" + String.join(",", list) + "]").orElse("-");
    }

    private static String block(String slug) {
        return "<!-- wp:pattern {\"slug\":\"qwpatterns/" + slug + "\"} /-->";
    }

    private List<String> registered(SiteId site) throws Exception {
        return inRequest(
                site,
                () -> patterns.all().stream().map(ThemePatternsDbTest::line).toList());
    }

    private List<String> withHost(List<String> lines, SiteId site) {
        String home = home(site);
        return lines.stream().map(line -> line.replace(HOST, home)).toList();
    }

    /** The title of the core pattern {@code name} in the core data. */
    private static String coreTitle(String name) {
        for (JsonNode pattern : CoreAssets.json("data/core-patterns.json")) {
            if (pattern.get("name").asText().equals(name)) {
                return pattern.get("title").asText();
            }
        }
        return "";
    }

    /** The categories with the descriptions of the core categories left out (they are compared with the data). */
    private static JsonNode categoriesWithoutCoreDescriptions(JsonNode list) {
        JsonNode copy = list.deepCopy();
        copy.forEach(item -> {
            if (CORE_CATEGORIES.contains(item.get("name").asText())) {
                ((ObjectNode) item).remove("description");
            }
        });
        return copy;
    }

    private static List<String> names(Response response) {
        assertThat(response.statusCode()).isEqualTo(200);
        List<String> names = new ArrayList<>();
        json(response.asString()).forEach(item -> names.add(item.get("name").asText()));
        return names;
    }

    private static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A new site whose active theme is {@code stylesheet} (with the template {@code template}), named as WordPress's. */
    private SiteId site(String stylesheet, String template) throws Exception {
        String domain = "patterns-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId site = system.call(
                () -> sites.create(NewSite.of(domain, "/", "Patterns")).id());
        scope.run(site, () -> {
            options.set(site, "stylesheet", TextNode.valueOf(stylesheet), true);
            options.set(site, "template", TextNode.valueOf(template), true);
            options.set(site, "blogname", TextNode.valueOf(SITE_NAME), true);
        });
        return site;
    }

    private String domain(SiteId site) {
        return (String) Jdbc.rows(dataSource, "select domain from qw_site where id = ?", site.value())
                .get(0)
                .get(0);
    }

    private String home(SiteId site) {
        return "http://" + domain(site);
    }

    private Response get(SiteId site, long user, String path) {
        return RestAssured.given()
                .header("Host", domain(site))
                .header("Authorization", "Bearer test-" + user)
                .redirects()
                .follow(false)
                .get(path);
    }

    /** A new administrator of {@code site}. */
    private long administrator(SiteId site) {
        String subject = "admin-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)",
                subject,
                "admin",
                "n-" + UUID.randomUUID().toString().replace("-", "").substring(0, 30));
        long user = ((Number) Jdbc.rows(dataSource, "select id from qw_user_profile where subject = ?", subject)
                        .get(0)
                        .get(0))
                .longValue();
        String json = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        Jdbc.update(
                dataSource,
                "insert into qw_site_membership (site_id, user_id, roles, capabilities) values (?, ?, " + json + ", "
                        + json + ")",
                site.value(),
                user,
                "[\"administrator\"]",
                "{}");
        return user;
    }

    /** Runs {@code work} for {@code site} on a new thread inside a new request context, as one request would. */
    private <T> T inRequest(SiteId site, Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(scope.call(site, work));
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
