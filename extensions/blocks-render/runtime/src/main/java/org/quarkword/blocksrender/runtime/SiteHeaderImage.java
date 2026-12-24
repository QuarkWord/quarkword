package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.blocksrender.HeaderImage;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.core.theme.ThemeMods;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;

/**
 * The current site's header image ({@link HeaderImage}), read from its theme mods and its active theme's
 * {@code custom-header} support on every call, the attachment of an uploaded header through the renderer's media
 * access, with the loading attributes of the {@code get_header_image_tag} context in the request's render scope.
 */
@ApplicationScoped
public class SiteHeaderImage implements HeaderImage {

    /** WordPress's loading context for a header image. */
    static final String CONTEXT = LoadingOptimization.HEADER_IMAGE_CONTEXT;

    private static final String SUPPORT = "custom-header";

    /** The mod values that ask for a random header, of which QuarkWord registers none. */
    private static final List<String> NO_IMAGE =
            List.of("remove-header", "random-default-image", "random-uploaded-image");

    /** The loading attributes WordPress leaves out when they are empty as PHP reads them. */
    private static final List<String> DROPPED_WHEN_EMPTY = List.of("loading", "fetchpriority", "decoding");

    private final ThemeMods mods;
    private final ThemeSupports theme;
    private final RenderMedia media;
    private final LoadingOptimization loading;
    private final Supplier<String> siteUrl;
    private final Kses kses = Kses.wordPress();

    @Inject
    public SiteHeaderImage(
            ThemeMods mods, ThemeSupports theme, RenderMedia media, LoadingOptimization loading, LinkBuilder links) {
        this(mods, theme, media, loading, links::siteUrl);
    }

    /** With {@code siteUrl} as the site URL the theme directory URIs are built on. */
    SiteHeaderImage(
            ThemeMods mods,
            ThemeSupports theme,
            RenderMedia media,
            LoadingOptimization loading,
            Supplier<String> siteUrl) {
        this.mods = Objects.requireNonNull(mods, "mods");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.media = Objects.requireNonNull(media, "media");
        this.loading = Objects.requireNonNull(loading, "loading");
        this.siteUrl = Objects.requireNonNull(siteUrl, "siteUrl");
    }

    @Override
    public String html(Map<String, String> attr) {
        Objects.requireNonNull(attr, "attr");
        String url = url();
        if (url.isEmpty()) {
            return "";
        }
        JsonNode data = mods.get("header_image_data").filter(JsonNode::isObject).orElse(null);
        long width = dimension(data, "width");
        long height = dimension(data, "height");
        Optional<AttachmentView> attachment = attachment(data);
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("src", url);
        attrs.put("width", absintText(width));
        attrs.put("height", absintText(height));
        attrs.put("alt", attachment.map(AttachmentView::alt).orElse(""));
        attr.forEach((name, value) -> {
            if (name != null && value != null) {
                attrs.put(name, value);
            }
        });
        if (phpEmpty(attrs.get("srcset")) && attachment.isPresent()) {
            Optional<String> srcset = attachment.get().srcset(url, width, height);
            String given = attrs.get("sizes");
            Optional<String> sizes = phpEmpty(given) ? attachment.get().sizesFor(width) : Optional.of(given);
            if (srcset.isPresent() && sizes.isPresent() && !sizes.get().isEmpty()) {
                attrs.put("srcset", srcset.get());
                attrs.put("sizes", sizes.get());
            }
        }
        attrs.putAll(
                loading.attributes("img", attrs, CONTEXT, ScopeAccess.current().inTheLoop()));
        for (String name : DROPPED_WHEN_EMPTY) {
            if (attrs.containsKey(name) && phpEmpty(attrs.get(name))) {
                attrs.remove(name);
            }
        }
        StringBuilder out = new StringBuilder("<img");
        attrs.forEach((name, value) -> out.append(' ')
                .append(name)
                .append("=\"")
                .append(Kses.escAttr(value))
                .append('"'));
        return out.append(" />").toString();
    }

    /**
     * {@code get_header_image()}: the {@code header_image} mod, else the support's {@code default-image} formatted with
     * the theme's directory URIs, as a URL WordPress prints; {@code ""} for no image.
     */
    private String url() {
        JsonNode fallback = theme.support(SUPPORT, "default-image").orElse(BooleanNode.FALSE);
        JsonNode value = mods.get("header_image", fallback, siteUrl.get());
        if (value == null || !value.isTextual() || NO_IMAGE.contains(value.textValue())) {
            return "";
        }
        return kses.escUrlRaw(UrlOptions.withScheme(value.textValue(), SecureRendering.secure()));
    }

    /**
     * A dimension as {@code get_custom_header()} gives it and {@code absint} takes it: the header data's value when
     * the data holds the key, else the support's ({@code 0} without one); the smallest integer stays as it is, for
     * {@link #absintText}.
     */
    private long dimension(JsonNode data, String key) {
        JsonNode value = data != null && data.has(key)
                ? data.get(key)
                : theme.support(SUPPORT, key).orElse(null);
        return Math.abs(PhpValues.toLong(value));
    }

    /**
     * The dimension as {@code absint} writes it: the number, except that the smallest integer's absolute value is a
     * float in PHP and prints as one.
     */
    private static String absintText(long number) {
        return number == Long.MIN_VALUE ? "9.2233720368548E+18" : Long.toString(number);
    }

    /** The attachment the header data names, when it names one that exists. */
    private Optional<AttachmentView> attachment(JsonNode data) {
        JsonNode id = data == null ? null : data.get("attachment_id");
        if (PhpValues.isEmpty(id)) {
            return Optional.empty();
        }
        long value = PhpValues.toLong(id);
        return value > 0 ? media.attachment(value) : Optional.empty();
    }

    /** PHP's {@code empty} of an attribute value: absent, {@code ""} or {@code "0"}. */
    private static boolean phpEmpty(String value) {
        return value == null || value.isEmpty() || value.equals("0");
    }
}
