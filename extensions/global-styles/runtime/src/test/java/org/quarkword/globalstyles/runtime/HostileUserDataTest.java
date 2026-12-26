package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A hostile user post cannot hang a site or inject CSS: each read of such content, with the default caps and the guard
 * on, finishes within its bound, allocates at most 200 bytes per character of content plus 10 MB, never throws, and
 * gives the caps' or PHP's answer.
 */
class HostileUserDataTest {

    /**
     * Eight times the slowest read measured on the machine the bound was set on (72 ms, the 100,000-colour palette; the
     * CI runners are about two and a half times slower), rounded up to whole seconds and doubled for GC pauses.
     */
    static final Duration BOUND = Duration.ofSeconds(2);

    private static final String FLAGGED = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,";

    static Map<String, String> contents() {
        Map<String, String> contents = new LinkedHashMap<>();
        contents.put(
                "four mebibytes of custom CSS",
                FLAGGED + "\"styles\":{\"css\":\"" + "b{color:red}".repeat(4 * 1024 * 1024 / 12) + "\"}}");
        StringBuilder palette = new StringBuilder(FLAGGED + "\"settings\":{\"color\":{\"palette\":[");
        for (int i = 0; i < 100_000; i++) {
            palette.append(i == 0 ? "" : ",")
                    .append("{\"slug\":\"c")
                    .append(i)
                    .append("\",\"color\":\"#000\",\"name\":\"C\"}");
        }
        contents.put("a palette of 100,000 colours", palette + "]}}}");
        contents.put("custom settings 100 deep", deepCustom(100));
        contents.put("custom settings 600 deep", deepCustom(600));
        contents.put(
                "infinite numbers",
                FLAGGED + "\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":1e999,\"name\":\"A\"}]}},"
                        + "\"styles\":{\"typography\":{\"lineHeight\":1e999}}}");
        contents.put("invalid JSON", FLAGGED + "\"styles\":{\"color\":");
        return contents;
    }

    static String deepCustom(int depth) {
        return FLAGGED + "\"settings\":{\"custom\":" + "{\"a\":".repeat(depth) + "1" + "}".repeat(depth) + "}}";
    }

    /** What each content's read warns, in order. */
    static final Map<String, List<String>> WARNINGS = Map.of(
            "four mebibytes of custom CSS", List.of(),
            "a palette of 100,000 colours",
                    List.of("The user global styles post 7 is read as holding no data: settings.color.palette holds"
                            + " 100000 presets, more than 1000"),
            "custom settings 100 deep",
                    List.of("The user global styles post 7 is read as holding no data: the user's styles nest more"
                            + " than 64 arrays at settings.custom" + ".a".repeat(62)),
            "custom settings 600 deep",
                    List.of("Error when decoding a theme.json schema for user data. Maximum stack depth exceeded"),
            "infinite numbers", List.of(),
            "invalid JSON", List.of("Error when decoding a theme.json schema for user data. Syntax error"));

    @Test
    void readIsBoundedAndGuarded() {
        ThemeBundle block = ThemeBundleTest.bundle(ThemeBundleTest.own("qwgs-block"));
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        contents().forEach((name, content) -> {
            long[] allocated = new long[1];
            long start = System.nanoTime();
            SiteResolution site = assertTimeoutPreemptively(
                    BOUND,
                    () -> {
                        long before = threads.getCurrentThreadAllocatedBytes();
                        SiteResolution read = SiteResolution.of(block, SiteResolutionTest.post(content), true);
                        read.settings();
                        read.styles();
                        allocated[0] = threads.getCurrentThreadAllocatedBytes() - before;
                        return read;
                    },
                    name);
            System.out.println("hostile user data: " + name + ": " + (System.nanoTime() - start) / 1_000_000 + " ms, "
                    + allocated[0] / (1024 * 1024) + " MiB allocated");
            assertThat(allocated[0]).as(name).isLessThanOrEqualTo(200L * content.length() + 10_000_000L);
            assertThat(site.warnings()).as(name).containsExactlyElementsOf(WARNINGS.get(name));
        });
    }
}
