package org.quarkword.posts.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A given guid against what WordPress stored for it: the recorded cases are the guids of posts an administrator of
 * a single site created with {@code wp_insert_post}, one per shape. A case WordPress generated a guid for is one
 * nothing was left of; a case its database refused is one longer than the column.
 */
class PostGuidsTest {

    private static JsonNode recorded() throws IOException {
        try (InputStream in = PostGuidsTest.class.getResourceAsStream("/wordpress/guid-shapes.json")) {
            return new ObjectMapper().readTree(in);
        }
    }

    @Test
    void everyRecordedShapeIsStoredAsWordPressStoresIt() throws IOException {
        JsonNode cases = recorded().path("cases");
        List<String> differences = new ArrayList<>();
        int stored = 0;
        int generated = 0;
        int refused = 0;
        for (JsonNode one : cases) {
            String given = one.path("given").asText();
            String ours = PostGuids.sanitize(given);
            if (one.has("error")) {
                assertThat(one.path("error").asText()).isEqualTo("db_insert_error");
                // longer than the 255 characters the column holds: the save refuses it
                if (ours.codePointCount(0, ours.length()) <= 255) {
                    differences.add(given + " -> refused by WordPress, here " + ours);
                }
                refused++;
            } else if (one.path("generated").asBoolean()) {
                if (!ours.isEmpty()) {
                    differences.add(given + " -> nothing in WordPress, here " + ours);
                }
                generated++;
            } else {
                if (!ours.equals(one.path("stored").asText())) {
                    differences.add(given + " -> " + one.path("stored").asText() + " in WordPress, here " + ours);
                }
                stored++;
            }
        }
        assertThat(differences).isEmpty();
        assertThat(cases.size()).isGreaterThanOrEqualTo(300);
        assertThat(stored).isGreaterThan(200);
        assertThat(generated).isGreaterThan(40);
        assertThat(refused).isEqualTo(5);
    }

    @Test
    void theShapesAnExportWrites() {
        assertThat(PostGuids.sanitize("http://old.example.test/?p=5")).isEqualTo("http://old.example.test/?p=5");
        // a bare ampersand is written as an entity; one that is an entity already stays
        assertThat(PostGuids.sanitize("http://old.example.test/?post_type=book&p=5"))
                .isEqualTo("http://old.example.test/?post_type=book&amp;p=5");
        assertThat(PostGuids.sanitize("http://old.example.test/?post_type=book&#038;p=5"))
                .isEqualTo("http://old.example.test/?post_type=book&#038;p=5");
        assertThat(PostGuids.sanitize("  http://old.example.test/a b  ")).isEqualTo("http://old.example.test/a%20b");
    }

    @Test
    void markupAndScriptUrlsLeaveNothingToRun() {
        assertThat(PostGuids.sanitize("http://old.example.test/?p=8001&x=<script>alert(1)</script>"))
                .isEqualTo("http://old.example.test/?p=8001&amp;x=");
        assertThat(PostGuids.sanitize("javascript:alert(1)")).isEmpty();
        assertThat(PostGuids.sanitize("JaVaScRiPt:alert(1)")).isEmpty();
        assertThat(PostGuids.sanitize("data:text/html,<script>alert(1)</script>"))
                .isEmpty();
        assertThat(PostGuids.sanitize("")).isEmpty();
        assertThat(PostGuids.sanitize(" \t\n")).isEmpty();
    }

    @Test
    void hugeAndHostileGuidsAreBounded() {
        String huge = "http://x.test/?" + "&<b>'\"\\".repeat(200_000);
        long started = System.nanoTime();

        String stored = PostGuids.sanitize(huge);

        assertThat(System.nanoTime() - started).isLessThan(10_000_000_000L);
        assertThat(stored)
                .startsWith("http://x.test/?&amp;'&amp;'")
                .doesNotContain("<")
                .doesNotContain("\\");
        assertThat(PostGuids.sanitize("<".repeat(1_000_000))).isEmpty();
        assertThat(PostGuids.sanitize("\\".repeat(1_000_000))).isEmpty();
    }
}
