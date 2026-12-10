package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * The size the lightbox reads an attachment's srcset at, as WordPress 7.1.3 picks it for an attachment whose metadata
 * stores the dimensions below (php, the {@code image_downsize} filter's size argument, each render in a fresh
 * process): the stored width and height when both are above 0, else {@code large}; the targets keep the stored values,
 * 0 included.
 */
class ImageLightboxFilterTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String MARKUP = "<!-- wp:image {\"id\":7,\"linkDestination\":\"none\",\"lightbox\":"
            + "{\"enabled\":true}} --><figure class=\"wp-block-image\"><img src=\"x\"/></figure><!-- /wp:image -->";

    @Test
    void storedDimensionsOfZeroReadTheSrcsetAtLarge() {
        assertThat(lit(0, 800)).containsExactly("Named[name=large]", "0", "800");
        assertThat(lit(1200, 0)).containsExactly("Named[name=large]", "1200", "0");
        assertThat(lit(1200, 800)).containsExactly("Box[width=1200, height=800]", "1200", "800");
    }

    /** The size asked for and the state's target width and height, for an attachment storing {@code w}x{@code h}. */
    private static List<String> lit(int w, int h) {
        List<String> seen = new ArrayList<>();
        AttachmentView view = proxy(AttachmentView.class, (name, args) -> switch (name) {
            case "id" -> 7L;
            case "fileUrl" -> Optional.of("http://example.org/a7.jpg");
            case "width" -> OptionalInt.of(w);
            case "height" -> OptionalInt.of(h);
            case "srcset" -> Optional.empty();
            default -> throw new UnsupportedOperationException(name);
        });
        RenderMedia media = proxy(RenderMedia.class, (name, args) -> switch (name) {
            case "attachment" -> Optional.of(view);
            case "imageSrc" -> {
                seen.add(args[1].toString());
                yield Optional.empty();
            }
            default -> throw new UnsupportedOperationException(name);
        });
        GlobalSettings settings = proxy(GlobalSettings.class, (name, args) -> switch (name) {
            case "themeHasThemeJson" -> false;
            default -> throw new UnsupportedOperationException(name);
        });
        Block parsed = WpBlocks.parse(MARKUP).get(0);
        BlockInstance image = proxy(BlockInstance.class, (name, args) -> switch (name) {
            case "context" -> JSON.createObjectNode();
            default -> throw new UnsupportedOperationException(name);
        });
        return ScopeAccess.run(() -> {
            ImageRenders.of(ScopeAccess.current()).lightbox(image, true);
            new ImageLightboxFilter(media, settings).filter(parsed.innerHtml(), parsed, image, ScopeAccess.current());
            JsonNode entry = ScopeAccess.current()
                    .interactivity()
                    .allState()
                    .get("core/image")
                    .get("metadata")
                    .elements()
                    .next();
            seen.add(entry.get("targetWidth").asText());
            seen.add(entry.get("targetHeight").asText());
            return seen;
        });
    }

    @FunctionalInterface
    private interface Answer {
        Object answer(String method, Object[] args);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Answer answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (method.getName().equals("equals")) {
                return proxy == args[0];
            }
            if (method.getName().equals("hashCode")) {
                return System.identityHashCode(proxy);
            }
            return answer.answer(method.getName(), args);
        });
    }
}
