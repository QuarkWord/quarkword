package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource.DataSourceLiteral;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.core.ContentFilter;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.wporacle.DeltaShrinker;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wporacle.PhpOracle;
import org.quarkword.testing.wprenderparity.CaseGlob;
import org.quarkword.testing.wprenderparity.RenderNormalizer;
import org.quarkword.testing.wpscenario.WordPressTree;

/**
 * The markup comparison of the core blocks with WordPress 7.1.3, run once per theme by {@code ClassicMarkupParityTest},
 * {@code LbMarkupParityTest} and {@code LbtopMarkupParityTest}. WordPress is booted without a database by
 * {@code src/test/php/markup-driver.php} on the theme, and renders every case in a fresh process; this module renders
 * the same markup in an application whose global settings and theme supports are WordPress's own for that theme
 * ({@link RecordedThemeSettings}), each case in a fresh request ({@link CoreRenders}). Interactivity directives are
 * compared as emitted, unprocessed.
 *
 * <p>The cases are the hand cases of {@code markup-parity-cases.json} for the theme, and on {@value #GENERATED_THEME}
 * {@value #GENERATED_PER_FAMILY} generated cases of each family of {@link #FAMILIES} ({@link MarkupArbitraries}, seeded
 * {@code core-blocks-<family>}). Each side's output is normalised by its own {@link RenderNormalizer.Session} (uniqid
 * values numbered, in the order of {@link #ASPECTS}), and every aspect is compared. The run fails on any difference,
 * on a QuarkWord exception, on a PHP error WordPress raised in a case, and below {@link #MIN_COMPARISONS}. A generated
 * case that differs is shrunk and written with its input to {@code target/markup-parity-failures-<theme>.json}.
 *
 * <p>Deliberate differences are listed in {@code markup-parity-known-differences.txt} ({@code <case-glob> <aspect>
 * <label> <reason>}, the labels being rows of the module README's "Differences from WordPress"). Each theme's run
 * asserts the entries whose case-glob matches one of its cases: an entry that covers a comparison where both sides
 * agree fails it. An entry matching no case of any theme fails every run. {@code -Dmarkup.parity.families=<glob>[,...]}
 * runs only the families named (hand and generated), asserts only the entries of the cases run, and skips the minimum.
 * Active only with {@code -Pwp-parity}.
 */
public final class CoreBlocksMarkupParity {

    /** The aspects compared for every case, in the order each side's normalisation sees them. */
    static final List<String> ASPECTS = List.of(
            "html", "styles", "scriptModules", "interactivityState", "interactivityConfig", "supportCss", "footer");

    /** The themes of the comparison; each has its own test class. */
    static final List<String> THEMES = List.of("qwclassic", "lb", "lbtop");

    /** The theme the generated families run on. */
    static final String GENERATED_THEME = "qwclassic";

    /** Generated cases per family. */
    static final int GENERATED_PER_FAMILY = 2_000;

    /**
     * The comparisons each theme's full run must make: its green count (every aspect of every case, less the
     * comparisons the known differences cover, which do not count) less 1. The full run was green with 269,902
     * comparisons on qwclassic, 1,477 on lb and 1,264 on lbtop, seven aspects a case. On qwclassic: 562 hand cases
     * (bindings 115, tabs 75, accordion 70, gallery 62, button 61, icon 42, file 38, lightbox 24, image 17, post-date
     * 9, paragraph, heading and navigation-link 5 each, details 5, playlist 5, search 4, social-link 4, cover 4,
     * shortcode 3, site-title 3, media-text 2, and footnotes, list, home-link and navigation-overlay-close 1 each) and
     * the nineteen generated families of 2,000 cases each (paragraph, heading, list, details, shortcode, button, file,
     * icon, image, lightbox, gallery, accordion, tabs, post-date, navigation-link, search, social-link, playlist and
     * bindings), 32 comparisons covered. On lb: 212 hand cases (bindings 114, button 25, gallery 8, lightbox 6,
     * heading, icon and playlist 5 each, details, file, image, paragraph, search and social-link 4 each, accordion,
     * site-title and tabs 3 each, cover, media-text and shortcode 2 each, and footnotes, list, home-link,
     * navigation-link and navigation-overlay-close 1 each), 7 covered. On lbtop: 181 hand cases (bindings 114, button
     * 8, heading and playlist 5 each, icon, details, file, paragraph, search and social-link 4 each, accordion,
     * site-title and tabs 3 each, cover, gallery, image, media-text and shortcode 2 each, and footnotes, lightbox,
     * list, home-link, navigation-link and navigation-overlay-close 1 each), 3 covered. Raise them with the cases
     * added.
     */
    static final Map<String, Integer> MIN_COMPARISONS = Map.of("qwclassic", 269_901, "lb", 1_476, "lbtop", 1_263);

    /** The generated families, by name, in run order. */
    static final Map<String, Supplier<Gen<String>>> FAMILIES = families();

    /** The system property naming the families to run: globs, comma-separated. */
    static final String FAMILY_FILTER = "markup.parity.families";

    static final Path RESOURCES = Path.of("src", "test", "resources", "org", "quarkword", "coreblocks", "deployment");

    static final Path CASES = RESOURCES.resolve("markup-parity-cases.json");

    static final Path KNOWN = RESOURCES.resolve("markup-parity-known-differences.txt");

    static final Path OUT = Path.of("target", "markup-parity");

    /** The id prefix of generated cases: {@code g-<family>-<n>}. */
    static final String GENERATED = "g-";

    /** The most cases one oracle call runs. */
    static final int ORACLE_BATCH = 2_500;

    static final int SHRUNK_CASES = 3;

    static final int SHRINK_ROUNDS = 12;

    /** One case: markup rendered with {@code do_blocks}, or through {@code the_content} when {@code content}. */
    record MarkupCase(String id, String title, String theme, String family, String markup, boolean content) {}

    private CoreBlocksMarkupParity() {}

    private static Map<String, Supplier<Gen<String>>> families() {
        Map<String, Supplier<Gen<String>>> families = new LinkedHashMap<>();
        families.put("paragraph", MarkupArbitraries::paragraph);
        families.put("heading", MarkupArbitraries::heading);
        families.put("list", MarkupArbitraries::list);
        families.put("details", MarkupArbitraries::details);
        families.put("shortcode", MarkupArbitraries::shortcode);
        families.put("button", MarkupArbitraries::button);
        families.put("file", MarkupArbitraries::file);
        families.put("icon", MarkupArbitraries::icon);
        families.put("image", MarkupArbitraries::image);
        families.put("lightbox", MarkupArbitraries::lightbox);
        families.put("gallery", MarkupArbitraries::gallery);
        families.put("accordion", MarkupArbitraries::accordion);
        families.put("tabs", MarkupArbitraries::tabs);
        families.put("post-date", MarkupArbitraries::postDate);
        families.put("navigation-link", MarkupArbitraries::navigationLink);
        families.put("search", MarkupArbitraries::search);
        families.put("social-link", MarkupArbitraries::socialLink);
        families.put("playlist", MarkupArbitraries::playlist);
        families.put("bindings", MarkupArbitraries::bindings);
        return families;
    }

    /** The test application of {@code theme}'s run, with WordPress's settings for the theme. */
    static QuarkusExtensionTest app(String theme, Class<?> test) {
        return RecordedThemeSettings.install(
                theme,
                test,
                CoreBlocksMarkupParity.class,
                CoreRenders.class,
                MarkupArbitraries.class,
                Jdbc.class,
                EchoBindingSource.class);
    }

    /**
     * Runs {@code theme}'s comparison on a site that WordPress's driver also boots: the main site's {@code home} and
     * {@code siteurl} are {@code http://example.org} and its name is {@code Test} while it runs, then they are put back.
     */
    static void run(String theme, BlockRendering rendering, List<ContentFilter> chain) throws Exception {
        AgroalDataSource dataSource = Arc.container()
                .select(AgroalDataSource.class, new DataSourceLiteral("quarkword"))
                .get();
        Map<String, String> before = new LinkedHashMap<>();
        for (Map.Entry<String, String> option : DRIVER_SITE.entrySet()) {
            List<String> row = Jdbc.firstRow(
                    dataSource, "select value from qw_option where site_id = 1 and name = ?", option.getKey());
            assertThat(row).as("the main site's %s", option.getKey()).hasSize(1);
            before.put(option.getKey(), row.get(0));
        }
        try {
            DRIVER_SITE.forEach((name, json) -> siteOption(dataSource, name, json));
            compare(theme, rendering, chain);
        } finally {
            before.forEach((name, json) -> siteOption(dataSource, name, json));
        }
    }

    /** The main site's options as WordPress's driver sets them, as JSON texts. */
    private static final Map<String, String> DRIVER_SITE =
            Map.of("home", "\"http://example.org\"", "siteurl", "\"http://example.org\"", "blogname", "\"Test\"");

    private static void siteOption(AgroalDataSource dataSource, String name, String json) {
        String value = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        Jdbc.update(
                dataSource, "update qw_option set value = " + value + " where site_id = 1 and name = ?", json, name);
    }

    private static void compare(String theme, BlockRendering rendering, List<ContentFilter> chain) throws Exception {
        Optional<List<String>> filter = familyFilter();
        List<MarkupCase> all = allCases();
        List<MarkupCase> cases = new ArrayList<>();
        for (MarkupCase c : all) {
            if (c.theme().equals(theme)
                    && filter.map(globs -> matchesAny(globs, c.family())).orElse(true)) {
                cases.add(c);
            }
        }
        if (cases.isEmpty() && filter.isPresent()) {
            System.out.println("core-blocks markup parity (" + theme + "): no case of the families " + filter.get());
            return;
        }
        assertThat(cases).as("cases of the theme %s", theme).isNotEmpty();
        Files.createDirectories(OUT);

        List<String> problems = new ArrayList<>(checkKnownDifferences(all, filter.isPresent()));
        ParitySkipList known = knownDifferencesOf(theme, cases);
        ParityRun run = new ParityRun(
                "core-blocks markup (" + theme + ")",
                known,
                Path.of("target", "markup-parity-failures-" + theme + ".json"));

        PhpOracle oracle = oracle(theme);
        Map<String, JsonNode> results = wordPress(oracle, cases);
        List<String> notices = new ArrayList<>();
        List<String> throwsSeen = new ArrayList<>();
        List<String> masked = new ArrayList<>();
        Map<String, MarkupCase> generated = new LinkedHashMap<>();
        ArrayNode dump = OracleJson.MAPPER.createArrayNode();
        for (MarkupCase c : cases) {
            JsonNode wp = results.get(c.id());
            assertThat(wp).as("WordPress's answer for %s", c.id()).isNotNull();
            if (!wp.path("notices").isEmpty()) {
                notices.add(c.id() + ": " + wp.path("notices"));
            }
            if (c.id().startsWith(GENERATED)) {
                generated.put(c.id(), c);
                run.generated(c.id(), c.markup());
            }
            long at = Instant.now().getEpochSecond();
            Rendered qw = ours(rendering, chain, c, throwsSeen);
            Map<String, String> left =
                    aspects(wp, wp.path("renderedAtEpochSecond").asLong());
            Map<String, String> right = aspects(qw, at);
            for (String aspect : ASPECTS) {
                if (known.find(c.id(), aspect).isPresent() && left.get(aspect).equals(right.get(aspect))) {
                    masked.add(c.id() + " " + aspect);
                }
                run.compare(c.id(), aspect, left.get(aspect), right.get(aspect));
            }
            ObjectNode one = dump.addObject().put("case", c.id()).put("markup", c.markup());
            left.forEach(one.putObject("wordpress")::put);
            right.forEach(one.putObject("quarkword")::put);
        }
        Files.writeString(
                OUT.resolve("renders-" + theme + ".json"),
                OracleJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(dump));
        AtomicInteger shrinkRounds = new AtomicInteger();
        for (String id : run.failedGeneratedCases().stream().limit(SHRUNK_CASES).toList()) {
            MarkupCase c = generated.get(id);
            String shrunk = DeltaShrinker.shrink(
                    c.markup(),
                    candidates -> stillDiffer(oracle, rendering, chain, c, candidates, shrinkRounds.getAndIncrement()),
                    SHRINK_ROUNDS);
            run.shrunk(id, shrunk);
        }
        System.out.println("core-blocks markup parity (" + theme + "): " + cases.size() + " cases ("
                + generated.size() + " generated), " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences"
                + filter.map(f -> ", families " + f).orElse(""));

        assertThat(problems).as("known differences of %s", KNOWN).isEmpty();
        assertThat(notices).as("PHP errors WordPress raised in a case").isEmpty();
        assertThat(masked)
                .as("comparisons that match WordPress but a known difference covers (narrow the entry)")
                .isEmpty();
        run.assertParity(filter.isPresent() ? 0 : MIN_COMPARISONS.get(theme));
        // a known difference may excuse a difference from WordPress, never a QuarkWord exception
        assertThat(throwsSeen).as("cases where QuarkWord threw").isEmpty();
    }

    /** The hand cases of every theme, then each family's generated cases. */
    static List<MarkupCase> allCases() throws IOException {
        List<MarkupCase> cases = new ArrayList<>(handCases());
        for (Map.Entry<String, Supplier<Gen<String>>> family : FAMILIES.entrySet()) {
            List<String> markups = GeneratedCases.sample(
                    family.getValue().get(), "core-blocks-" + family.getKey(), GENERATED_PER_FAMILY);
            for (int i = 0; i < markups.size(); i++) {
                String id = GENERATED + family.getKey() + "-" + i;
                cases.add(new MarkupCase(id, id, GENERATED_THEME, family.getKey(), markups.get(i), false));
            }
        }
        return cases;
    }

    /** The hand cases, checked: known themes and families, unique ids. */
    static List<MarkupCase> handCases() throws IOException {
        JsonNode tree = OracleJson.MAPPER.readTree(Files.readString(CASES, StandardCharsets.UTF_8));
        assertThat(tree.isArray()).as("%s holds an array", CASES).isTrue();
        List<MarkupCase> cases = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (JsonNode node : tree) {
            MarkupCase c = new MarkupCase(
                    text(node, "id"),
                    text(node, "title"),
                    text(node, "theme"),
                    text(node, "family"),
                    text(node, "markup"),
                    node.path("content").asBoolean(false));
            assertThat(ids.add(c.id())).as("case id %s is unique", c.id()).isTrue();
            assertThat(c.id()).as("hand case id").doesNotStartWith(GENERATED);
            assertThat(THEMES).as("theme of %s", c.id()).contains(c.theme());
            cases.add(c);
        }
        return cases;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        assertThat(value != null && value.isTextual())
                .as("%s of case %s", field, node)
                .isTrue();
        return value.textValue();
    }

    private static Optional<List<String>> familyFilter() {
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
     * The problems of the known-differences file as a whole: an unknown aspect, and (in a full run) an entry whose
     * case-glob matches no case of any theme.
     */
    static List<String> checkKnownDifferences(List<MarkupCase> all, boolean filtered) throws IOException {
        List<String> problems = new ArrayList<>();
        for (String[] entry : entries(Files.readAllLines(KNOWN, StandardCharsets.UTF_8))) {
            if (!ASPECTS.contains(entry[1])) {
                problems.add(String.join(" ", entry) + ": unknown aspect " + entry[1]);
            }
            if (!filtered
                    && !entry[0].equals("none")
                    && all.stream().noneMatch(c -> CaseGlob.matches(entry[0], c.id()))) {
                problems.add(String.join(" ", entry) + ": matches no case; remove it");
            }
        }
        return problems;
    }

    /** The entries whose case-glob matches one of {@code cases}, as a known-differences list of their own. */
    static ParitySkipList knownDifferencesOf(String theme, List<MarkupCase> cases) throws IOException {
        StringBuilder text = new StringBuilder();
        for (String line : Files.readAllLines(KNOWN, StandardCharsets.UTF_8)) {
            String[] entry = entry(line);
            if (entry != null
                    && !entry[0].equals("none")
                    && cases.stream().anyMatch(c -> CaseGlob.matches(entry[0], c.id()))) {
                text.append(line.strip()).append('\n');
            }
        }
        Files.createDirectories(OUT);
        Path file = OUT.resolve("known-differences-" + theme + ".txt");
        Files.writeString(file, text);
        return ParitySkipList.load(file);
    }

    /** The entries of a known-differences file: case-glob, aspect, label and reason. */
    static List<String[]> entries(List<String> lines) {
        List<String[]> out = new ArrayList<>();
        for (String line : lines) {
            String[] entry = entry(line);
            if (entry != null) {
                out.add(entry);
            }
        }
        return out;
    }

    private static String[] entry(String line) {
        String text = line.strip();
        if (text.isEmpty() || text.startsWith("#")) {
            return null;
        }
        String[] fields = new String[4];
        int at = 0;
        for (int i = 0; i < 3; i++) {
            int end = at;
            while (end < text.length() && !Character.isWhitespace(text.charAt(end))) {
                end++;
            }
            fields[i] = text.substring(at, end);
            at = end;
            while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
                at++;
            }
        }
        fields[3] = text.substring(at);
        assertThat(fields[3]).as("reason of the known difference %s", text).isNotEmpty();
        return fields;
    }

    /** Whether {@code text} matches one of the globs. */
    static boolean matchesAny(List<String> globs, String text) {
        return globs.stream().anyMatch(g -> CaseGlob.matches(g, text));
    }

    private static PhpOracle oracle(String theme) throws IOException, InterruptedException {
        Path wordpress = WordPressTree.ensure(System.getProperty("wp.version"));
        return PhpOracle.create(wordpress).withEnvironment("QW_THEME", theme);
    }

    /** WordPress's answer to every case, in batches of at most {@link #ORACLE_BATCH}. */
    private static Map<String, JsonNode> wordPress(PhpOracle oracle, List<MarkupCase> cases)
            throws IOException, InterruptedException {
        Map<String, JsonNode> results = new HashMap<>();
        for (int from = 0; from < cases.size(); from += ORACLE_BATCH) {
            List<PhpOracle.Case> batch = new ArrayList<>();
            for (MarkupCase c : cases.subList(from, Math.min(cases.size(), from + ORACLE_BATCH))) {
                batch.add(new PhpOracle.Case(c.id(), input(c)));
            }
            results.putAll(oracle.run(RecordedThemeSettings.DRIVER, batch));
        }
        return results;
    }

    private static ObjectNode input(MarkupCase c) {
        return OracleJson.MAPPER
                .createObjectNode()
                .put("fn", "do_blocks")
                .put("markup", c.markup())
                .put("content", c.content());
    }

    /** QuarkWord's render; an exception is recorded and rendered as its text. */
    private static Rendered ours(
            BlockRendering rendering, List<ContentFilter> chain, MarkupCase c, List<String> throwsSeen) {
        try {
            return c.content()
                    ? CoreRenders.theContent(chain, c.markup(), CoreRenders.contentPost(c.markup()))
                    : CoreRenders.doBlocks(rendering, c.markup(), Optional.empty());
        } catch (RuntimeException e) {
            throwsSeen.add(c.id() + ": " + e);
            return new Rendered("threw " + e, List.of(), List.of(), Map.of(), Map.of(), "", List.of());
        }
    }

    /** WordPress's answer, normalised in the order of {@link #ASPECTS}. */
    private static Map<String, String> aspects(JsonNode wp, long renderedAt) {
        RenderNormalizer.Session session = new RenderNormalizer.Session(Map.of(), Map.of(), renderedAt);
        Map<String, String> out = new LinkedHashMap<>();
        out.put("html", session.html(wp.path("html").asText()));
        out.put("styles", joined(wp.path("styles")));
        out.put("scriptModules", joined(wp.path("scriptModules")));
        out.put(
                "interactivityState",
                session.json(RenderNormalizer.nonEmptyStores(wp.path("interactivityState")))
                        .toString());
        out.put(
                "interactivityConfig",
                session.json(RenderNormalizer.nonEmptyStores(wp.path("interactivityConfig")))
                        .toString());
        out.put("supportCss", session.html(wp.path("supportCss").asText()));
        ArrayNode footer = OracleJson.MAPPER.createArrayNode();
        wp.path("footer").forEach(part -> footer.add(session.html(part.asText())));
        out.put("footer", footer.toString());
        return out;
    }

    /** QuarkWord's render, normalised as WordPress's answer is. */
    private static Map<String, String> aspects(Rendered qw, long renderedAt) {
        ObjectNode as = OracleJson.MAPPER.createObjectNode();
        as.put("html", qw.html());
        as.set("styles", OracleJson.MAPPER.valueToTree(qw.styles()));
        as.set("scriptModules", OracleJson.MAPPER.valueToTree(qw.scriptModules()));
        as.set("interactivityState", byNamespace(qw.interactivityState()));
        as.set("interactivityConfig", byNamespace(qw.interactivityConfig()));
        as.put("supportCss", qw.supportCss());
        as.set("footer", OracleJson.MAPPER.valueToTree(qw.footer()));
        return aspects(as, renderedAt);
    }

    /**
     * The stores by namespace, each as PHP encodes it: a namespace whose keys are {@code 0, 1, ...} in order (a tabs
     * block anchored {@code 0.5} keys its list {@code 0}) is a list, as the interactivity data documents it.
     */
    private static ObjectNode byNamespace(Map<String, ObjectNode> data) {
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        data.forEach((namespace, value) -> out.set(namespace, phpShaped(value)));
        return out;
    }

    private static JsonNode phpShaped(ObjectNode value) {
        int index = 0;
        for (Map.Entry<String, JsonNode> entry : value.properties()) {
            if (!entry.getKey().equals(Integer.toString(index++))) {
                return value;
            }
        }
        if (value.isEmpty()) {
            return value;
        }
        ArrayNode list = OracleJson.MAPPER.createArrayNode();
        value.forEach(list::add);
        return list;
    }

    private static String joined(JsonNode array) {
        List<String> items = new ArrayList<>();
        array.forEach(item -> items.add(item.asText()));
        return String.join(" ", items);
    }

    /** One oracle run for a shrinking round: which candidates still differ from WordPress in some aspect. */
    private static List<Boolean> stillDiffer(
            PhpOracle oracle,
            BlockRendering rendering,
            List<ContentFilter> chain,
            MarkupCase c,
            List<String> candidates,
            int round) {
        try {
            List<MarkupCase> probes = new ArrayList<>();
            for (int i = 0; i < candidates.size(); i++) {
                String id = "shrink-" + round + "-" + i;
                probes.add(new MarkupCase(id, id, c.theme(), c.family(), candidates.get(i), c.content()));
            }
            Map<String, JsonNode> results = wordPress(oracle, probes);
            List<Boolean> verdicts = new ArrayList<>();
            for (MarkupCase probe : probes) {
                long at = Instant.now().getEpochSecond();
                Rendered qw = ours(rendering, chain, probe, new ArrayList<>());
                JsonNode wp = results.get(probe.id());
                verdicts.add(
                        !aspects(wp, wp.path("renderedAtEpochSecond").asLong()).equals(aspects(qw, at)));
            }
            return verdicts;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
