package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;

/**
 * {@code core/archives} on both databases, on the list blocks' site (the cast of WordPress 7.1.3's php runs: same
 * titles, dates and statuses), with what WordPress writes for the same blocks. The php runs name the posts by title;
 * the ids and addresses here are this site's, and the untitled post's line is its own id.
 */
class ArchivesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            ArchivesDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            Bounded.class);

    static final String UL = "<ul class=\"wp-block-archives-list wp-block-archives\">";

    static final String NOTHING = "<div class=\"wp-block-archives-list wp-block-archives\">No archives to show.</div>";

    /** The dropdown's script, before and after its arguments, as WordPress prints it. */
    static final String SCRIPT_HEAD = "<script>\n( ( [ dropdownId, homeUrl ] ) => {\n"
            + "\t\tconst dropdown = document.getElementById( dropdownId );\n"
            + "\t\tfunction onSelectChange() {\n\t\t\tsetTimeout( () => {\n"
            + "\t\t\t\tif ( 'escape' === dropdown.dataset.lastkey ) {\n\t\t\t\t\treturn;\n\t\t\t\t}\n"
            + "\t\t\t\tif ( dropdown.value ) {\n\t\t\t\t\tlocation.href = dropdown.value;\n\t\t\t\t}\n"
            + "\t\t\t}, 250 );\n\t\t}\n"
            + "\t\tfunction onKeyUp( event ) {\n\t\t\tif ( 'Escape' === event.key ) {\n"
            + "\t\t\t\tdropdown.dataset.lastkey = 'escape';\n\t\t\t} else {\n"
            + "\t\t\t\tdelete dropdown.dataset.lastkey;\n\t\t\t}\n\t\t}\n"
            + "\t\tfunction onClick() {\n\t\t\tdelete dropdown.dataset.lastkey;\n\t\t}\n"
            + "\t\tdropdown.addEventListener( 'keyup', onKeyUp );\n"
            + "\t\tdropdown.addEventListener( 'click', onClick );\n"
            + "\t\tdropdown.addEventListener( 'change', onSelectChange );\n\t} )( ";

    static final String SCRIPT_TAIL = " );\n//# sourceURL=block_core_archives_build_dropdown_script\n</script>\n";

    /** The site's months in the php runs: the query, the text and the published posts. */
    static final String[][] MONTHS = {
        {"?m=202612", "December 2026", "1"},
        {"?m=202507", "July 2025", "2"},
        {"?m=202506", "June 2025", "1"},
        {"?m=202505", "May 2025", "2"},
        {"?m=202503", "March 2025", "2"},
        {"?m=202502", "February 2025", "1"},
        {"?m=202501", "January 2025", "2"}
    };

    static final String[][] YEARS = {{"?m=2026", "2026", "1"}, {"?m=2025", "2025", "10"}};

    static final String[][] DAYS = {
        {"?m=20261203", "December 3, 2026", "1"},
        {"?m=20250708", "July 8, 2025", "1"},
        {"?m=20250707", "July 7, 2025", "1"},
        {"?m=20250606", "June 6, 2025", "1"},
        {"?m=20250520", "May 20, 2025", "1"},
        {"?m=20250505", "May 5, 2025", "1"},
        {"?m=20250315", "March 15, 2025", "1"},
        {"?m=20250303", "March 3, 2025", "1"},
        {"?m=20250210", "February 10, 2025", "1"},
        {"?m=20250120", "January 20, 2025", "1"},
        {"?m=20250105", "January 5, 2025", "1"}
    };

    /** The weeks under a start of week of 1 (Monday). */
    static final String[][] WEEKS = {
        {"?m=2026&#038;w=49", "November 30, 2026&#8211;December 6, 2026", "1"},
        {"?m=2025&#038;w=28", "July 7, 2025&#8211;July 13, 2025", "2"},
        {"?m=2025&#038;w=23", "June 2, 2025&#8211;June 8, 2025", "1"},
        {"?m=2025&#038;w=21", "May 19, 2025&#8211;May 25, 2025", "1"},
        {"?m=2025&#038;w=19", "May 5, 2025&#8211;May 11, 2025", "1"},
        {"?m=2025&#038;w=11", "March 10, 2025&#8211;March 16, 2025", "1"},
        {"?m=2025&#038;w=10", "March 3, 2025&#8211;March 9, 2025", "1"},
        {"?m=2025&#038;w=7", "February 10, 2025&#8211;February 16, 2025", "1"},
        {"?m=2025&#038;w=4", "January 20, 2025&#8211;January 26, 2025", "1"},
        {"?m=2025&#038;w=1", "December 30, 2024&#8211;January 5, 2025", "1"}
    };

    /** The published posts, newest first. */
    static final List<String> BY_DATE = List.of(
            "kilo", "classic", "mike", "juliet", "india", "hotel", "echo", "delta", "charlie", "bravo", "alpha");

    /** The published posts by title, the untitled one first. */
    static final List<String> BY_TITLE = List.of(
            "juliet", "alpha", "bravo", "charlie", "classic", "delta", "echo", "hotel", "india", "kilo", "mike");

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    LinkBuilder links;

    @Inject
    Options options;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    PostFixtures.ListSite site;

    String home;

    private final List<Runnable> undo = new ArrayList<>();

    private final Set<String> remembered = new HashSet<>();

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
        option("date_format", TextNode.valueOf("F j, Y"));
        option("start_of_week", IntNode.valueOf(1));
        home = CoreRenders.inRequest(scope -> links.home()).html();
    }

    @AfterEach
    void cleanUp() throws Exception {
        for (Runnable step : undo) {
            step.run();
        }
        undo.clear();
        remembered.clear();
        fixtures.cleanUp();
    }

    @Test
    void monthlyWithAndWithoutCounts() {
        // php: every month with a published post, newest first; counts after the link
        assertThat(onHome(ar("{}") + ar("{\"showPostCounts\":true}")))
                .isEqualTo(UL + lines(MONTHS, false, -1) + "</ul>" + UL + lines(MONTHS, true, -1) + "</ul>");
    }

    @Test
    void theCurrentMonthComesFromTheYearAndMonthVariables() {
        // php: ?m=202501 leaves year and monthnum empty, so no month is current
        assertThat(render(ar("{}"), dateArchive(Map.of("m", "202501")), Optional.empty()))
                .isEqualTo(UL + lines(MONTHS, false, -1) + "</ul>");
        // php: /2025/01/ and ?year=2025&monthnum=1 mark January
        assertThat(render(ar("{}"), dateArchive(Map.of("year", "2025", "monthnum", "1")), Optional.empty()))
                .isEqualTo(UL + lines(MONTHS, false, 6) + "</ul>");
        // php: a search narrowed to a month is an archive too
        MainQuery search = main(
                Set.of("is_search", "is_archive", "is_date", "is_month"),
                Map.of("s", "a", "year", "2025", "monthnum", "1"),
                Optional.empty());
        assertThat(render(ar("{}"), search, Optional.empty())).isEqualTo(UL + lines(MONTHS, false, 6) + "</ul>");
        // php: the same variables on a request that is not an archive mark nothing
        MainQuery home = main(Set.of("is_home"), Map.of("year", "2025", "monthnum", "1"), Optional.empty());
        assertThat(render(ar("{}"), home, Optional.empty())).isEqualTo(UL + lines(MONTHS, false, -1) + "</ul>");
    }

    @Test
    void eachTypeMarksItsOwnGroup() {
        // php: on ?year=2025&monthnum=1&day=5 the month, the year and the day are current, and the post the day's
        // archive set up as the global post
        MainQuery day = main(
                Set.of("is_archive", "is_date", "is_day"),
                Map.of("year", "2025", "monthnum", "1", "day", "5"),
                Optional.of(site.post("alpha")));
        assertThat(render(every(""), day, Optional.of(site.post("alpha"))))
                .isEqualTo("[monthly]" + UL + lines(MONTHS, false, 6) + "</ul>"
                        + "[yearly]" + UL + lines(YEARS, false, 1) + "</ul>"
                        + "[daily]" + UL + lines(DAYS, false, 10) + "</ul>"
                        + "[weekly]" + UL + lines(WEEKS, false, -1) + "</ul>"
                        + "[postbypost]" + UL + posts(BY_DATE, "alpha") + "</ul>"
                        + "[alpha]" + UL + posts(BY_TITLE, "alpha") + "</ul>");
        // php: on ?year=2025&w=1 the year and the week are current
        MainQuery week = main(
                Set.of("is_archive", "is_date"), Map.of("year", "2025", "w", "1"), Optional.of(site.post("alpha")));
        assertThat(render(ar("{\"type\":\"yearly\"}") + ar("{\"type\":\"weekly\"}"), week, Optional.empty()))
                .isEqualTo(UL + lines(YEARS, false, 1) + "</ul>" + UL + lines(WEEKS, false, 9) + "</ul>");
    }

    @Test
    void everyTypeOnASinglePost() {
        // php: yearly with counts, daily, weekly, postbypost and alpha, the post's own line current, and an unknown
        // type with nothing to show
        PostSnapshot alpha = site.post("alpha");
        String markup = ar("{\"type\":\"yearly\",\"showPostCounts\":true}")
                + ar("{\"type\":\"daily\"}")
                + ar("{\"type\":\"weekly\"}")
                + ar("{\"type\":\"postbypost\"}")
                + ar("{\"type\":\"alpha\"}")
                + ar("{\"type\":\"bogus\"}");
        assertThat(render(markup, TestMainQueries.singular(alpha), Optional.of(alpha)))
                .isEqualTo(UL + lines(YEARS, true, -1) + "</ul>" + UL + lines(DAYS, false, -1) + "</ul>" + UL
                        + lines(WEEKS, false, -1) + "</ul>" + UL + posts(BY_DATE, "alpha") + "</ul>" + UL
                        + posts(BY_TITLE, "alpha") + "</ul>" + NOTHING);
    }

    @Test
    void theGlobalPostIsCurrent() {
        // php: on the home page the sticky post is the global post; without a global post nothing is current
        String markup = ar("{\"type\":\"postbypost\"}") + ar("{\"type\":\"alpha\",\"displayAsDropdown\":true}");
        assertThat(onHome(markup))
                .startsWith(UL + posts(BY_DATE, "charlie") + "</ul>")
                .contains(option(site.post("charlie"), "Charlie", true));
        assertThat(render(markup, null, Optional.empty()))
                .startsWith(UL + posts(BY_DATE, "") + "</ul>")
                .contains(option(site.post("charlie"), "Charlie", false));
    }

    @Test
    void onlyTheBlocksArgumentsApply() {
        // QuarkWord has no widget_archives_args or widget_archives_dropdown_args filter: the lists are the block's
        // own, as WordPress's are without them (php; a filter setting limit 1 would keep one line of each)
        assertThat(onHome(ar("{\"showPostCounts\":true}") + ar("{\"displayAsDropdown\":true,\"type\":\"yearly\"}")))
                .isEqualTo(
                        UL + lines(MONTHS, true, -1) + "</ul>" + dropdown(1, "", "Select Year", options(YEARS, false)));
    }

    @Test
    void dropdownsNumberedPerRequest() {
        // php: three dropdowns on one page take ids 1 to 3; a hidden label; counts inside the options; an unknown
        // type lists nothing under Select Post
        String html = onHome(ar("{\"displayAsDropdown\":true}")
                + ar("{\"displayAsDropdown\":true,\"showLabel\":false,\"type\":\"yearly\",\"showPostCounts\":true}")
                + ar("{\"displayAsDropdown\":true,\"type\":\"bogus\"}"));
        assertThat(html)
                .isEqualTo(dropdown(1, "", "Select Month", options(MONTHS, false))
                        + dropdown(2, " screen-reader-text", "Select Year", options(YEARS, true))
                        + dropdown(3, "", "Select Post", ""));
    }

    @Test
    void aSiteWithoutPosts() throws Exception {
        // php: no published post: nothing to show in a list, and an empty dropdown of each type
        SiteId empty = fixtures.site("archives-empty");
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        String[] types = {"monthly", "yearly", "daily", "weekly", "postbypost", "alpha"};
        String[] labels = {"Select Month", "Select Year", "Select Day", "Select Week", "Select Post", "Select Post"};
        for (String type : types) {
            markup.append(ar("{\"type\":\"" + type + "\"}"));
            expected.append(NOTHING);
        }
        for (int i = 0; i < types.length; i++) {
            markup.append(ar("{\"type\":\"" + types[i] + "\",\"displayAsDropdown\":true,\"showLabel\":false}"));
            expected.append(dropdown(i + 1, " screen-reader-text", labels[i], ""));
        }
        String emptyHome = sites.call(empty, () -> ScopeAccess.run(() -> links.home()));
        assertThat(renderOn(empty, markup.toString(), null, Optional.empty()))
                .isEqualTo(expected.toString().replace(home, emptyHome));
    }

    @Test
    void attributesAsTheSchemaAndPhpReadThem() {
        // php: a type that is not a text is the default (monthly); an empty one lists months, under Select Post in a
        // dropdown; any other text lists nothing; flags are PHP's truthiness of what the schema keeps
        String html = onHome("[t5]" + ar("{\"type\":5}") + "[tempty]" + ar("{\"type\":\"\"}") + "[tY]"
                + ar("{\"type\":\"Yearly\"}") + "[tnul]" + ar("{\"type\":\"yearly\\u0000x\"}") + "[cfalse]"
                + ar("{\"type\":\"yearly\",\"showPostCounts\":\"false\"}") + "[c0]"
                + ar("{\"type\":\"yearly\",\"showPostCounts\":\"0\"}") + "[cyes]"
                + ar("{\"type\":\"yearly\",\"showPostCounts\":\"yes\"}") + "[d0]"
                + ar("{\"type\":\"yearly\",\"displayAsDropdown\":\"0\"}") + "[lempty]"
                + ar("{\"type\":\"yearly\",\"displayAsDropdown\":true,\"showLabel\":\"\"}") + "[l0]"
                + ar("{\"type\":\"yearly\",\"displayAsDropdown\":true,\"showLabel\":\"0\"}") + "[e]"
                + ar("{\"type\":\"\",\"displayAsDropdown\":true}") + "[b]"
                + ar("{\"type\":\"weekly \",\"displayAsDropdown\":true,\"showPostCounts\":true}"));
        assertThat(html)
                .isEqualTo("[t5]" + UL + lines(MONTHS, false, -1) + "</ul>"
                        + "[tempty]" + UL + lines(MONTHS, false, -1) + "</ul>"
                        + "[tY]" + NOTHING + "[tnul]" + NOTHING
                        + "[cfalse]" + UL + lines(YEARS, true, -1) + "</ul>"
                        + "[c0]" + UL + lines(YEARS, false, -1) + "</ul>"
                        + "[cyes]" + UL + lines(YEARS, false, -1) + "</ul>"
                        + "[d0]" + UL + lines(YEARS, false, -1) + "</ul>"
                        + "[lempty]" + dropdown(1, "", "Select Year", options(YEARS, false))
                        + "[l0]" + dropdown(2, " screen-reader-text", "Select Year", options(YEARS, false))
                        + "[e]" + dropdown(3, "", "Select Post", options(MONTHS, false))
                        + "[b]" + dropdown(4, "", "Select Post", ""));
    }

    @Test
    void hostileSavedValues() {
        // php: PHP's casts of saved values, a NUL and a type of about a megabyte: the schema keeps no other type than
        // a text, a type WordPress does not know lists nothing, and flags that are not booleans count as absent
        String[] types = {"\"3.7\"", "\"1e1\"", "\" 7\"", "\"7abc\"", "\"monthly\\u0000\""};
        String[] defaults = {
            "-0", "9223372036854775807", "9223372036854775808", "1e400", "true", "[\"monthly\"]", "{\"a\":\"monthly\"}"
        };
        String[] counts = {
            "\"3.7\"", "\"1e1\"", "\" 7\"", "-0", "9223372036854775808", "1e400", "[1]", "{\"a\":1}", "\"\\u0000\""
        };
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (String type : types) {
            markup.append(ar("{\"type\":" + type + "}"));
            expected.append(NOTHING);
        }
        for (String type : defaults) {
            markup.append(ar("{\"type\":" + type + "}"));
            expected.append(UL).append(lines(MONTHS, false, -1)).append("</ul>");
        }
        for (String count : counts) {
            markup.append(ar("{\"type\":\"yearly\",\"showPostCounts\":" + count + "}"));
            expected.append(UL).append(lines(YEARS, false, -1)).append("</ul>");
        }
        markup.append(ar("{\"type\":\"yearly\",\"displayAsDropdown\":1e400}"))
                .append(ar("{\"type\":\"yearly\",\"displayAsDropdown\":[true]}"));
        expected.append(UL).append(lines(YEARS, false, -1)).append("</ul>");
        expected.append(UL).append(lines(YEARS, false, -1)).append("</ul>");
        markup.append(ar("{\"type\":\"yearly\",\"displayAsDropdown\":true,\"showLabel\":\"7abc\"}"))
                .append(ar("{\"type\":\"yearly\",\"displayAsDropdown\":true,\"showLabel\":{\"a\":0}}"));
        expected.append(dropdown(1, "", "Select Year", options(YEARS, false)));
        expected.append(dropdown(2, "", "Select Year", options(YEARS, false)));
        assertThat(onHome(markup.toString())).isEqualTo(expected.toString());

        String big = "monthly".repeat(150_000);
        String html = Bounded.bounded(
                "archives of a megabyte type",
                2L * big.length(),
                () -> onHome(ar("{\"type\":\"" + big + "\"}")
                        + ar("{\"type\":\"" + big + "\",\"displayAsDropdown\":true}")));
        assertThat(html).isEqualTo(NOTHING + dropdown(1, "", "Select Post", ""));
    }

    @Test
    void wrapperSupports() throws Exception {
        // php: the supports' classes, style and anchor on the list, the dropdown and the empty list
        String markup = ar("{\"type\":\"yearly\",\"className\":\"my \\\"x\",\"anchor\":\"an\",\"align\":\"wide\","
                        + "\"style\":{\"color\":{\"text\":\"#f00\"},\"spacing\":{\"padding\":\"3px\"}},"
                        + "\"fontSize\":\"large\"}")
                + ar("{\"type\":\"yearly\",\"displayAsDropdown\":true,\"className\":\"dd\",\"anchor\":\"an2\","
                        + "\"backgroundColor\":\"red\"}")
                + ar("{\"type\":\"bogus\",\"className\":\"c3\",\"anchor\":\"a1\",\"style\":{\"color\":{\"text\":"
                        + "\"#0f0\"}}}");
        assertThat(onHome(markup))
                .isEqualTo("<ul style=\"color:#f00;padding:3px\" class=\"wp-block-archives-list alignwide my &quot;x"
                        + " wp-block-archives has-text-color has-large-font-size\" id=\"an\">" + lines(YEARS, false, -1)
                        + "</ul><div class=\"wp-block-archives-dropdown dd wp-block-archives has-background"
                        + " has-red-background-color\" id=\"an2\">"
                        + dropdownInside(1, "", "Select Year", options(YEARS, false))
                        + "<div style=\"color:#0f0\" class=\"wp-block-archives-list c3 wp-block-archives"
                        + " has-text-color\" id=\"a1\">No archives to show.</div>");
    }

    @Test
    void titlesOfPosts() throws Exception {
        // php: the title through the_title's filters with its tags stripped, then texturized; the id when the stored
        // title is empty or "0"; never the protected or private prefix
        PostSnapshot quotes = titled("Tom's \"big\" <b>day</b> & more -- yes...", "2026-12-10");
        PostSnapshot zero = titled("0", "2026-12-09");
        PostSnapshot markupOnly = titled("<b></b>", "2026-12-08");
        PostSnapshot entities = titled("&amp; &lt;x&gt; &#8220;", "2026-12-07");
        PostSnapshot script = titled("K", "2026-12-06");
        rawTitle(script, "K<script>alert(1)</script>'q\"");
        PostSnapshot zeroPoint = titled("0.0", "2026-12-05");
        String html = render(
                ar("{\"type\":\"postbypost\"}") + ar("{\"type\":\"postbypost\",\"displayAsDropdown\":true}"),
                null,
                Optional.empty());
        String lines = li(link(quotes), "Tom&#8217;s &#8220;big&#8221; day &amp; more &#8212; yes&#8230;", "", false)
                + li(link(zero), Long.toString(zero.id().value()), "", false)
                + li(link(markupOnly), "", "", false)
                + li(link(entities), "&amp; &lt;x&gt; &#8220;", "", false)
                + li(link(script), "Kalert(1)&#8216;q&#8221;", "", false)
                + li(link(zeroPoint), "0.0", "", false)
                + posts(BY_DATE, "");
        assertThat(html).startsWith(UL + lines + "</ul>");
        assertThat(html)
                .contains(option(quotes, "Tom&#8217;s &#8220;big&#8221; day &amp; more &#8212; yes&#8230;", false)
                        + option(zero, Long.toString(zero.id().value()), false)
                        + option(markupOnly, "", false)
                        + option(entities, "&amp; &lt;x&gt; &#8220;", false)
                        + option(script, "Kalert(1)&#8216;q&#8221;", false)
                        + option(zeroPoint, "0.0", false));
        assertThat(html).contains(li(link(site.post("echo")), "Echo", "", false));
    }

    @Test
    void dateFormats() throws Exception {
        // php: the day and week texts in the date_format option as stored, texturized and not escaped
        rawOption("date_format", "j \\<\\b\\>F\\<\\/\\b\\> 'y \"Y\" l");
        String html = onHome(ar("{\"type\":\"daily\"}") + ar("{\"type\":\"weekly\"}"));
        assertThat(html)
                .startsWith(UL
                        + li(
                                home + "/?m=20261203",
                                "3 <b>December</b> &#8217;26 &#8220;2026&#8221; Thursday",
                                "",
                                false))
                .contains(li(
                        home + "/?m=2025&#038;w=1",
                        "30 <b>December</b> &#8217;24 &#8220;2024&#8221; Monday&#8211;5 <b>January</b> &#8217;25"
                                + " &#8220;2025&#8221; Sunday",
                        "",
                        false));
        rawOption("date_format", "");
        assertThat(onHome(ar("{\"type\":\"daily\"}") + ar("{\"type\":\"weekly\"}")))
                .startsWith(UL + li(home + "/?m=20261203", "", "", false))
                .contains(li(home + "/?m=2025&#038;w=1", "&#8211;", "", false));
        rawOption("date_format", "F j & Y &amp; --");
        assertThat(onHome(ar("{\"type\":\"daily\"}") + ar("{\"type\":\"weekly\",\"displayAsDropdown\":true}")))
                .startsWith(UL + li(home + "/?m=20261203", "December 3 &#038; 2026 &am12Z; &#8212;", "", false))
                .contains("\t<option value='" + home + "/?m=2025&#038;w=28'> July 7 &#038; 2025 &#038;am07Z;"
                        + " &#8211;&#8211;July 13 &#038; 2025 &#038;pm07Z; &#8212; </option>\n");
    }

    @Test
    void weeksUnderEachStartOfWeek() throws Exception {
        // php: the base posts under start_of_week 8 (weeks counted from Sunday, starting on the Monday after),
        // 13, and the texts "-8", "1.5" and "x" written straight into the option
        option("start_of_week", IntNode.valueOf(8));
        assertThat(onHome(ar("{\"type\":\"weekly\",\"showPostCounts\":true}")))
                .isEqualTo(UL
                        + lines(
                                new String[][] {
                                    {"?m=2026&#038;w=48", "November 30, 2026&#8211;December 6, 2026", "1"},
                                    {"?m=2025&#038;w=27", "July 7, 2025&#8211;July 13, 2025", "2"},
                                    {"?m=2025&#038;w=22", "June 2, 2025&#8211;June 8, 2025", "1"},
                                    {"?m=2025&#038;w=20", "May 19, 2025&#8211;May 25, 2025", "1"},
                                    {"?m=2025&#038;w=18", "May 5, 2025&#8211;May 11, 2025", "1"},
                                    {"?m=2025&#038;w=10", "March 10, 2025&#8211;March 16, 2025", "1"},
                                    {"?m=2025&#038;w=9", "March 3, 2025&#8211;March 9, 2025", "1"},
                                    {"?m=2025&#038;w=6", "February 10, 2025&#8211;February 16, 2025", "1"},
                                    {"?m=2025&#038;w=3", "January 20, 2025&#8211;January 26, 2025", "1"},
                                    {"?m=2025&#038;w=1", "January 6, 2025&#8211;January 12, 2025", "1"}
                                },
                                true,
                                -1)
                        + "</ul>");
        option("start_of_week", IntNode.valueOf(13));
        assertThat(onHome(ar("{\"type\":\"weekly\"}")))
                .startsWith(UL + li(home + "/?m=2026&#038;w=48", "December 5, 2026&#8211;December 11, 2026", "", false))
                .endsWith(
                        li(home + "/?m=2025&#038;w=1", "January 11, 2025&#8211;January 17, 2025", "", false) + "</ul>");
        rawOption("start_of_week", "-8");
        assertThat(onHome(ar("{\"type\":\"weekly\"}")))
                .startsWith(
                        UL + li(home + "/?m=2026&#038;w=48", "November 21, 2026&#8211;November 27, 2026", "", false))
                .endsWith(
                        li(home + "/?m=2025&#038;w=1", "December 28, 2024&#8211;January 3, 2025", "", false) + "</ul>");
        rawOption("start_of_week", "1.5");
        assertThat(onHome(ar("{\"type\":\"weekly\"}")))
                .startsWith(UL + li(home + "/?m=2026&#038;w=49", "November 30, 2026&#8211;December 7, 2026", "", false))
                .contains(li(home + "/?m=2025&#038;w=28", "June 30, 2025&#8211;July 7, 2025", "", false))
                .endsWith(
                        li(home + "/?m=2025&#038;w=1", "December 30, 2024&#8211;January 6, 2025", "", false) + "</ul>");
        rawOption("start_of_week", "x");
        assertThat(onHome(ar("{\"type\":\"weekly\"}"))).isEqualTo(UL + lines(SUNDAY_WEEKS, false, -1) + "</ul>");
    }

    /** The base posts' weeks counted from Sunday. */
    static final String[][] SUNDAY_WEEKS = {
        {"?m=2026&#038;w=48", "November 29, 2026&#8211;December 5, 2026", "1"},
        {"?m=2025&#038;w=27", "July 6, 2025&#8211;July 12, 2025", "2"},
        {"?m=2025&#038;w=22", "June 1, 2025&#8211;June 7, 2025", "1"},
        {"?m=2025&#038;w=20", "May 18, 2025&#8211;May 24, 2025", "1"},
        {"?m=2025&#038;w=18", "May 4, 2025&#8211;May 10, 2025", "1"},
        {"?m=2025&#038;w=10", "March 9, 2025&#8211;March 15, 2025", "1"},
        {"?m=2025&#038;w=9", "March 2, 2025&#8211;March 8, 2025", "1"},
        {"?m=2025&#038;w=6", "February 9, 2025&#8211;February 15, 2025", "1"},
        {"?m=2025&#038;w=3", "January 19, 2025&#8211;January 25, 2025", "1"},
        {"?m=2025&#038;w=1", "January 5, 2025&#8211;January 11, 2025", "1"}
    };

    @Test
    void weeksOverYearEnds() throws Exception {
        // php: two posts in the last days of 2024 and two in the first of 2025, a week apart from 2020 to 2021:
        // the year splits a week into two groups of the same days
        titled("Y1", Instant.parse("2024-12-29T10:00:00Z"));
        titled("Y2", Instant.parse("2024-12-31T23:59:59Z"));
        titled("Y3", Instant.parse("2025-01-01T00:00:00Z"));
        titled("Y4", Instant.parse("2025-01-04T12:00:00Z"));
        titled("Y5", Instant.parse("2020-12-31T08:00:00Z"));
        titled("Y6", Instant.parse("2021-01-03T08:00:00Z"));
        String weekly = ar("{\"type\":\"weekly\",\"showPostCounts\":true}");
        assertThat(onHome(weekly))
                .endsWith(li(home + "/?m=2025&#038;w=1", "December 30, 2024&#8211;January 5, 2025", "&nbsp;(3)", false)
                        + li(home + "/?m=2024&#038;w=53", "December 30, 2024&#8211;January 5, 2025", "&nbsp;(1)", false)
                        + li(
                                home + "/?m=2024&#038;w=52",
                                "December 23, 2024&#8211;December 29, 2024",
                                "&nbsp;(1)",
                                false)
                        + li(home + "/?m=2021&#038;w=0", "December 28, 2020&#8211;January 3, 2021", "&nbsp;(1)", false)
                        + li(home + "/?m=2020&#038;w=53", "December 28, 2020&#8211;January 3, 2021", "&nbsp;(1)", false)
                        + "</ul>");
        option("start_of_week", IntNode.valueOf(0));
        assertThat(onHome(weekly))
                .endsWith(li(home + "/?m=2025&#038;w=1", "January 5, 2025&#8211;January 11, 2025", "&nbsp;(1)", false)
                        + li(home + "/?m=2025&#038;w=0", "December 29, 2024&#8211;January 4, 2025", "&nbsp;(2)", false)
                        + li(home + "/?m=2024&#038;w=52", "December 29, 2024&#8211;January 4, 2025", "&nbsp;(2)", false)
                        + li(home + "/?m=2021&#038;w=1", "January 3, 2021&#8211;January 9, 2021", "&nbsp;(1)", false)
                        + li(home + "/?m=2020&#038;w=52", "December 27, 2020&#8211;January 2, 2021", "&nbsp;(1)", false)
                        + "</ul>");
        option("start_of_week", IntNode.valueOf(3));
        assertThat(onHome(weekly))
                .endsWith(li(home + "/?m=2025&#038;w=0", "January 1, 2025&#8211;January 7, 2025", "&nbsp;(2)", false)
                        + li(home + "/?m=2025&#038;w=52", "January 1, 2025&#8211;January 7, 2025", "&nbsp;(1)", false)
                        + li(
                                home + "/?m=2024&#038;w=51",
                                "December 25, 2024&#8211;December 31, 2024",
                                "&nbsp;(2)",
                                false)
                        + li(home + "/?m=2021&#038;w=52", "December 30, 2020&#8211;January 5, 2021", "&nbsp;(1)", false)
                        + "</ul>");
        rawOption("start_of_week", "-1");
        assertThat(onHome(weekly))
                .endsWith(li(home + "/?m=2025&#038;w=0", "December 28, 2024&#8211;January 3, 2025", "&nbsp;(2)", false)
                        + li(home + "/?m=2024&#038;w=52", "December 28, 2024&#8211;January 3, 2025", "&nbsp;(2)", false)
                        + li(home + "/?m=2021&#038;w=1", "January 2, 2021&#8211;January 8, 2021", "&nbsp;(1)", false)
                        + li(home + "/?m=2020&#038;w=52", "December 26, 2020&#8211;January 1, 2021", "&nbsp;(1)", false)
                        + "</ul>");
    }

    @Test
    void aStartOfWeekWordPressCannotCountFrom() throws Exception {
        // WordPress stops the page when the week's first second leaves PHP's integers (a start_of_week of
        // 9223372036854775807, or the text 1e400), or when PHP cannot read its dates back: the weeks start on Sunday,
        // as without the option
        option("start_of_week", TextNode.valueOf("9223372036854775807"));
        assertThat(onHome(ar("{\"type\":\"weekly\"}"))).isEqualTo(UL + lines(SUNDAY_WEEKS, false, -1) + "</ul>");
        // php: at 99999999999999 the week fits, but PHP cannot read back a date of its year, and WordPress stops
        option("start_of_week", TextNode.valueOf("99999999999999"));
        assertThat(onHome(ar("{\"type\":\"weekly\"}"))).isEqualTo(UL + lines(SUNDAY_WEEKS, false, -1) + "</ul>");
        rawOption("start_of_week", "1e400");
        assertThat(onHome(ar("{\"type\":\"weekly\"}")))
                .startsWith(
                        UL + li(home + "/?m=2026&#038;w=48", "November 29, 2026&#8211;December 5, 2026", "", false));
    }

    @Test
    void localDatesOfTheSiteZone() throws Exception {
        // php: the site in New York before the posts are written: a post at 23:30 on December 31 counts in 2024, the
        // one an hour later in 2025, one in the spring gap and one in the autumn's repeated hour on their days
        option("timezone_string", TextNode.valueOf("America/New_York"));
        titled("NY1", Instant.parse("2025-01-01T04:30:00Z"));
        titled("NY2", Instant.parse("2025-01-01T05:30:00Z"));
        titled("NY3", Instant.parse("2025-03-09T07:30:00Z"));
        titled("NY4", Instant.parse("2025-11-02T05:30:00Z"));
        String html = onHome(ar("{\"type\":\"yearly\",\"showPostCounts\":true}")
                + ar("{\"type\":\"daily\",\"showPostCounts\":true}"));
        assertThat(html)
                .startsWith(UL
                        + lines(
                                new String[][] {
                                    {"?m=2026", "2026", "1"}, {"?m=2025", "2025", "13"}, {"?m=2024", "2024", "1"}
                                },
                                true,
                                -1)
                        + "</ul>")
                .contains(li(home + "/?m=20251102", "November 2, 2025", "&nbsp;(1)", false)
                        + li(home + "/?m=20250708", "July 8, 2025", "&nbsp;(1)", false))
                .contains(li(home + "/?m=20250315", "March 15, 2025", "&nbsp;(1)", false)
                        + li(home + "/?m=20250309", "March 9, 2025", "&nbsp;(1)", false))
                .endsWith(li(home + "/?m=20250105", "January 5, 2025", "&nbsp;(1)", false)
                        + li(home + "/?m=20250101", "January 1, 2025", "&nbsp;(1)", false)
                        + li(home + "/?m=20241231", "December 31, 2024", "&nbsp;(1)", false) + "</ul>");
        assertThat(onHome(ar("{\"type\":\"weekly\",\"showPostCounts\":true}")))
                .contains(
                        li(home + "/?m=2025&#038;w=44", "October 27, 2025&#8211;November 2, 2025", "&nbsp;(1)", false))
                .endsWith(li(home + "/?m=2025&#038;w=1", "December 30, 2024&#8211;January 5, 2025", "&nbsp;(2)", false)
                        + li(home + "/?m=2024&#038;w=53", "December 30, 2024&#8211;January 5, 2025", "&nbsp;(1)", false)
                        + "</ul>");
    }

    @Test
    void statementsStayFlat() throws Exception {
        // every type reads its groups or its posts in one go: as many statements for 11 posts as for 31
        String markup = "";
        for (String type : new String[] {"monthly", "yearly", "daily", "weekly", "postbypost", "alpha"}) {
            markup += ar("{\"type\":\"" + type + "\",\"showPostCounts\":true}")
                    + ar("{\"type\":\"" + type + "\",\"displayAsDropdown\":true}");
        }
        String page = markup;
        onHome(page);
        long few = statements(() -> onHome(page));
        for (int i = 0; i < 20; i++) {
            titled("More " + i, Instant.parse("2024-0" + (1 + i % 9) + "-1" + (i % 10) + "T10:00:00Z"));
        }
        onHome(page);
        long more = statements(() -> onHome(page));
        assertThat(more).isEqualTo(few);
        assertThat(few).isBetween(12L, 40L);
    }

    // ---------------------------------------------------------------------------------------------------------------

    static String ar(String attributes) {
        return "<!-- wp:archives " + attributes + " /-->";
    }

    /** One block of each type after its name, with {@code extra} attributes (a JSON object's members, or empty). */
    static String every(String extra) {
        StringBuilder out = new StringBuilder();
        for (String type : new String[] {"monthly", "yearly", "daily", "weekly", "postbypost", "alpha"}) {
            out.append('[')
                    .append(type)
                    .append(']')
                    .append(ar("{\"type\":\"" + type + "\"" + (extra.isEmpty() ? "" : "," + extra) + "}"));
        }
        return out.toString();
    }

    /** A list line: the link, its text, what follows the link, and whether it is current. */
    static String li(String url, String text, String after, boolean current) {
        return "\t<li><a href='" + url + "'" + (current ? " aria-current=\"page\"" : "") + ">" + text + "</a>" + after
                + "</li>\n";
    }

    /** The lines of {@code groups}, with their counts when asked, the one at {@code current} marked. */
    private String lines(String[][] groups, boolean counts, int current) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < groups.length; i++) {
            out.append(li(
                    home + "/" + groups[i][0],
                    groups[i][1],
                    counts ? "&nbsp;(" + groups[i][2] + ")" : "",
                    i == current));
        }
        return out.toString();
    }

    private String options(String[][] groups, boolean counts) {
        StringBuilder out = new StringBuilder();
        for (String[] group : groups) {
            out.append("\t<option value='")
                    .append(home)
                    .append('/')
                    .append(group[0])
                    .append("'> ")
                    .append(group[1])
                    .append(' ')
                    .append(counts ? "&nbsp;(" + group[2] + ")" : "")
                    .append("</option>\n");
        }
        return out.toString();
    }

    /** The list's lines of the site's posts in {@code order}, {@code current}'s marked. */
    private String posts(List<String> order, String current) {
        StringBuilder out = new StringBuilder();
        for (String key : order) {
            PostSnapshot post = site.post(key);
            String text = key.equals("juliet") ? Long.toString(post.id().value()) : post.title();
            out.append(li(link(post), text, "", key.equals(current)));
        }
        return out.toString();
    }

    private String option(PostSnapshot post, String text, boolean selected) {
        return "\t<option value='" + link(post) + "'" + (selected ? " selected='selected'" : "") + "> " + text
                + " </option>\n";
    }

    private String dropdown(int id, String labelClass, String placeholder, String options) {
        return "<div class=\"wp-block-archives-dropdown wp-block-archives\">"
                + dropdownInside(id, labelClass, placeholder, options);
    }

    /** A dropdown after its opening tag. */
    private String dropdownInside(int id, String labelClass, String placeholder, String options) {
        return "<label for=\"wp-block-archives-" + id + "\" class=\"wp-block-archives__label" + labelClass
                + "\">Archives</label>\n\t\t<select id=\"wp-block-archives-" + id
                + "\" name=\"archive-dropdown\">\n\t\t<option value=\"\">" + placeholder + "</option>" + options
                + "</select>" + SCRIPT_HEAD + "[\"wp-block-archives-" + id + "\",\"" + home + "\"]" + SCRIPT_TAIL
                + "</div>";
    }

    private String link(PostSnapshot post) {
        return CoreRenders.inRequest(scope -> links.post(post)).html().replace("&", "&#038;");
    }

    private PostSnapshot titled(String title, String day) throws Exception {
        return titled(title, Instant.parse(day + "T10:00:00Z"));
    }

    private PostSnapshot titled(String title, Instant date) throws Exception {
        return fixtures.create(
                PostFixtures.post(title, "<p>x</p>").author(site.alice().id()).dateGmt(date));
    }

    private void rawTitle(PostSnapshot post, String title) {
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_post set title = ? where id = ?",
                        title,
                        post.id().value()))
                .isEqualTo(1);
    }

    private void option(String name, JsonNode value) throws Exception {
        remember(name);
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, value)));
    }

    /** Stores {@code value} as the option's text as it is, without the save filters. */
    private void rawOption(String name, String value) {
        remember(name);
        Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
        insertOption(name, TextNode.valueOf(value).toString());
    }

    /** Puts the main site's option {@code name} back as it was before the test, once the test ends. */
    private void remember(String name) {
        if (!remembered.add(name)) {
            return;
        }
        List<String> row =
                Jdbc.firstRow(dataSource, "select value from qw_option where site_id = 1 and name = ?", name);
        undo.add(() -> {
            Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
            if (row != null && !row.isEmpty()) {
                insertOption(name, row.get(0));
            }
        });
    }

    private void insertOption(String name, String json) {
        String value = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        Jdbc.update(
                dataSource,
                "insert into qw_option (site_id, name, value, autoload) values (1, ?, " + value + ", true)",
                name,
                json);
    }

    private long statements(Supplier<String> work) {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long start = statistics.getPrepareStatementCount();
            work.get();
            return statistics.getPrepareStatementCount() - start;
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    /** A main query with {@code conditionals} and {@code vars}, and {@code global} as its post. */
    private static MainQuery main(Set<String> conditionals, Map<String, String> vars, Optional<PostSnapshot> global) {
        return new MainQuery(
                global.map(List::of).orElse(List.of()),
                global.isPresent() ? 1 : 0,
                1,
                0,
                0,
                conditionals,
                Optional.empty(),
                vars,
                global,
                "/",
                Map.of());
    }

    /** A month archive with {@code vars}, its first post January's oldest (Alpha). */
    private MainQuery dateArchive(Map<String, String> vars) {
        return main(Set.of("is_archive", "is_date", "is_month"), vars, Optional.of(site.post("alpha")));
    }

    /** {@code markup} on the home page: the sticky post is the global post. */
    private String onHome(String markup) {
        PostSnapshot charlie = site.post("charlie");
        return render(
                markup, main(Set.of("is_home", "is_front_page"), Map.of(), Optional.of(charlie)), Optional.of(charlie));
    }

    /** {@code markup} for a visitor of the main site, with {@code main} as the main query (none when null). */
    private String render(String markup, MainQuery main, Optional<PostSnapshot> global) {
        return renderOn(PostFixtures.MAIN, markup, main, global);
    }

    private String renderOn(SiteId siteId, String markup, MainQuery main, Optional<PostSnapshot> global) {
        try {
            return sites.call(
                    siteId,
                    () -> ScopeAccess.run(() -> {
                        if (main != null) {
                            queries.set(main);
                        }
                        Optional<RenderPost> post = global.map(PostSnapshot::renderPost);
                        return pipeline.doBlocks(markup, new RenderContext() {
                            @Override
                            public SiteId site() {
                                return siteId;
                            }

                            @Override
                            public Optional<RenderPost> post() {
                                return post;
                            }

                            @Override
                            public boolean passwordGiven(PostId id) {
                                return false;
                            }
                        });
                    }));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
