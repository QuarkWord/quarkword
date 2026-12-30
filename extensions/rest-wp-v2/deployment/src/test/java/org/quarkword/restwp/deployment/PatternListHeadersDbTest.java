package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternProvider;
import org.quarkword.blocks.HeaderList;

/**
 * The list properties of block patterns whose headers left gaps, as WordPress 7.1.3's block patterns route prints the
 * same theme pattern files: a list whose keys are not 0 to n-1 prints as an object keyed by its keys, old category
 * names answered by their new ones in place; a nested pattern's metadata keeps its categories as registered, keys
 * kept; a header whose pieces were all dropped prints {@code []}.
 */
class PatternListHeadersDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(PatternListHeadersDbTest.class, HeaderPatterns.class);

    /** WordPress's answer for the four theme patterns, as an administrator. */
    private static final String PRINTED =
            "[{\"name\":\"qwlistpat\\/empties\",\"title\":\"Empties\",\"content\":\"<!-- wp:paragraph -->"
                    + "<p>empties<\\/p><!-- \\/wp:paragraph -->\\n\",\"description\":\"\",\"categories\":[],\"keywo"
                    + "rds\":[],\"block_types\":[],\"post_types\":[],\"template_types\":[\"00\"]},{\"name\":\"qwlis"
                    + "tpat\\/gaps\",\"title\":\"Gaps\",\"content\":\"<!-- wp:group {\\\"layout\\\":{\\\"type\\\":"
                    + "\\\"constrained\\\"}} --><div class=\\\"wp-block-group\\\"><!-- wp:paragraph --><p>gaps<\\/p"
                    + "><!-- \\/wp:paragraph --><\\/div><!-- \\/wp:group -->\\n\",\"description\":\"\",\"inserter\""
                    + ":false,\"categories\":{\"0\":\"a\",\"2\":\"b\"}},{\"name\":\"qwlistpat\\/outer\",\"title\":"
                    + "\"Outer\",\"content\":\"<!-- wp:group {\\\"layout\\\":{\\\"type\\\":\\\"constrained\\\"},\\"
                    + "\"metadata\\\":{\\\"patternName\\\":\\\"qwlistpat\\/gaps\\\",\\\"name\\\":\\\"Gaps\\\",\\\"c"
                    + "ategories\\\":{\\\"0\\\":\\\"a\\\",\\\"2\\\":\\\"b\\\"}}} --><div class=\\\"wp-block-group\\"
                    + "\"><!-- wp:paragraph --><p>gaps<\\/p><!-- \\/wp:paragraph --><\\/div><!-- \\/wp:group --><!-"
                    + "- wp:group {\\\"layout\\\":{\\\"type\\\":\\\"constrained\\\"},\\\"metadata\\\":{\\\"patternN"
                    + "ame\\\":\\\"qwlistpat\\/renamed\\\",\\\"name\\\":\\\"Renamed\\\",\\\"categories\\\":{\\\"0\\"
                    + "\":\\\"buttons\\\",\\\"2\\\":\\\"query\\\",\\\"3\\\":\\\"columns\\\"}}} --><div class=\\\"wp"
                    + "-block-group\\\"><!-- wp:paragraph --><p>renamed<\\/p><!-- \\/wp:paragraph --><\\/div><!-- "
                    + "\\/wp:group -->\\n\",\"description\":\"\",\"categories\":[\"c\"]},{\"name\":\"qwlistpat\\/re"
                    + "named\",\"title\":\"Renamed\",\"content\":\"<!-- wp:group {\\\"layout\\\":{\\\"type\\\":\\\""
                    + "constrained\\\"}} --><div class=\\\"wp-block-group\\\"><!-- wp:paragraph --><p>renamed<\\/p>"
                    + "<!-- \\/wp:paragraph --><\\/div><!-- \\/wp:group -->\\n\",\"description\":\"\",\"categories"
                    + "\":{\"0\":\"call-to-action\",\"2\":\"posts\",\"3\":\"text\"},\"keywords\":{\"0\":\"a\",\"3\""
                    + ":\"b\"}}]";

    private static final String GROUP = "<!-- wp:group {\"layout\":{\"type\":\"constrained\"}} -->"
            + "<div class=\"wp-block-group\"><!-- wp:paragraph --><p>%s</p><!-- /wp:paragraph --></div>"
            + "<!-- /wp:group -->\n";

    /**
     * The patterns as a theme's pattern files register them (header lists with their keys, empty descriptions,
     * markup ending with the file's line end), in file name order.
     */
    @ApplicationScoped
    public static class HeaderPatterns implements BlockPatternProvider {

        @Override
        public List<BlockPattern> patterns() {
            return List.of(
                    BlockPattern.builder(
                                    "qwlistpat/empties",
                                    "Empties",
                                    "<!-- wp:paragraph --><p>empties</p><!-- /wp:paragraph -->\n")
                            .description("")
                            .categories(List.of())
                            .keywords(List.of())
                            .blockTypes(List.of())
                            .postTypes(List.of())
                            .templateTypes(List.of("00"))
                            .build(),
                    BlockPattern.builder("qwlistpat/gaps", "Gaps", GROUP.formatted("gaps"))
                            .description("")
                            .inserter(false)
                            .categories(new HeaderList(List.of("a", "b"), List.of(0, 2)))
                            .build(),
                    BlockPattern.builder(
                                    "qwlistpat/outer",
                                    "Outer",
                                    "<!-- wp:pattern {\"slug\":\"qwlistpat/gaps\"} /-->"
                                            + "<!-- wp:pattern {\"slug\":\"qwlistpat/renamed\"} /-->\n")
                            .description("")
                            .categories(List.of("c"))
                            .build(),
                    BlockPattern.builder("qwlistpat/renamed", "Renamed", GROUP.formatted("renamed"))
                            .description("")
                            .categories(new HeaderList(List.of("buttons", "query", "columns"), List.of(0, 2, 3)))
                            .keywords(new HeaderList(List.of("a", "b"), List.of(0, 3)))
                            .build());
        }
    }

    @Test
    void listsWithGapsPrintAsWordPressPrintsThem() {
        AgroalDataSource data = Jdbc.dataSource();
        long administrator = TestData.memberOfMain(data, "administrator").value();
        String printed = Http.as("test-" + administrator)
                .get("/wp-json/wp/v2/block-patterns/patterns")
                .then()
                .statusCode(200)
                .extract()
                .asString();
        assertThat(printed).isEqualTo(PRINTED);
    }
}
