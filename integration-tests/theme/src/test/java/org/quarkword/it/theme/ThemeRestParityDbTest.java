package org.quarkword.it.theme;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wprestparity.Exchange;
import org.quarkword.testing.wprestparity.Normalizer;
import org.quarkword.testing.wprestparity.RestCall;
import org.quarkword.testing.wprestparity.RestComparison;
import org.quarkword.testing.wprestparity.RestScenario;
import org.quarkword.testing.wprestparity.RestScenarios;
import org.quarkword.testing.wprestparity.Side;
import org.quarkword.testing.wprestparity.WordPressRestSite;
import org.quarkword.testing.wpscenario.ScenarioDatabase;
import org.quarkword.testing.wpscenario.WordPressScenarioOracle;
import org.quarkword.testing.wpscenario.WordPressTree;

/**
 * The REST API (wp/v2) of block themes against WordPress 7.1.3 over HTTP: every scenario of {@link
 * RestScenarios#themes()} runs on a fresh subdirectory site on both sides, its first setup step choosing the site's
 * theme (QuarkWord's own block theme {@code qwrest}, its child {@code qwrestkid}, or WordPress's default theme), and
 * the answers are compared after normalisation. WordPress is served by {@code php -S} on its own MySQL container with
 * this application's {@code qwrest} and {@code qwrestkid} folders copied into its tree, byte for byte (its default
 * theme is the pinned release's own); QuarkWord is this application, with Keycloak tokens. Deliberate differences are
 * listed in {@code theme-rest-parity-known-differences.txt}, each with its README label ({@link
 * ThemeRestKnownDifferenceLabelsTest}); a listed difference that no longer differs fails the run, and so does a
 * scenario that compared nothing, a missing scenario, or fewer comparisons than {@link #MIN_COMPARISONS}. No scenario
 * needs an image editor, so nothing is skipped. Runs with {@code -Pwp-parity} only, and then fails without a container
 * runtime instead of skipping.
 */
@QuarkusTest
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class ThemeRestParityDbTest {

    /**
     * The comparisons of the run that added the template lists for a wp_id of zero or less (10578 over t01 to t10c,
     * the known differences not counted), less one: the run skips nothing, so any comparison lost fails it.
     */
    static final int MIN_COMPARISONS = 10577;

    static final Path KNOWN = Path.of("src", "test", "resources", "theme-rest-parity-known-differences.txt");

    static final Path DUMPS = Path.of("target", "theme-rest-parity");

    /** This application's copies of QuarkWord's own block themes, which WordPress's side installs too. */
    static final Path THEMES = Path.of("src", "main", "resources", "META-INF", "quarkword", "themes");

    static final List<String> OWN_THEMES = List.of("qwrest", "qwrestkid");

    @TestHTTPResource("/")
    URL root;

    KeycloakTestClient keycloak = new KeycloakTestClient();

    /** One side's run of a scenario: its refs (starting, setup and created by requests) and its answers. */
    record Run(Map<String, Long> refs, List<Exchange> exchanges) {}

    @Test
    void theBlockThemesRestAnswersAreWordPresss() throws Exception {
        assertThat(ScenarioDatabase.runtimeAvailable())
                .as("the block themes' REST parity run (-Pwp-parity) needs a container runtime")
                .isTrue();
        List<RestScenario> scenarios = RestScenarios.themes();
        assertThat(scenarios).as("the block themes' scenarios").isNotEmpty();
        assertThat(scenarios)
                .as("no theme scenario needs an image editor: nothing is skipped")
                .noneMatch(RestScenario::editor);
        // -Drest.parity.only=t01 narrows the run to scenarios whose ids start so (local debugging only)
        String only = System.getProperty("rest.parity.only", "");
        if (!only.isEmpty()) {
            List<String> prefixes = List.of(only.split(","));
            scenarios = scenarios.stream()
                    .filter(s -> prefixes.stream().anyMatch(p -> s.id().startsWith(p)))
                    .toList();
        }
        Files.createDirectories(DUMPS);
        List<String> comparedNothing = new ArrayList<>();
        ParityRun run = new ParityRun(
                "theme-rest-parity", ParitySkipList.load(KNOWN), Path.of("target", "theme-rest-parity-failures.json"));
        try (ThemeRestSide quarkword = new ThemeRestSide(root.toURI(), keycloak);
                ScenarioDatabase database = ScenarioDatabase.start();
                Side wordpress = Side.wordpress(start(database))) {
            assertUsersInWordPressOrder(quarkword.userIds());
            for (RestScenario scenario : scenarios) {
                Run wp = run(wordpress, scenario);
                Run qp = run(quarkword, scenario);
                dump(scenario, wp, qp);
                int before = run.comparisons();
                new RestComparison(wp.refs(), qp.refs(), scenario.sitePath())
                        .compare(scenario, wp.exchanges(), qp.exchanges(), run);
                if (run.comparisons() == before) {
                    comparedNothing.add(scenario.id());
                }
            }
        }
        System.out.println("theme-rest-parity: " + scenarios.size() + " scenarios, " + run.comparisons()
                + " comparisons, " + run.mismatches().size() + " differences");
        StringBuilder all = new StringBuilder();
        for (ParityRun.Mismatch m : run.mismatches()) {
            all.append(m.caseId())
                    .append('\t')
                    .append(m.aspect())
                    .append('\t')
                    .append(m.wordpress())
                    .append('\t')
                    .append(m.quarkword())
                    .append('\n');
        }
        Files.writeString(DUMPS.resolve("differences.tsv"), all);
        run.assertParity(MIN_COMPARISONS);
        assertThat(comparedNothing)
                .as("scenarios every aspect of which is a known difference")
                .isEmpty();
    }

    /**
     * Fails unless the five users' QuarkWord ids rise in WordPress's order of creation (alice, bob, carol, dave, erin),
     * as answers naming users in id order need. The application creates the five profiles in that order at start
     * ({@code ItFixtureUsers}).
     */
    static void assertUsersInWordPressOrder(Map<String, Long> ids) {
        List<String> order = List.of("alice", "bob", "carol", "dave", "erin");
        assertThat(ids.keySet()).as("the five users").containsExactlyElementsOf(order);
        assertThat(order.stream().map(ids::get).toList())
                .as("QuarkWord ids of %s must rise in WordPress's order of creation; got %s", order, ids)
                .isSorted()
                .doesNotHaveDuplicates();
    }

    /**
     * WordPress with this application's own block themes copied into its tree, the installing super admin as the
     * current user while its template network is created (harness rule, as the other REST parity run).
     */
    private static WordPressRestSite start(ScenarioDatabase database) throws Exception {
        System.setProperty(WordPressScenarioOracle.INSTALLER_CURRENT_USER, "true");
        WordPressRestSite site;
        try {
            site = WordPressRestSite.start(
                    WordPressTree.ensure(System.getProperty("wp.version")),
                    database,
                    System.getProperty("wp.php", "php"));
        } finally {
            System.clearProperty(WordPressScenarioOracle.INSTALLER_CURRENT_USER);
        }
        try {
            Map<String, Path> themes = new LinkedHashMap<>();
            for (String theme : OWN_THEMES) {
                themes.put(theme, THEMES.resolve(theme).toAbsolutePath());
            }
            return site.withThemes(themes);
        } catch (Exception | Error e) {
            site.close();
            throw e;
        }
    }

    /**
     * Creates the scenario's site, runs its setup and sends its requests. An item a request created (a 201 answer with
     * an id) becomes the ref {@code <kind>:new-req<n>}, so later answers name it the same way on both sides.
     */
    static Run run(Side side, RestScenario scenario) throws Exception {
        Side.ScenarioSite site = side.newSite(scenario.id());
        Map<String, Long> refs = new LinkedHashMap<>(site.refs());
        refs.putAll(side.setUp(site.path(), scenario));
        List<Exchange> exchanges = new ArrayList<>();
        for (int i = 0; i < scenario.requests().size(); i++) {
            RestCall call = scenario.requests().get(i);
            Exchange exchange = side.send(site.path(), scenario.call(i, refs));
            exchanges.add(exchange);
            JsonNode answer = exchange.status() == 201 ? RestComparison.jsonBody(exchange) : MissingNode.getInstance();
            JsonNode id = answer.path("id");
            Normalizer.Kind kind = Normalizer.Kind.ofTarget(call.target());
            if (id.isIntegralNumber() && kind != Normalizer.Kind.ANY) {
                refs.put(kind.prefix() + ":new-req" + (i + 1), id.longValue());
            }
        }
        return new Run(refs, exchanges);
    }

    /** Writes both sides' answers to {@code target/theme-rest-parity/<id>.json}, for reading a difference. */
    static void dump(RestScenario scenario, Run wp, Run qp) throws Exception {
        ObjectNode out = OracleJson.MAPPER.createObjectNode();
        out.put("id", scenario.id());
        out.putPOJO("wordpressRefs", wp.refs());
        out.putPOJO("quarkwordRefs", qp.refs());
        ArrayNode requests = out.putArray("requests");
        for (int i = 0; i < qp.exchanges().size(); i++) {
            ObjectNode entry = requests.addObject();
            entry.put("method", qp.exchanges().get(i).call().method());
            if (i < wp.exchanges().size()) {
                entry.put("wordpressTarget", wp.exchanges().get(i).call().target());
                entry.set("wordpress", side(wp.exchanges().get(i)));
            }
            entry.put("quarkwordTarget", qp.exchanges().get(i).call().target());
            entry.set("quarkword", side(qp.exchanges().get(i)));
        }
        OracleJson.MAPPER
                .writerWithDefaultPrettyPrinter()
                .writeValue(DUMPS.resolve(scenario.id() + ".json").toFile(), out);
    }

    private static ObjectNode side(Exchange exchange) {
        ObjectNode node = OracleJson.MAPPER.createObjectNode();
        node.put("status", exchange.status());
        ObjectNode headers = node.putObject("headers");
        exchange.headers()
                .forEach((name, lines) -> headers.put(name.toLowerCase(Locale.ROOT), String.join(" | ", lines)));
        node.put("body", exchange.text());
        return node;
    }
}
