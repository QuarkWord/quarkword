package org.quarkword.importwxr.runtime.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorChoice;
import org.quarkword.importwxr.AuthorOutcome;
import org.quarkword.restwp.RestException;

class ImportRoutesTest {

    @Test
    void everyAuthorOutcomeHasAName() {
        UserId user = UserId.of(7);
        assertThat(ImportRoutes.outcome(new AuthorOutcome("a", Optional.of(user), true, false), true))
                .isEqualTo("created");
        assertThat(ImportRoutes.outcome(new AuthorOutcome("a", Optional.of(user), false, false), false))
                .isEqualTo("matched");
        // the mark left while a user is being created: still being created, or left so by a job that ended
        assertThat(ImportRoutes.outcome(new AuthorOutcome("a", Optional.empty(), true, false), true))
                .isEqualTo("creating");
        assertThat(ImportRoutes.outcome(new AuthorOutcome("a", Optional.empty(), true, false), false))
                .isEqualTo("unfinished");
        assertThat(ImportRoutes.outcome(new AuthorOutcome("a", Optional.empty(), false, false), false))
                .isEqualTo("default_author");
    }

    @Test
    void anAuthorMappingIsAnObjectOrItsText() {
        ObjectNode object =
                JsonNodeFactory.instance.objectNode().put("alice", 3).put("bob", "create");
        assertThat(ImportRoutes.authorMapping(Optional.of(object)))
                .containsEntry("alice", new AuthorChoice.Existing(UserId.of(3)))
                .containsEntry("bob", new AuthorChoice.Create());
        assertThat(ImportRoutes.authorMapping(Optional.of(TextNode.valueOf(object.toString()))))
                .hasSize(2);
        assertThat(ImportRoutes.authorMapping(Optional.empty())).isEmpty();
        assertThat(ImportRoutes.authorMapping(Optional.of(TextNode.valueOf(""))))
                .isEmpty();
    }

    @Test
    void anythingElseIsRefused() {
        for (String text : new String[] {
            "[]",
            "1",
            "{\"a\":1.5}",
            "{\"a\":0}",
            "{\"a\":\"auto\"}",
            "{\"a\":{}}",
            "{\"\":1}",
            "{\"" + "x".repeat(61) + "\":1}",
            "{\"a\":1",
            "{\"a\":" + "[".repeat(50) + "]}"
        }) {
            assertThatThrownBy(() -> ImportRoutes.authorMapping(Optional.of(TextNode.valueOf(text))))
                    .as(text)
                    .isInstanceOfSatisfying(
                            RestException.class,
                            refused -> assertThat(refused.error().code()).isEqualTo("quarkword_import_invalid_option"));
        }
    }

    @Test
    void aHugeMappingIsRefusedWithinBounds() {
        StringBuilder text = new StringBuilder("{");
        for (int i = 0; i <= ImportRoutes.MAX_MAPPED_AUTHORS; i++) {
            text.append(i == 0 ? "" : ",").append("\"u").append(i).append("\":1");
        }
        String big = text.append('}').toString();
        long started = System.nanoTime();
        assertThatThrownBy(() -> ImportRoutes.authorMapping(Optional.of(TextNode.valueOf(big))))
                .isInstanceOf(RestException.class);
        assertThatThrownBy(() -> ImportRoutes.authorMapping(
                        Optional.of(TextNode.valueOf("\"" + "x".repeat(ImportRoutes.MAX_MAPPING_CHARS + 1)))))
                .isInstanceOf(RestException.class);
        assertThat(System.nanoTime() - started).isLessThan(10_000_000_000L);
    }
}
