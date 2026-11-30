package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * E3 Task 9's parity cases for the duotone support, answered by WordPress live (no recording): the preset slug forms
 * and the value types of {@code style.color.duotone}; the first tags the class lands on, the empty class of a value
 * that is neither text nor colours; the selector forms of the duotone probe types ({@code duotoneProbes}: root
 * fallback, legacy {@code color.__experimentalDuotone}, {@code __experimentalSelector}, odd root lists, feature
 * selectors, support off, a static block) with each value kind; the theme.json block duotone on every probe; theme
 * presets (odd slugs, text and number colours, a later preset taking an earlier one's id, the empty slug); the
 * classic image fix-up on three themes; and the functions called directly: {@code wp_get_block_css_selector},
 * {@code WP_Duotone::get_filter_svg} (through {@code qw_supports_duotone_svg}), the duotone flag migration and the
 * editor settings. The theme preset cases carry {@code qwDuotoneSettings}, the {@code color.duotone} WordPress
 * merged from the case's theme.json (php on the 7.1.3 tree), which the Java side installs.
 */
final class DuotoneCases {

    private DuotoneCases() {}

    static List<RecordedRenderCase> load() {
        List<RecordedRenderCase> cases = new ArrayList<>();
        renders(cases);
        calls(cases);
        return cases;
    }

    private static void renders1(List<RecordedRenderCase> cases) {
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"xvar:preset|duotone|grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v0-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"xvar:preset|duotone|grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale junk\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v1-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale junk\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v2-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone| grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v3-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone| grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v4-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"foo var:preset|duotone|grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v4-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"foo var:preset|duotone|grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v5-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\tx\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v5-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\tx\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v6-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"VAR:preset|duotone|grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v6-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"VAR:preset|duotone|grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v7-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--grayscale) x\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v7-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--grayscale) x\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v8-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--gray scale)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v8-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--gray scale)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v9-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v9-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v10-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--grayscale)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v10-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--grayscale)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v11-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"x var(--wp--preset--duotone--grayscale)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v11-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"x var(--wp--preset--duotone--grayscale)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v12-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v12-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v13-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--grayscale))\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v13-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--grayscale))\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v14-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--grayscale)var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v14-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--grayscale)var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v15-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight var(--wp--preset--duotone--grayscale)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v15-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight var(--wp--preset--duotone--grayscale)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v16-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\u00a0x\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v16-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\u00a0x\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v17-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\u000bx\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v17-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\u000bx\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v18-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|gray\\\\u3000scale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v18-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|gray\\\\u3000scale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v19-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\nx\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v19-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\nx\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v20-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\fx\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v20-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\fx\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v21-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\rx\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v21-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\rx\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v22-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\u0085x\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v22-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\\u0085x\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v23-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v23-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v24-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v24-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v25-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--a)b)c d)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v25-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var(--wp--preset--duotone--a)b)c d)\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v26-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v26-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v27-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": []}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v27-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": []}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v28-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": {}}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v28-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": {}}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v29-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": true}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v29-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": true}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
    }

    private static void renders2(List<RecordedRenderCase> cases) {
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v30-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": false}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v30-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": false}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v31-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 0}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v31-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 0}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v32-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 1.5}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v32-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 1.5}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v33-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": -0.0}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v33-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": -0.0}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v34-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v34-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v35-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": {\\\"a\\\": \\\"#000\\\", \\\"b\\\": \\\"#fff\\\"}}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v35-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": {\\\"a\\\": \\\"#000\\\", \\\"b\\\": \\\"#fff\\\"}}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v36-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [1, 2]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v36-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [1, 2]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v37-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", null]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v37-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", null]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v38-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [1.5, true, false, null, -0.0, 1e+20, \\\"#FFF\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v38-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [1.5, true, false, null, -0.0, 1e+20, \\\"#FFF\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v39-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"0\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v39-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"0\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v40-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v40-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v41-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"Inherit; x:y\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v41-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"Inherit; x:y\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v42-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"</style><script>\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v42-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"</style><script>\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v43-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"a&b\\\\\\\"c'd<e>\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v43-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"a&b\\\\\\\"c'd<e>\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-values-twentytwentyfive",
                "e3t9-v44-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#f00\\\", \\\"rgb(0 0 255 / 50%)\\\", \\\"hsl(120deg 100% 25%)\\\", \\\"red\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-values-qwclassic",
                "e3t9-v44-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#f00\\\", \\\"rgb(0 0 255 / 50%)\\\", \\\"hsl(120deg 100% 25%)\\\", \\\"red\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s0",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 5}}} --><figure><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s1",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 5}}} --><figure class=\\\"\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s2",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 5}}} --><figure class=\\\"a  b \\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s3",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": true}}} --><figure class><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s4",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 5}}} --><img src=\\\"a.jpg\\\"/><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s5",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\"}}} --><figure class=\\\"wp-duotone-grayscale\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s6",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\"]}}} --><!-- c -->text<span><img src=\\\"a.jpg\\\"/></span><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s7",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 5}}} --><p class=\\\"a\\tb\\t\\\"><img src=\\\"a.jpg\\\"/></p><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s8",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 5}}} --><p class=\\\" \\\"><img src=\\\"a.jpg\\\"/></p><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s9",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><FIGURE CLASS=\\\"A\\\"><img src=\\\"a.jpg\\\"/></FIGURE><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s-duo",
                "{\"markup\": \"<!-- wp:qw/duo {\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":5}}} /-->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s-duo2",
                "{\"markup\": \"<!-- wp:qw/duo {\\\"className\\\":\\\"zz\\\",\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":false}}} /-->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s-nested",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":\\\"unset\\\"}}} --><!-- wp:image {\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":\\\"unset\\\"}}} --><figure><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s-statictext",
                "{\"markup\": \"<!-- wp:qw/duo-static {\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":\\\"unset\\\"}}} -->x<!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-shapes",
                "e3t9-s-notag",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":[\\\"#111\\\",\\\"#222\\\"]}}} --><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-bare-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-bare-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-bare-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-bare-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legacy-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legacy-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legacy-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legacy-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legtrue-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legtrue-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legtrue-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legtrue-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legonly-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legonly-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legonly-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
    }

    private static void renders3(List<RecordedRenderCase> cases) {
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-legonly-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-exp-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-exp-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-exp-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-exp-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-root-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-root-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-root-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-root-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-feature-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-feature-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-feature-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-feature-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-off-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-off-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-off-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-off-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-static-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-static-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-static-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-static-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-image-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-image-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-image-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-image-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-cover-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-cover-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-cover-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-cover-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-duo-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-paragraph-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:core/paragraph {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-paragraph-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:core/paragraph {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-paragraph-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:core/paragraph {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-core-paragraph-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:core/paragraph {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-dyn-0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-dyn-1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-dyn-2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-probes-twentytwentyfive",
                "e3t9-p-qw-dyn-3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-bare-0-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-bare-1-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-bare-2-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-bare-3-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legacy-0-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legacy-1-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legacy-2-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legacy-3-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legtrue-0-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legtrue-1-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legtrue-2-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legtrue-3-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legonly-0-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legonly-1-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legonly-2-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-legonly-3-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-exp-0-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-exp-1-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-exp-2-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
    }

    private static void renders4(List<RecordedRenderCase> cases) {
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-exp-3-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-root-0-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-root-1-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-root-2-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-root-3-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-feature-0-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-feature-1-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-feature-2-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-feature-3-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-off-0-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-off-1-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-off-2-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-off-3-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-static-0-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-static-1-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-static-2-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-static-3-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-image-0-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-image-1-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-image-2-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-image-3-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-cover-0-qwclassic",
                "{\"markup\": \"<!-- wp:cover {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-cover-1-qwclassic",
                "{\"markup\": \"<!-- wp:cover {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-cover-2-qwclassic",
                "{\"markup\": \"<!-- wp:cover {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-cover-3-qwclassic",
                "{\"markup\": \"<!-- wp:cover {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-0-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-1-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-2-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-duo-3-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-paragraph-0-qwclassic",
                "{\"markup\": \"<!-- wp:core/paragraph {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-paragraph-1-qwclassic",
                "{\"markup\": \"<!-- wp:core/paragraph {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-paragraph-2-qwclassic",
                "{\"markup\": \"<!-- wp:core/paragraph {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-core-paragraph-3-qwclassic",
                "{\"markup\": \"<!-- wp:core/paragraph {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-dyn-0-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-dyn-1-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-dyn-2-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#000\\\", \\\"#fff\\\"]}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "qwclassic",
                "e3t9-probes-qwclassic",
                "e3t9-p-qw-dyn-3-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": 7}}} /-->\", \"duotoneProbes\": true}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-qw-duo-bare-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-qw-duo-legacy-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-qw-duo-legtrue-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-qw-duo-legonly-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-qw-duo-exp-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-qw-duo-root-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-qw-duo-feature-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-qw-duo-off-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-qw-duo-static-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-core-image-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-core-cover-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-qw-duo-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-core-paragraph-twentytwentyfive",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-qw-dyn-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-0-twentytwentyfive",
                "e3t9-g0-attr-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-qw-duo-bare-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-qw-duo-legacy-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-qw-duo-legtrue-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-qw-duo-legonly-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-qw-duo-exp-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-qw-duo-root-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-qw-duo-feature-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-qw-duo-off-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
    }

    private static void renders5(List<RecordedRenderCase> cases) {
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-qw-duo-static-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-core-image-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-core-cover-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-qw-duo-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-core-paragraph-twentytwentyfive",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-qw-dyn-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-1-twentytwentyfive",
                "e3t9-g1-attr-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-qw-duo-bare-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-qw-duo-legacy-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-qw-duo-legtrue-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-qw-duo-legonly-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-qw-duo-exp-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-qw-duo-root-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-qw-duo-feature-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-qw-duo-off-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-qw-duo-static-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-core-image-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-core-cover-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-qw-duo-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-core-paragraph-twentytwentyfive",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-qw-dyn-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-2-twentytwentyfive",
                "e3t9-g2-attr-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-qw-duo-bare-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-qw-duo-legacy-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-qw-duo-legtrue-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-qw-duo-legonly-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-qw-duo-exp-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-qw-duo-root-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-qw-duo-feature-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-qw-duo-off-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-qw-duo-static-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-core-image-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-core-cover-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-qw-duo-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-core-paragraph-twentytwentyfive",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-qw-dyn-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-3-twentytwentyfive",
                "e3t9-g3-attr-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-qw-duo-bare-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-qw-duo-legacy-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-qw-duo-legtrue-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-qw-duo-legonly-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-qw-duo-exp-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-qw-duo-root-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-qw-duo-feature-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-qw-duo-off-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-qw-duo-static-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-core-image-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-core-cover-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-qw-duo-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-core-paragraph-twentytwentyfive",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-qw-dyn-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-4-twentytwentyfive",
                "e3t9-g4-attr-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-qw-duo-bare-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-qw-duo-legacy-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-qw-duo-legtrue-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-qw-duo-legonly-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-qw-duo-exp-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-qw-duo-root-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-qw-duo-feature-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-qw-duo-off-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
    }

    private static void renders6(List<RecordedRenderCase> cases) {
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-qw-duo-static-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-core-image-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-core-cover-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-qw-duo-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-core-paragraph-twentytwentyfive",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-qw-dyn-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-5-twentytwentyfive",
                "e3t9-g5-attr-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-qw-duo-bare-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-qw-duo-legacy-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-qw-duo-legtrue-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-qw-duo-legonly-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-qw-duo-exp-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-qw-duo-root-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-qw-duo-feature-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-qw-duo-off-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-qw-duo-static-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-core-image-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-core-cover-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-qw-duo-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-core-paragraph-twentytwentyfive",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-qw-dyn-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-6-twentytwentyfive",
                "e3t9-g6-attr-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-qw-duo-bare-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-qw-duo-legacy-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-qw-duo-legtrue-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-qw-duo-legonly-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-qw-duo-exp-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-qw-duo-root-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-qw-duo-feature-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-qw-duo-off-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-qw-duo-static-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-core-image-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-core-cover-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-qw-duo-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-core-paragraph-twentytwentyfive",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-qw-dyn-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-7-twentytwentyfive",
                "e3t9-g7-attr-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-qw-duo-bare-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-qw-duo-legacy-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-qw-duo-legtrue-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-qw-duo-legonly-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-qw-duo-exp-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-qw-duo-root-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-qw-duo-feature-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-qw-duo-off-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-qw-duo-static-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-core-image-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-core-cover-twentytwentyfive",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-qw-duo-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-core-paragraph-twentytwentyfive",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-qw-dyn-twentytwentyfive",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-global-8-twentytwentyfive",
                "e3t9-g8-attr-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-qw-duo-bare-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-qw-duo-legacy-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-qw-duo-legtrue-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-qw-duo-legonly-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-qw-duo-exp-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-qw-duo-root-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-qw-duo-feature-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-qw-duo-off-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
    }

    private static void renders7(List<RecordedRenderCase> cases) {
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-qw-duo-static-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-core-image-qwclassic",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-core-cover-qwclassic",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-qw-duo-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-core-paragraph-qwclassic",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-qw-dyn-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-0-qwclassic",
                "e3t9-g0-attr-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|midnight\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-qw-duo-bare-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-qw-duo-legacy-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-qw-duo-legtrue-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-qw-duo-legonly-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-qw-duo-exp-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-qw-duo-root-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-qw-duo-feature-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-qw-duo-off-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-qw-duo-static-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-core-image-qwclassic",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-core-cover-qwclassic",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-qw-duo-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-core-paragraph-qwclassic",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-qw-dyn-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-1-qwclassic",
                "e3t9-g1-attr-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var(--wp--preset--duotone--grayscale)\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-qw-duo-bare-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-qw-duo-legacy-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-qw-duo-legtrue-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-qw-duo-legonly-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-qw-duo-exp-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-qw-duo-root-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-qw-duo-feature-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-qw-duo-off-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-qw-duo-static-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-core-image-qwclassic",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-core-cover-qwclassic",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-qw-duo-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-core-paragraph-qwclassic",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-qw-dyn-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-2-qwclassic",
                "e3t9-g2-attr-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/image\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"unset\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"unset\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"unset\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-qw-duo-bare-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-qw-duo-legacy-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-qw-duo-legtrue-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-qw-duo-legonly-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-qw-duo-exp-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-qw-duo-root-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-qw-duo-feature-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-qw-duo-off-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-qw-duo-static-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-core-image-qwclassic",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-core-cover-qwclassic",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-qw-duo-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-core-paragraph-qwclassic",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-qw-dyn-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-3-qwclassic",
                "e3t9-g3-attr-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|nope\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-qw-duo-bare-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-qw-duo-legacy-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-qw-duo-legtrue-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-qw-duo-legonly-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-qw-duo-exp-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-qw-duo-root-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-qw-duo-feature-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-qw-duo-off-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
    }

    private static void renders8(List<RecordedRenderCase> cases) {
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-qw-duo-static-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-core-image-qwclassic",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-core-cover-qwclassic",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-qw-duo-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-core-paragraph-qwclassic",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-qw-dyn-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-4-qwclassic",
                "e3t9-g4-attr-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/image\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"x var:preset|duotone|blue-red\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-qw-duo-bare-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-qw-duo-legacy-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-qw-duo-legtrue-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-qw-duo-legonly-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-qw-duo-exp-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-qw-duo-root-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-qw-duo-feature-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-qw-duo-off-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-qw-duo-static-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-core-image-qwclassic",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-core-cover-qwclassic",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-qw-duo-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-core-paragraph-qwclassic",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-qw-dyn-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-5-qwclassic",
                "e3t9-g5-attr-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/image\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"var:preset|duotone|purple-green junk\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-qw-duo-bare-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-qw-duo-legacy-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-qw-duo-legtrue-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-qw-duo-legonly-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-qw-duo-exp-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-qw-duo-root-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-qw-duo-feature-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-qw-duo-off-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-qw-duo-static-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-core-image-qwclassic",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-core-cover-qwclassic",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-qw-duo-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-core-paragraph-qwclassic",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-qw-dyn-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-6-qwclassic",
                "e3t9-g6-attr-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-root\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-off\": {\"filter\": {\"duotone\": 5}}, \"qw/duo-static\": {\"filter\": {\"duotone\": 5}}, \"core/image\": {\"filter\": {\"duotone\": 5}}, \"core/cover\": {\"filter\": {\"duotone\": 5}}, \"qw/duo\": {\"filter\": {\"duotone\": 5}}, \"core/paragraph\": {\"filter\": {\"duotone\": 5}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-qw-duo-bare-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-qw-duo-legacy-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-qw-duo-legtrue-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-qw-duo-legonly-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-qw-duo-exp-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-qw-duo-root-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-qw-duo-feature-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-qw-duo-off-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-qw-duo-static-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-core-image-qwclassic",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-core-cover-qwclassic",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-qw-duo-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-core-paragraph-qwclassic",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-qw-dyn-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-7-qwclassic",
                "e3t9-g7-attr-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-root\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-off\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo-static\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/image\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/cover\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"qw/duo\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}, \"core/paragraph\": {\"filter\": {\"duotone\": [\"#000\", \"#fff\"]}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-qw-duo-bare-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-bare /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-qw-duo-legacy-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legacy /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-qw-duo-legtrue-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legtrue /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-qw-duo-legonly-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-legonly /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-qw-duo-exp-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-exp /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-qw-duo-root-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-root /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-qw-duo-feature-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-feature /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-qw-duo-off-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-off /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
    }

    private static void renders9(List<RecordedRenderCase> cases) {
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-qw-duo-static-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo-static --><p class=\\\"s\\\">x</p><!-- /wp:qw/duo-static -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-core-image-qwclassic",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-core-cover-qwclassic",
                "{\"markup\": \"<!-- wp:cover --><div class=\\\"wp-block-cover\\\"><img class=\\\"wp-block-cover__image-background\\\" src=\\\"c.jpg\\\"/></div><!-- /wp:cover -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-qw-duo-qwclassic",
                "{\"markup\": \"<!-- wp:qw/duo /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-core-paragraph-qwclassic",
                "{\"markup\": \"<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-qw-dyn-qwclassic",
                "{\"markup\": \"<!-- wp:qw/dyn /-->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "qwclassic",
                "e3t9-global-8-qwclassic",
                "e3t9-g8-attr-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": [\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"duotoneProbes\": true, \"themeJson\": {\"version\": 3, \"styles\": {\"blocks\": {\"qw/duo-bare\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legacy\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legtrue\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-legonly\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-exp\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-root\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-feature\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-off\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo-static\": {\"filter\": {\"duotone\": \"\"}}, \"core/image\": {\"filter\": {\"duotone\": \"\"}}, \"core/cover\": {\"filter\": {\"duotone\": \"\"}}, \"qw/duo\": {\"filter\": {\"duotone\": \"\"}}, \"core/paragraph\": {\"filter\": {\"duotone\": \"\"}}}}}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-presets-twentytwentyfive",
                "e3t9-c0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|myPreset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|myPreset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-presets-twentytwentyfive",
                "e3t9-c1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|my-preset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|my-preset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-presets-twentytwentyfive",
                "e3t9-c2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-presets-twentytwentyfive",
                "e3t9-c3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|num\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|num\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-presets-twentytwentyfive",
                "e3t9-c4-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|obj\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|obj\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-presets-twentytwentyfive",
                "e3t9-c5-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|a\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|a\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-presets-twentytwentyfive",
                "e3t9-c6-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-presets-twentytwentyfive",
                "e3t9-c7-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-presets-twentytwentyfive",
                "e3t9-c8-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"x\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"x\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-presets-twentytwentyfive",
                "e3t9-c9-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|a-b\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|a-b\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "qwclassic",
                "e3t9-presets-qwclassic",
                "e3t9-c0-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|myPreset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|myPreset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "qwclassic",
                "e3t9-presets-qwclassic",
                "e3t9-c1-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|my-preset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|my-preset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "qwclassic",
                "e3t9-presets-qwclassic",
                "e3t9-c2-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|grayscale\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "qwclassic",
                "e3t9-presets-qwclassic",
                "e3t9-c3-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|num\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|num\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "qwclassic",
                "e3t9-presets-qwclassic",
                "e3t9-c4-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|obj\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|obj\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "qwclassic",
                "e3t9-presets-qwclassic",
                "e3t9-c5-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|a\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|a\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "qwclassic",
                "e3t9-presets-qwclassic",
                "e3t9-c6-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "qwclassic",
                "e3t9-presets-qwclassic",
                "e3t9-c7-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"unset\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "qwclassic",
                "e3t9-presets-qwclassic",
                "e3t9-c8-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"x\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"x\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "qwclassic",
                "e3t9-presets-qwclassic",
                "e3t9-c9-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|a-b\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image --><!-- wp:image {\\\"style\\\": {\\\"color\\\": {\\\"duotone\\\": \\\"var:preset|duotone|a-b\\\"}}} --><figure class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\", \"themeJson\": {\"version\": 3, \"settings\": {\"color\": {\"duotone\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"grayscale\", \"colors\": \"url(#x)\", \"name\": \"G\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}}, \"qwDuotoneSettings\": {\"default\": [{\"name\": \"Dark grayscale\", \"colors\": [\"#000000\", \"#7f7f7f\"], \"slug\": \"dark-grayscale\"}, {\"name\": \"Grayscale\", \"colors\": [\"#000000\", \"#ffffff\"], \"slug\": \"grayscale\"}, {\"name\": \"Purple and yellow\", \"colors\": [\"#8c00b7\", \"#fcff41\"], \"slug\": \"purple-yellow\"}, {\"name\": \"Blue and red\", \"colors\": [\"#000097\", \"#ff4747\"], \"slug\": \"blue-red\"}, {\"name\": \"Midnight\", \"colors\": [\"#000000\", \"#00a5ff\"], \"slug\": \"midnight\"}, {\"name\": \"Magenta and yellow\", \"colors\": [\"#c7005a\", \"#fff278\"], \"slug\": \"magenta-yellow\"}, {\"name\": \"Purple and green\", \"colors\": [\"#a60072\", \"#67ff66\"], \"slug\": \"purple-green\"}, {\"name\": \"Blue and orange\", \"colors\": [\"#1900d8\", \"#ffa96b\"], \"slug\": \"blue-orange\"}], \"theme\": [{\"slug\": \"myPreset\", \"colors\": [\"#000\", \"#fff\"], \"name\": \"X\"}, {\"slug\": \"a b\", \"colors\": [\"red\"], \"name\": \"AB\"}, {\"slug\": \"\", \"colors\": [\"#111\"]}, {\"slug\": \"num\", \"colors\": 5}, {\"slug\": \"my-preset\", \"colors\": [\"#123456\"]}, {\"slug\": \"obj\", \"colors\": {\"x\": \"#fff\", \"y\": \"#000\"}}]}}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i0-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"alignleft wp-duotone-moved\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i1-qwclassic",
                "{\"markup\": \"<!-- wp:image --><p>x</p><div class=\\\"wp-block-image\\\"><figure class=\\\"a wp-duotone-1 wp-duotone-2\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i2-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"></div><img src=\\\"a.jpg\\\"/><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i3-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><!-- c --><figure class=\\\"wp-duotone-x\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i4-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\">text<span class=\\\"wp-duotone wp-duotonez\\\">x</span><img src=\\\"a.jpg\\\"/></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i5-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"xwp-duotone-a b\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i6-qwclassic",
                "{\"markup\": \"<!-- wp:image --><DIV CLASS=\\\"wp-block-image\\\"><figure class=\\\"WP-DUOTONE-A wp-duotone-b\\\"><img src=\\\"a.jpg\\\"/></figure></DIV><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i7-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"x wp-block-image wp-duotone-own\\\"><figure class=\\\"wp-duotone-a\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-b\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i8-qwclassic",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-b\\\"/></div></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i9-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-imagex\\\"><figure class=\\\"wp-duotone-a\\\"><img src=\\\"a.jpg\\\"/></figure></div><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-c\\\"></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i10-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-a wp-duotone-a\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i11-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-a\\\" class=\\\"wp-duotone-z\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i12-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i13-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i14-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><br class=\\\"wp-duotone-q\\\"><img src=\\\"a.jpg\\\"/></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i15-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"></div><figure class=\\\"wp-duotone-q\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i16-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"&#x77;p-duotone-e\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i17-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-\u00e9 y\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i18-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-a\\\"><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i19-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i20-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"b wp-duotone\\\"></div><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i21-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-a\\\"><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i22-qwclassic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\" wp-block-image\\t\\\"><img src=\\\"a.jpg\\\" class=\\\" wp-duotone-a\\t\\\"><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i-aligned-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"align\\\":\\\"left\\\",\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":\\\"var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image alignleft\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "qwclassic",
                "e3t9-image-qwclassic",
                "e3t9-i-aligned2-qwclassic",
                "{\"markup\": \"<!-- wp:image {\\\"align\\\":\\\"center\\\",\\\"className\\\":\\\"q\\\",\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":[\\\"#000\\\",\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image aligncenter q\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i0-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"alignleft wp-duotone-moved\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i1-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><p>x</p><div class=\\\"wp-block-image\\\"><figure class=\\\"a wp-duotone-1 wp-duotone-2\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"></div><img src=\\\"a.jpg\\\"/><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i3-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><!-- c --><figure class=\\\"wp-duotone-x\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i4-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\">text<span class=\\\"wp-duotone wp-duotonez\\\">x</span><img src=\\\"a.jpg\\\"/></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i5-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"xwp-duotone-a b\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i6-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><DIV CLASS=\\\"wp-block-image\\\"><figure class=\\\"WP-DUOTONE-A wp-duotone-b\\\"><img src=\\\"a.jpg\\\"/></figure></DIV><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i7-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"x wp-block-image wp-duotone-own\\\"><figure class=\\\"wp-duotone-a\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-b\\\"/></figure></div><!-- /wp:image -->\"}");
    }

    private static void renders10(List<RecordedRenderCase> cases) {
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i8-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-b\\\"/></div></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i9-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-imagex\\\"><figure class=\\\"wp-duotone-a\\\"><img src=\\\"a.jpg\\\"/></figure></div><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-c\\\"></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i10-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-a wp-duotone-a\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i11-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-a\\\" class=\\\"wp-duotone-z\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i12-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i13-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i14-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><br class=\\\"wp-duotone-q\\\"><img src=\\\"a.jpg\\\"/></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i15-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"></div><figure class=\\\"wp-duotone-q\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i16-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"&#x77;p-duotone-e\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i17-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-\u00e9 y\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i18-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-a\\\"><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i19-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i20-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"b wp-duotone\\\"></div><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i21-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-a\\\"><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i22-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image --><div class=\\\" wp-block-image\\t\\\"><img src=\\\"a.jpg\\\" class=\\\" wp-duotone-a\\t\\\"><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i-aligned-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"align\\\":\\\"left\\\",\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":\\\"var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image alignleft\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "twentytwentyfive",
                "e3t9-image-twentytwentyfive",
                "e3t9-i-aligned2-twentytwentyfive",
                "{\"markup\": \"<!-- wp:image {\\\"align\\\":\\\"center\\\",\\\"className\\\":\\\"q\\\",\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":[\\\"#000\\\",\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image aligncenter q\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i0-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"alignleft wp-duotone-moved\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i1-classic",
                "{\"markup\": \"<!-- wp:image --><p>x</p><div class=\\\"wp-block-image\\\"><figure class=\\\"a wp-duotone-1 wp-duotone-2\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i2-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"></div><img src=\\\"a.jpg\\\"/><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i3-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><!-- c --><figure class=\\\"wp-duotone-x\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i4-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\">text<span class=\\\"wp-duotone wp-duotonez\\\">x</span><img src=\\\"a.jpg\\\"/></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i5-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"xwp-duotone-a b\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i6-classic",
                "{\"markup\": \"<!-- wp:image --><DIV CLASS=\\\"wp-block-image\\\"><figure class=\\\"WP-DUOTONE-A wp-duotone-b\\\"><img src=\\\"a.jpg\\\"/></figure></DIV><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i7-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"x wp-block-image wp-duotone-own\\\"><figure class=\\\"wp-duotone-a\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-b\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i8-classic",
                "{\"markup\": \"<!-- wp:image --><figure class=\\\"wp-block-image\\\"><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-b\\\"/></div></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i9-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-imagex\\\"><figure class=\\\"wp-duotone-a\\\"><img src=\\\"a.jpg\\\"/></figure></div><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-c\\\"></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i10-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-a wp-duotone-a\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i11-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-a\\\" class=\\\"wp-duotone-z\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i12-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i13-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i14-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><br class=\\\"wp-duotone-q\\\"><img src=\\\"a.jpg\\\"/></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i15-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"></div><figure class=\\\"wp-duotone-q\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i16-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"&#x77;p-duotone-e\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i17-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><figure class=\\\"wp-duotone-\u00e9 y\\\"><img src=\\\"a.jpg\\\"/></figure></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i18-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-a\\\"><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i19-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\"/></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i20-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"b wp-duotone\\\"></div><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i21-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\"wp-block-image wp-block-image\\\"><img src=\\\"a.jpg\\\" class=\\\"wp-duotone-a\\\"><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i22-classic",
                "{\"markup\": \"<!-- wp:image --><div class=\\\" wp-block-image\\t\\\"><img src=\\\"a.jpg\\\" class=\\\" wp-duotone-a\\t\\\"><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i-aligned-classic",
                "{\"markup\": \"<!-- wp:image {\\\"align\\\":\\\"left\\\",\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":\\\"var:preset|duotone|midnight\\\"}}} --><figure class=\\\"wp-block-image alignleft\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
        render(
                cases,
                "classic",
                "e3t9-image-classic",
                "e3t9-i-aligned2-classic",
                "{\"markup\": \"<!-- wp:image {\\\"align\\\":\\\"center\\\",\\\"className\\\":\\\"q\\\",\\\"style\\\":{\\\"color\\\":{\\\"duotone\\\":[\\\"#000\\\",\\\"#fff\\\"]}}} --><figure class=\\\"wp-block-image aligncenter q\\\"><img src=\\\"a.jpg\\\"/></figure><!-- /wp:image -->\"}");
    }

    private static void renders(List<RecordedRenderCase> cases) {
        renders1(cases);
        renders2(cases);
        renders3(cases);
        renders4(cases);
        renders5(cases);
        renders6(cases);
        renders7(cases);
        renders8(cases);
        renders9(cases);
        renders10(cases);
    }

    private static void calls1(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel0",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel4",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel8",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel12",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel16",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel20",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel24",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel28",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel32",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel36",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel40",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel44",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel48",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel52",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel56",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel60",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel64",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel68",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel72",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel76",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel80",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel84",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel88",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel92",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel96",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel100",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel104",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel108",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel112",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel116",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel120",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel124",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel128",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel132",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel136",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel140",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel144",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel148",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel152",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel156",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel160",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel164",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel168",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel172",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel176",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel180",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel184",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel188",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel192",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel196",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel200",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel204",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel208",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel212",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel216",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \".r\"}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel220",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \".r\"}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel224",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \".r\"}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel228",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \".r\"}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel232",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \".r\"}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel236",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \".r\"}}}, null, true]");
    }

    private static void calls2(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel240",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \".r\"}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel244",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \".r\"}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel248",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \".r\"}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel252",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \".r\"}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel256",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \".r\"}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel260",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \".r\"}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel264",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \".r\"}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel268",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \".r\"}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel272",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \".r\"}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel276",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \".r\"}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel280",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \".r\"}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel284",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \".r\"}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel288",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\"}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel292",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\"}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel296",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\"}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel300",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\"}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel304",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\"}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel308",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \".r\"}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel312",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \".r\"}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel316",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \".r\"}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel320",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \".r\"}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel324",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": 5}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel328",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": 5}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel332",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": 5}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel336",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": 5}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel340",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": 5}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel344",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": 5}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel348",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": 5}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel352",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": 5}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel356",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": 5}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel360",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": 5}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel364",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": 5}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel368",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": 5}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel372",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": 5}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel376",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": 5}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel380",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": 5}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel384",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": 5}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel388",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": 5}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel392",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": 5}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel396",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": 5}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel400",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": 5}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel404",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": 5}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel408",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": 5}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel412",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": 5}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel416",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": 5}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel420",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": 5}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel424",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": 5}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel428",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": 5}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel432",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \"\"}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel436",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \"\"}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel440",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \"\"}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel444",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \"\"}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel448",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \"\"}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel452",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \"\"}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel456",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \"\"}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel460",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \"\"}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel464",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \"\"}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel468",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \"\"}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel472",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \"\"}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel476",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \"\"}}}, [\"filter\", \"duotone\"], true]");
    }

    private static void calls3(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel480",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \"\"}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel484",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \"\"}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel488",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \"\"}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel492",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \"\"}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel496",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \"\"}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel500",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \"\"}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel504",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \"\"}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel508",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \"\"}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel512",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \"\"}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel516",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \"\"}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel520",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \"\"}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel524",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \"\"}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel528",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \"\"}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel532",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \"\"}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel536",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \"\"}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel540",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": \".f\"}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel544",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": \".f\"}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel548",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": \".f\"}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel552",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": \".f\"}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel556",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": \".f\"}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel560",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": \".f\"}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel564",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": \".f\"}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel568",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": \".f\"}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel572",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": \".f\"}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel576",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": \".f\"}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel580",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": \".f\"}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel584",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": \".f\"}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel588",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": \".f\"}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel592",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": \".f\"}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel596",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": \".f\"}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel600",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": \".f\"}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel604",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": \".f\"}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel608",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": \".f\"}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel612",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": \".f\"}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel616",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": \".f\"}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel620",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": \".f\"}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel624",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": \".f\"}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel628",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": \".f\"}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel632",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": \".f\"}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel636",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": \".f\"}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel640",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": \".f\"}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel644",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": \".f\"}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel648",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel652",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel656",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel660",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel664",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel668",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel672",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel676",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel680",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel684",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel688",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel692",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel696",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel700",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel704",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel708",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel712",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel716",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"a\"], true]");
    }

    private static void calls4(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel720",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel724",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel728",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel732",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel736",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel740",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel744",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel748",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel752",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": \".fr\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel756",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel760",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel764",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel768",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel772",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel776",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel780",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel784",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel788",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel792",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel796",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel800",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel804",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel808",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel812",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel816",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel820",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel824",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel828",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel832",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel836",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel840",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel844",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel848",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel852",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel856",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel860",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": \".fd\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel864",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel868",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel872",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel876",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel880",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel884",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel888",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel892",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel896",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel900",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel904",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel908",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel912",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel916",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel920",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel924",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel928",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel932",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel936",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel940",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel944",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel948",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel952",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel956",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, null, true]");
    }

    private static void calls5(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel960",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel964",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel968",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": \"\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel972",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel976",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel980",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel984",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel988",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel992",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel996",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1000",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1004",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1008",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1012",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1016",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1020",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1024",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1028",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1032",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1036",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1040",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1044",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1048",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1052",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1056",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1060",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1064",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1068",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1072",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1076",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": 5}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1080",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1084",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1088",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1092",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1096",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1100",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1104",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1108",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1112",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1116",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1120",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1124",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1128",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1132",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1136",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1140",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1144",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1148",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1152",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1156",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1160",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1164",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1168",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1172",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1176",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1180",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1184",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"duotone\": [\".a\"]}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1188",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1192",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1196",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\"], true]");
    }

    private static void calls6(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1200",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1204",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1208",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1212",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1216",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1220",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1224",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1228",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1232",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1236",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1240",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1244",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1248",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1252",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1256",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1260",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1264",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1268",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1272",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1276",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1280",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1284",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1288",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1292",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": \".fr\", \"duotone\": \".fd\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1296",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1300",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1304",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1308",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1312",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1316",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1320",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1324",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1328",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1332",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1336",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1340",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1344",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1348",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1352",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1356",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1360",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1364",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1368",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1372",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1376",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1380",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1384",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1388",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1392",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1396",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1400",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"root\": \".r\", \"filter\": {\"root\": \"\"}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1404",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": []}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1408",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": []}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1412",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": []}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1416",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": []}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1420",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": []}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1424",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": []}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1428",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": []}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1432",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": []}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1436",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": []}}}, [\"a\"], true]");
    }

    private static void calls7(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1440",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": []}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1444",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": []}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1448",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": []}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1452",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": []}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1456",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": []}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1460",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": []}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1464",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": []}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1468",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": []}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1472",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": []}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1476",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": []}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1480",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": []}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1484",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": []}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1488",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": []}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1492",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": []}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1496",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": []}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1500",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": []}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1504",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": []}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1508",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": []}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1512",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": 5}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1516",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1520",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1524",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1528",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1532",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": 5}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1536",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1540",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1544",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".es\"}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1548",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": 5}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1552",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1556",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1560",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1564",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": 5}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1568",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": 5}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1572",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1576",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1580",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \".fs\"}}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1584",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": 5}}}}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1588",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1592",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1596",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"filter\", \"duotone\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1600",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"duotone\": {\"__experimentalSelector\": \"x\"}}}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"a\", \"b\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1604",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": 5}}}}, null, true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1608",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1612",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sel1616",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \"\"}, \"selectors\": {\"filter\": {\"root\": 5}}}}, [\"a\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele1",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"\", \"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele2",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"\", \"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele3",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele4",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele5",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"\", \"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele6",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"\", \"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele7",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"filter\", \"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele8",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"filter\", \"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele9",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"0\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele10",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"0\", \"x\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele11",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"0\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele12",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"0\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele13",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele14",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"\", \"x\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele15",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \".filter\", true]");
    }

    private static void calls8(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele16",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \".filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele17",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"filter.\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele18",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"filter.\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele19",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele20",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele21",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele22",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"root\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele23",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"root.x\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele24",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"root.x\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele25",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"x.root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele26",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"x.root\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele27",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"x\", \"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele28",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, [\"x\", \"root\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele29",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"filter.duotone\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele30",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"filter.duotone\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele31",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"0\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele32",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"selectors\": {\"root\": \".r\", \"\": {\"x\": \".ex\", \"root\": \".er\"}, \"0\": \".zero\", \"filter\": {\"duotone\": \".fd\", \"\": \".fe\"}}}}, \"0\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele33",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"\", \"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele34",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"\", \"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele35",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele36",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele37",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"\", \"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele38",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"\", \"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele39",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"filter\", \"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele40",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"filter\", \"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele41",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"0\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele42",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"0\", \"x\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele43",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"0\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele44",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"0\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele45",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele46",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"\", \"x\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele47",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \".filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele48",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \".filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele49",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"filter.\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele50",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"filter.\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele51",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele52",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele53",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele54",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"root\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele55",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"root.x\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele56",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"root.x\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele57",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"x.root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele58",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"x.root\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele59",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"x\", \"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele60",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, [\"x\", \"root\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele61",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"filter.duotone\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele62",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"filter.duotone\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele63",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"0\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele64",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".s\", \"\": {\"__experimentalSelector\": \".le\"}, \"0\": {\"__experimentalSelector\": \".l0\"}}}}, \"0\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele65",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"\", \"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele66",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"\", \"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele67",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele68",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele69",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"\", \"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele70",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"\", \"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele71",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"filter\", \"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele72",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"filter\", \"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele73",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"0\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele74",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"0\", \"x\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele75",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"0\"], true]");
    }

    private static void calls9(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele76",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"0\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele77",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele78",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"\", \"x\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele79",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \".filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele80",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \".filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele81",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"filter.\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele82",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"filter.\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele83",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele84",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele85",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele86",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"root\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele87",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"root.x\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele88",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"root.x\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele89",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"x.root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele90",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"x.root\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele91",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"x\", \"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele92",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, [\"x\", \"root\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele93",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"filter.duotone\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele94",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"filter.duotone\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele95",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"0\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele96",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"__experimentalSelector\": \".a, .b\", \"filter\": {\"__experimentalSelector\": \".x, .y\"}}}}, \"0\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele97",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"\", \"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele98",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"\", \"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele99",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele100",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele101",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"\", \"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele102",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"\", \"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele103",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"filter\", \"\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele104",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"filter\", \"\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele105",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"0\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele106",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"0\", \"x\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele107",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"0\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele108",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"0\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele109",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"\", \"x\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele110",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"\", \"x\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele111",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \".filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele112",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \".filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele113",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"filter.\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele114",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"filter.\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele115",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele116",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele117",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele118",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"root\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele119",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"root.x\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele120",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"root.x\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele121",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"x.root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele122",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"x.root\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele123",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"x\", \"root\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele124",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, [\"x\", \"root\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele125",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"filter.duotone\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele126",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"filter.duotone\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele127",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"0\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele128",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"&.x\"}}}}, \"0\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele129",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele130",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, \"root\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele131",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele132",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele133",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, \"filter.duotone\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele134",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, \"filter.duotone\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele135",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, [\"filter\"], true]");
    }

    private static void calls10(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele136",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele137",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, [\"border\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele138",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, [\"border\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele139",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, \"dimensions\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele140",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/image\"}, \"dimensions\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele141",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele142",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, \"root\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele143",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele144",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele145",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, \"filter.duotone\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele146",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, \"filter.duotone\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele147",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele148",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele149",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, [\"border\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele150",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, [\"border\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele151",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, \"dimensions\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele152",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/cover\"}, \"dimensions\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele153",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele154",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, \"root\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele155",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele156",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele157",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, \"filter.duotone\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele158",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, \"filter.duotone\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele159",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele160",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele161",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, [\"border\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele162",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, [\"border\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele163",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, \"dimensions\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele164",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"qw/duo\"}, \"dimensions\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele165",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele166",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, \"root\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele167",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele168",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele169",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, \"filter.duotone\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele170",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, \"filter.duotone\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele171",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele172",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele173",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, [\"border\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele174",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, [\"border\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele175",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, \"dimensions\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele176",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/paragraph\"}, \"dimensions\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele177",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, \"root\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele178",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, \"root\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele179",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele180",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele181",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, \"filter.duotone\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele182",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, \"filter.duotone\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele183",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele184",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele185",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, [\"border\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele186",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, [\"border\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele187",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, \"dimensions\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele188",
                "wp_get_block_css_selector",
                "[{\"$block_type\": \"core/group\"}, \"dimensions\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele189",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": true}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele190",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": true}}}}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele191",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": true}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele192",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": true}}}}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele193",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": true}}}}, \"filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele194",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": true}}}}, \"filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele195",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": false}}}}, [\"filter\"], true]");
    }

    private static void calls11(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele196",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": false}}}}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele197",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": false}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele198",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": false}}}}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele199",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": false}}}}, \"filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele200",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": false}}}}, \"filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele201",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 1.5}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele202",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 1.5}}}}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele203",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 1.5}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele204",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 1.5}}}}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele205",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 1.5}}}}, \"filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele206",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 1.5}}}}, \"filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele207",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": []}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele208",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": []}}}}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele209",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": []}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele210",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": []}}}}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele211",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": []}}}}, \"filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele212",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": []}}}}, \"filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele213",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele214",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"\"}}}}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele215",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele216",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"\"}}}}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele217",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"\"}}}}, \"filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele218",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"\"}}}}, \"filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele219",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 0}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele220",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 0}}}}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele221",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 0}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele222",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 0}}}}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele223",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 0}}}}, \"filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele224",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 0}}}}, \"filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele225",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"0\"}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele226",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"0\"}}}}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele227",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"0\"}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele228",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"0\"}}}}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele229",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"0\"}}}}, \"filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele230",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": \"0\"}}}}, \"filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele231",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 5}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele232",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 5}}}}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele233",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 5}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele234",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 5}}}}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele235",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 5}}}}, \"filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele236",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": 5}}}}, \"filter\", false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele237",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": null}}}}, [\"filter\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele238",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": null}}}}, [\"filter\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele239",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": null}}}}, [\"filter\", \"duotone\"], true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele240",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": null}}}}, [\"filter\", \"duotone\"], false]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele241",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": null}}}}, \"filter\", true]");
        call(
                cases,
                "qwclassic",
                "e3t9-selectors",
                "e3t9-sele242",
                "wp_get_block_css_selector",
                "[{\"$block_type_args\": {\"supports\": {\"filter\": {\"__experimentalSelector\": null}}}}, \"filter\", false]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg0", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\"f00\"]]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg1", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\"#f00\"]]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg2", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\"#F00\"]]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg3", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\" #f00\"]]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg4", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\"#f00 \"]]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg5", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\"#ff\"]]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg6", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\"#fff\"]]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg7", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\"#ffff\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg8",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#fffff\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg9",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#ffffff\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg10",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#fffffff\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg11",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#ffffffff\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg12",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#fffffffff\"]]");
    }

    private static void calls12(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg13",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#f008\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg14",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#ff000080\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg15",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#ff0000ff\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg16",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#ff000001\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg17",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#ff00007f\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg18",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#ff000080 \"]]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg19", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\"#gg0\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg20",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"##f00\"]]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg21", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\"#f0\"]]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg22", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\"\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg23",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0,255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg24",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0, 0, 255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg25",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb( 0 , 0 , 255 )\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg26",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0 0 255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg27",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,255,0.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg28",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,255,.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg29",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,255,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg30",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0,255,0.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg31",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg32",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0 0 255 / 0.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg33",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0 0 255 / 50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg34",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0,255 / 0.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg35",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0 0 255, 0.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg36",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(10%,20%,30%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg37",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(10%, 20, 30)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg38",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(100.5%,0,0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg39",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(300,0,0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg40",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(-5,0,0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg41",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(+5,0,0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg42",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(1.5,0,0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg43",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(.5,0,0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg44",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(5.,0,0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg45",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(1e2,0,0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg46",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"RGB(0,0,255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg47",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"Rgb(0,0,255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg48",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0,255\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg49",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0,255) \"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg50",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb (0,0,255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg51",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg52",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0,0,0,0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg53",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,0,2)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg54",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,0,-1)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg55",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,0,150%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg56",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,0,0.123456)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg57",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,0,0.125)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg58",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,0,0.005)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg59",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0  0  255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg60",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0\\t0\\t255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg61",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0,255)x\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg62",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"xrgb(0,0,255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg63",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0,255)\\n\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg64",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120deg 100% 25%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg65",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120 100% 25%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg66",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120, 100%, 25%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg67",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsla(0.5turn, 50%, 50%, .3)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg68",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(1rad,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg69",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(100grad,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg70",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(-30deg,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg71",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(720.5deg,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg72",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(1.5rad,50%,50%)\"]]");
    }

    private static void calls13(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg73",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(360,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg74",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(0,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg75",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120,100,25)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg76",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120,150%,25%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg77",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120,50%,-5%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg78",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120 50% 50% / 50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg79",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120,50%,50%,0.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg80",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsla(120,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg81",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"HSL(120,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg82",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120DEG,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg83",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(0.25turn 50% 50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg84",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(45.7,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg85",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(-0.5,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg86",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(359.9,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg87",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(1e2,50%,50%)\"]]");
        call(cases, "qwclassic", "e3t9-svg", "e3t9-svg88", "qw_supports_duotone_svg", "[\"wp-duotone-x\", [\"red\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg89",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"transparent\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg90",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"currentColor\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg91",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"inherit\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg92",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"var(--x)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg93",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(50.5%,0%,0%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg94",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(100%,0%,0%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg95",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(101%,0%,0%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg96",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(99.9%,0%,0%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg97",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0.5%,0%,0%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg98",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(100.5%,0%,0%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg99",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(100.5%,0,0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg100",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(10%,20%,30)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg101",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#f00\\n\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg102",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#f00\\n\\n\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg103",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0,255)\\n\\n\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg104",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,0,0.5%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg105",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,0,50.5%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg106",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(0,0,0,+.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg107",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0,255 )\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg108",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0,255,)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg109",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0 0 255/0.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg110",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0 0 255 /0.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg111",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0 0 255 / .5 )\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg112",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0 0 255 0.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg113",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0,0 ,255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg114",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(0 , 0 , 255)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg115",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120 , 50% , 50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg116",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120deg,50.5%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg117",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120 deg,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg118",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(+120,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg119",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120,+50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg120",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(1turn,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg121",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(2.5turn,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg122",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(-1turn,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg123",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(400grad,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg124",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(6.2832rad,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg125",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120,0%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg126",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120,100%,100%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg127",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120,100%,0%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg128",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120,50%,50%,50%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg129",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120,50%,50% / 0.5)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg130",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(120,50%,50%,-1)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg131",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(90,33%,67%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg132",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(200,77.7%,12.3%)\"]]");
    }

    private static void calls14(List<RecordedRenderCase> cases) {
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg133",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(300 10% 90%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg134",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(15,60%,40%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg135",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(250,60%,40%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg136",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(359,60%,40%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg137",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"hsl(180,60%,40%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg138",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#ABCDEF\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg139",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#abc8\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg140",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"#AbC\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg141",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(255,255,255,1)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg142",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgba(255,255,255,1.0)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg143",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(127.5,63.75,31.875)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg144",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(33%,66%,99%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svg145",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-x\", [\"rgb(1%,1%,1%)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svgl0",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-\\\"<id>&'\", [\"#7f7f7f\", \"#000\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svgl1",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-\\\"<id>&'\", [\"#ffffff80\", \"rgb(10% 20% 30% / 40%)\", \"hsla(0.5turn, 50%, 50%, .3)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svgl2",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-\\\"<id>&'\", [\"#12345\", \"#1234567\", \"rgb(10%, 20, 30)\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svgl3",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-\\\"<id>&'\", []]");
        call(
                cases,
                "qwclassic",
                "e3t9-svg",
                "e3t9-svgl4",
                "qw_supports_duotone_svg",
                "[\"wp-duotone-\\\"<id>&'\", [\"red\", \"#fff\", \"bad\", \"#000\"]]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig0",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"color\": {\"__experimentalDuotone\": \"> img\"}}}, {\"supports\": {\"color\": {\"__experimentalDuotone\": \"> img\"}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig1",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"color\": {\"__experimentalDuotone\": \"0\"}}}, {\"supports\": {\"color\": {\"__experimentalDuotone\": \"0\"}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig2",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"color\": {\"__experimentalDuotone\": null}}}, {\"supports\": {\"color\": {\"__experimentalDuotone\": null}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig3",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"filter\": {\"duotone\": false}, \"color\": {\"__experimentalDuotone\": true}}}, {\"supports\": {\"filter\": {\"duotone\": false}, \"color\": {\"__experimentalDuotone\": true}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig4",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"filter\": {\"duotone\": null}, \"color\": {\"__experimentalDuotone\": true}}}, {\"supports\": {\"filter\": {\"duotone\": null}, \"color\": {\"__experimentalDuotone\": true}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig5",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"filter\": \"x\", \"color\": {\"__experimentalDuotone\": true}}}, {\"supports\": {\"filter\": \"x\", \"color\": {\"__experimentalDuotone\": true}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig6",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"color\": \"abc\"}}, {\"supports\": {\"color\": \"abc\"}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig7",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"color\": {\"__experimentalDuotone\": []}}}, {\"supports\": {\"color\": {\"__experimentalDuotone\": []}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig8",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"filter\": [], \"color\": {\"__experimentalDuotone\": {\"a\": 1}}}}, {\"supports\": {\"filter\": [], \"color\": {\"__experimentalDuotone\": {\"a\": 1}}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig9",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"color\": {\"__experimentalDuotone\": 0.0}}}, {\"supports\": {\"color\": {\"__experimentalDuotone\": 0.0}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig10",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"filter\": {\"duotone\": \"x\"}, \"color\": {\"__experimentalDuotone\": true}}}, {\"supports\": {\"filter\": {\"duotone\": \"x\"}, \"color\": {\"__experimentalDuotone\": true}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig11",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"filter\": [5], \"color\": {\"__experimentalDuotone\": \"x\"}}}, {\"supports\": {\"filter\": [5], \"color\": {\"__experimentalDuotone\": \"x\"}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig12",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"color\": {\"__experimentalDuotone\": \"\"}}}, {\"supports\": {\"color\": {\"__experimentalDuotone\": \"\"}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig13",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"color\": {\"__experimentalDuotone\": false}}}, {\"supports\": {\"color\": {\"__experimentalDuotone\": false}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig14",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"color\": [1], \"x\": 2}}, {\"supports\": {\"color\": [1], \"x\": 2}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig15",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"filter\": {\"a\": 1, \"duotone\": null, \"b\": 2}, \"color\": {\"__experimentalDuotone\": 1}}}, {\"supports\": {\"filter\": {\"a\": 1, \"duotone\": null, \"b\": 2}, \"color\": {\"__experimentalDuotone\": 1}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig16",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"filter\": {\"a\": 1}, \"color\": {\"__experimentalDuotone\": \"0.0\"}}}, {\"supports\": {\"filter\": {\"a\": 1}, \"color\": {\"__experimentalDuotone\": \"0.0\"}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig17",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"filter\": 5, \"color\": {\"__experimentalDuotone\": \" \"}}}, {\"supports\": {\"filter\": 5, \"color\": {\"__experimentalDuotone\": \" \"}}}]");
        call(
                cases,
                "qwclassic",
                "e3t9-migrate",
                "e3t9-mig18",
                "WP_Duotone::migrate_experimental_duotone_support_flag",
                "[{\"supports\": {\"filter\": true, \"color\": {\"__experimentalDuotone\": 1}}}, {\"supports\": {\"filter\": true, \"color\": {\"__experimentalDuotone\": 1}}}]");
        call(
                cases,
                "twentytwentyfive",
                "e3t9-editor-twentytwentyfive",
                "e3t9-ed0-twentytwentyfive",
                "WP_Duotone::add_editor_settings",
                "[[]]");
        call(
                cases,
                "twentytwentyfive",
                "e3t9-editor-twentytwentyfive",
                "e3t9-ed1-twentytwentyfive",
                "WP_Duotone::add_editor_settings",
                "[{\"styles\": [{\"css\": \"x\"}], \"other\": 1}]");
        call(
                cases,
                "qwclassic",
                "e3t9-editor-qwclassic",
                "e3t9-ed0-qwclassic",
                "WP_Duotone::add_editor_settings",
                "[[]]");
        call(
                cases,
                "qwclassic",
                "e3t9-editor-qwclassic",
                "e3t9-ed1-qwclassic",
                "WP_Duotone::add_editor_settings",
                "[{\"styles\": [{\"css\": \"x\"}], \"other\": 1}]");
        call(cases, "block", "e3t9-editor-block", "e3t9-ed0-block", "WP_Duotone::add_editor_settings", "[[]]");
        call(
                cases,
                "block",
                "e3t9-editor-block",
                "e3t9-ed1-block",
                "WP_Duotone::add_editor_settings",
                "[{\"styles\": [{\"css\": \"x\"}], \"other\": 1}]");
        call(cases, "classic", "e3t9-editor-classic", "e3t9-ed0-classic", "WP_Duotone::add_editor_settings", "[[]]");
        call(
                cases,
                "classic",
                "e3t9-editor-classic",
                "e3t9-ed1-classic",
                "WP_Duotone::add_editor_settings",
                "[{\"styles\": [{\"css\": \"x\"}], \"other\": 1}]");
    }

    private static void calls(List<RecordedRenderCase> cases) {
        calls1(cases);
        calls2(cases);
        calls3(cases);
        calls4(cases);
        calls5(cases);
        calls6(cases);
        calls7(cases);
        calls8(cases);
        calls9(cases);
        calls10(cases);
        calls11(cases);
        calls12(cases);
        calls13(cases);
        calls14(cases);
    }

    private static void render(List<RecordedRenderCase> cases, String theme, String request, String id, String in) {
        cases.add(new RecordedRenderCase(id, request, ReaderCases.RENDER, object(in), null, true, theme));
    }

    private static void call(
            List<RecordedRenderCase> cases, String theme, String request, String id, String fn, String args) {
        ObjectNode input = OracleJson.MAPPER.createObjectNode();
        input.put("fn", fn);
        input.set("args", (ArrayNode) json(args));
        cases.add(new RecordedRenderCase(id, request, ReaderCases.CALL, input, null, true, theme));
    }

    private static ObjectNode object(String text) {
        return (ObjectNode) json(text);
    }

    private static JsonNode json(String text) {
        try {
            return OracleJson.MAPPER.readTree(text);
        } catch (IOException e) {
            throw new IllegalArgumentException(text, e);
        }
    }
}
