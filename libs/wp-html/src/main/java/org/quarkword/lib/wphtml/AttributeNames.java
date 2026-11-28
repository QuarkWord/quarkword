package org.quarkword.lib.wphtml;

/** Which attribute names a new value may be written under. */
final class AttributeNames {

    private AttributeNames() {}

    /**
     * Whether {@code name} may be written: non-empty, without {@code " ' > & < / =}, space or a control character
     * U+0000 to U+001F, and without a Unicode noncharacter (U+FDD0 to U+FDEF, and the last two code points of every
     * plane). A lone surrogate is accepted.
     */
    static boolean isValid(String name) {
        if (name.isEmpty()) {
            return false;
        }
        int i = 0;
        while (i < name.length()) {
            int cp = name.codePointAt(i);
            if (cp <= 0x1F) {
                return false;
            }
            switch (cp) {
                case '"', '\'', '>', '&', '<', '/', ' ', '=' -> {
                    return false;
                }
                default -> {}
            }
            if ((cp >= 0xFDD0 && cp <= 0xFDEF) || (cp & 0xFFFE) == 0xFFFE) {
                return false;
            }
            i += Character.charCount(cp);
        }
        return true;
    }
}
