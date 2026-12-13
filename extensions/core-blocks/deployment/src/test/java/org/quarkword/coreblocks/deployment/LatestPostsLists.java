package org.quarkword.coreblocks.deployment;

import java.util.ArrayList;
import java.util.List;

/** Reading a latest posts list's output in tests. */
final class LatestPostsLists {

    private LatestPostsLists() {}

    /** The titles of the lists in {@code html}, in order. */
    static List<String> titles(String html) {
        List<String> out = new ArrayList<>();
        String marker = "class=\"wp-block-latest-posts__post-title\" href=\"";
        for (int at = html.indexOf(marker); at >= 0; at = html.indexOf(marker, at + 1)) {
            int start = html.indexOf("\">", at + marker.length()) + 2;
            out.add(html.substring(start, html.indexOf("</a>", start)));
        }
        return out;
    }
}
