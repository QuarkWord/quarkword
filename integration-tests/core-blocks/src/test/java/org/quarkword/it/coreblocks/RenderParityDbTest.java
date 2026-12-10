package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wprenderparity.CaseGlob;
import org.quarkword.testing.wprenderparity.RenderCase;
import org.quarkword.testing.wprenderparity.RenderCases;
import org.quarkword.testing.wprenderparity.RenderNormalizer;
import org.quarkword.testing.wprenderparity.RenderResult;
import org.quarkword.testing.wprenderparity.WordPressRenderSite;
import org.quarkword.testing.wpscenario.ScenarioDatabase;

/**
 * Block renders compared with WordPress 7.1.3 on a real database. Every case file of {@code render-cases/} (one per
 * family of cases; new families add a file) names its fixtures and theme; WordPress's side ({@link WordPressRenderSite},
 * the php CLI over its own MySQL container) and this application ({@link QuarkWordRenderSide}, on the test database)
 * each build the fixtures' site through their own APIs and render every case as one fresh front-end request. Each
 * side's output is normalised by its own {@link RenderNormalizer.Session} (the html first, then the interactivity
 * state and config), and these aspects are compared: the html, the queued style handles, the queued script handles,
 * the queued script modules, the interactivity state, the interactivity config, the {@code block-supports} styles the
 * render stored, the footer markup it added, the main query ({@code found_posts max_num_pages paged}) and the mailto
 * counts (links, and {@code @} signs written as references in their hrefs). The interactivity state and config are
 * compared without the namespaces whose store is empty, which WordPress never prints. A notice WordPress raised in a
 * case (a PHP warning or a {@code _doing_it_wrong}) fails the run.
 *
 * <p>Deliberate differences are listed in {@code render-parity-known-differences.txt}
 * ({@code <case-glob> <aspect> <label> <reason>}, the labels being rows of the core-blocks README's "Differences from
 * WordPress"). An entry that covers a comparison where both sides agree fails the run, and so does an entry that covers
 * nothing, any other difference, and fewer comparisons than {@link #MIN_COMPARISONS}.
 * {@code -Drender.parity.families=<glob>[,...]} runs only the case files whose name (with or without {@code .json})
 * matches one of the globs: it asserts only the entries whose case-glob matches a case it runs, and skips the minimum.
 * The QuarkWord side makes image sizes exactly when the WordPress side can (php with GD);
 * {@code -Dwp.media.require-editor=true} makes a php without GD fail the run, as CI runs it. Runs with
 * {@code -Pwp-parity} only, and then fails without a container runtime or php instead of skipping. Outputs of both sides go to {@code target/render-parity/}.
 */
@QuarkusTest
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class RenderParityDbTest {

    /** The aspects compared for every case. */
    static final List<String> ASPECTS = List.of(
            "html",
            "styles",
            "scripts",
            "scriptModules",
            "interactivityState",
            "interactivityConfig",
            "supportCss",
            "footer",
            "mainQuery",
            "mailto");

    /**
     * The green count less 1. The full run was green with 1,154 comparisons: every aspect of every case, less the
     * comparisons the known differences cover (they do not count), that is the 27 cases of {@code f1-groundwork.json},
     * the 4 of {@code f2-text.json}, the 10 of {@code f2-media.json}, the 7 of {@code f2-image.json}, the 7 of
     * {@code f2-gallery.json}, the 12 of {@code f2-cover.json}, the 13 of {@code f2-media-text.json}, the 11 of
     * {@code f2-footnotes.json}, the 11 of {@code f2-playlist.json} and the 19 of {@code f2-mixed.json} times the 10
     * aspects, less 56 covered. Each family's file raises it by its own cases times the aspects.
     */
    static final int MIN_COMPARISONS = 1153;

    /** The system property naming the case files to run: globs, comma-separated. */
    static final String FAMILY_FILTER = "render.parity.families";

    static final Path CASES = Path.of("src", "test", "resources", "render-cases");

    static final Path KNOWN = Path.of("src", "test", "resources", "render-parity-known-differences.txt");

    static final Path OUT = Path.of("target", "render-parity");

    /** The theme this application's settings describe: the harness's classic theme. */
    static final String THEME = WordPressRenderSite.CLASSIC_THEME;

    static final ObjectMapper JSON = new ObjectMapper();

    @TestHTTPResource("/")
    URL root;

    @Inject
    QuarkWordRenderSide quarkword;

    /** The known differences again, to find an entry that covers a comparison where both sides agree. */
    static ParitySkipList audit = ParitySkipList.empty();

    static final List<String> MASKED = new ArrayList<>();

    @Test
    void rendersMatchWordPress() throws Exception {
        assertThat(ScenarioDatabase.runtimeAvailable())
                .as("the render parity run (-Pwp-parity) needs a container runtime")
                .isTrue();
        assertThat(WordPressRenderSite.phpAvailable())
                .as("the render parity run (-Pwp-parity) needs php")
                .isTrue();
        Optional<List<String>> filter = familyFilter();
        List<RenderCases> files = caseFiles(filter);
        assertThat(files)
                .as(
                        "case files in %s%s",
                        CASES, filter.map(f -> " matching " + f).orElse(""))
                .isNotEmpty();
        String fixturesName = files.get(0).fixturesName();
        for (RenderCases file : files) {
            // one fixture set per application: this side builds its site once, on a fresh database
            assertThat(file.fixturesName()).as("fixtures of every case file").isEqualTo(fixturesName);
            assertThat(file.theme()).as("theme of every case file").isEqualTo(THEME);
        }
        Files.createDirectories(OUT);
        Path known = filter.isPresent() ? knownDifferencesOf(files) : KNOWN;
        audit = ParitySkipList.load(known);
        MASKED.clear();
        ParityRun run = new ParityRun("render-parity", ParitySkipList.load(known), OUT.resolve("failures.json"));
        ArrayNode dump = JSON.createArrayNode();
        try (WordPressRenderSite wordpress =
                WordPressRenderSite.start(files.get(0).fixtures(), THEME)) {
            quarkword.build(files.get(0).fixtures(), wordpress.imageEditor());
            dump(
                    OUT.resolve("ids.json"),
                    JSON.createObjectNode()
                            .<ObjectNode>putPOJO("wordpress", wordpress.ids())
                            .putPOJO("quarkword", quarkword.ids()));
            for (RenderCases file : files) {
                List<RenderCase> cases = file.cases();
                for (int from = 0; from < cases.size(); from += WordPressRenderSite.MAX_BATCH) {
                    List<RenderCase> batch =
                            cases.subList(from, Math.min(cases.size(), from + WordPressRenderSite.MAX_BATCH));
                    Map<String, RenderResult> wp = wordpress.renderAll(batch);
                    for (RenderCase c : batch) {
                        RenderResult left = wp.get(c.id());
                        RenderResult right = quarkword.render(c, left.renderedAtEpochSecond(), root);
                        compare(run, file, c, left, right, dump);
                    }
                }
            }
        }
        dump(OUT.resolve("renders.json"), dump);
        StringBuilder differences = new StringBuilder();
        for (ParityRun.Mismatch m : run.mismatches()) {
            differences
                    .append(m.caseId())
                    .append('\t')
                    .append(m.aspect())
                    .append('\t')
                    .append(m.wordpress())
                    .append('\t')
                    .append(m.quarkword())
                    .append('\n');
        }
        Files.writeString(OUT.resolve("differences.tsv"), differences);
        System.out.println("render-parity: " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences"
                + filter.map(f -> ", case files " + f).orElse(""));
        assertThat(MASKED)
                .as("comparisons that match WordPress but a known difference covers (narrow the entry)")
                .isEmpty();
        run.assertParity(filter.isPresent() ? 0 : MIN_COMPARISONS);
    }

    /** Normalises both sides' outputs, each with its own session, and compares every aspect. */
    static void compare(
            ParityRun run, RenderCases file, RenderCase c, RenderResult wp, RenderResult qw, ArrayNode dump) {
        RenderNormalizer.Session left =
                RenderNormalizer.session(file.fixtures(), c, wp.ids(), wp.renderedAtEpochSecond());
        RenderNormalizer.Session right =
                RenderNormalizer.session(file.fixtures(), c, qw.ids(), qw.renderedAtEpochSecond());
        String wpHtml = left.html(wp.html());
        JsonNode wpState = left.json(RenderNormalizer.nonEmptyStores(wp.interactivityState()));
        JsonNode wpConfig = left.json(RenderNormalizer.nonEmptyStores(wp.interactivityConfig()));
        String wpSupportCss = left.html(wp.supportCss());
        List<String> wpFooter = wp.footer().stream().map(left::html).toList();
        String qwHtml = right.html(qw.html());
        JsonNode qwState = right.json(RenderNormalizer.nonEmptyStores(qw.interactivityState()));
        JsonNode qwConfig = right.json(RenderNormalizer.nonEmptyStores(qw.interactivityConfig()));
        String qwSupportCss = right.html(qw.supportCss());
        List<String> qwFooter = qw.footer().stream().map(right::html).toList();
        compare(run, c.id(), "html", wpHtml, qwHtml);
        // a PHP warning or notice in WordPress's render (a probe's, a case's) is a broken case, even when both sides
        // print the same
        assertThat(wp.notices()).as("WordPress's notices of case %s", c.id()).isEmpty();
        compare(run, c.id(), "styles", String.join(" ", wp.styles()), String.join(" ", qw.styles()));
        compare(run, c.id(), "scripts", String.join(" ", wp.scripts()), String.join(" ", qw.scripts()));
        compare(
                run,
                c.id(),
                "scriptModules",
                String.join(" ", wp.scriptModules()),
                String.join(" ", qw.scriptModules()));
        compare(run, c.id(), "interactivityState", wpState.toString(), qwState.toString());
        compare(run, c.id(), "interactivityConfig", wpConfig.toString(), qwConfig.toString());
        compare(run, c.id(), "supportCss", wpSupportCss, qwSupportCss);
        compare(
                run,
                c.id(),
                "footer",
                JSON.valueToTree(wpFooter).toString(),
                JSON.valueToTree(qwFooter).toString());
        compare(run, c.id(), "mainQuery", wp.mainQuery(), qw.mainQuery());
        compare(
                run,
                c.id(),
                "mailto",
                left.mailtoLinks() + " " + left.encodedAtSigns(),
                right.mailtoLinks() + " " + right.encodedAtSigns());
        ObjectNode one = dump.addObject();
        one.put("case", c.id());
        one.putObject("wordpress")
                .put("html", wpHtml)
                .<ObjectNode>putPOJO("styles", wp.styles())
                .<ObjectNode>putPOJO("scripts", wp.scripts())
                .<ObjectNode>putPOJO("scriptModules", wp.scriptModules())
                .<ObjectNode>set("interactivityState", wpState)
                .<ObjectNode>set("interactivityConfig", wpConfig)
                .put("supportCss", wpSupportCss)
                .<ObjectNode>putPOJO("footer", wpFooter)
                .put("mainQuery", wp.mainQuery())
                .putPOJO("notices", wp.notices());
        one.putObject("quarkword")
                .put("html", qwHtml)
                .<ObjectNode>putPOJO("styles", qw.styles())
                .<ObjectNode>putPOJO("scripts", qw.scripts())
                .<ObjectNode>putPOJO("scriptModules", qw.scriptModules())
                .<ObjectNode>set("interactivityState", qwState)
                .<ObjectNode>set("interactivityConfig", qwConfig)
                .put("supportCss", qwSupportCss)
                .<ObjectNode>putPOJO("footer", qwFooter)
                .put("mainQuery", qw.mainQuery());
    }

    /** {@link ParityRun#compare}, recording a known difference that covers an equal comparison. */
    static void compare(ParityRun run, String caseId, String aspect, String wp, String qw) {
        if (audit.find(caseId, aspect).isPresent() && wp.equals(qw)) {
            MASKED.add(caseId + " " + aspect);
        }
        run.compare(caseId, aspect, wp, qw);
    }

    /** Every case file, in name order; with a filter, only the files whose name matches one of its globs. */
    static List<RenderCases> caseFiles(Optional<List<String>> filter) throws IOException {
        List<RenderCases> files = new ArrayList<>();
        try (Stream<Path> listed = Files.list(CASES)) {
            for (Path file :
                    listed.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                String name = file.getFileName().toString();
                String family = name.substring(0, name.length() - ".json".length());
                if (filter.isPresent()
                        && filter.get().stream()
                                .noneMatch(g -> CaseGlob.matches(g, name) || CaseGlob.matches(g, family))) {
                    continue;
                }
                files.add(RenderCases.parse(Files.readString(file, StandardCharsets.UTF_8), file.toString()));
            }
        }
        return files;
    }

    /** The globs of {@value #FAMILY_FILTER}, or empty when it is not set. */
    static Optional<List<String>> familyFilter() {
        String value = System.getProperty(FAMILY_FILTER, "").strip();
        if (value.isEmpty()) {
            return Optional.empty();
        }
        List<String> globs = new ArrayList<>();
        for (String glob : value.split(",")) {
            if (!glob.isBlank()) {
                globs.add(glob.strip());
            }
        }
        return Optional.of(List.copyOf(globs));
    }

    /**
     * The known differences a filtered run asserts: the entries whose case-glob matches a case of {@code files},
     * written to a file of their own. The entries of the cases left out cover nothing in this run, and the {@code none} lines
     * are never asserted.
     */
    static Path knownDifferencesOf(List<RenderCases> files) throws IOException {
        List<String> ids = files.stream()
                .flatMap(f -> f.cases().stream())
                .map(RenderCase::id)
                .toList();
        StringBuilder kept = new StringBuilder();
        for (String line : Files.readAllLines(KNOWN, StandardCharsets.UTF_8)) {
            String text = line.strip();
            if (text.isEmpty() || text.startsWith("#")) {
                continue;
            }
            int end = 0;
            while (end < text.length() && !Character.isWhitespace(text.charAt(end))) {
                end++;
            }
            String caseGlob = text.substring(0, end);
            if (!caseGlob.equals("none") && ids.stream().anyMatch(id -> CaseGlob.matches(caseGlob, id))) {
                kept.append(text).append('\n');
            }
        }
        Path file = OUT.resolve("known-differences-filtered.txt");
        Files.writeString(file, kept);
        return file;
    }

    private static void dump(Path file, JsonNode value) throws IOException {
        Files.writeString(file, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(value));
    }
}
