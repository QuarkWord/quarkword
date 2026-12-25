package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Documents are never changed by use: one default origin shared by many merges on many threads gives every chain the
 * bytes a fresh default origin gives, and nothing a caller does to a returned tree reaches a document.
 */
class ThemeJsonImmutabilityTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** QuarkWord's own default origin: 12 colours and a preset of every kind, some slugs shared with own themes. */
    static final String OWN_DEFAULT = "{\"version\":3,\"settings\":{\"color\":{\"defaultPalette\":true,"
            + "\"defaultGradients\":true,\"defaultDuotone\":true,\"palette\":["
            + "{\"slug\":\"black\",\"color\":\"#0b0b0b\",\"name\":\"Night\"},"
            + "{\"slug\":\"tone-2\",\"color\":\"#1c1c1c\",\"name\":\"Tone 2\"},"
            + "{\"slug\":\"tone-3\",\"color\":\"#2d2d2d\",\"name\":\"Tone 3\"},"
            + "{\"slug\":\"tone-4\",\"color\":\"#3e3e3e\",\"name\":\"Tone 4\"},"
            + "{\"slug\":\"tone-5\",\"color\":\"#4f4f4f\",\"name\":\"Tone 5\"},"
            + "{\"slug\":\"tone-6\",\"color\":\"#606060\",\"name\":\"Tone 6\"},"
            + "{\"slug\":\"tone-7\",\"color\":\"#717171\",\"name\":\"Tone 7\"},"
            + "{\"slug\":\"tone-8\",\"color\":\"#828282\",\"name\":\"Tone 8\"},"
            + "{\"slug\":\"tone-9\",\"color\":\"#939393\",\"name\":\"Tone 9\"},"
            + "{\"slug\":\"tone-10\",\"color\":\"#a4a4a4\",\"name\":\"Tone 10\"},"
            + "{\"slug\":\"tone-11\",\"color\":\"#b5b5b5\",\"name\":\"Tone 11\"},"
            + "{\"slug\":\"own\",\"color\":\"#c6c6c6\",\"name\":\"Tone 12\"}],"
            + "\"gradients\":[{\"slug\":\"cool-to-warm-spectrum\",\"gradient\":\"linear-gradient(#010101,#fefefe)\","
            + "\"name\":\"Fade\"}],\"duotone\":[{\"slug\":\"pair\",\"colors\":[\"#010101\",\"#fefefe\"],"
            + "\"name\":\"Pair\"}]},"
            + "\"typography\":{\"defaultFontSizes\":true,\"fontSizes\":[{\"slug\":\"small\",\"size\":\"12px\","
            + "\"name\":\"Little\"},{\"slug\":\"tiny\",\"size\":\"8px\",\"name\":\"Wee\"}]},"
            + "\"spacing\":{\"defaultSpacingSizes\":true,\"units\":[\"px\",\"em\",\"rem\"],\"spacingScale\":"
            + "{\"operator\":\"*\",\"increment\":1.6,\"steps\":7,\"mediumStep\":2,\"unit\":\"rem\"}},"
            + "\"shadow\":{\"defaultPresets\":true,\"presets\":[{\"slug\":\"natural\",\"shadow\":\"2px 2px #010101\","
            + "\"name\":\"Plain\"}]},"
            + "\"dimensions\":{\"defaultAspectRatios\":true,\"aspectRatios\":[{\"slug\":\"square\",\"ratio\":\"1\","
            + "\"name\":\"Even\"}]},"
            + "\"blocks\":{\"core/button\":{\"color\":{\"palette\":[{\"slug\":\"b-1\",\"color\":\"#0d0d0d\","
            + "\"name\":\"Button one\"}]}}}},"
            + "\"styles\":{\"color\":{\"text\":\"#0b0b0b\"},"
            + "\"blocks\":{\"core/button\":{\"color\":{\"text\":\"#fefefe\"}}}}}";

    @Test
    void sharedOriginsStayUnchanged() throws Exception {
        ThemeJsonEnvironment environment = MergeTest.environment();
        sharedOriginStaysUnchanged(
                environment, () -> environment.create(SanitizerTest.json(OWN_DEFAULT), Origin.DEFAULT));
    }

    /** The same with WordPress's own default origin, read from the release tree. */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void sharedCoreOriginStaysUnchanged() throws Exception {
        ThemeJsonEnvironment environment = ParityCases.environment(ThemeJsonParityTest.EMPTY, PhpSanitizeTitle.ascii())
                .withLimits(UserDataLimits.none());
        String text = Files.readString(ReleaseTree.ensure().resolve("wp-includes/theme.json"));
        sharedOriginStaysUnchanged(
                environment,
                () -> environment.create(ThemeJsonFiles.decode(text).data(), Origin.DEFAULT));
    }

    private static void sharedOriginStaysUnchanged(ThemeJsonEnvironment environment, Supplier<ThemeJson> core)
            throws Exception {
        ThemeJson shared = core.get();
        String before = Functions.comparable(shared.rawData());
        List<ThemeJson> themes = new ArrayList<>();
        SplittableRandom random = new SplittableRandom(20261225L);
        for (int i = 0; i < 100; i++) {
            themes.add(environment.create(themeDocument(random, i), i % 10 == 9 ? Origin.CUSTOM : Origin.THEME));
        }
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<String[]>> merged = new ArrayList<>();
            for (ThemeJson theme : themes) {
                merged.add(pool.submit(
                        () -> answer(environment.empty().merge(shared).merge(theme))));
            }
            for (int i = 0; i < themes.size(); i++) {
                String[] alone = answer(environment.empty().merge(core.get()).merge(themes.get(i)));
                assertThat(merged.get(i).get(1, TimeUnit.MINUTES))
                        .as("chain %d", i)
                        .containsExactly(alone);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(Functions.comparable(shared.rawData())).isEqualTo(before);
    }

    private static String[] answer(ThemeJson merged) {
        return new String[] {
            Functions.comparable(merged.rawData()),
            Functions.comparable(merged.settings()),
            Functions.comparable(merged.data())
        };
    }

    /** A theme document touching every merge rule: gated presets, unnamed sizes, scales, lists and images. */
    static ObjectNode themeDocument(SplittableRandom random, int n) {
        ObjectNode data = NODES.objectNode().put("version", 3);
        ObjectNode settings = data.putObject("settings");
        ObjectNode color = settings.putObject("color");
        ArrayNode palette = color.putArray("palette");
        for (int i = 0; i < 1 + random.nextInt(6); i++) {
            String slug = random.nextBoolean() ? "tone-" + (2 + random.nextInt(10)) : "theme-" + n + "-" + i;
            ObjectNode colour = palette.addObject()
                    .put("slug", slug)
                    .put("color", "#" + Integer.toHexString(0x100000 + random.nextInt(0xefffff)));
            if (random.nextBoolean()) {
                colour.put("name", "Colour " + i);
            }
        }
        if (random.nextBoolean()) {
            color.put("defaultPalette", random.nextBoolean());
        }
        ObjectNode typography = settings.putObject("typography");
        ArrayNode sizes = typography.putArray("fontSizes");
        sizes.addObject().put("slug", random.nextBoolean() ? "small" : "tiny").put("size", random.nextInt(30) + "px");
        sizes.addObject().put("slug", "theme-size-" + n).put("size", "1rem");
        if (random.nextBoolean()) {
            typography.put("defaultFontSizes", false);
        }
        ObjectNode spacing = settings.putObject("spacing");
        if (random.nextBoolean()) {
            spacing.putObject("spacingScale").put("steps", 3 + random.nextInt(5));
        }
        if (random.nextBoolean()) {
            spacing.putArray("units").add("px").add(random.nextBoolean() ? "vw" : "em");
        }
        if (random.nextBoolean()) {
            settings.putObject("blocks")
                    .putObject("core/button")
                    .putObject("color")
                    .putArray("palette")
                    .addObject()
                    .put("slug", random.nextBoolean() ? "b-1" : "black")
                    .put("color", "#123456");
        }
        ObjectNode styles = data.putObject("styles");
        styles.putObject("color").put("background", "#" + Integer.toHexString(0x100000 + random.nextInt(0xefffff)));
        if (random.nextBoolean()) {
            styles.putObject("background").putObject("backgroundImage").put("url", "image-" + n + ".png");
        }
        ArrayNode templates = data.putArray("customTemplates");
        templates.addObject().put("name", "template-" + n);
        return data;
    }

    @Test
    void returnedTreesAreCopies() {
        ThemeJsonEnvironment environment = MergeTest.environment();
        ThemeJson merged = environment
                .empty()
                .merge(environment.create(SanitizerTest.json(OWN_DEFAULT), Origin.DEFAULT))
                .merge(environment.create(themeDocument(new SplittableRandom(7), 0), Origin.THEME));
        String[] before = answer(merged);
        ((ObjectNode) merged.rawData()).removeAll();
        ((ObjectNode) merged.settings()).removeAll();
        ((ObjectNode) merged.data()).removeAll();
        ObjectNode raw = (ObjectNode) merged.rawData();
        ((ObjectNode) raw.get("settings")).putObject("color").put("text", false);
        assertThat(answer(merged)).containsExactly(before);
    }

    @Test
    void mergeNeverChangesEitherSide() {
        ThemeJsonEnvironment environment = MergeTest.environment();
        JsonNode defaultInput = SanitizerTest.json(OWN_DEFAULT);
        ObjectNode themeInput = themeDocument(new SplittableRandom(11), 1);
        // a partial scale: the merge computes the theme's sizes from the default scale beneath it
        ((ObjectNode) themeInput.get("settings"))
                .putObject("spacing")
                .putObject("spacingScale")
                .put("steps", 4);
        String inputBefore = Functions.comparable(themeInput);
        ThemeJson base = environment.empty().merge(environment.create(defaultInput, Origin.DEFAULT));
        ThemeJson theme = environment.create(themeInput, Origin.THEME);
        String[] baseBefore = answer(base);
        String[] themeBefore = answer(theme);
        ThemeJson merged = base.merge(theme);
        assertThat(merged).isNotSameAs(base).isNotSameAs(theme);
        assertThat(merged.origin()).isEqualTo(base.origin());
        assertThat(answer(base)).containsExactly(baseBefore);
        assertThat(answer(theme)).containsExactly(themeBefore);
        assertThat(Functions.comparable(themeInput)).isEqualTo(inputBefore);
        assertThat(Functions.comparable(defaultInput)).isEqualTo(Functions.comparable(SanitizerTest.json(OWN_DEFAULT)));
    }
}
