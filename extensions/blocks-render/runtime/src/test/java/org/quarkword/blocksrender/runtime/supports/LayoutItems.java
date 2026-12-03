package org.quarkword.blocksrender.runtime.supports;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.params.provider.Arguments;

/**
 * The layout verification items of the block-supports behaviour document by number, with the theme and the position
 * of their recording in the bs-<theme>.jsonl files: items 1 to 23 ran on {@code classic}, 24 to 26 on {@code classicsup}, 27
 * and 28 on {@code nolayout}, 29 to 32 on {@code tjmin}, 33 to 35 on {@code gapfalse}, 36 on to 234 on
 * {@code block}, 256 on {@code fluid2} and 271 on {@code fluidwide}.
 */
final class LayoutItems {

    private LayoutItems() {}

    /** Item {@code g} as a recorded render. */
    static ReaderItems.Item item(int g) {
        if (g == 256) {
            return ReaderItems.render("fluid2", 15);
        }
        if (g == 271) {
            return ReaderItems.render("fluidwide", 15);
        }
        if (g <= 23) {
            return ReaderItems.render("classic", g);
        }
        if (g <= 26) {
            return ReaderItems.render("classicsup", g - 23);
        }
        if (g <= 28) {
            return ReaderItems.render("nolayout", g - 26);
        }
        if (g <= 32) {
            return ReaderItems.render("tjmin", g - 28);
        }
        if (g <= 35) {
            return ReaderItems.render("gapfalse", g - 32);
        }
        return ReaderItems.render("block", g - 35);
    }

    /** The arguments {@code (g, item)} of the listed items and ranges ({@code {from, to}} pairs, both included). */
    static Stream<Arguments> of(int[]... ranges) {
        List<Arguments> out = new ArrayList<>();
        for (int[] range : ranges) {
            int to = range.length > 1 ? range[1] : range[0];
            IntStream.rangeClosed(range[0], to).forEach(g -> out.add(Arguments.of("BS-G" + g, item(g))));
        }
        return out.stream();
    }
}
