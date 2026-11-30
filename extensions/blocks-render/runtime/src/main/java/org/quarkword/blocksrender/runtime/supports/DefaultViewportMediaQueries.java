package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.LinkedHashMap;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.supports.ViewportMediaQueries;

/**
 * The media queries of the theme's viewport breakpoints as WordPress builds them (see {@link ViewportMediaQueries}).
 * Stateless; the layout support calls {@link #queries} directly.
 */
@ApplicationScoped
@DefaultBean
public class DefaultViewportMediaQueries implements ViewportMediaQueries {

    static final String MOBILE = "@mobile";
    static final String TABLET = "@tablet";
    static final String DESKTOP = "@desktop";

    private static final String DEFAULT_MOBILE = "480px";
    private static final String DEFAULT_TABLET = "782px";
    private static final double ROOT_SIZE = 16;

    @Override
    public LinkedHashMap<String, String> of(JsonNode viewportSetting, boolean includeDesktop) {
        return queries(viewportSetting, includeDesktop);
    }

    @Override
    public LinkedHashMap<String, String> current(boolean includeDesktop) {
        return queries(
                SettingsSnapshot.of(ScopeAccess.current()).setting("viewport").orElse(null), includeDesktop);
    }

    /** {@link #of} as a static function. */
    public static LinkedHashMap<String, String> queries(JsonNode viewportSetting, boolean includeDesktop) {
        String mobile = null;
        String tablet = null;
        if (viewportSetting != null && viewportSetting.isObject()) {
            mobile = valid(viewportSetting.get("mobile"));
            tablet = valid(viewportSetting.get("tablet"));
        }
        if (mobile == null && tablet == null) {
            mobile = DEFAULT_MOBILE;
            tablet = DEFAULT_TABLET;
        } else if (mobile != null && tablet != null && !(pixels(tablet) > pixels(mobile))) {
            tablet = null;
        }
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        if (mobile != null) {
            out.put(MOBILE, "@media (width <= " + mobile + ")");
        }
        if (tablet != null) {
            out.put(
                    TABLET,
                    mobile != null
                            ? "@media (" + mobile + " < width <= " + tablet + ")"
                            : "@media (width <= " + tablet + ")");
        }
        if (includeDesktop) {
            out.put(DESKTOP, "@media (width > " + (tablet != null ? tablet : mobile) + ")");
        }
        return out;
    }

    /** The trimmed breakpoint when it is text of digits, an optional fraction and px, em or rem; else null. */
    private static String valid(JsonNode value) {
        if (value == null || !value.isTextual()) {
            return null;
        }
        String text = phpTrim(value.textValue());
        int i = 0;
        int n = text.length();
        int digits = 0;
        while (i < n && isDigit(text.charAt(i))) {
            i++;
            digits++;
        }
        if (i < n && text.charAt(i) == '.') {
            i++;
            int fraction = 0;
            while (i < n && isDigit(text.charAt(i))) {
                i++;
                fraction++;
            }
            if (fraction == 0) {
                return null;
            }
        } else if (digits == 0) {
            return null;
        }
        String unit = text.substring(i);
        return "px".equals(unit) || "em".equals(unit) || "rem".equals(unit) ? text : null;
    }

    /** A valid breakpoint's width in pixels: em and rem count the 16px root size. */
    private static double pixels(String breakpoint) {
        int unit = breakpoint.length() - (breakpoint.endsWith("rem") ? 3 : 2);
        double value = Double.parseDouble(breakpoint.substring(0, unit));
        return breakpoint.endsWith("px") ? value : value * ROOT_SIZE;
    }

    private static boolean isDigit(char ch) {
        return ch >= '0' && ch <= '9';
    }

    /** PHP's {@code trim()}: space, TAB, LF, CR, NUL and VT off both ends. */
    private static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && trimmable(text.charAt(start))) {
            start++;
        }
        while (end > start && trimmable(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean trimmable(char ch) {
        return ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == '\0' || ch == '\u000B';
    }
}
