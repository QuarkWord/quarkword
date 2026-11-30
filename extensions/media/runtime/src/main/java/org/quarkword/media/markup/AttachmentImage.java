package org.quarkword.media.markup;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Function;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.media.ImageSizeDefinition;
import org.quarkword.media.markup.AttachmentData.Size;

/**
 * WordPress's {@code wp_get_attachment_image} and the size resolution under it ({@code image_downsize},
 * {@code image_get_intermediate_size}, {@code image_constrain_size_for_editor} in the display context): the
 * {@code <img>} tag of an attachment at a named size or in a box, with its srcset and sizes.
 */
public final class AttachmentImage {

    /** The width and height of every file-type icon WordPress ships. */
    static final int ICON_WIDTH = 48;

    static final int ICON_HEIGHT = 64;

    /** The thumbnail box WordPress uses when both thumbnail options are 0. */
    private static final int FALLBACK_THUMBNAIL_WIDTH = 128;

    private static final int FALLBACK_THUMBNAIL_HEIGHT = 96;

    private static final Set<String> BUILT_IN = Set.of("thumbnail", "medium", "medium_large", "large");

    private static final Set<String> DECODING = Set.of("async", "sync", "auto");

    /** The image file extensions {@code wp_attachment_is} accepts for an {@code import} attachment, compared as stored. */
    private static final Set<String> IMAGE_EXTENSIONS =
            Set.of("jpg", "jpeg", "jpe", "gif", "png", "webp", "avif", "heic");

    /** The icon types WordPress has an icon file for, with the file extensions of each (WordPress's own table). */
    private static final Map<String, List<String>> ICON_TYPES = iconTypes();

    private AttachmentImage() {}

    /** A requested size: a size name, or a box of {@code width}x{@code height} pixels (0 = no limit that way). */
    public sealed interface ImageSize permits Named, Box {}

    /** A size by name ({@code thumbnail}, {@code medium}, {@code full}, a registered size or any stored one). */
    public record Named(String name) implements ImageSize {

        public Named {
            Objects.requireNonNull(name, "name");
        }
    }

    /** A box the image is fitted into. */
    public record Box(int width, int height) implements ImageSize {}

    /**
     * The site's size settings: the {@code thumbnail_size_w}/{@code _h}, {@code medium_*}, {@code medium_large_*}
     * and {@code large_*} options, the theme's {@code content_width} (which caps {@code medium_large} and
     * {@code large}), the other registered sizes (each limited to its own box) and the URL of WordPress's file-type
     * icons ({@code includes_url('images/media/')}, with its trailing slash).
     */
    public record SizeOptions(
            int thumbnailWidth,
            int thumbnailHeight,
            int mediumWidth,
            int mediumHeight,
            int mediumLargeWidth,
            int mediumLargeHeight,
            int largeWidth,
            int largeHeight,
            OptionalInt contentWidth,
            Map<String, ImageSizeDefinition> registered,
            String iconBaseUrl) {

        public SizeOptions {
            Objects.requireNonNull(contentWidth, "contentWidth");
            Objects.requireNonNull(iconBaseUrl, "iconBaseUrl");
            registered = Map.copyOf(registered);
        }

        /**
         * The options of a site whose sizes are {@code sizes} (as {@code ImageSizes.registered()} answers them, a
         * missing built-in size counting as 0x0), with the theme's content width and the site's icon folder URL.
         */
        public static SizeOptions of(
                Map<String, ImageSizeDefinition> sizes, OptionalInt contentWidth, String iconBaseUrl) {
            Map<String, ImageSizeDefinition> extra = new LinkedHashMap<>(sizes);
            BUILT_IN.forEach(extra::remove);
            return new SizeOptions(
                    width(sizes, "thumbnail"),
                    height(sizes, "thumbnail"),
                    width(sizes, "medium"),
                    height(sizes, "medium"),
                    width(sizes, "medium_large"),
                    height(sizes, "medium_large"),
                    width(sizes, "large"),
                    height(sizes, "large"),
                    contentWidth,
                    extra,
                    iconBaseUrl);
        }

        private static int width(Map<String, ImageSizeDefinition> sizes, String name) {
            ImageSizeDefinition size = sizes.get(name);
            return size == null ? 0 : size.width();
        }

        private static int height(Map<String, ImageSizeDefinition> sizes, String name) {
            ImageSizeDefinition size = sizes.get(name);
            return size == null ? 0 : size.height();
        }
    }

    /**
     * The file shown for a size: its URL and the width and height to write, and whether it is a generated size
     * rather than the main file.
     */
    public record Source(String url, int width, int height, boolean intermediate) {}

    /**
     * The {@code <img>} tag of {@code a} at {@code size} ({@code wp_get_attachment_image} without the icon), with the
     * caller's attributes and the loading attributes the caller computed for this image; empty when the attachment
     * has no image at that size (a file that is not an image and has no preview).
     */
    public static String tag(
            AttachmentData a,
            ImageSize size,
            Map<String, String> attr,
            Map<String, String> loading,
            SizeOptions options) {
        Map<String, String> fixed =
                Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(loading, "loading")));
        return tag(a, size, false, attr, input -> fixed, options);
    }

    /**
     * {@code wp_get_attachment_image(id, size, icon, attr)}. The default attributes are {@code src}, {@code class}
     * ({@code attachment-SIZE size-SIZE}, a box written {@code WxH}) and {@code alt} (the stored alternative text,
     * tags stripped and trimmed); {@code attr} is merged over them, a key already there keeping its place and new
     * keys following in their order, except {@code width} and {@code height}, which replace the written dimensions
     * when they are PHP-numeric (as their absolute integer value) and are never printed as attributes. {@code loading} receives the attributes with the
     * written {@code width} and {@code height} (WordPress's input to {@code wp_get_loading_optimization_attributes})
     * and answers the loading attributes, whose new keys follow in their order. An invalid {@code decoding} and an
     * empty {@code loading} or {@code fetchpriority} are removed. Unless {@code attr} gives a srcset, the srcset of
     * the shown file at its own dimensions is added, with a computed {@code sizes} unless one is given; a
     * {@code loading} of {@code lazy} puts {@code auto, } in front of a {@code sizes} that does not start with
     * {@code auto}. Every value is attribute-escaped. Empty when there is no image and no icon.
     */
    public static String tag(
            AttachmentData a,
            ImageSize size,
            boolean icon,
            Map<String, String> attr,
            Function<Map<String, String>, Map<String, String>> loading,
            SizeOptions options) {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(size, "size");
        Objects.requireNonNull(attr, "attr");
        Objects.requireNonNull(loading, "loading");
        Objects.requireNonNull(options, "options");
        Optional<Source> found = source(a, size, icon, options);
        if (found.isEmpty()) {
            return "";
        }
        Source source = found.get();
        long width = source.width();
        long height = source.height();
        String sizeClass = size instanceof Box box ? box.width() + "x" + box.height() : ((Named) size).name();
        Map<String, String> attrs = new LinkedHashMap<>();
        attrs.put("src", source.url());
        attrs.put("class", "attachment-" + sizeClass + " size-" + sizeClass);
        attrs.put("alt", phpTrim(Kses.stripTags(a.alt())));
        Map<String, String> given = new LinkedHashMap<>(attr);
        String givenWidth = given.remove("width");
        String givenHeight = given.remove("height");
        if (givenWidth != null && PhpNumbers.isNumeric(givenWidth)) {
            width = PhpNumbers.absInt(givenWidth);
        }
        if (givenHeight != null && PhpNumbers.isNumeric(givenHeight)) {
            height = PhpNumbers.absInt(givenHeight);
        }
        given.forEach((key, value) -> attrs.put(key, Objects.requireNonNull(value, "attribute value")));
        Map<String, String> input = new LinkedHashMap<>(attrs);
        input.put("width", Long.toString(width));
        input.put("height", Long.toString(height));
        Map<String, String> computed = Objects.requireNonNull(loading.apply(input), "loading attributes");
        computed.forEach(attrs::putIfAbsent);
        if (attrs.containsKey("decoding") && !DECODING.contains(attrs.get("decoding"))) {
            attrs.remove("decoding");
        }
        if (attrs.containsKey("loading") && phpEmpty(attrs.get("loading"))) {
            attrs.remove("loading");
        }
        if (attrs.containsKey("fetchpriority") && phpEmpty(attrs.get("fetchpriority"))) {
            attrs.remove("fetchpriority");
        }
        if (phpEmpty(attrs.get("srcset"))) {
            Optional<String> srcset = ImageSrcset.srcset(a, source.url(), source.width(), source.height());
            Optional<String> sizes = ImageSrcset.sizes(source.width());
            if (srcset.isPresent() && (sizes.isPresent() || !phpEmpty(attrs.get("sizes")))) {
                attrs.put("srcset", srcset.get());
                if (phpEmpty(attrs.get("sizes"))) {
                    attrs.put("sizes", sizes.orElseThrow());
                }
            }
        }
        String sizesValue = attrs.get("sizes");
        if ("lazy".equals(attrs.get("loading")) && sizesValue != null && !startsWithAuto(sizesValue)) {
            attrs.put("sizes", "auto, " + sizesValue);
        }
        StringBuilder out = new StringBuilder("<img");
        if (width != 0) {
            out.append(" width=\"").append(width).append('"');
        }
        if (height != 0) {
            out.append(" height=\"").append(height).append('"');
        }
        attrs.forEach((name, value) -> out.append(' ')
                .append(name)
                .append("=\"")
                .append(Kses.escAttr(value))
                .append('"'));
        return out.append(" />").toString();
    }

    /**
     * {@code wp_get_attachment_image_src(id, size, icon)}: the shown file ({@link #downsize}), else, when
     * {@code icon} is set, WordPress's icon for the attachment's file type at 48x64.
     */
    public static Optional<Source> source(AttachmentData a, ImageSize size, boolean icon, SizeOptions options) {
        Optional<Source> image = downsize(a, size, options);
        if (image.isPresent() || !icon) {
            return image;
        }
        return Optional.of(new Source(options.iconBaseUrl() + iconName(a) + ".svg", ICON_WIDTH, ICON_HEIGHT, false));
    }

    /**
     * {@code image_downsize}: the file shown for {@code size} and the dimensions to write, fitted to the size's box.
     * A name takes the stored size of that name, else the main file; a box takes the stored size of the smallest
     * area that covers it (an exact match, or one whose aspect ratio matches the box's, or the main file's when the
     * box is 0 in a dimension), else the thumbnail when both of the box's dimensions are at most the thumbnail's
     * width, else the main file. A file that is not an image uses its {@code full} preview as the main file and has
     * no image without one; so has an attachment without a file URL.
     */
    public static Optional<Source> downsize(AttachmentData a, ImageSize size, SizeOptions options) {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(size, "size");
        Objects.requireNonNull(options, "options");
        boolean image = isImage(a);
        Optional<Size> full = a.size("full");
        if (!a.hasUrl() || (!image && full.isEmpty())) {
            return Optional.empty();
        }
        String mainUrl = image ? a.fileUrl() : full.get().url();
        // the stored dimensions count only when both are stored
        boolean dimensions = a.width().isPresent() && a.height().isPresent();
        int mainWidth =
                image ? (dimensions ? a.width().getAsInt() : 0) : full.get().width();
        int mainHeight =
                image ? (dimensions ? a.height().getAsInt() : 0) : full.get().height();
        Optional<Size> intermediate = intermediate(a, size, mainWidth, mainHeight);
        String url = intermediate.map(Size::url).orElse(mainUrl);
        int width = intermediate.map(Size::width).orElse(mainWidth);
        int height = intermediate.map(Size::height).orElse(mainHeight);
        int[] box = box(size, width, height, options);
        int[] fitted = ImageSrcset.constrain(width, height, box[0], box[1]);
        return Optional.of(new Source(url, fitted[0], fitted[1], intermediate.isPresent()));
    }

    /** {@code image_get_intermediate_size}: the stored size shown for {@code size}, if any. */
    private static Optional<Size> intermediate(AttachmentData a, ImageSize size, int mainWidth, int mainHeight) {
        if (size instanceof Named named) {
            return a.size(named.name());
        }
        Box box = (Box) size;
        Map<Long, Size> candidates = new LinkedHashMap<>();
        Size exact = null;
        for (Size stored : a.sizes()) {
            if (stored.width() == box.width() && stored.height() == box.height()) {
                exact = stored;
                break;
            }
            if (stored.width() >= box.width() && stored.height() >= box.height()) {
                boolean sameRatio = box.width() == 0 || box.height() == 0
                        ? ImageSrcset.matchesRatio(stored.width(), stored.height(), mainWidth, mainHeight)
                        : ImageSrcset.matchesRatio(stored.width(), stored.height(), box.width(), box.height());
                if (sameRatio) {
                    candidates.put((long) stored.width() * stored.height(), stored);
                }
            }
        }
        if (exact != null) {
            return Optional.of(exact);
        }
        Size smallest = null;
        long smallestArea = Long.MAX_VALUE;
        for (Map.Entry<Long, Size> candidate : candidates.entrySet()) {
            if (candidate.getKey() < smallestArea) {
                smallestArea = candidate.getKey();
                smallest = candidate.getValue();
            }
        }
        if (smallest != null) {
            return Optional.of(smallest);
        }
        Optional<Size> thumbnail = a.size("thumbnail");
        if (thumbnail.isPresent()
                && thumbnail.get().width() >= box.width()
                && thumbnail.get().width() >= box.height()) {
            return thumbnail;
        }
        return Optional.empty();
    }

    /** {@code image_constrain_size_for_editor} in the display context: the box a size is fitted into. */
    private static int[] box(ImageSize size, int width, int height, SizeOptions options) {
        if (size instanceof Box box) {
            return new int[] {box.width(), box.height()};
        }
        String name = ((Named) size).name();
        int contentWidth = options.contentWidth().orElse(0);
        return switch (name) {
            case "thumbnail" ->
                options.thumbnailWidth() == 0 && options.thumbnailHeight() == 0
                        ? new int[] {FALLBACK_THUMBNAIL_WIDTH, FALLBACK_THUMBNAIL_HEIGHT}
                        : new int[] {options.thumbnailWidth(), options.thumbnailHeight()};
            case "medium" -> new int[] {options.mediumWidth(), options.mediumHeight()};
            case "medium_large" ->
                new int[] {capped(options.mediumLargeWidth(), contentWidth), options.mediumLargeHeight()};
            case "large" -> new int[] {capped(options.largeWidth(), contentWidth), options.largeHeight()};
            default -> {
                ImageSizeDefinition registered = options.registered().get(name);
                yield registered != null
                        ? new int[] {registered.width(), registered.height()}
                        : new int[] {width, height};
            }
        };
    }

    private static int capped(int width, int contentWidth) {
        return contentWidth > 0 ? Math.min(contentWidth, width) : width;
    }

    /**
     * {@code wp_attachment_is_image}: the attachment has a stored file and its type starts with {@code image/}, or is
     * {@code import} with an image file extension, compared in its stored case ({@code x.JPG} is none).
     */
    static boolean isImage(AttachmentData a) {
        if (a.fileName().isEmpty()) {
            return false;
        }
        return a.mimeType().startsWith("image/")
                || (a.mimeType().equals("import") && IMAGE_EXTENSIONS.contains(storedExtension(a.fileName())));
    }

    /** The extension of a file name as stored (no case folding); empty without one. */
    static String storedExtension(String fileName) {
        String name = ImageSrcset.baseName(fileName);
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1);
    }

    /** The icon WordPress picks: by the file's extension, else by the top-level type, else {@code default}. */
    static String iconName(AttachmentData a) {
        String extension = extension(a.fileName());
        for (Map.Entry<String, List<String>> type : ICON_TYPES.entrySet()) {
            if (type.getValue().contains(extension)) {
                return type.getKey();
            }
        }
        String mime = a.mimeType();
        int slash = mime.indexOf('/');
        String top = slash < 0 ? mime : mime.substring(0, slash);
        return switch (top) {
            case "audio", "video", "text" -> top;
            default -> "default";
        };
    }

    /** The extension of a file name, in ASCII lower case; empty without one. */
    private static String extension(String fileName) {
        String name = ImageSrcset.baseName(fileName);
        int dot = name.lastIndexOf('.');
        if (dot < 0) {
            return "";
        }
        StringBuilder out = new StringBuilder(name.length() - dot - 1);
        for (int i = dot + 1; i < name.length(); i++) {
            char c = name.charAt(i);
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return out.toString();
    }

    /** Whether a {@code sizes} value already starts with {@code auto}: its first comma-separated item, trimmed. */
    static boolean startsWithAuto(String sizes) {
        int comma = sizes.indexOf(',');
        String first = comma < 0 ? sizes : sizes.substring(0, comma);
        int from = 0;
        int to = first.length();
        while (from < to && htmlSpace(first.charAt(from))) {
            from++;
        }
        while (to > from && htmlSpace(first.charAt(to - 1))) {
            to--;
        }
        if (to - from != 4) {
            return false;
        }
        for (int i = 0; i < 4; i++) {
            char c = first.charAt(from + i);
            char lower = c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
            if (lower != "auto".charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static boolean htmlSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r';
    }

    /** PHP's {@code empty()} of a string or a missing value. */
    private static boolean phpEmpty(String value) {
        return value == null || value.isEmpty() || value.equals("0");
    }

    /** PHP's trim: spaces, tabs, line feeds, carriage returns, NUL and vertical tabs off both ends. */
    private static String phpTrim(String text) {
        int from = 0;
        int to = text.length();
        while (from < to && trimmed(text.charAt(from))) {
            from++;
        }
        while (to > from && trimmed(text.charAt(to - 1))) {
            to--;
        }
        return text.substring(from, to);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u0000' || c == '\u000B';
    }

    /** WordPress's file-type icon table ({@code wp_get_ext_types}), without the image type, which has no icon. */
    private static Map<String, List<String>> iconTypes() {
        Map<String, List<String>> types = new LinkedHashMap<>();
        types.put(
                "audio",
                List.of(
                        "aac", "ac3", "aif", "aiff", "flac", "m3a", "m4a", "m4b", "mka", "mp1", "mp2", "mp3", "ogg",
                        "oga", "ram", "wav", "wma"));
        types.put(
                "video",
                List.of(
                        "3g2", "3gp", "3gpp", "asf", "avi", "divx", "dv", "flv", "m4v", "mkv", "mov", "mp4", "mpeg",
                        "mpg", "mpv", "ogm", "ogv", "qt", "rm", "vob", "wmv"));
        types.put(
                "document",
                List.of(
                        "doc", "docx", "docm", "dotm", "odt", "pages", "pdf", "xps", "oxps", "rtf", "wp", "wpd", "psd",
                        "xcf"));
        types.put("spreadsheet", List.of("numbers", "ods", "xls", "xlsx", "xlsm", "xlsb"));
        types.put(
                "interactive",
                List.of("swf", "key", "ppt", "pptx", "pptm", "pps", "ppsx", "ppsm", "sldx", "sldm", "odp"));
        types.put("text", List.of("asc", "csv", "tsv", "txt"));
        types.put("archive", List.of("bz2", "cab", "dmg", "gz", "rar", "sea", "sit", "sqx", "tar", "tgz", "zip", "7z"));
        types.put("code", List.of("css", "htm", "html", "php", "js"));
        return Map.copyOf(types);
    }
}
