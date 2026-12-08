package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * The shared render chains on stored posts, on both databases: the front-end title with its prefixes, the password
 * verdict of each loop post taken from the request (and none in a REST render), the content and excerpt of a loop item
 * for its own post, and WordPress's block content filters. Expected values are the output of php runs of WordPress
 * 7.1.3 with a classic theme on the same fixture shapes, with the addresses and post ids of this application put in.
 */
class RenderChainsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(
            RenderChainsDbTest.class,
            Types.class,
            Listed.class,
            ListRenderer.class,
            FullRenderer.class,
            PartRenderer.class,
            PartShortcode.class,
            Marker.class);

    @Inject
    RenderChains chains;

    @Inject
    RenderScope scope;

    @Inject
    BlockRenders renders;

    @Inject
    Pipeline pipeline;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Inject
    LinkBuilder links;

    @Inject
    Listed listed;

    @ApplicationScoped
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(
                    BlockType.builder("it/list").build(),
                    BlockType.builder("it/full").build(),
                    BlockType.builder("it/part").build());
        }
    }

    /** The posts the list blocks show, as a query would give them. */
    @ApplicationScoped
    public static class Listed {
        volatile List<Long> ids = List.of();
    }

    /** A post list: each item's verdict, content and excerpt, through the shared chains. */
    @ApplicationScoped
    public static class ListRenderer implements BlockRenderer {

        @Inject
        RenderChains chains;

        @Inject
        RenderScope scope;

        @Inject
        Listed listed;

        @Override
        public String blockName() {
            return "it/list";
        }

        @Override
        public String render(BlockRenderContext context) {
            StringBuilder out = new StringBuilder("<ul>");
            for (long id : listed.ids) {
                PostSnapshot post = scope.post(PostId.of(id)).orElseThrow();
                out.append("<li data-required=\"")
                        .append(chains.passwordRequired(post))
                        .append("\">")
                        .append(chains.content(post))
                        .append("<em>")
                        .append(chains.excerpt(post))
                        .append("</em></li>");
            }
            return out.append("</ul>").toString();
        }
    }

    /** The full-post shape of a latest-posts list: the latest post's content through the block content filters. */
    @ApplicationScoped
    public static class FullRenderer implements BlockRenderer {

        @Inject
        RenderChains chains;

        @Inject
        RenderScope scope;

        @Inject
        Listed listed;

        @Override
        public String blockName() {
            return "it/full";
        }

        @Override
        public String render(BlockRenderContext context) {
            PostSnapshot post = scope.post(PostId.of(listed.ids.get(0))).orElseThrow();
            String content = scope.guarded(
                            "latest-posts",
                            Long.toString(post.id().value()),
                            () -> chains.blockContentFilters(post.content(), "latest-posts"))
                    .orElse("");
            return "<li>" + post.title() + "<div>" + content + "</div></li>";
        }
    }

    /** The content a template part holds: a shortcode, text, and the part itself again. */
    static final String PART = "[part]X<!-- wp:it/part /-->";

    /** A template part: its content through the block content filters with the part's id as the seen id. */
    @ApplicationScoped
    public static class PartRenderer implements BlockRenderer {

        @Inject
        RenderChains chains;

        @Override
        public String blockName() {
            return "it/part";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<div>"
                    + chains.blockContentFilters(PART, "template_part", "template-part", "p1")
                            .orElse("halted")
                    + "</div>";
        }
    }

    /** A shortcode that renders the same part's filters while the part's own shortcodes run. */
    @ApplicationScoped
    public static class PartShortcode implements ShortcodeProvider {

        @Inject
        RenderChains chains;

        @Override
        public Map<String, ShortcodeHandler> shortcodes() {
            return Map.of(
                    "part",
                    (sc, ctx) -> chains.blockContentFilters("Y", "template_part", "template-part", "p1")
                            .orElse("halted"));
        }
    }

    /** Writes the id of the post the chain runs for, and of the scope's current post, where content asks. */
    @ApplicationScoped
    public static class Marker implements ContentFilter {

        @Inject
        RenderScope scope;

        @Override
        public String apply(String html, RenderContext ctx) {
            if (!html.contains("%ID%")) {
                return html;
            }
            return html.replace(
                            "%ID%",
                            ctx.post().map(p -> Long.toString(p.id().value())).orElse("none"))
                    .replace(
                            "%CUR%",
                            scope.currentPost()
                                    .map(p -> Long.toString(p.id().value()))
                                    .orElse("none"));
        }
    }

    /** A front-end request whose visitor's cookie gives the password of {@code given} only. */
    record Visitor(SiteId site, long given) implements RenderContext {
        @Override
        public boolean passwordGiven(PostId post) {
            return post.value() == given;
        }
    }

    /** A REST render: no cookie, no verdicts. */
    record Rest(SiteId site) implements RenderContext {}

    /** The main loop of a front-end page. */
    record MainLoop(SiteId site) implements RenderContext {
        @Override
        public boolean mainLoop() {
            return true;
        }
    }

    private PostSnapshot create(PostChanges.Builder changes) throws Exception {
        return system.call(() -> posts.create(changes.build()));
    }

    private static PostChanges.Builder post(String title, String content) {
        return PostChanges.builder().type("post").status("publish").title(title).content(content);
    }

    private static String paragraph(String text) {
        return "<!-- wp:paragraph -->\n<p>" + text + "</p>\n<!-- /wp:paragraph -->";
    }

    @Test
    void titleHasThePrefixesOnTheFrontEnd() throws Exception {
        PostSnapshot locked =
                create(post("Locked", paragraph("Hidden words here.")).password("secret"));
        PostSnapshot mine = create(post("Mine", paragraph("Private words.")).status("private"));
        PostSnapshot main = create(post("Hello \"World\" -- it's <em>here</em>", paragraph("x")));
        String[] titles = inRequest(() -> new String[] {chains.title(locked), chains.title(mine), chains.title(main)});
        assertThat(titles)
                .containsExactly(
                        "Protected: Locked",
                        "Private: Mine",
                        "Hello &#8220;World&#8221; &#8212; it&#8217;s <em>here</em>");
    }

    @Test
    void passwordVerdictComesFromTheRequestForEveryLoopPost() throws Exception {
        PostSnapshot b = create(post("Locked", paragraph("Hidden words here.")).password("secret"));
        PostSnapshot c =
                create(post("Also locked", paragraph("Hidden words here.")).password("other"));
        listed.ids = List.of(b.id().value(), c.id().value());
        String[] forms = inRequest(() -> new String[] {form(b), form(c)});

        String front =
                inRequest(() -> pipeline.doBlocks("<!-- wp:it/list /-->", new Visitor(b.site(), b.id().value())));
        assertThat(front)
                .isEqualTo("<ul><li data-required=\"false\">\n<p class=\"wp-block-paragraph\">Hidden words here.</p>\n"
                        + "<em><p>Hidden words here.</p>\n</em></li>"
                        + "<li data-required=\"true\">" + forms[1] + "<em>" + PROTECTED + "</em></li></ul>");

        // the verdicts are the request's: the same posts in the same request, asked directly, agree
        boolean[] direct = inRequest(() -> {
            pipeline.doBlocks("", new Visitor(b.site(), b.id().value()));
            return new boolean[] {chains.passwordRequired(b), chains.passwordRequired(c)};
        });
        assertThat(direct).containsExactly(false, true);

        // a REST render has no cookie: both forms
        String rest = inRequest(() -> pipeline.doBlocks("<!-- wp:it/list /-->", new Rest(b.site())));
        assertThat(rest)
                .isEqualTo("<ul><li data-required=\"true\">" + forms[0] + "<em>" + PROTECTED + "</em></li>"
                        + "<li data-required=\"true\">" + forms[1] + "<em>" + PROTECTED + "</em></li></ul>");
    }

    /** {@code the_excerpt} of a protected post whose password the visitor has not given. */
    private static final String PROTECTED = "<p>There is no excerpt because this is a protected post.</p>\n";

    /**
     * {@code the_content} of a protected post whose password the visitor has not given, with a classic theme: the
     * form through the content chain, whose {@code wpautop} leaves a stray {@code </p>} after the hidden field. Call it
     * inside a request (the addresses are the current site's).
     */
    private String form(PostSnapshot post) {
        long id = post.id().value();
        return "<form action=\"" + links.siteUrl() + "/wp-login.php?action=postpass\" class=\"post-password-form\""
                + " method=\"post\"><input type=\"hidden\" name=\"redirect_to\" value=\"" + links.post(post)
                + "\" /></p>\n<p>This content is password-protected. To view it, please enter the password below.</p>\n"
                + "<p><label for=\"pwbox-" + id + "\">Password: <input name=\"post_password\" id=\"pwbox-" + id
                + "\" type=\"password\" spellcheck=\"false\" required size=\"20\" /></label> <input type=\"submit\""
                + " name=\"Submit\" value=\"Enter\" /></p>\n</form>\n";
    }

    @Test
    void contentOfALoopItemSeesItsOwnPost() throws Exception {
        PostSnapshot d = create(post("D", "%ID%/%CUR%"));
        PostSnapshot e = create(post("E", "%ID%/%CUR%"));
        listed.ids = List.of(d.id().value(), e.id().value());
        String[] out = inRequest(() -> {
            String list = pipeline.doBlocks("<!-- wp:it/list /-->", new Rest(d.site()));
            // after the loop the scope is out of it, with no current post
            return new String[] {
                list, Boolean.toString(scope.inTheLoop()), scope.currentPost().isPresent() ? "post" : "none"
            };
        });
        long di = d.id().value();
        long ei = e.id().value();
        assertThat(out[0])
                .startsWith("<ul><li data-required=\"false\"><p>" + di + "/" + di + "</p>\n<em>")
                .contains("</li><li data-required=\"false\"><p>" + ei + "/" + ei + "</p>\n<em>");
        assertThat(out[1]).isEqualTo("false");
        assertThat(out[2]).isEqualTo("none");
    }

    /** Classic text with quotes, a smiley, an empty gallery and an image of another host. */
    private static final String CLASSIC = "First \"classic\" line :) it's\nsecond line\n\nNew para [gallery] tail\n"
            + "<img src=\"http://elsewhere.test/a.png\" width=\"10\" height=\"10\" alt=\"\">";

    @Test
    void blockContentFiltersRunsTheSevenSteps() throws Exception {
        PostSnapshot prev = create(post("Earlier post", paragraph("Earlier.")));
        // the global post is set but the request is not in a loop: the image is lazy
        String outside = inRequest(() -> scope.withPost(
                Optional.of(prev.renderPost()), () -> chains.blockContentFilters(CLASSIC, "latest-posts")));
        assertThat(outside)
                .isEqualTo("First &#8220;classic&#8221; line 🙂 it&#8217;s\nsecond line\n\nNew para  tail\n"
                        + "<img loading=\"lazy\" decoding=\"async\" src=\"http://elsewhere.test/a.png\" width=\"10\""
                        + " height=\"10\" alt=\"\">");
        // in the main loop: no lazy loading
        String inLoop = inRequest(() -> {
            pipeline.doBlocks("", new MainLoop(prev.site()));
            return renders.withLoopPost(prev.renderPost(), () -> chains.blockContentFilters(CLASSIC, "latest-posts"));
        });
        assertThat(inLoop)
                .isEqualTo("First &#8220;classic&#8221; line 🙂 it&#8217;s\nsecond line\n\nNew para  tail\n"
                        + "<img decoding=\"async\" src=\"http://elsewhere.test/a.png\" width=\"10\" height=\"10\""
                        + " alt=\"\">");
        // block content: rendered blocks, no wpautop
        String blocks = inRequest(() -> chains.blockContentFilters(
                paragraph("Block \"para\" :)") + "\n\n" + paragraph("Second"), "latest-posts"));
        assertThat(blocks)
                .isEqualTo("\n<p class=\"wp-block-paragraph\">Block &#8220;para&#8221; 🙂</p>\n\n\n\n"
                        + "<p class=\"wp-block-paragraph\">Second</p>\n");
    }

    @Test
    void aPostRenderingItselfThroughTheBlockContentFiltersShowsOnce() throws Exception {
        PostSnapshot rec = create(post("Rec", "<!-- wp:it/full /-->"));
        listed.ids = List.of(rec.id().value());
        String out = inRequest(() -> pipeline.doBlocks("<!-- wp:it/full /-->", new Rest(rec.site())));
        assertThat(out).isEqualTo("<li>Rec<div><li>Rec<div></div></li></div></li>");
    }

    @Test
    void theSeenIdIsHeldAroundDoBlocksOnly() throws Exception {
        PostSnapshot any = create(post("Any", "x"));
        String out = inRequest(() -> pipeline.doBlocks("<!-- wp:it/part /-->", new Rest(any.site())));
        // the shortcode phase renders the part again; the part nested in its own blocks halts
        assertThat(out).isEqualTo("<div>YX<div>halted</div></div>");
        // released afterwards: the request renders the part again
        String twice =
                inRequest(() -> pipeline.doBlocks("<!-- wp:it/part /--><!-- wp:it/part /-->", new Rest(any.site())));
        assertThat(twice).isEqualTo("<div>YX<div>halted</div></div><div>YX<div>halted</div></div>");
    }

    /**
     * {@code get_the_excerpt} with the overrides post-excerpt and latest-posts set: values of a php run of WordPress
     * 7.1.3 (classic theme) on a 500-word post, a manual excerpt and a protected post without its cookie.
     */
    @Test
    void getTheExcerptWithTheBlocksOverrides() throws Exception {
        PostSnapshot longPost = create(post("Long", paragraph(words(500))).excerpt(""));
        PostSnapshot manual = create(post("Manual", paragraph("Body."))
                .excerpt("Hand <b>written</b> excerpt with quite a few words in it to trim"));
        PostSnapshot locked = create(post("Post C", paragraph("Words of C.")).password("sea"));
        RenderChains.ExcerptOverrides none = RenderChains.ExcerptOverrides.NONE;
        RenderChains.ExcerptOverrides postExcerptOwnMore =
                new RenderChains.ExcerptOverrides(OptionalInt.of(101), Optional.of(""));
        RenderChains.ExcerptOverrides postExcerpt =
                new RenderChains.ExcerptOverrides(OptionalInt.of(101), Optional.empty());
        RenderChains.ExcerptOverrides latest = new RenderChains.ExcerptOverrides(OptionalInt.of(5), Optional.empty());
        String[] out = inRequest(() -> new String[] {
            chains.getExcerpt(longPost, none),
            chains.getExcerpt(longPost, postExcerptOwnMore),
            chains.getExcerpt(longPost, postExcerpt),
            chains.getExcerpt(longPost, latest),
            chains.getExcerpt(manual, latest),
            chains.getExcerpt(locked, latest),
            // the override ends with the call
            chains.getExcerpt(longPost, none)
        });
        assertThat(out)
                .containsExactly(
                        words(55) + " [&hellip;]",
                        words(101),
                        words(101) + " [&hellip;]",
                        words(5) + " [&hellip;]",
                        "Hand <b>written</b> excerpt with quite a few words in it to trim",
                        "There is no excerpt because this is a protected post.",
                        words(55) + " [&hellip;]");
    }

    /** {@code count} times {@code word}, separated by spaces. */
    private static String words(int count) {
        return String.join(" ", Collections.nCopies(count, "word"));
    }

    @Test
    void anUpdateInTheRequestIsSeenByTheNextRead() throws Exception {
        PostSnapshot a = create(post("Before", paragraph("x")));
        String[] titles = inRequest(() -> {
            String before = scope.post(a.id()).orElseThrow().title();
            system.call(() ->
                    posts.update(a.id(), PostChanges.builder().title("After").build()));
            return new String[] {before, scope.post(a.id()).orElseThrow().title()};
        });
        assertThat(titles).containsExactly("Before", "After");
    }

    @Test
    void aDraftReadAsTheSystemIsNotServedToTheVisitor() throws Exception {
        PostSnapshot draft = create(post("Draft", paragraph("x")).status("draft"));
        boolean[] found = inRequest(() -> new boolean[] {
            system.call(() -> scope.post(draft.id()).isPresent()),
            scope.post(draft.id()).isPresent()
        });
        assertThat(found).containsExactly(true, false);
    }

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    private static <T> T inRequest(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(work.call());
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
