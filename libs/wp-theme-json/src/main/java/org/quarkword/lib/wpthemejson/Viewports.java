package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The viewport breakpoints of {@code settings.viewport}: {@code mobile} and {@code tablet}, each a string holding a
 * decimal number ({@code 600}, {@code 600.5}, {@code .5}) with the unit {@code px}, {@code em} or {@code rem}
 * (surrounding white space is trimmed). A tablet breakpoint that is not larger than the mobile one (in pixels, {@code
 * em} and {@code rem} counting 16) is dropped; when neither is valid, the defaults {@code 480px} and {@code 782px}
 * apply.
 */
final class Viewports {

    /** The breakpoint names and their defaults, in order. */
    static final String MOBILE = "mobile";

    static final String TABLET = "tablet";
    static final String MOBILE_DEFAULT = "480px";
    static final String TABLET_DEFAULT = "782px";

    private Viewports() {}

    /** The valid breakpoints of {@code viewport} (any value), or the defaults when there is none. */
    static ObjectNode sanitize(JsonNode viewport) {
        String mobile = valid(PhpArrays.get(viewport, MOBILE));
        String tablet = valid(PhpArrays.get(viewport, TABLET));
        ObjectNode out = PhpArrays.NODES.objectNode();
        if (mobile == null && tablet == null) {
            return out.put(MOBILE, MOBILE_DEFAULT).put(TABLET, TABLET_DEFAULT);
        }
        if (mobile != null && tablet != null && pixels(tablet) <= pixels(mobile)) {
            tablet = null;
        }
        if (mobile != null) {
            out.put(MOBILE, mobile);
        }
        if (tablet != null) {
            out.put(TABLET, tablet);
        }
        return out;
    }

    /**
     * {@code get_viewport_media_queries} with the desktop query: {@code @mobile} up to the mobile breakpoint,
     * {@code @tablet} above it up to the tablet breakpoint and {@code @desktop} above the largest, for the
     * breakpoints {@link #sanitize} keeps.
     */
    static Map<String, String> mediaQueries(JsonNode viewport) {
        ObjectNode breakpoints = sanitize(viewport);
        String mobile = breakpoints.path(MOBILE).textValue();
        String tablet = breakpoints.path(TABLET).textValue();
        Map<String, String> queries = new LinkedHashMap<>();
        if (mobile != null) {
            queries.put("@mobile", "@media (width <= " + mobile + ")");
        }
        if (tablet != null) {
            queries.put(
                    "@tablet",
                    mobile == null
                            ? "@media (width <= " + tablet + ")"
                            : "@media (" + mobile + " < width <= " + tablet + ")");
        }
        queries.put("@desktop", "@media (width > " + (tablet != null ? tablet : mobile) + ")");
        return queries;
    }

    /** The trimmed breakpoint when it is a valid one, else null. */
    private static String valid(JsonNode value) {
        if (!value.isTextual()) {
            return null;
        }
        String text = trim(value.textValue());
        int i = digits(text, 0);
        if (i == 0 && !text.startsWith(".")) {
            return null;
        }
        if (i < text.length() && text.charAt(i) == '.') {
            int j = digits(text, i + 1);
            if (j == i + 1) {
                return null;
            }
            i = j;
        }
        String unit = text.substring(i);
        return unit.equals("px") || unit.equals("em") || unit.equals("rem") ? text : null;
    }

    /** The breakpoint in pixels; {@code em} and {@code rem} count 16. */
    private static double pixels(String breakpoint) {
        int end = breakpoint.length() - (breakpoint.endsWith("rem") ? 3 : 2);
        double number = Double.parseDouble(breakpoint.substring(0, end));
        return breakpoint.endsWith("px") ? number : number * 16;
    }

    private static int digits(String text, int from) {
        int i = from;
        while (i < text.length() && text.charAt(i) >= '0' && text.charAt(i) <= '9') {
            i++;
        }
        return i;
    }

    /** PHP's {@code trim}: spaces, tabs, line feeds, carriage returns, NUL and vertical tabs at both ends. */
    static String trim(String text) {
        int a = 0;
        int b = text.length();
        while (a < b && isTrimmed(text.charAt(a))) {
            a++;
        }
        while (b > a && isTrimmed(text.charAt(b - 1))) {
            b--;
        }
        return text.substring(a, b);
    }

    private static boolean isTrimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == 0x0B;
    }
}
