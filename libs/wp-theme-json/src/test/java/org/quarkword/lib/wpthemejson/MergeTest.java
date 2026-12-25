package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@code WP_Theme_JSON::merge}, {@code get_settings} and {@code get_data} on QuarkWord's own documents. Each chain
 * merges its documents, each built for its origin, into an empty document in order, as the parity tier's {@code merge}
 * function does; the expected values are WordPress's answers for the same input, and every chain is also a parity case
 * ({@code merge-cases.json}).
 */
class MergeTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** QuarkWord's own block types with the names the documents use. */
    static ThemeJsonEnvironment environment() {
        return ThemeJsonEnvironment.of(
                List.of(
                        new BlockTypeData("core/paragraph", null, null, List.of()),
                        new BlockTypeData("core/group", null, null, List.of()),
                        new BlockTypeData("core/button", null, null, List.of("outline")),
                        new BlockTypeData("core/image", null, null, List.of())),
                PhpSanitizeTitle.ascii());
    }

    /**
     * The merge function's answer for documents and their origins (null: no origin argument): per step
     * {@code {raw, settings, data}}.
     */
    static ArrayNode chain(String... textsAndOrigins) {
        ObjectNode in = NODES.objectNode();
        ArrayNode docs = in.putArray("docs");
        for (int i = 0; i < textsAndOrigins.length; i += 2) {
            ObjectNode doc = docs.addObject();
            doc.set("data", SanitizerTest.json(textsAndOrigins[i]));
            if (textsAndOrigins[i + 1] != null) {
                doc.put("origin", textsAndOrigins[i + 1]);
            }
        }
        return (ArrayNode) Functions.ours("merge", in, environment());
    }

    private static void check(ArrayNode steps, int step, String view, String expected, String... path) {
        JsonNode actual = steps.get(step).get(view);
        for (String key : path) {
            actual = PhpArrays.get(actual, key);
        }
        assertThat(Functions.comparable(actual))
                .as("step %d %s %s", step, view, String.join(".", path))
                .isEqualTo(Functions.comparable(SanitizerTest.json(expected)));
    }

    /** Three documents of three origins: objects merge key by key, lists index by index. */
    @Test
    void ha22ObjectsByKeyListsByIndex() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"black\",\"color\":\"#00"
                        + "0\",\"name\":\"Black\"}]},\"spacing\":{\"units\":[\"px\",\"em\",\"rem\"]},\"typography\""
                        + ":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"13px\",\"name\":\"Small\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#a\",\""
                        + "name\":\"A\"},{\"slug\":\"b\",\"color\":\"#b\",\"name\":\"B\"}]},\"spacing\":{\"units\":"
                        + "[\"px\",\"vh\"]},\"typography\":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"1px\"},{"
                        + "\"slug\":\"x\",\"size\":\"2px\"}]}},\"styles\":{\"color\":{\"text\":\"r\"},\"background"
                        + "\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5}}},\"customTemplates\":[{\"name\":\""
                        + "a\",\"title\":\"A\",\"postTypes\":[\"page\",\"post\"]},{\"name\":\"b\"}]}",
                "theme",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"c\",\"color\":\"#c\",\""
                        + "name\":\"C\"}]},\"spacing\":{\"units\":[\"em\"]}},\"styles\":{\"color\":{\"background\":"
                        + "\"g\"},\"background\":{\"backgroundImage\":{\"url\":\"b.png\"}}},\"customTemplates\":[{"
                        + "\"name\":\"z\",\"postTypes\":[\"x\"]}]}",
                "theme");
        check(
                s0,
                0,
                "raw",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"default\":[{\"slug\":\"black\",\""
                        + "color\":\"#000\",\"name\":\"Black\"}]}},\"spacing\":{\"units\":[\"px\",\"em\",\"rem\"]},"
                        + "\"typography\":{\"fontSizes\":{\"default\":[{\"slug\":\"small\",\"size\":\"13px\",\"name"
                        + "\":\"Small\"}]}}}}");
        check(
                s0,
                1,
                "raw",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"default\":[{\"slug\":\"black\",\""
                        + "color\":\"#000\",\"name\":\"Black\"}],\"theme\":[{\"slug\":\"a\",\"color\":\"#a\",\"name"
                        + "\":\"A\"},{\"slug\":\"b\",\"color\":\"#b\",\"name\":\"B\"}]}},\"spacing\":{\"units\":[\""
                        + "px\",\"vh\"]},\"typography\":{\"fontSizes\":{\"default\":[{\"slug\":\"small\",\"size\":"
                        + "\"13px\",\"name\":\"Small\"}],\"theme\":[{\"slug\":\"small\",\"size\":\"1px\",\"name\":"
                        + "\"Small\"},{\"slug\":\"x\",\"size\":\"2px\"}]}}},\"styles\":{\"color\":{\"text\":\"r\"},"
                        + "\"background\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5}}},\"customTemplates\":["
                        + "{\"name\":\"a\",\"title\":\"A\",\"postTypes\":[\"page\",\"post\"]},{\"name\":\"b\"}]}");
        check(
                s0,
                2,
                "raw",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"default\":[{\"slug\":\"black\",\""
                        + "color\":\"#000\",\"name\":\"Black\"}],\"theme\":[{\"slug\":\"c\",\"color\":\"#c\",\"name"
                        + "\":\"C\"}]}},\"spacing\":{\"units\":[\"em\"]},\"typography\":{\"fontSizes\":{\"default\""
                        + ":[{\"slug\":\"small\",\"size\":\"13px\",\"name\":\"Small\"}],\"theme\":[{\"slug\":\"smal"
                        + "l\",\"size\":\"1px\",\"name\":\"Small\"},{\"slug\":\"x\",\"size\":\"2px\"}]}}},\"styles"
                        + "\":{\"color\":{\"text\":\"r\",\"background\":\"g\"},\"background\":{\"backgroundImage\":"
                        + "{\"url\":\"b.png\"}}},\"customTemplates\":[{\"name\":\"z\",\"title\":\"A\",\"postTypes\""
                        + ":[\"x\",\"post\"]},{\"name\":\"b\"}]}");
    }

    /** A document built without an origin merges as a theme document. */
    @Test
    void ha22MergeWithoutOriginArgumentIsTheme() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"black\",\"color\":\"#00"
                        + "0\",\"name\":\"Black\"}]},\"spacing\":{\"units\":[\"px\",\"em\",\"rem\"]},\"typography\""
                        + ":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"13px\",\"name\":\"Small\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#a\",\""
                        + "name\":\"A\"},{\"slug\":\"b\",\"color\":\"#b\",\"name\":\"B\"}]},\"spacing\":{\"units\":"
                        + "[\"px\",\"vh\"]},\"typography\":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"1px\"},{"
                        + "\"slug\":\"x\",\"size\":\"2px\"}]}},\"styles\":{\"color\":{\"text\":\"r\"},\"background"
                        + "\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5}}},\"customTemplates\":[{\"name\":\""
                        + "a\",\"title\":\"A\",\"postTypes\":[\"page\",\"post\"]},{\"name\":\"b\"}]}",
                null,
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"c\",\"color\":\"#c\",\""
                        + "name\":\"C\"}]},\"spacing\":{\"units\":[\"em\"]}},\"styles\":{\"color\":{\"background\":"
                        + "\"g\"},\"background\":{\"backgroundImage\":{\"url\":\"b.png\"}}},\"customTemplates\":[{"
                        + "\"name\":\"z\",\"postTypes\":[\"x\"]}]}",
                null);
        check(
                s0,
                2,
                "raw",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"default\":[{\"slug\":\"black\",\""
                        + "color\":\"#000\",\"name\":\"Black\"}],\"theme\":[{\"slug\":\"c\",\"color\":\"#c\",\"name"
                        + "\":\"C\"}]}},\"spacing\":{\"units\":[\"em\"]},\"typography\":{\"fontSizes\":{\"default\""
                        + ":[{\"slug\":\"small\",\"size\":\"13px\",\"name\":\"Small\"}],\"theme\":[{\"slug\":\"smal"
                        + "l\",\"size\":\"1px\",\"name\":\"Small\"},{\"slug\":\"x\",\"size\":\"2px\"}]}}},\"styles"
                        + "\":{\"color\":{\"text\":\"r\",\"background\":\"g\"},\"background\":{\"backgroundImage\":"
                        + "{\"url\":\"b.png\"}}},\"customTemplates\":[{\"name\":\"z\",\"title\":\"A\",\"postTypes\""
                        + ":[\"x\",\"post\"]},{\"name\":\"b\"}]}");
    }

    /** {@code spacing.units} replaces the merged list at every setting node; null and text replace too. */
    @Test
    void ha22UnitsReplacedWholesale() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"units\":[\"px\",\"em\",\"rem\"]},\"blocks\":"
                        + "{\"core/paragraph\":{\"spacing\":{\"units\":[\"a\",\"b\"]}}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"units\":[\"vh\"]},\"blocks\":{\"core/paragra"
                        + "ph\":{\"spacing\":{\"units\":[\"c\"]}}}}}",
                "theme",
                "{\"version\":3,\"settings\":{\"spacing\":{\"units\":null},\"blocks\":{\"core/paragraph\""
                        + ":{\"spacing\":{\"units\":{\"1\":\"z\"}}}}}}",
                "theme",
                "{\"version\":3,\"settings\":{\"spacing\":{\"units\":\"str\"}}}",
                "theme");
        check(
                s0,
                1,
                "raw",
                "{\"spacing\":{\"units\":[\"vh\"]},\"blocks\":{\"core/paragraph\":{\"spacing\":{\"units\""
                        + ":[\"c\"]}}}}",
                "settings");
        check(
                s0,
                2,
                "raw",
                "{\"spacing\":{\"units\":null},\"blocks\":{\"core/paragraph\":{\"spacing\":{\"units\":{\""
                        + "1\":\"z\"}}}}}",
                "settings");
        check(
                s0,
                3,
                "raw",
                "{\"spacing\":{\"units\":\"str\"},\"blocks\":{\"core/paragraph\":{\"spacing\":{\"units\":"
                        + "{\"1\":\"z\"}}}}}",
                "settings");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"black\",\"color\":\"#00"
                        + "0\",\"name\":\"Black\"}]},\"spacing\":{\"units\":[\"px\",\"em\",\"rem\"]},\"typography\""
                        + ":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"13px\",\"name\":\"Small\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#a\",\""
                        + "name\":\"A\"},{\"slug\":\"b\",\"color\":\"#b\",\"name\":\"B\"}]},\"spacing\":{\"units\":"
                        + "[\"px\",\"vh\"]},\"typography\":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"1px\"},{"
                        + "\"slug\":\"x\",\"size\":\"2px\"}]}},\"styles\":{\"color\":{\"text\":\"r\"},\"background"
                        + "\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5}}},\"customTemplates\":[{\"name\":\""
                        + "a\",\"title\":\"A\",\"postTypes\":[\"page\",\"post\"]},{\"name\":\"b\"}]}",
                "theme",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"c\",\"color\":\"#c\",\""
                        + "name\":\"C\"}]},\"spacing\":{\"units\":[\"em\"]}},\"styles\":{\"color\":{\"background\":"
                        + "\"g\"},\"background\":{\"backgroundImage\":{\"url\":\"b.png\"}}},\"customTemplates\":[{"
                        + "\"name\":\"z\",\"postTypes\":[\"x\"]}]}",
                "theme");
        check(s1, 1, "raw", "{\"units\":[\"px\",\"vh\"]}", "settings", "spacing");
        check(s1, 2, "raw", "{\"units\":[\"em\"]}", "settings", "spacing");
    }

    /** The root, block and block element background images are replaced whole; root elements and variations merge. */
    @Test
    void ha22BackgroundImageReplacedWholesale() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"styles\":{\"background\":{\"backgroundImage\":{\"url\":\"a\",\"id\":1},"
                        + "\"backgroundSize\":\"cover\"},\"elements\":{\"link\":{\"background\":{\"backgroundImage"
                        + "\":{\"url\":\"l\",\"id\":2},\"backgroundSize\":\"cover\"}}},\"blocks\":{\"core/group\":{"
                        + "\"background\":{\"backgroundImage\":{\"url\":\"g\",\"id\":3},\"backgroundSize\":\"cover"
                        + "\"},\"elements\":{\"link\":{\"background\":{\"backgroundImage\":{\"url\":\"gl\",\"id\":4"
                        + "},\"backgroundSize\":\"cover\"}}},\"variations\":{}},\"core/button\":{\"background\":{\""
                        + "backgroundImage\":{\"url\":\"b\",\"id\":5},\"backgroundSize\":\"cover\"},\"variations\":"
                        + "{\"outline\":{\"background\":{\"backgroundImage\":{\"url\":\"v\",\"id\":6},\"backgroundS"
                        + "ize\":\"cover\"}}}}}}}",
                "theme",
                "{\"version\":3,\"styles\":{\"background\":{\"backgroundImage\":{\"url\":\"a2\"},\"backgr"
                        + "oundSize\":\"cover\"},\"elements\":{\"link\":{\"background\":{\"backgroundImage\":{\"url"
                        + "\":\"l2\"},\"backgroundSize\":\"cover\"}}},\"blocks\":{\"core/group\":{\"background\":{"
                        + "\"backgroundImage\":{\"url\":\"g2\"},\"backgroundSize\":\"cover\"},\"elements\":{\"link"
                        + "\":{\"background\":{\"backgroundImage\":{\"url\":\"gl2\"},\"backgroundSize\":\"cover\"}}"
                        + "}},\"core/button\":{\"background\":{\"backgroundImage\":{\"url\":\"b2\"},\"backgroundSiz"
                        + "e\":\"cover\"},\"variations\":{\"outline\":{\"background\":{\"backgroundImage\":{\"url\""
                        + ":\"v2\"},\"backgroundSize\":\"cover\"}}}}}}}",
                "theme",
                "{\"version\":3,\"styles\":{\"background\":{\"backgroundImage\":null},\"blocks\":{\"core/"
                        + "group\":{\"background\":{\"backgroundImage\":\"str\"}}}}}",
                "custom");
        check(
                s0,
                1,
                "raw",
                "{\"background\":{\"backgroundImage\":{\"url\":\"a2\"},\"backgroundSize\":\"cover\"},\"el"
                        + "ements\":{\"link\":{\"background\":{\"backgroundImage\":{\"url\":\"l2\",\"id\":2},\"back"
                        + "groundSize\":\"cover\"}}},\"blocks\":{\"core/group\":{\"background\":{\"backgroundImage"
                        + "\":{\"url\":\"g2\"},\"backgroundSize\":\"cover\"},\"elements\":{\"link\":{\"background\""
                        + ":{\"backgroundImage\":{\"url\":\"gl2\"},\"backgroundSize\":\"cover\"}}},\"variations\":["
                        + "]},\"core/button\":{\"background\":{\"backgroundImage\":{\"url\":\"b2\"},\"backgroundSiz"
                        + "e\":\"cover\"},\"variations\":{\"outline\":{\"background\":{\"backgroundImage\":{\"url\""
                        + ":\"v2\",\"id\":6},\"backgroundSize\":\"cover\"}}}}}}",
                "styles");
        check(
                s0,
                2,
                "raw",
                "{\"background\":{\"backgroundImage\":null,\"backgroundSize\":\"cover\"},\"elements\":{\""
                        + "link\":{\"background\":{\"backgroundImage\":{\"url\":\"l2\",\"id\":2},\"backgroundSize\""
                        + ":\"cover\"}}},\"blocks\":{\"core/group\":{\"background\":{\"backgroundImage\":\"str\",\""
                        + "backgroundSize\":\"cover\"},\"elements\":{\"link\":{\"background\":{\"backgroundImage\":"
                        + "{\"url\":\"gl2\"},\"backgroundSize\":\"cover\"}}},\"variations\":[]},\"core/button\":{\""
                        + "background\":{\"backgroundImage\":{\"url\":\"b2\"},\"backgroundSize\":\"cover\"},\"varia"
                        + "tions\":{\"outline\":{\"background\":{\"backgroundImage\":{\"url\":\"v2\",\"id\":6},\"ba"
                        + "ckgroundSize\":\"cover\"}}}}}}",
                "styles");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"black\",\"color\":\"#00"
                        + "0\",\"name\":\"Black\"}]},\"spacing\":{\"units\":[\"px\",\"em\",\"rem\"]},\"typography\""
                        + ":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"13px\",\"name\":\"Small\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#a\",\""
                        + "name\":\"A\"},{\"slug\":\"b\",\"color\":\"#b\",\"name\":\"B\"}]},\"spacing\":{\"units\":"
                        + "[\"px\",\"vh\"]},\"typography\":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"1px\"},{"
                        + "\"slug\":\"x\",\"size\":\"2px\"}]}},\"styles\":{\"color\":{\"text\":\"r\"},\"background"
                        + "\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5}}},\"customTemplates\":[{\"name\":\""
                        + "a\",\"title\":\"A\",\"postTypes\":[\"page\",\"post\"]},{\"name\":\"b\"}]}",
                "theme",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"c\",\"color\":\"#c\",\""
                        + "name\":\"C\"}]},\"spacing\":{\"units\":[\"em\"]}},\"styles\":{\"color\":{\"background\":"
                        + "\"g\"},\"background\":{\"backgroundImage\":{\"url\":\"b.png\"}}},\"customTemplates\":[{"
                        + "\"name\":\"z\",\"postTypes\":[\"x\"]}]}",
                "theme");
        check(
                s1,
                2,
                "raw",
                "{\"color\":{\"text\":\"r\",\"background\":\"g\"},\"background\":{\"backgroundImage\":{\""
                        + "url\":\"b.png\"}}}",
                "styles");
        ArrayNode s2 = chain(
                "{\"version\":3,\"styles\":{\"blocks\":{\"core/group\":{\"elements\":[],\"background\":{"
                        + "\"backgroundImage\":{\"url\":\"a\",\"id\":1}}}}}}",
                "theme",
                "{\"version\":3,\"styles\":{\"blocks\":{\"core/group\":{\"background\":{\"backgroundImage"
                        + "\":{\"url\":\"b\"}}}}}}",
                "theme");
        check(
                s2,
                1,
                "raw",
                "{\"blocks\":{\"core/group\":{\"elements\":[],\"background\":{\"backgroundImage\":{\"url"
                        + "\":\"b\"}}}}}",
                "styles");
    }

    /**
     * Each origin's scale is flattened over the lower origins' scales before its sizes are computed and merged with its
     * own.
     */
    @Test
    void ha22SpacingSizesComeFromScalesFlattenedAcrossOrigins() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"operator\":\"*\",\"increme"
                        + "nt\":1.6,\"steps\":7,\"mediumStep\":2,\"unit\":\"rem\"}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"steps\":3},\"spacingSizes"
                        + "\":[{\"slug\":\"50\",\"size\":\"9px\",\"name\":\"Mine\"},{\"slug\":\"10\",\"size\":\"1px"
                        + "\",\"name\":\"Ten\"}]}}}",
                "theme",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"unit\":\"px\"}}}}",
                "custom");
        check(
                s0,
                1,
                "raw",
                "{\"spacingScale\":{\"default\":{\"operator\":\"*\",\"increment\":1.6,\"steps\":7,\"mediu"
                        + "mStep\":2,\"unit\":\"rem\"},\"theme\":{\"steps\":3}},\"spacingSizes\":{\"default\":[{\"n"
                        + "ame\":\"2X-Small\",\"slug\":\"20\",\"size\":\"0.49rem\"},{\"name\":\"X-Small\",\"slug\":"
                        + "\"30\",\"size\":\"0.78rem\"},{\"name\":\"Small\",\"slug\":\"40\",\"size\":\"1.25rem\"},{"
                        + "\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"2rem\"},{\"name\":\"Large\",\"slug\":\"60"
                        + "\",\"size\":\"3.2rem\"},{\"name\":\"X-Large\",\"slug\":\"70\",\"size\":\"5.12rem\"},{\"n"
                        + "ame\":\"2X-Large\",\"slug\":\"80\",\"size\":\"8.19rem\"}],\"theme\":[{\"slug\":\"10\",\""
                        + "size\":\"1px\",\"name\":\"Ten\"},{\"name\":\"Small\",\"slug\":\"40\",\"size\":\"1.25rem"
                        + "\"},{\"slug\":\"50\",\"size\":\"9px\",\"name\":\"Mine\"},{\"name\":\"Large\",\"slug\":\""
                        + "60\",\"size\":\"3.2rem\"}]}}",
                "settings",
                "spacing");
        check(
                s0,
                2,
                "raw",
                "{\"spacingScale\":{\"default\":{\"operator\":\"*\",\"increment\":1.6,\"steps\":7,\"mediu"
                        + "mStep\":2,\"unit\":\"rem\"},\"theme\":{\"steps\":3},\"custom\":{\"unit\":\"px\"}},\"spac"
                        + "ingSizes\":{\"default\":[{\"name\":\"2X-Small\",\"slug\":\"20\",\"size\":\"0.49rem\"},{"
                        + "\"name\":\"X-Small\",\"slug\":\"30\",\"size\":\"0.78rem\"},{\"name\":\"Small\",\"slug\":"
                        + "\"40\",\"size\":\"1.25rem\"},{\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"2rem\"},{\""
                        + "name\":\"Large\",\"slug\":\"60\",\"size\":\"3.2rem\"},{\"name\":\"X-Large\",\"slug\":\"7"
                        + "0\",\"size\":\"5.12rem\"},{\"name\":\"2X-Large\",\"slug\":\"80\",\"size\":\"8.19rem\"}],"
                        + "\"theme\":[{\"slug\":\"10\",\"size\":\"1px\",\"name\":\"Ten\"},{\"name\":\"Small\",\"slu"
                        + "g\":\"40\",\"size\":\"1.25rem\"},{\"slug\":\"50\",\"size\":\"9px\",\"name\":\"Mine\"},{"
                        + "\"name\":\"Large\",\"slug\":\"60\",\"size\":\"3.2rem\"}],\"custom\":[{\"name\":\"Small\""
                        + ",\"slug\":\"40\",\"size\":\"1.25px\"},{\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"2p"
                        + "x\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"3.2px\"}]}}",
                "settings",
                "spacing");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"operator\":\"+\",\"increme"
                        + "nt\":1,\"steps\":3,\"mediumStep\":3,\"unit\":\"px\"}}}}",
                "theme",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"increment\":2}}}}",
                "theme");
        check(
                s1,
                1,
                "raw",
                "{\"spacingScale\":{\"theme\":{\"operator\":\"+\",\"increment\":2,\"steps\":3,\"mediumSte"
                        + "p\":3,\"unit\":\"px\"}},\"spacingSizes\":{\"theme\":[{\"name\":\"Small\",\"slug\":\"40\""
                        + ",\"size\":\"1px\"},{\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"3px\"},{\"name\":\"La"
                        + "rge\",\"slug\":\"60\",\"size\":\"5px\"}]}}",
                "settings",
                "spacing");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"operator\":\"+\",\"increme"
                        + "nt\":1,\"steps\":3,\"mediumStep\":3,\"unit\":\"px\"}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"increment\":5}}}}",
                "custom");
        check(
                s2,
                1,
                "raw",
                "{\"spacingScale\":{\"default\":{\"operator\":\"+\",\"increment\":1,\"steps\":3,\"mediumS"
                        + "tep\":3,\"unit\":\"px\"},\"custom\":{\"increment\":5}},\"spacingSizes\":{\"default\":[{"
                        + "\"name\":\"Small\",\"slug\":\"40\",\"size\":\"2px\"},{\"name\":\"Medium\",\"slug\":\"50"
                        + "\",\"size\":\"3px\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"4px\"}],\"custom\":["
                        + "{\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"3px\"},{\"name\":\"Large\",\"slug\":\"60"
                        + "\",\"size\":\"8px\"},{\"name\":\"X-Large\",\"slug\":\"70\",\"size\":\"13px\"}]}}",
                "settings",
                "spacing");
        ArrayNode s3 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"operator\":\"+\",\"increme"
                        + "nt\":1,\"steps\":3,\"mediumStep\":3,\"unit\":\"px\"}}}}",
                "blocks",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"increment\":5}}}}",
                "theme");
        check(
                s3,
                1,
                "raw",
                "{\"spacingScale\":{\"blocks\":{\"operator\":\"+\",\"increment\":1,\"steps\":3,\"mediumSt"
                        + "ep\":3,\"unit\":\"px\"},\"theme\":{\"increment\":5}},\"spacingSizes\":{\"blocks\":[{\"na"
                        + "me\":\"Small\",\"slug\":\"40\",\"size\":\"2px\"},{\"name\":\"Medium\",\"slug\":\"50\",\""
                        + "size\":\"3px\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"4px\"}],\"theme\":[{\"nam"
                        + "e\":\"Medium\",\"slug\":\"50\",\"size\":\"3px\"},{\"name\":\"Large\",\"slug\":\"60\",\"s"
                        + "ize\":\"8px\"},{\"name\":\"X-Large\",\"slug\":\"70\",\"size\":\"13px\"}]}}",
                "settings",
                "spacing");
        ArrayNode s4 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"operator\":\"+\",\"increme"
                        + "nt\":1,\"steps\":3,\"mediumStep\":3,\"unit\":\"px\"}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"custom\":{\"steps\":5},\"t"
                        + "heme\":{\"unit\":\"em\"}},\"spacingSizes\":{\"custom\":[{\"slug\":\"x\",\"size\":\"1px\""
                        + "}]}}}}",
                "custom");
        check(
                s4,
                1,
                "raw",
                "{\"spacingScale\":{\"default\":{\"operator\":\"+\",\"increment\":1,\"steps\":3,\"mediumS"
                        + "tep\":3,\"unit\":\"px\"},\"custom\":{\"steps\":5},\"theme\":{\"unit\":\"em\"}},\"spacing"
                        + "Sizes\":{\"default\":[{\"name\":\"Small\",\"slug\":\"40\",\"size\":\"2px\"},{\"name\":\""
                        + "Medium\",\"slug\":\"50\",\"size\":\"3px\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":"
                        + "\"4px\"}],\"custom\":[{\"slug\":\"x\",\"size\":\"1px\"},{\"name\":\"X-Small\",\"slug\":"
                        + "\"30\",\"size\":\"1em\"},{\"name\":\"Small\",\"slug\":\"40\",\"size\":\"2em\"},{\"name\""
                        + ":\"Medium\",\"slug\":\"50\",\"size\":\"3em\"},{\"name\":\"Large\",\"slug\":\"60\",\"size"
                        + "\":\"4em\"},{\"name\":\"X-Large\",\"slug\":\"70\",\"size\":\"5em\"}],\"theme\":[{\"name"
                        + "\":\"Small\",\"slug\":\"40\",\"size\":\"2em\"},{\"name\":\"Medium\",\"slug\":\"50\",\"si"
                        + "ze\":\"3em\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"4em\"}]}}",
                "settings",
                "spacing");
        ArrayNode s5 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingSizes\":[{\"slug\":\"50\",\"size\":\""
                        + "1px\",\"name\":\"M\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"operator\":\"+\",\"increme"
                        + "nt\":1,\"steps\":3,\"mediumStep\":3,\"unit\":\"px\"},\"defaultSpacingSizes\":false}}}",
                "theme",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"steps\":0}}}}",
                "theme");
        check(
                s5,
                2,
                "raw",
                "{\"spacingSizes\":{\"default\":[{\"slug\":\"50\",\"size\":\"1px\",\"name\":\"M\"}],\"the"
                        + "me\":[]},\"spacingScale\":{\"theme\":{\"operator\":\"+\",\"increment\":1,\"steps\":0,\"m"
                        + "ediumStep\":3,\"unit\":\"px\"}},\"defaultSpacingSizes\":false}",
                "settings",
                "spacing");
        ArrayNode s6 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"operator\":\"+\",\"increme"
                        + "nt\":1,\"steps\":3,\"mediumStep\":3,\"unit\":\"px\"}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"theme\":[1,2]}}}}",
                "theme");
        check(
                s6,
                1,
                "raw",
                "{\"spacingScale\":{\"default\":{\"operator\":\"+\",\"increment\":1,\"steps\":3,\"mediumS"
                        + "tep\":3,\"unit\":\"px\"},\"theme\":[1,2]},\"spacingSizes\":{\"default\":[{\"name\":\"Sma"
                        + "ll\",\"slug\":\"40\",\"size\":\"2px\"},{\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"3"
                        + "px\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"4px\"}],\"theme\":[{\"name\":\"Smal"
                        + "l\",\"slug\":\"40\",\"size\":\"2px\"},{\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"3p"
                        + "x\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"4px\"}]}}",
                "settings",
                "spacing");
    }

    /**
     * Template lists, parts, patterns and custom lists merge by index: an item inherits the keys of the item it
     * replaces.
     */
    @Test
    void ha23ListsMergeByIndexInheritingKeys() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"customTemplates\":[{\"name\":\"pa\",\"title\":\"PA\",\"postTypes\":[\"p"
                        + "age\"]},{\"name\":\"pb\"}],\"templateParts\":[{\"name\":\"h\",\"area\":\"header\"},{\"na"
                        + "me\":\"f\",\"area\":\"footer\"}],\"patterns\":[\"a\",\"b\",\"c\"],\"settings\":{\"custom"
                        + "\":{\"l\":[1,2,3],\"o\":{\"a\":1}},\"blocks\":{\"core/paragraph\":{\"custom\":{\"x\":[1,"
                        + "{\"a\":1}]}}}},\"styles\":{\"css\":\"a\"}}",
                "theme",
                "{\"version\":3,\"customTemplates\":[{\"name\":\"ca\",\"title\":\"CA\"}],\"templateParts"
                        + "\":[{\"name\":\"k\"}],\"patterns\":[\"z\"],\"settings\":{\"custom\":{\"l\":[9],\"o\":[5]"
                        + "},\"blocks\":{\"core/paragraph\":{\"custom\":{\"x\":[null,{\"b\":2}]}}}},\"styles\":{\"c"
                        + "ss\":\"b\"}}",
                "theme",
                "{\"version\":3,\"templateParts\":{\"1\":{\"area\":\"x\"},\"5\":{\"name\":\"n\"}},\"patte"
                        + "rns\":\"s\",\"settings\":{\"custom\":{\"l\":{\"a\":1}}}}",
                "theme");
        check(
                s0,
                1,
                "raw",
                "{\"version\":3,\"customTemplates\":[{\"name\":\"ca\",\"title\":\"CA\",\"postTypes\":[\"p"
                        + "age\"]},{\"name\":\"pb\"}],\"templateParts\":[{\"name\":\"k\",\"area\":\"header\"},{\"na"
                        + "me\":\"f\",\"area\":\"footer\"}],\"patterns\":[\"z\",\"b\",\"c\"],\"settings\":{\"custom"
                        + "\":{\"l\":[9,2,3],\"o\":{\"a\":1,\"0\":5}},\"blocks\":{\"core/paragraph\":{\"custom\":{"
                        + "\"x\":[null,{\"a\":1,\"b\":2}]}}}},\"styles\":{\"css\":\"b\"}}");
        check(
                s0,
                2,
                "raw",
                "{\"version\":3,\"customTemplates\":[{\"name\":\"ca\",\"title\":\"CA\",\"postTypes\":[\"p"
                        + "age\"]},{\"name\":\"pb\"}],\"templateParts\":{\"0\":{\"name\":\"k\",\"area\":\"header\"}"
                        + ",\"1\":{\"name\":\"f\",\"area\":\"x\"},\"5\":{\"name\":\"n\"}},\"patterns\":\"s\",\"sett"
                        + "ings\":{\"custom\":{\"l\":{\"0\":9,\"1\":2,\"2\":3,\"a\":1},\"o\":{\"a\":1,\"0\":5}},\"b"
                        + "locks\":{\"core/paragraph\":{\"custom\":{\"x\":[null,{\"a\":1,\"b\":2}]}}}},\"styles\":{"
                        + "\"css\":\"b\"}}");
    }

    /** A palette of one origin replaces that origin's palette; other origins stay. */
    @Test
    void ha24SameOriginReplacesOtherOriginsStay() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"black\",\"color\":\"#00"
                        + "0\",\"name\":\"Black\"}]},\"spacing\":{\"units\":[\"px\",\"em\",\"rem\"]},\"typography\""
                        + ":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"13px\",\"name\":\"Small\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#a\",\""
                        + "name\":\"A\"},{\"slug\":\"b\",\"color\":\"#b\",\"name\":\"B\"}]},\"spacing\":{\"units\":"
                        + "[\"px\",\"vh\"]},\"typography\":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"1px\"},{"
                        + "\"slug\":\"x\",\"size\":\"2px\"}]}},\"styles\":{\"color\":{\"text\":\"r\"},\"background"
                        + "\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5}}},\"customTemplates\":[{\"name\":\""
                        + "a\",\"title\":\"A\",\"postTypes\":[\"page\",\"post\"]},{\"name\":\"b\"}]}",
                "theme",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"c\",\"color\":\"#c\",\""
                        + "name\":\"C\"}]},\"spacing\":{\"units\":[\"em\"]}},\"styles\":{\"color\":{\"background\":"
                        + "\"g\"},\"background\":{\"backgroundImage\":{\"url\":\"b.png\"}}},\"customTemplates\":[{"
                        + "\"name\":\"z\",\"postTypes\":[\"x\"]}]}",
                "theme");
        check(
                s0,
                2,
                "raw",
                "{\"palette\":{\"default\":[{\"slug\":\"black\",\"color\":\"#000\",\"name\":\"Black\"}],"
                        + "\"theme\":[{\"slug\":\"c\",\"color\":\"#c\",\"name\":\"C\"}]}}",
                "settings",
                "color");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"petite\",\"size"
                        + "\":\"1px\",\"name\":\"Petite\"},{\"slug\":\"5\",\"size\":\"1px\",\"name\":\"Five\"}]},\""
                        + "spacing\":{\"spacingSizes\":[{\"slug\":\"25\",\"size\":\"1px\",\"name\":\"Quarter\"}]},"
                        + "\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#a\",\"name\":\"Aname\"}]},\"blocks"
                        + "\":{\"core/paragraph\":{\"typography\":{\"fontSizes\":[{\"slug\":\"node-petite\",\"size"
                        + "\":\"1px\",\"name\":\"Node petite\"}]}}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"petite\"},{\"slu"
                        + "g\":\"5\"},{\"slug\":5},{\"slug\":\"petite\",\"name\":null},{\"slug\":\"petite\",\"name"
                        + "\":\"\"},{\"slug\":\"node-petite\"},{\"size\":\"1px\"}],\"defaultFontSizes\":false},\"sp"
                        + "acing\":{\"spacingSizes\":[{\"slug\":\"25\"},{\"slug\":25}],\"defaultSpacingSizes\":fals"
                        + "e},\"color\":{\"palette\":[{\"slug\":\"a\"}],\"defaultPalette\":false},\"blocks\":{\"cor"
                        + "e/paragraph\":{\"typography\":{\"fontSizes\":[{\"slug\":\"node-petite\"},{\"slug\":\"pet"
                        + "ite\"}]}}}}}",
                "theme",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"petite\"}]}}}",
                "custom");
        check(
                s1,
                2,
                "raw",
                "{\"fontSizes\":{\"default\":[{\"slug\":\"petite\",\"size\":\"1px\",\"name\":\"Petite\"},"
                        + "{\"slug\":\"5\",\"size\":\"1px\",\"name\":\"Five\"}],\"theme\":[{\"slug\":\"petite\",\"n"
                        + "ame\":\"Petite\"},{\"slug\":\"5\",\"name\":\"Five\"},{\"slug\":5},{\"slug\":\"petite\","
                        + "\"name\":\"Petite\"},{\"slug\":\"petite\",\"name\":\"\"},{\"slug\":\"node-petite\"},{\"s"
                        + "ize\":\"1px\"}],\"custom\":[{\"slug\":\"petite\"}]},\"defaultFontSizes\":false}",
                "settings",
                "typography");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":[{\"slug\":\"ink\",\"colo"
                        + "r\":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999"
                        + "\",\"name\":\"No slug\"}],\"custom\":[{\"slug\":\"ink\",\"color\":\"#111\",\"name\":\"Mi"
                        + "ne\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\":\"No slug\"}],"
                        + "\"default\":[{\"slug\":\"zz\",\"color\":\"#0\"}]}}}}",
                "custom");
        check(
                s2,
                1,
                "raw",
                "{\"color\":{\"palette\":{\"default\":[{\"slug\":\"zz\",\"color\":\"#0\"}],\"theme\":[{\""
                        + "slug\":\"ink\",\"color\":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123"
                        + "\"}],\"custom\":[{\"slug\":\"ink\",\"color\":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own"
                        + "\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\":\"No slug\"}]},\"defaultPalette\":tr"
                        + "ue}}",
                "settings");
    }

    /**
     * With a gate on, theme presets with default slugs (root and node defaults) and without slugs are dropped; others
     * stay.
     */
    @Test
    void ha25GatesFilterThemePresetsOnly() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s0,
                1,
                "raw",
                "{\"color\":{\"palette\":{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":"
                        + "\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"sl"
                        + "ug\":\"own\",\"color\":\"#123\"}]},\"defaultPalette\":true}}",
                "settings");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "blocks");
        check(
                s1,
                1,
                "raw",
                "{\"color\":{\"palette\":{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":"
                        + "\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"blocks\":[{\"s"
                        + "lug\":\"ink\",\"color\":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\""
                        + "},{\"color\":\"#999\",\"name\":\"No slug\"}]},\"defaultPalette\":true}}",
                "settings");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"dimensions\":{\"aspectRatios\":[{\"slug\":\"wide-ish\",\""
                        + "ratio\":\"5/3\"}],\"defaultAspectRatios\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"dimensions\":{\"aspectRatios\":[{\"slug\":\"wide-ish\",\""
                        + "ratio\":\"5/3\",\"extra\":1},{\"slug\":\"own-aspect-ratios\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s2,
                1,
                "raw",
                "{\"dimensions\":{\"aspectRatios\":{\"default\":[{\"slug\":\"wide-ish\",\"ratio\":\"5/3\""
                        + "}],\"theme\":[{\"slug\":\"own-aspect-ratios\"}]},\"defaultAspectRatios\":true}}",
                "settings");
        ArrayNode s3 = chain(
                "{\"version\":3,\"settings\":{\"dimensions\":{\"aspectRatios\":[{\"slug\":\"wide-ish\",\""
                        + "ratio\":\"5/3\"}],\"defaultAspectRatios\":false}}}",
                "default",
                "{\"version\":3,\"settings\":{\"dimensions\":{\"aspectRatios\":[{\"slug\":\"wide-ish\",\""
                        + "ratio\":\"5/3\",\"extra\":1},{\"slug\":\"own-aspect-ratios\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s3,
                1,
                "raw",
                "{\"dimensions\":{\"aspectRatios\":{\"default\":[{\"slug\":\"wide-ish\",\"ratio\":\"5/3\""
                        + "}],\"theme\":[{\"slug\":\"wide-ish\",\"ratio\":\"5/3\",\"extra\":1},{\"slug\":\"own-aspe"
                        + "ct-ratios\"},{\"noslug\":1}]},\"defaultAspectRatios\":false}}",
                "settings");
        ArrayNode s4 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"gradients\":[{\"slug\":\"g\",\"gradient\":\"x"
                        + "\"}],\"defaultGradients\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"gradients\":[{\"slug\":\"g\",\"gradient\":\"x"
                        + "\",\"extra\":1},{\"slug\":\"own-gradients\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s4,
                1,
                "raw",
                "{\"color\":{\"gradients\":{\"default\":[{\"slug\":\"g\",\"gradient\":\"x\"}],\"theme\":["
                        + "{\"slug\":\"own-gradients\"}]},\"defaultGradients\":true}}",
                "settings");
        ArrayNode s5 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"gradients\":[{\"slug\":\"g\",\"gradient\":\"x"
                        + "\"}],\"defaultGradients\":false}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"gradients\":[{\"slug\":\"g\",\"gradient\":\"x"
                        + "\",\"extra\":1},{\"slug\":\"own-gradients\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s5,
                1,
                "raw",
                "{\"color\":{\"gradients\":{\"default\":[{\"slug\":\"g\",\"gradient\":\"x\"}],\"theme\":["
                        + "{\"slug\":\"g\",\"gradient\":\"x\",\"extra\":1},{\"slug\":\"own-gradients\"},{\"noslug\""
                        + ":1}]},\"defaultGradients\":false}}",
                "settings");
        ArrayNode s6 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"duotone\":[{\"slug\":\"d\",\"colors\":[\"#0101"
                        + "01\",\"#fefefe\"]}],\"defaultDuotone\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"duotone\":[{\"slug\":\"d\",\"colors\":[\"#0101"
                        + "01\",\"#fefefe\"],\"extra\":1},{\"slug\":\"own-duotone\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s6,
                1,
                "raw",
                "{\"color\":{\"duotone\":{\"default\":[{\"slug\":\"d\",\"colors\":[\"#010101\",\"#fefefe"
                        + "\"]}],\"theme\":[{\"slug\":\"own-duotone\"}]},\"defaultDuotone\":true}}",
                "settings");
        ArrayNode s7 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"duotone\":[{\"slug\":\"d\",\"colors\":[\"#0101"
                        + "01\",\"#fefefe\"]}],\"defaultDuotone\":false}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"duotone\":[{\"slug\":\"d\",\"colors\":[\"#0101"
                        + "01\",\"#fefefe\"],\"extra\":1},{\"slug\":\"own-duotone\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s7,
                1,
                "raw",
                "{\"color\":{\"duotone\":{\"default\":[{\"slug\":\"d\",\"colors\":[\"#010101\",\"#fefefe"
                        + "\"]}],\"theme\":[{\"slug\":\"d\",\"colors\":[\"#010101\",\"#fefefe\"],\"extra\":1},{\"sl"
                        + "ug\":\"own-duotone\"},{\"noslug\":1}]},\"defaultDuotone\":false}}",
                "settings");
        ArrayNode s8 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"petite\",\"size"
                        + "\":\"1px\"}],\"defaultFontSizes\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"petite\",\"size"
                        + "\":\"1px\",\"extra\":1},{\"slug\":\"own-font-sizes\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s8,
                1,
                "raw",
                "{\"typography\":{\"fontSizes\":{\"default\":[{\"slug\":\"petite\",\"size\":\"1px\"}],\"t"
                        + "heme\":[{\"slug\":\"own-font-sizes\"}]},\"defaultFontSizes\":true}}",
                "settings");
        ArrayNode s9 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"petite\",\"size"
                        + "\":\"1px\"}],\"defaultFontSizes\":false}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"petite\",\"size"
                        + "\":\"1px\",\"extra\":1},{\"slug\":\"own-font-sizes\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s9,
                1,
                "raw",
                "{\"typography\":{\"fontSizes\":{\"default\":[{\"slug\":\"petite\",\"size\":\"1px\"}],\"t"
                        + "heme\":[{\"slug\":\"petite\",\"size\":\"1px\",\"extra\":1},{\"slug\":\"own-font-sizes\"}"
                        + ",{\"noslug\":1}]},\"defaultFontSizes\":false}}",
                "settings");
        ArrayNode s10 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingSizes\":[{\"slug\":\"25\",\"size\":\""
                        + "1px\"}],\"defaultSpacingSizes\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingSizes\":[{\"slug\":\"25\",\"size\":\""
                        + "1px\",\"extra\":1},{\"slug\":\"own-spacing-sizes\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s10,
                1,
                "raw",
                "{\"spacing\":{\"spacingSizes\":{\"default\":[{\"slug\":\"25\",\"size\":\"1px\"}],\"theme"
                        + "\":[{\"slug\":\"own-spacing-sizes\"}]},\"defaultSpacingSizes\":true}}",
                "settings");
        ArrayNode s11 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingSizes\":[{\"slug\":\"25\",\"size\":\""
                        + "1px\"}],\"defaultSpacingSizes\":false}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingSizes\":[{\"slug\":\"25\",\"size\":\""
                        + "1px\",\"extra\":1},{\"slug\":\"own-spacing-sizes\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s11,
                1,
                "raw",
                "{\"spacing\":{\"spacingSizes\":{\"default\":[{\"slug\":\"25\",\"size\":\"1px\"}],\"theme"
                        + "\":[{\"slug\":\"25\",\"size\":\"1px\",\"extra\":1},{\"slug\":\"own-spacing-sizes\"},{\"n"
                        + "oslug\":1}]},\"defaultSpacingSizes\":false}}",
                "settings");
        ArrayNode s12 = chain(
                "{\"version\":3,\"settings\":{\"shadow\":{\"presets\":[{\"slug\":\"soft\",\"shadow\":\"x"
                        + "\"}],\"defaultPresets\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"shadow\":{\"presets\":[{\"slug\":\"soft\",\"shadow\":\"x"
                        + "\",\"extra\":1},{\"slug\":\"own-shadows\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s12,
                1,
                "raw",
                "{\"shadow\":{\"presets\":{\"default\":[{\"slug\":\"soft\",\"shadow\":\"x\"}],\"theme\":["
                        + "{\"slug\":\"own-shadows\"}]},\"defaultPresets\":true}}",
                "settings");
        ArrayNode s13 = chain(
                "{\"version\":3,\"settings\":{\"shadow\":{\"presets\":[{\"slug\":\"soft\",\"shadow\":\"x"
                        + "\"}],\"defaultPresets\":false}}}",
                "default",
                "{\"version\":3,\"settings\":{\"shadow\":{\"presets\":[{\"slug\":\"soft\",\"shadow\":\"x"
                        + "\",\"extra\":1},{\"slug\":\"own-shadows\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s13,
                1,
                "raw",
                "{\"shadow\":{\"presets\":{\"default\":[{\"slug\":\"soft\",\"shadow\":\"x\"}],\"theme\":["
                        + "{\"slug\":\"soft\",\"shadow\":\"x\",\"extra\":1},{\"slug\":\"own-shadows\"},{\"noslug\":"
                        + "1}]},\"defaultPresets\":false}}",
                "settings");
        ArrayNode s14 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontFamilies\":[{\"slug\":\"ff\",\"fontFa"
                        + "mily\":\"x\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontFamilies\":[{\"slug\":\"ff\",\"fontFa"
                        + "mily\":\"x\",\"extra\":1},{\"slug\":\"own-font-families\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s14,
                1,
                "raw",
                "{\"typography\":{\"fontFamilies\":{\"default\":[{\"slug\":\"ff\",\"fontFamily\":\"x\"}],"
                        + "\"theme\":[{\"slug\":\"ff\",\"fontFamily\":\"x\"},{\"slug\":\"own-font-families\"},[]]}}"
                        + "}",
                "settings");
        ArrayNode s15 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontFamilies\":[{\"slug\":\"ff\",\"fontFa"
                        + "mily\":\"x\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontFamilies\":[{\"slug\":\"ff\",\"fontFa"
                        + "mily\":\"x\",\"extra\":1},{\"slug\":\"own-font-families\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s15,
                1,
                "raw",
                "{\"typography\":{\"fontFamilies\":{\"default\":[{\"slug\":\"ff\",\"fontFamily\":\"x\"}],"
                        + "\"theme\":[{\"slug\":\"ff\",\"fontFamily\":\"x\"},{\"slug\":\"own-font-families\"},[]]}}"
                        + "}",
                "settings");
        ArrayNode s16 = chain(
                "{\"version\":3,\"settings\":{\"border\":{\"radiusSizes\":[{\"slug\":\"r\",\"size\":\"1px" + "\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"border\":{\"radiusSizes\":[{\"slug\":\"r\",\"size\":\"1px"
                        + "\",\"extra\":1},{\"slug\":\"own-radius-sizes\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s16,
                1,
                "raw",
                "{\"border\":{\"radiusSizes\":{\"default\":[{\"slug\":\"r\",\"size\":\"1px\"}],\"theme\":"
                        + "[{\"slug\":\"r\",\"size\":\"1px\",\"extra\":1},{\"slug\":\"own-radius-sizes\"},{\"noslug"
                        + "\":1}]}}}",
                "settings");
        ArrayNode s17 = chain(
                "{\"version\":3,\"settings\":{\"border\":{\"radiusSizes\":[{\"slug\":\"r\",\"size\":\"1px" + "\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"border\":{\"radiusSizes\":[{\"slug\":\"r\",\"size\":\"1px"
                        + "\",\"extra\":1},{\"slug\":\"own-radius-sizes\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s17,
                1,
                "raw",
                "{\"border\":{\"radiusSizes\":{\"default\":[{\"slug\":\"r\",\"size\":\"1px\"}],\"theme\":"
                        + "[{\"slug\":\"r\",\"size\":\"1px\",\"extra\":1},{\"slug\":\"own-radius-sizes\"},{\"noslug"
                        + "\":1}]}}}",
                "settings");
        ArrayNode s18 = chain(
                "{\"version\":3,\"settings\":{\"dimensions\":{\"dimensionSizes\":[{\"slug\":\"ds\",\"size"
                        + "\":\"1px\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"dimensions\":{\"dimensionSizes\":[{\"slug\":\"ds\",\"size"
                        + "\":\"1px\",\"extra\":1},{\"slug\":\"own-dimension-sizes\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s18,
                1,
                "raw",
                "{\"dimensions\":{\"dimensionSizes\":{\"default\":[{\"slug\":\"ds\",\"size\":\"1px\"}],\""
                        + "theme\":[{\"slug\":\"ds\",\"size\":\"1px\",\"extra\":1},{\"slug\":\"own-dimension-sizes"
                        + "\"},{\"noslug\":1}]}}}",
                "settings");
        ArrayNode s19 = chain(
                "{\"version\":3,\"settings\":{\"dimensions\":{\"dimensionSizes\":[{\"slug\":\"ds\",\"size"
                        + "\":\"1px\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"dimensions\":{\"dimensionSizes\":[{\"slug\":\"ds\",\"size"
                        + "\":\"1px\",\"extra\":1},{\"slug\":\"own-dimension-sizes\"},{\"noslug\":1}]}}}",
                "theme");
        check(
                s19,
                1,
                "raw",
                "{\"dimensions\":{\"dimensionSizes\":{\"default\":[{\"slug\":\"ds\",\"size\":\"1px\"}],\""
                        + "theme\":[{\"slug\":\"ds\",\"size\":\"1px\",\"extra\":1},{\"slug\":\"own-dimension-sizes"
                        + "\"},{\"noslug\":1}]}}}",
                "settings");
    }

    /** Any truthy gate filters, wherever it was set; a falsy or absent gate does not. */
    @Test
    void ha25GateValueIsTruthy() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s0,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"own\",\"color\":\""
                        + "#123\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":false}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s1,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":null}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s2,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s3 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":0}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s3,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s4 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":1}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s4,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"own\",\"color\":\""
                        + "#123\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s5 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":\"\"}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s5,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s6 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":\"0\"}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s6,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s7 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":\"false\"}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s7,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"own\",\"color\":\""
                        + "#123\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s8 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":[]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s8,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s9 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":[1]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s9,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"own\",\"color\":\""
                        + "#123\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s10 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s10,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s11 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}],\"defaultPalette\":true}}}",
                "theme");
        check(
                s11,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"own\",\"color\":\""
                        + "#123\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s12 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}],\"defaultPalette\":false}}}",
                "theme");
        check(
                s12,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s13 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}],\"defaultPalette\":null}}}",
                "theme");
        check(
                s13,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s14 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}],\"defaultPalette\":0}}}",
                "theme");
        check(
                s14,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s15 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}],\"defaultPalette\":1}}}",
                "theme");
        check(
                s15,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"own\",\"color\":\""
                        + "#123\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s16 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}],\"defaultPalette\":\"\"}}}",
                "theme");
        check(
                s16,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s17 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}],\"defaultPalette\":\"0\"}}}",
                "theme");
        check(
                s17,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s18 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}],\"defaultPalette\":\"false\"}}}",
                "theme");
        check(
                s18,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"own\",\"color\":\""
                        + "#123\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s19 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}],\"defaultPalette\":[]}}}",
                "theme");
        check(
                s19,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"ink\",\"color\":\""
                        + "#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"na"
                        + "me\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s20 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}],\"defaultPalette\":[1]}}}",
                "theme");
        check(
                s20,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"own\",\"color\":\""
                        + "#123\"}]}",
                "settings",
                "color",
                "palette");
        ArrayNode s21 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s21,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"own\",\"color\":\""
                        + "#123\"}]}",
                "settings",
                "color",
                "palette");
    }

    /** A gate the setting node has (even null) wins over the root's. */
    @Test
    void ha25GateReadNodeThenRoot() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true},\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"slug\""
                        + ":\"p1\",\"color\":\"#1\"}],\"defaultPalette\":false}}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]},\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"slug\":\"ink"
                        + "\",\"color\":\"#2\"},{\"slug\":\"p1\",\"color\":\"#3\"},{\"slug\":\"x\",\"color\":\"#4\""
                        + "},{\"color\":\"#5\"}]}}}}}",
                "theme");
        check(
                s0,
                1,
                "raw",
                "{\"color\":{\"palette\":{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":"
                        + "\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"sl"
                        + "ug\":\"own\",\"color\":\"#123\"}]},\"defaultPalette\":true},\"blocks\":{\"core/paragraph"
                        + "\":{\"color\":{\"palette\":{\"default\":[{\"slug\":\"p1\",\"color\":\"#1\"}],\"theme\":["
                        + "{\"slug\":\"ink\",\"color\":\"#2\"},{\"slug\":\"p1\",\"color\":\"#3\"},{\"slug\":\"x\","
                        + "\"color\":\"#4\"},{\"color\":\"#5\"}]},\"defaultPalette\":false}}}}",
                "settings");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":false},\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"slug"
                        + "\":\"p1\",\"color\":\"#1\"}],\"defaultPalette\":true}}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]},\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"slug\":\"ink"
                        + "\",\"color\":\"#2\"},{\"slug\":\"p1\",\"color\":\"#3\"},{\"slug\":\"x\",\"color\":\"#4\""
                        + "},{\"color\":\"#5\"}]}}}}}",
                "theme");
        check(
                s1,
                1,
                "raw",
                "{\"color\":{\"palette\":{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":"
                        + "\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"sl"
                        + "ug\":\"ink\",\"color\":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"}"
                        + ",{\"color\":\"#999\",\"name\":\"No slug\"}]},\"defaultPalette\":false},\"blocks\":{\"cor"
                        + "e/paragraph\":{\"color\":{\"palette\":{\"default\":[{\"slug\":\"p1\",\"color\":\"#1\"}],"
                        + "\"theme\":[{\"slug\":\"x\",\"color\":\"#4\"}]},\"defaultPalette\":true}}}}",
                "settings");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true},\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"slug\""
                        + ":\"p1\",\"color\":\"#1\"}],\"defaultPalette\":null}}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]},\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"slug\":\"ink"
                        + "\",\"color\":\"#2\"},{\"slug\":\"p1\",\"color\":\"#3\"},{\"slug\":\"x\",\"color\":\"#4\""
                        + "},{\"color\":\"#5\"}]}}}}}",
                "theme");
        check(
                s2,
                1,
                "raw",
                "{\"color\":{\"palette\":{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":"
                        + "\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"sl"
                        + "ug\":\"own\",\"color\":\"#123\"}]},\"defaultPalette\":true},\"blocks\":{\"core/paragraph"
                        + "\":{\"color\":{\"palette\":{\"default\":[{\"slug\":\"p1\",\"color\":\"#1\"}],\"theme\":["
                        + "{\"slug\":\"ink\",\"color\":\"#2\"},{\"slug\":\"p1\",\"color\":\"#3\"},{\"slug\":\"x\","
                        + "\"color\":\"#4\"},{\"color\":\"#5\"}]},\"defaultPalette\":null}}}}",
                "settings");
        ArrayNode s3 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":false},\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"slug"
                        + "\":\"p1\",\"color\":\"#1\"}]}}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]},\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"slug\":\"ink"
                        + "\",\"color\":\"#2\"},{\"slug\":\"p1\",\"color\":\"#3\"},{\"slug\":\"x\",\"color\":\"#4\""
                        + "},{\"color\":\"#5\"}]}}}}}",
                "theme");
        check(
                s3,
                1,
                "raw",
                "{\"color\":{\"palette\":{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":"
                        + "\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"sl"
                        + "ug\":\"ink\",\"color\":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"}"
                        + ",{\"color\":\"#999\",\"name\":\"No slug\"}]},\"defaultPalette\":false},\"blocks\":{\"cor"
                        + "e/paragraph\":{\"color\":{\"palette\":{\"default\":[{\"slug\":\"p1\",\"color\":\"#1\"}],"
                        + "\"theme\":[{\"slug\":\"ink\",\"color\":\"#2\"},{\"slug\":\"p1\",\"color\":\"#3\"},{\"slu"
                        + "g\":\"x\",\"color\":\"#4\"},{\"color\":\"#5\"}]}}}}}",
                "settings");
        ArrayNode s4 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}]},"
                        + "\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"slug\":\"p1\",\"color\":\"#1"
                        + "\"}],\"defaultPalette\":true}}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]},\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"slug\":\"ink"
                        + "\",\"color\":\"#2\"},{\"slug\":\"p1\",\"color\":\"#3\"},{\"slug\":\"x\",\"color\":\"#4\""
                        + "},{\"color\":\"#5\"}]}}}}}",
                "theme");
        check(
                s4,
                1,
                "raw",
                "{\"color\":{\"palette\":{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":"
                        + "\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"sl"
                        + "ug\":\"ink\",\"color\":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"}"
                        + ",{\"color\":\"#999\",\"name\":\"No slug\"}]}},\"blocks\":{\"core/paragraph\":{\"color\":"
                        + "{\"palette\":{\"default\":[{\"slug\":\"p1\",\"color\":\"#1\"}],\"theme\":[{\"slug\":\"x"
                        + "\",\"color\":\"#4\"}]},\"defaultPalette\":true}}}}",
                "settings");
    }

    /** Presets without a slug are dropped only when there are default slugs to filter by. */
    @Test
    void ha25PresetsWithoutSlugDropped() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(s0, 1, "raw", "[{\"slug\":\"own\",\"color\":\"#123\"}]", "settings", "color", "palette", "theme");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":false}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "theme");
        check(
                s1,
                1,
                "raw",
                "[{\"slug\":\"ink\",\"color\":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#"
                        + "123\"},{\"color\":\"#999\",\"name\":\"No slug\"}]",
                "settings",
                "color",
                "palette",
                "theme");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\"},{\"color\":\"#1\"}" + ",[1]]}}}",
                "theme");
        check(s2, 1, "raw", "{\"theme\":[{\"slug\":\"a\"},{\"color\":\"#1\"},[1]]}", "settings", "color", "palette");
    }

    /** User presets of any origin key except theme are never filtered. */
    @Test
    void ha25CustomPresetsNeverFiltered() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#111"
                        + "\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\""
                        + ":\"No slug\"}]}}}",
                "custom");
        check(
                s0,
                1,
                "raw",
                "{\"color\":{\"palette\":{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":"
                        + "\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"custom\":[{\"s"
                        + "lug\":\"ink\",\"color\":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\""
                        + "},{\"color\":\"#999\",\"name\":\"No slug\"}]},\"defaultPalette\":true}}",
                "settings");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":[{\"slug\":\"ink\",\"colo"
                        + "r\":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999"
                        + "\",\"name\":\"No slug\"}],\"custom\":[{\"slug\":\"ink\",\"color\":\"#111\",\"name\":\"Mi"
                        + "ne\"},{\"slug\":\"own\",\"color\":\"#123\"},{\"color\":\"#999\",\"name\":\"No slug\"}],"
                        + "\"default\":[{\"slug\":\"zz\",\"color\":\"#0\"}]}}}}",
                "custom");
        check(
                s1,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"zz\",\"color\":\"#0\"}],\"theme\":[{\"slug\":\"ink\",\"color\""
                        + ":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"}],\"custom\":[{\"slug"
                        + "\":\"ink\",\"color\":\"#111\",\"name\":\"Mine\"},{\"slug\":\"own\",\"color\":\"#123\"},{"
                        + "\"color\":\"#999\",\"name\":\"No slug\"}]}",
                "settings",
                "color",
                "palette");
    }

    /** A default slug filters only a theme slug of the same type and value. */
    @Test
    void ha25SlugsComparedIdentically() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"5\",\"color\":\"#5\"},{"
                        + "\"slug\":7,\"color\":\"#7\"},{\"slug\":true}],\"defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":5},{\"slug\":\"5\"},{\"sl"
                        + "ug\":\"7\"},{\"slug\":7},{\"slug\":1},{\"slug\":true},{\"slug\":7.0}]}}}",
                "theme");
        check(
                s0,
                1,
                "raw",
                "[{\"slug\":5},{\"slug\":\"7\"},{\"slug\":1},{\"slug\":7.0}]",
                "settings",
                "color",
                "palette",
                "theme");
    }

    /**
     * The root default slugs are read after the recursive merge, before the incoming default presets replace them.
     */
    @Test
    void ha25DefaultSlugsReadAfterTheRecursiveMerge() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"default\":[{\"slug\":\"zz\",\"col"
                        + "or\":\"#0\"}],\"theme\":[{\"slug\":\"ink\"},{\"slug\":\"paper\"},{\"slug\":\"zz\"},{\"sl"
                        + "ug\":\"own\"}]}}}}",
                "custom");
        check(
                s0,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"zz\",\"color\":\"#0\"}],\"theme\":[{\"slug\":\"ink\"},{\"slug"
                        + "\":\"own\"}]}",
                "settings",
                "color",
                "palette");
    }

    /** Filtering turns a text into an empty list and keyed presets into a list. */
    @Test
    void ha25FilteredValuesBecomeLists() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":\"str\"},\"gradients\":{"
                        + "\"theme\":\"str\"}}}}",
                "custom");
        check(
                s0,
                1,
                "raw",
                "{\"palette\":{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\""
                        + "slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[]},\"defaultPalet"
                        + "te\":true,\"gradients\":{\"theme\":\"str\"}}",
                "settings",
                "color");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"ink\",\"color\":\"#0101"
                        + "01\",\"name\":\"Ink\"},{\"slug\":\"paper\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\""
                        + "defaultPalette\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":{\"x\":{\"slug\":\"own\"}"
                        + ",\"y\":{\"slug\":\"ink\"}}}}}}",
                "custom");
        check(
                s1,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"ink\",\"color\":\"#010101\",\"name\":\"Ink\"},{\"slug\":\"pape"
                        + "r\",\"color\":\"#fefefe\",\"name\":\"Paper\"}],\"theme\":[{\"slug\":\"own\"}]}",
                "settings",
                "color",
                "palette");
    }

    /** Theme font and spacing sizes without a name take the name of the node's default with an identical slug. */
    @Test
    void ha26ThemeSizesTakeDefaultNames() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"black\",\"color\":\"#00"
                        + "0\",\"name\":\"Black\"}]},\"spacing\":{\"units\":[\"px\",\"em\",\"rem\"]},\"typography\""
                        + ":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"13px\",\"name\":\"Small\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#a\",\""
                        + "name\":\"A\"},{\"slug\":\"b\",\"color\":\"#b\",\"name\":\"B\"}]},\"spacing\":{\"units\":"
                        + "[\"px\",\"vh\"]},\"typography\":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"1px\"},{"
                        + "\"slug\":\"x\",\"size\":\"2px\"}]}},\"styles\":{\"color\":{\"text\":\"r\"},\"background"
                        + "\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5}}},\"customTemplates\":[{\"name\":\""
                        + "a\",\"title\":\"A\",\"postTypes\":[\"page\",\"post\"]},{\"name\":\"b\"}]}",
                "theme",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"c\",\"color\":\"#c\",\""
                        + "name\":\"C\"}]},\"spacing\":{\"units\":[\"em\"]}},\"styles\":{\"color\":{\"background\":"
                        + "\"g\"},\"background\":{\"backgroundImage\":{\"url\":\"b.png\"}}},\"customTemplates\":[{"
                        + "\"name\":\"z\",\"postTypes\":[\"x\"]}]}",
                "theme");
        check(
                s0,
                1,
                "raw",
                "{\"fontSizes\":{\"default\":[{\"slug\":\"small\",\"size\":\"13px\",\"name\":\"Small\"}],"
                        + "\"theme\":[{\"slug\":\"small\",\"size\":\"1px\",\"name\":\"Small\"},{\"slug\":\"x\",\"si"
                        + "ze\":\"2px\"}]}}",
                "settings",
                "typography");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"petite\",\"size"
                        + "\":\"1px\",\"name\":\"Petite\"},{\"slug\":\"5\",\"size\":\"1px\",\"name\":\"Five\"}]},\""
                        + "spacing\":{\"spacingSizes\":[{\"slug\":\"25\",\"size\":\"1px\",\"name\":\"Quarter\"}]},"
                        + "\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#a\",\"name\":\"Aname\"}]},\"blocks"
                        + "\":{\"core/paragraph\":{\"typography\":{\"fontSizes\":[{\"slug\":\"node-petite\",\"size"
                        + "\":\"1px\",\"name\":\"Node petite\"}]}}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"petite\"},{\"slu"
                        + "g\":\"5\"},{\"slug\":5},{\"slug\":\"petite\",\"name\":null},{\"slug\":\"petite\",\"name"
                        + "\":\"\"},{\"slug\":\"node-petite\"},{\"size\":\"1px\"}],\"defaultFontSizes\":false},\"sp"
                        + "acing\":{\"spacingSizes\":[{\"slug\":\"25\"},{\"slug\":25}],\"defaultSpacingSizes\":fals"
                        + "e},\"color\":{\"palette\":[{\"slug\":\"a\"}],\"defaultPalette\":false},\"blocks\":{\"cor"
                        + "e/paragraph\":{\"typography\":{\"fontSizes\":[{\"slug\":\"node-petite\"},{\"slug\":\"pet"
                        + "ite\"}]}}}}}",
                "theme",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"petite\"}]}}}",
                "custom");
        check(
                s1,
                1,
                "raw",
                "{\"typography\":{\"fontSizes\":{\"default\":[{\"slug\":\"petite\",\"size\":\"1px\",\"nam"
                        + "e\":\"Petite\"},{\"slug\":\"5\",\"size\":\"1px\",\"name\":\"Five\"}],\"theme\":[{\"slug"
                        + "\":\"petite\",\"name\":\"Petite\"},{\"slug\":\"5\",\"name\":\"Five\"},{\"slug\":5},{\"sl"
                        + "ug\":\"petite\",\"name\":\"Petite\"},{\"slug\":\"petite\",\"name\":\"\"},{\"slug\":\"nod"
                        + "e-petite\"},{\"size\":\"1px\"}]},\"defaultFontSizes\":false},\"spacing\":{\"spacingSizes"
                        + "\":{\"default\":[{\"slug\":\"25\",\"size\":\"1px\",\"name\":\"Quarter\"}],\"theme\":[{\""
                        + "slug\":\"25\",\"name\":\"Quarter\"},{\"slug\":25}]},\"defaultSpacingSizes\":false},\"col"
                        + "or\":{\"palette\":{\"default\":[{\"slug\":\"a\",\"color\":\"#a\",\"name\":\"Aname\"}],\""
                        + "theme\":[{\"slug\":\"a\"}]},\"defaultPalette\":false},\"blocks\":{\"core/paragraph\":{\""
                        + "typography\":{\"fontSizes\":{\"default\":[{\"slug\":\"node-petite\",\"size\":\"1px\",\"n"
                        + "ame\":\"Node petite\"}],\"theme\":[{\"slug\":\"node-petite\",\"name\":\"Node petite\"},{"
                        + "\"slug\":\"petite\"}]}}}}}",
                "settings");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"s\",\"name\":\"S" + "\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"s\"},{\"slug\":"
                        + "\"t\"}]}}}",
                "theme");
        check(
                s2,
                1,
                "raw",
                "{\"typography\":{\"fontSizes\":{\"default\":[{\"slug\":\"s\",\"name\":\"S\"}],\"theme\":"
                        + "[{\"slug\":\"s\",\"name\":\"S\"},{\"slug\":\"t\"}]}}}",
                "settings");
        ArrayNode s3 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"s\",\"name\":\"S" + "\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":{\"theme\":{\"k\":{\"slug\":"
                        + "\"s\"},\"j\":{\"slug\":\"s\",\"name\":\"own\"}}},\"defaultFontSizes\":false}}}",
                "custom");
        check(
                s3,
                1,
                "raw",
                "{\"default\":[{\"slug\":\"s\",\"name\":\"S\"}],\"theme\":{\"k\":{\"slug\":\"s\",\"name\""
                        + ":\"S\"},\"j\":{\"slug\":\"s\",\"name\":\"own\"}}}",
                "settings",
                "typography",
                "fontSizes");
    }

    /** A missing slug is null, and null matches a default preset without a slug. */
    @Test
    void ha26MissingSlugsMatchDefaultsWithoutSlug() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"size\":\"1px\",\"name\":"
                        + "\"No slug\"},{\"slug\":\"s\",\"name\":\"S\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"size\":\"2px\"},{\"slug\""
                        + ":null},[1],{\"slug\":\"s\",\"name\":null}],\"defaultFontSizes\":false}}}",
                "theme");
        check(
                s0,
                1,
                "raw",
                "{\"default\":[{\"size\":\"1px\",\"name\":\"No slug\"},{\"slug\":\"s\",\"name\":\"S\"}],"
                        + "\"theme\":[{\"size\":\"2px\",\"name\":\"No slug\"},{\"slug\":null,\"name\":\"No slug\"},"
                        + "{\"0\":1,\"name\":\"No slug\"},{\"slug\":\"s\",\"name\":\"S\"}]}",
                "settings",
                "typography",
                "fontSizes");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"size\":\"1px\",\"name\":"
                        + "\"No slug\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":{\"theme\":[null,false]},\"de"
                        + "faultFontSizes\":false}}}",
                "custom");
        check(
                s1,
                1,
                "raw",
                "{\"default\":[{\"size\":\"1px\",\"name\":\"No slug\"}],\"theme\":[{\"name\":\"No slug\"}"
                        + ",{\"name\":\"No slug\"}]}",
                "settings",
                "typography",
                "fontSizes");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":{\"default\":[null,5,[1],{\"s"
                        + "lug\":\"s\",\"name\":7},{\"slug\":\"t\",\"name\":[\"x\"]},{\"slug\":\"u\",\"name\":null}"
                        + "]}}}}",
                "custom",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"s\"},{\"slug\":"
                        + "\"t\"},{\"slug\":\"u\"}],\"defaultFontSizes\":false}}}",
                "theme");
        check(
                s2,
                1,
                "raw",
                "[{\"slug\":\"s\",\"name\":7},{\"slug\":\"t\",\"name\":[\"x\"]},{\"slug\":\"u\"}]",
                "settings",
                "typography",
                "fontSizes",
                "theme");
        ArrayNode s3 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":{\"default\":\"0\"}}}}",
                "custom",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"s\"}],\"defaultF"
                        + "ontSizes\":false}}}",
                "theme");
        check(
                s3,
                1,
                "raw",
                "{\"typography\":{\"fontSizes\":{\"default\":\"0\",\"theme\":[{\"slug\":\"s\"}]},\"defaul"
                        + "tFontSizes\":false}}",
                "settings");
        ArrayNode s4 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":{\"default\":\"abc\"}}}}",
                "custom",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"s\"}],\"defaultF"
                        + "ontSizes\":false}}}",
                "theme");
        check(
                s4,
                1,
                "raw",
                "{\"typography\":{\"fontSizes\":{\"default\":\"abc\",\"theme\":[{\"slug\":\"s\"}]},\"defa"
                        + "ultFontSizes\":false}}",
                "settings");
        ArrayNode s5 = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"u\",\"name\":nul"
                        + "l},{\"slug\":\"u\",\"name\":\"Later\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[{\"slug\":\"u\"}],\"defaultF"
                        + "ontSizes\":false}}}",
                "theme");
        check(s5, 1, "raw", "[{\"slug\":\"u\"}]", "settings", "typography", "fontSizes", "theme");
    }

    /** Keys keep the order they were first seen in, across origins. */
    @Test
    void ha27FirstSeenKeyOrderAcrossOrigins() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"blocks\":{\"core/button\":{\"color\":{\"text\":true}},\"c"
                        + "ore/group\":{\"color\":{\"text\":true}}}},\"styles\":{\"blocks\":{\"core/button\":{\"col"
                        + "or\":{\"text\":\"a\"}}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"blocks\":{\"core/paragraph\":{\"color\":{\"text\":true}},"
                        + "\"core/button\":{\"color\":{\"text\":false}}}},\"styles\":{\"blocks\":{\"core/group\":{"
                        + "\"color\":{\"text\":\"b\"}},\"core/button\":{\"color\":{\"text\":\"c\"}}}}}",
                "blocks",
                "{\"version\":3,\"styles\":{\"blocks\":{\"core/image\":{\"color\":{\"text\":\"d\"}}}}}",
                "theme");
        check(
                s0,
                1,
                "raw",
                "{\"version\":3,\"settings\":{\"blocks\":{\"core/button\":{\"color\":{\"text\":false}},\""
                        + "core/group\":{\"color\":{\"text\":true}},\"core/paragraph\":{\"color\":{\"text\":true}}}"
                        + "},\"styles\":{\"blocks\":{\"core/button\":{\"color\":{\"text\":\"c\"}},\"core/group\":{"
                        + "\"color\":{\"text\":\"b\"}}}}}");
        check(
                s0,
                2,
                "raw",
                "{\"version\":3,\"settings\":{\"blocks\":{\"core/button\":{\"color\":{\"text\":false}},\""
                        + "core/group\":{\"color\":{\"text\":true}},\"core/paragraph\":{\"color\":{\"text\":true}}}"
                        + "},\"styles\":{\"blocks\":{\"core/button\":{\"color\":{\"text\":\"c\"}},\"core/group\":{"
                        + "\"color\":{\"text\":\"b\"}},\"core/image\":{\"color\":{\"text\":\"d\"}}}}}");
    }

    /** {@code get_data} flattens theme then custom presets by slug and sorts every object by key. */
    @Test
    void ha28GetDataFlattensAndSorts() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"black\",\"color\":\"#00"
                        + "0\",\"name\":\"Black\"}]},\"spacing\":{\"units\":[\"px\",\"em\",\"rem\"]},\"typography\""
                        + ":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"13px\",\"name\":\"Small\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#a\",\""
                        + "name\":\"A\"},{\"slug\":\"b\",\"color\":\"#b\",\"name\":\"B\"}]},\"spacing\":{\"units\":"
                        + "[\"px\",\"vh\"]},\"typography\":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"1px\"},{"
                        + "\"slug\":\"x\",\"size\":\"2px\"}]}},\"styles\":{\"color\":{\"text\":\"r\"},\"background"
                        + "\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5}}},\"customTemplates\":[{\"name\":\""
                        + "a\",\"title\":\"A\",\"postTypes\":[\"page\",\"post\"]},{\"name\":\"b\"}]}",
                "theme",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"c\",\"color\":\"#c\",\""
                        + "name\":\"C\"}]},\"spacing\":{\"units\":[\"em\"]}},\"styles\":{\"color\":{\"background\":"
                        + "\"g\"},\"background\":{\"backgroundImage\":{\"url\":\"b.png\"}}},\"customTemplates\":[{"
                        + "\"name\":\"z\",\"postTypes\":[\"x\"]}]}",
                "theme");
        check(
                s0,
                2,
                "data",
                "{\"customTemplates\":[{\"name\":\"z\",\"postTypes\":[\"x\",\"post\"],\"title\":\"A\"},{"
                        + "\"name\":\"b\"}],\"settings\":{\"color\":{\"palette\":[{\"color\":\"#c\",\"name\":\"C\","
                        + "\"slug\":\"c\"}]},\"spacing\":{\"units\":[\"em\"]},\"typography\":{\"fontSizes\":[{\"nam"
                        + "e\":\"Small\",\"size\":\"1px\",\"slug\":\"small\"},{\"size\":\"2px\",\"slug\":\"x\"}]}},"
                        + "\"styles\":{\"background\":{\"backgroundImage\":{\"url\":\"b.png\"}},\"color\":{\"backgr"
                        + "ound\":\"g\",\"text\":\"r\"}},\"version\":3}");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#a\"},{"
                        + "\"slug\":\"5\",\"color\":\"#5\"},{\"slug\":\"b\",\"color\":\"#b\",\"0\":\"zero\",\"7\":"
                        + "\"seven\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#ta\"},"
                        + "{\"slug\":\"05\",\"color\":\"#t5\"},{\"slug\":\"b\",\"name\":\"B\",\"color\":\"#tb\"}],"
                        + "\"defaultPalette\":false},\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"slu"
                        + "g\":\"q\",\"color\":\"#q\"}]}}}}}",
                "theme",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"b\",\"color\":\"#cb\"},"
                        + "{\"slug\":\"c\",\"color\":\"#cc\"},{\"slug\":5,\"color\":\"#c5\"}],\"gradients\":{\"them"
                        + "e\":[{\"slug\":\"g\"}],\"default\":[{\"slug\":\"d\"}]}},\"custom\":{\"b\":1,\"a\":2,\"10"
                        + "\":3,\"9\":4,\"1.5\":5,\"x9\":6,\"B\":7,\"_\":8,\"\":9}}}",
                "custom");
        check(
                s1,
                2,
                "data",
                "{\"settings\":{\"blocks\":{\"core/paragraph\":{\"color\":{\"palette\":[{\"color\":\"#q\""
                        + ",\"slug\":\"q\"}]}}},\"color\":{\"defaultPalette\":false,\"gradients\":[{\"slug\":\"g\"}"
                        + "],\"palette\":[{\"color\":\"#ta\",\"slug\":\"a\"},{\"color\":\"#t5\",\"slug\":\"05\"},{"
                        + "\"color\":\"#cb\",\"slug\":\"b\"},{\"color\":\"#cc\",\"slug\":\"c\"},{\"color\":\"#c5\","
                        + "\"slug\":\"5\"}]},\"custom\":{\"\":9,\"1.5\":5,\"9\":4,\"10\":3,\"B\":7,\"_\":8,\"a\":2,"
                        + "\"b\":1,\"x9\":6}},\"version\":3}");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":\"str\",\"custom\":5},\"g"
                        + "radients\":5,\"duotone\":{\"x\":1}}}}",
                "custom");
        check(
                s2,
                0,
                "data",
                "{\"settings\":{\"color\":{\"duotone\":[],\"gradients\":[],\"palette\":[]}},\"version\":3" + "}");
        ArrayNode s3 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":null,\"gradients\":{\"default\":[{\""
                        + "slug\":\"d\"}]},\"duotone\":\"abc\"},\"typography\":{\"fontSizes\":{\"custom\":[{\"slug"
                        + "\":\"c\"}],\"theme\":[{\"slug\":\"t\"}]}}}}",
                "custom");
        check(
                s3,
                0,
                "data",
                "{\"settings\":{\"color\":{\"duotone\":[],\"gradients\":[],\"palette\":null},\"typography"
                        + "\":{\"fontSizes\":[{\"slug\":\"t\"},{\"slug\":\"c\"}]}},\"version\":3}");
        ArrayNode s4 = chain(
                "{\"version\":3,\"settings\":{\"blocks\":[{\"color\":{\"palette\":[{\"slug\":\"a\"}]}}]}}", "theme");
        check(
                s4,
                0,
                "data",
                "{\"settings\":{\"blocks\":[{\"color\":{\"palette\":[{\"slug\":\"a\"}]}}]},\"version\":3}");
    }

    /** Slugs become array keys (booleans, floats, numeric texts), integer keys are renumbered after the slug. */
    @Test
    void ha28GetDataReadsPresetItemsAsArrayKeys() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":[null,{\"color\":\"#1\"}]" + "}}}}",
                "custom");
        check(s0, 0, "data", "[{\"color\":\"#1\",\"slug\":\"\"}]", "settings", "color", "palette");
        ArrayNode s1 = chain("{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":[[1,2]]}}}}", "custom");
        check(s1, 0, "data", "[{\"0\":1,\"1\":2,\"slug\":\"\"}]", "settings", "color", "palette");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":[{\"slug\":true,\"c\":1},"
                        + "{\"slug\":false,\"c\":2}]}}}}",
                "custom");
        check(s2, 0, "data", "[{\"c\":1,\"slug\":\"1\"},{\"c\":2,\"slug\":\"0\"}]", "settings", "color", "palette");
        ArrayNode s3 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":[{\"slug\":1.5,\"c\":1},{"
                        + "\"slug\":-2.7,\"c\":2},{\"slug\":1e+30,\"c\":3}]}}}}",
                "custom");
        check(
                s3,
                0,
                "data",
                "[{\"c\":1,\"slug\":\"1\"},{\"c\":2,\"slug\":\"-2\"},{\"c\":3,\"slug\":\"5076964154930102" + "272\"}]",
                "settings",
                "color",
                "palette");
        ArrayNode s4 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":[{\"slug\":\"a\",\"5\":\""
                        + "five\",\"x\":1,\"3\":\"three\"}]}}}}",
                "custom");
        check(
                s4,
                0,
                "data",
                "[{\"0\":\"five\",\"1\":\"three\",\"slug\":\"a\",\"x\":1}]",
                "settings",
                "color",
                "palette");
        ArrayNode s5 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":[{\"slug\":\"a\",\"c\":1}"
                        + ",{\"slug\":\"b\"},{\"slug\":\"a\",\"c\":2}]}}}}",
                "custom");
        check(s5, 0, "data", "[{\"c\":2,\"slug\":\"a\"},{\"slug\":\"b\"}]", "settings", "color", "palette");
        ArrayNode s6 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":[{\"slug\":\"05\"},{\"slu"
                        + "g\":\"5\"},{\"slug\":\" 5\"},{\"slug\":\"-0\"},{\"slug\":\"-5\"},{\"slug\":\"92233720368"
                        + "54775808\"}]}}}}",
                "custom");
        check(
                s6,
                0,
                "data",
                "[{\"slug\":\"05\"},{\"slug\":\"5\"},{\"slug\":\" 5\"},{\"slug\":\"-0\"},{\"slug\":\"-5\""
                        + "},{\"slug\":\"9223372036854775808\"}]",
                "settings",
                "color",
                "palette");
    }

    /**
     * A node where every appearance tool is set (the text unset prop counts as unset) says appearanceTools instead of
     * the true ones.
     */
    @Test
    void ha28AppearanceToolsWhenEverySettingIsSet() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"appearanceTools\":true,\"color\":{\"text\":true},\"blocks"
                        + "\":{\"core/paragraph\":{\"appearanceTools\":true}}}}",
                "theme");
        check(
                s0,
                0,
                "data",
                "{\"appearanceTools\":true,\"blocks\":{\"core/paragraph\":{\"appearanceTools\":true}},\"c"
                        + "olor\":{\"text\":true}}",
                "settings");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"appearanceTools\":true,\"border\":{\"color\":false},\"blo"
                        + "cks\":{\"core/paragraph\":{\"appearanceTools\":true,\"spacing\":{\"blockGap\":null}}}}}",
                "theme");
        check(
                s1,
                0,
                "data",
                "{\"appearanceTools\":true,\"blocks\":{\"core/paragraph\":{\"appearanceTools\":true,\"spa"
                        + "cing\":{\"blockGap\":null}}},\"border\":{\"color\":false}}",
                "settings");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"appearanceTools\":true,\"border\":{\"color\":\"yes\"}}}", "theme");
        check(s2, 0, "data", "{\"appearanceTools\":true,\"border\":{\"color\":\"yes\"}}", "settings");
        ArrayNode s3 = chain(
                "{\"version\":3,\"settings\":{\"background\":{\"backgroundImage\":true,\"backgroundSize\""
                        + ":true,\"gradient\":true},\"border\":{\"color\":\"unset prop\",\"radius\":true,\"style\":"
                        + "true,\"width\":true},\"color\":{\"link\":true,\"heading\":true,\"button\":true,\"caption"
                        + "\":true},\"dimensions\":{\"aspectRatio\":true,\"height\":true,\"minHeight\":true,\"minWi"
                        + "dth\":true,\"width\":true},\"position\":{\"sticky\":true},\"spacing\":{\"blockGap\":true"
                        + ",\"margin\":true,\"padding\":true},\"typography\":{\"lineHeight\":true,\"textColumns\":t"
                        + "rue}}}",
                "theme");
        check(
                s3,
                0,
                "data",
                "{\"background\":{\"backgroundImage\":true,\"backgroundSize\":true,\"gradient\":true},\"b"
                        + "order\":{\"color\":\"unset prop\",\"radius\":true,\"style\":true,\"width\":true},\"color"
                        + "\":{\"button\":true,\"caption\":true,\"heading\":true,\"link\":true},\"dimensions\":{\"a"
                        + "spectRatio\":true,\"height\":true,\"minHeight\":true,\"minWidth\":true,\"width\":true},"
                        + "\"position\":{\"sticky\":true},\"spacing\":{\"blockGap\":true,\"margin\":true,\"padding"
                        + "\":true},\"typography\":{\"lineHeight\":true,\"textColumns\":true}}",
                "settings");
        ArrayNode s4 = chain(
                "{\"version\":3,\"settings\":{\"background\":{\"backgroundImage\":true,\"backgroundSize\""
                        + ":true,\"gradient\":true},\"border\":{\"color\":true,\"radius\":true,\"style\":true,\"wid"
                        + "th\":true},\"color\":{\"link\":true,\"heading\":true,\"button\":true,\"caption\":true},"
                        + "\"dimensions\":{\"aspectRatio\":true,\"height\":true,\"minHeight\":true,\"minWidth\":tru"
                        + "e,\"width\":true},\"position\":{\"sticky\":1},\"spacing\":{\"blockGap\":true,\"margin\":"
                        + "true,\"padding\":true},\"typography\":{\"lineHeight\":true,\"textColumns\":true}}}",
                "theme");
        check(s4, 0, "data", "{\"appearanceTools\":true,\"position\":{\"sticky\":1}}", "settings");
        ArrayNode s5 = chain(
                "{\"version\":3,\"settings\":{\"background\":{\"backgroundImage\":true,\"backgroundSize\""
                        + ":true,\"gradient\":true},\"border\":{\"color\":true,\"radius\":true,\"style\":true,\"wid"
                        + "th\":true},\"color\":{\"link\":true,\"heading\":true,\"button\":true,\"caption\":true},"
                        + "\"dimensions\":{\"aspectRatio\":true,\"height\":true,\"minHeight\":true,\"minWidth\":tru"
                        + "e,\"width\":true},\"position\":{\"sticky\":true},\"spacing\":{\"blockGap\":true,\"margin"
                        + "\":true,\"padding\":true},\"typography\":{\"lineHeight\":true}}}",
                "theme");
        check(
                s5,
                0,
                "data",
                "{\"background\":{\"backgroundImage\":true,\"backgroundSize\":true,\"gradient\":true},\"b"
                        + "order\":{\"color\":true,\"radius\":true,\"style\":true,\"width\":true},\"color\":{\"butt"
                        + "on\":true,\"caption\":true,\"heading\":true,\"link\":true},\"dimensions\":{\"aspectRatio"
                        + "\":true,\"height\":true,\"minHeight\":true,\"minWidth\":true,\"width\":true},\"position"
                        + "\":{\"sticky\":true},\"spacing\":{\"blockGap\":true,\"margin\":true,\"padding\":true},\""
                        + "typography\":{\"lineHeight\":true}}",
                "settings");
        ArrayNode s6 = chain(
                "{\"version\":3,\"settings\":{\"blocks\":{\"core/paragraph\":{\"background\":{\"backgroun"
                        + "dImage\":true,\"backgroundSize\":true,\"gradient\":true},\"border\":{\"color\":true,\"ra"
                        + "dius\":true,\"style\":true,\"width\":true},\"color\":{\"link\":true,\"heading\":true,\"b"
                        + "utton\":true,\"caption\":true},\"dimensions\":{\"aspectRatio\":true,\"height\":true,\"mi"
                        + "nHeight\":true,\"minWidth\":true,\"width\":true},\"position\":{\"sticky\":true},\"spacin"
                        + "g\":{\"blockGap\":true,\"margin\":true,\"padding\":true},\"typography\":{\"lineHeight\":"
                        + "true,\"textColumns\":true}},\"core/group\":{\"appearanceTools\":true}}}}",
                "theme");
        check(
                s6,
                0,
                "data",
                "{\"blocks\":{\"core/group\":{\"appearanceTools\":true},\"core/paragraph\":{\"appearanceT"
                        + "ools\":true}}}",
                "settings");
        ArrayNode s7 = chain(
                "{\"version\":3,\"settings\":{\"appearanceTools\":true}}",
                "default",
                "{\"version\":3,\"settings\":{\"border\":{\"color\":false}}}",
                "theme");
        check(s7, 1, "data", "{\"appearanceTools\":true,\"border\":{\"color\":false}}", "settings");
    }

    /** Keys sort as PHP 8 sorts array keys: integers, numeric texts by value, other texts by their bytes. */
    @Test
    void ha28KeysSortAsPhpSortsThem() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"custom\":{\" 1\":\"a\",\"1 \":\"b\",\"1e1\":\"c\",\"10\":"
                        + "\"d\",\"INF\":\"f\",\"-0\":\"g\",\"99999999999999999999\":\"h\",\"9223372036854775808\":"
                        + "\"i\",\"9223372036854775807\":\"j\",\"1.0\":\"k\",\"01\":\"l\",\".5\":\"m\",\"5.\":\"n\""
                        + ",\"\\u00e9\":\"o\",\"z\":\"p\",\"Z\":\"q\",\"\\ud83d\\ude00\":\"r\",\"\\uffff\":\"s\"}}}",
                "theme");
        check(
                s0,
                0,
                "data",
                "{\"-0\":\"g\",\".5\":\"m\",\" 1\":\"a\",\"1 \":\"b\",\"1.0\":\"k\",\"01\":\"l\",\"5.\":"
                        + "\"n\",\"1e1\":\"c\",\"10\":\"d\",\"9223372036854775808\":\"i\",\"9223372036854775807\":"
                        + "\"j\",\"99999999999999999999\":\"h\",\"INF\":\"f\",\"Z\":\"q\",\"z\":\"p\",\"\\u00e9\":"
                        + "\"o\",\"\\uffff\":\"s\",\"\\ud83d\\ude00\":\"r\"}",
                "settings",
                "custom");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"custom\":{\"1e1\":\"c\",\"10\":\"d\",\"10.0\":\"e\",\" 10"
                        + "\":\"f\",\"010\":\"g\"}}}",
                "theme");
        check(
                s1,
                0,
                "data",
                "{\"1e1\":\"c\",\"10\":\"d\",\"10.0\":\"e\",\" 10\":\"f\",\"010\":\"g\"}",
                "settings",
                "custom");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"custom\":{\"b\":0,\"a\":1,\"3\":2,\"c\":3,\"1\":4,\"x2\":"
                        + "5,\"2\":6,\"y\":7,\"10\":8,\"9a\":9,\"z\":10,\"-1\":11,\"0\":12,\"A\":13,\"_\":14,\"q\":"
                        + "15,\"r\":16,\"s\":17,\"t\":18,\"u\":19}}}",
                "theme");
        check(
                s2,
                0,
                "data",
                "{\"-1\":11,\"0\":12,\"1\":4,\"2\":6,\"3\":2,\"10\":8,\"9a\":9,\"A\":13,\"_\":14,\"a\":1,"
                        + "\"b\":0,\"c\":3,\"q\":15,\"r\":16,\"s\":17,\"t\":18,\"u\":19,\"x2\":5,\"y\":7,\"z\":10}",
                "settings",
                "custom");
        ArrayNode s3 = chain("{\"version\":3,\"settings\":{\"custom\":{\"1z\":1,\"9.5\":2,\"10\":3}}}", "theme");
        check(s3, 0, "data", "{\"1z\":1,\"9.5\":2,\"10\":3}", "settings", "custom");
        ArrayNode s4 = chain(
                "{\"version\":3,\"settings\":{\"custom\":{\"010\":\"a\",\"9\":\"b\",\" 10\":\"c\",\"8 \":"
                        + "\"d\",\"7\":\"e\"}}}",
                "theme");
        check(
                s4,
                0,
                "data",
                "{\"7\":\"e\",\"8 \":\"d\",\"9\":\"b\",\"010\":\"a\",\" 10\":\"c\"}",
                "settings",
                "custom");
        ArrayNode s5 = chain(
                "{\"version\":3,\"settings\":{\"custom\":{\"b\":1,\"10\":2,\"1e1\":3,\"10.0\":4,\"a\":5}}" + "}",
                "theme");
        check(s5, 0, "data", "{\"10\":2,\"1e1\":3,\"10.0\":4,\"a\":5,\"b\":1}", "settings", "custom");
        ArrayNode s6 = chain(
                "{\"version\":3,\"settings\":{\"custom\":{\"z\":0,\"y\":1,\"10\":2,\"x\":3,\"1e1\":4,\"w"
                        + "\":5,\"10.0\":6,\"v\":7,\"u\":8,\"t\":9,\" 10\":10,\"s\":11,\"r\":12,\"q\":13,\"010\":14"
                        + ",\"p\":15,\"o\":16,\"2\":17,\"n\":18,\"1\":19}}}",
                "theme");
        check(
                s6,
                0,
                "data",
                "{\"1\":19,\"2\":17,\"10\":2,\"1e1\":4,\"10.0\":6,\" 10\":10,\"010\":14,\"n\":18,\"o\":16"
                        + ",\"p\":15,\"q\":13,\"r\":12,\"s\":11,\"t\":9,\"u\":8,\"v\":7,\"w\":5,\"x\":3,\"y\":1,\"z"
                        + "\":0}",
                "settings",
                "custom");
    }

    /**
     * A theme scale gives the theme its own sizes beside the default ones; with the gate on, sizes with default slugs
     * go.
     */
    @Test
    void ha44ThemeScaleSizesStandBesideTheDefaultSizes() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"operator\":\"*\",\"increme"
                        + "nt\":1.6,\"steps\":7,\"mediumStep\":2,\"unit\":\"rem\"}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"defaultSpacingSizes\":false,\"spacingScale\""
                        + ":{\"operator\":\"*\",\"increment\":2,\"steps\":10,\"mediumStep\":1.5,\"unit\":\"px\"}}}}",
                "theme");
        check(
                s0,
                1,
                "raw",
                "{\"spacingScale\":{\"default\":{\"operator\":\"*\",\"increment\":1.6,\"steps\":7,\"mediu"
                        + "mStep\":2,\"unit\":\"rem\"},\"theme\":{\"operator\":\"*\",\"increment\":2,\"steps\":10,"
                        + "\"mediumStep\":1.5,\"unit\":\"px\"}},\"spacingSizes\":{\"default\":[{\"name\":\"2X-Small"
                        + "\",\"slug\":\"20\",\"size\":\"0.49rem\"},{\"name\":\"X-Small\",\"slug\":\"30\",\"size\":"
                        + "\"0.78rem\"},{\"name\":\"Small\",\"slug\":\"40\",\"size\":\"1.25rem\"},{\"name\":\"Mediu"
                        + "m\",\"slug\":\"50\",\"size\":\"2rem\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"3."
                        + "2rem\"},{\"name\":\"X-Large\",\"slug\":\"70\",\"size\":\"5.12rem\"},{\"name\":\"2X-Large"
                        + "\",\"slug\":\"80\",\"size\":\"8.19rem\"}],\"theme\":[{\"name\":\"3X-Small\",\"slug\":\"1"
                        + "0\",\"size\":\"0.09px\"},{\"name\":\"2X-Small\",\"slug\":\"20\",\"size\":\"0.19px\"},{\""
                        + "name\":\"X-Small\",\"slug\":\"30\",\"size\":\"0.38px\"},{\"name\":\"Small\",\"slug\":\"4"
                        + "0\",\"size\":\"0.75px\"},{\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"1.5px\"},{\"nam"
                        + "e\":\"Large\",\"slug\":\"60\",\"size\":\"3px\"},{\"name\":\"X-Large\",\"slug\":\"70\",\""
                        + "size\":\"6px\"},{\"name\":\"2X-Large\",\"slug\":\"80\",\"size\":\"12px\"},{\"name\":\"3X"
                        + "-Large\",\"slug\":\"90\",\"size\":\"24px\"},{\"name\":\"4X-Large\",\"slug\":\"100\",\"si"
                        + "ze\":\"48px\"}]},\"defaultSpacingSizes\":false}",
                "settings",
                "spacing");
        ArrayNode s1 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"operator\":\"+\",\"increme"
                        + "nt\":1,\"steps\":5,\"mediumStep\":3,\"unit\":\"px\"}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"steps\":7},\"defaultSpacin"
                        + "gSizes\":false,\"spacingSizes\":[{\"slug\":\"big\",\"size\":\"9px\"},{\"slug\":\"05\",\""
                        + "size\":\"1px\"}]}}}",
                "theme");
        check(
                s1,
                1,
                "raw",
                "{\"default\":[{\"name\":\"X-Small\",\"slug\":\"30\",\"size\":\"1px\"},{\"name\":\"Small"
                        + "\",\"slug\":\"40\",\"size\":\"2px\"},{\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"3px"
                        + "\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"4px\"},{\"name\":\"X-Large\",\"slug\""
                        + ":\"70\",\"size\":\"5px\"}],\"theme\":[{\"slug\":\"big\",\"size\":\"9px\"},{\"slug\":\"05"
                        + "\",\"size\":\"1px\"},{\"name\":\"X-Small\",\"slug\":\"30\",\"size\":\"1px\"},{\"name\":"
                        + "\"Small\",\"slug\":\"40\",\"size\":\"2px\"},{\"name\":\"Medium\",\"slug\":\"50\",\"size"
                        + "\":\"3px\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"4px\"},{\"name\":\"X-Large\","
                        + "\"slug\":\"70\",\"size\":\"5px\"},{\"name\":\"2X-Large\",\"slug\":\"80\",\"size\":\"6px"
                        + "\"},{\"name\":\"3X-Large\",\"slug\":\"90\",\"size\":\"7px\"}]}",
                "settings",
                "spacing",
                "spacingSizes");
        ArrayNode s2 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"operator\":\"+\",\"increme"
                        + "nt\":1,\"steps\":5,\"mediumStep\":3,\"unit\":\"px\"}}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"steps\":7},\"defaultSpacin"
                        + "gSizes\":true,\"spacingSizes\":[{\"slug\":\"big\",\"size\":\"9px\"},{\"slug\":\"05\",\"s"
                        + "ize\":\"1px\"}]}}}",
                "theme");
        check(
                s2,
                1,
                "raw",
                "{\"default\":[{\"name\":\"X-Small\",\"slug\":\"30\",\"size\":\"1px\"},{\"name\":\"Small"
                        + "\",\"slug\":\"40\",\"size\":\"2px\"},{\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"3px"
                        + "\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"4px\"},{\"name\":\"X-Large\",\"slug\""
                        + ":\"70\",\"size\":\"5px\"}],\"theme\":[{\"slug\":\"big\",\"size\":\"9px\"},{\"slug\":\"05"
                        + "\",\"size\":\"1px\"},{\"name\":\"2X-Large\",\"slug\":\"80\",\"size\":\"6px\"},{\"name\":"
                        + "\"3X-Large\",\"slug\":\"90\",\"size\":\"7px\"}]}",
                "settings",
                "spacing",
                "spacingSizes");
        ArrayNode s3 = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"operator\":\"+\",\"increme"
                        + "nt\":1,\"steps\":3,\"mediumStep\":3,\"unit\":\"px\"},\"defaultSpacingSizes\":true}}}",
                "default",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"steps\":5}}}}",
                "custom");
        check(
                s3,
                1,
                "raw",
                "{\"default\":[{\"name\":\"Small\",\"slug\":\"40\",\"size\":\"2px\"},{\"name\":\"Medium\""
                        + ",\"slug\":\"50\",\"size\":\"3px\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"4px\"}"
                        + "],\"custom\":[{\"name\":\"X-Small\",\"slug\":\"30\",\"size\":\"1px\"},{\"name\":\"Small"
                        + "\",\"slug\":\"40\",\"size\":\"2px\"},{\"name\":\"Medium\",\"slug\":\"50\",\"size\":\"3px"
                        + "\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"4px\"},{\"name\":\"X-Large\",\"slug\""
                        + ":\"70\",\"size\":\"5px\"}]}",
                "settings",
                "spacing",
                "spacingSizes");
    }

    /** {@code get_settings} is the merged settings, or an empty array. */
    @Test
    void settingsAreTheMergedSettings() {
        ArrayNode s0 = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"black\",\"color\":\"#00"
                        + "0\",\"name\":\"Black\"}]},\"spacing\":{\"units\":[\"px\",\"em\",\"rem\"]},\"typography\""
                        + ":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"13px\",\"name\":\"Small\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":\"#a\",\""
                        + "name\":\"A\"},{\"slug\":\"b\",\"color\":\"#b\",\"name\":\"B\"}]},\"spacing\":{\"units\":"
                        + "[\"px\",\"vh\"]},\"typography\":{\"fontSizes\":[{\"slug\":\"small\",\"size\":\"1px\"},{"
                        + "\"slug\":\"x\",\"size\":\"2px\"}]}},\"styles\":{\"color\":{\"text\":\"r\"},\"background"
                        + "\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5}}},\"customTemplates\":[{\"name\":\""
                        + "a\",\"title\":\"A\",\"postTypes\":[\"page\",\"post\"]},{\"name\":\"b\"}]}",
                "theme",
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":[{\"slug\":\"c\",\"color\":\"#c\",\""
                        + "name\":\"C\"}]},\"spacing\":{\"units\":[\"em\"]}},\"styles\":{\"color\":{\"background\":"
                        + "\"g\"},\"background\":{\"backgroundImage\":{\"url\":\"b.png\"}}},\"customTemplates\":[{"
                        + "\"name\":\"z\",\"postTypes\":[\"x\"]}]}",
                "theme");
        check(
                s0,
                2,
                "settings",
                "{\"color\":{\"palette\":{\"default\":[{\"slug\":\"black\",\"color\":\"#000\",\"name\":\""
                        + "Black\"}],\"theme\":[{\"slug\":\"c\",\"color\":\"#c\",\"name\":\"C\"}]}},\"spacing\":{\""
                        + "units\":[\"em\"]},\"typography\":{\"fontSizes\":{\"default\":[{\"slug\":\"small\",\"size"
                        + "\":\"13px\",\"name\":\"Small\"}],\"theme\":[{\"slug\":\"small\",\"size\":\"1px\",\"name"
                        + "\":\"Small\"},{\"slug\":\"x\",\"size\":\"2px\"}]}}}");
        ArrayNode s1 = chain("{\"version\":3,\"styles\":{\"color\":{\"text\":\"x\"}}}", "theme");
        check(s1, 0, "settings", "[]");
        ArrayNode s2 = chain("{\"version\":3}", "theme");
        check(s2, 0, "settings", "[]");
    }

    /**
     * Shapes WordPress stops on (a text or number preset, a text default preset, an array slug, a null preset left last
     * for its slug, a null spacing scale) are read as absent, and nothing throws.
     */
    @Test
    void shapesWordPressStopsOnAreReadAsAbsent() {
        ArrayNode named = chain(
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[\"str\",{\"slug\":\"s\",\"name\":\"S\"},"
                        + "{\"size\":\"1px\",\"name\":\"No slug\"}]}}}",
                "default",
                "{\"version\":3,\"settings\":{\"typography\":{\"fontSizes\":[\"str\",5,true,{\"slug\":\"s\"},"
                        + "{\"size\":\"2px\"}],\"defaultFontSizes\":false}}}",
                "theme");
        check(
                named,
                1,
                "raw",
                "[\"str\",5,true,{\"slug\":\"s\",\"name\":\"S\"},{\"size\":\"2px\",\"name\":\"No slug\"}]",
                "settings",
                "typography",
                "fontSizes",
                "theme");
        ArrayNode flattened = chain(
                "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"theme\":[\"str\",5,true,1.5,{\"slug\":[1]},"
                        + "{\"slug\":\"a\",\"c\":1},{\"slug\":\"b\"},null]}}}}",
                "custom");
        check(flattened, 0, "data", "[{\"c\":1,\"slug\":\"a\"},{\"slug\":\"b\"}]", "settings", "color", "palette");
        ArrayNode scale = chain(
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"theme\":null}}}}",
                "theme",
                "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"theme\":{\"operator\":\"+\","
                        + "\"increment\":1,\"steps\":3,\"mediumStep\":3,\"unit\":\"px\"}}}}}",
                "theme");
        check(scale, 0, "raw", "{\"version\":3,\"settings\":{\"spacing\":{\"spacingScale\":{\"theme\":null}}}}");
        check(
                scale,
                1,
                "raw",
                "[{\"name\":\"Small\",\"slug\":\"40\",\"size\":\"2px\"},{\"name\":\"Medium\",\"slug\":\"50\","
                        + "\"size\":\"3px\"},{\"name\":\"Large\",\"slug\":\"60\",\"size\":\"4px\"}]",
                "settings",
                "spacing",
                "spacingSizes",
                "theme");
    }
}
