package org.quarkword.core.theme;

/** WordPress's rules for template names: the file check of its template lists and the slug of a list entry. */
public final class TemplateNames {

    private static final String PHP = ".php";
    private static final String HTML = ".html";

    private TemplateNames() {}

    /**
     * WordPress's {@code validate_file(path)} without an allowed list, on the path as {@code wp_normalize_path} gives
     * it (backslashes as slashes; a run of slashes after a character other than a line feed as one slash, so a leading
     * {@code //} stays): 1 for {@code ../} alone, for more than one {@code ../}, and for a {@code ../} anywhere but at
     * the end; 2 for a {@code :} as the second character (a Windows drive); else 0 (the empty path included). Linear in
     * the path.
     */
    public static int validateFile(String path) {
        // wp_normalize_path: backslashes as slashes, and (?<=.)/+ as one slash: a run after a character other than a
        // line feed becomes one slash; a run at the start or after a line feed keeps its first slash, and the rest of
        // it (which follows that slash) becomes one more
        StringBuilder collapsed = new StringBuilder(path.length());
        int run = 0;
        boolean folds = false;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i) == '\\' ? '/' : path.charAt(i);
            if (c != '/') {
                run = 0;
                collapsed.append(c);
                continue;
            }
            if (run == 0) {
                folds = i > 0 && path.charAt(i - 1) != '\n';
            }
            run++;
            if (run == 1 || (run == 2 && !folds)) {
                collapsed.append('/');
            }
        }
        String normalized = collapsed.toString();
        if (normalized.equals("../")) {
            return 1;
        }
        int first = normalized.indexOf("../");
        if (first >= 0 && (normalized.indexOf("../", first + 1) >= 0 || !normalized.endsWith("../"))) {
            return 1;
        }
        if (normalized.length() > 1 && normalized.charAt(1) == ':') {
            return 2;
        }
        return 0;
    }

    /**
     * The block template slug WordPress looks a template list entry up by: the entry with one trailing {@code .php} or
     * {@code .html} removed, and nothing else. The extension is matched in lower case only ({@code single.PHP} stays
     * as it is), folders stay ({@code page-templates/full.php} gives {@code page-templates/full}), and an extension
     * followed by one final line feed is removed before it ({@code single.php} and a line feed give {@code single} and
     * the line feed), as WordPress's end-of-text match allows. Entries without such an extension are their own slug;
     * {@code null} gives {@code ""}.
     */
    public static String slugOf(String candidate) {
        if (candidate == null) {
            return "";
        }
        String stripped = withoutExtension(candidate);
        if (stripped != null) {
            return stripped;
        }
        if (candidate.endsWith("\n")) {
            String head = withoutExtension(candidate.substring(0, candidate.length() - 1));
            if (head != null) {
                return head + "\n";
            }
        }
        return candidate;
    }

    /** {@code name} without its trailing {@code .php} or {@code .html}; null when it ends with neither. */
    private static String withoutExtension(String name) {
        if (name.endsWith(PHP)) {
            return name.substring(0, name.length() - PHP.length());
        }
        if (name.endsWith(HTML)) {
            return name.substring(0, name.length() - HTML.length());
        }
        return null;
    }
}
