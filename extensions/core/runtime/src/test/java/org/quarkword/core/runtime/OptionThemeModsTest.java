package org.quarkword.core.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.net.URI;
import java.time.Duration;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteFeatures;
import org.quarkword.core.SiteId;
import org.quarkword.core.SiteInfo;
import org.quarkword.core.SiteNotResolvedException;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.Themes;

/**
 * Theme mods read from a site's options as WordPress 7.1.3 reads them with {@code get_theme_mods()} and
 * {@code get_theme_mod()}. Every expected value is what WordPress gave for the same stored options and the same active
 * theme, with the site at {@code http://example.org}.
 */
class OptionThemeModsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String SITE = "http://example.org";

    private static final String THEMES = "http://example.org/wp-content/themes/";

    @Test
    void defaultsFormatAsWordPress() {
        // a child theme: the first argument is its parent's directory, the second its own
        Fixture site = new Fixture(theme("qwa-child", "twentytwentyfive", "QWA Child"));
        String parent = THEMES + "twentytwentyfive";
        String child = THEMES + "qwa-child";

        assertThat(site.text("%s/img.png")).isEqualTo(parent + "/img.png");
        assertThat(site.text("%2$s/img.png")).isEqualTo(child + "/img.png");
        assertThat(site.text("%1$s|%2$s")).isEqualTo(parent + "|" + child);
        assertThat(site.text("100%")).isEqualTo("100%");
        assertThat(site.text("%s/a 50%")).isEqualTo(parent + "/a 50");
        assertThat(site.text("%%s literal")).isEqualTo("%%s literal");
        assertThat(site.text("%d only")).isEqualTo("%d only");
        assertThat(site.text("%1$s and %d")).isEqualTo(parent + " and 0");
        assertThat(site.text("no pattern")).isEqualTo("no pattern");
        assertThat(site.text("%s%")).isEqualTo(parent);
        // WordPress fails with a fatal error: the default comes back as it is
        assertThat(site.text("x%5$s")).isEqualTo("x%5$s");
        // a default that is not a text is not formatted
        assertThat(site.mods.get("qwa_missing", IntNode.valueOf(5), SITE)).isEqualTo(IntNode.valueOf(5));
        // no default: nothing
        assertThat(site.mods.get("qwa_missing")).isEmpty();
    }

    @Test
    void printfConversionsAsWordPress() {
        Fixture site = new Fixture(theme("qwa-child2", "qwa-block", "QWA Child Two"));
        String parent = THEMES + "qwa-block";
        String child = THEMES + "qwa-child2";

        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("%s%%", parent + "%");
        expected.put("50%% %s", "50% " + parent);
        expected.put("%%%s", "%%%s");
        expected.put("%s %s", parent + " " + child);
        expected.put("%2$s %s %s", child + " " + parent + " " + child);
        expected.put("%1$s%2$s%1$s", parent + child + parent);
        expected.put("%.4s", "%.4s");
        expected.put("%10.3s|", "%10.3s|");
        expected.put("%-60s|", "%-60s|");
        expected.put("%60s|", "              http://example.org/wp-content/themes/qwa-block|");
        expected.put("%'*60s|", "%'*60s|");
        expected.put("%060s|", "00000000000000http://example.org/wp-content/themes/qwa-block|");
        expected.put("%5s", parent);
        expected.put("%u %s", "0 " + child);
        expected.put("%x %s", "0 " + child);
        expected.put("%X %s", "0 " + child);
        expected.put("%o %s", "0 " + child);
        expected.put("%b %s", "0 " + child);
        expected.put("%c%s", "\u0000" + child);
        expected.put("%f %s", "0.000000 " + child);
        expected.put("%.2f %s", "0.00 " + child);
        expected.put("%F %s", "0.000000 " + child);
        expected.put("%e %s", "0.000000e+0 " + child);
        expected.put("%E %s", "0.000000E+0 " + child);
        expected.put("%g %s", "0 " + child);
        expected.put("%G %s", "0 " + child);
        expected.put("%h %s", "0 " + child);
        expected.put("%H %s", "0 " + child);
        expected.put("%+d %s", "+0 " + child);
        expected.put("%05d %s", "00000 " + child);
        expected.put("% d %s", "0 " + child);
        expected.put("%s %", parent + " ");
        expected.put("%s 100%", parent + " 100");
        expected.put("%", "%");
        expected.put("%S", "%S");
        expected.put("%ls", "%ls");
        expected.put("%2$-5s|", "%2$-5s|");
        expected.put("%.60f %s", "0." + "0".repeat(53) + " " + child);
        expected.put("%.3e %s", "0.000e+0 " + child);
        expected.put("%-05d|%s", "0    |" + child);
        expected.put("%-'x8d|%s", "0xxxxxxx|" + child);
        expected.put("%+05d %s", "+0000 " + child);
        expected.put("%-8s|%s", parent + "|" + child);
        expected.put("%1$s %1$-60s|", parent + " " + parent + "              |");
        expected.put("%1$s %1$.5s|", parent + " http:|");
        expected.put("%1$s %1$'#60s|", parent + " ##############" + parent + "|");
        expected.put("%2$s %1$05.2f", child + " 00.00");
        expected.put("%s %-+5d|", parent + " +0   |");
        expected.put("%s %c|", parent + " \u0000|");
        expected.put("%s %5c|", parent + " \u0000|");
        expected.put("%s %%", parent + " %");
        expected.put("%s 100%%", parent + " 100%");
        expected.put("%%s %s", "%s " + parent);
        expected.put("%s %10.4f|", parent + "     0.0000|");
        expected.put("%s %G", parent + " 0");
        // a % after modifiers takes an argument
        expected.put("%5%|%s", "%|" + child);
        expected.put("%1$s %-%|%s", parent + " %|" + child);
        expected.put("%2$s %1$%|%s", child + " %|" + parent);
        // an explicit precision leaves b, o, x and X without digits
        expected.put("%s %.3x|", parent + " |");
        expected.put("%s %10.3x|", parent + "           |");
        expected.put("%s %-10.3x|", parent + "           |");
        expected.put("%s %.0x|", parent + " |");
        expected.put("%s %.3b|", parent + " |");
        expected.put("%s %.3o|", parent + " |");
        expected.put("%s %.3X|", parent + " |");
        expected.put("%s %.x|", parent + " 0|");
        expected.put("%s %.3u|", parent + " 0|");
        expected.put("%s %'*5d|", parent + " ****0|");
        expected.put("%'\u00e910s", "%'\u00e910s");
        // WordPress fails with a fatal error on each of these: the default comes back as it is
        for (String fatal : List.of(
                "%s %s %s",
                "%z %s",
                "%0$s",
                "%3$s",
                "%10$s",
                "%*d %s",
                "%s %%%",
                "x%5$s",
                "%s %s %5%",
                "%s %3$%",
                "%s %'\u00e95d|",
                "%-'\u00e95d %s")) {
            expected.put(fatal, fatal);
        }
        expected.forEach(
                (fallback, text) -> assertThat(site.text(fallback)).as(fallback).isEqualTo(text));
        // defaults that are not texts come back as they are
        assertThat(site.mods.get("qwa_missing", DoubleNode.valueOf(1.5), SITE)).isEqualTo(DoubleNode.valueOf(1.5));
        assertThat(site.mods.get("qwa_missing", json("[\"%s\"]"), SITE)).isEqualTo(json("[\"%s\"]"));
        assertThat(site.mods.get("qwa_missing", BooleanNode.TRUE, SITE)).isEqualTo(BooleanNode.TRUE);
    }

    @Test
    void storageAsWordPress() {
        Fixture site = new Fixture(theme("qwa-classic", "qwa-classic", "QWA Classic"));
        // a value that is not an array reads as no mods
        site.options.put("theme_mods_qwa-classic", TextNode.valueOf("not an array"));
        assertThat(site.mods.all()).isEmpty();
        assertThat(site.mods.get("0")).isEmpty();
        assertThat(site.mods.get("1", "d", SITE)).isEqualTo(TextNode.valueOf("d"));
        // a list is an array: its items are the mods 0, 1, ...
        site.options.put("theme_mods_qwa-classic", json("[\"a\",\"b\"]"));
        assertThat(site.mods.all()).isEqualTo(json("{\"0\":\"a\",\"1\":\"b\"}"));
        assertThat(site.mods.get("0")).contains(TextNode.valueOf("a"));
        assertThat(site.mods.get("1", "d", SITE)).isEqualTo(TextNode.valueOf("b"));
        // without the option, the older mods_{Name} of the active theme
        site.options.remove("theme_mods_qwa-classic");
        site.options.put("mods_QWA Classic", json("{\"legacy\":1}"));
        assertThat(site.mods.all()).isEqualTo(json("{\"legacy\":1}"));
        assertThat(site.mods.get("legacy")).contains(IntNode.valueOf(1));
        // stored as false, the option counts as absent
        site.options.put("theme_mods_qwa-classic", BooleanNode.FALSE);
        assertThat(site.mods.all()).isEqualTo(json("{\"legacy\":1}"));
        // the site's current_theme option names the older option before the theme's Name does
        site.options.put("mods_Other", json("{\"by\":\"Other\"}"));
        site.options.put("current_theme", TextNode.valueOf("Other"));
        assertThat(site.mods.all()).isEqualTo(json("{\"by\":\"Other\"}"));
        site.options.put("mods_", json("{\"by\":\"empty\"}"));
        site.options.put("current_theme", TextNode.valueOf(""));
        assertThat(site.mods.all()).isEqualTo(json("{\"by\":\"empty\"}"));
        site.options.put("mods_5", json("{\"by\":\"five\"}"));
        site.options.put("current_theme", IntNode.valueOf(5));
        assertThat(site.mods.all()).isEqualTo(json("{\"by\":\"five\"}"));
        site.options.put("current_theme", json("[\"x\"]"));
        assertThat(site.mods.all()).isEmpty();
        site.options.put("current_theme", BooleanNode.FALSE);
        assertThat(site.mods.all()).isEqualTo(json("{\"legacy\":1}"));
        // the site's own mods win over the older option
        site.options.put("theme_mods_qwa-classic", json("{\"own\":2}"));
        assertThat(site.mods.all()).isEqualTo(json("{\"own\":2}"));
        // an older option that is not an array, and neither option
        site.options.clear();
        site.options.put("mods_QWA Classic", TextNode.valueOf("not an array"));
        assertThat(site.mods.all()).isEmpty();
        site.options.clear();
        assertThat(site.mods.all()).isEmpty();
        // the stylesheet option as stored names the mods, even when it names no installed theme
        site.options.put("stylesheet", TextNode.valueOf("qwa-gone"));
        site.options.put("theme_mods_qwa-gone", json("{\"g\":1}"));
        site.options.put("theme_mods_qwa-classic", json("{\"c\":1}"));
        assertThat(site.mods.all()).isEqualTo(json("{\"g\":1}"));
        // stored mods win over a default, even false, 0 and ""; null is not set; a stored text is not formatted
        site.options.clear();
        site.options.put(
                "theme_mods_qwa-classic",
                json("{\"n\":null,\"f\":false,\"z\":0,\"e\":\"\",\"p\":\"%s/stored\",\"l\":[1]}"));
        String formatted = THEMES + "qwa-classic/d";
        assertThat(site.mods.get("n")).isEmpty();
        assertThat(site.mods.get("n", "%s/d", SITE)).isEqualTo(TextNode.valueOf(formatted));
        assertThat(site.mods.get("f")).isEmpty();
        assertThat(site.mods.get("f", "%s/d", SITE)).isEqualTo(BooleanNode.FALSE);
        assertThat(site.mods.get("z")).contains(IntNode.valueOf(0));
        assertThat(site.mods.get("z", "%s/d", SITE)).isEqualTo(IntNode.valueOf(0));
        assertThat(site.mods.get("e")).contains(TextNode.valueOf(""));
        assertThat(site.mods.get("e", "%s/d", SITE)).isEqualTo(TextNode.valueOf(""));
        assertThat(site.mods.get("p")).contains(TextNode.valueOf("%s/stored"));
        assertThat(site.mods.get("p", "%s/d", SITE)).isEqualTo(TextNode.valueOf("%s/stored"));
        assertThat(site.mods.get("l")).contains(json("[1]"));
        assertThat(site.mods.get("l", "%s/d", SITE)).isEqualTo(json("[1]"));
    }

    @Test
    void customLogoAsWordPress() {
        Fixture site = new Fixture(theme("qwa-classic", "qwa-classic", "QWA Classic"));
        assertThat(site.mods.get("custom_logo")).isEmpty();
        site.options.put("site_logo", IntNode.valueOf(5));
        assertThat(site.mods.get("custom_logo")).contains(IntNode.valueOf(5));
        site.options.remove("site_logo");
        site.options.put("theme_mods_qwa-classic", json("{\"custom_logo\":7}"));
        assertThat(site.mods.get("custom_logo")).contains(IntNode.valueOf(7));
        // the option wins whenever it exists, whatever it holds
        site.options.put("site_logo", IntNode.valueOf(8));
        assertThat(site.mods.get("custom_logo")).contains(IntNode.valueOf(8));
        site.options.put("site_logo", IntNode.valueOf(0));
        assertThat(site.mods.get("custom_logo")).contains(IntNode.valueOf(0));
        site.options.put("site_logo", TextNode.valueOf(""));
        assertThat(site.mods.get("custom_logo")).contains(TextNode.valueOf(""));
        // stored as null it reads as ""; stored as false it counts as absent
        site.options.put("site_logo", NullNode.instance);
        assertThat(site.mods.get("custom_logo")).contains(TextNode.valueOf(""));
        site.options.put("site_logo", BooleanNode.FALSE);
        assertThat(site.mods.get("custom_logo")).contains(IntNode.valueOf(7));
        // over a default too
        site.options.clear();
        assertThat(site.mods.get("custom_logo", "%s/x", SITE)).isEqualTo(TextNode.valueOf(THEMES + "qwa-classic/x"));
        site.options.put("site_logo", IntNode.valueOf(4));
        assertThat(site.mods.get("custom_logo", "%s/x", SITE)).isEqualTo(IntNode.valueOf(4));
    }

    @Test
    void wrongShapesReadAsWordPress() {
        Fixture site = new Fixture(theme("qwa-classic", "qwa-classic", "QWA Classic"));
        // the site_logo option is the custom_logo mod as stored, whatever its shape
        for (JsonNode value : List.of(
                TextNode.valueOf("abc"),
                TextNode.valueOf("-3"),
                json("[1]"),
                TextNode.valueOf(" 7"),
                TextNode.valueOf("7abc"),
                DoubleNode.valueOf(7.9),
                BooleanNode.TRUE)) {
            site.options.put("site_logo", value);
            assertThat(site.mods.get("custom_logo")).as(value.toString()).contains(value);
        }
        site.options.remove("site_logo");
        // a custom_logo mod of any shape is returned as stored; null is not set
        for (JsonNode value : List.of(
                json("[1]"), json("{\"a\":3}"), TextNode.valueOf("abc"), TextNode.valueOf(""), IntNode.valueOf(0))) {
            site.options.put("theme_mods_qwa-classic", JSON.createObjectNode().set("custom_logo", value));
            assertThat(site.mods.get("custom_logo")).as(value.toString()).contains(value);
        }
        site.options.put("theme_mods_qwa-classic", json("{\"custom_logo\":null}"));
        assertThat(site.mods.get("custom_logo")).isEmpty();
        site.options.put("theme_mods_qwa-classic", json("{\"custom_logo\":false}"));
        assertThat(site.mods.get("custom_logo")).isEmpty();
        // mods options that are not arrays: no mods, and the default
        for (JsonNode value : List.of(
                TextNode.valueOf("a string"),
                NullNode.instance,
                IntNode.valueOf(5),
                BooleanNode.TRUE,
                TextNode.valueOf(""),
                json("[]"),
                TextNode.valueOf("x".repeat(1 << 20)))) {
            site.options.put("theme_mods_qwa-classic", value);
            assertThat(site.mods.all()).as(abbreviated(value)).isEmpty();
            assertThat(site.mods.get("0")).isEmpty();
            assertThat(site.mods.get("1", "d", SITE)).isEqualTo(TextNode.valueOf("d"));
        }
        // stylesheet and current_theme values that name no option: no mods, and nothing thrown
        site.options.clear();
        for (JsonNode value : List.of(
                TextNode.valueOf("x".repeat(1 << 20)),
                TextNode.valueOf("a\u0000b"),
                TextNode.valueOf("\ud800"),
                json("[\"x\"]"),
                json("{\"a\":1}"))) {
            site.options.put("stylesheet", value);
            site.options.put("current_theme", value);
            assertThat(site.mods.all()).as(abbreviated(value)).isEmpty();
            assertThat(site.mods.get("custom_logo")).isEmpty();
        }
        // a stylesheet that is not installed reads the legacy option named after the stylesheet itself, not after
        // the default theme's Name
        site.options.clear();
        site.options.put("stylesheet", TextNode.valueOf("qwa-gone"));
        site.options.put("mods_qwa-gone", json("{\"legacy\":\"gone\"}"));
        site.options.put("mods_QWA Classic", json("{\"legacy\":\"classic\"}"));
        assertThat(site.mods.all()).isEqualTo(json("{\"legacy\":\"gone\"}"));
        site.options.put("stylesheet", TextNode.valueOf("qwa-classic"));
        assertThat(site.mods.all()).isEqualTo(json("{\"legacy\":\"classic\"}"));
        // a default WordPress fails on comes back as it is, quickly
        site.options.clear();
        assertThat(site.text("x%5$s")).isEqualTo("x%5$s");
        String wide = "%s%2147483646s";
        assertThat(site.text(wide)).isEqualTo(wide);
        long start = System.nanoTime();
        String many = "%s".repeat(1 << 16);
        assertThat(site.text(many)).isEqualTo(many);
        // an output longer than a megabyte, also through one argument used again and again
        String three = "%s" + "%1$1048576s".repeat(3);
        assertThat(site.text(three)).isEqualTo(three);
        String repeated = "%s" + "%1$1048576s".repeat(600);
        assertThat(site.text(repeated)).isEqualTo(repeated);
        String long1 = "%1$s".repeat(30_000);
        assertThat(site.text(long1)).isEqualTo(long1);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
        // a null name or default
        assertThat(site.mods.get(null)).isEmpty();
        assertThat(site.mods.get(null, "%s", SITE)).isEqualTo(TextNode.valueOf(THEMES + "qwa-classic"));
        assertThat(site.mods.get("missing", (String) null, SITE)).isEqualTo(NullNode.instance);
        assertThat(site.mods.get("missing", (JsonNode) null, SITE)).isEqualTo(NullNode.instance);
    }

    @Test
    void eachSiteReadsItsOwnModsAndNoSiteHasNone() {
        Fixture site = new Fixture(theme("qwa-classic", "qwa-classic", "QWA Classic"));
        Map<String, JsonNode> first = new HashMap<>();
        first.put("theme_mods_qwa-classic", json("{\"custom_logo\":7}"));
        Map<String, JsonNode> second = new HashMap<>();
        second.put("theme_mods_qwa-classic", json("{\"custom_logo\":9}"));
        site.options.putAll(first);
        assertThat(site.mods.get("custom_logo")).contains(IntNode.valueOf(7));
        site.options.clear();
        site.options.putAll(second);
        assertThat(site.mods.get("custom_logo")).contains(IntNode.valueOf(9));
        // without a resolved site (start-up) no option is read
        site.context.resolved = false;
        assertThat(site.mods.all()).isEmpty();
        assertThat(site.mods.get("custom_logo")).isEmpty();
        assertThat(site.mods.get("custom_logo", "%s/x", SITE)).isEqualTo(TextNode.valueOf(THEMES + "qwa-classic/x"));
    }

    // ---- fixtures

    private static ThemeInfo theme(String stylesheet, String template, String name) {
        return new ThemeInfo(
                stylesheet,
                template,
                Map.of("Name", name),
                Map.of("Name", name),
                null,
                false,
                false,
                Optional.empty(),
                Optional.empty());
    }

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    private static String abbreviated(JsonNode value) {
        String text = value.toString();
        return text.length() > 40 ? text.substring(0, 40) + "\u2026" : text;
    }

    /** One site's options, its active theme and the mods read from them. */
    private static final class Fixture {
        final Map<String, JsonNode> options = new HashMap<>();
        final Context context = new Context(options);
        final OptionThemeMods mods;

        Fixture(ThemeInfo active) {
            ActiveTheme theme = new ActiveTheme(active, Optional.empty(), null, null);
            this.mods = new OptionThemeMods(context, new FixedThemes(theme));
        }

        /** The missing mod {@code qwa_missing} with this text default, as a text. */
        String text(String fallback) {
            JsonNode value = mods.get("qwa_missing", fallback, SITE);
            assertThat(value.isTextual()).as(fallback).isTrue();
            return value.textValue();
        }
    }

    private record FixedThemes(ActiveTheme theme) implements Themes {
        @Override
        public List<ThemeInfo> installed() {
            return List.of(theme.theme());
        }

        @Override
        public Optional<ThemeInfo> find(String stylesheet) {
            return theme.stylesheet().equals(stylesheet) ? Optional.of(theme.theme()) : Optional.empty();
        }

        @Override
        public ActiveTheme active() {
            return theme;
        }
    }

    /** A site whose options are a map, read with the option name rules of the real store. */
    private static final class Context implements SiteContext, SiteOptions {
        private final Map<String, JsonNode> options;
        boolean resolved = true;

        Context(Map<String, JsonNode> options) {
            this.options = options;
        }

        @Override
        public boolean isResolved() {
            return resolved;
        }

        @Override
        public SiteId siteId() {
            return SiteId.of(1);
        }

        @Override
        public SiteInfo site() {
            throw new UnsupportedOperationException();
        }

        @Override
        public SiteFeatures features() {
            throw new UnsupportedOperationException();
        }

        @Override
        public SiteOptions options() {
            if (!resolved) {
                throw new SiteNotResolvedException("no site");
            }
            return this;
        }

        @Override
        public ZoneId zone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Optional<URI> redirect() {
            return Optional.empty();
        }

        @Override
        public Optional<JsonNode> get(String name) {
            JsonNode value = options.get(OptionNames.normalize(name));
            return value == null ? Optional.empty() : Optional.of(value.deepCopy());
        }

        @Override
        public String string(String name, String fallback) {
            return fallback;
        }

        @Override
        public long number(String name, long fallback) {
            return fallback;
        }

        @Override
        public boolean flag(String name, boolean fallback) {
            return fallback;
        }
    }
}
