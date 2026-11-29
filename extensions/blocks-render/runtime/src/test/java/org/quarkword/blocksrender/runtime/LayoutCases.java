package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * E3 Task 5's parity cases for the layout support and the classic group and image fix-ups, answered by WordPress
 * live (no recording): the inner wrapper scan, odd layout values, the variation gap lookup and the gap shapes on
 * theme {@code block}; the group's already-wrapped test, its wrap expression (line starts and ends, case, the first
 * {@code >}, white space) and where the moved classes go, and the image's figure lookup and class split on theme
 * {@code classic}; {@code wp_get_layout_style} called directly; and the unclosed group next to the size where
 * WordPress's expression gives up (README D26; the case at that size is skipped).
 */
final class LayoutCases {

    private LayoutCases() {}

    static List<RecordedRenderCase> load() {
        List<RecordedRenderCase> cases = new ArrayList<>();
        render(
                cases,
                "block",
                "p1-a",
                "<!-- wp:group {\"layout\":null} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p1-b",
                "<!-- wp:acme/box --><div class=\"a\"><div class=\"0\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p1-c",
                "<!-- wp:acme/box --><div class=\"a\"><div class=\"\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p1-d",
                "<!-- wp:group {\"layout\":\"flex\"} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p1-e",
                "<!-- wp:group {\"layout\":{\"type\":\"flex\",\"orientation\":\"foo\",\"justifyContent\":\"right\"},\"style\":{\"spacing\":{\"blockGap\":5}}} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p1-i",
                "<!-- wp:acme/box --><div class=\"zz\"></div><div class=\"wp-block-x\"><div class=\"wp-block-x\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p2-b",
                "<!-- wp:acme/box --><div class=\"q\"><div class=\"0\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p2-c",
                "<!-- wp:acme/box --><div class=\"q\"><div class=\"\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p2-c2",
                "<!-- wp:acme/box --><div class=\"q\"><div class><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p2-c3",
                "<!-- wp:acme/box --><div class=\"q\"><div class=\" \"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p2-c4",
                "<!-- wp:acme/box --><div class=\"q\"></span></div><div class=\"r\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p2-c5",
                "<!-- wp:acme/box --><div class=\"q\"><img class=\"r\"><br class=\"s\"/><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p2-c6",
                "<!-- wp:acme/box --><div class=\"q\"><p class=\"r\"/><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p2-c7",
                "<!-- wp:acme/box --><div class=\"q\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p2-c8",
                "<!-- wp:acme/box --><div class=\"q\"><div class=\"zz\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:acme/box -->");
        render(cases, "block", "p2-c9", "<!-- wp:acme/box --><div class=\"q\"><div class=\"zz\"><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "p2-l1",
                "<!-- wp:group {\"layout\":{}} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p2-l2",
                "<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":700,\"wideSize\":1.5}} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p2-l3",
                "<!-- wp:group {\"layout\":{\"type\":5,\"orientation\":5,\"justifyContent\":true}} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p2-l4",
                "<!-- wp:group {\"style\":\"x\",\"layout\":{\"type\":\"flex\"}} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p2-l5",
                "<!-- wp:group {\"style\":{\"spacing\":{\"blockGap\":false}},\"layout\":{\"type\":\"flex\"}} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p2-l6",
                "<!-- wp:group {\"style\":{\"spacing\":{\"blockGap\":true}},\"layout\":{\"type\":\"default\"}} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p2-l7",
                "<!-- wp:group {\"style\":{\"spacing\":{\"blockGap\":[\"1px\",\"2px\"]}},\"layout\":{\"type\":\"flex\"}} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p2-l8",
                "<!-- wp:group {\"style\":{\"spacing\":{\"blockGap\":{\"top\":5,\"left\":true}}},\"layout\":{\"type\":\"grid\",\"minimumColumnWidth\":\"5rem\",\"columnCount\":2}} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p2-l9",
                "<!-- wp:group {\"style\":{\"spacing\":{\"blockGap\":\"var:preset|spacing|aB\"}},\"layout\":{\"type\":\"constrained\",\"contentSize\":\"0\",\"wideSize\":\"0\"}} --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g1",
                "<!-- wp:group --><div class=\"wp-block-groupx\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g2",
                "<!-- wp:group --><DIV class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></DIV><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g3",
                "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div>  \n<!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g4",
                "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div>tail<!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g5",
                "<!-- wp:group -->\n<div\nclass=\"wp-block-group\"\n>\n<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\n</div>\n<!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g6",
                "<!-- wp:group {\"tagName\":\"d.v\"} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g7",
                "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g8",
                "<!-- wp:group --><div class=\"x\"><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g9",
                "<!-- wp:group --><div data-x=\"wp-block-group\" class=\"y\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g10",
                "<!-- wp:group --><div class=\"wp-block-group\"><div class=\"wp-block-group__inner-containerx\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g11",
                "<!-- wp:group --> <div class=\"wp-block-group\"> <div class=\"wp-block-group__inner-container\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g12",
                "<!-- wp:group {\"tagName\":\"section\"} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g13",
                "<!-- wp:group {\"layout\":{\"type\":\"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g14",
                "<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"5px\"},\"className\":\"is-layout-zz\"} --><div class=\"wp-block-group is-layout-zz\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g15",
                "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g16",
                "<!-- wp:group {\"tagName\":5} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g17",
                "<!-- wp:group --><div class='wp-block-group'><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g18",
                "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div>\u000b<!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g19",
                "<!-- wp:group --><div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container\"></div><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g20",
                "<!-- wp:group {\"layout\":{\"type\":\"grid\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g21",
                "<!-- wp:group {\"layout\":{\"type\":\"Flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(cases, "classic", "p3-g22", "<!-- wp:group --><div class=\"wp-block-group\">x</div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g23",
                "<!-- wp:group --><divx class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></divx><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-g24",
                "<!-- wp:group --><div-x class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div-x><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p3-i1",
                "<!-- wp:image {\"align\":\"center\",\"className\":\"hires  b\"} --><figure class=\"wp-block-image aligncenter hires b\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p3-i2",
                "<!-- wp:image {\"className\":\"a\\\"<b\"} --><figure class=\"wp-block-image alignleft a\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p3-i3",
                "<!-- wp:image --> \n<figure class=\"wp-block-image alignright\"><img src=\"a.jpg\" alt=\"\"/></figure>\n<!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p3-i4",
                "<!-- wp:image {\"className\":5} --><figure class=\"wp-block-image alignright\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p3-i5",
                "<!-- wp:image --><FIGURE class=\"wp-block-image alignright\"><img src=\"a.jpg\" alt=\"\"/></FIGURE><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p3-i6",
                "<!-- wp:image --><figure class=\"wp-block-image alignwide\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p3-i7",
                "<!-- wp:image {\"className\":\"wp-block-image x\"} --><figure class=\"wp-block-image alignright x y\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p3-i8",
                "<!-- wp:image --><figure class=\"wp-block-image aligncenter\"><img src=\"a.jpg\" alt=\"\"/></figure><p>more</p><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p3-i9",
                "<!-- wp:image {\"className\":\"a&amp;b\"} --><figure class=\"wp-block-image aligncenter a&amp;b\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p3-i10",
                "<!-- wp:image {\"className\":\"\"} --><figure class=\"wp-block-image aligncenter\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p4-g2b",
                "<!-- wp:group --><DIV class=\"wp-block-group\"><p class=\"wp-block-group__inner-container\">x</p></DIV><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g25",
                "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div>\ntail<!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g26",
                "<!-- wp:group -->tail\n<div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g27",
                "<!-- wp:group -->x\n<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g29",
                "<!-- wp:group --><div data-x=\"wp-block-group\" class=\"y\"><span class=\"wp-block-group is-layout-q\">t</span><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g30",
                "<!-- wp:group --><div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container\">t</div><div class=\"wp-block-group__inner-container\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g31",
                "<!-- wp:group --><div class=\"wp-block-group\">\n<div class=\"wp-block-group__inner-container\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g32",
                "<!-- wp:group --><div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div>\nzz\n<div>x</div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g33",
                "<!-- wp:group --><div class=\"a wp-block-group\"x><div data-q=\"wp-block-group__inner-container\"y><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g34",
                "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div>\n</div>\n<!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g35",
                "<!-- wp:group --><div\tclass=\"wp-block-group\t\"><div\nclass=\"wp-block-group__inner-container\n\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g36",
                "<!-- wp:group --><div class=\"wp-block-group\">a\n</div>\nb\n</div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g37",
                "<!-- wp:group -->\n\n<div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div>\n\n<!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g38",
                "<!-- wp:group {\"tagName\":\"DIV\"} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g39",
                "<!-- wp:group {\"tagName\":\"\"} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g40",
                "<!-- wp:group {\"tagName\":null} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g41",
                "<!-- wp:group --><div class=\"wp-block-group\" data-a=\">\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g42",
                "<!-- wp:group --><div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container\"><div class=\"wp-block-group\">t</div><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g43",
                "<!-- wp:group {\"layout\":{\"type\":\"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g44",
                "<!-- wp:group --><div class=\"wp-block-group is-layout-flow\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g45",
                "<!-- wp:group --><div class=\"wp-block-group\"><span class=\"wp-block-group\">t</span><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p4-g46",
                "<!-- wp:group --><div class=\"wp-block-group\">\u00a0<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div>\u00a0<!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-v1",
                "<!-- wp:group {\"className\": \"foois-style-tight\", \"layout\": {\"type\": \"flex\"}, \"style\": {\"spacing\": {\"blockGap\": {\"left\": \"1px\"}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-v2",
                "<!-- wp:group {\"className\": \"is-style-x is-style-tight\", \"layout\": {\"type\": \"flex\"}, \"style\": {\"spacing\": {\"blockGap\": {\"left\": \"1px\"}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-v3",
                "<!-- wp:group {\"className\": \"is-style-default is-style-tight\", \"layout\": {\"type\": \"flex\"}, \"style\": {\"spacing\": {\"blockGap\": {\"left\": \"1px\"}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-v4",
                "<!-- wp:group {\"className\": \"a  is-style-tight\", \"layout\": {\"type\": \"flex\"}, \"style\": {\"spacing\": {\"blockGap\": {\"left\": \"1px\"}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-v5",
                "<!-- wp:group {\"className\": \"a\\tis-style-tight\", \"layout\": {\"type\": \"flex\"}, \"style\": {\"spacing\": {\"blockGap\": {\"left\": \"1px\"}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-v6",
                "<!-- wp:group {\"className\": \"IS-STYLE-tight\", \"layout\": {\"type\": \"flex\"}, \"style\": {\"spacing\": {\"blockGap\": {\"left\": \"1px\"}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-v7",
                "<!-- wp:group {\"className\": \"is-style-tight-x\", \"layout\": {\"type\": \"flex\"}, \"style\": {\"spacing\": {\"blockGap\": {\"left\": \"1px\"}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-v8",
                "<!-- wp:group {\"className\": 5, \"layout\": {\"type\": \"flex\"}, \"style\": {\"spacing\": {\"blockGap\": {\"left\": \"1px\"}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-v9",
                "<!-- wp:group {\"className\": \"is-style-tight\", \"layout\": {\"type\": \"flex\"}, \"style\": {\"spacing\": {\"blockGap\": {\"left\": \"1px\"}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-v10",
                "<!-- wp:group {\"className\": \"x is-style-\", \"layout\": {\"type\": \"flex\"}, \"style\": {\"spacing\": {\"blockGap\": {\"left\": \"1px\"}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-f1",
                "<!-- wp:group {\"style\": {\"spacing\": {\"blockGap\": 5}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-f2",
                "<!-- wp:group {\"style\": {\"spacing\": {\"blockGap\": {\"top\": 5}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-f3",
                "<!-- wp:group {\"style\": {\"spacing\": {\"blockGap\": {\"top\": \"1px\"}}}, \"layout\": {\"type\": \"constrained\", \"justifyContent\": \"left\", \"contentSize\": \"9px\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-f4",
                "<!-- wp:group {\"style\": {\"spacing\": {\"padding\": {\"left\": \"0\", \"right\": \"var:preset|spacing|40\"}}}, \"layout\": {\"type\": \"constrained\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-f5",
                "<!-- wp:group {\"style\": {\"spacing\": {\"padding\": {\"left\": \"0\", \"right\": \"2px\"}}}, \"layout\": {\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-f6",
                "<!-- wp:group {\"style\": {\"spacing\": {\"blockGap\": \"1px\"}}, \"layout\": {\"type\": \"grid\", \"columnCount\": \"0\", \"minimumColumnWidth\": 0, \"rowCount\": 2}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-f7",
                "<!-- wp:group {\"layout\": {\"type\": \"grid\", \"columnCount\": 2, \"rowCount\": 2, \"autoFit\": true}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-f8",
                "<!-- wp:group {\"style\": {\"spacing\": {\"blockGap\": {\"top\": \"0\", \"left\": 0}}}, \"layout\": {\"type\": \"grid\", \"columnCount\": 2, \"minimumColumnWidth\": \"3rem\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-f9",
                "<!-- wp:group {\"style\": {\"spacing\": {\"blockGap\": \"0\"}}, \"layout\": {\"type\": \"grid\", \"columnCount\": 2, \"minimumColumnWidth\": \"3rem\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "block",
                "p8-f10",
                "<!-- wp:group {\"style\": {\"spacing\": {\"blockGap\": 0}}, \"layout\": {\"type\": \"grid\", \"columnCount\": 2, \"minimumColumnWidth\": \"3rem\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r1",
                "<!-- wp:group --><DIV class=\"wp-block-group\"><div class=\"wp-block-group__inner-container\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></DIV><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r2",
                "<!-- wp:group --><div class=\"wp-block-group\"><DIV class=\"wp-block-group__inner-container\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></DIV></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r3",
                "<!-- wp:group --><div class=\"wp-block-group\">t<div class=\"wp-block-group__inner-container\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r4",
                "<!-- wp:group --><div class=\"wp-block-group\"><div class='wp-block-group__inner-container'><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r5",
                "<!-- wp:group --><div class=wp-block-group><div class=\"wp-block-group__inner-container\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r6",
                "<!-- wp:group --><div class=\"wp-block-group is-layout->\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r7",
                "<!-- wp:group --><div class=\"wp-block-group x>y\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r8",
                "<!-- wp:group --><div title=\"a>b\" class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r9",
                "<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"1px\"}} --><div class=\"wp-block-group is-layout-x&quot;y\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r10",
                "<!-- wp:group --><div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container\">t</div><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r11",
                "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div>\r\n<!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r12",
                "<!-- wp:group -->\r<div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r13",
                "<!-- wp:group -->x\r<div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r14",
                "<!-- wp:group -->x\n \t<div class=\"wp-block-group\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div>\r<!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p9-r15",
                "<!-- wp:group --><div class=\"wp-block-group\"></div><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p10-i11",
                "<!-- wp:image --><p>x</p><figure class=\"wp-block-image aligncenter\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p10-i12",
                "<!-- wp:image --><!-- c --><figure class=\"wp-block-image aligncenter\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p10-i13",
                "<!-- wp:image {\"className\":\"a b\"} --><figure class=\"b wp-block-image a aligncenter a\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p10-i14",
                "<!-- wp:image {\"className\":\"aligncenter\"} --><figure class=\"wp-block-image aligncenter\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p10-i15",
                "<!-- wp:image {\"className\":\"a\\tb\"} --><figure class=\"wp-block-image alignleft a b\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p10-i16",
                "<!-- wp:image --><figure class=\"wp-block-image\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p10-i17",
                "<!-- wp:image {\"className\":\"x&y\\\"z\"} --><figure class=\"wp-block-image alignleft\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p10-i18",
                "<!-- wp:image {\"className\":\"wp-block-image\"} --><figure class=\"wp-block-image alignleft\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p10-i19",
                "<!-- wp:image {\"className\":null} --><figure class=\"wp-block-image aligncenter\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p11-j1",
                "<!-- wp:image --><figure class=\"x\"><img src=\"a.jpg\" alt=\"\"/></figure><figure class=\"wp-block-image aligncenter\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p11-j2",
                "<!-- wp:image --><figure class=\"wp-block-image\"><img src=\"a.jpg\" alt=\"\"/></figure><figure class=\"wp-block-image aligncenter\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p11-j3",
                "<!-- wp:image {\"className\": \"a\\nb\"} --><figure class=\"wp-block-image alignleft a b\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p11-j4",
                "<!-- wp:image {\"className\": \"a\\fb\"} --><figure class=\"wp-block-image alignleft a b\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p11-j5",
                "<!-- wp:image {\"className\": \"a\\u00a0b\"} --><figure class=\"wp-block-image alignleft a b a\u00a0b\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p11-j6",
                "<!-- wp:image {\"className\": \"a\\u000bb\"} --><figure class=\"wp-block-image alignleft a b\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p11-j7",
                "<!-- wp:image --><figure class=\"wp-block-image aligncenter\" data-x=\"&amp;\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p11-j8",
                "<!-- wp:image {\"className\": \"\\u00e9 x\"} --><figure class=\"wp-block-image aligncenter \u00e9\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p11-j9",
                "<!-- wp:image --><div><figure class=\"wp-block-image aligncenter\"><img src=\"a.jpg\" alt=\"\"/></figure></div><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p11-j10",
                "<!-- wp:image --><figure class=\"WP-BLOCK-IMAGE ALIGNCENTER\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p11-j11",
                "<!-- wp:image {\"className\": \" a \"} --><figure class=\"wp-block-image alignleft a\"><img src=\"a.jpg\" alt=\"\"/></figure><!-- /wp:image -->");
        render(
                cases,
                "classic",
                "p12-o1",
                "<!-- wp:group --><div class=\"wp-block-group is-layout-a>b\"><div class=\"inner\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "p12-o2",
                "<!-- wp:group --><div class=\"wp-block-group a>b\"><div class=\"inner\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:group -->");
        // a group without its closing tag: WordPress's wrap expression runs out of backtracking at 999,997 bytes after
        // the opener and the page is empty (README D26); 999,996 bytes still render
        String open = "<!-- wp:group --><div class=\"wp-block-group\">";
        render(cases, "classic", "unclosed-999996", open + "x".repeat(999_996) + "<!-- /wp:group -->");
        render(cases, "classic", "unclosed-999997", open + "x".repeat(999_997) + "<!-- /wp:group -->");
        // wp_get_layout_style called directly (BS-G184–BS-G189 as JSON arguments) and with breakpoint options
        call(cases, "style-flow-gap", "[\".x\",{\"type\":\"default\"},true,\"1em\"]");
        call(cases, "style-flow-nogap", "[\".x\",{\"type\":\"default\"},false,\"1em\"]");
        call(cases, "style-flex-skip", "[\".x\",{\"type\":\"flex\",\"justifyContent\":\"center\"},true,\"1em\",true]");
        call(
                cases,
                "style-flex-map",
                "[\".x\",{\"type\":\"flex\"},true,{\"left\":\"2px\"},false,{\"top\":\"7px\",\"left\":\"8px\"}]");
        call(
                cases,
                "style-grid-fallback",
                "[\".x\",{\"type\":\"grid\",\"columnCount\":2,\"minimumColumnWidth\":\"9rem\"},false,null,false,{\"top\":\"7px\",\"left\":\"8px\"}]");
        call(cases, "style-constrained-none", "[\".x\",{\"type\":\"constrained\"}]");
        call(
                cases,
                "style-constrained-spacing",
                "[\".x\",{\"type\":\"constrained\",\"contentSize\":\"9px\",\"justifyContent\":\"right\"},true,\"1px\",false,\"0.5em\",{\"padding\":{\"left\":\"0\",\"right\":\"var:preset|spacing|40\"}}]");
        call(
                cases,
                "gap-sanitize",
                "[{\"top\":\"1px\",\"left\":\"calc(2px)\",\"x\":[1]}]",
                "wp_sanitize_block_gap_value");
        return List.copyOf(cases);
    }

    private static void render(List<RecordedRenderCase> cases, String theme, String id, String markup) {
        ObjectNode input = OracleJson.MAPPER.createObjectNode();
        input.put("markup", markup);
        cases.add(new RecordedRenderCase("e3t5-" + id, "e3t5-" + id, ReaderCases.RENDER, input, null, true, theme));
    }

    private static void call(List<RecordedRenderCase> cases, String id, String args) {
        call(cases, id, args, "wp_get_layout_style");
    }

    private static void call(List<RecordedRenderCase> cases, String id, String args, String fn) {
        ObjectNode input = OracleJson.MAPPER.createObjectNode();
        input.put("fn", fn);
        try {
            input.set("args", (ArrayNode) OracleJson.MAPPER.readTree(args));
        } catch (IOException e) {
            throw new IllegalArgumentException(args, e);
        }
        cases.add(new RecordedRenderCase("e3t5-" + id, "e3t5-calls", ReaderCases.CALL, input, null, true, "block"));
    }
}
