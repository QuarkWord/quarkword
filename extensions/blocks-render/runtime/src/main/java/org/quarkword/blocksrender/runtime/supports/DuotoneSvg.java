package org.quarkword.blocksrender.runtime.supports;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.lib.wpkses.Kses;

/**
 * The SVG filter WordPress prints for one duotone: a hidden zero-size {@code <svg>} whose {@code <filter>} (the id
 * attribute-escaped) turns the image to greyscale and maps it through four tables. The tables hold each colour's
 * red, green and blue divided by 255 and its alpha, joined by single spaces and written as PHP writes a float
 * (14 significant digits). A string that is not a colour ({@link DuotoneColors}) is left out of all four tables and
 * logged at debug, where WordPress reports it as a wrong call. Unminified (WordPress's {@code SCRIPT_DEBUG}), the
 * template keeps its line breaks and tabs; otherwise every run of space, tab, line feed and carriage return is one
 * space, {@code "> <"} is {@code "><"} and the ends are trimmed.
 */
public final class DuotoneSvg {

    private static final Logger LOG = Logger.getLogger(DuotoneSvg.class);

    private DuotoneSvg() {}

    /** The minified markup of the filter {@code id} for {@code colors}. */
    public static String markup(String id, List<String> colors) {
        return markup(id, colors, false);
    }

    /** The markup of the filter {@code id} for {@code colors}, unminified when {@code scriptDebug}. */
    public static String markup(String id, List<String> colors, boolean scriptDebug) {
        StringBuilder out = new StringBuilder(MINIFIED_LENGTH + 64);
        appendTo(out, id, colors, scriptDebug);
        return out.toString();
    }

    /** {@link #markup(String, List, boolean)} appended to {@code out}, without an intermediate string. */
    static void appendTo(StringBuilder out, String id, List<String> colors, boolean scriptDebug) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(colors, "colors");
        StringBuilder r = new StringBuilder();
        StringBuilder g = new StringBuilder();
        StringBuilder b = new StringBuilder();
        StringBuilder a = new StringBuilder();
        for (String color : colors) {
            Optional<double[]> parsed = DuotoneColors.parse(color);
            if (parsed.isEmpty()) {
                LOG.debugf("\"%s\" in theme.json settings.color.duotone is not a hex or rgb string.", color);
                continue;
            }
            double[] rgba = parsed.get();
            append(r, channel(rgba[0]));
            append(g, channel(rgba[1]));
            append(b, channel(rgba[2]));
            append(a, alpha(rgba[3]));
        }
        String escaped = Kses.escAttr(id);
        CharSequence[] values = {escaped, r, g, b, a};
        if (scriptDebug) {
            fill(out, TEMPLATE, values);
        } else if (hasMinifiedSpace(escaped)) {
            StringBuilder full = new StringBuilder();
            fill(full, TEMPLATE, values);
            out.append(minify(full.toString()));
        } else {
            // the template's own white space is minified once; the values hold no white space but single spaces
            // between numbers, which minifying keeps
            fill(out, MINIFIED, values);
        }
    }

    /** WordPress's template with a NUL marker where the id and the four tables go. */
    private static final List<String> TEMPLATE = parts("\n\t\t<svg"
            + "\n\t\t\txmlns=\"http://www.w3.org/2000/svg\""
            + "\n\t\t\tviewBox=\"0 0 0 0\""
            + "\n\t\t\twidth=\"0\""
            + "\n\t\t\theight=\"0\""
            + "\n\t\t\tfocusable=\"false\""
            + "\n\t\t\trole=\"none\""
            + "\n\t\t\tstyle=\"visibility: hidden; position: absolute; left: -9999px; overflow: hidden;\""
            + "\n\t\t>"
            + "\n\t\t\t<defs>"
            + "\n\t\t\t\t<filter id=\"\0\">"
            + "\n\t\t\t\t\t<feColorMatrix"
            + "\n\t\t\t\t\t\tcolor-interpolation-filters=\"sRGB\""
            + "\n\t\t\t\t\t\ttype=\"matrix\""
            + "\n\t\t\t\t\t\tvalues=\""
            + "\n\t\t\t\t\t\t\t.299 .587 .114 0 0"
            + "\n\t\t\t\t\t\t\t.299 .587 .114 0 0"
            + "\n\t\t\t\t\t\t\t.299 .587 .114 0 0"
            + "\n\t\t\t\t\t\t\t.299 .587 .114 0 0"
            + "\n\t\t\t\t\t\t\""
            + "\n\t\t\t\t\t/>"
            + "\n\t\t\t\t\t<feComponentTransfer color-interpolation-filters=\"sRGB\" >"
            + "\n\t\t\t\t\t\t<feFuncR type=\"table\" tableValues=\"\0\" />"
            + "\n\t\t\t\t\t\t<feFuncG type=\"table\" tableValues=\"\0\" />"
            + "\n\t\t\t\t\t\t<feFuncB type=\"table\" tableValues=\"\0\" />"
            + "\n\t\t\t\t\t\t<feFuncA type=\"table\" tableValues=\"\0\" />"
            + "\n\t\t\t\t\t</feComponentTransfer>"
            + "\n\t\t\t\t\t<feComposite in2=\"SourceGraphic\" operator=\"in\" />"
            + "\n\t\t\t\t</filter>"
            + "\n\t\t\t</defs>"
            + "\n\t\t</svg>"
            + "\n"
            + "\n\t\t");

    /** The template minified, the markers kept. */
    private static final List<String> MINIFIED = parts(minify(String.join("\0", TEMPLATE)));

    /** The length of the minified template without its values. */
    static final int MINIFIED_LENGTH = String.join("", MINIFIED).length();

    private static List<String> parts(String marked) {
        List<String> out = new ArrayList<>(6);
        int from = 0;
        int at;
        while ((at = marked.indexOf('\0', from)) >= 0) {
            out.add(marked.substring(from, at));
            from = at + 1;
        }
        out.add(marked.substring(from));
        return List.copyOf(out);
    }

    private static void fill(StringBuilder out, List<String> parts, CharSequence[] values) {
        for (int i = 0; i < parts.size(); i++) {
            out.append(parts.get(i));
            if (i < values.length) {
                out.append(values[i]);
            }
        }
    }

    private static boolean hasMinifiedSpace(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                return true;
            }
        }
        return false;
    }

    /** The channels as PHP writes {@code $channel / 255}; the 256 integral channels are written once. */
    private static final String[] CHANNELS = new String[256];

    /** The alphas of two decimals (a hex alpha) as PHP writes them, written once. */
    private static final String[] ALPHAS = new String[101];

    static {
        for (int i = 0; i < CHANNELS.length; i++) {
            CHANNELS[i] = PhpText.number(i / 255.0);
        }
        for (int i = 0; i < ALPHAS.length; i++) {
            ALPHAS[i] = PhpText.number(i / 100.0);
        }
    }

    private static String channel(double value) {
        int whole = (int) value;
        if (whole == value && whole >= 0 && whole <= 255 && !(value == 0 && 1 / value < 0)) {
            return CHANNELS[whole];
        }
        return PhpText.number(value / 255);
    }

    private static String alpha(double value) {
        int hundredths = (int) Math.round(value * 100);
        if (hundredths >= 0 && hundredths <= 100 && hundredths / 100.0 == value) {
            return ALPHAS[hundredths];
        }
        return PhpText.number(value);
    }

    private static void append(StringBuilder table, String value) {
        if (!table.isEmpty()) {
            table.append(' ');
        }
        table.append(value);
    }

    /** Runs of space, tab, line feed and carriage return to one space, {@code "> <"} to {@code "><"}, trimmed. */
    static String minify(String markup) {
        StringBuilder out = new StringBuilder(markup.length());
        boolean inRun = false;
        for (int i = 0; i < markup.length(); i++) {
            char c = markup.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                if (!inRun) {
                    out.append(' ');
                    inRun = true;
                }
            } else {
                out.append(c);
                inRun = false;
            }
        }
        String collapsed = out.toString();
        StringBuilder joined = new StringBuilder(collapsed.length());
        int from = 0;
        int at;
        while ((at = collapsed.indexOf("> <", from)) >= 0) {
            joined.append(collapsed, from, at).append("><");
            from = at + 3;
        }
        joined.append(collapsed, from, collapsed.length());
        return CustomCssProcessor.phpTrim(joined.toString());
    }
}
