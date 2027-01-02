package org.quarkword.lib.wpinteractivity;

/**
 * How {@code data-wp-style--<property>} rewrites an element's {@code style} attribute, as WordPress's
 * {@code merge_style_property} does: no CSS parsing and no filtering, only splits on {@code ;} and {@code :}.
 */
final class StyleMerge {

    private StyleMerge() {}

    /**
     * The new {@code style} text: the declarations of {@code style} (split on {@code ;}, blank ones dropped), each as
     * {@code name:value;} with both parts trimmed, where a declaration's value is what lies between its first and its
     * second colon ({@code background:url(http://x)} keeps {@code url(http}, a declaration without a colon gets an
     * empty value), without those whose trimmed name equals {@code property} (compared exactly); then
     * {@code property:value;} when {@code value}, trimmed and right-trimmed of {@code ;}, is neither empty nor
     * {@code "0"}.
     *
     * @param value the string cast of a value PHP reads as true; null for one it reads as false
     */
    static String merge(String style, String property, String value) {
        String newValue = value == null ? null : rtrimSemicolons(PhpValues.trim(value));
        boolean set = newValue != null && !newValue.isEmpty() && !newValue.equals("0");
        StringBuilder out = new StringBuilder(style.length() + property.length() + 16);
        int start = 0;
        while (start <= style.length()) {
            int end = style.indexOf(';', start);
            if (end < 0) {
                end = style.length();
            }
            String declaration = style.substring(start, end);
            start = end + 1;
            if (PhpValues.trim(declaration).isEmpty()) {
                continue;
            }
            int colon = declaration.indexOf(':');
            String name = colon < 0 ? declaration : declaration.substring(0, colon);
            String declared = "";
            if (colon >= 0) {
                int second = declaration.indexOf(':', colon + 1);
                declared = declaration.substring(colon + 1, second < 0 ? declaration.length() : second);
            }
            String trimmedName = PhpValues.trim(name);
            if (!trimmedName.equals(property)) {
                out.append(trimmedName)
                        .append(':')
                        .append(PhpValues.trim(declared))
                        .append(';');
            }
        }
        if (set) {
            out.append(property).append(':').append(newValue).append(';');
        }
        return out.toString();
    }

    private static String rtrimSemicolons(String text) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == ';') {
            end--;
        }
        return text.substring(0, end);
    }
}
