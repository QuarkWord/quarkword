package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;

/**
 * The file block's preview markup and the video block without an attachment, each render a request of its own. The
 * values are WordPress 7.1.3's for the same markup with {@code do_blocks}, each in a fresh process.
 */
class FileVideoTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(FileVideoTest.class, CoreRenders.class);

    static final String PDF = "http://example.org/wp-content/uploads/2026/01/doc.pdf";

    static final String MODULE = "@wordpress/block-library/file/view";

    /** No attachment has this id in any test database. */
    static final long NO_SUCH_ID = 1_999_999_999L;

    @Inject
    BlockRendering rendering;

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    /** A file block with {@code attributes} (JSON) around {@code inner}, in the block's saved wrapper. */
    static String file(String attributes, String inner) {
        return "<!-- wp:file " + attributes + " --><div class=\"wp-block-file\">" + inner + "</div><!-- /wp:file -->";
    }

    /** A video block with {@code attributes} (JSON) around {@code tag}, in the block's saved figure. */
    static String video(String attributes, String tag) {
        return "<!-- wp:video " + attributes + " --><figure class=\"wp-block-video\">" + tag
                + "</figure><!-- /wp:video -->";
    }

    @Test
    void filePreviewAddsTheDirectives() {
        Rendered preview = render(file(
                "{\"id\":9,\"href\":\"" + PDF + "\",\"displayPreview\":true}",
                "<object data=\"" + PDF + "\" type=\"application/pdf\" style=\"width:100%;height:600px\""
                        + " aria-label=\"doc\"></object><a id=\"wp-block-file--media-1\" href=\"" + PDF
                        + "\">doc</a>"));
        assertThat(preview.html())
                .isEqualTo("<div data-wp-interactive=\"core/file\" class=\"wp-block-file\"><object"
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden data=\"" + PDF
                        + "\" type=\"application/pdf\" style=\"width:100%;height:600px\" aria-label=\"Embed of doc.\">"
                        + "</object><a id=\"wp-block-file--media-1\" href=\"" + PDF + "\">doc</a></div>");
        assertThat(preview.styles()).containsExactly("wp-block-file");
        assertThat(preview.scriptModules()).containsExactly(MODULE);

        String open = "<div data-wp-interactive=\"core/file\" class=\"wp-block-file\">";
        // the label "PDF embed" stays
        assertThat(render(file(
                                "{\"displayPreview\":true}",
                                "<object class=\"wp-block-file__embed\" data=\"" + PDF
                                        + "\" type=\"application/pdf\" aria-label=\"PDF embed\"></object>"))
                        .html())
                .isEqualTo(open + "<object data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden"
                        + " class=\"wp-block-file__embed\" data=\"" + PDF + "\" type=\"application/pdf\""
                        + " aria-label=\"PDF embed\"></object></div>");
        // no label gives "PDF embed", written before the other new attributes
        String noLabel = open + "<object aria-label=\"PDF embed\" data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden"
                + " data=\"" + PDF + "\"></object></div>";
        assertThat(render(file("{\"displayPreview\":true}", "<object data=\"" + PDF + "\"></object>"))
                        .html())
                .isEqualTo(noLabel);
        // a hostile label is escaped once
        assertThat(render(file(
                                "{\"displayPreview\":true}",
                                "<object data=\"" + PDF + "\" aria-label=\"&quot;&gt;&lt;script&gt;\"></object>"))
                        .html())
                .isEqualTo(open + "<object data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden data=\"" + PDF
                        + "\" aria-label=\"Embed of &quot;&gt;&lt;script&gt;.\"></object></div>");
        // the saved "1", "true" and "false" pass the boolean schema and are truthy, as is 1
        for (String value : List.of("\"1\"", "\"true\"", "\"false\"", "1")) {
            Rendered truthy =
                    render(file("{\"displayPreview\":" + value + "}", "<object data=\"" + PDF + "\"></object>"));
            assertThat(truthy.html()).as(value).isEqualTo(noLabel);
            assertThat(truthy.scriptModules()).as(value).containsExactly(MODULE);
        }
    }

    @Test
    void labelsWithoutAValueOrEmptyAsPhpReadsThem() {
        String open = "<div data-wp-interactive=\"core/file\" class=\"wp-block-file\">";
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put(
                "<object aria-label data=\"" + PDF + "\"></object>",
                "<object"
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden aria-label=\"PDF embed\" data=\"" + PDF
                        + "\"></object>");
        labels.put(
                "<object aria-label=\"0\" data=\"" + PDF + "\"></object>",
                "<object"
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden aria-label=\"PDF embed\" data=\"" + PDF
                        + "\"></object>");
        labels.put(
                "<object aria-label=\"\" data=\"" + PDF + "\"></object>",
                "<object"
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden aria-label=\"PDF embed\" data=\"" + PDF
                        + "\"></object>");
        labels.put(
                "<object aria-label=\"a &amp; b\" data=\"" + PDF + "\"></object>",
                "<object"
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden aria-label=\"Embed of a &amp; b.\" data=\""
                        + PDF + "\"></object>");
        labels.put(
                "<object aria-label=\" \" data=\"" + PDF + "\"></object>",
                "<object"
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden aria-label=\"Embed of  .\" data=\""
                        + PDF
                        + "\"></object>");
        labels.put(
                "<object aria-label=\"pdf embed\"></object>",
                "<object"
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden aria-label=\"Embed of pdf embed.\"></object>");
        // only the first object changes
        labels.put(
                "<object aria-label=\"a\"></object><object aria-label=\"b\"></object>",
                "<object"
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden aria-label=\"Embed of a.\"></object>"
                        + "<object aria-label=\"b\"></object>");
        // tag and attribute names in any case: the label is rewritten where it was, named as WordPress names it
        labels.put(
                "<OBJECT ARIA-LABEL=\"Doc\"></OBJECT>",
                "<OBJECT"
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden aria-label=\"Embed of Doc.\"></OBJECT>");
        labels.forEach((inner, expected) -> assertThat(
                        render(file("{\"displayPreview\":true}", inner)).html())
                .as(inner)
                .isEqualTo(open + expected + "</div>"));
        // saved directives are replaced where they are
        assertThat(render("<!-- wp:file {\"displayPreview\":true} --><div data-wp-interactive=\"other\""
                                + " class=\"wp-block-file\"><object hidden=\"no\" data-wp-bind--hidden=\"x\"></object>"
                                + "</div><!-- /wp:file -->")
                        .html())
                .isEqualTo(open + "<object aria-label=\"PDF embed\" hidden"
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\"></object></div>");
        // a comment before the first tag stays
        assertThat(render("<!-- wp:file {\"displayPreview\":true} --><!-- c --><div class=\"wp-block-file\">"
                                + "<object></object></div><!-- /wp:file -->")
                        .html())
                .isEqualTo("<!-- c -->" + open + "<object aria-label=\"PDF embed\""
                        + " data-wp-bind--hidden=\"!state.hasPdfPreview\" hidden></object></div>");
    }

    @Test
    void withoutAnObjectTheSavedContentComesBackAndTheModuleStaysQueued() {
        Map<String, String> unchanged = new LinkedHashMap<>();
        unchanged.put("no object", file("{\"displayPreview\":true}", "<a href=\"" + PDF + "\">doc</a>"));
        unchanged.put(
                "the object is the first tag",
                "<!-- wp:file {\"displayPreview\":true} --><object data=\"x\"></object><!-- /wp:file -->");
        unchanged.put("text only", "<!-- wp:file {\"displayPreview\":true} -->just text<!-- /wp:file -->");
        unchanged.forEach((label, markup) -> {
            Rendered rendered = render(markup);
            String saved = markup.substring(markup.indexOf("-->") + 3, markup.lastIndexOf("<!--"));
            assertThat(rendered.html()).as(label).isEqualTo(saved);
            assertThat(rendered.styles()).as(label).containsExactly("wp-block-file");
            assertThat(rendered.scriptModules()).as(label).containsExactly(MODULE);
        });
        // an empty render dequeues what the block queued, as WordPress does for empty output
        Rendered empty = render("<!-- wp:file {\"displayPreview\":true} /-->");
        assertThat(empty.html()).isEmpty();
        assertThat(empty.styles()).isEmpty();
        assertThat(empty.scriptModules()).isEmpty();
    }

    @Test
    void fileWithoutPreviewIsUnchanged() {
        String saved = "<div class=\"wp-block-file\"><a id=\"wp-block-file--media-1\" href=\"" + PDF + "\">doc</a><a"
                + " href=\"" + PDF + "\" class=\"wp-block-file__button wp-element-button\" download"
                + " aria-describedby=\"wp-block-file--media-1\">Download</a></div>";
        Rendered plain = render("<!-- wp:file {\"id\":9,\"href\":\"" + PDF + "\"} -->" + saved + "<!-- /wp:file -->");
        assertThat(plain.html()).isEqualTo(saved);
        assertThat(plain.styles()).containsExactly("wp-block-file");
        assertThat(plain.scriptModules()).isEmpty();
        // falsy values, and values the boolean schema rejects (the default false then applies)
        for (String value : List.of("false", "0", "\"0\"", "\"yes\"", "[1]", "null")) {
            Rendered rendered = render(file("{\"displayPreview\":" + value + "}", "<object></object>"));
            assertThat(rendered.html()).as(value).isEqualTo("<div class=\"wp-block-file\"><object></object></div>");
            assertThat(rendered.scriptModules()).as(value).isEmpty();
        }
    }

    @Test
    void videoWithoutAnAttachmentIsUnchanged() {
        String tag = "<video controls src=\"http://example.org/v.mp4\"></video>";
        for (String attributes : List.of(
                "{\"id\":\"11\"}",
                "{\"id\":" + NO_SUCH_ID + "}",
                "{\"id\":0}",
                "{\"id\":-11}",
                "{\"id\":true}",
                "{\"id\":1.1e1}",
                "{}")) {
            Rendered rendered = render(video(attributes, tag));
            assertThat(rendered.html())
                    .as(attributes)
                    .isEqualTo("<figure class=\"wp-block-video\">" + tag + "</figure>");
            assertThat(rendered.styles()).as(attributes).containsExactly("wp-block-video");
        }
        assertThat(render("<!-- wp:video {\"id\":11.0} --><figure class=\"wp-block-video\"><video src=\"x\"></video>"
                                + "</figure><!-- /wp:video -->")
                        .html())
                .isEqualTo("<figure class=\"wp-block-video\"><video src=\"x\"></video></figure>");
        assertThat(render("<!-- wp:video {\"id\":11} /-->").html()).isEmpty();
    }
}
