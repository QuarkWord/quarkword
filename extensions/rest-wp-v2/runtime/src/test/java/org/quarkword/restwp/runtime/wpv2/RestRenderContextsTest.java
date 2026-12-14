package org.quarkword.restwp.runtime.wpv2;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.quarkword.core.SiteId;

/** The render contexts the REST answers render with say that a REST request is being answered. */
class RestRenderContextsTest {

    @Test
    void postsRevisionsAndSearchRenderAsARestRequest() {
        assertThat(new PostFields.Rendering(
                                SiteId.of(1),
                                Optional.empty(),
                                OptionalInt.empty(),
                                false,
                                Optional.empty(),
                                id -> false,
                                Map.of())
                        .servingRest())
                .isTrue();
        assertThat(new RevisionFields.Rendering(
                                SiteId.of(1), Optional.empty(), false, Optional.empty(), id -> false, Map.of())
                        .servingRest())
                .isTrue();
        assertThat(new SearchController.Rendering(SiteId.of(1), Optional.empty()).servingRest())
                .isTrue();
    }

    @Test
    void postsAndRevisionsGiveTheQueryStringAsGetHoldsIt() {
        // the query string reaches a block of the content as $_GET holds it: slashed, a[] a map keyed by position
        ObjectNode parsed = JsonNodeFactory.instance.objectNode();
        parsed.put("w", "12");
        parsed.put("q", "a'b");
        parsed.putArray("a").add("1").add("2");
        Map<String, Object> query = BlockRendererController.query(parsed);
        assertThat(query).isEqualTo(Map.of("w", "12", "q", "a\\'b", "a", Map.of("0", "1", "1", "2")));
        PostFields.Rendering post = new PostFields.Rendering(
                SiteId.of(1), Optional.empty(), OptionalInt.empty(), false, Optional.empty(), id -> false, query);
        assertThat(post.queryParameter("w")).contains("12");
        assertThat(post.queryParameter("q")).contains("a\\'b");
        assertThat(post.queryParameter("none")).isEmpty();
        RevisionFields.Rendering revision = new RevisionFields.Rendering(
                SiteId.of(1), Optional.empty(), false, Optional.empty(), id -> false, query);
        assertThat(revision.queryParameter("w")).contains("12");
    }
}
