package org.quarkword.testing.wprenderparity;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * One render, run on each side as one fresh request against the fixtures of its {@link RenderCases} file.
 *
 * <p>The request: {@code url} is the path and query the request is resolved from (the request URI). {@code get}, when
 * present, is the query string {@code $_GET} is parsed from instead of the URL's own, for a request whose URI and
 * query variables differ. {@code cookies} are sent as given. {@code postPassword} is a password the visitor entered:
 * each side sends its own post-password cookie for it (the cookie's value is a hash each side computes).
 * {@code asUser} names the logged-in user; absent, the visitor is anonymous.
 *
 * <p>The site: {@code permalinkStructure}, when present, replaces the fixtures' structure for this case.
 * {@code options} override option reads for the case as stored values (no save filters), as WordPress's
 * {@code pre_option_<name>} filters do.
 *
 * <p>Writes: {@code writes} adds or replaces posts (a post with a fixture post's ref replaces it and keeps its id; a
 * new ref adds a post with its own fixed id) and writes options with {@code update_option}, after the request starts
 * and before the main query runs. Each side undoes them after the case (WordPress rolls the case's transaction
 * back).
 *
 * <p>The render: {@code markup} is rendered after the request's main query has run, with {@code do_blocks} or, in the
 * {@code the_content} mode, through the full {@code the_content} filter chain for the main query's first post. In the
 * {@code page} mode there is no markup ({@code ""}): the side renders the whole page for the request, through the
 * theme's template, as a visitor's request gets it.
 *
 * <p>The URL, query, cookie values, markup, option values and the written posts and options may hold
 * {@code {id:<ref>}} placeholders; see {@link #resolveIds(Map)}. A written post's placeholders are replaced by each
 * side as a fixture post's are.
 */
public record RenderCase(
        String id,
        String title,
        String url,
        Optional<String> get,
        Map<String, String> cookies,
        Optional<String> postPassword,
        Optional<String> asUser,
        Optional<String> permalinkStructure,
        Map<String, JsonNode> options,
        String markup,
        String mode,
        Writes writes) {

    public static final String DO_BLOCKS = "do_blocks";
    public static final String THE_CONTENT = "the_content";
    /** The whole page through the theme's template; the case's markup is empty. */
    public static final String PAGE = "page";

    /** The posts and options a case writes before it renders. */
    public record Writes(List<RenderFixtures.Post> posts, Map<String, JsonNode> options) {

        public static final Writes NONE = new Writes(List.of(), Map.of());

        public Writes {
            posts = List.copyOf(posts);
            options = Collections.unmodifiableMap(new LinkedHashMap<>(options));
        }
    }

    public RenderCase {
        cookies = Collections.unmodifiableMap(new LinkedHashMap<>(cookies));
        options = Collections.unmodifiableMap(new LinkedHashMap<>(options));
    }

    /** This case with every placeholder replaced by the id of its ref on one side. */
    public RenderCase resolveIds(Map<String, Long> ids) {
        Map<String, String> resolvedCookies = new LinkedHashMap<>();
        cookies.forEach((k, v) -> resolvedCookies.put(k, RenderFixtures.resolveIds(v, ids)));
        return new RenderCase(
                id,
                title,
                RenderFixtures.resolveIds(url, ids),
                get.map(q -> RenderFixtures.resolveIds(q, ids)),
                resolvedCookies,
                postPassword,
                asUser,
                permalinkStructure,
                RenderFixtures.resolveAllIds(options, ids),
                RenderFixtures.resolveIds(markup, ids),
                mode,
                new Writes(writes.posts(), RenderFixtures.resolveAllIds(writes.options(), ids)));
    }

    static RenderCase read(FixtureJson c, String admin) {
        RenderCase rc = new RenderCase(
                c.text("id"),
                c.text("title", ""),
                c.text("url"),
                c.optText("get"),
                c.strings("cookies"),
                c.optText("postPassword"),
                c.optText("asUser"),
                c.optText("permalinkStructure"),
                c.values("options"),
                c.text("markup"),
                c.text("mode", DO_BLOCKS),
                readWrites(c, admin));
        c.end();
        return rc;
    }

    private static Writes readWrites(FixtureJson c, String admin) {
        Optional<FixtureJson> w = c.optObject("writes");
        if (w.isEmpty()) {
            return Writes.NONE;
        }
        List<RenderFixtures.Post> posts = new ArrayList<>();
        for (FixtureJson p : w.get().objects("posts")) {
            posts.add(RenderFixtures.readPost(p, admin));
        }
        Writes writes = new Writes(posts, w.get().values("options"));
        w.get().end();
        return writes;
    }

    void check(RenderFixtures fixtures, String where) {
        if (id.isEmpty()) {
            throw FixtureJson.fail(where, "id must not be empty");
        }
        if (!url.startsWith("/") || url.startsWith("//") || url.indexOf('#') >= 0) {
            throw FixtureJson.fail(where, "url must be a path and query starting with / (no host, no fragment)");
        }
        if (get.isPresent() && get.get().indexOf('#') >= 0) {
            // a fragment never reaches the server: $_GET and the query string would disagree
            throw FixtureJson.fail(where, "get must be a query string without a fragment");
        }
        if (!mode.equals(DO_BLOCKS) && !mode.equals(THE_CONTENT) && !mode.equals(PAGE)) {
            throw FixtureJson.fail(where, "mode must be do_blocks, the_content or page");
        }
        if (mode.equals(PAGE) && !markup.isEmpty()) {
            throw FixtureJson.fail(where, "markup must be empty in page mode");
        }
        if (asUser.isPresent() && !fixtures.userRefs().contains(asUser.get())) {
            throw FixtureJson.fail(where, "asUser " + asUser.get() + " must name a user");
        }
        if (postPassword.isPresent() && postPassword.get().isEmpty()) {
            throw FixtureJson.fail(where, "postPassword must not be empty");
        }
        for (String name : cookies.keySet()) {
            if (!cookieName(name)) {
                throw FixtureJson.fail(where, "cookie name " + name + " is not a token");
            }
        }
        permalinkStructure.ifPresent(p -> RenderFixtures.checkPermalinkStructure(p, where));
        checkWrites(fixtures, where);
    }

    private void checkWrites(RenderFixtures fixtures, String where) {
        Map<String, String> kinds = fixtures.kinds();
        Map<String, Long> fixed = fixtures.fixedIds();
        Set<Long> used = new HashSet<>(fixed.values());
        Set<String> written = new HashSet<>();
        for (RenderFixtures.Post p : writes.posts()) {
            String at = where + " writes post " + p.ref();
            if (!written.add(p.ref())) {
                throw FixtureJson.fail(at, "written twice");
            }
            String kind = kinds.get(p.ref());
            if (kind == null) {
                RenderFixtures.checkRef(p.ref(), at);
                RenderFixtures.id(used, p.id(), at);
                kinds.put(p.ref(), "post");
            } else if (!kind.equals("post") || fixed.get(p.ref()) != p.id()) {
                throw FixtureJson.fail(at, "a written post with a fixture's ref must replace a post and keep its id");
            }
        }
        Map<String, Optional<String>> parents = new HashMap<>();
        fixtures.posts().forEach(p -> parents.put(p.ref(), p.parentRef()));
        for (RenderFixtures.Post p : writes.posts()) {
            fixtures.checkPost(p, kinds, where + " writes post " + p.ref());
            parents.put(p.ref(), p.parentRef());
        }
        RenderFixtures.noCycles(parents, where);
        Set<String> refs = kinds.keySet();
        writes.options().forEach((k, v) -> RenderFixtures.checkPlaceholders(v, refs, where + " writes option " + k));
        options.forEach((k, v) -> RenderFixtures.checkPlaceholders(v, refs, where + " option " + k));
        RenderFixtures.checkPlaceholders(url, refs, where + " url");
        get.ifPresent(q -> RenderFixtures.checkPlaceholders(q, refs, where + " get"));
        cookies.forEach((k, v) -> RenderFixtures.checkPlaceholders(v, refs, where + " cookie " + k));
        RenderFixtures.checkPlaceholders(markup, refs, where + " markup");
    }

    private static boolean cookieName(String name) {
        if (name.isEmpty()) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c <= ' ' || c >= 0x7f || "()<>@,;:\\\"/[]?={}".indexOf(c) >= 0) {
                return false;
            }
        }
        return true;
    }
}
