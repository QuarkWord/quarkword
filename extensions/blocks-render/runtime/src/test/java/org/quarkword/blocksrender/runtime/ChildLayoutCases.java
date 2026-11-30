package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * E3 Task 6's parity cases for the child layout, the parent layout and the responsive layouts, answered by WordPress
 * live (no recording): renders of grid and flex children with odd parent layouts and child values and of breakpoint
 * overrides on themes {@code viewport}, {@code block} and {@code classic};
 * {@code wp_get_child_layout_style_rules} and {@code WP_Theme_JSON::get_viewport_media_queries} called directly. The
 * parent layouts WordPress stops on with a type error (README D27) are unit tests only.
 */
final class ChildLayoutCases {

    private ChildLayoutCases() {}

    static List<RecordedRenderCase> load() {
        List<RecordedRenderCase> cases = new ArrayList<>();
        // renders settled with php: parent layouts, odd child values, breakpoints
        render(
                cases,
                "viewport",
                "r1",
                "<!-- wp:group {\"layout\":{\"type\": \"grid\", \"minimumColumnWidth\": \"5rem\", \"columnCount\": null}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"layout\": {\"columnSpan\": 2}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r2",
                "<!-- wp:group {\"layout\":{\"columnCount\": 2, \"type\": \"grid\", \"minimumColumnWidth\": \"5rem\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"layout\": {\"columnSpan\": 2}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r3",
                "<!-- wp:group {\"layout\":{\"type\": \"grid\", \"minimumColumnWidth\": \"5rem\", \"columnCount\": 2}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"layout\": {\"columnSpan\": 2}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r4",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"layout\": {\"selfStretch\": true}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r5",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"layout\": {\"selfStretch\": 0}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r6",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"layout\": {\"selfStretch\": \"fill\", \"foo\": 1, \"flexSize\": \"2px\"}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r7",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"layout\": \"fill\"}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r8",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": \"x\"} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r9",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"@mobile\": \"x\"}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r10",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"@mobile\": {\"layout\": \"x\"}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r11",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"@mobile\": {\"layout\": {\"selfStretch\": \"fill\", \"orientation\": \"x\"}}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r12",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"layout\": {\"selfStretch\": \"fixed\", \"flexSize\": \"\"}, \"@mobile\": {\"layout\": {\"selfStretch\": \"fill\"}}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r13",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"layout\": {\"selfStretch\": \"fixed\", \"flexSize\": \"0\"}, \"@mobile\": {\"layout\": {\"selfStretch\": \"fill\"}}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r14",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"layout\": {\"selfStretch\": \"fixedNoShrink\"}, \"@mobile\": {\"layout\": {\"selfStretch\": \"fit\"}}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r15",
                "<!-- wp:group {\"layout\":{\"type\": \"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\": {\"layout\": {\"selfStretch\": \"fixed\", \"flexSize\": \"3px\"}, \"@tablet\": {\"layout\": {\"flexSize\": \"4px\"}}, \"@mobile\": {\"layout\": {\"selfStretch\": \"fill\"}}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r16",
                "<!-- wp:group {\"layout\":{\"type\":\"flex\",\"justifyContent\":\"right\"},\"style\":{\"@mobile\":{\"spacing\":{\"blockGap\":\"1px\"}}}} --><div class=\"wp-block-group\"></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r17",
                "<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"5px\"},\"style\":{\"spacing\":\"x\",\"@mobile\":{\"spacing\":{\"blockGap\":\"1px\"}}}} --><div class=\"wp-block-group\"></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r18",
                "<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"5px\"},\"style\":{\"@mobile\":{\"spacing\":\"x\"}}} --><div class=\"wp-block-group\"></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r19",
                "<!-- wp:group {\"layout\":{\"type\":\"flex\"},\"style\":{\"@mobile\":{\"spacing\":{\"blockGap\":null}}}} --><div class=\"wp-block-group\"></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r20",
                "<!-- wp:group {\"layout\":{\"type\":\"flex\"},\"style\":{\"@mobile\":{\"layout\":{\"selfStretch\":\"fill\"}}}} --><div class=\"wp-block-group\"></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r21",
                "<!-- wp:group {\"layout\":{\"type\":\"flex\"},\"style\":{\"@tablet\":{\"layout\":{\"orientation\":\"vertical\",\"columnSpan\":2}}}} --><div class=\"wp-block-group\"></div><!-- /wp:group -->");
        render(
                cases,
                "viewport",
                "r22",
                "<!-- wp:paragraph {\"style\":{\"@mobile\":{\"layout\":{\"columnSpan\":2}}}} --><p>A</p><!-- /wp:paragraph -->");
        render(
                cases,
                "viewport",
                "r23",
                "<!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":2}}} -->A<!-- /wp:paragraph -->");
        render(
                cases,
                "block",
                "r24",
                "<!-- wp:acme/box {\"style\":{\"layout\":{\"selfStretch\":\"fill\"}}} --><div class=\"a\"><div class=\"content\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "r25",
                "<!-- wp:acme/box {\"style\":{\"layout\":{\"selfStretch\":\"fill\"}}} --><div class=\"a\"><div class=\"b\"></div><div class=\"content\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "r26",
                "<!-- wp:acme/box --><div class=\"a\"><div class=\"content\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div></div><!-- /wp:acme/box -->");
        render(
                cases,
                "block",
                "r27",
                "<!-- wp:columns --><div class=\"wp-block-columns\"><!-- wp:column {\"style\":{\"layout\":{\"columnSpan\":2}}} --><div class=\"wp-block-column\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:column --></div><!-- /wp:columns -->");
        render(
                cases,
                "block",
                "r28",
                "<!-- wp:group {\"layout\":{\"type\":\"grid\",\"columnCount\":2,\"minimumColumnWidth\":\"8rem\"}} --><div class=\"wp-block-group\"><!-- wp:group {\"style\":{\"layout\":{\"columnSpan\":2}},\"layout\":{\"type\":\"grid\",\"minimumColumnWidth\":\"3px\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":3,\"columnStart\":2}}} --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group --></div><!-- /wp:group -->");
        render(
                cases,
                "classic",
                "r29",
                "<!-- wp:paragraph {\"style\":{\"@mobile\":{\"layout\":{\"selfStretch\":\"fill\"}}}} --><p>A</p><!-- /wp:paragraph -->");
        // wp_get_child_layout_style_rules(".c", child, parent[, overrides]) called directly
        call(cases, "rules-1", "wp_get_child_layout_style_rules", "[\".c\",{\"selfStretch\":\"fill\"},{}]");
        call(
                cases,
                "rules-2",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fill\",\"flexSize\":\"10px\"},{}]");
        call(
                cases,
                "rules-3",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixed\",\"flexSize\":\"0\"},{}]");
        call(
                cases,
                "rules-4",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixed\",\"flexSize\":0},{}]");
        call(
                cases,
                "rules-5",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixed\",\"flexSize\":\"\"},{}]");
        call(
                cases,
                "rules-6",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixed\",\"flexSize\":5},{}]");
        call(
                cases,
                "rules-7",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixed\",\"flexSize\":1.5},{}]");
        call(
                cases,
                "rules-8",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixed\",\"flexSize\":true},{}]");
        call(
                cases,
                "rules-9",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixed\",\"flexSize\":[\"a\"]},{}]");
        call(
                cases,
                "rules-10",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixedNoShrink\",\"flexSize\":null},{}]");
        call(
                cases,
                "rules-11",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":[\"fixed\"],\"flexSize\":\"1px\"},{}]");
        call(
                cases,
                "rules-12",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":true,\"flexSize\":\"1px\"},{}]");
        call(cases, "rules-13", "wp_get_child_layout_style_rules", "[\".c\",{\"flexSize\":\"1px\"},{}]");
        call(cases, "rules-14", "wp_get_child_layout_style_rules", "[\".c\",{\"columnStart\":\"0\"},{}]");
        call(
                cases,
                "rules-15",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnStart\":0,\"columnSpan\":\"0\"},{}]");
        call(
                cases,
                "rules-16",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnStart\":\"a\",\"columnSpan\":\"b\"},{}]");
        call(
                cases,
                "rules-17",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnStart\":\"2a\",\"columnSpan\":\"3b\"},{\"minimumColumnWidth\":\"5rem\"}]");
        call(
                cases,
                "rules-18",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2.5},{\"minimumColumnWidth\":\"5rem\"}]");
        call(
                cases,
                "rules-19",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":[1]},{\"minimumColumnWidth\":\"5rem\"}]");
        call(
                cases,
                "rules-20",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":true},{\"minimumColumnWidth\":\"5rem\"}]");
        call(
                cases,
                "rules-21",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"5em\"}]");
        call(
                cases,
                "rules-22",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"5vw\"}]");
        call(
                cases,
                "rules-23",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"abc\"}]");
        call(
                cases,
                "rules-24",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"0px\"}]");
        call(
                cases,
                "rules-25",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"5px5px\"}]");
        call(
                cases,
                "rules-26",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"1e3px\"}]");
        call(
                cases,
                "rules-27",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"0.1px\"}]");
        call(
                cases,
                "rules-28",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"1.0px\"}]");
        call(
                cases,
                "rules-29",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":12}]");
        call(
                cases,
                "rules-30",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":12.5}]");
        call(
                cases,
                "rules-31",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\" 7px\"}]");
        call(
                cases,
                "rules-32",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"-3px\"}]");
        call(cases, "rules-33", "wp_get_child_layout_style_rules", "[\".c\",{\"columnSpan\":2},{\"columnCount\":3}]");
        call(
                cases,
                "rules-34",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"columnCount\":\"0\"}]");
        call(
                cases,
                "rules-35",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"columnCount\":3,\"minimumColumnWidth\":\"8px\"}]");
        call(cases, "rules-36", "wp_get_child_layout_style_rules", "[\".c\",{\"columnSpan\":-2},{}]");
        call(cases, "rules-37", "wp_get_child_layout_style_rules", "[\".c\",{\"columnStart\":3,\"columnSpan\":-2},{}]");
        call(
                cases,
                "rules-38",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnStart\":1.5,\"columnSpan\":2},{}]");
        call(cases, "rules-39", "wp_get_child_layout_style_rules", "[\".c\",{\"columnSpan\":\"1e3\"},{}]");
        call(
                cases,
                "rules-40",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":\"100000000000000000000\"},{}]");
        call(
                cases,
                "rules-41",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"0.30000000000000004rem\"}]");
        call(
                cases,
                "rules-42",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"123456789012345678rem\"}]");
        call(cases, "rules-43", "wp_get_child_layout_style_rules", "[\".c\",{\"rowStart\":\"0\",\"rowSpan\":0},{}]");
        call(cases, "rules-44", "wp_get_child_layout_style_rules", "[\".c\",{\"rowStart\":\"x\"},{}]");
        call(
                cases,
                "rules-45",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fill\"},{},{\"selfStretch\":\"fit\"}]");
        call(
                cases,
                "rules-46",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixed\",\"flexSize\":\"5px\"},{},{\"selfStretch\":\"fit\"}]");
        call(
                cases,
                "rules-47",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixed\",\"flexSize\":\"5px\"},{},{\"flexSize\":\"6px\"}]");
        call(
                cases,
                "rules-48",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixedNoShrink\",\"flexSize\":\"5px\"},{},{\"flexSize\":\"6px\"}]");
        call(
                cases,
                "rules-49",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixedNoShrink\",\"flexSize\":\"5px\"},{},{\"selfStretch\":\"fixed\"}]");
        call(
                cases,
                "rules-50",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fixedNoShrink\",\"flexSize\":\"5px\"},{},{\"selfStretch\":null}]");
        call(
                cases,
                "rules-51",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"5rem\"},{\"columnSpan\":3}]");
        call(
                cases,
                "rules-52",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"5rem\"},{\"rowSpan\":3}]");
        call(
                cases,
                "rules-53",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"5rem\"},{}]");
        call(
                cases,
                "rules-54",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"5rem\"},\"x\"]");
        call(
                cases,
                "rules-55",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"columnSpan\":2},{\"minimumColumnWidth\":\"5rem\"},null]");
        call(cases, "rules-56", "wp_get_child_layout_style_rules", "[\".c\",\"x\",{}]");
        call(cases, "rules-57", "wp_get_child_layout_style_rules", "[\".c\",[],{}]");
        call(cases, "rules-58", "wp_get_child_layout_style_rules", "[\".c\",{\"columnSpan\":2},\"x\"]");
        call(cases, "rules-59", "wp_get_child_layout_style_rules", "[\".c\",{\"columnSpan\":2},[]]");
        call(
                cases,
                "rules-60",
                "wp_get_child_layout_style_rules",
                "[\".c\",{\"selfStretch\":\"fill\",\"columnSpan\":2,\"rowSpan\":2},{}]");
        // WP_Theme_JSON::get_viewport_media_queries(setting, {include_desktop}) called directly
        call(cases, "viewport-1", "WP_Theme_JSON::get_viewport_media_queries", "[null,{\"include_desktop\":false}]");
        call(cases, "viewport-1d", "WP_Theme_JSON::get_viewport_media_queries", "[null,{\"include_desktop\":true}]");
        call(cases, "viewport-2", "WP_Theme_JSON::get_viewport_media_queries", "[[],{\"include_desktop\":false}]");
        call(cases, "viewport-2d", "WP_Theme_JSON::get_viewport_media_queries", "[[],{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-3",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"40em\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-3d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"40em\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-4",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"tablet\":\"900px\",\"mobile\":\"300px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-4d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"tablet\":\"900px\",\"mobile\":\"300px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-5",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"12PX\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-5d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"12PX\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-6",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"12. px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-6d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"12. px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-7",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"12.px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-7d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"12.px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-8",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"-5px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-8d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"-5px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-9",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"+5px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-9d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"+5px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-10",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1e2px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-10d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1e2px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-11",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"\\t5px\\n\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-11d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"\\t5px\\n\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-12",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\\u00a0\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-12d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\\u00a0\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-13",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"0px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-13d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"0px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-14",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"00.50rem\",\"tablet\":\"8px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-14d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"00.50rem\",\"tablet\":\"8px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-15",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1rem\",\"tablet\":\"16px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-15d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1rem\",\"tablet\":\"16px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-16",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1rem\",\"tablet\":\"17px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-16d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1rem\",\"tablet\":\"17px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-17",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1em\",\"tablet\":\"1rem\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-17d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1em\",\"tablet\":\"1rem\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-18",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\",\"tablet\":\"5px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-18d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\",\"tablet\":\"5px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-19",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":true},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-19d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":true},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-20",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":[\"5px\"]},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-20d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":[\"5px\"]},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-21",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"desktop\":\"900px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-21d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"desktop\":\"900px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-22",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\",\"desktop\":\"900px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-22d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\",\"desktop\":\"900px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-23",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[\"str\",{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-23d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[\"str\",{\"include_desktop\":true}]");
        call(cases, "viewport-24", "WP_Theme_JSON::get_viewport_media_queries", "[5,{\"include_desktop\":false}]");
        call(cases, "viewport-24d", "WP_Theme_JSON::get_viewport_media_queries", "[5,{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-25",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\\n\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-25d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\\n\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-26",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\".5rem\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-26d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\".5rem\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-27",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5 px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-27d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5 px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-28",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px;\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-28d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px;\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-29",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-29d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-30",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"\",\"tablet\":\"6px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-30d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"\",\"tablet\":\"6px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-31",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\",\"tablet\":\"calc(1px)\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-31d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\",\"tablet\":\"calc(1px)\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-32",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"x\":\"1px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-32d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"x\":\"1px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-33",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"\\u000b5px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-33d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"\\u000b5px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-34",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"\\u00005px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-34d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"\\u00005px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-35",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5vw\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-35d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5vw\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-36",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"123456789012345678901234567890px\",\"tablet\":\"1px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-36d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"123456789012345678901234567890px\",\"tablet\":\"1px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-37",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\\r\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-37d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\\r\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-38",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\\n\\n\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-38d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\\n\\n\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-39",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\\f\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-39d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"5px\\f\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-40",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"\\uff11px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-40d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"\\uff11px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-41",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"0.0px\",\"tablet\":\"0px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-41d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"0.0px\",\"tablet\":\"0px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-42",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"0px\",\"tablet\":\"0.001px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-42d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"0px\",\"tablet\":\"0.001px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-43",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1.5rem\",\"tablet\":\"24px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-43d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1.5rem\",\"tablet\":\"24px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-44",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1.5rem\",\"tablet\":\"24.0001px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-44d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":\"1.5rem\",\"tablet\":\"24.0001px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-45",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":null,\"tablet\":\"9px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-45d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"mobile\":null,\"tablet\":\"9px\"},{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-46",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[[\"5px\",\"6px\"],{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-46d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[[\"5px\",\"6px\"],{\"include_desktop\":true}]");
        call(
                cases,
                "viewport-47",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"0\":\"x\",\"mobile\":\"7px\"},{\"include_desktop\":false}]");
        call(
                cases,
                "viewport-47d",
                "WP_Theme_JSON::get_viewport_media_queries",
                "[{\"0\":\"x\",\"mobile\":\"7px\"},{\"include_desktop\":true}]");
        return List.copyOf(cases);
    }

    private static void render(List<RecordedRenderCase> cases, String theme, String id, String markup) {
        ObjectNode input = OracleJson.MAPPER.createObjectNode();
        input.put("markup", markup);
        cases.add(new RecordedRenderCase("e3t6-" + id, "e3t6-" + id, ReaderCases.RENDER, input, null, true, theme));
    }

    private static void call(List<RecordedRenderCase> cases, String id, String fn, String args) {
        ObjectNode input = OracleJson.MAPPER.createObjectNode();
        input.put("fn", fn);
        try {
            input.set("args", (ArrayNode) OracleJson.MAPPER.readTree(args));
        } catch (IOException e) {
            throw new IllegalArgumentException(args, e);
        }
        cases.add(new RecordedRenderCase("e3t6-" + id, "e3t6-calls", ReaderCases.CALL, input, null, true, "block"));
    }
}
