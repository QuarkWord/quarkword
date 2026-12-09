package org.quarkword.testing.wprenderparity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A file of render cases: the fixtures they run against (a name as {@link RenderFixtures#load(String)} takes it), the
 * active theme ({@code twentytwentyfive} unless given) and the cases, each with a unique id.
 */
public record RenderCases(String fixturesName, RenderFixtures fixtures, String theme, List<RenderCase> cases) {

    public static final String DEFAULT_THEME = "twentytwentyfive";

    public RenderCases {
        cases = List.copyOf(cases);
    }

    /** Loads a case file from the class path. */
    public static RenderCases load(String resource) {
        return parse(FixtureJson.resource(resource), resource);
    }

    /** Reads and checks a case file's text, loading its fixtures; {@code source} names it in errors. */
    public static RenderCases parse(String json, String source) {
        FixtureJson root = FixtureJson.object(FixtureJson.parse(json, source), source);
        String fixturesName = root.text("fixtures");
        String theme = root.text("theme", DEFAULT_THEME);
        if (theme.isEmpty() || !theme.chars().allMatch(c -> isThemeChar((char) c))) {
            throw FixtureJson.fail(source, "theme must be a theme folder name");
        }
        RenderFixtures fixtures = RenderFixtures.load(fixturesName);
        String admin = fixtures.users().get(0).ref();
        List<RenderCase> cases = new ArrayList<>();
        for (FixtureJson c : root.objects("cases")) {
            cases.add(RenderCase.read(c, admin));
        }
        root.end();
        Set<String> ids = new HashSet<>();
        for (RenderCase c : cases) {
            String where = source + " case " + c.id();
            if (!ids.add(c.id())) {
                throw FixtureJson.fail(where, "case " + c.id() + " is listed twice");
            }
            c.check(fixtures, where);
        }
        return new RenderCases(fixturesName, fixtures, theme, cases);
    }

    private static boolean isThemeChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_';
    }
}
