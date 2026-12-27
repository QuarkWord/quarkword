package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.BlockTemplate;
import org.quarkword.theme.BlockTemplates;

/**
 * The block templates of the active theme for a list of slugs, and all of them, on both databases, as WordPress 7.1.3's
 * {@code get_block_templates} gives them for the same themes, files and rows: database rows, then the theme's files,
 * then its parent's, with WordPress's ids, titles, flags and post types, the block-hooks pass for templates over every
 * content, and the result in the order of the asked slugs. The application holds {@code qwhybrid} with more template
 * files than its copy (and a declaration naming {@code qwlegacy} as compatible), its child {@code qwhybridkid} with a
 * {@code page} template, {@code qwoldkid} (a child using the older folder names), {@code qwtitles} (titles and post
 * types in its {@code theme.json}), {@code qwclassicb} (a classic theme) and three block types hooked around
 * {@code core/post-content}. Rows are written past the services and read by an anonymous visitor.
 */
class BlockTemplatesDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";

    static final String PARTS =
            "<!-- wp:template-part {\"slug\":\"header\"} /--><!-- wp:template-part {\"slug\":\"footer\",\"theme\":\"other\"} /-->";

    static final String DATE = "2026-01-01T00:00:00Z";

    /** The custom templates of {@code qwtitles}: titles of every falsy kind, post types, and two default types. */
    static final String TITLES_JSON = "{\"version\":3,\"customTemplates\":[{\"name\":\"z-int\",\"title\":0},{\"name\":"
            + "\"z-float\",\"title\":0.0},{\"name\":\"z-neg\",\"title\":-0.0},{\"name\":\"z-str\",\"title\":\"0\"},"
            + "{\"name\":\"z-empty\",\"title\":\"\"},{\"name\":\"z-none\"},{\"name\":\"z-null\",\"title\":null},"
            + "{\"name\":\"z-false\",\"title\":false},{\"name\":\"z-named\",\"title\":\"Named\",\"postTypes\":[\"post\","
            + "\"book\"]},{\"name\":\"single\",\"title\":\"Renamed\",\"postTypes\":[\"post\"]},{\"name\":\"404\",\"title\":"
            + "\"Renamed 404\"},{\"name\":\"z-nofile\",\"title\":\"No File\",\"postTypes\":[\"post\"]}]}\n";

    static final List<String> TITLE_FILES = List.of(
            "z-int",
            "z-float",
            "z-neg",
            "z-str",
            "z-empty",
            "z-none",
            "z-null",
            "z-false",
            "z-named",
            "single",
            "404",
            "taxonomy-post_format-post-format-aside",
            "plain");

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    BlockTemplatesDbTest::themes,
                    BlockTemplatesDbTest.class,
                    HookedAroundPostContent.class,
                    Bounded.class,
                    Jdbc.class)
            .overrideConfigKey("quarkword.theme.default", "qwhybrid");

    /** The themes and the extra files, byte for byte as the php runs had them. */
    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwhybrid", "qwoldkid")) {
            Path root = Path.of(JAR_THEMES + theme);
            try (Stream<Path> files = java.nio.file.Files.walk(root)) {
                files.filter(java.nio.file.Files::isRegularFile)
                        .forEach(file -> jar.addAsResource(
                                file.toFile(),
                                THEMES + theme + "/" + root.relativize(file).toString()));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        for (String file : List.of(
                "qwhybridkid/style.css",
                "qwclassicb/style.css",
                "qwclassicb/qute/index.html",
                "qwclassicb/qute/single.html")) {
            jar.addAsResource(Path.of(JAR_THEMES + file).toFile(), THEMES + file);
        }
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("qwhybrid/quarkword-theme.json", "{\"version\": 1, \"compatibleWith\": \"qwlegacy\"}\n");
        extra.put("qwhybrid/templates/single-post.html", PARTS + "\n");
        extra.put("qwhybrid/templates/Single.HTML", para("upper single") + "\n");
        extra.put("qwhybrid/templates/sub/page-about.html", para("nested") + "\n");
        extra.put("qwhybrid/templates/.x.html", para("dot x") + "\n");
        extra.put("qwhybrid/templates/x.htm", para("htm") + "\n");
        extra.put("qwhybrid/templates/page-\u65e5\u672c.html", para("decoded file") + "\n");
        extra.put("qwhybrid/templates/page-%e6%97%a5%e6%9c%ac.html", para("encoded file") + "\n");
        extra.put("qwhybrid/templates/tag-%e6%97%a5%e6%9c%ac.html", para("encoded tag file") + "\n");
        extra.put("qwhybrid/templates/tpl-hooks.html", "<!-- wp:post-content /-->" + para("file hooks") + "\n");
        extra.put("qwhybridkid/templates/page.html", para("kid page") + "\n");
        extra.put("qwtitles/style.css", "/*\nTheme Name: QW Titles\n*/\n");
        extra.put("qwtitles/theme.json", TITLES_JSON);
        extra.put("qwtitles/templates/index.html", para("titles index") + "\n");
        for (String name : TITLE_FILES) {
            extra.put("qwtitles/templates/" + name + ".html", para("titles " + name) + "\n");
        }
        extra.forEach((path, text) -> jar.addAsResource(new StringAsset(text), THEMES + path));
    }

    /**
     * {@code qw/first}, {@code qw/pc} and {@code qw/last}: the first child, the next sibling and the last child of
     * {@code core/post-content}.
     */
    @ApplicationScoped
    public static class HookedAroundPostContent implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(
                    hooked("qw/first", "{\"core/post-content\":\"first_child\"}"),
                    hooked("qw/pc", "{\"core/post-content\":\"after\"}"),
                    hooked("qw/last", "{\"core/post-content\":\"last_child\"}"));
        }

        private static BlockType hooked(String name, String hooks) {
            try {
                return BlockType.builder(name)
                        .blockHooks((ObjectNode) new ObjectMapper().readTree(hooks))
                        .build();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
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
    BlockTemplates templates;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    final List<String> logged = new CopyOnWriteArrayList<>();

    final Handler recorder = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() > Level.FINE.intValue()) {
                logged.add(record.getLoggerName() + ": " + record.getMessage());
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    @BeforeEach
    void listen() {
        logged.clear();
        Logger.getLogger("org.quarkword").addHandler(recorder);
    }

    @AfterEach
    void stop() {
        Logger.getLogger("org.quarkword").removeHandler(recorder);
    }

    @Test
    void databaseThenChildThenParent() throws Exception {
        SiteId site = site("qwhybridkid", "qwhybrid");
        PostId archive = row(site, "archive", "archive", para("db archive"), DATE, "qwhybridkid");
        PostId single = row(site, "single", "single", para("db single"), DATE, "qwhybridkid");
        PostId posts = row(site, "tpl-posts", "tpl-posts", para("db tpl-posts"), DATE, "qwhybridkid");
        List<BlockTemplate> found =
                find(site, "category-news", "archive", "page", "single", "tpl-posts", "index", "nope");
        assertThat(found)
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactly(
                        file(
                                "qwhybridkid",
                                "category-news",
                                "category-news",
                                true,
                                List.of(),
                                para("qwhybrid file category-news") + "\n"),
                        row("qwhybridkid", "archive", archive, true, false, "archive", List.of(), para("db archive")),
                        file("qwhybridkid", "page", "Pages", false, List.of(), para("kid page") + "\n"),
                        row("qwhybridkid", "single", single, false, false, "single", List.of(), para("db single")),
                        row(
                                "qwhybridkid",
                                "tpl-posts",
                                posts,
                                true,
                                true,
                                "tpl-posts",
                                List.of("post"),
                                para("db tpl-posts")),
                        file("qwhybridkid", "index", "Index", false, List.of(), para("qwhybrid file index") + "\n"));
        // the file of a file template, and the same-slug file of a row that has one
        assertThat(found.get(0).file().map(f -> f.path())).contains("templates/category-news.html");
        assertThat(found.get(1).file().map(f -> f.path())).contains("templates/archive.html");
        assertThat(found.get(2).file().map(f -> f.path())).contains("templates/page.html");
        assertThat(found.get(3).file()).isEmpty();

        SiteId hybrid = site("qwhybrid", "qwhybrid");
        PostId specific = row(
                hybrid,
                "single-post-hello-world",
                "single-post-hello-world",
                para("db single-post-hello-world"),
                DATE,
                "qwhybrid");
        PostId index = row(hybrid, "index", "index", para("db index"), DATE, "qwhybrid");
        List<BlockTemplate> singles = find(hybrid, "single-post-hello-world", "single-post", "single");
        assertThat(singles)
                .extracting(
                        BlockTemplate::id,
                        BlockTemplate::source,
                        BlockTemplate::wpId,
                        BlockTemplate::hasThemeFile,
                        BlockTemplate::isCustom,
                        BlockTemplate::content)
                .containsExactly(
                        tuple(
                                "qwhybrid//single-post-hello-world",
                                "custom",
                                Optional.of(specific),
                                false,
                                true,
                                para("db single-post-hello-world")),
                        tuple(
                                "qwhybrid//single-post",
                                "theme",
                                Optional.empty(),
                                true,
                                true,
                                stamped("qwhybrid") + "\n"));
        assertThat(find(hybrid, "index"))
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactly(row("qwhybrid", "index", index, true, false, "index", List.of(), para("db index")));
    }

    @Test
    void parentFilesTakeTheActiveStylesheet() throws Exception {
        SiteId kid = site("qwhybridkid", "qwhybrid");
        assertThat(find(kid, "category-news"))
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactly(file(
                        "qwhybridkid",
                        "category-news",
                        "category-news",
                        true,
                        List.of(),
                        para("qwhybrid file category-news") + "\n"));
    }

    @Test
    void theThemeStampOnParts() throws Exception {
        SiteId hybrid = site("qwhybrid", "qwhybrid");
        PostId single = row(hybrid, "single", "single", PARTS, DATE, "qwhybrid");
        assertThat(find(hybrid, "single-post", "single"))
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactly(
                        file("qwhybrid", "single-post", "single-post", true, List.of(), stamped("qwhybrid") + "\n"),
                        row("qwhybrid", "single", single, false, false, "single", List.of(), stamped("qwhybrid")));
        SiteId kid = site("qwhybridkid", "qwhybrid");
        PostId kidSingle = row(kid, "single", "single", PARTS, DATE, "qwhybridkid");
        assertThat(find(kid, "single-post", "single"))
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactly(
                        file(
                                "qwhybridkid",
                                "single-post",
                                "single-post",
                                true,
                                List.of(),
                                stamped("qwhybridkid") + "\n"),
                        row(
                                "qwhybridkid",
                                "single",
                                kidSingle,
                                false,
                                false,
                                "single",
                                List.of(),
                                stamped("qwhybridkid")));
    }

    @Test
    void fileNamesAsWordPress() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        // the slug is the path below the folder without a final .html of any case, matched exactly
        assertThat(find(site, "Single"))
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactly(file("qwhybrid", "Single", "Single", true, List.of(), para("upper single") + "\n"));
        assertThat(find(site, "sub/page-about"))
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactly(
                        file("qwhybrid", "sub/page-about", "sub/page-about", true, List.of(), para("nested") + "\n"));
        for (String none : List.of("single", "SINGLE", "page-about", "x", "x.htm", "Single.HTML")) {
            assertThat(find(site, none)).as(none).isEmpty();
        }
        // decoded and encoded UTF-8 names are two templates; each is found by its own slug
        assertThat(find(site, "page-\u65e5\u672c", "page-%e6%97%a5%e6%9c%ac", "page-7", "page"))
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactly(
                        file(
                                "qwhybrid",
                                "page-\u65e5\u672c",
                                "page-\u65e5\u672c",
                                true,
                                List.of(),
                                para("decoded file") + "\n"),
                        file(
                                "qwhybrid",
                                "page-%e6%97%a5%e6%9c%ac",
                                "page-%e6%97%a5%e6%9c%ac",
                                true,
                                List.of(),
                                para("encoded file") + "\n"),
                        file("qwhybrid", "page", "Pages", false, List.of(), para("qwhybrid file page") + "\n"));
        assertThat(find(site, "tag-\u65e5\u672c", "tag-%e6%97%a5%e6%9c%ac", "tag-5", "tag"))
                .extracting(BlockTemplate::id)
                .containsExactly("qwhybrid//tag-%e6%97%a5%e6%9c%ac");
    }

    @Test
    void foldersPerTheme() throws Exception {
        SiteId old = site("qwoldkid", "qwhybrid");
        assertThat(find(old, "single", "page", "index"))
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactly(
                        file(
                                "qwoldkid",
                                "single",
                                "Single Posts",
                                false,
                                List.of("page"),
                                para("kid deprecated single")),
                        file("qwoldkid", "page", "Pages", false, List.of(), para("qwhybrid file page") + "\n"),
                        file("qwoldkid", "index", "Index", false, List.of(), para("qwhybrid file index") + "\n"));
    }

    @Test
    void titlesAndCustomFlags() throws Exception {
        SiteId site = site("qwtitles", "qwtitles");
        PostId named = row(site, "z-named", "Db Named", para("db z-named"), DATE, "qwtitles");
        PostId noFile = row(site, "z-nofile", "Db No File", para("db z-nofile"), DATE, "qwtitles");
        PostId single = row(site, "single", "Db Single", para("db single"), DATE, "qwtitles");
        PostId empty = row(site, "z-dbempty", "", para("db z-dbempty"), DATE, "qwtitles");
        PostId index = row(site, "index", "index", para("db index"), DATE, "qwtitles");
        List<String> asked = new ArrayList<>(TITLE_FILES);
        asked.addAll(List.of("z-nofile", "z-dbempty", "index"));
        assertThat(find(site, asked.toArray(String[]::new)))
                .extracting(
                        BlockTemplate::id,
                        BlockTemplate::source,
                        BlockTemplate::wpId,
                        BlockTemplate::title,
                        BlockTemplate::isCustom,
                        BlockTemplate::postTypes,
                        BlockTemplate::hasThemeFile)
                .containsExactlyInAnyOrder(
                        tuple(
                                "qwtitles//z-named",
                                "custom",
                                Optional.of(named),
                                "Db Named",
                                true,
                                List.of("post", "book"),
                                true),
                        tuple(
                                "qwtitles//z-nofile",
                                "custom",
                                Optional.of(noFile),
                                "Db No File",
                                true,
                                List.of(),
                                false),
                        tuple(
                                "qwtitles//single",
                                "custom",
                                Optional.of(single),
                                "Db Single",
                                false,
                                List.of("post"),
                                true),
                        tuple("qwtitles//z-dbempty", "custom", Optional.of(empty), "", true, List.of(), false),
                        tuple("qwtitles//index", "custom", Optional.of(index), "index", false, List.of(), true),
                        tuple("qwtitles//z-int", "theme", Optional.empty(), "z-int", true, List.of("page"), true),
                        tuple("qwtitles//z-neg", "theme", Optional.empty(), "z-neg", true, List.of("page"), true),
                        tuple("qwtitles//z-none", "theme", Optional.empty(), "z-none", true, List.of("page"), true),
                        tuple("qwtitles//z-str", "theme", Optional.empty(), "z-str", true, List.of("page"), true),
                        tuple(
                                "qwtitles//taxonomy-post_format-post-format-aside",
                                "theme",
                                Optional.empty(),
                                "Post Format: Aside",
                                false,
                                List.of(),
                                true),
                        tuple("qwtitles//z-false", "theme", Optional.empty(), "z-false", true, List.of("page"), true),
                        tuple("qwtitles//plain", "theme", Optional.empty(), "plain", true, List.of(), true),
                        tuple("qwtitles//z-empty", "theme", Optional.empty(), "z-empty", true, List.of("page"), true),
                        tuple("qwtitles//z-float", "theme", Optional.empty(), "z-float", true, List.of("page"), true),
                        tuple("qwtitles//404", "theme", Optional.empty(), "Page: 404", false, List.of("page"), true),
                        tuple("qwtitles//z-null", "theme", Optional.empty(), "z-null", true, List.of("page"), true));
    }

    @Test
    void compatibleWithRows() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        PostId page = row(site, "page", "legacy page", para("legacy page"), DATE, "qwlegacy");
        PostId single = row(site, "single", "legacy single", para("legacy single"), DATE, "qwlegacy");
        // rows under the name the theme declares compatible are the theme's own
        assertThat(find(site, "page", "single"))
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactly(
                        row("qwhybrid", "page", page, true, false, "legacy page", List.of(), para("legacy page")),
                        row(
                                "qwhybrid",
                                "single",
                                single,
                                false,
                                false,
                                "legacy single",
                                List.of(),
                                para("legacy single")));
        assertThat(all(site)).extracting(BlockTemplate::id).startsWith("qwhybrid//page", "qwhybrid//single");
        // a child of the declaring theme sees neither the compatible name's rows nor its parent's
        SiteId kid = site("qwhybridkid", "qwhybrid");
        row(kid, "page", "legacy page", para("legacy page"), DATE, "qwlegacy");
        row(kid, "single", "parent single", para("parent single"), DATE, "qwhybrid");
        assertThat(find(kid, "page", "single"))
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactly(file("qwhybridkid", "page", "Pages", false, List.of(), para("kid page") + "\n"));
    }

    @Test
    void listsEveryTemplate() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        PostId mine = row(site, "my-tpl", "My Tpl", para("db my-tpl"), DATE, "qwhybrid");
        List<BlockTemplate> listed = all(site);
        assertThat(listed.get(0))
                .extracting(BlockTemplatesDbTest::seen)
                .isEqualTo(row("qwhybrid", "my-tpl", mine, false, true, "My Tpl", List.of(), para("db my-tpl")));
        // the files, in path order here; WordPress lists them in its directory reader's order
        assertThat(listed.subList(1, listed.size()))
                .extracting(BlockTemplatesDbTest::seen)
                .containsExactlyInAnyOrder(
                        file(
                                "qwhybrid",
                                "tpl-posts",
                                "For Posts",
                                true,
                                List.of("post"),
                                para("qwhybrid file tpl-posts") + "\n"),
                        file("qwhybrid", "index", "Index", false, List.of(), para("qwhybrid file index") + "\n"),
                        file(
                                "qwhybrid",
                                "tag-%e6%97%a5%e6%9c%ac",
                                "tag-%e6%97%a5%e6%9c%ac",
                                true,
                                List.of(),
                                para("encoded tag file") + "\n"),
                        file(
                                "qwhybrid",
                                "page-%e6%97%a5%e6%9c%ac",
                                "page-%e6%97%a5%e6%9c%ac",
                                true,
                                List.of(),
                                para("encoded file") + "\n"),
                        file(
                                "qwhybrid",
                                "tpl-unlisted",
                                "tpl-unlisted",
                                true,
                                List.of(),
                                para("qwhybrid file tpl-unlisted") + "\n"),
                        file("qwhybrid", "single-post", "single-post", true, List.of(), stamped("qwhybrid") + "\n"),
                        file("qwhybrid", "sub/page-about", "sub/page-about", true, List.of(), para("nested") + "\n"),
                        file("qwhybrid", "page", "Pages", false, List.of(), para("qwhybrid file page") + "\n"),
                        file(
                                "qwhybrid",
                                "category-news",
                                "category-news",
                                true,
                                List.of(),
                                para("qwhybrid file category-news") + "\n"),
                        file(
                                "qwhybrid",
                                "tpl-default",
                                "Default Types",
                                true,
                                List.of("page"),
                                para("qwhybrid file tpl-default") + "\n"),
                        file("qwhybrid", "Single", "Single", true, List.of(), para("upper single") + "\n"),
                        file("qwhybrid", "tpl-hooks", "tpl-hooks", true, List.of(), HOOKED_FILE),
                        file(
                                "qwhybrid",
                                "page-\u65e5\u672c",
                                "page-\u65e5\u672c",
                                true,
                                List.of(),
                                para("decoded file") + "\n"),
                        file(
                                "qwhybrid",
                                "archive",
                                "All Archives",
                                false,
                                List.of(),
                                para("qwhybrid file archive") + "\n"));
        // the child's rows and files first, then its parent's files it has not; its parent's rows are not its own
        SiteId kid = site("qwhybridkid", "qwhybrid");
        row(kid, "my-kid", "My Kid", para("db my-kid"), DATE, "qwhybridkid");
        row(kid, "my-parent", "My Parent", para("db my-parent"), DATE, "qwhybrid");
        List<String> ids = all(kid).stream().map(BlockTemplate::id).toList();
        assertThat(ids).startsWith("qwhybridkid//my-kid", "qwhybridkid//page");
        assertThat(ids.subList(2, ids.size()))
                .containsExactlyInAnyOrder(
                        "qwhybridkid//tpl-posts",
                        "qwhybridkid//index",
                        "qwhybridkid//tag-%e6%97%a5%e6%9c%ac",
                        "qwhybridkid//page-%e6%97%a5%e6%9c%ac",
                        "qwhybridkid//tpl-unlisted",
                        "qwhybridkid//single-post",
                        "qwhybridkid//sub/page-about",
                        "qwhybridkid//category-news",
                        "qwhybridkid//tpl-default",
                        "qwhybridkid//Single",
                        "qwhybridkid//tpl-hooks",
                        "qwhybridkid//page-\u65e5\u672c",
                        "qwhybridkid//archive");
    }

    static final String HOOKED_POST_CONTENT =
            "<!-- wp:post-content {\"metadata\":{\"ignoredHookedBlocks\":[\"qw/pc\"]}} /--><!-- wp:qw/pc /-->";

    static final String HOOKED_FILE = HOOKED_POST_CONTENT + para("file hooks") + "\n";

    @Test
    void hookedBlocksInTemplates() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        row(site, "single", "single", "<!-- wp:post-content /-->" + para("db single"), DATE, "qwhybrid");
        PostId withMeta = row(
                site,
                "single-post",
                "single-post",
                "<!-- wp:post-content /-->" + para("db single-post"),
                DATE,
                "qwhybrid");
        meta(withMeta, "{\"_wp_ignored_hooked_blocks\":[\"[\\\"qw/first\\\"]\"]}");
        assertThat(find(site, "single-post", "single", "tpl-hooks"))
                .extracting(BlockTemplate::id, BlockTemplate::content)
                .containsExactly(
                        tuple("qwhybrid//single-post", HOOKED_POST_CONTENT + para("db single-post")),
                        tuple("qwhybrid//single", HOOKED_POST_CONTENT + para("db single")),
                        tuple("qwhybrid//tpl-hooks", HOOKED_FILE));
    }

    @Test
    void dotNamedFilesAreNoTemplates() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        assertThat(find(site, ".x")).isEmpty();
        assertThat(all(site)).extracting(BlockTemplate::slug).doesNotContain(".x");
    }

    @Test
    void classicWithoutThemeJsonHasNone() throws Exception {
        SiteId site = site("qwclassicb", "qwclassicb");
        row(site, "single", "single", para("db single"), DATE, "qwclassicb");
        assertThat(find(site, "single")).isEmpty();
        assertThat(all(site)).isEmpty();
    }

    @Test
    void rowLimitCountsTheAskedSlugs() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        PostId specific = row(
                site,
                "single-post-hello-world",
                "single-post-hello-world",
                para("db single-post-hello-world"),
                "2020-01-01T00:00:00Z",
                "qwhybrid");
        PostId a = row(site, "single", "single A", para("db single"), "2025-01-01T00:00:00Z", "qwhybrid");
        PostId b = row(site, "single", "single B", para("db single"), "2025-02-01T00:00:00Z", "qwhybrid");
        // three asked slugs, two once sanitised: three rows
        assertThat(find(site, "single-post-hello-world", "SINGLE-POST-HELLO-WORLD", "single"))
                .extracting(t -> t.wpId().orElse(null))
                .containsExactly(specific, b, a);
        // two asked slugs: the two newer rows fill the limit and hide the older, more specific one
        assertThat(find(site, "single-post-hello-world", "single"))
                .extracting(t -> t.wpId().orElse(null))
                .containsExactly(b, a);
    }

    @Test
    void lineFeedsAndInvalidBytesInAskedSlugs() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        // a final line feed is sanitised away for the rows, but no file is named so
        assertThat(find(site, "tpl-posts\n")).isEmpty();
        PostId posts = row(site, "tpl-posts", "tpl-posts", para("db tpl-posts"), DATE, "qwhybrid");
        assertThat(find(site, "tpl-posts\n"))
                .extracting(t -> t.wpId().orElse(null))
                .containsExactly(posts);
        assertThat(find(site, "tpl-posts"))
                .extracting(t -> t.wpId().orElse(null))
                .containsExactly(posts);
        // the row's stored slug is not in the asked list: it sorts as the first slug
        assertThat(find(site, "index", "tpl-posts\n"))
                .extracting(BlockTemplate::id, BlockTemplate::source)
                .containsExactly(tuple("qwhybrid//tpl-posts", "custom"), tuple("qwhybrid//index", "theme"));
        // a byte that is not UTF-8, held as an unpaired surrogate, is stripped for the rows as WordPress strips it: the
        // stored page row is found, and no file
        Map<String, PostId> stored = new LinkedHashMap<>();
        for (String slug : List.of("page", "page-", "page-%e6", "page-e6")) {
            stored.put(slug, row(site, slug, slug, para("db " + slug), DATE, "qwhybrid"));
        }
        assertThat(find(site, "page-\udce6"))
                .extracting(
                        BlockTemplate::id, BlockTemplate::source, t -> t.wpId().orElse(null))
                .containsExactly(tuple("qwhybrid//page", "custom", stored.get("page")));
        assertThat(logged).isEmpty();
    }

    @Test
    void aRepeatedSlugSortsWhereItLastAppears() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        // a page list that repeats page: the more specific file between the two wins, also over a database row
        assertThat(find(site, "index", "tpl-posts", "index"))
                .extracting(BlockTemplate::id, BlockTemplate::source)
                .containsExactly(tuple("qwhybrid//tpl-posts", "theme"), tuple("qwhybrid//index", "theme"));
        PostId index = row(site, "index", "index", para("db index"), DATE, "qwhybrid");
        assertThat(find(site, "index", "tpl-posts", "index"))
                .extracting(BlockTemplate::id, t -> t.wpId().orElse(null))
                .containsExactly(tuple("qwhybrid//tpl-posts", null), tuple("qwhybrid//index", index));
    }

    @Test
    void eachSiteSeesItsOwnTemplates() throws Exception {
        SiteId first = site("qwhybrid", "qwhybrid");
        SiteId second = site("qwhybrid", "qwhybrid");
        PostId mine = row(first, "single", "single", para("first site single"), DATE, "qwhybrid");
        assertThat(find(first, "single")).extracting(t -> t.wpId().orElse(null)).containsExactly(mine);
        assertThat(find(second, "single")).isEmpty();
        assertThat(all(second)).extracting(BlockTemplate::source).containsOnly("theme");
    }

    @Test
    void hostileSlugsNeverThrow() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        List<String> hostile = List.of(
                "../index",
                "./index",
                "/index",
                "index/",
                "templates/index",
                "index.html",
                "INDEX",
                "\u0000",
                "index\u0000",
                "a".repeat(5000),
                "\ud800",
                "\udce6",
                "%",
                "..",
                "",
                " ");
        for (String slug : hostile) {
            String label = slug.length() > 64 ? "a long slug" : slug.replace("\u0000", "\\0");
            List<BlockTemplate> found =
                    Bounded.bounded(label, slug.length() + 1, () -> call(site, () -> templates.find(List.of(slug))));
            assertThat(found).as(label).isEmpty();
        }
        assertThat(call(site, () -> templates.find(null))).isEmpty();
        assertThat(call(site, () -> templates.find(List.of()))).isEmpty();
        assertThat(call(site, () -> templates.find(Arrays.asList(null, "index", null))))
                .extracting(BlockTemplate::id)
                .containsExactly("qwhybrid//index");
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 100_000; i++) {
            many.add("slug-" + i);
        }
        many.add("index");
        List<BlockTemplate> found =
                Bounded.bounded("100,001 slugs", 2_000_000, () -> call(site, () -> templates.find(many)));
        assertThat(found).extracting(BlockTemplate::id).containsExactly("qwhybrid//index");
        assertThat(logged).isEmpty();
    }

    // ---- helpers

    /** A template as the tests compare it: everything but the file it was read from. */
    record Seen(
            String id,
            String theme,
            String slug,
            String source,
            Optional<PostId> wpId,
            boolean hasThemeFile,
            boolean isCustom,
            String title,
            List<String> postTypes,
            String content) {}

    static Seen seen(BlockTemplate t) {
        return new Seen(
                t.id(),
                t.theme(),
                t.slug(),
                t.source(),
                t.wpId(),
                t.hasThemeFile(),
                t.isCustom(),
                t.title(),
                t.postTypes(),
                t.content());
    }

    static Seen file(String theme, String slug, String title, boolean custom, List<String> types, String content) {
        return new Seen(
                theme + "//" + slug, theme, slug, "theme", Optional.empty(), true, custom, title, types, content);
    }

    static Seen row(
            String theme,
            String slug,
            PostId id,
            boolean hasFile,
            boolean custom,
            String title,
            List<String> types,
            String content) {
        return new Seen(
                theme + "//" + slug, theme, slug, "custom", Optional.of(id), hasFile, custom, title, types, content);
    }

    static String para(String text) {
        return "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->";
    }

    /** {@link #PARTS} with {@code theme} given to the part that has none. */
    static String stamped(String theme) {
        return "<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"" + theme + "\"} /--><!-- wp:template-part"
                + " {\"slug\":\"footer\",\"theme\":\"other\"} /-->";
    }

    private List<BlockTemplate> find(SiteId site, String... slugs) {
        return call(site, () -> templates.find(List.of(slugs)));
    }

    private List<BlockTemplate> all(SiteId site) {
        return call(site, () -> templates.all());
    }

    private <T> T call(SiteId site, Callable<T> work) {
        try {
            return scope.call(site, work);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** A new site whose active theme is {@code stylesheet}. */
    private SiteId site(String stylesheet, String template) throws Exception {
        String domain = "templates-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId site = system.call(
                () -> sites.create(NewSite.of(domain, "/", "Templates")).id());
        scope.run(site, () -> {
            options.set(site, "stylesheet", TextNode.valueOf(stylesheet), true);
            options.set(site, "template", TextNode.valueOf(template), true);
        });
        ThemeApp.settleSeeding(site);
        return site;
    }

    /** A published {@code wp_template} row written past the services, dated {@code date}, under each theme term. */
    private PostId row(SiteId site, String slug, String title, String content, String date, String... themes) {
        String guid = "guid-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, published_at, created_at,"
                        + " modified_at, comment_status, ping_status, guid) values (?, 'wp_template', 'publish', ?, ?,"
                        + " ?, '', " + instant() + ", " + instant() + ", " + instant() + ", 'closed', 'closed', ?)",
                site.value(),
                slug,
                title,
                content,
                instantText(date),
                instantText(date),
                instantText(date),
                guid);
        PostId post = PostId.of(firstId("select id from qw_post where guid = ?", guid));
        for (String theme : themes) {
            List<List<Object>> known = Jdbc.rows(
                    dataSource,
                    "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = ?",
                    site.value(),
                    theme);
            long term;
            if (known.isEmpty()) {
                Jdbc.update(
                        dataSource,
                        "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?,"
                                + " 'wp_theme', ?, ?, null, '')",
                        site.value(),
                        theme,
                        theme);
                term = firstId(
                        "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = ?",
                        site.value(),
                        theme);
            } else {
                term = ((Number) known.get(0).get(0)).longValue();
            }
            Jdbc.update(
                    dataSource,
                    "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                    site.value(),
                    post.value(),
                    term);
        }
        return post;
    }

    private void meta(PostId post, String json) {
        Jdbc.update(
                dataSource,
                "update qw_post set meta = " + (TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?")
                        + " where id = ?",
                json,
                post.value());
    }

    private long firstId(String sql, Object... params) {
        return ((Number) Jdbc.rows(dataSource, sql, params).get(0).get(0)).longValue();
    }

    private static String instant() {
        return TestDb.kind().equals("postgresql") ? "cast(? as timestamp with time zone)" : "cast(? as datetime(6))";
    }

    private static String instantText(String iso) {
        return TestDb.kind().equals("postgresql") ? iso : iso.replace("T", " ").replace("Z", "");
    }
}
