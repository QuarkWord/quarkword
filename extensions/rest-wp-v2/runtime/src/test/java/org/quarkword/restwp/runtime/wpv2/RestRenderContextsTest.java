package org.quarkword.restwp.runtime.wpv2;

import static org.assertj.core.api.Assertions.assertThat;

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
                                id -> false)
                        .servingRest())
                .isTrue();
        assertThat(new RevisionFields.Rendering(SiteId.of(1), Optional.empty(), false, Optional.empty(), id -> false)
                        .servingRest())
                .isTrue();
        assertThat(new SearchController.Rendering(SiteId.of(1), Optional.empty()).servingRest())
                .isTrue();
    }
}
