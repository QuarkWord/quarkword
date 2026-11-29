package org.quarkword.media.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.media.markup.AttachmentData;
import org.quarkword.media.markup.ImageDimensions;
import org.quarkword.media.markup.ImageSrcset;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.PhpOracle;

/**
 * Compares the media module's markup arithmetic with WordPress's {@code wp_calculate_image_srcset},
 * {@code wp_calculate_image_sizes}, {@code wp_image_matches_ratio} and {@code wp_image_src_get_dimensions} over
 * generated attachment metadata: size orders, equal widths, crops, edit markers, GIF thumbnails, spaces in names, sizes
 * above the srcset limit, queries on the src and an https uploads folder. The files are under an uploads folder, as
 * the file-system storage serves them (WordPress's base-URL-plus-file form). Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class ImageSrcsetParityTest {

    static final Path FAILURES = Path.of("target/wp-parity-media-srcset-failures.json");

    static final int GENERATED = 3_000;

    /** srcset and src dimensions per case, sizes and ratio per case: four comparisons each, a few less. */
    static final int MIN_COMPARISONS = 4 * GENERATED - 10;

    static final List<String> FOLDERS = List.of("2026/11/", "", "old/", "a/b/c/", "sites/2/2026/11/");

    static final List<String> STEMS =
            List.of("photo", "my image-1", "edit-e1700000000000", "a", "x.y", "photo-scaled", "e1700000000000");

    static final List<String> EXTENSIONS = List.of(".jpg", ".png", ".gif", ".webp");

    static final List<String> NAMES = List.of(
            "thumbnail", "medium", "medium_large", "large", "1536x1536", "2048x2048", "custom", "post-thumbnail");

    /** One generated case. */
    record Case(
            String baseUrl,
            String folder,
            String mainName,
            int width,
            int height,
            Map<String, int[]> sizeDimensions,
            Map<String, String> sizeFiles,
            boolean gif,
            String src,
            int shownWidth,
            int shownHeight,
            int[] ratio) {}

    static Gen<Case> cases() {
        return random -> {
            String baseUrl = random.nextInt(5) == 0
                    ? "https://example.org/wp-content/uploads"
                    : "http://example.org/wp-content/uploads";
            String folder = pick(random, FOLDERS);
            String stem = pick(random, STEMS);
            String extension = pick(random, EXTENSIONS);
            boolean gif = extension.equals(".gif");
            int width = 1 + random.nextInt(random.nextBoolean() ? 3000 : 5000);
            int height = random.nextInt(4) == 0 ? width : 1 + random.nextInt(4000);
            Map<String, int[]> dims = new LinkedHashMap<>();
            Map<String, String> files = new LinkedHashMap<>();
            List<String> names = new ArrayList<>(NAMES);
            int count = random.nextInt(8);
            for (int i = 0; i < count && !names.isEmpty(); i++) {
                String name = names.remove(random.nextInt(names.size()));
                int[] size = switch (random.nextInt(6)) {
                    case 0 -> new int[] {150, 150};
                    case 1 -> new int[] {1 + random.nextInt(3000), 1 + random.nextInt(3000)};
                    case 2 ->
                        dims.isEmpty()
                                ? ImageSrcset.constrain(width, height, 300, 300)
                                : dims.values().iterator().next().clone();
                    default ->
                        ImageSrcset.constrain(
                                width,
                                height,
                                1 + random.nextInt(2600),
                                random.nextBoolean() ? 0 : 1 + random.nextInt(2600));
                };
                String sizeStem = switch (random.nextInt(8)) {
                    case 0 -> "edit-1000x500-old";
                    case 1 -> stem + "-e1600000000000";
                    default -> stem;
                };
                dims.put(name, size);
                files.put(name, sizeStem + "-" + size[0] + "x" + size[1] + extension);
            }
            String src;
            int shownWidth;
            int shownHeight;
            List<String> sizeNames = new ArrayList<>(files.keySet());
            int choice = random.nextInt(10);
            if (choice < 6 && !sizeNames.isEmpty()) {
                String name = pick(random, sizeNames);
                src = baseUrl + "/" + folder + files.get(name);
                shownWidth = dims.get(name)[0];
                shownHeight = dims.get(name)[1];
            } else if (choice < 8) {
                src = baseUrl + "/" + folder + stem + extension;
                shownWidth = width;
                shownHeight = height;
            } else if (choice < 9) {
                src = baseUrl + "/" + folder + "other" + extension;
                shownWidth = width;
                shownHeight = height;
            } else {
                src = baseUrl + "/" + folder + stem + "-original" + extension;
                shownWidth = width;
                shownHeight = height;
            }
            if (random.nextInt(6) == 0) {
                src += "?v=2";
            }
            switch (random.nextInt(8)) {
                case 0 -> {
                    int[] fitted = ImageSrcset.constrain(shownWidth, shownHeight, 1 + random.nextInt(1500), 0);
                    shownWidth = fitted[0];
                    shownHeight = fitted[1];
                }
                case 1 -> {
                    shownWidth = random.nextInt(3) - 1;
                    shownHeight = random.nextInt(500);
                }
                case 2 -> {
                    shownWidth = 1 + random.nextInt(3000);
                    shownHeight = 1 + random.nextInt(3000);
                }
                default -> {}
            }
            int[] ratio = {
                random.nextInt(3000) - 2, random.nextInt(3000) - 2, random.nextInt(3000) - 2, random.nextInt(3000) - 2
            };
            if (random.nextBoolean()) {
                int[] fitted =
                        ImageSrcset.constrain(Math.max(1, ratio[0]), Math.max(1, ratio[1]), 1 + random.nextInt(900), 0);
                ratio[2] = fitted[0] + random.nextInt(3) - 1;
                ratio[3] = fitted[1] + random.nextInt(3) - 1;
            }
            return new Case(
                    baseUrl,
                    folder,
                    stem + extension,
                    width,
                    height,
                    dims,
                    files,
                    gif,
                    src,
                    shownWidth,
                    shownHeight,
                    ratio);
        };
    }

    /**
     * Hand cases for wp_basename: a src ending in a slash or using backslashes, an edited image's src ending in a
     * slash.
     */
    static List<Case> handCases() {
        String base = "http://example.org/wp-content/uploads";
        Map<String, int[]> dims = new LinkedHashMap<>();
        dims.put("medium", new int[] {300, 200});
        dims.put("large", new int[] {1024, 683});
        Map<String, String> files = new LinkedHashMap<>();
        files.put("medium", "photo-300x200.jpg");
        files.put("large", "photo-1024x683.jpg");
        Map<String, String> edited = new LinkedHashMap<>();
        edited.put("medium", "photo-e1700000000000-300x200.jpg");
        edited.put("large", "photo-e1700000000000-1024x683.jpg");
        int[] ratio = {300, 200, 150, 100};
        List<Case> out = new ArrayList<>();
        for (String src : List.of(
                base + "/2026/11/photo-1024x683.jpg/",
                base + "/2026/11/photo-1024x683.jpg//",
                "http://example.org\\2026\\11\\photo-1024x683.jpg",
                base + "/2026/11/photo.jpg/",
                base + "/2026/11/x\\photo.jpg")) {
            out.add(new Case(base, "2026/11/", "photo.jpg", 2048, 1365, dims, files, false, src, 1024, 683, ratio));
        }
        out.add(new Case(
                base,
                "2026/11/",
                "photo-e1700000000000.jpg",
                2048,
                1365,
                dims,
                edited,
                false,
                base + "/2026/11/photo-e1700000000000-1024x683.jpg/",
                1024,
                683,
                ratio));
        return out;
    }

    private static <T> T pick(RandomGenerator random, List<T> values) {
        return values.get(random.nextInt(values.size()));
    }

    static ObjectNode meta(Case c) {
        ObjectNode meta = OracleJson.MAPPER.createObjectNode();
        meta.put("width", c.width()).put("height", c.height()).put("file", c.folder() + c.mainName());
        ObjectNode sizes = meta.putObject("sizes");
        c.sizeFiles()
                .forEach((name, file) -> sizes.putObject(name)
                        .put("file", file)
                        .put("width", c.sizeDimensions().get(name)[0])
                        .put("height", c.sizeDimensions().get(name)[1])
                        .put("mime-type", c.gif() ? "image/gif" : "image/jpeg"));
        return meta;
    }

    static AttachmentData attachment(Case c) {
        List<AttachmentData.Size> sizes = new ArrayList<>();
        c.sizeFiles()
                .forEach((name, file) -> sizes.add(new AttachmentData.Size(
                        name,
                        file,
                        c.sizeDimensions().get(name)[0],
                        c.sizeDimensions().get(name)[1],
                        c.gif() ? "image/gif" : "image/jpeg",
                        c.baseUrl() + "/" + c.folder() + file)));
        return new AttachmentData(
                9,
                "image/jpeg",
                c.baseUrl() + "/" + c.folder() + c.mainName(),
                "t",
                c.mainName(),
                "",
                OptionalInt.of(c.width()),
                OptionalInt.of(c.height()),
                sizes,
                c.folder() + c.mainName(),
                c.baseUrl(),
                Optional.empty(),
                "");
    }

    @Test
    void srcsetSizesRatioAndDimensions() throws Exception {
        PhpOracle oracle = PhpOracle.create(MediaParityTest.wordpress());
        ParityRun run = new ParityRun("media-srcset", MediaParityTest.skips("srcset-"), FAILURES);
        List<Case> generated = new ArrayList<>(GeneratedCases.sample(cases(), "m3e2-srcset", GENERATED));
        generated.addAll(handCases());
        List<PhpOracle.Case> calls = new ArrayList<>();
        for (int i = 0; i < generated.size(); i++) {
            Case c = generated.get(i);
            ObjectNode meta = meta(c);
            boolean https = c.baseUrl().startsWith("https://");
            calls.add(new PhpOracle.Case(
                    "srcset-" + i,
                    OracleJson.MAPPER
                            .createObjectNode()
                            .put("op", "srcset")
                            .<ObjectNode>set("meta", meta)
                            .put("src", c.src())
                            .put("width", c.shownWidth())
                            .put("height", c.shownHeight())
                            .put("baseurl", "http://example.org/wp-content/uploads")
                            .put("ssl", https)
                            .put("host", "example.org")));
            calls.add(new PhpOracle.Case(
                    "sizes-" + i,
                    OracleJson.MAPPER
                            .createObjectNode()
                            .put("op", "sizes")
                            .put("width", c.shownWidth())
                            .put("height", c.shownHeight())));
            calls.add(new PhpOracle.Case(
                    "ratio-" + i,
                    OracleJson.MAPPER
                            .createObjectNode()
                            .put("op", "ratio")
                            .put("w1", c.ratio()[0])
                            .put("h1", c.ratio()[1])
                            .put("w2", c.ratio()[2])
                            .put("h2", c.ratio()[3])));
            calls.add(new PhpOracle.Case(
                    "dims-" + i,
                    OracleJson.MAPPER
                            .createObjectNode()
                            .put("op", "src_dimensions")
                            .<ObjectNode>set("meta", meta)
                            .put("src", c.src())));
        }
        Map<String, JsonNode> out = oracle.run(MediaParityTest.DRIVER, calls);
        for (int i = 0; i < generated.size(); i++) {
            Case c = generated.get(i);
            String id = "srcset-" + i;
            run.generated(
                    id,
                    "src=" + c.src() + " shown=" + c.shownWidth() + "x" + c.shownHeight() + " ratio="
                            + Arrays.toString(c.ratio()) + " meta=" + meta(c));
            AttachmentData a = attachment(c);
            run.compare(
                    id,
                    "wp_calculate_image_srcset",
                    text(out.get("srcset-" + i).path("srcset")),
                    ImageSrcset.srcset(a, c.src(), c.shownWidth(), c.shownHeight())
                            .orElse("false"));
            run.compare(
                    id,
                    "wp_calculate_image_sizes",
                    text(out.get("sizes-" + i).path("sizes")),
                    ImageSrcset.sizes(c.shownWidth()).orElse("false"));
            run.compare(
                    id,
                    "wp_image_matches_ratio",
                    text(out.get("ratio-" + i).path("match")),
                    String.valueOf(ImageSrcset.matchesRatio(c.ratio()[0], c.ratio()[1], c.ratio()[2], c.ratio()[3])));
            run.compare(
                    id,
                    "wp_image_src_get_dimensions",
                    text(out.get("dims-" + i).path("size")),
                    ImageDimensions.fromSrc(a, c.src())
                            .map(d -> "[" + d[0] + "," + d[1] + "]")
                            .orElse("false"));
        }
        System.out.println("media srcset parity: " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences");
        run.assertParity(MIN_COMPARISONS);
    }

    /** A result as text: a string as itself, anything else (false, an array, an error) as its JSON. */
    private static String text(JsonNode value) {
        return value.isTextual() ? value.textValue() : value.toString();
    }
}
