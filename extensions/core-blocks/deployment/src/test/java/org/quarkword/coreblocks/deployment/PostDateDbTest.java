package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.RunAs;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;

/**
 * {@code core/post-date} and its {@code core/post-data} binding on both databases, on a site in {@code Europe/Paris},
 * with the values WordPress 7.1.3 gives for the same posts (ids and links are this test's own).
 */
class PostDateDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostDateDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            PinnedClock.class,
            FootnotesDbTest.LoopType.class,
            FootnotesDbTest.Loop.class,
            FootnotesDbTest.LoopRenderer.class);

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    /** The main post's date: 2026-03-04 05:06:07 in Paris. */
    static final Instant MAIN_DATE = Instant.parse("2026-03-04T04:06:07Z");

    static final String MAIN_TIME = "<time datetime=\"2026-03-04T05:06:07+01:00\">March 4, 2026</time>";

    static final String MAIN = "<div class=\"wp-block-post-date\">" + MAIN_TIME + "</div>";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    RunAs runAs;

    @Inject
    PinnedClock clock;

    @Inject
    Options options;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    FootnotesDbTest.Loop loop;

    @BeforeEach
    void paris() throws Exception {
        option("timezone_string", TextNode.valueOf("Europe/Paris"));
    }

    @AfterEach
    void cleanUp() throws Exception {
        loop.items = List.of();
        fixtures.cleanUp();
        option("timezone_string", TextNode.valueOf(""));
        option("gmt_offset", TextNode.valueOf("0"));
        option("date_format", TextNode.valueOf("F j, Y"));
        clock.set(PinnedClock.START);
    }

    /** A published post dated {@code date}, saved (and so modified) at {@code saved}. */
    private PostSnapshot post(String title, Instant date, Instant saved) throws Exception {
        clock.set(saved);
        return fixtures.create(PostFixtures.post(title, "<p>Body.</p>").dateGmt(date));
    }

    /** The main post: dated {@link #MAIN_DATE} and never modified since. */
    private PostSnapshot main() throws Exception {
        return post("Main", MAIN_DATE, MAIN_DATE);
    }

    /** A post dated 2026-01-01 08:00 and modified 2026-02-02 09:30, both in Paris. */
    private PostSnapshot edited() throws Exception {
        Instant date = Instant.parse("2026-01-01T07:00:00Z");
        PostSnapshot post = post("Edited", date, date);
        // an update saved at the pinned time is the modification
        clock.set(Instant.parse("2026-02-02T08:30:00Z"));
        return fixtures.update(post, "<p>Body, edited.</p>");
    }

    @Test
    void legacyBranchDefaults() throws Exception {
        assertThat(on(main(), "<!-- wp:post-date /-->")).isEqualTo(MAIN);
    }

    @Test
    void formatEscapesAndLink() throws Exception {
        PostSnapshot main = main();
        assertThat(on(
                        main,
                        "<!-- wp:post-date {\"format\":\"D, d M Y H:i:s \\\\<\\\\b\\\\> T e\",\"isLink\":true} /-->"))
                .isEqualTo("<div class=\"wp-block-post-date\"><a href=\"" + permalink(main) + "\"><time datetime=\""
                        + "2026-03-04T05:06:07+01:00\">Wed, 04 Mar 2026 05:06:07 &lt;b&gt; CET Europe/Paris</time></a>"
                        + "</div>");
    }

    @Test
    void modifiedLaterAndNotLater() throws Exception {
        assertThat(on(edited(), "<!-- wp:post-date {\"displayType\":\"modified\"} /-->"))
                .isEqualTo("<div class=\"wp-block-post-date__modified-date wp-block-post-date\"><time datetime=\""
                        + "2026-02-02T09:30:00+01:00\">February 2, 2026</time></div>");
        assertThat(on(main(), "<!-- wp:post-date {\"displayType\":\"modified\"} /-->"))
                .isEmpty();
        // only the exact name asks for the modification date
        assertThat(on(edited(), "<!-- wp:post-date {\"displayType\":\"Modified\"} /-->"))
                .isEqualTo("<div class=\"wp-block-post-date\"><time datetime=\"2026-01-01T08:00:00+01:00\">January 1,"
                        + " 2026</time></div>");
    }

    @Test
    void bindingDateAndModifiedHaveNoClass() throws Exception {
        PostSnapshot main = main();
        PostSnapshot edited = edited();
        assertThat(on(main, binding("{\"field\":\"date\"}", ""))).isEqualTo(MAIN);
        assertThat(on(edited, binding("{\"field\":\"modified\"}", "")))
                .isEqualTo("<div class=\"wp-block-post-date\"><time datetime=\"2026-02-02T09:30:00+01:00\">February 2,"
                        + " 2026</time></div>");
        // the source's "" for a never-modified post replaces a literal date too
        assertThat(on(main, binding("{\"field\":\"modified\"}", "\"datetime\":\"2020-01-01T00:00:00Z\",")))
                .isEmpty();
        // empty arguments are set, so the block does not read the source itself, and the source has no value
        assertThat(on(main, binding("{}", ""))).isEmpty();
        assertThat(on(main, binding("{}", "\"datetime\":\"2020-01-01T00:00:00Z\",")))
                .isEqualTo("<div class=\"wp-block-post-date\"><time datetime=\"2020-01-01T00:00:00Z\">January 1,"
                        + " 2020</time></div>");
        // the legacy key when the field is empty as PHP reads it; an unknown field, a list or text arguments: none
        assertThat(on(edited, binding("{\"key\":\"modified\"}", ""))).contains("2026-02-02T09:30:00+01:00");
        assertThat(on(edited, binding("{\"field\":\"0\",\"key\":\"modified\"}", "")))
                .contains("2026-02-02T09:30:00+01:00");
        assertThat(on(edited, binding("{\"field\":\"date\",\"key\":\"modified\"}", "")))
                .contains("2026-01-01T08:00:00+01:00");
        for (String args : new String[] {"{\"field\":\"Date\"}", "{\"field\":[\"date\"]}", "\"field\"", "[\"date\"]"}) {
            assertThat(on(main, binding(args, ""))).as("args %s", args).isEmpty();
        }
        // the link is a date PHP cannot read: no text
        assertThat(on(main, binding("{\"field\":\"link\"}", "")))
                .isEqualTo(
                        "<div class=\"wp-block-post-date\"><time datetime=\"" + permalink(main) + "\"></time></div>");
        // a binding without a source or without arguments leaves the block's own reading
        assertThat(on(
                        main,
                        "<!-- wp:post-date {\"metadata\":{\"bindings\":{\"datetime\":{\"args\":{\"field\":"
                                + "\"modified\"}}}}} /-->"))
                .isEqualTo(MAIN);
        assertThat(on(main, "<!-- wp:post-date {\"metadata\":{\"bindings\":{\"datetime\":\"x\"}}} /-->"))
                .isEqualTo(MAIN);
    }

    @Test
    void bindingOfAnotherSourceIsNotApplied() throws Exception {
        PostSnapshot main = main();
        assertThat(on(
                        main,
                        "<!-- wp:post-date {\"metadata\":{\"bindings\":{\"datetime\":{\"source\":\"core/post-meta\","
                                + "\"args\":{\"key\":\"x\"}}}}} /-->"))
                .isEmpty();
        assertThat(on(
                        main,
                        "<!-- wp:post-date {\"datetime\":\"2020-01-01T00:00:00Z\",\"metadata\":{\"bindings\":"
                                + "{\"datetime\":{\"source\":5,\"args\":{\"field\":\"date\"}}}}} /-->"))
                .contains("January 1, 2020");
    }

    @Test
    void protectedPrivateAndDraft() throws Exception {
        UserProfile author = fixtures.user("Pat Author", Optional.of("pat@example.test"));
        fixtures.member(PostFixtures.MAIN, author.id(), "author");
        clock.set(Instant.parse("2026-03-06T09:00:00Z"));
        PostSnapshot locked = fixtures.create(
                PostFixtures.post("Locked", "<p>Hidden.</p>").password("secret").dateGmt(MAIN_DATE));
        PostSnapshot mine = fixtures.create(PostFixtures.post("Mine", "<p>Private.</p>")
                .status("private")
                .author(author.id())
                .dateGmt(Instant.parse("2026-03-06T09:00:00Z")));
        clock.set(Instant.parse("2026-12-08T01:35:49Z"));
        PostSnapshot draft = fixtures.create(
                PostFixtures.post("Draft", "<p>Draft.</p>").status("draft").author(author.id()));

        // no password cookie: the source has no value, and a literal date stays
        assertThat(on(locked, "<!-- wp:post-date /-->")).isEmpty();
        assertThat(on(locked, "<!-- wp:post-date {\"datetime\":\"2020-01-01T00:00:00Z\"} /-->"))
                .contains("January 1, 2020");
        // a private post: nothing for a visitor (named by a loop item on a page the visitor reads), its date for its
        // author
        PostSnapshot host = main();
        loop.items = List.of(
                JSON.objectNode().put("postId", mine.id().value()),
                JSON.objectNode().put("postId", draft.id().value()));
        assertThat(inLoop(host, "<!-- wp:post-date /-->")).isEqualTo("<li></li><li></li>");
        assertThat(as(author.id(), mine, "<!-- wp:post-date /-->"))
                .isEqualTo("<div class=\"wp-block-post-date\"><time datetime=\"2026-03-06T10:00:00+01:00\">March 6,"
                        + " 2026</time></div>");
        // a draft's date floats: its author sees the time it was saved, in Paris
        assertThat(as(author.id(), draft, "<!-- wp:post-date /-->"))
                .isEqualTo("<div class=\"wp-block-post-date\"><time datetime=\"2026-12-08T02:35:49+01:00\">December"
                        + " 8, 2026</time></div>");
    }

    @Test
    void offsetSiteAndDateFormatOption() throws Exception {
        option("timezone_string", TextNode.valueOf(""));
        option("gmt_offset", TextNode.valueOf("5.5"));
        // written while the site is at +05:30, so its local date is 05:06:07 there
        PostSnapshot offset =
                post("Offset", Instant.parse("2026-03-03T23:36:07Z"), Instant.parse("2026-03-03T23:36:07Z"));
        assertThat(on(offset, "<!-- wp:post-date {\"format\":\"c | Y-m-d H:i T\"} /-->"))
                .isEqualTo("<div class=\"wp-block-post-date\"><time datetime=\"2026-03-04T05:06:07+05:30\">"
                        + "2026-03-04T05:06:07+05:30 | 2026-03-04 05:06 GMT+0530</time></div>");

        option("timezone_string", TextNode.valueOf("Europe/Paris"));
        option("date_format", TextNode.valueOf("d/m/Y \\a\\t g:i a"));
        assertThat(on(main(), "<!-- wp:post-date /-->"))
                .isEqualTo("<div class=\"wp-block-post-date\"><time datetime=\"2026-03-04T05:06:07+01:00\">04/03/2026"
                        + " at 5:06 am</time></div>");
    }

    @Test
    void legacyAlignAndLinkColour() throws Exception {
        PostSnapshot main = main();
        assertThat(on(
                        main,
                        "<!-- wp:post-date {\"textAlign\":\"right\",\"style\":{\"elements\":{\"link\":{\"color\":"
                                + "{\"text\":\"red\"}}}}} /-->"))
                .isEqualTo("<div class=\"has-text-align-right has-link-color wp-elements-1 wp-block-post-date\">"
                        + MAIN_TIME + "</div>");
        // the modified-date class comes first
        assertThat(on(
                        edited(),
                        "<!-- wp:post-date {\"displayType\":\"modified\",\"textAlign\":\"right\",\"style\":{\"elements\":"
                                + "{\"link\":{\"color\":{\"text\":\"red\"}}}}} /-->"))
                .startsWith("<div class=\"wp-block-post-date__modified-date has-text-align-right has-link-color"
                        + " wp-elements-1 wp-block-post-date\">");
    }

    @Test
    void contextIdsAndTheLink() throws Exception {
        PostSnapshot main = main();
        String time = "<time datetime=\"2020-01-01T00:00:00Z\">January 1, 2020</time>";
        // an id as digit text names the post
        loop.items =
                List.of(JSON.objectNode().put("postId", Long.toString(main.id().value())));
        assertThat(inLoop(main, "<!-- wp:post-date {\"isLink\":true} /-->"))
                .isEqualTo("<li><div class=\"wp-block-post-date\"><a href=\"" + permalink(main) + "\">" + MAIN_TIME
                        + "</a></div></li>");
        // a junk or unknown id names no post: no date of its own, and an empty link around a literal date, as
        // WordPress's false permalink gives
        loop.items = List.of(
                JSON.objectNode().put("postId", "abc"),
                JSON.objectNode().put("postId", -5),
                JSON.objectNode().put("postId", 999999999L));
        assertThat(inLoop(main, "<!-- wp:post-date {\"isLink\":true} /-->")).isEqualTo("<li></li>".repeat(3));
        assertThat(inLoop(main, "<!-- wp:post-date {\"datetime\":\"2020-01-01T00:00:00Z\",\"isLink\":true} /-->"))
                .isEqualTo(
                        ("<li><div class=\"wp-block-post-date\"><a href=\"\">" + time + "</a></div></li>").repeat(3));
        // another author's private post and a draft, which WordPress links to: an empty link here
        UserProfile other = fixtures.user("Otto Other", Optional.of("otto@example.test"));
        fixtures.member(PostFixtures.MAIN, other.id(), "author");
        PostSnapshot hidden = fixtures.create(
                PostFixtures.post("Hidden", "<p>Hidden.</p>").status("private").author(other.id()));
        PostSnapshot draft =
                fixtures.create(PostFixtures.post("Draft", "<p>Draft.</p>").status("draft"));
        loop.items = List.of(
                JSON.objectNode().put("postId", hidden.id().value()),
                JSON.objectNode().put("postId", draft.id().value()));
        assertThat(inLoop(main, "<!-- wp:post-date {\"datetime\":\"2020-01-01T00:00:00Z\",\"isLink\":true} /-->"))
                .isEqualTo(
                        ("<li><div class=\"wp-block-post-date\"><a href=\"\">" + time + "</a></div></li>").repeat(2));
        assertThat(inLoop(main, "<!-- wp:post-date {\"isLink\":true} /-->")).isEqualTo("<li></li>".repeat(2));
        // the link: ids that are not a positive integer name no post here, the global post included. WordPress links a
        // literal date to the global post for 0, "0", "" and false, and reads " 7", 7.0 and "7.0" as post 7; QuarkWord
        // writes an empty link (D37). The date comes from the post data source, which reads " 7", 7.0 and "7.0" as
        // post 7, as WordPress's does
        long id = main.id().value();
        loop.items = List.of(
                JSON.objectNode().put("postId", 0),
                JSON.objectNode().put("postId", "0"),
                JSON.objectNode().put("postId", ""),
                JSON.objectNode().put("postId", false),
                JSON.objectNode().put("postId", " " + id),
                JSON.objectNode().put("postId", (double) id),
                JSON.objectNode().put("postId", id + ".0"));
        assertThat(inLoop(main, "<!-- wp:post-date {\"isLink\":true} /-->"))
                .isEqualTo("<li></li>".repeat(4)
                        + ("<li><div class=\"wp-block-post-date\"><a href=\"\">" + MAIN_TIME + "</a></div></li>")
                                .repeat(3));
        assertThat(inLoop(main, "<!-- wp:post-date {\"datetime\":\"2020-01-01T00:00:00Z\",\"isLink\":true} /-->"))
                .isEqualTo(
                        ("<li><div class=\"wp-block-post-date\"><a href=\"\">" + time + "</a></div></li>").repeat(7));
    }

    @Test
    void localYearBeyondTheFourDigitsHasNoDate() throws Exception {
        // 9999-12-31 20:00 GMT is year 10000 on a +14:00 site, which PHP's date reading refuses: no date, no failure
        option("timezone_string", TextNode.valueOf(""));
        option("gmt_offset", TextNode.valueOf("14"));
        Instant last = Instant.parse("9999-12-31T20:00:00Z");
        PostSnapshot post = post("Last", last, last);
        assertThat(on(post, "<!-- wp:post-date /-->")).isEmpty();
        assertThat(on(post, "<!-- wp:post-date {\"displayType\":\"modified\"} /-->"))
                .isEmpty();
        assertThat(on(post, binding("{\"field\":\"modified\"}", ""))).isEmpty();
    }

    /** A post date bound to {@code core/post-data} with the arguments {@code args} (JSON), after {@code before}. */
    private static String binding(String args, String before) {
        return "<!-- wp:post-date {" + before + "\"metadata\":{\"bindings\":{\"datetime\":{\"source\":"
                + "\"core/post-data\",\"args\":" + args + "}}}} /-->";
    }

    private void option(String name, JsonNode value) throws Exception {
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, value)));
    }

    /** {@code markup} on {@code post}'s own page, for a visitor, with {@code post} as the context's {@code postId}. */
    private String on(PostSnapshot post, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(post));
                    return scope.withPost(
                            Optional.of(post.renderPost()),
                            () -> render(markup, post.id().value()));
                })
                .html();
    }

    /** {@link #on} for the signed-in {@code user}. */
    private String as(UserId user, PostSnapshot post, String markup) {
        return CoreRenders.inRequest(scope -> {
                    try {
                        return runAs.call(user, () -> {
                            queries.set(TestMainQueries.singular(post));
                            return scope.withPost(
                                    Optional.of(post.renderPost()),
                                    () -> render(markup, post.id().value()));
                        });
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                })
                .html();
    }

    /** {@code markup} inside the test loop over {@link FootnotesDbTest.Loop#items}, on {@code post}'s own page. */
    private String inLoop(PostSnapshot post, String markup) {
        return on(post, "<!-- wp:qw-test/notes-loop -->" + markup + "<!-- /wp:qw-test/notes-loop -->");
    }

    private String render(String markup, long postId) {
        StringBuilder out = new StringBuilder();
        for (Block block : WpBlocks.parse(markup)) {
            out.append(rendering.render(block, OptionalLong.of(postId)));
        }
        return out.toString();
    }

    private String permalink(PostSnapshot post) {
        return CoreRenders.inRequest(scope -> links.post(post)).html();
    }
}
