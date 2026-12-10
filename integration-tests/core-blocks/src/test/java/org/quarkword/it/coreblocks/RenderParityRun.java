package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
 * One application run of the render comparison with WordPress 7.1.3: the case files of one folder, all against one
 * fixture set on the harness's classic theme, rendered by WordPress and by this application and compared aspect by
 * aspect. {@link RenderParityDbTest} and {@link SingularRenderParityDbTest} each make one, with a folder of cases, a
 * fixture set and an output folder of their own; this application builds one site per run, so a fixture set needs a
 * run of its own.
 *
 * <p>Both runs read the one {@code render-parity-known-differences.txt}. A run asserts only the entries whose case-glob
 * matches one of its own cases (its run with a family filter, only the cases it runs), so an entry belongs to the
 * folder whose cases it matches. An entry whose case-glob matches cases of both folders, or of neither, fails both
 * runs. An entry that covers a comparison where both sides agree fails the run, and so does an entry of the run that
 * covers nothing, any other difference, and, without a filter, fewer comparisons than the run's minimum.
 */
final class RenderParityRun {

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

    /** The system property naming the case files to run: globs, comma-separated. */
    static final String FAMILY_FILTER = "render.parity.families";

    static final Path RESOURCES = Path.of("src", "test", "resources");

    /** The known differences of every run. */
    static final Path KNOWN = RESOURCES.resolve("render-parity-known-differences.txt");

    /** The case folders of the runs, one per run; an entry of {@link #KNOWN} matches the cases of one of them. */
    static final List<Path> CASE_FOLDERS =
            List.of(RESOURCES.resolve("render-cases"), RESOURCES.resolve("render-cases-singular"));

    /** The theme this application's settings describe: the harness's classic theme. */
    static final String THEME = WordPressRenderSite.CLASSIC_THEME;

    static final ObjectMapper JSON = new ObjectMapper();

    private final Path cases;
    private final String fixturesName;
    private final int minimum;
    private final Path out;

    /** The known differences again, to find an entry that covers a comparison where both sides agree. */
    private ParitySkipList audit = ParitySkipList.empty();

    private final List<String> masked = new ArrayList<>();

    /**
     * A run of the case files of {@code cases}, each naming the fixture set {@code fixturesName} and the classic theme,
     * with at least {@code minimum} comparisons when it runs them all, writing both sides' outputs to {@code out}.
     */
    RenderParityRun(Path cases, String fixturesName, int minimum, Path out) {
        this.cases = cases;
        this.fixturesName = fixturesName;
        this.minimum = minimum;
        this.out = out;
    }

    Path cases() {
        return cases;
    }

    Path out() {
        return out;
    }

    /** Builds the fixtures on both sides, renders every case of the run on both and compares them. */
    void run(URL root, QuarkWordRenderSide quarkword) throws Exception {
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
                        cases, filter.map(f -> " matching " + f).orElse(""))
                .isNotEmpty();
        for (RenderCases file : files) {
            // one fixture set per application: this side builds its site once, on a fresh database
            assertThat(file.fixturesName()).as("fixtures of every case file").isEqualTo(fixturesName);
            assertThat(file.theme()).as("theme of every case file").isEqualTo(THEME);
        }
        assertThat(entriesOfNoOrBothFolders())
                .as("entries of %s whose case-glob matches the cases of no run or of both", KNOWN)
                .isEmpty();
        Files.createDirectories(out);
        Path known = knownDifferencesOf(files);
        audit = ParitySkipList.load(known);
        masked.clear();
        ParityRun run = new ParityRun("render-parity", ParitySkipList.load(known), out.resolve("failures.json"));
        ArrayNode dump = JSON.createArrayNode();
        try (WordPressRenderSite wordpress =
                WordPressRenderSite.start(files.get(0).fixtures(), THEME)) {
            quarkword.build(files.get(0).fixtures(), wordpress.imageEditor());
            dump(
                    out.resolve("ids.json"),
                    JSON.createObjectNode()
                            .<ObjectNode>putPOJO("wordpress", wordpress.ids())
                            .putPOJO("quarkword", quarkword.ids()));
            for (RenderCases file : files) {
                List<RenderCase> all = file.cases();
                for (int from = 0; from < all.size(); from += WordPressRenderSite.MAX_BATCH) {
                    List<RenderCase> batch =
                            all.subList(from, Math.min(all.size(), from + WordPressRenderSite.MAX_BATCH));
                    Map<String, RenderResult> wp = wordpress.renderAll(batch);
                    for (RenderCase c : batch) {
                        RenderResult left = wp.get(c.id());
                        RenderResult right = quarkword.render(c, left.renderedAtEpochSecond(), root);
                        compare(run, file, c, left, right, dump);
                    }
                }
            }
        }
        dump(out.resolve("renders.json"), dump);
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
        Files.writeString(out.resolve("differences.tsv"), differences);
        System.out.println("render-parity " + cases.getFileName() + ": " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences"
                + filter.map(f -> ", case files " + f).orElse(""));
        assertThat(masked)
                .as("comparisons that match WordPress but a known difference covers (narrow the entry)")
                .isEmpty();
        run.assertParity(filter.isPresent() ? 0 : minimum);
    }

    /** Normalises both sides' outputs, each with its own session, and compares every aspect. */
    private void compare(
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
    private void compare(ParityRun run, String caseId, String aspect, String wp, String qw) {
        if (audit.find(caseId, aspect).isPresent() && wp.equals(qw)) {
            masked.add(caseId + " " + aspect);
        }
        run.compare(caseId, aspect, wp, qw);
    }

    /** Every case file of the run, in name order; with a filter, only the files whose name matches one of its globs. */
    List<RenderCases> caseFiles(Optional<List<String>> filter) throws IOException {
        return caseFiles(cases, filter);
    }

    /** Every case file of {@code folder}, in name order; with a filter, only the files whose name matches it. */
    static List<RenderCases> caseFiles(Path folder, Optional<List<String>> filter) throws IOException {
        List<RenderCases> files = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return files;
        }
        try (Stream<Path> listed = Files.list(folder)) {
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
     * The known differences the run asserts: the entries whose case-glob matches a case of {@code files}, written to a
     * file of the run's own. The entries of the other run's cases, and of the cases a filter leaves out, cover nothing
     * in this run, and the {@code none} lines are never asserted.
     */
    Path knownDifferencesOf(List<RenderCases> files) throws IOException {
        List<String> ids = caseIds(files);
        StringBuilder kept = new StringBuilder();
        for (String text : entries()) {
            String caseGlob = caseGlob(text);
            if (!caseGlob.equals("none") && ids.stream().anyMatch(id -> CaseGlob.matches(caseGlob, id))) {
                kept.append(text).append('\n');
            }
        }
        Files.createDirectories(out);
        Path file = out.resolve("known-differences-filtered.txt");
        Files.writeString(file, kept);
        return file;
    }

    /**
     * The entries of {@link #KNOWN} (other than {@code none} lines) whose case-glob matches the cases of none of the
     * {@link #CASE_FOLDERS}, or of more than one: such an entry would be asserted by no run, or by two.
     */
    static List<String> entriesOfNoOrBothFolders() throws IOException {
        List<List<String>> idsByFolder = new ArrayList<>();
        for (Path folder : CASE_FOLDERS) {
            idsByFolder.add(caseIds(caseFiles(folder, Optional.empty())));
        }
        List<String> wrong = new ArrayList<>();
        for (String text : entries()) {
            String caseGlob = caseGlob(text);
            if (caseGlob.equals("none")) {
                continue;
            }
            long folders = idsByFolder.stream()
                    .filter(ids -> ids.stream().anyMatch(id -> CaseGlob.matches(caseGlob, id)))
                    .count();
            if (folders != 1) {
                wrong.add(text + " (matches the cases of " + folders + " folders)");
            }
        }
        return wrong;
    }

    private static List<String> caseIds(List<RenderCases> files) {
        return files.stream()
                .flatMap(f -> f.cases().stream())
                .map(RenderCase::id)
                .toList();
    }

    /** The entries of {@link #KNOWN}, stripped, without blank and comment lines. */
    private static List<String> entries() throws IOException {
        List<String> entries = new ArrayList<>();
        for (String line : Files.readAllLines(KNOWN, StandardCharsets.UTF_8)) {
            String text = line.strip();
            if (!text.isEmpty() && !text.startsWith("#")) {
                entries.add(text);
            }
        }
        return entries;
    }

    private static String caseGlob(String entry) {
        int end = 0;
        while (end < entry.length() && !Character.isWhitespace(entry.charAt(end))) {
            end++;
        }
        return entry.substring(0, end);
    }

    private static void dump(Path file, JsonNode value) throws IOException {
        Files.writeString(file, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(value));
    }
}
