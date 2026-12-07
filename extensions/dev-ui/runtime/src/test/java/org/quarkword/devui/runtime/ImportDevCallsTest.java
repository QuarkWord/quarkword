package org.quarkword.devui.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.devui.runtime.DevViews.ImportJobView;
import org.quarkword.importwxr.AuthorOutcome;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportState;
import org.quarkword.importwxr.ImportStatus;

class ImportDevCallsTest {

    @Test
    void aJobIsShownWithItsReportAndEveryAuthorOutcome() {
        ImportStatus status = new ImportStatus(
                ImportId.of(4),
                SiteId.of(2),
                Optional.of(UserId.of(9)),
                ImportState.RUNNING,
                ImportPhase.ITEMS,
                3,
                41,
                Map.of("posts_created", 3L),
                Map.of("comments", 2L),
                List.of(
                        ImportProblem.of("media_failed", "Failed to import Media"),
                        new ImportProblem("wxr:truncated", 7, 3, Optional.of("item"), "cut")),
                false,
                List.of(
                        new AuthorOutcome("alice", Optional.of(UserId.of(5)), true, true),
                        new AuthorOutcome("bob", Optional.of(UserId.of(6)), false, false),
                        new AuthorOutcome("carol", Optional.empty(), true, false),
                        new AuthorOutcome("dave", Optional.empty(), false, false)),
                Instant.parse("2026-12-07T10:00:00Z"),
                Optional.empty());
        ImportJobView view = ImportDevCalls.view(status);
        assertThat(view.status()).isEqualTo("running");
        assertThat(view.phase()).isEqualTo("items");
        assertThat(view.site()).isEqualTo(2);
        assertThat(view.user()).isEqualTo(9L);
        assertThat(view.counts()).containsEntry("posts_created", 3L);
        assertThat(view.problems()).extracting(DevViews.ImportProblemView::item).containsExactly(null, "item");
        assertThat(view.authors())
                .extracting(DevViews.ImportAuthorView::outcome)
                .containsExactly("created", "matched", "creating", "default_author");
        assertThat(view.created()).isEqualTo("2026-12-07T10:00:00Z");
        assertThat(view.finished()).isNull();
        // once the job has ended, an author left being created is shown as unfinished
        ImportStatus ended = new ImportStatus(
                status.id(),
                status.site(),
                status.user(),
                ImportState.CANCELLED,
                status.phase(),
                3,
                41,
                status.counts(),
                status.skipped(),
                status.problems(),
                false,
                status.authors(),
                status.createdAt(),
                Optional.of(Instant.parse("2026-12-07T10:01:00Z")));
        assertThat(ImportDevCalls.view(ended).authors().get(2).outcome()).isEqualTo("unfinished");
    }

    @Test
    void aBadPathOrUserIsRefusedAsTheRoutesRefuseIt() {
        for (String path : new String[] {null, "", "a\u0000b", "x".repeat(ImportDevCalls.MAX_PATH_CHARS + 1)}) {
            assertThatThrownBy(() -> ImportDevCalls.serverPath(path))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("quarkword_import_path_not_allowed: ")
                    .hasMessageNotContaining("a\u0000b");
        }
        assertThat(ImportDevCalls.serverPath("/srv/exports/a.xml")).isEqualTo(Path.of("/srv/exports/a.xml"));
        for (long user : new long[] {0, -1, Long.MIN_VALUE}) {
            assertThatThrownBy(() -> ImportDevCalls.user(user))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("quarkword_import_invalid_option: ");
        }
        assertThat(ImportDevCalls.user(3)).isEqualTo(UserId.of(3));
    }
}
