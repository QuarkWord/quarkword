package org.quarkword.testing.wprenderparity;

/**
 * The globs that name cases and case files in the parity comparisons' known differences and family filters:
 * {@code *} matches any run of characters (none included), {@code ?} any one character, and every other character
 * itself. A glob matches the whole text, in at most (text length × glob length) steps, with no regular expression.
 */
public final class CaseGlob {

    private CaseGlob() {}

    /** Whether {@code glob} matches the whole of {@code text}. */
    public static boolean matches(String glob, String text) {
        int g = 0;
        int t = 0;
        int star = -1;
        int resume = 0;
        while (t < text.length()) {
            if (g < glob.length() && glob.charAt(g) == '*') {
                star = g++;
                resume = t;
            } else if (g < glob.length() && (glob.charAt(g) == '?' || glob.charAt(g) == text.charAt(t))) {
                g++;
                t++;
            } else if (star >= 0) {
                g = star + 1;
                t = ++resume;
            } else {
                return false;
            }
        }
        while (g < glob.length() && glob.charAt(g) == '*') {
            g++;
        }
        return g == glob.length();
    }
}
