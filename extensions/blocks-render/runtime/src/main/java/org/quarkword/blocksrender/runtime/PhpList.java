package org.quarkword.blocksrender.runtime;

import java.util.ArrayList;
import java.util.List;

/** WordPress's {@code wp_parse_list} on a string: the pieces between runs of commas and ASCII white space. */
final class PhpList {

    private PhpList() {}

    static List<String> parse(String text) {
        List<String> parts = new ArrayList<>();
        int start = -1;
        for (int i = 0; i <= text.length(); i++) {
            boolean separator = i == text.length() || text.charAt(i) == ',' || PhpNumeric.isSpace(text.charAt(i));
            if (separator) {
                if (start >= 0) {
                    parts.add(text.substring(start, i));
                    start = -1;
                }
            } else if (start < 0) {
                start = i;
            }
        }
        return parts;
    }
}
