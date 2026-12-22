package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.FrontResolver;
import org.quarkword.front.Viewer;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PageTemplates;
import org.quarkword.posts.PostType;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.theme.TemplateHierarchy;
import org.quarkword.theme.TemplateRung;

/**
 * The template lists WordPress 7.1.3's template loader consults for each kind of front-end request, on both databases:
 * requests resolved by the front module on real URLs of a site with {@code /%postname%/} permalinks, then turned into
 * the ladder of getters with their candidate lists. Each expected list is the one WordPress logged for the same
 * request, with this site's ids in place of the recorded ones. An attachment's type comes from a stand-in for the
 * media module, which this application does not have.
 */
class TemplateHierarchyDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> jar.addAsResource(
                                    Path.of(JAR_THEMES + "qwclassicb/style.css").toFile(),
                                    THEMES + "qwclassicb/style.css")
                            .addAsResource(
                                    Path.of(JAR_THEMES + "qwclassicb/qute/index.html")
                                            .toFile(),
                                    THEMES + "qwclassicb/qute/index.html"),
                    TemplateHierarchyDbTest.class,
                    Jdbc.class,
                    BookType.class,
                    MagazineType.class,
                    GenreTaxonomy.class,
                    StoredMimeTypes.class)
            .overrideConfigKey("quarkword.theme.default", "qwclassicb");

    /** A public type with an archive, as the recorded {@code book}. */
    @PostType(
            key = "book",
            publicly = true,
            hasArchive = true,
            rewrite = false,
            supports = {"title", "editor"})
    static final class BookType {}

    /** A public type without an archive. */
    @PostType(
            key = "magazine",
            publicly = true,
            rewrite = false,
            supports = {"title", "editor"})
    static final class MagazineType {}

    /** The recorded {@code genre}: public, on posts. */
    @Taxonomy(key = "genre", objectTypes = "post")
    static final class GenreTaxonomy {}

    /**
     * The media module's answer for an attachment's type: the type each attachment was given here, in place of the
     * media module's own answer.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class StoredMimeTypes implements RenderMedia {

        private final Map<Long, String> types = new ConcurrentHashMap<>();

        /** Gives attachment {@code id} the type {@code type}. */
        public void type(long id, String type) {
            types.put(id, type);
        }

        @Override
        public boolean present() {
            return true;
        }

        @Override
        public Optional<AttachmentView> attachment(long id) {
            String type = types.get(id);
            if (type == null) {
                return Optional.empty();
            }
            return Optional.of((AttachmentView) Proxy.newProxyInstance(
                    AttachmentView.class.getClassLoader(),
                    new Class<?>[] {AttachmentView.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "mimeType" -> type;
                        case "id" -> id;
                        default -> throw new UnsupportedOperationException(method.getName());
                    }));
        }

        @Override
        public Map<Long, AttachmentView> attachments(Collection<Long> ids) {
            return Map.of();
        }

        @Override
        public String attachmentImage(long id, ImageSize size, Map<String, String> attr, Map<String, String> loading) {
            return "";
        }

        @Override
        public List<GalleryAttachment> galleryAttachments(GalleryQuery query) {
            return List.of();
        }

        @Override
        public Optional<String> attachmentPageLink(long id) {
            return Optional.empty();
        }

        @Override
        public Optional<String> firstChildOfType(long post, String mimePrefix) {
            return Optional.empty();
        }

        @Override
        public Optional<ImageSource> imageSrc(long id, ImageSize size) {
            return Optional.empty();
        }

        @Override
        public List<MediaTrack> mediaTracks(GalleryQuery query, String type) {
            return List.of();
        }
    }

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    PageTemplates pageTemplates;

    @Inject
    FrontResolver resolver;

    @Inject
    TemplateHierarchy hierarchy;

    @Inject
    StoredMimeTypes mimeTypes;

    static final String DATE = "2026-01-05T08:00:00Z";

    static final List<String> SINGULAR = List.of("singular: singular.php", "index: index.php");
    static final List<String> ARCHIVE = List.of("archive: archive.php", "index: index.php");

    @Test
    void homeAndFront() throws Exception {
        SiteId home = site();
        long admin = user(home, "administrator");
        post(home, "post", "publish", "hello-world", admin, null);
        manyPosts(home, admin);
        PostId about = post(home, "page", "publish", "about", admin, null);
        template(home, about, "page-templates/full.php");
        List<String> postsOnFront =
                List.of("frontpage: front-page.php", "home: home.php, index.php", "index: index.php");
        assertThat(ladder(home, "/")).isEqualTo(postsOnFront);
        assertThat(ladder(home, "/page/2/")).isEqualTo(postsOnFront);

        // a static front page, with a page template on it and on the posts page
        SiteId front = site();
        long frontAdmin = user(front, "administrator");
        manyPosts(front, frontAdmin);
        PostId frontPage = post(front, "page", "publish", "front", frontAdmin, null);
        PostId blog = post(front, "page", "publish", "blog", frontAdmin, null);
        template(front, frontPage, "page-templates/full.php");
        template(front, blog, "page-templates/full.php");
        option(front, "show_on_front", TextNode.valueOf("page"));
        option(front, "page_on_front", number(frontPage));
        option(front, "page_for_posts", number(blog));
        assertThat(ladder(front, "/"))
                .isEqualTo(with(
                        List.of(
                                "frontpage: front-page.php",
                                "page: page-templates/full.php, page-front.php, page-" + frontPage.value()
                                        + ".php, page.php"),
                        SINGULAR));
        assertThat(ladder(front, "/", Map.of("page", "2"))).isEqualTo(List.of("404: 404.php", "index: index.php"));
        List<String> postsPage = List.of("home: home.php, index.php", "index: index.php");
        assertThat(ladder(front, "/blog/")).isEqualTo(postsPage);
        assertThat(ladder(front, "/blog/page/2/")).isEqualTo(postsPage);

        // the privacy policy page, then the same page as the front page, then as the posts page
        SiteId privacy = site();
        long privacyAdmin = user(privacy, "administrator");
        post(privacy, "post", "publish", "hello-world", privacyAdmin, null);
        PostId policy = post(privacy, "page", "publish", "privacy-policy", privacyAdmin, null);
        PostId other = post(privacy, "page", "publish", "front", privacyAdmin, null);
        option(privacy, "wp_page_for_privacy_policy", number(policy));
        List<String> policyPage = List.of("page: page-privacy-policy.php, page-" + policy.value() + ".php, page.php");
        assertThat(ladder(privacy, "/privacy-policy/"))
                .isEqualTo(with(List.of("privacypolicy: privacy-policy.php"), policyPage, SINGULAR));
        option(privacy, "show_on_front", TextNode.valueOf("page"));
        option(privacy, "page_on_front", number(policy));
        assertThat(ladder(privacy, "/"))
                .isEqualTo(with(
                        List.of("frontpage: front-page.php", "privacypolicy: privacy-policy.php"),
                        policyPage,
                        SINGULAR));
        option(privacy, "page_on_front", number(other));
        option(privacy, "page_for_posts", number(policy));
        assertThat(ladder(privacy, "/privacy-policy/")).isEqualTo(postsPage);
    }

    @Test
    void pages() throws Exception {
        SiteId site = site();
        long admin = user(site, "administrator");
        PostId about = post(site, "page", "publish", "about", admin, null);
        PostId parent = post(site, "page", "publish", "parent", admin, null);
        PostId kid = post(site, "page", "publish", "kid", admin, parent);
        PostId japan = post(site, "page", "publish", "%e6%97%a5%e6%9c%ac", admin, null);
        PostId cafe = post(site, "page", "publish", "cafe", admin, null);
        PostId dotdot = post(site, "page", "publish", "x%2e%2e%2fy", admin, null);
        PostId multi = post(site, "page", "publish", "multi", admin, null);
        content(multi, "a<!--nextpage-->b");
        PostId plus = post(site, "page", "publish", "a+b", admin, null);
        PostId badPercent = post(site, "page", "publish", "a%zz%4", admin, null);
        PostId draft = post(site, "page", "draft", "", admin, null);
        PostId zero = post(site, "page", "publish", "0", admin, null);

        assertThat(ladder(site, "/about/")).isEqualTo(page("page-about.php, page-" + about.value() + ".php, page.php"));
        assertThat(ladder(site, "/", Map.of("page_id", id(about))))
                .isEqualTo(page("page-about.php, page-" + about.value() + ".php, page.php"));
        assertThat(ladder(site, "/parent/kid/"))
                .isEqualTo(page("page-kid.php, page-" + kid.value() + ".php, page.php"));
        List<String> japanese =
                page("page-\u65e5\u672c.php, page-%e6%97%a5%e6%9c%ac.php, page-" + japan.value() + ".php, page.php");
        assertThat(ladder(site, "/%E6%97%A5%E6%9C%AC/")).isEqualTo(japanese);
        assertThat(ladder(site, "/\u65e5\u672c/")).isEqualTo(japanese);
        assertThat(ladder(site, "/", Map.of("page_id", id(japan)))).isEqualTo(japanese);
        assertThat(ladder(site, "/cafe/")).isEqualTo(page("page-cafe.php, page-" + cafe.value() + ".php, page.php"));
        // the decoded form fails validate_file, so only the stored form is listed
        assertThat(ladder(site, "/", Map.of("page_id", id(dotdot))))
                .isEqualTo(page("page-x%2e%2e%2fy.php, page-" + dotdot.value() + ".php, page.php"));
        // the second page of a paged page lists what the first does
        assertThat(ladder(site, "/multi/2/"))
                .isEqualTo(page("page-multi.php, page-" + multi.value() + ".php, page.php"));
        // a plus decodes to a space; a broken escape stays as it is
        assertThat(ladder(site, "/", Map.of("page_id", id(plus))))
                .isEqualTo(page("page-a b.php, page-a+b.php, page-" + plus.value() + ".php, page.php"));
        assertThat(ladder(site, "/", Map.of("page_id", id(badPercent))))
                .isEqualTo(page("page-a%zz%4.php, page-" + badPercent.value() + ".php, page.php"));
        // a previewed draft has no slug: only its id and page.php
        assertThat(ladder(site, "/", Map.of("page_id", id(draft), "preview", "true"), viewer(admin)))
                .isEqualTo(page("page-" + draft.value() + ".php, page.php"));
        // a page name PHP reads as false adds no name entries
        assertThat(ladder(site, "/", Map.of("page_id", id(zero))))
                .isEqualTo(page("page-" + zero.value() + ".php, page.php"));
    }

    @Test
    void singles() throws Exception {
        SiteId site = site();
        long admin = user(site, "administrator");
        PostId hello = post(site, "post", "publish", "hello-world", admin, null);
        long aside = term(site, "post_format", "post-format-aside", "post-format-aside");
        assign(site, hello, aside);
        PostId japanese = post(site, "post", "publish", "%e6%97%a5%e6%9c%ac%e8%aa%9e", admin, null);
        PostId slash = post(site, "post", "publish", "a%2fb", admin, null);
        PostId notUtf8 = post(site, "post", "publish", "a%ffb", admin, null);
        post(site, "book", "publish", "dune", admin, null);
        PostId draft = post(site, "post", "draft", "", admin, null);
        PostId zero = post(site, "post", "publish", "0", admin, null);

        // a post format changes nothing
        assertThat(ladder(site, "/hello-world/"))
                .isEqualTo(single("single-post-hello-world.php, single-post.php, single.php"));
        assertThat(ladder(site, "/", Map.of("p", id(japanese))))
                .isEqualTo(single("single-post-\u65e5\u672c\u8a9e.php, single-post-%e6%97%a5%e6%9c%ac%e8%aa%9e.php,"
                        + " single-post.php, single.php"));
        // no validate_file on the single list: the decoded slash stays
        assertThat(ladder(site, "/", Map.of("p", id(slash))))
                .isEqualTo(single("single-post-a/b.php, single-post-a%2fb.php, single-post.php, single.php"));
        // a byte that is not UTF-8 once decoded is kept as an unpaired surrogate, which names no file
        assertThat(ladder(site, "/", Map.of("p", id(notUtf8))))
                .isEqualTo(single("single-post-a\udcffb.php, single-post-a%ffb.php, single-post.php, single.php"));
        assertThat(ladder(site, "/", Map.of("book", "dune")))
                .isEqualTo(single("single-book-dune.php, single-book.php, single.php"));
        // a previewed draft has no slug, and its type's entry with the empty slug stays
        assertThat(ladder(site, "/", Map.of("p", id(draft), "preview", "true"), viewer(admin)))
                .isEqualTo(single("single-post-.php, single-post.php, single.php"));
        // so does a slug PHP reads as false
        assertThat(ladder(site, "/", Map.of("p", id(zero))))
                .isEqualTo(single("single-post-0.php, single-post.php, single.php"));
    }

    @Test
    void attachments() throws Exception {
        SiteId site = site();
        long admin = user(site, "administrator");
        option(site, "wp_attachment_pages_enabled", number(1));
        Map<String, String> lists = new LinkedHashMap<>();
        lists.put("image/jpeg", "image-jpeg.php, jpeg.php, image.php, attachment.php");
        lists.put("application/pdf", "application-pdf.php, pdf.php, application.php, attachment.php");
        lists.put("text", "text.php, attachment.php");
        lists.put(
                "application/vnd.ms-excel",
                "application-vnd.ms-excel.php, vnd.ms-excel.php, application.php, attachment.php");
        lists.put("image/gif", "image-gif.php, gif.php, image.php, attachment.php");
        lists.put("", ".php, attachment.php");
        lists.put("image/", "image.php, attachment.php");
        lists.put("a/b/c", "a-b.php, b.php, a.php, attachment.php");
        // a subtype PHP reads as false is no subtype
        lists.put("image/0", "image.php, attachment.php");
        List<String> single =
                with(List.of("single: single-attachment-att.php, single-attachment.php, single.php"), SINGULAR);
        for (Map.Entry<String, String> entry : lists.entrySet()) {
            PostId attachment = post(site, "attachment", "inherit", "att", admin, null);
            mimeTypes.type(attachment.value(), entry.getKey());
            assertThat(ladder(site, "/", Map.of("attachment_id", id(attachment))))
                    .as("attachment of type %s", entry.getKey())
                    .isEqualTo(with(List.of("attachment: " + entry.getValue()), single));
        }
        // with attachment pages off the lists are the same
        SiteId off = site();
        long offAdmin = user(off, "administrator");
        option(off, "wp_attachment_pages_enabled", number(0));
        PostId png = post(off, "attachment", "inherit", "att", offAdmin, null);
        mimeTypes.type(png.value(), "image/png");
        assertThat(ladder(off, "/", Map.of("attachment_id", id(png))))
                .isEqualTo(with(List.of("attachment: image-png.php, png.php, image.php, attachment.php"), single));
    }

    @Test
    void archives() throws Exception {
        SiteId site = site();
        long admin = user(site, "admin", "administrator");
        long other = user(site, "%e6%97%a5", "author");
        long zeroUser = user(site, "0", "author");
        PostId hello = post(site, "post", "publish", "hello-world", admin, null);
        PostId second = post(site, "post", "publish", "second", other, null);
        PostId third = post(site, "post", "publish", "third", zeroUser, null);
        post(site, "book", "publish", "dune", admin, null);
        post(site, "magazine", "publish", "issue", admin, null);
        long uncategorized = termId(site, "category", "uncategorized");
        long unicode = term(site, "category", "\u00dcn\u00efc\u00f6d\u00e9 \u65e5\u672c", "unicode-%e6%97%a5%e6%9c%ac");
        long slashy = term(site, "category", "Slashy", "x%2Fy");
        long t1 = term(site, "post_tag", "t1", "t1");
        long tagJapan = term(site, "post_tag", "\u65e5\u672c", "%e6%97%a5%e6%9c%ac");
        long scifi = term(site, "genre", "scifi", "scifi");
        long genreJapan = term(site, "genre", "\u00dcn\u00ef \u65e5\u672c", "uni-%e6%97%a5%e6%9c%ac");
        long aside = term(site, "post_format", "post-format-aside", "post-format-aside");
        long zero = term(site, "category", "Zero", "0");
        long genreZero = term(site, "genre", "Zero", "0");
        for (long term : List.of(uncategorized, unicode, slashy, t1, tagJapan, scifi, genreJapan, aside, genreZero)) {
            assign(site, hello, term);
        }
        assign(site, second, uncategorized);
        assign(site, third, zero);

        List<String> uncategorizedList = with(
                List.of("category: category-uncategorized.php, category-" + uncategorized + ".php, category.php"),
                ARCHIVE);
        assertThat(ladder(site, "/category/uncategorized/")).isEqualTo(uncategorizedList);
        assertThat(ladder(site, "/", Map.of("cat", Long.toString(uncategorized))))
                .isEqualTo(uncategorizedList);
        assertThat(ladder(site, "/", Map.of("cat", Long.toString(unicode))))
                .isEqualTo(with(
                        List.of("category: category-unicode-\u65e5\u672c.php, category-unicode-%e6%97%a5%e6%9c%ac.php,"
                                + " category-" + unicode + ".php, category.php"),
                        ARCHIVE));
        // no validate_file on the category list either
        assertThat(ladder(site, "/", Map.of("cat", Long.toString(slashy))))
                .isEqualTo(with(
                        List.of("category: category-x/y.php, category-x%2Fy.php, category-" + slashy
                                + ".php, category.php"),
                        ARCHIVE));
        // a slug PHP reads as false: no slug and no id entries
        assertThat(ladder(site, "/", Map.of("cat", Long.toString(zero))))
                .isEqualTo(with(List.of("category: category.php"), ARCHIVE));
        assertThat(ladder(site, "/tag/t1/"))
                .isEqualTo(with(List.of("tag: tag-t1.php, tag-" + t1 + ".php, tag.php"), ARCHIVE));
        assertThat(ladder(site, "/tag/%E6%97%A5%E6%9C%AC/"))
                .isEqualTo(with(
                        List.of("tag: tag-\u65e5\u672c.php, tag-%e6%97%a5%e6%9c%ac.php, tag-" + tagJapan
                                + ".php, tag.php"),
                        ARCHIVE));
        assertThat(ladder(site, "/", Map.of("genre", "scifi")))
                .isEqualTo(with(
                        List.of("taxonomy: taxonomy-genre-scifi.php, taxonomy-genre-" + scifi
                                + ".php, taxonomy-genre.php, taxonomy.php"),
                        ARCHIVE));
        assertThat(ladder(site, "/", Map.of("genre", "uni-%e6%97%a5%e6%9c%ac")))
                .isEqualTo(with(
                        List.of(
                                "taxonomy: taxonomy-genre-uni-\u65e5\u672c.php, taxonomy-genre-uni-%e6%97%a5%e6%9c%ac.php,"
                                        + " taxonomy-genre-" + genreJapan + ".php, taxonomy-genre.php, taxonomy.php"),
                        ARCHIVE));
        // a taxonomy term whose slug PHP reads as false lists taxonomy.php alone
        assertThat(ladder(site, "/", Map.of("genre", "0,scifi")))
                .isEqualTo(with(List.of("taxonomy: taxonomy.php"), ARCHIVE));
        // a post format archive is a taxonomy archive whose post type is post
        assertThat(ladder(site, "/type/aside/"))
                .isEqualTo(List.of(
                        "taxonomy: taxonomy-post_format-post-format-aside.php, taxonomy-post_format-" + aside
                                + ".php, taxonomy-post_format.php, taxonomy.php",
                        "archive: archive-post.php, archive.php",
                        "index: index.php"));
        // a post type archive consults the archive list twice
        assertThat(ladder(site, "/", Map.of("post_type", "book")))
                .isEqualTo(List.of(
                        "archive: archive-book.php, archive.php",
                        "archive: archive-book.php, archive.php",
                        "index: index.php"));
        // a type without an archive has no archive request: the home page
        assertThat(ladder(site, "/", Map.of("post_type", "magazine")))
                .isEqualTo(List.of("frontpage: front-page.php", "home: home.php, index.php", "index: index.php"));
        List<String> adminList =
                with(List.of("author: author-admin.php, author-" + admin + ".php, author.php"), ARCHIVE);
        assertThat(ladder(site, "/author/admin/")).isEqualTo(adminList);
        assertThat(ladder(site, "/", Map.of("author", Long.toString(admin)))).isEqualTo(adminList);
        // no decoded form on the author list
        assertThat(ladder(site, "/", Map.of("author", Long.toString(other))))
                .isEqualTo(
                        with(List.of("author: author-%e6%97%a5.php, author-" + other + ".php, author.php"), ARCHIVE));
        assertThat(ladder(site, "/", Map.of("author", Long.toString(zeroUser))))
                .isEqualTo(with(List.of("author: author-0.php, author-" + zeroUser + ".php, author.php"), ARCHIVE));
        List<String> date = with(List.of("date: date.php"), ARCHIVE);
        assertThat(ladder(site, "/2026/")).isEqualTo(date);
        assertThat(ladder(site, "/2026/01/")).isEqualTo(date);
        assertThat(ladder(site, "/2026/01/05/")).isEqualTo(date);
    }

    @Test
    void searchAnd404() throws Exception {
        SiteId site = site();
        long admin = user(site, "administrator");
        post(site, "post", "publish", "hello-world", admin, null);
        manyPosts(site, admin);
        List<String> search = List.of("search: search.php", "index: index.php");
        assertThat(ladder(site, "/", Map.of("s", "hello"))).isEqualTo(search);
        assertThat(ladder(site, "/", Map.of("s", "zzzqqq"))).isEqualTo(search);
        assertThat(ladder(site, "/page/2/", Map.of("s", "p"))).isEqualTo(search);
        assertThat(ladder(site, "/no-such-thing/")).isEqualTo(List.of("404: 404.php", "index: index.php"));
    }

    @Test
    void pageTemplateMeta() throws Exception {
        SiteId site = site();
        long admin = user(site, "administrator");
        Map<String, String> pages = new LinkedHashMap<>();
        // default reads as none; a blank value is kept; a value validate_file refuses is dropped
        pages.put("default", "");
        pages.put(" ", " , ");
        pages.put("x/../y.php", "");
        pages.put("C:x", "");
        pages.put("0", "");
        pages.put("page.php", "page.php, ");
        pages.put("page-templates/full.php", "page-templates/full.php, ");
        for (Map.Entry<String, String> entry : pages.entrySet()) {
            PostId about = post(site, "page", "publish", "about", admin, null);
            template(site, about, entry.getKey());
            assertThat(ladder(site, "/", Map.of("page_id", id(about))))
                    .as("page template %s", entry.getKey())
                    .isEqualTo(page(entry.getValue() + "page-about.php, page-" + about.value() + ".php, page.php"));
        }
        Map<String, String> posts = new LinkedHashMap<>();
        posts.put("page-templates/full.php", "page-templates/full.php, ");
        posts.put("default", "");
        posts.put("../x.php", "");
        posts.put("0", "");
        for (Map.Entry<String, String> entry : posts.entrySet()) {
            PostId hello = post(site, "post", "publish", "hello-world", admin, null);
            template(site, hello, entry.getKey());
            assertThat(ladder(site, "/", Map.of("p", id(hello))))
                    .as("post template %s", entry.getKey())
                    .isEqualTo(single(entry.getValue() + "single-post-hello-world.php, single-post.php, single.php"));
        }
    }

    @Test
    void embedHasNoRung() throws Exception {
        SiteId site = site();
        long admin = user(site, "administrator");
        post(site, "post", "publish", "hello-world", admin, null);
        // the front module answers an embed itself, before any template
        FrontRequest embed = request(site, "/hello-world/embed/", Map.of(), Viewer.anonymous());
        assertThat(embed.status()).isEqualTo(404);
        // a request flagged as an embed lists what the same request without the flag lists
        FrontRequest single = request(site, "/hello-world/", Map.of(), Viewer.anonymous());
        List<String> flagged = onSite(
                site,
                Viewer.anonymous(),
                () -> lines(hierarchy.ladder(single.withFlags(single.flags().withEmbed(true)))));
        assertThat(flagged).isEqualTo(single("single-post-hello-world.php, single-post.php, single.php"));
    }

    @Test
    void oddRequestsAndStoredValuesNeverThrow() throws Exception {
        SiteId site = site();
        long admin = user(site, "administrator");
        List<Map<String, String>> queries = new ArrayList<>();
        List<String> odd = List.of(
                "%",
                "%%",
                "%0",
                "%00",
                "+%+",
                "%ff%fe%fd",
                "%c3",
                "%ed%a0%80",
                "a%2f..%2fb",
                "..%2f..%2findex",
                "%2e%2e%2f",
                "x".repeat(200),
                "%e6".repeat(66));
        for (String slug : odd) {
            PostId post = post(site, "post", "publish", slug, admin, null);
            PostId page = post(site, "page", "publish", slug, admin, null);
            PostId attachment = post(site, "attachment", "inherit", slug, admin, null);
            mimeTypes.type(attachment.value(), slug);
            template(site, post, slug);
            template(site, page, slug);
            queries.add(Map.of("p", id(post)));
            queries.add(Map.of("page_id", id(page)));
            queries.add(Map.of("attachment_id", id(attachment)));
            queries.add(Map.of("cat", Long.toString(term(site, "category", slug, slug))));
        }
        for (String template : List.of(
                "../../index",
                "templates/index.html",
                "/etc/passwd",
                "C:x",
                "single.php/../../x",
                "a\u0000b",
                "x".repeat(2048),
                "index.PHP")) {
            PostId page = post(site, "page", "publish", "about", admin, null);
            template(site, page, template);
            queries.add(Map.of("page_id", id(page)));
        }
        for (String type : List.of("/", "//", "a//b", "/b", "a/")) {
            PostId attachment = post(site, "attachment", "inherit", "att", admin, null);
            mimeTypes.type(attachment.value(), type);
            queries.add(Map.of("attachment_id", id(attachment)));
        }
        for (Map<String, String> query : queries) {
            List<String> ladder =
                    assertTimeoutPreemptively(Duration.ofSeconds(10), () -> ladder(site, "/", query), query.toString());
            assertThat(ladder).as("ladder of %s", query).endsWith("index: index.php");
        }
        for (String path : List.of(
                "/%ZZ/",
                "/%/",
                "/%00/",
                "/..%2F..%2F/",
                "/a+b/",
                "/" + "x".repeat(2048) + "/",
                "/%ff%fe/",
                "/\u0000/",
                "/type/%00/",
                "/author/%ff/",
                "/category/%2e%2e/")) {
            List<String> ladder = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> ladder(site, path), path);
            assertThat(ladder).as("ladder of %s", path).endsWith("index: index.php");
        }
    }

    // ---- the lists
    // ----------------------------------------------------------------------------------------------------

    static List<String> page(String names) {
        return with(List.of("page: " + names), SINGULAR);
    }

    static List<String> single(String names) {
        return with(List.of("single: " + names), SINGULAR);
    }

    @SafeVarargs
    static List<String> with(List<String>... parts) {
        List<String> all = new ArrayList<>();
        for (List<String> part : parts) {
            all.addAll(part);
        }
        return all;
    }

    static List<String> lines(List<TemplateRung> ladder) {
        return ladder.stream()
                .map(rung -> rung.type() + ": " + String.join(", ", rung.names()))
                .toList();
    }

    List<String> ladder(SiteId site, String path) throws Exception {
        return ladder(site, path, Map.of());
    }

    List<String> ladder(SiteId site, String path, Map<String, String> query) throws Exception {
        return ladder(site, path, query, Viewer.anonymous());
    }

    List<String> ladder(SiteId site, String path, Map<String, String> query, Viewer viewer) throws Exception {
        return onSite(site, viewer, () -> lines(hierarchy.ladder(resolve(path, query, viewer))));
    }

    FrontRequest request(SiteId site, String path, Map<String, String> query, Viewer viewer) throws Exception {
        return onSite(site, viewer, () -> resolve(path, query, viewer));
    }

    private FrontRequest resolve(String path, Map<String, String> query, Viewer viewer) {
        Map<String, List<String>> parameters = new LinkedHashMap<>();
        query.forEach((name, value) -> parameters.put(name, List.of(value)));
        return resolver.resolve(path, parameters, viewer);
    }

    private <T> T onSite(SiteId site, Viewer viewer, java.util.concurrent.Callable<T> work) throws Exception {
        return scope.call(site, () -> {
            Arc.container().instance(CurrentIdentityAssociation.class).get().setIdentity(viewer.identity());
            return work.call();
        });
    }

    /** The viewer {@code user} logged in. */
    static Viewer viewer(long user) {
        String subject = "user-" + user;
        return new Viewer(
                Optional.of(UserId.of(user)),
                QuarkusSecurityIdentity.builder()
                        .setPrincipal(new QuarkusPrincipal(subject))
                        .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(UserId.of(user), subject))
                        .build());
    }

    // ---- the fixture ----------------------------------------------------------------------------------------------

    /** A new site with {@code /%postname%/} permalinks and posts on the front. */
    private SiteId site() throws Exception {
        String domain = "ladder-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId site = system.call(
                () -> sites.create(NewSite.of(domain, "/", "Ladder")).id());
        option(site, "permalink_structure", TextNode.valueOf("/%postname%/"));
        option(site, "show_on_front", TextNode.valueOf("posts"));
        return site;
    }

    private void option(SiteId site, String name, JsonNode value) {
        scope.run(site, () -> options.set(site, name, value, true));
    }

    private static JsonNode number(PostId post) {
        return number(post.value());
    }

    private static JsonNode number(long value) {
        return JsonNodeFactory.instance.numberNode(value);
    }

    private static String id(PostId post) {
        return Long.toString(post.value());
    }

    private void template(SiteId site, PostId post, String template) {
        scope.run(site, () -> system.run(() -> pageTemplates.set(post, template)));
    }

    private void content(PostId post, String content) {
        Jdbc.update(dataSource, "update qw_post set content = ? where id = ?", content, post.value());
    }

    /** Twelve more posts, more than a page of them, each with a {@code p} in its slug. */
    private void manyPosts(SiteId site, long author) {
        for (int i = 0; i < 12; i++) {
            post(site, "post", "publish", "p" + i, author, null);
        }
    }

    /** A user who is a member of {@code site} with {@code role}, named after a fresh nicename. */
    private long user(SiteId site, String role) {
        return user(site, "user-" + UUID.randomUUID().toString().substring(0, 8), role);
    }

    /** The user with {@code nicename} (made once), a member of {@code site} with {@code role}. */
    private long user(SiteId site, String nicename, String role) {
        List<List<Object>> known = Jdbc.rows(dataSource, "select id from qw_user_profile where nicename = ?", nicename);
        long user;
        if (known.isEmpty()) {
            String subject = nicename + "-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)",
                    subject,
                    nicename,
                    nicename);
            user = firstId(dataSource, "select id from qw_user_profile where subject = ?", subject);
        } else {
            user = ((Number) known.get(0).get(0)).longValue();
        }
        Jdbc.update(
                dataSource,
                "insert into qw_site_membership (site_id, user_id, roles, capabilities) values (?, ?, " + json() + ", "
                        + json() + ")",
                site.value(),
                user,
                "[\"" + role + "\"]",
                "{}");
        return user;
    }

    /** A post row written past the service, dated {@link #DATE} (a draft has no publication date). */
    private PostId post(SiteId site, String type, String status, String slug, long author, PostId parent) {
        String guid = "guid-" + UUID.randomUUID();
        boolean dated = !status.equals("draft");
        List<Object> params = new ArrayList<>(List.of(site.value(), type, status, slug, slug, author));
        params.add(parent == null ? null : parent.value());
        if (dated) {
            params.add(instantText(DATE));
        }
        params.add(instantText(DATE));
        params.add(instantText(DATE));
        params.add(guid);
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id, parent_id,"
                        + " published_at, created_at, modified_at, comment_status, ping_status, guid) values"
                        + " (?, ?, ?, ?, ?, 'c', '', ?, ?, " + (dated ? instant() : "null") + ", " + instant() + ", "
                        + instant() + ", 'open', 'open', ?)",
                params.toArray());
        return PostId.of(firstId(dataSource, "select id from qw_post where guid = ?", guid));
    }

    /** A term row written past the service. */
    private long term(SiteId site, String taxonomy, String name, String slug) {
        Jdbc.update(
                dataSource,
                "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?, ?, ?, ?, null,"
                        + " '')",
                site.value(),
                taxonomy,
                name,
                slug);
        return termId(site, taxonomy, slug);
    }

    private long termId(SiteId site, String taxonomy, String slug) {
        return firstId(
                dataSource,
                "select id from qw_term where site_id = ? and taxonomy = ? and slug = ?",
                site.value(),
                taxonomy,
                slug);
    }

    private void assign(SiteId site, PostId post, long term) {
        Jdbc.update(
                dataSource,
                "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                site.value(),
                post.value(),
                term);
    }

    private static long firstId(AgroalDataSource dataSource, String sql, Object... params) {
        return ((Number) Jdbc.rows(dataSource, sql, params).get(0).get(0)).longValue();
    }

    private static String json() {
        return TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
    }

    private static String instant() {
        return TestDb.kind().equals("postgresql") ? "cast(? as timestamp with time zone)" : "cast(? as datetime(6))";
    }

    private static String instantText(String iso) {
        return TestDb.kind().equals("postgresql") ? iso : iso.replace("T", " ").replace("Z", "");
    }
}
