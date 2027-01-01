package org.quarkword.it.theme;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wprestparity.EditorPreloadPaths;
import org.quarkword.testing.wprestparity.Exchange;
import org.quarkword.testing.wprestparity.RestCall;
import org.quarkword.testing.wprestparity.RestClient;
import org.quarkword.testing.wprestparity.RestScenario;
import org.quarkword.testing.wprestparity.RestScenario.SetupStep;
import org.quarkword.testing.wprestparity.Side;
import org.quarkword.testing.wprestparity.WordPressRestSite;

/**
 * The QuarkWord side of the block themes' REST parity comparison: this test application, reached over HTTP with the
 * dev realm's Keycloak tokens, every request naming {@code localhost} as its host (the network's domain). A scenario's
 * site is created by alice through the setup resource, with {@code /%postname%/} permalinks as on WordPress's side and
 * the five users given their WordPress roles there (the dev realm gives site roles to no one, so they come from
 * memberships). A theme step writes the site's {@code stylesheet} option and its {@code template} option (the theme's
 * parent, or itself, as the themes route names it), as WordPress's theme switch does; the global styles module then
 * seeds the theme's user post, which a user global styles step waits for. Stored templates, global styles posts and
 * revisions go through the setup resource on that site; an option step through it too, except the switches of
 * WordPress's must-use plugin whose QuarkWord counterpart is this application's own make-up. A preload comparison (the
 * editor route's target, {@link EditorPreloadPaths}) is answered with the route's {@code preload} map alone, an editor
 * settings comparison with the named keys of its {@code settings}. Steps this
 * application cannot set up yet (terms, media, locks, own sites, login sessions, drafts, autosaves) are refused; a
 * post step takes its {@code content} field only.
 */
final class ThemeRestSide implements Side {

    /** The roles the five users have on every scenario site, as on WordPress's side. */
    static final Map<String, String> ROLES = Map.of(
            "alice", "administrator", "bob", "editor", "carol", "author", "dave", "contributor", "erin", "subscriber");

    /** What {@code invalid} sends: a Bearer token no issuer signed. */
    static final String INVALID_TOKEN = "Bearer not-a-valid-token";

    private static final long TOKEN_SECONDS = 60;

    /** The prefix of the switches of WordPress's must-use plugin, which a scenario sets through option steps. */
    private static final String WORDPRESS_SWITCH = "qw_parity_";

    /**
     * The switches of WordPress's must-use plugin, with the one value each may take here, whose QuarkWord counterpart
     * is this application's make-up, so that their option step has nothing to set: {@code qw_parity_book_type}
     * {@code "0"} leaves out WordPress's custom type {@code book}, which this application does not register.
     */
    private static final Map<String, String> BUILT_IN_SWITCHES = Map.of("qw_parity_book_type", "0");

    private record Token(String value, long fetchedAt) {}

    private final KeycloakTestClient keycloak;
    private final RestClient client;
    private final Map<String, Token> tokens = new HashMap<>();
    private final Map<String, Long> userIds = new LinkedHashMap<>();
    private final Map<String, Map<String, Long>> refsBySite = new HashMap<>();

    ThemeRestSide(URI root, KeycloakTestClient keycloak) throws Exception {
        this.keycloak = keycloak;
        this.client = new RestClient(root, this::authorization);
        for (String user : List.of("alice", "bob", "carol", "dave", "erin")) {
            Exchange me = send("/", RestCall.get(user, "/it/me"));
            if (me.status() != 200 || !me.json().path("user").isIntegralNumber()) {
                throw new IllegalStateException("GET /it/me as " + user + ": " + me.status() + " " + me.text());
            }
            userIds.put(user, me.json().get("user").longValue());
        }
    }

    /** The five users' ids, in WordPress's order of creation. */
    Map<String, Long> userIds() {
        return Collections.unmodifiableMap(userIds);
    }

    private Optional<String> authorization(String as) {
        return switch (as) {
            case "anonymous" -> Optional.empty();
            case "invalid" -> Optional.of(INVALID_TOKEN);
            default -> {
                if (!WordPressRestSite.USERS.contains(as)) {
                    throw new IllegalArgumentException("unknown caller " + as);
                }
                long now = System.nanoTime();
                Token token = tokens.get(as);
                if (token == null || now - token.fetchedAt() > TOKEN_SECONDS * 1_000_000_000L) {
                    token = new Token(keycloak.getAccessToken(as), now);
                    tokens.put(as, token);
                }
                yield Optional.of("Bearer " + token.value());
            }
        };
    }

    @Override
    public ScenarioSite newSite(String scenarioId) throws Exception {
        String path = "/" + scenarioId + "/";
        ObjectNode site = OracleJson.MAPPER.createObjectNode().put("path", path).put("title", "Scenario " + scenarioId);
        expect(send("/", RestCall.json("alice", "POST", "/it/sites", site.toString())), 200, "create site " + path);
        // the harness rule WordPress's side follows: the scenario site has /%postname%/ permalinks
        expect(
                send(path, RestCall.json("alice", "PUT", "/it/options/permalink_structure", "\"/%postname%/\"")),
                200,
                "permalinks of " + path);
        Map<String, Long> refs = new LinkedHashMap<>();
        for (Map.Entry<String, Long> user : userIds.entrySet()) {
            ObjectNode membership = OracleJson.MAPPER
                    .createObjectNode()
                    .put("user", user.getValue())
                    .put("role", ROLES.get(user.getKey()));
            expect(
                    send(path, RestCall.json("alice", "POST", "/it/memberships", membership.toString())),
                    200,
                    "role of " + user.getKey() + " on " + path);
        }
        Exchange uncategorized =
                expect(send(path, RestCall.get("alice", "/wp-json/wp/v2/categories?slug=uncategorized")), 200, path);
        JsonNode categories = uncategorized.json();
        if (categories.size() != 1 || !categories.get(0).path("id").isIntegralNumber()) {
            throw new IllegalStateException(path + " has no single Uncategorized category: " + uncategorized.text());
        }
        refs.put("t:uncategorized", categories.get(0).get("id").longValue());
        userIds.forEach((user, id) -> refs.put("u:" + user, id));
        refsBySite.put(path, new HashMap<>(refs));
        return new ScenarioSite(path, refs);
    }

    @Override
    public Map<String, Long> setUp(String sitePath, RestScenario scenario) throws Exception {
        List<SetupStep> steps = scenario.setup();
        Map<String, Long> known = refsBySite.computeIfAbsent(sitePath, p -> new HashMap<>());
        Map<String, Long> created = new LinkedHashMap<>();
        for (SetupStep step : steps) {
            switch (step) {
                case SetupStep.Theme theme -> switchTheme(sitePath, theme.stylesheet());
                case SetupStep.Template template -> {
                    ObjectNode body = templateBody(template, userIds.get(template.as()));
                    Exchange answer = expect(
                            send(sitePath, RestCall.json("alice", "POST", "/it/templates", body.toString())),
                            200,
                            "template " + template);
                    created.put(template.ref(), answer.json().get("id").longValue());
                }
                case SetupStep.GlobalStyles styles -> {
                    ObjectNode body = globalStylesBody(styles, userIds.get(styles.as()));
                    Exchange answer = expect(
                            send(sitePath, RestCall.json("alice", "POST", "/it/global-styles", body.toString())),
                            200,
                            "global styles " + styles);
                    created.put(styles.ref(), answer.json().get("id").longValue());
                }
                case SetupStep.UserGlobalStyles user -> {
                    Exchange answer =
                            expect(send(sitePath, RestCall.get("alice", "/it/global-styles/user")), 200, "" + user);
                    created.put(user.ref(), answer.json().get("id").longValue());
                }
                case SetupStep.Post post -> {
                    ObjectNode body = OracleJson.MAPPER
                            .createObjectNode()
                            .put("type", post.type())
                            .put("status", post.status())
                            .put("title", post.title());
                    body.set("fields", Side.resolvedFields(post, known));
                    Exchange answer = expect(
                            send(sitePath, RestCall.json(post.as(), "POST", "/it/posts", body.toString())),
                            200,
                            "post " + post);
                    created.put(post.ref(), answer.json().get("id").longValue());
                }
                case SetupStep.Revision revision -> {
                    ObjectNode body = OracleJson.MAPPER
                            .createObjectNode()
                            .put("post", Side.refId(known, revision.postRef()))
                            .put("title", revision.title())
                            .put("content", revision.content());
                    Exchange answer = expect(
                            send(sitePath, RestCall.json(revision.as(), "POST", "/it/revisions", body.toString())),
                            200,
                            "revision " + revision);
                    created.put(revision.ref(), answer.json().get("id").longValue());
                }
                case SetupStep.Option option -> {
                    if (option.name().startsWith(WORDPRESS_SWITCH)) {
                        String value = option.value().isTextual()
                                ? option.value().textValue()
                                : option.value().toString();
                        if (!value.equals(BUILT_IN_SWITCHES.get(option.name()))) {
                            throw new IllegalArgumentException("the switch " + option.name() + " = " + value
                                    + " of WordPress's must-use plugin has no QuarkWord counterpart in the theme"
                                    + " application");
                        }
                    } else {
                        expect(
                                send(
                                        sitePath,
                                        RestCall.json(
                                                "alice",
                                                "PUT",
                                                "/it/options/" + option.name(),
                                                option.valueOn(known).toString())),
                                200,
                                "option " + option.name());
                    }
                }
                default ->
                    throw new IllegalArgumentException("the theme application cannot set up " + step
                            + " yet: add it to its setup resource and to this side");
            }
            known.putAll(created);
        }
        List<Side.Backdate> backdates = Side.backdates(steps, created);
        if (!backdates.isEmpty()) {
            expect(
                    send(
                            sitePath,
                            RestCall.json(
                                    "alice",
                                    "PUT",
                                    "/it/backdate",
                                    Side.backdateBody(backdates).toString())),
                    200,
                    "backdate " + backdates);
        }
        return created;
    }

    /**
     * The site's theme switched as WordPress's switch writes it: {@code stylesheet}, then {@code template}, the
     * theme's parent as its installed record names it (the theme itself for a theme without one).
     */
    private void switchTheme(String sitePath, String stylesheet) throws Exception {
        Exchange record = expect(
                send(sitePath, RestCall.get("alice", "/wp-json/wp/v2/themes/" + stylesheet)),
                200,
                "the installed theme " + stylesheet);
        String template = record.json().path("template").asText();
        if (template.isEmpty()) {
            throw new IllegalStateException("the theme " + stylesheet + " names no template: " + record.text());
        }
        for (String[] option : List.of(new String[] {"stylesheet", stylesheet}, new String[] {"template", template})) {
            String value = OracleJson.MAPPER.writeValueAsString(option[1]);
            expect(
                    send(sitePath, RestCall.json("alice", "PUT", "/it/options/" + option[0], value)),
                    200,
                    "theme option " + option[0] + " of " + sitePath);
        }
    }

    /** The body of {@code POST /it/templates} for a template step written by the user {@code author}. */
    static ObjectNode templateBody(SetupStep.Template template, long author) {
        ObjectNode body = OracleJson.MAPPER
                .createObjectNode()
                .put("type", template.type())
                .put("status", template.status())
                .put("slug", template.slug())
                .put("title", template.title())
                .put("author", author);
        template.themes().forEach(body.putArray("themes")::add);
        template.content().ifPresent(value -> body.put("content", value));
        template.excerpt().ifPresent(value -> body.put("excerpt", value));
        template.dateGmt().ifPresent(value -> body.put("date_gmt", value));
        template.area().ifPresent(value -> body.put("area", value));
        template.origin().ifPresent(value -> body.put("origin", value));
        return body.put("is_wp_suggestion", template.isWpSuggestion());
    }

    /** The body of {@code POST /it/global-styles} for a global styles step written by the user {@code author}. */
    static ObjectNode globalStylesBody(SetupStep.GlobalStyles styles, long author) {
        ObjectNode body = OracleJson.MAPPER
                .createObjectNode()
                .put("theme", styles.theme())
                .put("status", styles.status())
                .put("content", styles.content())
                .put("author", author);
        styles.dateGmt().ifPresent(value -> body.put("date_gmt", value));
        return body;
    }

    @Override
    public Exchange send(String sitePath, RestCall call) throws Exception {
        if (call.session().isPresent()) {
            throw new IllegalArgumentException("the theme application opens no login session yet: " + call);
        }
        Exchange exchange = sendAsIs(sitePath, call);
        Optional<RestScenario.EditorSettings> settings = RestScenario.EditorSettings.of(call);
        if (settings.isPresent() && exchange.status() == 200) {
            // the editor route's answer reduced to the named keys of its settings, as WordPress's side answers them
            byte[] picked = RestScenario.EditorSettings.pick(
                            exchange.json().path("settings"), settings.get().keys())
                    .toString()
                    .getBytes(StandardCharsets.UTF_8);
            return new Exchange(call, 200, Map.of(), picked, exchange.sentAt());
        }
        if (EditorPreloadPaths.isEditorTarget(call.target()) && exchange.status() == 200) {
            // the editor route's answer reduced to its preload map, as WordPress's side answers a preload comparison
            byte[] preload = exchange.json().path("preload").toString().getBytes(StandardCharsets.UTF_8);
            return new Exchange(call, 200, Map.of(), preload, exchange.sentAt());
        }
        return exchange;
    }

    private Exchange sendAsIs(String sitePath, RestCall call) throws Exception {
        RestCall moved = Side.underSite(sitePath, call);
        Map<String, String> headers = new LinkedHashMap<>();
        moved.headers().forEach((name, value) -> {
            if (name.equalsIgnoreCase(Side.HTTPS_MARKER)) {
                headers.put("X-Forwarded-Proto", "https");
            } else {
                headers.put(name, value);
            }
        });
        headers.put("Host", "localhost");
        return client.send(new RestCall(
                moved.as(),
                moved.method(),
                moved.target(),
                headers,
                moved.contentType(),
                moved.body(),
                moved.headerLines()));
    }

    private static Exchange expect(Exchange exchange, int status, String what) {
        if (exchange.status() != status) {
            throw new IllegalStateException(
                    "QuarkWord setup (" + what + "): " + exchange.call().method() + " "
                            + exchange.call().target() + " answered " + exchange.status() + " " + exchange.text());
        }
        return exchange;
    }

    @Override
    public void close() {}
}
