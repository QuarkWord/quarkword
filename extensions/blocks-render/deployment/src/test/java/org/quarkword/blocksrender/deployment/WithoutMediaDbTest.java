package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.arc.ManagedContext;
import io.quarkus.maven.dependency.ArtifactKey;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.runtime.NoRenderMedia;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;

/**
 * An application with the blocks-render module and without the optional media module (its runtime and deployment
 * artifacts, the storage and the image processor left out of the build): it boots, the renderer sees no attachment,
 * and the content chain still adds the loading attributes WordPress adds to any image; on both databases.
 */
@EnabledIfSystemProperty(named = "without.optional.modules", matches = "media")
class WithoutMediaDbTest {

    private static final Set<ArtifactKey> MEDIA_MODULES = Set.of(
            ArtifactKey.of("org.quarkword", "quarkword-media", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-media-deployment", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-media-storage-fs", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-media-storage-fs-deployment", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-media-image-imageio", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-media-image-imageio-deployment", "", "jar"));

    @RegisterExtension
    static final QuarkusExtensionTest app = new QuarkusExtensionTest()
            .setExcludedDependencies(MEDIA_MODULES)
            .withApplicationRoot(jar -> jar.addClasses(WithoutMediaDbTest.class, TestDb.class))
            .overrideConfigKey("quarkus.datasource.\"quarkword\".db-kind", TestDb.kind())
            .overrideConfigKey("quarkus.datasource.devservices.enabled", "false")
            .overrideConfigKey("quarkus.keycloak.devservices.enabled", "false")
            .overrideConfigKey("quarkus.oidc.tenant-enabled", "false")
            .overrideConfigKey("quarkus.http.test-port", "0")
            .overrideConfigKey("quarkus.http.test-ssl-port", "0")
            // the HTML5 markup the harness theme declares, whose captions the expected values come from
            .overrideConfigKey(
                    "quarkword.theme.synthetic.html5",
                    "comment-form,comment-list,search-form,gallery,caption,style,script");

    @Inject
    RenderMedia media;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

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
    void rendersWithoutAttachments() throws Exception {
        assertThat(media.present()).isFalse();
        assertThat(Arc.container().instance(NoRenderMedia.class).isAvailable()).isTrue();
        assertThat(media.attachment(9)).isEmpty();
        assertThat(media.attachmentImage(9, new RenderMedia.Named("medium"), Map.of(), Map.of()))
                .isEmpty();
        List<ContentFilter> chain = Filters.ordered(handles);
        String html = inRequest(() -> Filters.apply(
                chain,
                "<img src=\"http://example.org/wp-content/uploads/2026/11/photo-1024x683.jpg\" class=\"wp-image-9\">"
                        + "<img src=\"http://example.org/a.jpg\" width=\"400\" height=\"300\">",
                (filter, value) -> filter.apply(value, new InTheLoop())));
        assertThat(html)
                .isEqualTo(
                        "<p><img decoding=\"async\" src=\"http://example.org/wp-content/uploads/2026/11/photo-1024x683.jpg\""
                                + " class=\"wp-image-9\"><img fetchpriority=\"high\" decoding=\"async\" src=\"http://example.org/a.jpg\""
                                + " width=\"400\" height=\"300\"></p>\n");
    }

    /**
     * Without media a gallery has no attachments, so it renders as nothing; a caption needs none. The value
     * is WordPress's for the same content in the loop of a post without images, with HTML5 captions.
     */
    @Test
    void galleriesRenderAsNothingAndCaptionsRender() throws Exception {
        List<ContentFilter> chain = Filters.ordered(handles);
        String html = inRequest(() -> Filters.apply(
                chain,
                "[gallery]\n\n[gallery ids=\"9\"]\n\n[caption id=\"attachment_9\" width=\"300\"]<img src=\"x.jpg\"> Cap[/caption]",
                (filter, value) -> filter.apply(value, new InTheLoop())));
        assertThat(html)
                .isEqualTo(
                        "\n\n<figure id=\"attachment_9\" aria-describedby=\"caption-attachment-9\" style=\"width: 300px\""
                                + " class=\"wp-caption alignnone\"><img decoding=\"async\" src=\"x.jpg\">"
                                + "<figcaption id=\"caption-attachment-9\" class=\"wp-caption-text\">Cap</figcaption></figure>\n");
    }

    /**
     * Without media there are no player beans: {@code [audio]} and {@code [video]} keep their text through
     * {@code do_shortcode} (an application without media has no attachments to play).
     */
    @Test
    void playersKeepTheirText() throws Exception {
        ContentFilter doShortcode = Filters.ordered(handles).stream()
                .filter(filter -> filter.getClass().getSimpleName().startsWith("DoShortcodeFilter"))
                .findFirst()
                .orElseThrow();
        String content = "[audio src=\"http://example.org/a.mp3\"] [video]x[/video]";
        assertThat(inRequest(() -> doShortcode.apply(content, new InTheLoop()))).isEqualTo(content);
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

    /** The classes of the modules this application leaves out, which the test class path must not hold either. */
    private static final List<String> LEFT_OUT_CLASSES =
            List.of("org.quarkword.media.Media", "org.quarkword.media.markup.AttachmentImage");

    @Test
    void theLeftOutModulesAreNotOnTheClassPath() {
        for (String type : LEFT_OUT_CLASSES) {
            assertThatThrownBy(() ->
                            Class.forName(type, false, Thread.currentThread().getContextClassLoader()))
                    .as(type)
                    .isInstanceOf(ClassNotFoundException.class);
        }
    }
}
