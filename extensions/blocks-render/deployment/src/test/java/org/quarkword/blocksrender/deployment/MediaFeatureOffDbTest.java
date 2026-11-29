package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.runtime.ContentTags;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;

/**
 * A site whose media feature is off: the renderer sees no attachment and the content tags still render, adding the
 * loading attributes WordPress adds to any image, instead of failing on the media module's refusal; on both
 * databases.
 */
class MediaFeatureOffDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(MediaFeatureOffDbTest.class, FeatureSwitch.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    RenderMedia media;

    @Inject
    ContentTags tags;

    record InTheLoop() implements RenderContext {
        @Override
        public SiteId site() {
            return SiteId.of(1);
        }

        @Override
        public boolean mainLoop() {
            return true;
        }
    }

    @Test
    void rendersWithoutAttachmentsWhenTheFeatureIsOff() throws Exception {
        FeatureSwitch.mediaOff(dataSource);
        assertThat(inRequest(() -> media.present())).isFalse();
        assertThat(inRequest(() -> media.attachment(9))).isEmpty();
        assertThat(inRequest(() -> media.attachmentImage(9, new RenderMedia.Named("medium"), Map.of(), Map.of())))
                .isEmpty();
        String content = "<img src=\"http://example.org/wp-content/uploads/2026/11/photo-1024x683.jpg\""
                + " class=\"wp-image-9\"><img src=\"http://example.org/a.jpg\" width=\"400\" height=\"300\">";
        assertThat(inRequest(() -> tags.filter(content, "the_content", new InTheLoop())))
                .isEqualTo(
                        "<img decoding=\"async\" src=\"http://example.org/wp-content/uploads/2026/11/photo-1024x683.jpg\""
                                + " class=\"wp-image-9\"><img fetchpriority=\"high\" decoding=\"async\""
                                + " src=\"http://example.org/a.jpg\" width=\"400\" height=\"300\">");
    }

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    private static <T> T inRequest(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(work.call());
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
