package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.builder.BuildContext;
import io.quarkus.builder.BuildStep;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.core.deployment.spi.TaxonomyBuildItem;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * {@code core/tag-cloud} on both databases, on the list blocks' site, with what WordPress 7.1.3 writes for the same
 * blocks, values and requests. Term ids are written {@code {key}} (the list site's keys, else the term's slug) and the
 * home URL {@code {home}}.
 */
class TagCloudDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
                    TagCloudDbTest.class,
                    CoreRenders.class,
                    TestMainQueries.class,
                    PostFixtures.class,
                    PostFixtures.Provisioner.class,
                    Jdbc.class,
                    Bounded.class)
            .addBuildChainCustomizer(chain -> chain.addBuildStep(new BuildStep() {
                        @Override
                        public void execute(BuildContext context) {
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("genre", List.of("post"))
                                    .hierarchical(true)
                                    .labels(Map.of("name", "Genres"))
                                    .build()));
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("mood", List.of("post"))
                                    .build()));
                            // neither public nor publicly queryable nor shown in REST
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("secret", List.of("post"))
                                    .hierarchical(true)
                                    .publicly(false)
                                    .publiclyQueryable(false)
                                    .showInRest(false)
                                    .build()));
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("novar", List.of("post"))
                                    .noQueryVar()
                                    .build()));
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("withvar", List.of("post"))
                                    .queryVar("wv")
                                    .build()));
                        }
                    })
                    .produces(TaxonomyBuildItem.class)
                    .build());

    private static final String PLACEHOLDER = "There&#8217;s no content to show here yet.";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    PostFixtures.ListSite site;

    /** Term ids by key: the list site's, {@code unc} (Uncategorized), {@code aside} and the terms a test adds. */
    Map<String, Long> ids;

    String home;

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
        ids = new LinkedHashMap<>();
        site.terms().forEach((key, term) -> ids.put(key, term.id().value()));
        ids.put("unc", termId("category", "uncategorized"));
        ids.put("aside", termId("post_format", "post-format-aside"));
        home = CoreRenders.inRequest(scope -> links.home()).html();
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void defaultsCountsAndEms() {
        // php: by name, sized by count from 8pt to 22pt; counts inside the links and a unit from smallestFontSize
        assertThat(
                        render(
                                home(),
                                "<!-- wp:tag-cloud {} /--><!-- wp:tag-cloud {\"showTagCounts\":true,\"smallestFontSize\":\"1em\",\"largestFontSize\":\"2.5em\"} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p><p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 2.5em;\" aria-label=\"Cars (3 items)\">Cars<span class=\"tag-link-count\"> (3)</span></a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1em;\" aria-label=\"Food (1 item)\">Food<span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 1.9em;\" aria-label=\"Paint (2 items)\">Paint<span class=\"tag-link-count\"> (2)</span></a></p>"));
    }

    @Test
    void theNumberOfTagsAsTheBlockTypeAndPhpReadIt() throws Exception {
        twelveTags();
        // php: the most used first, then by name; values outside 1 to 100 or not numbers are dropped (45)
        assertThat(
                        render(
                                home(),
                                "[\"1e1\"]<!-- wp:tag-cloud {\"numberOfTags\":\"1e1\"} /-->[\" 7\"]<!-- wp:tag-cloud {\"numberOfTags\":\" 7\"} /-->[\"7abc\"]<!-- wp:tag-cloud {\"numberOfTags\":\"7abc\"} /-->[\"7 \"]<!-- wp:tag-cloud {\"numberOfTags\":\"7 \"} /-->[\"0x1A\"]<!-- wp:tag-cloud {\"numberOfTags\":\"0x1A\"} /-->[\"012\"]<!-- wp:tag-cloud {\"numberOfTags\":\"012\"} /-->[-0]<!-- wp:tag-cloud {\"numberOfTags\":-0} /-->[0]<!-- wp:tag-cloud {\"numberOfTags\":0} /-->[1]<!-- wp:tag-cloud {\"numberOfTags\":1} /-->[2]<!-- wp:tag-cloud {\"numberOfTags\":2} /-->[1.0]<!-- wp:tag-cloud {\"numberOfTags\":1.0} /-->[100]<!-- wp:tag-cloud {\"numberOfTags\":100} /-->[101]<!-- wp:tag-cloud {\"numberOfTags\":101} /-->[-1]<!-- wp:tag-cloud {\"numberOfTags\":-1} /-->[\"5\"]<!-- wp:tag-cloud {\"numberOfTags\":\"5\"} /-->[\"100\"]<!-- wp:tag-cloud {\"numberOfTags\":\"100\"} /-->[\"101\"]<!-- wp:tag-cloud {\"numberOfTags\":\"101\"} /-->[\"0\"]<!-- wp:tag-cloud {\"numberOfTags\":\"0\"} /-->[\"\"]<!-- wp:tag-cloud {\"numberOfTags\":\"\"} /-->[true]<!-- wp:tag-cloud {\"numberOfTags\":true} /-->[false]<!-- wp:tag-cloud {\"numberOfTags\":false} /-->[1e400]<!-- wp:tag-cloud {\"numberOfTags\":1e400} /-->[9223372036854775807]<!-- wp:tag-cloud {\"numberOfTags\":9223372036854775807} /-->[[]]<!-- wp:tag-cloud {\"numberOfTags\":[]} /-->[{}]<!-- wp:tag-cloud {\"numberOfTags\":{}} /-->[null]<!-- wp:tag-cloud {\"numberOfTags\":null} /-->[\"\\u00007\"]<!-- wp:tag-cloud {\"numberOfTags\":\"\\u00007\"} /-->[\"7\\u0000\"]<!-- wp:tag-cloud {\"numberOfTags\":\"7\\u0000\"} /-->"))
                .isEqualTo(
                        x(
                                "[\"1e1\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-3\" style=\"font-size: 12.666666666667pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-4\" style=\"font-size: 12.666666666667pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-5\" style=\"font-size: 12.666666666667pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-6\" style=\"font-size: 17.333333333333pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-7\" style=\"font-size: 17.333333333333pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-8\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-9\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-10\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a></p>[\" 7\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-3\" style=\"font-size: 15pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-4\" style=\"font-size: 15pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-5\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-6\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-7\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a></p>[\"7abc\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"7 \"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-3\" style=\"font-size: 15pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-4\" style=\"font-size: 15pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-5\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-6\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-7\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a></p>[\"0x1A\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"012\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-3\" style=\"font-size: 11.5pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-4\" style=\"font-size: 11.5pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-5\" style=\"font-size: 15pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-6\" style=\"font-size: 15pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-7\" style=\"font-size: 15pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-8\" style=\"font-size: 18.5pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-9\" style=\"font-size: 18.5pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-10\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-11\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a></p>[-0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"n12 (112 items)\">n12</a></p>[2]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"n12 (112 items)\">n12</a></p>[1.0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"n12 (112 items)\">n12</a></p>[100]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[101]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[-1]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"5\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-3\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-4\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-5\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a></p>[\"100\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"101\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"0\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[true]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[false]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1e400]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[9223372036854775807]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[[]]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[null]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"\\u00007\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"7\\u0000\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        // php: fractions are cut, where PHP warns about the lost precision
        assertThat(render(home(), "<!-- wp:tag-cloud {\"numberOfTags\":\"3.7\"} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-3\" style=\"font-size: 8pt;\" aria-label=\"n12 (112 items)\">n12</a></p>"));
        assertThat(render(home(), "<!-- wp:tag-cloud {\"numberOfTags\":2.5} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"n12 (112 items)\">n12</a></p>"));
        assertThat(render(home(), "<!-- wp:tag-cloud {\"numberOfTags\":99.9} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
    }

    @Test
    void showTagCountsAsTheBlockTypeAndPhpReadIt() {
        // php: booleans and their texts pass ("false" shows the counts), anything else is dropped
        assertThat(
                        render(
                                home(),
                                "[\"3.7\"]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":\"3.7\"} /-->[\"1e1\"]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":\"1e1\"} /-->[\" 7\"]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":\" 7\"} /-->[\"7abc\"]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":\"7abc\"} /-->[-0]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":-0} /-->[9223372036854775807]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":9223372036854775807} /-->[9223372036854775808]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":9223372036854775808} /-->[1e400]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":1e400} /-->[true]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":true} /-->[false]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":false} /-->[\"true\"]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":\"true\"} /-->[\"false\"]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":\"false\"} /-->[\"1\"]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":\"1\"} /-->[\"0\"]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":\"0\"} /-->[\"\"]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":\"\"} /-->[1]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":1} /-->[0]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":0} /-->[2]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":2} /-->[0.0]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":0.0} /-->[1.0]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":1.0} /-->[2.5]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":2.5} /-->[-1]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":-1} /-->[100]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":100} /-->[101]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":101} /-->[\"5\"]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":\"5\"} /-->[[]]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":[]} /-->[[1]]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":[1]} /-->[{}]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":{}} /-->[{\"a\":1}]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":{\"a\":1}} /-->[null]<!-- wp:tag-cloud {\"numberOfTags\":1,\"showTagCounts\":null} /-->"))
                .isEqualTo(
                        x(
                                "[\"3.7\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[\"1e1\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[\" 7\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[\"7abc\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[-0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[9223372036854775807]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[9223372036854775808]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[1e400]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[true]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars<span class=\"tag-link-count\"> (3)</span></a></p>[false]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[\"true\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars<span class=\"tag-link-count\"> (3)</span></a></p>[\"false\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars<span class=\"tag-link-count\"> (3)</span></a></p>[\"1\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars<span class=\"tag-link-count\"> (3)</span></a></p>[\"0\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[\"\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[1]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars<span class=\"tag-link-count\"> (3)</span></a></p>[0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[2]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[0.0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[1.0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[2.5]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[-1]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[100]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[101]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[\"5\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[[]]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[[1]]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[{}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[{\"a\":1}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>[null]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>"));
    }

    @Test
    void fontSizesAsTheBlockTypeAndPhpReadThem() {
        // php: texts only, each PHP's float; the unit only from a smallestFontSize of digits and letters
        assertThat(
                        render(
                                home(),
                                "[\"3.7\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"3.7\"} /-->[\"1e1\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"1e1\"} /-->[\" 7\"]<!-- wp:tag-cloud {\"smallestFontSize\":\" 7\"} /-->[\"7abc\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"7abc\"} /-->[-0]<!-- wp:tag-cloud {\"smallestFontSize\":-0} /-->[9223372036854775807]<!-- wp:tag-cloud {\"smallestFontSize\":9223372036854775807} /-->[9223372036854775808]<!-- wp:tag-cloud {\"smallestFontSize\":9223372036854775808} /-->[1e400]<!-- wp:tag-cloud {\"smallestFontSize\":1e400} /-->[true]<!-- wp:tag-cloud {\"smallestFontSize\":true} /-->[false]<!-- wp:tag-cloud {\"smallestFontSize\":false} /-->[\"true\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"true\"} /-->[\"false\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"false\"} /-->[\"1\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"1\"} /-->[\"0\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"0\"} /-->[\"\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"\"} /-->[1]<!-- wp:tag-cloud {\"smallestFontSize\":1} /-->[0]<!-- wp:tag-cloud {\"smallestFontSize\":0} /-->[2]<!-- wp:tag-cloud {\"smallestFontSize\":2} /-->[0.0]<!-- wp:tag-cloud {\"smallestFontSize\":0.0} /-->[1.0]<!-- wp:tag-cloud {\"smallestFontSize\":1.0} /-->[2.5]<!-- wp:tag-cloud {\"smallestFontSize\":2.5} /-->[-1]<!-- wp:tag-cloud {\"smallestFontSize\":-1} /-->[100]<!-- wp:tag-cloud {\"smallestFontSize\":100} /-->[101]<!-- wp:tag-cloud {\"smallestFontSize\":101} /-->[\"5\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"5\"} /-->[[]]<!-- wp:tag-cloud {\"smallestFontSize\":[]} /-->[[1]]<!-- wp:tag-cloud {\"smallestFontSize\":[1]} /-->[{}]<!-- wp:tag-cloud {\"smallestFontSize\":{}} /-->[{\"a\":1}]<!-- wp:tag-cloud {\"smallestFontSize\":{\"a\":1}} /-->[null]<!-- wp:tag-cloud {\"smallestFontSize\":null} /-->"))
                .isEqualTo(
                        x(
                                "[\"3.7\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 3.7pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 14.68pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"1e1\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\" 7\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 7pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"7abc\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22abc;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 7abc;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16abc;\" aria-label=\"Paint (2 items)\">Paint</a></p>[-0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[9223372036854775807]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[9223372036854775808]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1e400]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[true]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[false]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"true\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"false\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"1\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"0\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[2]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[0.0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1.0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[2.5]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[-1]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[100]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[101]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"5\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 5pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 15.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[[]]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[[1]]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{\"a\":1}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[null]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        assertThat(
                        render(
                                home(),
                                "[\"3.7\"]<!-- wp:tag-cloud {\"largestFontSize\":\"3.7\"} /-->[\"1e1\"]<!-- wp:tag-cloud {\"largestFontSize\":\"1e1\"} /-->[\" 7\"]<!-- wp:tag-cloud {\"largestFontSize\":\" 7\"} /-->[\"7abc\"]<!-- wp:tag-cloud {\"largestFontSize\":\"7abc\"} /-->[-0]<!-- wp:tag-cloud {\"largestFontSize\":-0} /-->[9223372036854775807]<!-- wp:tag-cloud {\"largestFontSize\":9223372036854775807} /-->[9223372036854775808]<!-- wp:tag-cloud {\"largestFontSize\":9223372036854775808} /-->[1e400]<!-- wp:tag-cloud {\"largestFontSize\":1e400} /-->[true]<!-- wp:tag-cloud {\"largestFontSize\":true} /-->[false]<!-- wp:tag-cloud {\"largestFontSize\":false} /-->[\"true\"]<!-- wp:tag-cloud {\"largestFontSize\":\"true\"} /-->[\"false\"]<!-- wp:tag-cloud {\"largestFontSize\":\"false\"} /-->[\"1\"]<!-- wp:tag-cloud {\"largestFontSize\":\"1\"} /-->[\"0\"]<!-- wp:tag-cloud {\"largestFontSize\":\"0\"} /-->[\"\"]<!-- wp:tag-cloud {\"largestFontSize\":\"\"} /-->[1]<!-- wp:tag-cloud {\"largestFontSize\":1} /-->[0]<!-- wp:tag-cloud {\"largestFontSize\":0} /-->[2]<!-- wp:tag-cloud {\"largestFontSize\":2} /-->[0.0]<!-- wp:tag-cloud {\"largestFontSize\":0.0} /-->[1.0]<!-- wp:tag-cloud {\"largestFontSize\":1.0} /-->[2.5]<!-- wp:tag-cloud {\"largestFontSize\":2.5} /-->[-1]<!-- wp:tag-cloud {\"largestFontSize\":-1} /-->[100]<!-- wp:tag-cloud {\"largestFontSize\":100} /-->[101]<!-- wp:tag-cloud {\"largestFontSize\":101} /-->[\"5\"]<!-- wp:tag-cloud {\"largestFontSize\":\"5\"} /-->[[]]<!-- wp:tag-cloud {\"largestFontSize\":[]} /-->[[1]]<!-- wp:tag-cloud {\"largestFontSize\":[1]} /-->[{}]<!-- wp:tag-cloud {\"largestFontSize\":{}} /-->[{\"a\":1}]<!-- wp:tag-cloud {\"largestFontSize\":{\"a\":1}} /-->[null]<!-- wp:tag-cloud {\"largestFontSize\":null} /-->"))
                .isEqualTo(
                        x(
                                "[\"3.7\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 9pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 8.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"1e1\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 9.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\" 7\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 9pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 8.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"7abc\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 9pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 8.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[-0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[9223372036854775807]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[9223372036854775808]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1e400]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[true]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[false]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"true\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 9pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 8.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"false\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 9pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 8.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"1\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 9pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 8.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"0\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 9pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 8.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 9pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 8.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[2]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[0.0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1.0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[2.5]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[-1]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[100]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[101]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"5\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 9pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 8.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[[]]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[[1]]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{\"a\":1}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[null]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        assertThat(
                        render(
                                home(),
                                "[\"10px\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10px\"} /-->[\"1EM\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"1EM\"} /-->[\"1.5rem\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"1.5rem\"} /-->[\"50%\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"50%\"} /-->[\"12pt\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"12pt\"} /-->[\"1.5.2em\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"1.5.2em\"} /-->[\".5em\"]<!-- wp:tag-cloud {\"smallestFontSize\":\".5em\"} /-->[\"5.em\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"5.em\"} /-->[\"-1em\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"-1em\"} /-->[\"+1em\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"+1em\"} /-->[\"1e1em\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"1e1em\"} /-->[\"10 px\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10 px\"} /-->[\" 10px\"]<!-- wp:tag-cloud {\"smallestFontSize\":\" 10px\"} /-->[\"10px \"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10px \"} /-->[\"10px\\n\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10px\\n\"} /-->[\"10px\\n\\n\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10px\\n\\n\"} /-->[\"10px;color:red\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10px;color:red\"} /-->[\"10\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10\"} /-->[\"\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"\"} /-->[\"px\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"px\"} /-->[\"10p-x\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10p-x\"} /-->[\"10vw\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10vw\"} /-->[\"10\u00e4\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10\u00e4\"} /-->[\"\uff11\uff10px\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"\uff11\uff10px\"} /-->[\"10Px\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10Px\"} /-->[\"10_px\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"10_px\"} /-->[\"0px\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"0px\"} /-->[\"0\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"0\"} /-->[\"1e400px\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"1e400px\"} /-->[\"-1e400\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"-1e400\"} /-->[\"9.99999999999999999px\"]<!-- wp:tag-cloud {\"smallestFontSize\":\"9.99999999999999999px\"} /-->"))
                .isEqualTo(
                        x(
                                "[\"10px\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22px;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10px;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2px;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"1EM\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22EM;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1EM;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.6EM;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"1.5rem\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22rem;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1.5rem;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.8rem;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"50%\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 51%;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 50%;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 50.6%;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"12pt\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 12pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 18pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"1.5.2em\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22em;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1.5em;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.8em;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\".5em\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22em;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0.5em;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.4em;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"5.em\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22em;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 5em;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 15.2em;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"-1em\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: -1pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 12.8pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"+1em\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"1e1em\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"10 px\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\" 10px\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"10px \"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"10px\\n\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22px;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10px;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2px;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"10px\\n\\n\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"10px;color:red\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"10\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"px\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"10p-x\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"10vw\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22vw;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10vw;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2vw;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"10\u00e4\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"\uff11\uff10px\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"10Px\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22Px;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10Px;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2Px;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"10_px\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"0px\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22px;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0px;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.2px;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"0\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"1e400px\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: INFpt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: INFpt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: INFpt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"-1e400\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: NANpt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: NANpt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: NANpt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"9.99999999999999999px\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22px;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10px;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2px;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
    }

    @Test
    void sizesAreWrittenAsPhpWritesFloats() throws Exception {
        // php: equal sizes, a largest below the smallest, decimals, infinities and exponents
        assertThat(
                        render(
                                home(),
                                "[10pt|10pt]<!-- wp:tag-cloud {\"smallestFontSize\":\"10pt\",\"largestFontSize\":\"10pt\"} /-->[22pt|8pt]<!-- wp:tag-cloud {\"smallestFontSize\":\"22pt\",\"largestFontSize\":\"8pt\"} /-->[8.5pt|22.25pt]<!-- wp:tag-cloud {\"smallestFontSize\":\"8.5pt\",\"largestFontSize\":\"22.25pt\"} /-->[1px|2px]<!-- wp:tag-cloud {\"smallestFontSize\":\"1px\",\"largestFontSize\":\"2px\"} /-->[0.1em|0.3em]<!-- wp:tag-cloud {\"smallestFontSize\":\"0.1em\",\"largestFontSize\":\"0.3em\"} /-->[1em|1e400]<!-- wp:tag-cloud {\"smallestFontSize\":\"1em\",\"largestFontSize\":\"1e400\"} /-->[1e400em|1e400]<!-- wp:tag-cloud {\"smallestFontSize\":\"1e400em\",\"largestFontSize\":\"1e400\"} /-->[-1e400em|1e400]<!-- wp:tag-cloud {\"smallestFontSize\":\"-1e400em\",\"largestFontSize\":\"1e400\"} /-->[1e400em|1]<!-- wp:tag-cloud {\"smallestFontSize\":\"1e400em\",\"largestFontSize\":\"1\"} /-->[3pt|1e20]<!-- wp:tag-cloud {\"smallestFontSize\":\"3pt\",\"largestFontSize\":\"1e20\"} /-->[1e-7pt|2e-7]<!-- wp:tag-cloud {\"smallestFontSize\":\"1e-7pt\",\"largestFontSize\":\"2e-7\"} /-->[100%|200%]<!-- wp:tag-cloud {\"smallestFontSize\":\"100%\",\"largestFontSize\":\"200%\"} /-->[0|0]<!-- wp:tag-cloud {\"smallestFontSize\":\"0\",\"largestFontSize\":\"0\"} /-->[abc|abc]<!-- wp:tag-cloud {\"smallestFontSize\":\"abc\",\"largestFontSize\":\"abc\"} /-->[1,5em|2,5]<!-- wp:tag-cloud {\"smallestFontSize\":\"1,5em\",\"largestFontSize\":\"2,5\"} /-->"))
                .isEqualTo(
                        x(
                                "[10pt|10pt]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 10pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[22pt|8pt]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 23pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 22pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 22.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[8.5pt|22.25pt]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22.25pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8.5pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.75pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1px|2px]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 2px;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1px;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 1.6px;\" aria-label=\"Paint (2 items)\">Paint</a></p>[0.1em|0.3em]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 0.3em;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0.1em;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 0.22em;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1em|1e400]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: INFem;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: NANem;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: INFem;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1e400em|1e400]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: NANpt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: NANpt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: NANpt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[-1e400em|1e400]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: NANpt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: NANpt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: NANpt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1e400em|1]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: INFpt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: INFpt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: INFpt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[3pt|1e20]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 1.0E+20pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 3pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 6.0E+19pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1e-7pt|2e-7]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 2.0E-7pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1.0E-7pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 1.6E-7pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[100%|200%]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 200%;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 100%;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 160%;\" aria-label=\"Paint (2 items)\">Paint</a></p>[0|0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 0pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 0pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[abc|abc]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 0pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 0pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1,5em|2,5]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 2pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 1.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        twelveTags();
        assertThat(
                        render(
                                home(),
                                "[a]<!-- wp:tag-cloud {} /-->[b]<!-- wp:tag-cloud {\"smallestFontSize\":\"0.1pt\",\"largestFontSize\":\"0.3pt\",\"showTagCounts\":true} /-->[c]<!-- wp:tag-cloud {\"smallestFontSize\":\"1.333rem\",\"largestFontSize\":\"7.777\"} /-->[d]<!-- wp:tag-cloud {\"smallestFontSize\":\"100%\",\"largestFontSize\":\"133.3333333333333333%\"} /-->"))
                .isEqualTo(
                        x(
                                "[a]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 10.4pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 21.68pt;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 21.68pt;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 21.76pt;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 21.76pt;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 21.84pt;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 21.84pt;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 21.84pt;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 21.92pt;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 21.92pt;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 22pt;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 22pt;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 9.44pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[b]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 0.13428571428571pt;\" aria-label=\"Cars (3 items)\">Cars<span class=\"tag-link-count\"> (3)</span></a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0.1pt;\" aria-label=\"Food (1 item)\">Food<span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 0.29542857142857pt;\" aria-label=\"n01 (101 items)\">n01<span class=\"tag-link-count\"> (101)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 0.29542857142857pt;\" aria-label=\"n02 (102 items)\">n02<span class=\"tag-link-count\"> (102)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 0.29657142857143pt;\" aria-label=\"n03 (103 items)\">n03<span class=\"tag-link-count\"> (103)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 0.29657142857143pt;\" aria-label=\"n04 (104 items)\">n04<span class=\"tag-link-count\"> (104)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 0.29771428571429pt;\" aria-label=\"n05 (105 items)\">n05<span class=\"tag-link-count\"> (105)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 0.29771428571429pt;\" aria-label=\"n06 (106 items)\">n06<span class=\"tag-link-count\"> (106)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 0.29771428571429pt;\" aria-label=\"n07 (107 items)\">n07<span class=\"tag-link-count\"> (107)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 0.29885714285714pt;\" aria-label=\"n08 (108 items)\">n08<span class=\"tag-link-count\"> (108)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 0.29885714285714pt;\" aria-label=\"n09 (109 items)\">n09<span class=\"tag-link-count\"> (109)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 0.3pt;\" aria-label=\"n10 (110 items)\">n10<span class=\"tag-link-count\"> (110)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 0.3pt;\" aria-label=\"n11 (111 items)\">n11<span class=\"tag-link-count\"> (111)</span></a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 0.3pt;\" aria-label=\"n12 (112 items)\">n12<span class=\"tag-link-count\"> (112)</span></a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 0.12057142857143pt;\" aria-label=\"Paint (2 items)\">Paint<span class=\"tag-link-count\"> (2)</span></a></p>[c]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 2.4376857142857rem;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1.333rem;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 7.6297085714286rem;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 7.6297085714286rem;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 7.6665314285714rem;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 7.6665314285714rem;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 7.7033542857143rem;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 7.7033542857143rem;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 7.7033542857143rem;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 7.7401771428571rem;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 7.7401771428571rem;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 7.777rem;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 7.777rem;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 7.777rem;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 1.9958114285714rem;\" aria-label=\"Paint (2 items)\">Paint</a></p>[d]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 105.71428571429%;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 100%;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=n01\" class=\"tag-cloud-link tag-link-{n01} tag-link-position-3\" style=\"font-size: 132.57142857143%;\" aria-label=\"n01 (101 items)\">n01</a>\n"
                                        + "<a href=\"{home}/?tag=n02\" class=\"tag-cloud-link tag-link-{n02} tag-link-position-4\" style=\"font-size: 132.57142857143%;\" aria-label=\"n02 (102 items)\">n02</a>\n"
                                        + "<a href=\"{home}/?tag=n03\" class=\"tag-cloud-link tag-link-{n03} tag-link-position-5\" style=\"font-size: 132.7619047619%;\" aria-label=\"n03 (103 items)\">n03</a>\n"
                                        + "<a href=\"{home}/?tag=n04\" class=\"tag-cloud-link tag-link-{n04} tag-link-position-6\" style=\"font-size: 132.7619047619%;\" aria-label=\"n04 (104 items)\">n04</a>\n"
                                        + "<a href=\"{home}/?tag=n05\" class=\"tag-cloud-link tag-link-{n05} tag-link-position-7\" style=\"font-size: 132.95238095238%;\" aria-label=\"n05 (105 items)\">n05</a>\n"
                                        + "<a href=\"{home}/?tag=n06\" class=\"tag-cloud-link tag-link-{n06} tag-link-position-8\" style=\"font-size: 132.95238095238%;\" aria-label=\"n06 (106 items)\">n06</a>\n"
                                        + "<a href=\"{home}/?tag=n07\" class=\"tag-cloud-link tag-link-{n07} tag-link-position-9\" style=\"font-size: 132.95238095238%;\" aria-label=\"n07 (107 items)\">n07</a>\n"
                                        + "<a href=\"{home}/?tag=n08\" class=\"tag-cloud-link tag-link-{n08} tag-link-position-10\" style=\"font-size: 133.14285714286%;\" aria-label=\"n08 (108 items)\">n08</a>\n"
                                        + "<a href=\"{home}/?tag=n09\" class=\"tag-cloud-link tag-link-{n09} tag-link-position-11\" style=\"font-size: 133.14285714286%;\" aria-label=\"n09 (109 items)\">n09</a>\n"
                                        + "<a href=\"{home}/?tag=n10\" class=\"tag-cloud-link tag-link-{n10} tag-link-position-12\" style=\"font-size: 133.33333333333%;\" aria-label=\"n10 (110 items)\">n10</a>\n"
                                        + "<a href=\"{home}/?tag=n11\" class=\"tag-cloud-link tag-link-{n11} tag-link-position-13\" style=\"font-size: 133.33333333333%;\" aria-label=\"n11 (111 items)\">n11</a>\n"
                                        + "<a href=\"{home}/?tag=n12\" class=\"tag-cloud-link tag-link-{n12} tag-link-position-14\" style=\"font-size: 133.33333333333%;\" aria-label=\"n12 (112 items)\">n12</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-15\" style=\"font-size: 103.42857142857%;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
    }

    @Test
    void bigCountsHaveASeparatorInTheLabelOnly() {
        Jdbc.update(dataSource, "update qw_term set count = 1234567 where id = ?", ids.get("cars"));
        Jdbc.update(dataSource, "update qw_term set count = 1234 where id = ?", ids.get("food"));
        assertThat(render(home(), "<!-- wp:tag-cloud {\"showTagCounts\":true} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (1,234,567 items)\">Cars<span class=\"tag-link-count\"> (1234567)</span></a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 14.513368983957pt;\" aria-label=\"Food (1,234 items)\">Food<span class=\"tag-link-count\"> (1234)</span></a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 8pt;\" aria-label=\"Paint (2 items)\">Paint<span class=\"tag-link-count\"> (2)</span></a></p>"));
    }

    @Test
    void taxonomiesAsTheBlockTypeAndPhpReadThem() {
        // php: texts only, named exactly; an unknown one and one without terms write nothing
        assertThat(
                        render(
                                home(),
                                "[\"3.7\"]<!-- wp:tag-cloud {\"taxonomy\":\"3.7\"} /-->[\"1e1\"]<!-- wp:tag-cloud {\"taxonomy\":\"1e1\"} /-->[\" 7\"]<!-- wp:tag-cloud {\"taxonomy\":\" 7\"} /-->[\"7abc\"]<!-- wp:tag-cloud {\"taxonomy\":\"7abc\"} /-->[-0]<!-- wp:tag-cloud {\"taxonomy\":-0} /-->[9223372036854775807]<!-- wp:tag-cloud {\"taxonomy\":9223372036854775807} /-->[9223372036854775808]<!-- wp:tag-cloud {\"taxonomy\":9223372036854775808} /-->[1e400]<!-- wp:tag-cloud {\"taxonomy\":1e400} /-->[true]<!-- wp:tag-cloud {\"taxonomy\":true} /-->[false]<!-- wp:tag-cloud {\"taxonomy\":false} /-->[\"true\"]<!-- wp:tag-cloud {\"taxonomy\":\"true\"} /-->[\"false\"]<!-- wp:tag-cloud {\"taxonomy\":\"false\"} /-->[\"1\"]<!-- wp:tag-cloud {\"taxonomy\":\"1\"} /-->[\"0\"]<!-- wp:tag-cloud {\"taxonomy\":\"0\"} /-->[\"\"]<!-- wp:tag-cloud {\"taxonomy\":\"\"} /-->[1]<!-- wp:tag-cloud {\"taxonomy\":1} /-->[0]<!-- wp:tag-cloud {\"taxonomy\":0} /-->[2]<!-- wp:tag-cloud {\"taxonomy\":2} /-->[0.0]<!-- wp:tag-cloud {\"taxonomy\":0.0} /-->[1.0]<!-- wp:tag-cloud {\"taxonomy\":1.0} /-->[2.5]<!-- wp:tag-cloud {\"taxonomy\":2.5} /-->[-1]<!-- wp:tag-cloud {\"taxonomy\":-1} /-->[100]<!-- wp:tag-cloud {\"taxonomy\":100} /-->[101]<!-- wp:tag-cloud {\"taxonomy\":101} /-->[\"5\"]<!-- wp:tag-cloud {\"taxonomy\":\"5\"} /-->[[]]<!-- wp:tag-cloud {\"taxonomy\":[]} /-->[[1]]<!-- wp:tag-cloud {\"taxonomy\":[1]} /-->[{}]<!-- wp:tag-cloud {\"taxonomy\":{}} /-->[{\"a\":1}]<!-- wp:tag-cloud {\"taxonomy\":{\"a\":1}} /-->[null]<!-- wp:tag-cloud {\"taxonomy\":null} /-->[\"post_tag\\u0000\"]<!-- wp:tag-cloud {\"taxonomy\":\"post_tag\\u0000\"} /-->[\"POST_TAG\"]<!-- wp:tag-cloud {\"taxonomy\":\"POST_TAG\"} /-->[\" post_tag\"]<!-- wp:tag-cloud {\"taxonomy\":\" post_tag\"} /-->[\"post_format\"]<!-- wp:tag-cloud {\"taxonomy\":\"post_format\"} /-->[\"category\"]<!-- wp:tag-cloud {\"taxonomy\":\"category\"} /-->[\"nav_menu\"]<!-- wp:tag-cloud {\"taxonomy\":\"nav_menu\"} /-->[\"wp_theme\"]<!-- wp:tag-cloud {\"taxonomy\":\"wp_theme\"} /-->[\"wp_template_part_area\"]<!-- wp:tag-cloud {\"taxonomy\":\"wp_template_part_area\"} /-->[\"wp_pattern_category\"]<!-- wp:tag-cloud {\"taxonomy\":\"wp_pattern_category\"} /-->[\"link_category\"]<!-- wp:tag-cloud {\"taxonomy\":\"link_category\"} /-->[\"post_tag,category\"]<!-- wp:tag-cloud {\"taxonomy\":\"post_tag,category\"} /-->"))
                .isEqualTo(
                        x(
                                "[\"3.7\"][\"1e1\"][\" 7\"][\"7abc\"][-0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[9223372036854775807]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[9223372036854775808]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1e400]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[true]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[false]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"true\"][\"false\"][\"1\"][\"0\"][\"\"][1]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[2]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[0.0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[1.0]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[2.5]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[-1]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[100]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[101]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"5\"][[]]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[[1]]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{\"a\":1}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[null]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[\"post_tag\\u0000\"][\"POST_TAG\"][\" post_tag\"][\"post_format\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?post_format=aside\" class=\"tag-cloud-link tag-link-{aside} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Aside (1 item)\">Aside</a></p>[\"category\"]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?cat={europe}\" class=\"tag-cloud-link tag-link-{europe} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Europe (1 item)\">Europe</a>\n"
                                        + "<a href=\"{home}/?cat={news}\" class=\"tag-cloud-link tag-link-{news} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"News (1 item)\">News</a>\n"
                                        + "<a href=\"{home}/?cat={unc}\" class=\"tag-cloud-link tag-link-{unc} tag-link-position-3\" style=\"font-size: 22pt;\" aria-label=\"Uncategorized (8 items)\">Uncategorized</a>\n"
                                        + "<a href=\"{home}/?cat={zeta}\" class=\"tag-cloud-link tag-link-{zeta} tag-link-position-4\" style=\"font-size: 8pt;\" aria-label=\"Zeta (1 item)\">Zeta</a></p>[\"nav_menu\"][\"wp_theme\"][\"wp_template_part_area\"][\"wp_pattern_category\"][\"link_category\"][\"post_tag,category\"]"));
        assertThat(render(home(), "<!-- wp:tag-cloud {\"taxonomy\":\"post_format\",\"showTagCounts\":true} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?post_format=aside\" class=\"tag-cloud-link tag-link-{aside} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Aside (1 item)\">Aside<span class=\"tag-link-count\"> (1)</span></a></p>"));
    }

    @Test
    void anEmptyCategoryStaysWhileACategoryBelowItHasPosts() throws Exception {
        long parent = term("category", "Parent0", 0);
        post(PostFixtures.post("C", "x"), "category", term("category", "Child1", parent));
        // php: the empty parent at the smallest size, its count 0
        assertThat(render(home(), "<!-- wp:tag-cloud {\"taxonomy\":\"category\",\"showTagCounts\":true} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?cat={child1}\" class=\"tag-cloud-link tag-link-{child1} tag-link-position-1\" style=\"font-size: 12.421052631579pt;\" aria-label=\"Child1 (1 item)\">Child1<span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?cat={europe}\" class=\"tag-cloud-link tag-link-{europe} tag-link-position-2\" style=\"font-size: 12.421052631579pt;\" aria-label=\"Europe (1 item)\">Europe<span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?cat={news}\" class=\"tag-cloud-link tag-link-{news} tag-link-position-3\" style=\"font-size: 12.421052631579pt;\" aria-label=\"News (1 item)\">News<span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?cat={parent0}\" class=\"tag-cloud-link tag-link-{parent0} tag-link-position-4\" style=\"font-size: 8pt;\" aria-label=\"Parent0 (0 items)\">Parent0<span class=\"tag-link-count\"> (0)</span></a>\n"
                                        + "<a href=\"{home}/?cat={unc}\" class=\"tag-cloud-link tag-link-{unc} tag-link-position-5\" style=\"font-size: 22pt;\" aria-label=\"Uncategorized (8 items)\">Uncategorized<span class=\"tag-link-count\"> (8)</span></a>\n"
                                        + "<a href=\"{home}/?cat={zeta}\" class=\"tag-cloud-link tag-link-{zeta} tag-link-position-6\" style=\"font-size: 12.421052631579pt;\" aria-label=\"Zeta (1 item)\">Zeta<span class=\"tag-link-count\"> (1)</span></a></p>"));
    }

    @Test
    void oneTagAndALargestBelowTheSmallest() throws Exception {
        long parent = term("category", "P0", 0);
        post(PostFixtures.post("C", "x"), "category", term("category", "C0", parent));
        // php: one tag at the smallest size; a largest below the smallest goes one unit up from it
        assertThat(render(home(), "<!-- wp:tag-cloud {\"taxonomy\":\"category\",\"numberOfTags\":1} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?cat={unc}\" class=\"tag-cloud-link tag-link-{unc} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Uncategorized (8 items)\">Uncategorized</a></p>"));
        assertThat(
                        render(
                                home(),
                                "<!-- wp:tag-cloud {\"taxonomy\":\"category\",\"smallestFontSize\":\"10px\",\"largestFontSize\":\"5px\"} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?cat={c0}\" class=\"tag-cloud-link tag-link-{c0} tag-link-position-1\" style=\"font-size: 10.315789473684px;\" aria-label=\"C0 (1 item)\">C0</a>\n"
                                        + "<a href=\"{home}/?cat={europe}\" class=\"tag-cloud-link tag-link-{europe} tag-link-position-2\" style=\"font-size: 10.315789473684px;\" aria-label=\"Europe (1 item)\">Europe</a>\n"
                                        + "<a href=\"{home}/?cat={news}\" class=\"tag-cloud-link tag-link-{news} tag-link-position-3\" style=\"font-size: 10.315789473684px;\" aria-label=\"News (1 item)\">News</a>\n"
                                        + "<a href=\"{home}/?cat={p0}\" class=\"tag-cloud-link tag-link-{p0} tag-link-position-4\" style=\"font-size: 10px;\" aria-label=\"P0 (0 items)\">P0</a>\n"
                                        + "<a href=\"{home}/?cat={unc}\" class=\"tag-cloud-link tag-link-{unc} tag-link-position-5\" style=\"font-size: 11px;\" aria-label=\"Uncategorized (8 items)\">Uncategorized</a>\n"
                                        + "<a href=\"{home}/?cat={zeta}\" class=\"tag-cloud-link tag-link-{zeta} tag-link-position-6\" style=\"font-size: 10.315789473684px;\" aria-label=\"Zeta (1 item)\">Zeta</a></p>"));
    }

    @Test
    void namesSortInPhpsNaturalOrder() throws Exception {
        // created in the reverse of WordPress's order: names PHP sees as equal ("a 1", "a1") keep the count order,
        // which for equal counts is the database's
        String[] names = {
            "Dash -- dots... \"q\" & <i>",
            "v1.9",
            "v1.10",
            "a01",
            "a1",
            "a 1",
            "7a",
            "07b",
            "007",
            "x1",
            "x 2",
            "9",
            "10",
            "_x",
            "z",
            "É",
            "a9",
            "a10",
            "B2",
            "b",
            "T1",
            "t10",
            "t2"
        };
        List<TermId> tags = new ArrayList<>();
        for (String name : names) {
            tags.add(TermId.of(term("post_tag", name, 0)));
        }
        PostSnapshot post = fixtures.create(PostFixtures.post("N1", "x"));
        fixtures.terms(post, "post_tag", tags.toArray(TermId[]::new));
        assertThat(render(home(), "<!-- wp:tag-cloud {} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=007\" class=\"tag-cloud-link tag-link-{007} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"007 (1 item)\">007</a>\n"
                                        + "<a href=\"{home}/?tag=7a\" class=\"tag-cloud-link tag-link-{7a} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"7a (1 item)\">7a</a>\n"
                                        + "<a href=\"{home}/?tag=07b\" class=\"tag-cloud-link tag-link-{07b} tag-link-position-3\" style=\"font-size: 8pt;\" aria-label=\"07b (1 item)\">07b</a>\n"
                                        + "<a href=\"{home}/?tag=9\" class=\"tag-cloud-link tag-link-{9} tag-link-position-4\" style=\"font-size: 8pt;\" aria-label=\"9 (1 item)\">9</a>\n"
                                        + "<a href=\"{home}/?tag=10\" class=\"tag-cloud-link tag-link-{10} tag-link-position-5\" style=\"font-size: 8pt;\" aria-label=\"10 (1 item)\">10</a>\n"
                                        + "<a href=\"{home}/?tag=a01\" class=\"tag-cloud-link tag-link-{a01} tag-link-position-6\" style=\"font-size: 8pt;\" aria-label=\"a01 (1 item)\">a01</a>\n"
                                        + "<a href=\"{home}/?tag=a-1\" class=\"tag-cloud-link tag-link-{a-1} tag-link-position-7\" style=\"font-size: 8pt;\" aria-label=\"a 1 (1 item)\">a 1</a>\n"
                                        + "<a href=\"{home}/?tag=a1\" class=\"tag-cloud-link tag-link-{a1} tag-link-position-8\" style=\"font-size: 8pt;\" aria-label=\"a1 (1 item)\">a1</a>\n"
                                        + "<a href=\"{home}/?tag=a9\" class=\"tag-cloud-link tag-link-{a9} tag-link-position-9\" style=\"font-size: 8pt;\" aria-label=\"a9 (1 item)\">a9</a>\n"
                                        + "<a href=\"{home}/?tag=a10\" class=\"tag-cloud-link tag-link-{a10} tag-link-position-10\" style=\"font-size: 8pt;\" aria-label=\"a10 (1 item)\">a10</a>\n"
                                        + "<a href=\"{home}/?tag=b\" class=\"tag-cloud-link tag-link-{b} tag-link-position-11\" style=\"font-size: 8pt;\" aria-label=\"b (1 item)\">b</a>\n"
                                        + "<a href=\"{home}/?tag=b2\" class=\"tag-cloud-link tag-link-{b2} tag-link-position-12\" style=\"font-size: 8pt;\" aria-label=\"B2 (1 item)\">B2</a>\n"
                                        + "<a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-13\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=dash-dots-q\" class=\"tag-cloud-link tag-link-{dash-dots-q} tag-link-position-14\" style=\"font-size: 8pt;\" aria-label=\"Dash -- dots... &quot;q&quot; &amp; (1 item)\">Dash -- dots... &quot;q&quot; &amp;</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-15\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-16\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a>\n"
                                        + "<a href=\"{home}/?tag=t1\" class=\"tag-cloud-link tag-link-{t1} tag-link-position-17\" style=\"font-size: 8pt;\" aria-label=\"T1 (1 item)\">T1</a>\n"
                                        + "<a href=\"{home}/?tag=t2\" class=\"tag-cloud-link tag-link-{t2} tag-link-position-18\" style=\"font-size: 8pt;\" aria-label=\"t2 (1 item)\">t2</a>\n"
                                        + "<a href=\"{home}/?tag=t10\" class=\"tag-cloud-link tag-link-{t10} tag-link-position-19\" style=\"font-size: 8pt;\" aria-label=\"t10 (1 item)\">t10</a>\n"
                                        + "<a href=\"{home}/?tag=v1-9\" class=\"tag-cloud-link tag-link-{v1-9} tag-link-position-20\" style=\"font-size: 8pt;\" aria-label=\"v1.9 (1 item)\">v1.9</a>\n"
                                        + "<a href=\"{home}/?tag=v1-10\" class=\"tag-cloud-link tag-link-{v1-10} tag-link-position-21\" style=\"font-size: 8pt;\" aria-label=\"v1.10 (1 item)\">v1.10</a>\n"
                                        + "<a href=\"{home}/?tag=x1\" class=\"tag-cloud-link tag-link-{x1} tag-link-position-22\" style=\"font-size: 8pt;\" aria-label=\"x1 (1 item)\">x1</a>\n"
                                        + "<a href=\"{home}/?tag=x-2\" class=\"tag-cloud-link tag-link-{x-2} tag-link-position-23\" style=\"font-size: 8pt;\" aria-label=\"x 2 (1 item)\">x 2</a>\n"
                                        + "<a href=\"{home}/?tag=z\" class=\"tag-cloud-link tag-link-{z} tag-link-position-24\" style=\"font-size: 8pt;\" aria-label=\"z (1 item)\">z</a>\n"
                                        + "<a href=\"{home}/?tag=_x\" class=\"tag-cloud-link tag-link-{_x} tag-link-position-25\" style=\"font-size: 8pt;\" aria-label=\"_x (1 item)\">_x</a>\n"
                                        + "<a href=\"{home}/?tag=e\" class=\"tag-cloud-link tag-link-{e} tag-link-position-26\" style=\"font-size: 8pt;\" aria-label=\"\u00c9 (1 item)\">\u00c9</a></p>"));
    }

    @Test
    void namesAreEscapedNotTexturized() throws Exception {
        // php: saved through the save filters, escaped in the link and its label
        List<TermId> tags = new ArrayList<>();
        for (String name : new String[] {"a & b", "<b>bold</b>", "q \"x\" 'y'", "ünï"}) {
            tags.add(TermId.of(term("post_tag", name, 0)));
        }
        PostSnapshot post = fixtures.create(PostFixtures.post("E1", "x"));
        fixtures.terms(post, "post_tag", tags.toArray(TermId[]::new));
        assertThat(render(home(), "<!-- wp:tag-cloud {\"showTagCounts\":true} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=a-b\" class=\"tag-cloud-link tag-link-{a-b} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"a &amp; b (1 item)\">a &amp; b<span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?tag=bold\" class=\"tag-cloud-link tag-link-{bold} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"bold (1 item)\">bold<span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-3\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars<span class=\"tag-link-count\"> (3)</span></a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-4\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food<span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-5\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint<span class=\"tag-link-count\"> (2)</span></a>\n"
                                        + "<a href=\"{home}/?tag=q-x-y\" class=\"tag-cloud-link tag-link-{q-x-y} tag-link-position-6\" style=\"font-size: 8pt;\" aria-label=\"q &quot;x&quot; &#039;y&#039; (1 item)\">q &quot;x&quot; &#039;y&#039;<span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?tag=uni\" class=\"tag-cloud-link tag-link-{uni} tag-link-position-7\" style=\"font-size: 8pt;\" aria-label=\"\u00fcn\u00ef (1 item)\">\u00fcn\u00ef<span class=\"tag-link-count\"> (1)</span></a></p>"));
    }

    @Test
    void rawStoredNamesAreEscaped() {
        // php: names written straight into the database, escaped as stored; an empty name sorts first
        Jdbc.update(
                dataSource,
                "update qw_term set name = ? where id = ?",
                "<script>x</script> & \"q\" &amp; it's",
                ids.get("cars"));
        Jdbc.update(dataSource, "update qw_term set name = '' where id = ?", ids.get("food"));
        assertThat(render(home(), "<!-- wp:tag-cloud {\"showTagCounts\":true} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\" (1 item)\"><span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-2\" style=\"font-size: 22pt;\" aria-label=\"&lt;script&gt;x&lt;/script&gt; &amp; &quot;q&quot; &amp; it&#039;s (3 items)\">&lt;script&gt;x&lt;/script&gt; &amp; &quot;q&quot; &amp; it&#039;s<span class=\"tag-link-count\"> (3)</span></a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint<span class=\"tag-link-count\"> (2)</span></a></p>"));
    }

    @Test
    void countsArePublishedPostsOnly() throws Exception {
        tagged(PostFixtures.post("D", "x").status("draft"), "draftonly");
        tagged(PostFixtures.post("P", "x").status("private"), "privateonly");
        tagged(
                PostFixtures.post("F", "x").status("future").dateGmt(Instant.parse("2030-01-01T00:00:00Z")),
                "futureonly");
        tagged(PostFixtures.post("Pe", "x").status("pending"), "pendingonly");
        tagged(PostFixtures.post("Pw", "x").password("pw"), "protected");
        PostSnapshot draft = fixtures.create(PostFixtures.post("Pd", "x").status("draft"));
        fixtures.terms(draft, "post_tag", TermId.of(ids.get("cars")));
        // php: the same for a visitor and an administrator
        assertThat(render(home(), "<!-- wp:tag-cloud {\"showTagCounts\":true} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars<span class=\"tag-link-count\"> (3)</span></a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food<span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint<span class=\"tag-link-count\"> (2)</span></a>\n"
                                        + "<a href=\"{home}/?tag=protected\" class=\"tag-cloud-link tag-link-{protected} tag-link-position-4\" style=\"font-size: 8pt;\" aria-label=\"protected (1 item)\">protected<span class=\"tag-link-count\"> (1)</span></a></p>"));
        assertThat(renderAs(site.alice().id(), home(), "<!-- wp:tag-cloud {\"showTagCounts\":true} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars<span class=\"tag-link-count\"> (3)</span></a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food<span class=\"tag-link-count\"> (1)</span></a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint<span class=\"tag-link-count\"> (2)</span></a>\n"
                                        + "<a href=\"{home}/?tag=protected\" class=\"tag-cloud-link tag-link-{protected} tag-link-position-4\" style=\"font-size: 8pt;\" aria-label=\"protected (1 item)\">protected<span class=\"tag-link-count\"> (1)</span></a></p>"));
    }

    @Test
    void otherTaxonomies() throws Exception {
        long jazz = term("genre", "Jazz", 0);
        long bebop = term("genre", "Bebop", jazz);
        PostSnapshot p = fixtures.create(PostFixtures.post("G", "x"));
        PostSnapshot q = fixtures.create(PostFixtures.post("H", "x"));
        fixtures.terms(p, "genre", TermId.of(bebop));
        fixtures.terms(q, "genre", TermId.of(bebop), TermId.of(jazz));
        fixtures.terms(p, "mood", TermId.of(term("mood", "Calm", 0)), TermId.of(term("mood", "Angry", 0)));
        fixtures.terms(q, "mood", TermId.of(ids.get("calm")));
        fixtures.terms(p, "secret", TermId.of(term("secret", "Hidden One", 0)));
        fixtures.terms(p, "novar", TermId.of(term("novar", "Nv", 0)));
        fixtures.terms(p, "withvar", TermId.of(term("withvar", "Wv", 0)));
        assertThat(render(home(), "<!-- wp:tag-cloud {\"taxonomy\":\"genre\",\"showTagCounts\":true} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?genre=bebop\" class=\"tag-cloud-link tag-link-{bebop} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Bebop (2 items)\">Bebop<span class=\"tag-link-count\"> (2)</span></a>\n"
                                        + "<a href=\"{home}/?genre=jazz\" class=\"tag-cloud-link tag-link-{jazz} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Jazz (1 item)\">Jazz<span class=\"tag-link-count\"> (1)</span></a></p>"));
        assertThat(render(home(), "<!-- wp:tag-cloud {\"taxonomy\":\"mood\"} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?mood=angry\" class=\"tag-cloud-link tag-link-{angry} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Angry (1 item)\">Angry</a>\n"
                                        + "<a href=\"{home}/?mood=calm\" class=\"tag-cloud-link tag-link-{calm} tag-link-position-2\" style=\"font-size: 22pt;\" aria-label=\"Calm (2 items)\">Calm</a></p>"));
        assertThat(render(home(), "<!-- wp:tag-cloud {\"taxonomy\":\"novar\"} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?taxonomy=novar&#038;term=nv\" class=\"tag-cloud-link tag-link-{nv} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Nv (1 item)\">Nv</a></p>"));
        assertThat(render(home(), "<!-- wp:tag-cloud {\"taxonomy\":\"withvar\"} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?wv=wv\" class=\"tag-cloud-link tag-link-{wv} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Wv (1 item)\">Wv</a></p>"));
        // a taxonomy a visitor may not read shows nothing (D61); WordPress lists its terms
        assertThat(render(home(), "<!-- wp:tag-cloud {\"taxonomy\":\"secret\"} /-->"))
                .isEmpty();
        assertThat(renderAs(site.alice().id(), home(), "<!-- wp:tag-cloud {\"taxonomy\":\"secret\"} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?taxonomy=secret&#038;term=hidden-one\" class=\"tag-cloud-link tag-link-{hidden-one} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Hidden One (1 item)\">Hidden One</a></p>"));
        // php: in a post's content rendered for REST WordPress lists them too; a visitor gets the placeholder (D61)
        assertThat(restContent("<!-- wp:tag-cloud {\"taxonomy\":\"secret\"} /-->"))
                .isEqualTo("<p class=\"wp-block-tag-cloud\">" + PLACEHOLDER + "</p>");
    }

    @Test
    void nothingToShowWritesNothingButInARestRequest() {
        Jdbc.update(dataSource, "update qw_term set count = 0 where site_id = 1 and taxonomy = 'post_tag'");
        // php: no tags (or an unknown taxonomy) write nothing on a page, wrapper or not
        assertThat(render(home(), "<!-- wp:tag-cloud {} /-->|<!-- wp:tag-cloud {\"className\":\"x\"} /-->"))
                .isEqualTo(x("|"));
        assertThat(rest("<!-- wp:tag-cloud /-->")).isEmpty();
        // php: in a REST request the editor's placeholder, in the block's wrapper, through the block renderer
        assertThat(restRender("<!-- wp:tag-cloud /-->"))
                .isEqualTo("<p class=\"wp-block-tag-cloud\">" + PLACEHOLDER + "</p>");
        assertThat(
                        restRender(
                                "<!-- wp:tag-cloud {\"taxonomy\":\"nope\",\"className\":\"c\\\"x\",\"align\":\"wide\",\"style\":{\"spacing\":{\"margin\":{\"top\":\"1px\"}}}} /-->"))
                .isEqualTo("<p style=\"margin-top:1px\" class=\"alignwide c&quot;x wp-block-tag-cloud\">" + PLACEHOLDER
                        + "</p>");
        // and in a post's content rendered for REST
        assertThat(restContent("<!-- wp:tag-cloud /--><!-- wp:tag-cloud {\"taxonomy\":\"nope\"} /-->"))
                .isEqualTo("<p class=\"wp-block-tag-cloud\">" + PLACEHOLDER + "</p><p class=\"wp-block-tag-cloud\">"
                        + PLACEHOLDER + "</p>");
    }

    @Test
    void aRestRequestWithTagsListsThem() {
        // php: the block renderer as on a page
        assertThat(restRender("<!-- wp:tag-cloud {\"numberOfTags\":1} /-->"))
                .isEqualTo(x("<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link"
                        + " tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3"
                        + " items)\">Cars</a></p>"));
    }

    @Test
    void wrapperSupports() {
        assertThat(
                        render(
                                home(),
                                "<!-- wp:tag-cloud {\"numberOfTags\":1,\"className\":\"is-style-outline my\\\"x\",\"align\":\"center\",\"style\":{\"spacing\":{\"margin\":{\"top\":\"10px\"},\"padding\":{\"left\":\"3px\"}},\"typography\":{\"lineHeight\":\"2\",\"letterSpacing\":\"1px\",\"textTransform\":\"uppercase\"}},\"anchor\":\"a\\\"b\"} /--><!-- wp:tag-cloud {\"numberOfTags\":1,\"fontSize\":\"large\",\"fontFamily\":\"x\"} /-->"))
                .isEqualTo(
                        x(
                                "<p style=\"line-height:2;text-transform:uppercase;letter-spacing:1px;padding-left:3px;margin-top:10px\" class=\"aligncenter is-style-outline my&quot;x wp-block-tag-cloud\" id=\"a&quot;b\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p><p class=\"wp-block-tag-cloud has-x-font-family\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p>"));
    }

    @Test
    void withoutAMainQuery() {
        assertThat(rest("<!-- wp:tag-cloud {} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        assertThat(render(
                        single("alpha"),
                        "<!-- wp:tag-cloud {\"numberOfTags\":1} /--><!-- wp:tag-cloud {\"numberOfTags\":2} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 8pt;\" aria-label=\"Cars (3 items)\">Cars</a></p><p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
    }

    @Test
    void nulsInValues() {
        // php: a NUL ends no number and starts no unit; taxonomies and numbers holding one match nothing
        assertThat(
                        render(
                                home(),
                                "[{\"taxonomy\":\"post_tag\\u0000x\"}]<!-- wp:tag-cloud {\"taxonomy\":\"post_tag\\u0000x\"} /-->[{\"taxonomy\":\"\\u0000\"}]<!-- wp:tag-cloud {\"taxonomy\":\"\\u0000\"} /-->[{\"smallestFontSize\":\"10\\u0000px\"}]<!-- wp:tag-cloud {\"smallestFontSize\":\"10\\u0000px\"} /-->[{\"smallestFontSize\":\"10px\\u0000\"}]<!-- wp:tag-cloud {\"smallestFontSize\":\"10px\\u0000\"} /-->[{\"smallestFontSize\":\"\\u000010px\"}]<!-- wp:tag-cloud {\"smallestFontSize\":\"\\u000010px\"} /-->[{\"largestFontSize\":\"30\\u0000px\"}]<!-- wp:tag-cloud {\"largestFontSize\":\"30\\u0000px\"} /-->[{\"showTagCounts\":\"\\u0000\"}]<!-- wp:tag-cloud {\"showTagCounts\":\"\\u0000\"} /-->[{\"numberOfTags\":\"1\\u0000\"}]<!-- wp:tag-cloud {\"numberOfTags\":\"1\\u0000\"} /-->"))
                .isEqualTo(
                        x(
                                "[{\"taxonomy\":\"post_tag\\u0000x\"}][{\"taxonomy\":\"\\u0000\"}][{\"smallestFontSize\":\"10\\u0000px\"}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{\"smallestFontSize\":\"10px\\u0000\"}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 10pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 17.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{\"smallestFontSize\":\"\\u000010px\"}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{\"largestFontSize\":\"30\\u0000px\"}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 30pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 21.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{\"showTagCounts\":\"\\u0000\"}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>[{\"numberOfTags\":\"1\\u0000\"}]<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
    }

    @Test
    void hostileValuesStayBounded() {
        // php: a largest size of a million nines is infinite, so every size is infinite but the first, which is not
        // a number
        String nines = "9".repeat(1_000_000);
        String html = Bounded.bounded(
                "1 MB largest size",
                nines.length(),
                () -> renderHere(home(), "<!-- wp:tag-cloud {\"largestFontSize\":\"" + nines + "\"} /-->"));
        assertThat(html)
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: INFpt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: NANpt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: INFpt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        html = Bounded.bounded(
                "1 MB smallest size",
                nines.length(),
                () -> renderHere(home(), "<!-- wp:tag-cloud {\"smallestFontSize\":\"" + nines + "px\"} /-->"));
        assertThat(html)
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: INFpx;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: INFpx;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: INFpx;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        String zeros = "1." + "0".repeat(1_000_000) + "em";
        html = Bounded.bounded(
                "1 MB fraction",
                zeros.length(),
                () -> renderHere(home(), "<!-- wp:tag-cloud {\"smallestFontSize\":\"" + zeros + "\"} /-->"));
        assertThat(html)
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22em;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1em;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.6em;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        String letters = "x".repeat(1_000_000);
        html = Bounded.bounded(
                "1 MB text",
                letters.length(),
                () -> renderHere(home(), "<!-- wp:tag-cloud {\"smallestFontSize\":\"" + letters + "\"} /-->"));
        assertThat(html)
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 0pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.2pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        String taxonomy = "x\\\"".repeat(500_000);
        html = Bounded.bounded(
                "1 MB taxonomy",
                taxonomy.length(),
                () -> renderHere(home(), "<!-- wp:tag-cloud {\"taxonomy\":\"" + taxonomy + "\"} /-->"));
        assertThat(html).isEmpty();
        String tiny = "0." + "0".repeat(400) + "1";
        assertThat(render(home(), "<!-- wp:tag-cloud {\"largestFontSize\":\"" + tiny + "\"} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 9pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 8.6pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        // php: a unit of 100 letters is written into every link
        String unit = "a".repeat(100);
        assertThat(render(home(), "<!-- wp:tag-cloud {\"smallestFontSize\":\"1" + unit + "\"} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 1aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 13.6aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        // a longer one counts as no smallest size (D65); WordPress writes it into every link
        assertThat(render(home(), "<!-- wp:tag-cloud {\"smallestFontSize\":\"1" + unit + "a\"} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        String million = "a".repeat(1_000_000);
        html = Bounded.bounded(
                "1 MB unit",
                million.length(),
                () -> renderHere(home(), "<!-- wp:tag-cloud {\"smallestFontSize\":\"1" + million + "\"} /-->"));
        assertThat(html)
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: 22pt;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: 8pt;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: 16.4pt;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
        assertThat(render(home(), "<!-- wp:tag-cloud {\"smallestFontSize\":\"" + "1".repeat(400) + "px\"} /-->"))
                .isEqualTo(
                        x(
                                "<p class=\"wp-block-tag-cloud\"><a href=\"{home}/?tag=cars\" class=\"tag-cloud-link tag-link-{cars} tag-link-position-1\" style=\"font-size: INFpx;\" aria-label=\"Cars (3 items)\">Cars</a>\n"
                                        + "<a href=\"{home}/?tag=food\" class=\"tag-cloud-link tag-link-{food} tag-link-position-2\" style=\"font-size: INFpx;\" aria-label=\"Food (1 item)\">Food</a>\n"
                                        + "<a href=\"{home}/?tag=paint\" class=\"tag-cloud-link tag-link-{paint} tag-link-position-3\" style=\"font-size: INFpx;\" aria-label=\"Paint (2 items)\">Paint</a></p>"));
    }

    /** Twelve more tags, {@code n01} to {@code n12}, with stored counts 101 to 112. */
    private void twelveTags() throws Exception {
        for (int k = 1; k <= 12; k++) {
            long id = term("post_tag", String.format("n%02d", k), 0);
            Jdbc.update(dataSource, "update qw_term set count = ? where id = ?", 100 + k, id);
        }
    }

    /** A post made by {@code changes}, in a new tag named {@code tag}. */
    private void tagged(PostChanges.Builder changes, String tag) throws Exception {
        PostSnapshot post = fixtures.create(changes);
        fixtures.terms(post, "post_tag", TermId.of(term("post_tag", tag, 0)));
    }

    private void post(PostChanges.Builder changes, String taxonomy, long term) throws Exception {
        PostSnapshot post = fixtures.create(changes);
        fixtures.terms(post, taxonomy, TermId.of(term));
    }

    /** A new term, its id kept under its slug. */
    private long term(String taxonomy, String name, long parent) throws Exception {
        TermSnapshot term = fixtures.term(taxonomy, name, parent);
        ids.put(term.slug(), term.id().value());
        return term.id().value();
    }

    private long termId(String taxonomy, String slug) {
        List<String> row = Jdbc.firstRow(
                dataSource, "select id from qw_term where site_id = 1 and taxonomy = ? and slug = ?", taxonomy, slug);
        return Long.parseLong(row.get(0));
    }

    /** {@code text} with {@code {key}} as the key's term id and {@code {home}} as the home URL. */
    private String x(String text) {
        String out = text.replace("{home}", home);
        for (Map.Entry<String, Long> entry : ids.entrySet()) {
            out = out.replace("{" + entry.getKey() + "}", Long.toString(entry.getValue()));
        }
        return out;
    }

    private MainQuery home() {
        return main(Set.of("is_home", "is_front_page"), "kilo");
    }

    private MainQuery single(String key) {
        return main(Set.of("is_single", "is_singular"), key);
    }

    private MainQuery main(Set<String> conditionals, String global) {
        PostSnapshot post = site.post(global);
        return new MainQuery(
                List.of(post), 1, 1, 0, 0, conditionals, Optional.empty(), Map.of(), Optional.of(post), "/", Map.of());
    }

    private String render(MainQuery main, String markup) {
        return CoreRenders.inRequest(scope -> renderIn(main, markup)).html();
    }

    /** {@link #render} on the calling thread, so that a bound covers it. */
    private String renderHere(MainQuery main, String markup) {
        return CoreRenders.inRequestOnThisThread(scope -> renderIn(main, markup))
                .html();
    }

    private String renderIn(MainQuery main, String markup) {
        queries.set(main);
        queries.requestUri(main.requestUri());
        return pipeline.doBlocks(markup, context(main.globalPost().map(PostSnapshot::renderPost), false));
    }

    /** {@code markup} for the logged-in {@code user}. */
    private String renderAs(UserId user, MainQuery main, String markup) {
        return CoreRenders.inRequest(scope -> {
                    String subject = "user-" + user.value();
                    Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(QuarkusSecurityIdentity.builder()
                                    .setPrincipal(new QuarkusPrincipal(subject))
                                    .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                                    .build());
                    return renderIn(main, markup);
                })
                .html();
    }

    /** {@code markup} without a main query, as a render outside a page has none. */
    private String rest(String markup) {
        return CoreRenders.inRequest(scope -> pipeline.doBlocks(markup, context(Optional.empty(), false)))
                .html();
    }

    /** The one block of {@code markup} through the block renderer endpoint's render, a REST request's. */
    private String restRender(String markup) {
        return CoreRenders.inRequest(scope ->
                        rendering.renderServingRest(WpBlocks.parse(markup).get(0), OptionalLong.empty()))
                .html();
    }

    /** {@code markup} as a REST answer renders a post's content: a render context that says so. */
    private String restContent(String markup) {
        return CoreRenders.inRequest(scope -> pipeline.doBlocks(markup, context(Optional.empty(), true)))
                .html();
    }

    private static RenderContext context(Optional<RenderPost> post, boolean rest) {
        return new RenderContext() {
            @Override
            public SiteId site() {
                return PostFixtures.MAIN;
            }

            @Override
            public Optional<RenderPost> post() {
                return post;
            }

            @Override
            public boolean passwordGiven(PostId id) {
                return false;
            }

            @Override
            public boolean servingRest() {
                return rest;
            }
        };
    }
}
