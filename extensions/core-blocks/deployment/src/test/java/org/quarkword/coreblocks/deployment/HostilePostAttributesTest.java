package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.UserProfile;

/**
 * Saved post block attributes written to break out of the markup, as an author without {@code unfiltered_html} could
 * save them: no value adds an element, an attribute or a CSS declaration that WordPress 7.1.3's output for the same
 * input does not have. Each render runs on the test's own thread within {@link Bounded}'s bound. A database test (the
 * blocks read a stored post) under the shared name the post block tasks add to.
 */
class HostilePostAttributesTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            HostilePostAttributesTest.class,
            CoreRenders.class,
            Bounded.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            TestMainQueries.class);

    /**
     * One saved block: its markup, and the tags and sorted attribute names of WordPress's output for it (as
     * {@link #tags} writes them). None of WordPress's outputs has a style attribute.
     */
    record Case(String label, String markup, List<String> expectedTags) {}

    private static final int MEGABYTE = 1 << 20;

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    TestMainQueries queries;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    private static List<Case> cases() {
        return List.of(
                new Case(
                        "post-title rel and target",
                        "<!-- wp:post-title {\"level\":0,\"isLink\":true,\"rel\":\"noopener\\\" onmouseover=\\\"x\","
                                + "\"linkTarget\":\"_blank\\\"><script>\"} /-->",
                        List.of("P class", "A href,rel,target", "EM ")),
                new Case(
                        "post-title legacy alignment",
                        "<!-- wp:post-title {\"textAlign\":\"center\\\" x=\\\"y\",\"style\":{\"elements\":{\"link\":"
                                + "{\"color\":{\"text\":\"#f00\"}}},\"typography\":{\"textAlign\":\"right\"}}} /-->",
                        List.of("H2 class", "EM ")),
                new Case(
                        "post-title level with markup",
                        "<!-- wp:post-title {\"level\":\"1 onclick=x\"} /-->",
                        List.of("H2 class", "EM ")),
                new Case(
                        "read-more content",
                        "<!-- wp:read-more {\"content\":\"Keep <b>reading</b><script>x</script>\","
                                + "\"linkTarget\":\"_blank\",\"justifyContent\":\"right\"} /-->",
                        List.of("A class,href,target", "B ", "SPAN class", "EM ")),
                new Case(
                        "read-more target and justification",
                        "<!-- wp:read-more {\"content\":\"<img src=x onerror=y>Go\",\"linkTarget\":\"_top\\\" "
                                + "onclick=\\\"x\",\"justifyContent\":\"left\\\" style=\\\"color:red\"} /-->",
                        List.of("A class,href,target", "IMG src", "SPAN class", "EM ")),
                new Case(
                        "read-more text and target with NUL",
                        "<!-- wp:read-more {\"content\":\"a\\u0000<scr\\u0000ipt>x</script>\","
                                + "\"linkTarget\":\"_blank\\u0000\\\" onclick=\\\"x\"} /-->",
                        List.of("A class,href,target", "SPAN class", "EM ")),
                new Case(
                        "read-more text of a megabyte",
                        "<!-- wp:read-more {\"content\":\"<b>" + "a".repeat(MEGABYTE) + "</b>\"} /-->",
                        List.of("A class,href,target", "B ", "SPAN class", "EM ")),
                new Case(
                        "post-title legacy alignment of a megabyte",
                        "<!-- wp:post-title {\"textAlign\":\"" + "x\\\" ".repeat(MEGABYTE / 3) + "\"} /-->",
                        List.of("H2 class", "EM ")),
                new Case(
                        "post-excerpt more text with NUL, markup and quotes",
                        "<!-- wp:post-excerpt {\"excerptLength\":2,\"moreText\":\"a\\u0000<scr\\u0000ipt>x</script>"
                                + "<img src=x onerror=y>\\\" onclick=\\\"z\",\"showMoreOnNewLine\":false} /-->",
                        List.of("DIV class", "P class", "A class,href", "IMG src")),
                new Case(
                        "post-excerpt legacy alignment and link colour",
                        "<!-- wp:post-excerpt {\"textAlign\":\"center\\\" x=\\\"y\",\"style\":{\"elements\":"
                                + "{\"link\":{\"color\":{\"text\":\"#f00\"}}}}} /-->",
                        List.of("DIV class", "P class")),
                new Case(
                        "post-excerpt more text of a megabyte",
                        "<!-- wp:post-excerpt {\"moreText\":\"<b>" + "a".repeat(MEGABYTE) + "</b>\"} /-->",
                        List.of("DIV class", "P class", "P class", "A class,href", "B ")),
                new Case(
                        "post-excerpt legacy alignment of a megabyte",
                        "<!-- wp:post-excerpt {\"textAlign\":\"" + "x\\\" ".repeat(MEGABYTE / 3) + "\"} /-->",
                        List.of("DIV class", "P class")),
                new Case(
                        "post-date datetime breaking out",
                        "<!-- wp:post-date {\"datetime\":\"\\\"><script>x</script>\",\"isLink\":true} /-->",
                        List.of("DIV class", "A href", "TIME datetime")),
                new Case(
                        "post-date datetime with NUL under human-diff",
                        "<!-- wp:post-date {\"datetime\":\"2020\\u0000\\\"><script>x</script>\","
                                + "\"format\":\"human-diff\"} /-->",
                        List.of("DIV class", "TIME datetime")),
                new Case(
                        "post-date format writing markup",
                        "<!-- wp:post-date {\"datetime\":\"2020-01-01T00:00:00Z\",\"format\":\"\\\\<\\\\s\\\\c\\\\r"
                                + "\\\\i\\\\p\\\\t\\\\> \\\\\\\" \\\\o\\\\n\\\\c\\\\l\\\\i\\\\c\\\\k=x\"} /-->",
                        List.of("DIV class", "TIME datetime")),
                new Case(
                        "post-date legacy alignment and link colour",
                        "<!-- wp:post-date {\"datetime\":\"2020-01-01T00:00:00Z\",\"textAlign\":\"center\\\" x=\\\"y\","
                                + "\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}}} /-->",
                        List.of("DIV class", "TIME datetime")),
                new Case(
                        "post-date datetime of a megabyte",
                        "<!-- wp:post-date {\"datetime\":\"2020-01-01T00:00:00Z" + " ".repeat(MEGABYTE)
                                + "\\\"><b>\",\"format\":\"human-diff\"} /-->",
                        List.of("DIV class", "TIME datetime")),
                new Case(
                        "post-date format of a megabyte",
                        "<!-- wp:post-date {\"datetime\":\"2020-01-01T00:00:00Z\",\"format\":\""
                                + "\\\\<Y".repeat(MEGABYTE / 4) + "\"} /-->",
                        List.of("DIV class", "TIME datetime")),
                new Case(
                        "avatar target, class, border colour and radius breaking out",
                        "<!-- wp:avatar {\"isLink\":true,\"linkTarget\":\"_top\\\"x\",\"borderColor\":\"x\\\" onload=\\\"y\","
                                + "\"className\":\"a\\\" b\",\"style\":{\"border\":{\"radius\":\"1px\\\" onload=\\\"x\"}}} /-->",
                        List.of("DIV class", "A class,href,target", AVATAR_IMG)),
                new Case(
                        "avatar link target of a megabyte",
                        "<!-- wp:avatar {\"isLink\":true,\"linkTarget\":\"" + "x\\\" ".repeat(MEGABYTE / 3)
                                + "\"} /-->",
                        List.of("DIV class", "A class,href,target", AVATAR_IMG)),
                new Case(
                        "avatar border colour of a megabyte",
                        "<!-- wp:avatar {\"borderColor\":\"" + "x\\\" ".repeat(MEGABYTE / 3) + "\"} /-->",
                        List.of("DIV class", AVATAR_IMG)),
                new Case(
                        "avatar size of a megabyte",
                        "<!-- wp:avatar {\"size\":\"" + "9".repeat(MEGABYTE) + "\"} /-->",
                        List.of("DIV class", AVATAR_IMG)),
                new Case(
                        "post-author byline, target, alignment and justification breaking out",
                        "<!-- wp:post-author {\"showBio\":true,\"byline\":\"By <em>x</em><script>y</script><img src=x"
                                + " onerror=y>\",\"isLink\":true,\"linkTarget\":\"_top\\\" onclick=\\\"x\","
                                + "\"textAlign\":\"center\\\" x=\\\"y\",\"itemsJustification\":\"right\\\" onload=\\\"z\","
                                + "\"className\":\"a\\\" b\"} /-->",
                        List.of(
                                "DIV class",
                                "DIV class",
                                AVATAR_IMG,
                                "DIV class",
                                "P class",
                                "EM ",
                                "IMG src",
                                "P class",
                                "A href,target",
                                "P class",
                                "EM ")),
                new Case(
                        "post-author byline of a megabyte",
                        "<!-- wp:post-author {\"showAvatar\":false,\"byline\":\"<b>" + "a".repeat(MEGABYTE)
                                + "</b>\"} /-->",
                        List.of("DIV class", "DIV class", "P class", "B ", "P class")),
                new Case(
                        "post-author and author name link targets of a megabyte",
                        "<!-- wp:post-author {\"showAvatar\":false,\"isLink\":true,\"linkTarget\":\""
                                + "x\\\" ".repeat(MEGABYTE / 3) + "\"} /--><!-- wp:post-author-name {\"isLink\":true,"
                                + "\"linkTarget\":\"" + "x\\\" ".repeat(MEGABYTE / 3) + "\"} /-->",
                        List.of(
                                "DIV class",
                                "DIV class",
                                "P class",
                                "A href,target",
                                "DIV class",
                                "A class,href,target")),
                new Case(
                        "author name and biography target and alignment breaking out",
                        "<!-- wp:post-author-name {\"isLink\":true,\"linkTarget\":\"_blank\\\"><script>\","
                                + "\"textAlign\":\"left\\\" x=\\\"y\"} /--><!-- wp:post-author-biography {\"textAlign\":"
                                + "\"left\\\" x=\\\"y\"} /-->",
                        List.of("DIV class", "A class,href,target", "DIV class", "EM ")),
                new Case(
                        "post-author justification of a megabyte",
                        "<!-- wp:post-author {\"showAvatar\":false,\"itemsJustification\":\""
                                + "x\\\" ".repeat(MEGABYTE / 3) + "\"} /-->",
                        List.of("DIV class", "DIV class", "P class")),
                new Case(
                        "post-terms separator, prefix, suffix and alignment breaking out",
                        "<!-- wp:post-terms {\"term\":\"category\",\"prefix\":\"Tags: <b>x</b><script>s</script>\\\""
                                + " onclick=\\\"y\",\"suffix\":\"<i>end</i><img src=x onerror=y>\",\"separator\":"
                                + "\" <|> \\\"><script>\",\"textAlign\":\"center\\\" x=\\\"y\"} /-->",
                        List.of(
                                "DIV class",
                                "SPAN class",
                                "B ",
                                "A href,rel",
                                "SPAN class",
                                "A href,rel",
                                "SPAN class",
                                "I ",
                                "IMG src")),
                new Case(
                        "post-terms separator and prefix with NUL",
                        "<!-- wp:post-terms {\"term\":\"category\",\"separator\":\"a\\u0000\\\"><scr\\u0000ipt>x"
                                + "</script>\",\"prefix\":\"a\\u0000<scr\\u0000ipt>x</script>\"} /-->",
                        List.of("DIV class", "SPAN class", "A href,rel", "SPAN class", "A href,rel")),
                new Case(
                        "post-terms prefix of a megabyte",
                        "<!-- wp:post-terms {\"term\":\"category\",\"prefix\":\"<b>" + "a".repeat(MEGABYTE)
                                + "</b>\"} /-->",
                        List.of("DIV class", "SPAN class", "B ", "A href,rel", "SPAN class", "A href,rel")),
                new Case(
                        "post-terms suffix of a megabyte",
                        "<!-- wp:post-terms {\"term\":\"category\",\"suffix\":\"<b>" + "a".repeat(MEGABYTE)
                                + "</b>\"} /-->",
                        List.of("DIV class", "A href,rel", "SPAN class", "A href,rel", "SPAN class", "B ")),
                new Case(
                        "post-terms separator of a megabyte",
                        "<!-- wp:post-terms {\"term\":\"category\",\"separator\":\"" + "x\\\" ".repeat(MEGABYTE / 3)
                                + "\"} /-->",
                        List.of("DIV class", "A href,rel", "SPAN class", "A href,rel")),
                new Case(
                        "post-terms legacy alignment of a megabyte",
                        "<!-- wp:post-terms {\"term\":\"category\",\"textAlign\":\"" + "x\\\" ".repeat(MEGABYTE / 3)
                                + "\"} /-->",
                        List.of("DIV class", "A href,rel", "SPAN class", "A href,rel")));
    }

    /** The avatar image's tag as {@link #tags} writes it. */
    private static final String AVATAR_IMG = "IMG alt,class,decoding,height,loading,src,srcset,width";

    /** A NUL in read more's text and target, as WordPress writes them: kses drops it, the attribute keeps it. */
    @Test
    void nulInReadMoreTextAndTarget() throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Plain", "<p>Body.</p>"));
        String html = CoreRenders.doBlocks(
                        rendering,
                        "<!-- wp:read-more {\"content\":\"a\\u0000<scr\\u0000ipt>x</script>\","
                                + "\"linkTarget\":\"_blank\\u0000\\\" onclick=\\\"x\"} /-->",
                        Optional.of(post.renderPost()))
                .html();
        assertThat(html).contains(" target=\"_blank\u0000&quot; onclick=&quot;x\">ax<span ");
    }

    /**
     * A NUL, a broken script tag, an event handler and stray quotes in the excerpt's more text, as WordPress writes
     * them: kses drops the NUL bytes, the script tag and the handler, and leaves the quotes as text.
     */
    @Test
    void nulAndQuotesInExcerptMoreText() throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Plain", "<p>Body text here.</p>"));
        String html = CoreRenders.doBlocks(
                        rendering,
                        "<!-- wp:post-excerpt {\"excerptLength\":2,\"moreText\":\"a\\u0000<scr\\u0000ipt>x</script>"
                                + "<img src=x onerror=y>\\\" onclick=\\\"z\"} /-->",
                        Optional.of(post.renderPost()))
                .html();
        assertThat(html)
                .startsWith(
                        "<div class=\"wp-block-post-excerpt\"><p class=\"wp-block-post-excerpt__excerpt\">Body"
                                + " text&hellip;</p><p class=\"wp-block-post-excerpt__more-text\"><a class=\"wp-block-post-excerpt__more-link\" href=\"")
                .endsWith("\">ax<img src=\"x\">\" onclick=\"z</a></p></div>");
    }

    /**
     * A NUL in the avatar's link target and a border radius of a megabyte, as WordPress writes them: the target keeps
     * the NUL; safecss keeps the radius and each {@code 1px} after it as written, a declaration no browser reads.
     */
    @Test
    void nulInAvatarTargetAndBorderRadiusOfAMegabyte() throws Exception {
        UserProfile author = fixtures.user("Pat", Optional.of("pat@example.test"));
        fixtures.member(PostFixtures.MAIN, author.id(), "author");
        PostSnapshot post =
                fixtures.create(PostFixtures.post("Plain", "<p>Body.</p>").author(author.id()));
        String html = CoreRenders.doBlocks(
                        rendering,
                        "<!-- wp:avatar {\"isLink\":true,\"linkTarget\":\"_blank\\u0000\\\" onclick=\\\"x\"} /-->",
                        Optional.of(post.renderPost()))
                .html();
        assertThat(html).contains(" target=\"_blank\u0000&quot; onclick=&quot;x\"  class=\"wp-block-avatar__link\">");
        String radius = "1px;".repeat(MEGABYTE / 4);
        String markup = "<!-- wp:avatar {\"style\":{\"border\":{\"radius\":\"" + radius + "\"}}} /-->";
        String big = Bounded.bounded(
                "avatar border radius of a megabyte",
                markup.length(),
                () -> CoreRenders.doBlocksOnThisThread(rendering, markup, post.renderPost()));
        assertThat(big).contains(" height='96' width='96'  style=\"border-radius:" + radius + "\" loading='lazy'");
    }

    /**
     * The featured image's saved attributes written to break out, as WordPress writes them where its output is safe
     * (escaped link target, rel, size and slugs, the NUL kept in an attribute), and without the declarations
     * WordPress adds from an aspect ratio or an overlay colour carrying its own: the image keeps only
     * {@code object-fit:cover}, the overlay no declaration. Each render is bounded, a megabyte inputs among them.
     */
    @Test
    void featuredImageAttributesNeverAddMarkupOrDeclarations() throws Exception {
        MediaSnapshot photo = fixtures.image(PostFixtures.MAIN, "hostile.jpg", 2000, 1500, "Alt");
        PostSnapshot post = fixtures.create(PostFixtures.post("Plain", "<p>Body.</p>"));
        fixtures.thumbnail(post, photo.post().id().value());
        String img = "<img width=\"2000\" height=\"1500\" src=\"" + photo.url() + "\" class=\"";
        String tail = " decoding=\"async\" loading=\"lazy\" />";

        // WordPress writes aspect-ratio:1&quot;;background:url(x);width:100%; and
        // background-color: red;background-image:url(http://e/x.png)
        assertThat(featured(
                        post,
                        "<!-- wp:post-featured-image {\"aspectRatio\":\"1\\\";background:url(x)\",\"dimRatio\":10,"
                                + "\"customOverlayColor\":\"red;background-image:url(http://e/x.png)\"} /-->"))
                .isEqualTo(
                        "<figure class=\"wp-block-post-featured-image\">" + img
                                + "attachment-post-thumbnail size-post-thumbnail wp-post-image\" alt=\"Alt\""
                                + " style=\"object-fit:cover;\"" + tail
                                + "<span class=\"wp-block-post-featured-image__overlay"
                                + " has-background-dim has-background-dim-10\" style=\"\" aria-hidden=\"true\"></span></figure>");
        // the target, rel and size escaped where they are written, a NUL kept as WordPress keeps it
        String linked = featured(
                post,
                "<!-- wp:post-featured-image {\"isLink\":true,\"linkTarget\":\"_blank\\u0000\\\" onclick=\\\"x\","
                        + "\"rel\":\"noopener\\\" onmouseover=\\\"x\",\"sizeSlug\":\"me\\u0000dium\\\" x=\\\"y\"} /-->");
        assertThat(linked)
                .contains(
                        " target=\"_blank\u0000&quot; onclick=&quot;x\" rel=\"noopener&quot; onmouseover=&quot;x\"><img ")
                .contains(" class=\"attachment-me\u0000dium&quot; x=&quot;y size-me\u0000dium&quot; x=&quot;y"
                        + " wp-post-image\" ");
        assertThat(tags(linked))
                .containsExactly(
                        "FIGURE class", "A href,rel,target", "IMG alt,class,decoding,height,loading,src,style,width");
        // slugs written as given, the class attribute escaped as a whole
        assertThat(featured(
                        post,
                        "<!-- wp:post-featured-image {\"dimRatio\":10,\"overlayColor\":\"a\\\" onload=\\\"x\","
                                + "\"gradient\":\"g\\\"><script>\",\"className\":\"c\\\" d\"} /-->"))
                .isEqualTo("<figure class=\"c&quot; d wp-block-post-featured-image\">" + img
                        + "attachment-post-thumbnail size-post-thumbnail wp-post-image\" alt=\"Alt\""
                        + " style=\"object-fit:cover;\"" + tail + "<span class=\"wp-block-post-featured-image__overlay"
                        + " has-background-dim has-background-dim-10 has-a&quot; onload=&quot;x-background-color"
                        + " has-background-gradient has-g&quot;&gt;&lt;script&gt;-gradient-background\" style=\"\""
                        + " aria-hidden=\"true\"></span></figure>");

        // megabyte values: each is escaped or left out in time and memory linear in its size
        String breakout = "x\\\" ".repeat(MEGABYTE / 3);
        List<String> big = List.of(
                "{\"isLink\":true,\"linkTarget\":\"" + breakout + "\",\"rel\":\"" + breakout + "\"}",
                "{\"sizeSlug\":\"" + breakout + "\"}",
                "{\"aspectRatio\":\"" + "1/".repeat(MEGABYTE / 2) + "\",\"width\":\"" + breakout + "\"}",
                "{\"dimRatio\":10,\"customGradient\":\"linear-gradient(" + "red,".repeat(MEGABYTE / 4)
                        + "blue)\",\"customOverlayColor\":\"" + breakout + "\",\"overlayColor\":\"" + breakout + "\"}",
                "{\"dimRatio\":\"" + "9".repeat(MEGABYTE) + "\"}");
        for (String attributes : big) {
            String markup = "<!-- wp:post-featured-image " + attributes + " /-->";
            String html = Bounded.bounded(
                    "featured image " + attributes.substring(0, 20),
                    markup.length(),
                    () -> CoreRenders.doBlocksOnThisThread(rendering, markup, post.renderPost()));
            assertThat(html)
                    .startsWith("<figure class=\"wp-block-post-featured-image\">")
                    .endsWith("</figure>");
            assertThat(tags(html).get(0)).isEqualTo("FIGURE class");
            for (String tag : tags(html)) {
                assertThat(tag).doesNotContain("onload", "onclick", "onmouseover", ",x,", " x,");
            }
        }
        // the first image of a megabyte of content, at its end
        PostSnapshot long_ = fixtures.create(PostFixtures.post(
                "Long", "<p>" + "a <b>b</b> ".repeat(MEGABYTE / 10) + "</p><img src=\"http://wp.test/end.jpg\">"));
        String first = "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true} /-->";
        assertThat(Bounded.bounded(
                        "first image after a megabyte of content",
                        long_.content().length(),
                        () -> CoreRenders.doBlocksOnThisThread(rendering, first, long_.renderPost())))
                .isEqualTo("<figure class=\"wp-block-post-featured-image\"><img src=\"http://wp.test/end.jpg\""
                        + " style=\"object-fit:cover;\"></figure>");
    }

    /**
     * A post terms prefix of a megabyte of unclosed tags: kses keeps each tag, as WordPress's does (its output holds
     * the same 349,525 {@code <i>} tags), in time and memory linear in the prefix.
     */
    @Test
    void postTermsPrefixOfAMegabyteOfTags() throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Plain", "<p>Body.</p>"));
        fixtures.terms(post, "category", fixtures.category("Local", 0).id());
        String markup =
                "<!-- wp:post-terms {\"term\":\"category\",\"prefix\":\"" + "<i>".repeat(MEGABYTE / 3) + "\"} /-->";
        String html = Bounded.bounded(
                "post terms prefix of a megabyte of tags",
                markup.length(),
                () -> CoreRenders.doBlocksOnThisThread(rendering, markup, post.renderPost()));
        List<String> tags = tags(html);
        assertThat(tags).hasSize(MEGABYTE / 3 + 3);
        assertThat(tags.subList(0, 3)).containsExactly("DIV class", "SPAN class", "I ");
        assertThat(tags.subList(tags.size() - 2, tags.size())).containsExactly("I ", "A href,rel");
    }

    /** {@code markup} rendered for {@code post}, bounded. */
    private String featured(PostSnapshot post, String markup) {
        return Bounded.bounded(
                "featured image",
                markup.length(),
                () -> CoreRenders.doBlocksOnThisThread(rendering, markup, post.renderPost()));
    }

    @Test
    void savedAttributesNeverAddMarkupOrDeclarations() throws Exception {
        // an author with a biography, so the avatar and the author blocks have a user to show
        UserProfile author = fixtures.user(
                "Bob <b>Writer</b> & \"Co\"", Optional.of(" Bob.Writer@Example.COM "), "Bio <em>line</em> one");
        fixtures.member(PostFixtures.MAIN, author.id(), "author");
        PostSnapshot post = fixtures.create(PostFixtures.post("Hello \"World\" -- it's <em>here</em>", "<p>Body.</p>")
                .author(author.id()));
        // two categories, so the post terms block writes a separator
        fixtures.terms(
                post,
                "category",
                fixtures.category("Local", 0).id(),
                fixtures.category("News & Views", 0).id());
        for (Case c : cases()) {
            String html = Bounded.bounded(
                    c.label(),
                    c.markup().length(),
                    () -> CoreRenders.doBlocksOnThisThread(rendering, c.markup(), post.renderPost()));
            assertThat(tags(html))
                    .as("tags and attribute names of %s: %s", c.label(), html)
                    .isEqualTo(c.expectedTags());
            HtmlTagProcessor processor = new HtmlTagProcessor(html);
            while (processor.nextTag()) {
                assertThat(processor.getAttribute("style"))
                        .as("style of %s: %s", c.label(), html)
                        .isNull();
            }
        }
    }

    /**
     * Breadcrumbs separators written to end the custom property, add a declaration or break out of the attribute, and
     * separators of a megabyte: the style holds at most the one {@code --separator} declaration, and the markup is the
     * trail's own.
     */
    @Test
    void breadcrumbsSeparatorsNeverAddMarkupOrDeclarations() throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Hello \"World\" -- it's <em>here</em>", "<p>Body.</p>"));
        fixtures.terms(post, "category", fixtures.category("Local", 0).id());
        List<String> trail = List.of(
                "NAV aria-label,class,style",
                "OL ",
                "LI ",
                "A href",
                "LI ",
                "A href",
                "LI ",
                "SPAN aria-current",
                "EM ");
        // the style WordPress writes for each, except where the filter would keep a declaration of its own (null:
        // only the one declaration, or none, is asserted)
        String[][] cases = {
            {"\\\"><script>x</script>", ""},
            {"a;}x{color:red", "--separator: \"a"},
            // WordPress writes color:red
            {"x\\\";color:red;\\\"", ""},
            {"\\\\0\\\";color:red;\\\"", ""},
            // WordPress writes color:red;x&quot; here, with no quote in the separator
            {"a&b;color:red;x", ""},
            {"a\\u0000\\\"><scr\\u0000ipt>", ""},
            {";color:red", "--separator: \";color:red\""},
            {"';color:red;'", "--separator: \"';color:red;'\""},
            {"x:y;--z:\\\"w\\\"", "--separator: \"x:y"},
            {"a\\r\\tb", "--separator: \"ab\""},
            {"x".repeat(MEGABYTE), "--separator: \"" + "x".repeat(MEGABYTE) + "\""},
            {"\\\"".repeat(MEGABYTE / 2), ""},
            {";}".repeat(MEGABYTE / 2), null},
            {"x\\\";y:z;".repeat(MEGABYTE / 9), ""},
        };
        for (String[] c : cases) {
            String markup = "<!-- wp:breadcrumbs {\"separator\":\"" + c[0] + "\"} /-->";
            String html = Bounded.bounded(
                    "breadcrumbs separator",
                    markup.length(),
                    () -> CoreRenders.doBlocksOnThisThread(rendering, markup, post.renderPost()));
            String label = c[0].length() > 40 ? c[0].substring(0, 40) + "…" : c[0];
            assertThat(tags(html)).as("tags of separator %s", label).isEqualTo(trail);
            HtmlTagProcessor processor = new HtmlTagProcessor(html);
            assertThat(processor.nextTag()).isTrue();
            String style = processor.getAttribute("style");
            if (c[1] != null) {
                assertThat(style).as("style of separator %s", label).isEqualTo(c[1]);
            }
            // nothing outside the separator's string: it opens the style, and its first unescaped quote ends it
            if (!style.isEmpty()) {
                assertThat(style).as("style of separator %s", label).startsWith("--separator: \"");
                int end = closingQuote(style, "--separator: \"".length());
                assertThat(end == -1 || end == style.length() - 1)
                        .as("style of separator %s ends with its string", label)
                        .isTrue();
            }
        }
    }

    /** The index of the first quote from {@code from} on that no backslash escapes; -1 when there is none. */
    private static int closingQuote(String css, int from) {
        for (int i = from; i < css.length(); i++) {
            if (css.charAt(i) == '\\') {
                i++;
            } else if (css.charAt(i) == '"') {
                return i;
            }
        }
        return -1;
    }

    /**
     * The post navigation link on a post's own page, with a next post: a type, arrow or alignment breaking out, labels
     * holding markup, labels of a megabyte, and labels of placeholders that would repeat a long title or the whole link
     * until the page is gigabytes long, where WordPress stops at its memory limit and QuarkWord writes the wrapper
     * without a link.
     */
    @Test
    void postNavigationLinkAttributesNeverAddMarkup() throws Exception {
        PostSnapshot first = fixtures.create(
                PostFixtures.post("Main", "<p>Body.</p>").dateGmt(Instant.parse("2021-03-04T05:06:07Z")));
        PostSnapshot second = fixtures.create(
                PostFixtures.post("Same time", "<p>Body.</p>").dateGmt(Instant.parse("2021-03-05T05:06:07Z")));
        // the longest title MySQL stores
        fixtures.create(
                PostFixtures.post("t".repeat(65_535), "<p>Body.</p>").dateGmt(Instant.parse("2021-03-06T05:06:07Z")));
        String placeholders = "%title".repeat(MEGABYTE / 6);
        String links = "%link".repeat(MEGABYTE / 5);
        List<Object[]> cases = List.of(
                new Object[] {
                    "post-navigation-link type breaking out",
                    first,
                    "<!-- wp:post-navigation-link {\"type\":\"previous\\\" x=\\\"y\"} /-->",
                    List.of()
                },
                new Object[] {
                    "post-navigation-link arrow and alignment breaking out",
                    first,
                    "<!-- wp:post-navigation-link {\"arrow\":\"arrow\\\" onclick=\\\"x\",\"textAlign\":\"r\\\""
                            + " onclick=\\\"x\"} /-->",
                    List.of("DIV class", "A href,rel")
                },
                new Object[] {
                    "post-navigation-link link label with a script and a javascript: link",
                    first,
                    "<!-- wp:post-navigation-link {\"label\":\"<a href=\\\"javascript:z\\\">q</a><script>x</script>\","
                            + "\"showTitle\":true,\"linkLabel\":true} /-->",
                    List.of("DIV class", "A href,rel", "SPAN class", "A href", "SPAN class")
                },
                new Object[] {
                    "post-navigation-link label of a megabyte in the link",
                    first,
                    "<!-- wp:post-navigation-link {\"label\":\"<b>" + "a".repeat(MEGABYTE) + "</b>\"} /-->",
                    List.of("DIV class", "A href,rel", "B ")
                },
                new Object[] {
                    "post-navigation-link label of a megabyte beside the title",
                    first,
                    "<!-- wp:post-navigation-link {\"label\":\"<b>" + "a".repeat(MEGABYTE)
                            + "</b>\\u0000<script>x</script>\",\"showTitle\":true} /-->",
                    List.of("DIV class", "SPAN class", "B ", "A href,rel")
                },
                new Object[] {
                    "post-navigation-link label of a megabyte of %title with a long title",
                    second,
                    "<!-- wp:post-navigation-link {\"label\":\"" + placeholders + "\"} /-->",
                    List.of("DIV class")
                },
                new Object[] {
                    "post-navigation-link link label of a megabyte of %title with a long title",
                    second,
                    "<!-- wp:post-navigation-link {\"label\":\"" + placeholders
                            + "\",\"showTitle\":true,\"linkLabel\":true} /-->",
                    List.of("DIV class")
                },
                new Object[] {
                    "post-navigation-link label of a megabyte of %link beside a long title",
                    second,
                    "<!-- wp:post-navigation-link {\"label\":\"" + links + "\",\"showTitle\":true} /-->",
                    List.of("DIV class")
                });
        // one render first, outside the bound, so the bound does not count the first request's set-up
        navigation(first, "<!-- wp:post-navigation-link /-->");
        for (Object[] c : cases) {
            String label = (String) c[0];
            PostSnapshot global = (PostSnapshot) c[1];
            String markup = (String) c[2];
            String html = Bounded.bounded(label, markup.length(), () -> navigation(global, markup));
            assertThat(tags(html)).as("tags and attribute names of %s", label).isEqualTo(c[3]);
            assertThat(html).as("%s", label).doesNotContain("<script").doesNotContain("javascript:");
            if (((List<?>) c[3]).size() == 1) {
                // the link is left out, the wrapper kept
                assertThat(html)
                        .as("%s", label)
                        .isEqualTo("<div class=\"post-navigation-link-next wp-block-post-navigation-link\"></div>");
            }
        }
    }

    /** {@code markup} rendered on the calling thread as {@code global}'s own page, a singular request. */
    private String navigation(PostSnapshot global, String markup) {
        return CoreRenders.inRequestHere(scope -> {
                    queries.set(TestMainQueries.singular(global));
                    return scope.withPost(Optional.of(global.renderPost()), () -> {
                        StringBuilder out = new StringBuilder();
                        for (Block block : WpBlocks.parse(markup)) {
                            out.append(rendering.render(
                                    block, OptionalLong.of(global.id().value())));
                        }
                        return out.toString();
                    });
                })
                .html();
    }

    /** Each opening tag of {@code html}, as its upper-case name and its attribute names in sorted order. */
    static List<String> tags(String html) {
        List<String> out = new ArrayList<>();
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        while (processor.nextTag()) {
            Set<String> names = new TreeSet<>(processor.getAttributeNamesWithPrefix(""));
            out.add(processor.getTag() + " " + String.join(",", names));
        }
        return out;
    }
}
