package org.quarkword.lib.wphtml;

import java.util.Objects;
import java.util.Set;

/** Facts about HTML elements that WordPress's HTML API answers by tag name. */
public final class HtmlElements {

    /** The void elements, uppercase. */
    private static final Set<String> VOID = Set.of(
            "AREA",
            "BASE",
            "BASEFONT",
            "BGSOUND",
            "BR",
            "COL",
            "EMBED",
            "FRAME",
            "HR",
            "IMG",
            "INPUT",
            "KEYGEN",
            "LINK",
            "META",
            "PARAM",
            "SOURCE",
            "TRACK",
            "WBR");

    private HtmlElements() {}

    /**
     * {@code WP_HTML_Processor::is_void}: whether the element never has content or a closing tag. The name is
     * compared after uppercasing ASCII letters only, so {@code "img"} and {@code "IMG"} are void and
     * {@code "İMG"} is not; {@code ""}, {@code SVG}, {@code IMAGE}, {@code MENUITEM} and {@code TEMPLATE} are
     * not void.
     */
    public static boolean isVoid(String tagName) {
        Objects.requireNonNull(tagName, "tagName");
        return VOID.contains(Ascii.upper(tagName));
    }
}
