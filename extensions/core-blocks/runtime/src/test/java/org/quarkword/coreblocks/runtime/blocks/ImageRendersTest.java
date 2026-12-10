package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.ScopeAccess;

/**
 * The lightbox decisions of one request: each image's own, by identity, replaced by its next render's, and gone with
 * the request.
 */
class ImageRendersTest {

    /** A block instance that is only an identity: nothing of it is read. */
    private static BlockInstance image() {
        return (BlockInstance) Proxy.newProxyInstance(
                BlockInstance.class.getClassLoader(), new Class<?>[] {BlockInstance.class}, (proxy, method, args) -> {
                    if (method.getName().equals("equals")) {
                        // equal-looking instances must still be told apart
                        return true;
                    }
                    if (method.getName().equals("hashCode")) {
                        return 1;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    void offReplacesOnForTheSameImage() {
        ScopeAccess.run(() -> {
            ImageRenders renders = ImageRenders.of(ScopeAccess.current());
            BlockInstance image = image();
            assertThat(renders.lightboxOn(image)).isFalse();
            renders.lightbox(image, true);
            assertThat(renders.lightboxOn(image)).isTrue();
            renders.lightbox(image, false);
            assertThat(renders.lightboxOn(image)).isFalse();
            renders.lightbox(image, true);
            assertThat(ImageRenders.of(ScopeAccess.current()).lightboxOn(image)).isTrue();
            return null;
        });
    }

    @Test
    void twoImagesAreIndependent() {
        ScopeAccess.run(() -> {
            ImageRenders renders = ImageRenders.of(ScopeAccess.current());
            BlockInstance first = image();
            BlockInstance second = image();
            renders.lightbox(first, true);
            assertThat(renders.lightboxOn(second)).isFalse();
            renders.lightbox(second, true);
            renders.lightbox(first, false);
            assertThat(renders.lightboxOn(first)).isFalse();
            assertThat(renders.lightboxOn(second)).isTrue();
            return null;
        });
    }

    @Test
    void aDecisionIsGoneInTheNextRequest() {
        BlockInstance image = image();
        RenderScope first = ScopeAccess.run(() -> {
            ImageRenders.of(ScopeAccess.current()).lightbox(image, true);
            assertThat(ImageRenders.of(ScopeAccess.current()).lightboxOn(image)).isTrue();
            return ScopeAccess.current();
        });
        ScopeAccess.run(() -> {
            assertThat(ScopeAccess.current()).isNotSameAs(first);
            assertThat(ImageRenders.of(ScopeAccess.current()).lightboxOn(image)).isFalse();
            return null;
        });
    }

    @Test
    void anImageIsRequired() {
        ScopeAccess.run(() -> {
            ImageRenders renders = ImageRenders.of(ScopeAccess.current());
            assertThatThrownBy(() -> renders.lightbox(null, true)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> renders.lightboxOn(null)).isInstanceOf(NullPointerException.class);
            return null;
        });
    }
}
