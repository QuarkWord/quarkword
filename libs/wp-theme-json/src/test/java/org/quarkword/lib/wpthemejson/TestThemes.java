package org.quarkword.lib.wpthemejson;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * The library's own test themes under {@code src/test/php/wp-content/themes}: QuarkWord's files, written for the
 * parity sessions; none holds WordPress or default theme text.
 */
final class TestThemes {

    static final Path DIR = Path.of("src/test/php/wp-content/themes");

    /** Every committed test theme. */
    static final List<String> OWN = List.of(
            "qwtj-full",
            "qwtj-gap-true",
            "qwtj-gap-false",
            "qwtj-gap-null",
            "qwtj-defaults",
            "qwtj-defaults-on",
            "qwtj-v1",
            "qwtj-v2",
            "qwtj-v2-scale",
            "qwtj-v3-scale",
            "qwtj-scale-odd",
            "qwtj-noversion",
            "qwtj-parent",
            "qwtj-child",
            "qwtj-child-nojson",
            "qwtj-child-v2",
            "qwtj-badjson",
            "qwtj-notobject",
            "qwtj-viewport",
            "qwtj-viewport-bad",
            "qwtj-empty",
            "qwtj-rootpad-off",
            "qwtj-rootpad-str",
            "qwtj-refs",
            "qwtj-classic",
            "qwtj-classic-json");

    /** The child themes; their parent is {@code qwtj-parent}. */
    static final Set<String> CHILDREN = Set.of("qwtj-child", "qwtj-child-nojson", "qwtj-child-v2");

    /** The classic themes: an {@code index.php} presence file instead of block templates. */
    static final Set<String> CLASSIC = Set.of("qwtj-classic", "qwtj-classic-json");

    private TestThemes() {}
}
