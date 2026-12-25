package org.quarkword.testing.wprenderparity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RenderCasesTest {

    private static final String KINDS = "org/quarkword/testing/wprenderparity/kinds-cases.json";

    @Test
    void casesCarryTheRequest() {
        RenderCases file = RenderCases.load(KINDS);
        assertThat(file.theme()).isEqualTo("twentytwentyone");
        assertThat(file.fixtures().post("hello").id()).isEqualTo(1002);
        assertThat(file.cases())
                .extracting(RenderCase::id)
                .containsExactly("front", "cat-as-writer", "password", "writes");

        RenderCase front = file.cases().get(0);
        assertThat(front.url()).isEqualTo("/");
        assertThat(front.get()).isEmpty();
        assertThat(front.asUser()).isEmpty();
        assertThat(front.cookies()).isEmpty();
        assertThat(front.postPassword()).isEmpty();
        assertThat(front.permalinkStructure()).isEmpty();
        assertThat(front.options()).isEmpty();
        assertThat(front.mode()).isEqualTo("do_blocks");

        RenderCase archive = file.cases().get(1);
        assertThat(archive.asUser()).contains("writer");
        assertThat(archive.permalinkStructure()).contains("");
        assertThat(archive.mode()).isEqualTo("the_content");
        assertThat(archive.options()).containsKeys("posts_per_page", "page_for_posts");

        RenderCase password = file.cases().get(2);
        assertThat(password.get()).contains("query-1-page=2&a[]=1");
        assertThat(password.postPassword()).contains("pw");
        assertThat(password.cookies()).containsEntry("theme", "dark");
    }

    @Test
    void casesWriteContent() {
        RenderCases file = RenderCases.load(KINDS);
        RenderCase writes = file.cases().get(3);
        assertThat(writes.writes().posts()).extracting(RenderFixtures.Post::ref).containsExactly("extra", "hello");
        assertThat(writes.writes().posts().get(0).authorRef()).contains("admin");
        assertThat(writes.writes().posts().get(1).title()).isEqualTo("Hello again");
        assertThat(file.cases().get(0).writes()).isEqualTo(RenderCase.Writes.NONE);
        Map<String, Long> side = new HashMap<>(file.fixtures().fixedIds());
        side.put("extra", 1020L);
        RenderCase resolved = writes.resolveIds(side);
        assertThat(resolved.url()).isEqualTo("/?p=1020");
        assertThat(resolved.writes().options().get("page_for_posts").asLong()).isEqualTo(1020);

        String head = "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"markup\":\"\",\"writes\":";
        // A new post needs a free id; a replaced post keeps its id and kind.
        refused(head + "{\"posts\":[{\"ref\":\"n\",\"id\":1001,\"dateLocal\":\"2026-01-01 00:00:00\"}]}}]}", "id 1001");
        refused(
                head + "{\"posts\":[{\"ref\":\"alpha\",\"id\":1500,\"dateLocal\":\"2026-01-01 00:00:00\"}]}}]}",
                "keep its id");
        refused(
                head + "{\"posts\":[{\"ref\":\"bob\",\"id\":1500,\"dateLocal\":\"2026-01-01 00:00:00\"}]}}]}",
                "keep its id");
        refused(
                head + "{\"posts\":[{\"ref\":\"n\",\"id\":1500,\"dateLocal\":\"2026-01-01 00:00:00\","
                        + "\"termRefs\":[\"ghost\"]}]}}]}",
                "ghost");
        refused(
                head + "{\"posts\":[{\"ref\":\"n\",\"id\":1500,\"dateLocal\":\"2026-01-01 00:00:00\"},"
                        + "{\"ref\":\"n\",\"id\":1501,\"dateLocal\":\"2026-01-01 00:00:00\"}]}}]}",
                "written twice");
        refused(head + "{\"options\":{\"x\":\"{id:ghost}\"}}}]}", "ghost");
        refused(head + "{\"comments\":[]}}]}", "unknown key comments");
    }

    @Test
    void placeholdersResolvePerSide() {
        RenderCases file = RenderCases.load(KINDS);
        Map<String, Long> side = new HashMap<>(file.fixtures().fixedIds());
        side.put("news", 3L);
        RenderCase archive = file.cases().get(1).resolveIds(side);
        assertThat(archive.url()).isEqualTo("/?cat=3&paged=2");
        assertThat(archive.options().get("page_for_posts").asLong()).isEqualTo(1001);
        assertThat(archive.markup()).isEqualTo(file.cases().get(1).markup());
    }

    @Test
    void refusesBrokenCases() {
        refused("{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"x\",\"markup\":\"\"}]}", "url");
        refused("{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/#x\",\"markup\":\"\"}]}", "url");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"markup\":\"\",\"mode\":\"x\"}]}",
                "mode");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"markup\":\"\",\"mode\":\"pages\"}]}",
                "mode must be do_blocks, the_content or page");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"markup\":\"<p>x</p>\","
                        + "\"mode\":\"page\"}]}",
                "markup must be empty in page mode");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"markup\":\"\",\"asUser\":\"news\"}]}",
                "user");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/?p={id:ghost}\",\"markup\":\"\"}]}",
                "ghost");
        refused("{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"markup\":\"{id:ghost}\"}]}", "ghost");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"markup\":\"\"},"
                        + "{\"id\":\"a\",\"url\":\"/\",\"markup\":\"\"}]}",
                "case a");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"markup\":\"\","
                        + "\"cookies\":{\"a;b\":\"x\"}}]}",
                "cookie");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"markup\":\"\","
                        + "\"postPassword\":\"\"}]}",
                "postPassword");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"markup\":\"\",\"user\":\"bob\"}]}",
                "unknown key user");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"markup\":\"\","
                        + "\"permalinkStructure\":\"x\"}]}",
                "permalinkStructure");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/?p=1#top\",\"markup\":\"\"}]}",
                "no fragment");
        refused(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/\",\"get\":\"p=1#top\",\"markup\":\"\"}]}",
                "without a fragment");
        refused("{\"fixtures\":\"nothing\",\"cases\":[]}", "nothing");
        refused("{\"fixtures\":\"base\",\"theme\":\"../x\",\"cases\":[]}", "theme");
        // An id outside the base cast is a fixed number, not a ref: allowed.
        assertThat(RenderCases.parse(
                                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/?p=1001\","
                                        + "\"markup\":\"{id:alpha}\"}]}",
                                "ok")
                        .theme())
                .isEqualTo("twentytwentyfive");
    }

    @Test
    void aPageCaseRendersTheTemplate() {
        RenderCases file = RenderCases.parse(
                "{\"fixtures\":\"base\",\"cases\":[{\"id\":\"a\",\"url\":\"/nope/\",\"markup\":\"\","
                        + "\"mode\":\"page\"}]}",
                "page");
        assertThat(file.cases().get(0).mode()).isEqualTo(RenderCase.PAGE).isEqualTo("page");
    }

    private static void refused(String json, String message) {
        assertThatThrownBy(() -> RenderCases.parse(json, "test"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(message);
    }
}
