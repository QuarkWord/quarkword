package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The inline note marker items of the block-supports reader (BT59, BT-G175–BT-G208, recorded on Twenty Twenty-Five
 * by the E3 pre-flight harness) as parity cases: the direct calls of {@code wp_strip_inline_note_markers} through
 * {@code supports_call}, the {@code do_blocks} renders through {@code supports_render}, and the many-marker inputs
 * built here rather than stored (up to 60 KB each). WordPress's output above about a thousand removals in one call is
 * its own defect (README D17): those cases carry no recording and are skipped by {@code render-parity-skip.txt}; the
 * exact neighbours (1,001 siblings, 1,001 nested, one block of 1,001 notes, 1,001 blocks of one note) are pinned.
 */
final class NoteMarkerCases {

    static final String THEME = "twentytwentyfive";
    static final String MARKER = "<mark class=\"wp-note\">a</mark>";

    private NoteMarkerCases() {}

    static List<RecordedRenderCase> load() {
        List<RecordedRenderCase> cases = new ArrayList<>();
        // BT-G175–BT-G199: direct calls
        call(cases, 175, "<p>a <mark class=\"wp-note\" data-id=\"7\">b</mark> c</p>", "<p>a b c</p>");
        call(
                cases,
                176,
                "<p><mark data-id=\"1\" id=\"m\" class=\"x wp-note y\" style=\"color:red\">b</mark></p>",
                "<p>b</p>");
        same(
                cases,
                177,
                "<p><mark class=\"wp-note-foo\">a</mark> <mark class=\"wp-notes\">b</mark> <mark class=\"awp-note\">c</mark></p>");
        same(cases, 178, "<p>a <mark class=\"WP-NOTE\" data-id=\"1\">b</mark> c <mark>d</mark></p>");
        same(cases, 179, "<p class=\"wp-note\"><mark class=\"WP-NOTE\">b</mark> <mark class=\"Wp-Note\">c</mark></p>");
        call(cases, 180, "<p><MARK CLASS=\"wp-note\">b</MARK> <Mark class=\"wp-note\">c</mArK></p>", "<p>b c</p>");
        call(
                cases,
                181,
                "<p><mark class='wp-note'>a</mark> <mark class=wp-note>b</mark> <mark class=wp-note data-id=1>c</mark></p>",
                "<p>a b c</p>");
        call(cases, 182, "<p><mark class=\"wp&#45;note\">a</mark> <mark class=\"wp-note\">b</mark></p>", "<p>a b</p>");
        same(cases, 183, "<p><mark class=\"wp&#45;note\">a</mark></p>");
        call(cases, 184, "<p><mark class=\"wp-note\">a<mark>b</mark>c</mark></p>", "<p>a<mark>b</mark>c</p>");
        call(
                cases,
                185,
                "<p><mark class=\"hl\">a<mark class=\"wp-note\">b</mark>c</mark></p>",
                "<p><mark class=\"hl\">abc</mark></p>");
        call(
                cases,
                186,
                "<p><mark class=\"wp-note\">a<mark>b</mark>c</mark>d</mark></p>",
                "<p>a<mark>b</mark>cd</mark></p>");
        call(cases, 187, "<p>a</mark> <mark class=\"wp-note\">b</mark></p>", "<p>a</mark> b</p>");
        call(cases, 188, "<p><mark class=\"wp-note\">b</p><p>c</p>", "<p>b</p><p>c</p>");
        call(
                cases,
                189,
                "<p><!-- </mark> --><mark class=\"wp-note\" title=\"</mark>\">a</mark><!-- <mark class=\"wp-note\"> -->b</p>",
                "<p><!-- </mark> -->a<!-- <mark class=\"wp-note\"> -->b</p>");
        call(
                cases,
                190,
                "<script>var a = \"<mark class=\\\"wp-note\\\">x</mark>\";</script><textarea><mark class=\"wp-note\">y</mark></textarea><style>/* <mark class=\"wp-note\"> */</style><p><mark class=\"wp-note\">z</mark></p>",
                "<script>var a = \"<mark class=\\\"wp-note\\\">x</mark>\";</script><textarea><mark class=\"wp-note\">y</mark></textarea><style>/* <mark class=\"wp-note\"> */</style><p>z</p>");
        call(
                cases,
                191,
                "<p><mark class=\"x\" class=\"wp-note\">a</mark> <mark class=\"wp-note\" class=\"x\">b</mark></p>",
                "<p><mark class=\"x\" class=\"wp-note\">a</mark> b</p>");
        call(cases, 192, "<p><mark class=\"wp-note\"/>a</mark> b</p>", "<p>a b</p>");
        call(
                cases,
                193,
                "<p><mark class=\"wp-note\">a</mark></p><mark class=\"wp-note",
                "<p>a</p><mark class=\"wp-note");
        call(
                cases,
                194,
                "<p><mark class=\" wp-note \">a</mark> <mark class=\"x\twp-note\ny\">b</mark></p>",
                "<p>a b</p>");
        same(cases, 195, "<p><span class=\"wp-note\">a</span><div class=\"wp-note\">b</div></p>");
        call(
                cases,
                196,
                "<p><mark class=\"wp-note\">a</mark><mark class=\"wp-note\"></mark><mark class=\"wp-note\">b</mark></p>",
                "<p>ab</p>");
        same(cases, 197, "<p class=\"wp-note\"><mark class>a</mark></p>");
        call(cases, 198, "<p>é<mark class=\"wp-note\">ü€</mark>😀</p>", "<p>éü€😀</p>");
        same(cases, 199, "<p>wp-note</p>");
        call(cases, "g199-empty", "", "");
        // BT-G200–BT-G207: do_blocks on Twenty Twenty-Five (G202 waits for the layout support, G206 for visibility)
        render(
                cases,
                200,
                "<!-- wp:paragraph --><p>a <mark class=\"wp-note\" data-id=\"3\">b</mark> c</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">a b c</p>");
        render(
                cases,
                201,
                "<!-- wp:paragraph --><mark class=\"wp-note\">x</mark><p>y</p><!-- /wp:paragraph -->",
                "x<p class=\"wp-block-paragraph\">y</p>");
        render(
                cases,
                202,
                "<!-- wp:group {\"layout\":{\"type\":\"flex\"}} --><mark class=\"wp-note\">n</mark><div class=\"wp-block-group\"><!-- wp:paragraph --><p>a</p><!-- /wp:paragraph --></div><!-- /wp:group -->",
                "n<div class=\"wp-block-group is-layout-flex wp-block-group-is-layout-flex\"><p class=\"wp-block-paragraph\">a</p></div>");
        render(
                cases,
                203,
                "<!-- wp:group --><div class=\"wp-block-group\"><mark class=\"wp-note\">x<!-- wp:paragraph --><p>a</mark>b</p><!-- /wp:paragraph --></div><!-- /wp:group -->",
                "<div class=\"wp-block-group\">x<p class=\"wp-block-paragraph\">ab</p></div>");
        render(cases, 204, "<p>a <mark class=\"wp-note\">b</mark> c</p>", "<p>a b c</p>");
        render(
                cases,
                205,
                "<!-- wp:paragraph {\"style\":{\"typography\":{\"fontSize\":\"20px\"}}} --><p style=\"font-size:20px\"><mark class=\"wp-note\">a</mark></p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\" style=\"font-size:clamp(14px, 0.875rem + ((1vw - 3.2px) * 0.588), 20px);\">a</p>");
        render(
                cases,
                206,
                "<!-- wp:paragraph {\"metadata\":{\"blockVisibility\":false}} --><p><mark class=\"wp-note\">a</mark></p><!-- /wp:paragraph -->",
                "");
        render(
                cases,
                207,
                "<!-- wp:paragraph --><p><mark style=\"background-color:rgba(0, 0, 0, 0.33)\" class=\"has-inline-color has-vivid-red-color\">a</mark> <mark class=\"wp-note\" data-id=\"9\">b</mark></p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\"><mark style=\"background-color:rgba(0, 0, 0, 0.33)\" class=\"has-inline-color has-vivid-red-color\">a</mark> b</p>");
        // BT-G208: many markers in one call; WordPress is exact up to 1,001 siblings and at 1,001 nested
        for (int n : new int[] {500, 999, 1000, 1001}) {
            call(cases, "s" + n, MARKER.repeat(n), "a".repeat(n));
        }
        for (int n : new int[] {1002, 1500, 2001}) {
            call(cases, "s" + n, MARKER.repeat(n), null);
        }
        call(cases, "n1001", nested(1001), "a");
        for (int n : new int[] {999, 1000, 1500}) {
            call(cases, "n" + n, nested(n), null);
        }
        render(
                cases,
                "b1",
                "<!-- wp:paragraph --><p>" + MARKER.repeat(1001) + "</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">" + "a".repeat(1001) + "</p>");
        render(
                cases,
                "b2",
                ("<!-- wp:paragraph --><p>" + MARKER + "</p><!-- /wp:paragraph -->").repeat(1001),
                "<p class=\"wp-block-paragraph\">a</p>".repeat(1001));
        return List.copyOf(cases);
    }

    /** {@code n} nested notes around one {@code a}. */
    static String nested(int n) {
        return "<mark class=\"wp-note\">".repeat(n) + "a" + "</mark>".repeat(n);
    }

    private static void same(List<RecordedRenderCase> cases, int g, String in) {
        call(cases, g, in, in);
    }

    private static void call(List<RecordedRenderCase> cases, int g, String in, String out) {
        call(cases, "g" + g, in, out);
    }

    /** A {@code wp_strip_inline_note_markers(in)} call; a null {@code out} records nothing (WordPress's defect). */
    private static void call(List<RecordedRenderCase> cases, String id, String in, String out) {
        ObjectNode input = OracleJson.MAPPER.createObjectNode();
        input.put("fn", "wp_strip_inline_note_markers");
        input.putArray("args").add(in);
        ObjectNode recorded = null;
        if (out != null) {
            recorded = OracleJson.MAPPER.createObjectNode();
            recorded.put("result", out);
        }
        cases.add(new RecordedRenderCase(
                "t3-notes-" + id, "t3-notes-calls", ReaderCases.CALL, input, recorded, true, THEME));
    }

    private static void render(List<RecordedRenderCase> cases, int g, String markup, String html) {
        render(cases, "g" + g, markup, html);
    }

    private static void render(List<RecordedRenderCase> cases, String id, String markup, String html) {
        ObjectNode input = OracleJson.MAPPER.createObjectNode();
        input.put("markup", markup);
        ObjectNode recorded = OracleJson.MAPPER.createObjectNode();
        recorded.put("html", html);
        recorded.put("css", "");
        cases.add(new RecordedRenderCase(
                "t3-notes-" + id, "t3-notes-" + id, ReaderCases.RENDER, input, recorded, true, THEME));
    }
}
