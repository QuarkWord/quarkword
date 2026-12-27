package org.quarkword.theme.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.quarkword.theme.runtime.Bounded.bounded;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.theme.ThemeJsonLists;
import org.quarkword.theme.ThemeJsonLists.CustomTemplateEntry;
import org.quarkword.theme.ThemeJsonLists.TemplatePartEntry;

/**
 * The merged {@code theme.json} lists, each expected value as WordPress gives it for the same files. Titles and areas
 * that are not texts in the file are written in PHP's string form ({@code 9} as {@code "9"}, a list as
 * {@code "Array"}).
 */
class ThemeJsonListsTest {

    /** The qwhybrid test theme's theme.json. */
    private static final String HYBRID = "{\"version\":3,\"templateParts\":[{\"name\":\"header\",\"area\":\"header\","
            + "\"title\":\"Hybrid Header\"},{\"name\":\"noarea\",\"title\":\"No Area\"},{\"name\":\"side\",\"area\":"
            + "\"sidebar\",\"title\":\"Side\"},{\"name\":\"bogus\",\"area\":\"bogus-area\",\"title\":\"Bogus\"},"
            + "{\"name\":\"overlay\",\"area\":\"navigation-overlay\",\"title\":\"Overlay\"}],\n\"customTemplates\":"
            + "[{\"name\":\"tpl-posts\",\"title\":\"For Posts\",\"postTypes\":[\"post\"]},{\"name\":\"tpl-default\","
            + "\"title\":\"Default Types\"},{\"name\":\"single\",\"title\":\"Renamed Single\",\"postTypes\":"
            + "[\"page\"]}]}\n";

    /** A parent with two parts, two custom templates, two patterns and layout settings. */
    private static final String PARENT = "{\"version\":3,\"templateParts\":[{\"name\":\"pa\",\"area\":\"header\","
            + "\"title\":\"PA\"},{\"name\":\"pb\",\"area\":\"footer\",\"title\":\"PB\"}],\"customTemplates\":"
            + "[{\"name\":\"ca\",\"title\":\"CA\",\"postTypes\":[\"post\",\"book\"]},{\"name\":\"cb\",\"title\":"
            + "\"CB\"}],\"patterns\":[\"p-one\",\"p-two\"],\"settings\":{\"layout\":{\"contentSize\":\"600px\"}}}";

    private static final Map.Entry<String, TemplatePartEntry> PA = part("pa", "PA", "header");
    private static final Map.Entry<String, TemplatePartEntry> PB = part("pb", "PB", "footer");
    private static final Map.Entry<String, CustomTemplateEntry> CA = custom("ca", "CA", "post", "book");
    private static final Map.Entry<String, CustomTemplateEntry> CB = custom("cb", "CB", "page");

    private static final Map.Entry<String, CustomTemplateEntry> TPL_POSTS = custom("tpl-posts", "For Posts", "post");
    private static final Map.Entry<String, CustomTemplateEntry> TPL_DEFAULT =
            custom("tpl-default", "Default Types", "page");
    private static final Map.Entry<String, CustomTemplateEntry> SINGLE = custom("single", "Renamed Single", "page");

    @Test
    void childListsMergeByIndex() {
        ThemeJsonLists kid = lists(
                "{\"version\":3,\"templateParts\":[{\"name\":\"header\",\"area\":\"footer\",\"title\":\"Kid Header\"},"
                        + "{\"name\":\"kidpart\",\"area\":\"header\"}]}",
                HYBRID);
        assertThat(kid.templateParts())
                .containsExactly(
                        part("header", "Kid Header", "footer"),
                        part("kidpart", "No Area", "header"),
                        part("side", "Side", "sidebar"),
                        part("bogus", "Bogus", "bogus-area"),
                        part("overlay", "Overlay", "navigation-overlay"));
        assertThat(kid.customTemplates()).containsExactly(TPL_POSTS, TPL_DEFAULT, SINGLE);

        // a child list longer than the parent's: each of the parent's elements under the child's names
        ThemeJsonLists six = lists(
                "{\"version\":3,\"templateParts\":[{\"name\":\"k0\"},{\"name\":\"k1\",\"area\":\"footer\"},"
                        + "{\"name\":\"k2\",\"title\":\"K2\"},{\"name\":\"k3\"},{\"name\":\"k4\",\"area\":"
                        + "\"uncategorized\"},{\"name\":\"k5\"}]}",
                HYBRID);
        assertThat(six.templateParts())
                .containsExactly(
                        part("k0", "Hybrid Header", "header"),
                        part("k1", "No Area", "footer"),
                        part("k2", "K2", "sidebar"),
                        part("k3", "Bogus", "bogus-area"),
                        part("k4", "Overlay", "uncategorized"),
                        part("k5", "", ""));

        // shorter: the parent's later elements stay
        ThemeJsonLists one = lists("{\"version\":3,\"templateParts\":[{\"name\":\"k0\"}]}", HYBRID);
        assertThat(one.templateParts())
                .containsExactly(
                        part("k0", "Hybrid Header", "header"),
                        part("noarea", "No Area", ""),
                        part("side", "Side", "sidebar"),
                        part("bogus", "Bogus", "bogus-area"),
                        part("overlay", "Overlay", "navigation-overlay"));

        // an object's numeric key meets the parent's element of that index
        assertThat(lists("{\"version\":3,\"templateParts\":{\"1\":{\"name\":\"k1\"},\"x\":{\"name\":\"kx\"}}}", PARENT)
                        .templateParts())
                .containsExactly(PA, part("k1", "PB", "footer"), part("kx", "", ""));
    }

    @Test
    void childCustomTemplatesTakeTheParentsKeys() {
        assertThat(lists("{\"version\":3,\"customTemplates\":[{\"name\":\"kidtpl\",\"title\":\"Kid Tpl\"}]}", HYBRID)
                        .customTemplates())
                .containsExactly(custom("kidtpl", "Kid Tpl", "post"), TPL_DEFAULT, SINGLE);
        // nested lists merge by index too
        assertThat(lists("{\"version\":3,\"customTemplates\":[{\"name\":\"kidtpl\",\"postTypes\":[\"book\"]}]}", HYBRID)
                        .customTemplates())
                .containsExactly(custom("kidtpl", "For Posts", "book"), TPL_DEFAULT, SINGLE);
        assertThat(lists("{\"version\":3,\"customTemplates\":[{\"name\":\"ca2\",\"postTypes\":[\"page\"]}]}", PARENT)
                        .customTemplates())
                .containsExactly(custom("ca2", "CA", "page", "book"), CB);
    }

    @Test
    void withoutAChildThemeJsonTheParentsApply() {
        ThemeJsonLists kid = ThemeJsonLists.of(Optional.empty(), Optional.of(HYBRID));
        assertThat(kid.present()).isTrue();
        assertThat(kid.templateParts())
                .containsExactly(
                        part("header", "Hybrid Header", "header"),
                        part("noarea", "No Area", ""),
                        part("side", "Side", "sidebar"),
                        part("bogus", "Bogus", "bogus-area"),
                        part("overlay", "Overlay", "navigation-overlay"));
        assertThat(kid.customTemplates()).containsExactly(TPL_POSTS, TPL_DEFAULT, SINGLE);
        assertThat(kid.patterns()).isEmpty();
        assertThat(kid.hasLayoutSettings()).isFalse();

        ThemeJsonLists pair = ThemeJsonLists.of(Optional.empty(), Optional.of(PARENT));
        assertThat(pair.templateParts()).containsExactly(PA, PB);
        assertThat(pair.customTemplates()).containsExactly(CA, CB);
        assertThat(pair.patterns()).containsExactly("p-one", "p-two");
        assertThat(pair.hasLayoutSettings()).isTrue();

        // a child theme.json without a version adds nothing
        ThemeJsonLists unversioned = lists(
                "{\"templateParts\":[{\"name\":\"kv\"}],\"patterns\":[\"kpat\"],\"settings\":{\"layout\":{}}}", PARENT);
        assertThat(unversioned.templateParts()).containsExactly(PA, PB);
        assertThat(unversioned.customTemplates()).containsExactly(CA, CB);
        assertThat(unversioned.patterns()).containsExactly("p-one", "p-two");
    }

    @Test
    void withoutAnyThemeJsonNothing() {
        ThemeJsonLists none = ThemeJsonLists.of(Optional.empty(), Optional.empty());
        assertThat(none).isSameAs(ThemeJsonLists.NONE);
        assertThat(none.present()).isFalse();
        assertThat(none.templateParts()).isEmpty();
        assertThat(none.customTemplates()).isEmpty();
        assertThat(none.patterns()).isEmpty();
        assertThat(none.hasLayoutSettings()).isFalse();

        ThemeJsonLists versionOnly = ThemeJsonLists.of(Optional.of("{\"version\":3}\n"), Optional.empty());
        assertThat(versionOnly.present()).isTrue();
        assertThat(versionOnly.templateParts()).isEmpty();
        assertThat(versionOnly.customTemplates()).isEmpty();
        assertThat(versionOnly.patterns()).isEmpty();
        assertThat(versionOnly.hasLayoutSettings()).isFalse();
    }

    @Test
    void customTemplatesDefaultToPages() {
        assertThat(ThemeJsonLists.of(Optional.of(HYBRID), Optional.empty())
                        .customTemplates()
                        .get("tpl-default")
                        .postTypes())
                .containsExactly("page");
        assertThat(alone("{\"version\":3,\"customTemplates\":[{\"name\":\"c3\"}]}")
                        .customTemplates())
                .containsExactly(custom("c3", "", "page"));
        // a child null takes the parent's value away
        ThemeJsonLists nulls = lists(
                "{\"version\":3,\"templateParts\":[{\"name\":\"pa\",\"title\":null,\"area\":null}],"
                        + "\"customTemplates\":[{\"name\":\"ca\",\"title\":null,\"postTypes\":null}]}",
                PARENT);
        assertThat(nulls.templateParts()).containsExactly(part("pa", "", ""), PB);
        assertThat(nulls.customTemplates()).containsExactly(custom("ca", "", "page"), CB);
        // an empty list stays empty, also over the parent's
        assertThat(alone("{\"version\":3,\"customTemplates\":[{\"name\":\"c2\",\"title\":\"C2\",\"postTypes\":[]}]}")
                        .customTemplates())
                .containsExactly(entry("c2", new CustomTemplateEntry("c2", "C2", List.of())));
        assertThat(lists(
                                "{\"version\":3,\"customTemplates\":[{\"name\":\"c2\",\"title\":\"C2\","
                                        + "\"postTypes\":[]}]}",
                                PARENT)
                        .customTemplates())
                .containsExactly(custom("c2", "C2", "post", "book"), CB);
    }

    @Test
    void hostileListsReadAsWordPress() {
        bounded("odd template part lists", 4_000, () -> {
            // not a list: an object's values are its entries; a text or null is no list
            assertThat(parts("{\"a\":{\"name\":\"objpart\",\"area\":\"header\",\"title\":\"Obj\"}}"))
                    .containsExactly(part("objpart", "Obj", "header"));
            assertThat(kidParts("{\"a\":{\"name\":\"objpart\",\"area\":\"header\",\"title\":\"Obj\"}}"))
                    .containsExactly(PA, PB, part("objpart", "Obj", "header"));
            assertThat(parts("\"header\"")).isEmpty();
            assertThat(kidParts("\"header\"")).isEmpty();
            assertThat(parts("null")).isEmpty();
            assertThat(kidParts("null")).isEmpty();
            assertThat(parts("[]")).isEmpty();
            assertThat(kidParts("[]")).containsExactly(PA, PB);
            assertThat(parts("{}")).isEmpty();
            assertThat(kidParts("{}")).containsExactly(PA, PB);
            // entries that are no object are skipped, and replace the parent's element at their index
            String scalars = "[\"header\",5,[{\"name\":\"nested\",\"area\":\"header\"}],true,null,"
                    + "{\"name\":\"ok\",\"area\":\"footer\",\"title\":\"Ok\"}]";
            assertThat(parts(scalars)).containsExactly(part("ok", "Ok", "footer"));
            assertThat(kidParts(scalars)).containsExactly(part("ok", "Ok", "footer"));
            assertThat(kidParts("[\"x\",{\"name\":\"kb\"}]")).containsExactly(part("kb", "PB", "footer"));
            // an entry without a name is skipped, but still merges with the parent's
            String noName = "[{\"area\":\"header\",\"title\":\"No Name\"},{\"name\":\"after\",\"title\":\"After\"}]";
            assertThat(parts(noName)).containsExactly(part("after", "After", ""));
            assertThat(kidParts(noName))
                    .containsExactly(part("pa", "No Name", "header"), part("after", "After", "footer"));
            // a numeric name or area
            assertThat(parts("[{\"name\":5,\"area\":\"header\",\"title\":\"Five\"}]"))
                    .containsExactly(part("5", "Five", "header"));
            assertThat(kidParts("[{\"name\":5,\"area\":\"header\",\"title\":\"Five\"}]"))
                    .containsExactly(part("5", "Five", "header"), PB);
            assertThat(parts("[{\"name\":\"seven\",\"area\":7,\"title\":\"Seven\"}]"))
                    .containsExactly(part("seven", "Seven", "7"));
            // a name twice: its first place, its last entry whole
            assertThat(parts("[{\"name\":\"header\",\"area\":\"header\",\"title\":\"First\"},"
                            + "{\"name\":\"header\",\"area\":\"footer\",\"title\":\"Second\"}]"))
                    .containsExactly(part("header", "Second", "footer"));
            assertThat(parts("[{\"name\":\"a\",\"area\":\"header\",\"title\":\"A1\"},{\"name\":\"b\",\"title\":\"B\"},"
                            + "{\"name\":\"a\"}]"))
                    .containsExactly(part("a", "", ""), part("b", "B", ""));
            // odd names, titles and areas
            String odd = "[{\"name\":\"\"},{\"name\":true,\"title\":\"T\"},{\"name\":\"tnum\",\"title\":9},"
                    + "{\"name\":\"anull\",\"area\":null},{\"name\":\"tnull\",\"title\":null},{\"name\":\"alist\","
                    + "\"area\":[\"header\"]},{\"name\":\"tobj\",\"title\":{\"a\":1}},{\"name\":\"x/y\",\"area\":"
                    + "\"HEADER\"},{\"name\":\" sp \",\"area\":\" header\"}]";
            assertThat(parts(odd))
                    .containsExactly(
                            part("", "", ""),
                            part("1", "T", ""),
                            part("tnum", "9", ""),
                            part("anull", "", ""),
                            part("tnull", "", ""),
                            part("alist", "", "Array"),
                            part("tobj", "Array", ""),
                            part("x/y", "", "HEADER"),
                            part(" sp ", "", " header"));
            assertThat(kidParts(odd))
                    .containsExactly(
                            part("", "PA", "header"),
                            part("1", "T", "footer"),
                            part("tnum", "9", ""),
                            part("anull", "", ""),
                            part("tnull", "", ""),
                            part("alist", "", "Array"),
                            part("tobj", "Array", ""),
                            part("x/y", "", "HEADER"),
                            part(" sp ", "", " header"));
            assertThat(parts("[{\"name\":null,\"title\":\"N\"},{\"name\":false,\"title\":\"F\"},{\"name\":1.5,"
                            + "\"title\":\"D\"},{\"name\":\"7\",\"title\":\"S7\"},{\"name\":0,\"title\":\"Z\"},"
                            + "{\"name\":-3,\"title\":\"M\"}]"))
                    .containsExactly(part("0", "Z", ""), part("1", "D", ""), part("7", "S7", ""), part("-3", "M", ""));
            assertThat(parts("[{\"name\":-1.5,\"title\":\"A\"},{\"name\":1e30,\"title\":\"B\"},"
                            + "{\"name\":99999999999999999999,\"title\":\"C\"},{\"name\":1.0,\"title\":\"D\"},"
                            + "{\"name\":\"1.0\",\"title\":\"E\"},{\"name\":\"07\",\"title\":\"F\"},{\"name\":\" 7\","
                            + "\"title\":\"G\"},{\"name\":9223372036854775807,\"title\":\"H\"},{\"name\":-0.5,"
                            + "\"title\":\"I\"}]"))
                    .containsExactly(
                            part("-1", "A", ""),
                            part("5076964154930102272", "B", ""),
                            part("7766279631452241920", "C", ""),
                            part("1", "D", ""),
                            part("1.0", "E", ""),
                            part("07", "F", ""),
                            part(" 7", "G", ""),
                            part("9223372036854775807", "H", ""),
                            part("0", "I", ""));
            assertThat(parts("[{\"name\":\"p7\",\"area\":7},{\"name\":\"ptrue\",\"area\":true},{\"name\":\"pfalse\","
                            + "\"area\":false},{\"name\":\"plist\",\"area\":[\"header\"]},{\"name\":\"pupper\",\"area\":"
                            + "\"HEADER\"},{\"name\":\"pnum\",\"title\":9},{\"name\":\"pobj\",\"title\":{\"a\":1}},"
                            + "{\"name\":\"pfloat\",\"area\":1.5,\"title\":2.5},{\"name\":\"pzero\",\"area\":0,"
                            + "\"title\":0},{\"name\":\"f1\",\"title\":true,\"area\":\"header\"},{\"name\":\"f2\","
                            + "\"title\":false,\"area\":\"footer\"}]"))
                    .containsExactly(
                            part("p7", "", "7"),
                            part("ptrue", "", "1"),
                            part("pfalse", "", ""),
                            part("plist", "", "Array"),
                            part("pupper", "", "HEADER"),
                            part("pnum", "9", ""),
                            part("pobj", "Array", ""),
                            part("pfloat", "2.5", "1.5"),
                            part("pzero", "0", "0"),
                            part("f1", "1", "header"),
                            part("f2", "", "footer"));
            return null;
        });
        bounded("odd custom template lists", 4_000, () -> {
            assertThat(customs("{\"a\":{\"name\":\"objtpl\",\"title\":\"Obj\"}}"))
                    .containsExactly(custom("objtpl", "Obj", "page"));
            assertThat(kidCustoms("{\"a\":{\"name\":\"objtpl\",\"title\":\"Obj\"}}"))
                    .containsExactly(CA, CB, custom("objtpl", "Obj", "page"));
            assertThat(customs("\"single\"")).isEmpty();
            assertThat(kidCustoms("\"single\"")).isEmpty();
            assertThat(customs("null")).isEmpty();
            assertThat(kidCustoms("null")).isEmpty();
            assertThat(customs("[]")).isEmpty();
            assertThat(kidCustoms("[]")).containsExactly(CA, CB);
            String scalars = "[\"single\",5,[{\"name\":\"nested\"}],true,null,{\"name\":\"ok\",\"title\":\"Ok\"}]";
            assertThat(customs(scalars)).containsExactly(custom("ok", "Ok", "page"));
            assertThat(kidCustoms(scalars)).containsExactly(custom("ok", "Ok", "page"));
            assertThat(kidCustoms("[{\"name\":\"c3\"}]")).containsExactly(custom("c3", "CA", "post", "book"), CB);
            String noName = "[{\"title\":\"No Name\"},{\"name\":\"after\",\"title\":\"After\"}]";
            assertThat(customs(noName)).containsExactly(custom("after", "After", "page"));
            assertThat(kidCustoms(noName))
                    .containsExactly(custom("ca", "No Name", "post", "book"), custom("after", "After", "page"));
            assertThat(customs("[{\"name\":5,\"title\":\"Five\"}]")).containsExactly(custom("5", "Five", "page"));
            assertThat(kidCustoms("[{\"name\":5,\"title\":\"Five\"}]"))
                    .containsExactly(custom("5", "Five", "post", "book"), CB);
            assertThat(customs("[{\"name\":\"dup\",\"title\":\"First\",\"postTypes\":[\"post\"]},"
                            + "{\"name\":\"dup\",\"title\":\"Second\"}]"))
                    .containsExactly(custom("dup", "Second", "page"));
            assertThat(customs("[{\"name\":\"a\",\"title\":\"A1\",\"postTypes\":[\"post\"]},{\"name\":\"b\"},"
                            + "{\"name\":\"a\"}]"))
                    .containsExactly(custom("a", "", "page"), custom("b", "", "page"));
            assertThat(customs("[{\"name\":null,\"title\":\"N\"},{\"name\":false,\"title\":\"F\"},{\"name\":2.7,"
                            + "\"title\":\"D\"}]"))
                    .containsExactly(custom("0", "F", "page"), custom("2", "D", "page"));
            // only the texts of a postTypes list can match a post type: WordPress compares them exactly
            String odd = "[{\"name\":\"c4\",\"title\":\"C4\",\"postTypes\":[5,\"Post\",\"BOOK!\",null,[\"x\"],\"\","
                    + "{\"a\":\"b\"},\"post\"]},{\"name\":\"c6\",\"title\":\"C6\",\"postTypes\":{\"a\":\"post\"}},"
                    + "{\"name\":\"c9\",\"title\":\"C9\",\"postTypes\":[\" post \",\"page\"]},{\"name\":\"d1\","
                    + "\"title\":\"D1\",\"postTypes\":[true]},{\"name\":\"d2\",\"title\":\"D2\",\"postTypes\":[1]},"
                    + "{\"name\":\"d4\",\"title\":\"D4\",\"postTypes\":[null]},{\"name\":\"c5\",\"postTypes\":null},"
                    + "{\"name\":\"c7\",\"title\":9},{\"name\":\"c8\",\"title\":null}]";
            assertThat(customs(odd))
                    .containsExactly(
                            custom("c4", "C4", "Post", "BOOK!", "", "post"),
                            custom("c6", "C6", "post"),
                            custom("c9", "C9", " post ", "page"),
                            entry("d1", new CustomTemplateEntry("d1", "D1", List.of())),
                            entry("d2", new CustomTemplateEntry("d2", "D2", List.of())),
                            entry("d4", new CustomTemplateEntry("d4", "D4", List.of())),
                            custom("c5", "", "page"),
                            custom("c7", "9", "page"),
                            custom("c8", "", "page"));
            assertThat(customs("[{\"name\":\"e1\",\"title\":true},{\"name\":\"e2\",\"title\":false},{\"name\":\"e3\","
                            + "\"title\":[]},{\"name\":\"e4\",\"title\":[\"a\"]},{\"name\":\"e5\",\"title\":0},"
                            + "{\"name\":\"e6\",\"title\":\"0\"},{\"name\":\"e7\",\"title\":2.50}]"))
                    .containsExactly(
                            custom("e1", "1", "page"),
                            custom("e2", "", "page"),
                            custom("e3", "", "page"),
                            custom("e4", "Array", "page"),
                            custom("e5", "0", "page"),
                            custom("e6", "0", "page"),
                            custom("e7", "2.5", "page"));
            return null;
        });
    }

    @Test
    void aNameThatIsAListOrAnObjectIsSkipped() {
        // WordPress stops with a type error on these; the entry is read as one without a name
        assertThat(parts("[{\"name\":[\"x\"],\"title\":\"L\"},{\"name\":\"after\"}]"))
                .containsExactly(part("after", "", ""));
        assertThat(parts("[{\"name\":{\"a\":\"x\"},\"title\":\"O\"},{\"name\":\"after\"}]"))
                .containsExactly(part("after", "", ""));
        assertThat(customs("[{\"name\":[\"x\"],\"title\":\"L\"},{\"name\":\"after\"}]"))
                .containsExactly(custom("after", "", "page"));
    }

    @Test
    void aPostTypesTextReadsAsAbsent() {
        // WordPress stops with a type error when it offers such a template; it reads here as no postTypes
        assertThat(customs("[{\"name\":\"c1\",\"title\":\"C1\",\"postTypes\":\"page\"}]"))
                .containsExactly(custom("c1", "C1", "page"));
        assertThat(kidCustoms("[{\"name\":\"c1\",\"title\":\"C1\",\"postTypes\":\"post\"}]"))
                .containsExactly(custom("c1", "C1", "page"), CB);
    }

    @Test
    void aHundredThousandEntriesAreReadWhole() {
        StringBuilder text = new StringBuilder("{\"version\":3,\"templateParts\":[");
        for (int i = 0; i < 100_000; i++) {
            text.append(i == 0 ? "" : ",").append("{\"name\":\"p").append(i).append("\",\"area\":\"header\"}");
        }
        String big = text.append("]}").toString();
        assertThat(big).hasSize(3_388_921);
        Map<String, TemplatePartEntry> parts = bounded(
                "a list of 100,000 parts", big.length(), () -> alone(big).templateParts());
        assertThat(parts).hasSize(100_000);
        assertThat(parts.entrySet().iterator().next()).isEqualTo(part("p0", "", "header"));
        assertThat(parts.keySet().stream().reduce((a, b) -> b)).contains("p99999");
    }

    @Test
    void aFileCountsOnlyWithAVersion() {
        String body = "\"templateParts\":[{\"name\":\"vp\",\"area\":\"footer\",\"title\":\"VP\"}],\"customTemplates\":"
                + "[{\"name\":\"vt\",\"title\":\"VT\"}],\"patterns\":[\"vpat\"],\"settings\":{\"layout\":"
                + "{\"contentSize\":\"1px\"}}";
        for (String version : List.of(
                "\"version\":0,",
                "\"version\":1,",
                "\"version\":2,",
                "\"version\":3,",
                "\"version\":4,",
                "\"version\":99,",
                "\"version\":\"3\",",
                "\"version\":\"x\",",
                "\"version\":-1,",
                "\"version\":2.5,",
                "\"version\":true,",
                "\"version\":[3],")) {
            ThemeJsonLists counted = alone("{" + version + body + "}");
            assertThat(counted.templateParts()).as(version).containsExactly(part("vp", "VP", "footer"));
            assertThat(counted.customTemplates()).as(version).containsExactly(custom("vt", "VT", "page"));
            assertThat(counted.patterns()).as(version).containsExactly("vpat");
            assertThat(counted.hasLayoutSettings()).as(version).isTrue();
        }
        for (String version : List.of("", "\"version\":null,")) {
            ThemeJsonLists ignored = alone("{" + version + body + "}");
            assertThat(ignored.present()).isTrue();
            assertThat(ignored.templateParts()).as(version).isEmpty();
            assertThat(ignored.customTemplates()).as(version).isEmpty();
            assertThat(ignored.patterns()).as(version).isEmpty();
            assertThat(ignored.hasLayoutSettings()).as(version).isFalse();
        }
        // a parent without a version: the child's lists alone
        ThemeJsonLists kid = lists("{\"version\":3,\"templateParts\":[{\"name\":\"kv\"}]}", "{" + body + "}");
        assertThat(kid.templateParts()).containsExactly(part("kv", "", ""));
        assertThat(kid.customTemplates()).isEmpty();
        assertThat(kid.patterns()).isEmpty();
        assertThat(kid.hasLayoutSettings()).isFalse();
        // versions 1 and 2 merge as 3 does
        ThemeJsonLists old = lists(
                "{\"version\":2,\"templateParts\":[{\"name\":\"v2\"}]}",
                "{\"version\":1,\"templateParts\":[{\"name\":\"v1\",\"area\":\"header\"}],\"customTemplates\":"
                        + "[{\"name\":\"v1t\"}]}");
        assertThat(old.templateParts()).containsExactly(part("v2", "", "header"));
        assertThat(old.customTemplates()).containsExactly(custom("v1t", "", "page"));
    }

    @Test
    void ha13NoVersionLosesItsLists() {
        String own = "\"templateParts\":[{\"name\":\"kv\",\"area\":\"footer\"}],\"customTemplates\":"
                + "[{\"name\":\"kt\"}],\"patterns\":[\"kp\"]";
        String parentBody = "\"patterns\":[\"pp\"],\"settings\":{\"layout\":{\"contentSize\":\"1px\"}}";
        for (String version : List.of("", "\"version\":null,")) {
            // a child file without a version holds nothing: the parent's lists alone
            ThemeJsonLists kid = lists("{" + version + own + "}", PARENT);
            assertThat(kid.present()).as(version).isTrue();
            assertThat(kid.templateParts()).as(version).containsExactly(PA, PB);
            assertThat(kid.customTemplates()).as(version).containsExactly(CA, CB);
            assertThat(kid.patterns()).as(version).containsExactly("p-one", "p-two");
            assertThat(kid.hasLayoutSettings()).as(version).isTrue();
            // a parent file without a version holds nothing: the child's lists alone
            ThemeJsonLists orphan = lists("{\"version\":3," + own + "}", "{" + version + parentBody + "}");
            assertThat(orphan.templateParts()).as(version).containsExactly(part("kv", "", "footer"));
            assertThat(orphan.customTemplates()).as(version).containsExactly(custom("kt", "", "page"));
            assertThat(orphan.patterns()).as(version).containsExactly("kp");
            assertThat(orphan.hasLayoutSettings()).as(version).isFalse();
        }
        // the version is compared loosely: "2" and 1.0 migrate as 2 and 1 do, and keep the lists
        for (String version : List.of("\"2\"", "1.0")) {
            ThemeJsonLists loose = alone("{\"version\":" + version + "," + own + "}");
            assertThat(loose.templateParts()).as(version).containsExactly(part("kv", "", "footer"));
            assertThat(loose.patterns()).as(version).containsExactly("kp");
        }
    }

    @Test
    void ha14VersionOneListsMigrate() {
        // migrating a version 1 file renames settings keys only: its lists and layout settings stay as written
        String v1 = "{\"version\":1,\"settings\":{\"border\":{\"customRadius\":true},\"layout\":"
                + "{\"contentSize\":\"1px\"}},\"templateParts\":[{\"name\":\"v1\",\"area\":\"header\","
                + "\"title\":\"V1\"}],\"customTemplates\":[{\"name\":\"v1t\",\"title\":\"V1T\",\"postTypes\":"
                + "[\"post\"]}],\"patterns\":[\"v1p\"]}";
        ThemeJsonLists one = alone(v1);
        assertThat(one.templateParts()).containsExactly(part("v1", "V1", "header"));
        assertThat(one.customTemplates()).containsExactly(custom("v1t", "V1T", "post"));
        assertThat(one.patterns()).containsExactly("v1p");
        assertThat(one.hasLayoutSettings()).isTrue();
        // a version 3 child over the version 1 parent merges index by index, as over a version 3 parent
        ThemeJsonLists kid = lists("{\"version\":3,\"templateParts\":[{\"name\":\"k\"}],\"patterns\":[\"kp\"]}", v1);
        assertThat(kid.templateParts()).containsExactly(part("k", "V1", "header"));
        assertThat(kid.customTemplates()).containsExactly(custom("v1t", "V1T", "post"));
        assertThat(kid.patterns()).containsExactly("kp");
        assertThat(kid.hasLayoutSettings()).isTrue();
    }

    @Test
    void patternsMergeByIndexAndKeepTheirTexts() {
        assertThat(lists("{\"version\":3,\"patterns\":[\"k-one\"]}", PARENT).patterns())
                .containsExactly("k-one", "p-two");
        assertThat(lists("{\"version\":3,\"patterns\":[\"k\",null]}", PARENT).patterns())
                .containsExactly("k");
        assertThat(lists("{\"version\":3,\"patterns\":{\"a\":\"x\"}}", PARENT).patterns())
                .containsExactly("p-one", "p-two", "x");
        assertThat(lists("{\"version\":3,\"patterns\":\"x\"}", PARENT).patterns())
                .isEmpty();
        assertThat(lists("{\"version\":3,\"patterns\":[]}", PARENT).patterns()).containsExactly("p-one", "p-two");
        assertThat(alone("{\"version\":3,\"patterns\":[5,\"a\",null,[\"x\"],\"a\",\"\"]}")
                        .patterns())
                .containsExactly("a", "a", "");
        assertThat(alone("{\"version\":3,\"patterns\":{\"a\":\"x\",\"b\":\"y\"}}")
                        .patterns())
                .containsExactly("x", "y");
    }

    @Test
    void layoutSettingsAsWordPressKeepsThem() {
        for (String kept : List.of(
                "{\"contentSize\":\"1px\"}",
                "{\"wideSize\":\"1px\"}",
                "{\"allowEditing\":false}",
                "{\"allowCustomContentAndWideSize\":false}",
                "{\"foo\":1,\"wideSize\":\"1px\"}",
                "{\"contentSize\":{\"a\":1}}",
                "{\"contentSize\":null}",
                "{\"contentSize\":[]}",
                "{\"contentSize\":\"\"}",
                "{\"contentSize\":5}",
                "[\"1px\"]",
                "[{\"foo\":1}]",
                "{\"0\":\"x\"}",
                "{}",
                "[]")) {
            assertThat(layout(kept)).as(kept).isTrue();
        }
        for (String dropped : List.of(
                "{\"definitions\":{}}",
                "{\"definitions\":{\"x\":{\"a\":1}}}",
                "{\"definitions\":\"x\"}",
                "{\"foo\":1}",
                "{\"foo\":{}}",
                "{\"0\":\"x\",\"foo\":1}",
                "{\"ContentSize\":\"1px\"}",
                "true",
                "\"\"",
                "0",
                "null",
                "5")) {
            assertThat(layout(dropped)).as(dropped).isFalse();
        }
        assertThat(alone("{\"version\":3,\"settings\":null}").hasLayoutSettings())
                .isFalse();
        assertThat(alone("{\"version\":3,\"settings\":[{\"layout\":{}}]}").hasLayoutSettings())
                .isFalse();
        assertThat(alone("{\"version\":3,\"settings\":{\"blocks\":{\"core/group\":{\"layout\":{\"contentSize\":"
                                + "\"1px\"}}}}}")
                        .hasLayoutSettings())
                .isFalse();
        // child over parent
        assertThat(lists("{\"version\":3,\"settings\":{\"layout\":\"x\"}}", PARENT)
                        .hasLayoutSettings())
                .isTrue();
        assertThat(lists("{\"version\":3,\"settings\":{\"layout\":{\"foo\":1}}}", "{\"version\":3}")
                        .hasLayoutSettings())
                .isFalse();
        assertThat(lists("{\"version\":3,\"settings\":{\"layout\":{}}}", PARENT).hasLayoutSettings())
                .isTrue();
        assertThat(lists("{\"version\":3,\"settings\":{\"layout\":{}},\"patterns\":\"p\"}", null)
                        .hasLayoutSettings())
                .isTrue();
    }

    // ---- helpers

    private static boolean layout(String value) {
        return alone("{\"version\":3,\"settings\":{\"layout\":" + value + "}}").hasLayoutSettings();
    }

    private static Map<String, TemplatePartEntry> parts(String list) {
        return alone("{\"version\":3,\"templateParts\":" + list + "}").templateParts();
    }

    private static Map<String, TemplatePartEntry> kidParts(String list) {
        return lists("{\"version\":3,\"templateParts\":" + list + "}", PARENT).templateParts();
    }

    private static Map<String, CustomTemplateEntry> customs(String list) {
        return alone("{\"version\":3,\"customTemplates\":" + list + "}").customTemplates();
    }

    private static Map<String, CustomTemplateEntry> kidCustoms(String list) {
        return lists("{\"version\":3,\"customTemplates\":" + list + "}", PARENT).customTemplates();
    }

    private static ThemeJsonLists alone(String own) {
        return ThemeJsonLists.of(Optional.of(own), Optional.empty());
    }

    private static ThemeJsonLists lists(String child, String parent) {
        return ThemeJsonLists.of(Optional.of(child), parent == null ? Optional.empty() : Optional.of(parent));
    }

    private static Map.Entry<String, TemplatePartEntry> part(String name, String title, String area) {
        return entry(name, new TemplatePartEntry(name, title, area));
    }

    private static Map.Entry<String, CustomTemplateEntry> custom(String name, String title, String... postTypes) {
        return entry(name, new CustomTemplateEntry(name, title, List.of(postTypes)));
    }
}
