package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.media.Crop;
import org.quarkword.media.ImageSizeDefinition;
import org.quarkword.media.markup.AttachmentData;
import org.quarkword.media.markup.AttachmentImage;
import org.quarkword.posts.PostOrder;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * A {@link RenderMedia} over the attachments of {@code render-fixtures.json} (CC section 0), as the php harness
 * primes them: the uploads under {@code http://example.org/wp-content/uploads}, the stored metadata in stored order,
 * the alternative text from {@code _wp_attachment_image_alt}. A case may replace an attachment's metadata. The size
 * options are WordPress's defaults (thumbnail 150x150, medium 300x300, medium_large 768x0, large 1024x1024, the
 * registered 1536x1536 and 2048x2048), with an optional content width. The markup goes through the media module's
 * API, as {@link MediaRenderMedia} sends it. Galleries read the fixture rows as the driver's query stand-in does
 *: the viewer is anonymous, a parent is visible when it is published without a password (or the query
 * says it was given), slugs are the
 * titles made into slugs, and attachment pages are plain links unless a permalink structure is set.
 */
final class FixtureRenderMedia implements RenderMedia {

    static final String UPLOADS = "http://example.org/wp-content/uploads";

    static final String ICONS = "http://example.org/wp-includes/images/media/";

    private static final Map<Long, JsonNode> ROWS = rows();

    private final Map<Long, JsonNode> metadata;
    private final OptionalInt contentWidth;
    private final Map<String, ImageSizeDefinition> registered;
    private final String permalinks;
    private final Map<Long, Long> thumbnails;

    private FixtureRenderMedia(
            Map<Long, JsonNode> metadata,
            OptionalInt contentWidth,
            Map<String, ImageSizeDefinition> registered,
            String permalinks) {
        this(metadata, contentWidth, registered, permalinks, Map.of());
    }

    private FixtureRenderMedia(
            Map<Long, JsonNode> metadata,
            OptionalInt contentWidth,
            Map<String, ImageSizeDefinition> registered,
            String permalinks,
            Map<Long, Long> thumbnails) {
        this.metadata = metadata;
        this.contentWidth = contentWidth;
        this.registered = registered;
        this.permalinks = permalinks;
        this.thumbnails = thumbnails;
    }

    /** These attachments' {@code _thumbnail_id} set (their own featured images, as a playlist track reads them). */
    FixtureRenderMedia withThumbnails(Map<Long, Long> set) {
        Map<Long, Long> all = new HashMap<>(thumbnails);
        all.putAll(set);
        return new FixtureRenderMedia(metadata, contentWidth, registered, permalinks, all);
    }

    /** The fixtures as stored, WordPress's default sizes, no content width. */
    static FixtureRenderMedia standard() {
        return new FixtureRenderMedia(Map.of(), OptionalInt.empty(), defaultSizes(), "");
    }

    /** These attachments' metadata replaced (a {@code null} or missing node: no metadata). */
    FixtureRenderMedia withMetadata(Map<Long, JsonNode> replaced) {
        Map<Long, JsonNode> all = new HashMap<>(metadata);
        all.putAll(replaced);
        return new FixtureRenderMedia(all, contentWidth, registered, permalinks, thumbnails);
    }

    FixtureRenderMedia withContentWidth(OptionalInt width) {
        return new FixtureRenderMedia(metadata, width, registered, permalinks, thumbnails);
    }

    /** The registered sizes replaced (the four built-in names stand for the site's size options). */
    FixtureRenderMedia withSizes(Map<String, ImageSizeDefinition> sizes) {
        return new FixtureRenderMedia(metadata, contentWidth, sizes, permalinks, thumbnails);
    }

    /** The permalink structure of attachment pages; only {@code ""} and {@code /%postname%/} are known. */
    FixtureRenderMedia withPermalinks(String structure) {
        if (!structure.isEmpty() && !structure.equals("/%postname%/")) {
            throw new IllegalArgumentException("no fixture permalinks for " + structure);
        }
        return new FixtureRenderMedia(metadata, contentWidth, registered, structure, thumbnails);
    }

    static Map<String, ImageSizeDefinition> defaultSizes() {
        Map<String, ImageSizeDefinition> sizes = new LinkedHashMap<>();
        sizes.put("thumbnail", new ImageSizeDefinition("thumbnail", 150, 150, Crop.none()));
        sizes.put("medium", new ImageSizeDefinition("medium", 300, 300, Crop.none()));
        sizes.put("medium_large", new ImageSizeDefinition("medium_large", 768, 0, Crop.none()));
        sizes.put("large", new ImageSizeDefinition("large", 1024, 1024, Crop.none()));
        sizes.put("1536x1536", new ImageSizeDefinition("1536x1536", 1536, 1536, Crop.none()));
        sizes.put("2048x2048", new ImageSizeDefinition("2048x2048", 2048, 2048, Crop.none()));
        return sizes;
    }

    AttachmentImage.SizeOptions sizeOptions() {
        return AttachmentImage.SizeOptions.of(registered, contentWidth, ICONS);
    }

    @Override
    public boolean present() {
        return true;
    }

    @Override
    public Optional<AttachmentView> attachment(long id) {
        return data(id).map(MediaRenderMedia::view);
    }

    @Override
    public Map<Long, AttachmentView> attachments(Collection<Long> ids) {
        Map<Long, AttachmentView> out = new LinkedHashMap<>();
        for (Long id : ids) {
            attachment(id).ifPresent(view -> out.put(id, view));
        }
        return out;
    }

    @Override
    public String attachmentImage(long id, ImageSize size, Map<String, String> attr, Map<String, String> loading) {
        return data(id).map(a -> AttachmentImage.tag(a, MediaRenderMedia.size(size), attr, loading, sizeOptions()))
                .orElse("");
    }

    @Override
    public List<GalleryAttachment> galleryAttachments(GalleryQuery query) {
        List<GalleryAttachment> out = new ArrayList<>();
        for (JsonNode row : rows(query, "image")) {
            AttachmentData a = data(row.get("ID").asLong()).orElseThrow();
            out.add(new GalleryAttachment() {
                @Override
                public long id() {
                    return a.id();
                }

                @Override
                public String title() {
                    return row.path("post_title").asText("");
                }

                @Override
                public String caption() {
                    return row.path("post_excerpt").asText("");
                }

                @Override
                public OptionalInt width() {
                    return a.width();
                }

                @Override
                public OptionalInt height() {
                    return a.height();
                }

                @Override
                public String fileUrl() {
                    return a.fileUrl();
                }

                @Override
                public String fileName() {
                    return MediaRenderMedia.withoutExtension(a.fileName());
                }

                @Override
                public String pageLink() {
                    return attachmentPageLink(a.id()).orElseThrow();
                }

                @Override
                public String image(ImageSize size, Map<String, String> attr) {
                    return attachmentImage(a.id(), size, attr, Map.of());
                }
            });
        }
        return out;
    }

    @Override
    public Optional<ImageSource> imageSrc(long id, ImageSize size) {
        return data(id).flatMap(a -> AttachmentImage.source(a, MediaRenderMedia.size(size), false, sizeOptions()))
                .map(source -> new ImageSource(source.url(), source.width(), source.height()));
    }

    /** The fixture tracks of the type, as {@link MediaRenderMedia} builds them from the stored rows. */
    @Override
    public List<MediaTrack> mediaTracks(GalleryQuery query, String type) {
        List<MediaTrack> out = new ArrayList<>();
        for (JsonNode row : rows(query, type)) {
            long id = row.get("ID").asLong();
            AttachmentData a = data(id).orElseThrow();
            JsonNode stored = metadata.containsKey(id)
                    ? metadata.get(id)
                    : row.path("meta").path("_wp_attachment_metadata").path(0);
            long thumbnail = thumbnails.getOrDefault(
                    id, row.path("meta").path("_thumbnail_id").path(0).asLong(0));
            Optional<ImageSource> image = imageSrc(thumbnail, new Named("full"));
            Optional<ImageSource> thumb = imageSrc(thumbnail, new Named("thumbnail"));
            out.add(new MediaTrack() {
                @Override
                public long id() {
                    return id;
                }

                @Override
                public String title() {
                    return row.path("post_title").asText("");
                }

                @Override
                public String caption() {
                    return row.path("post_excerpt").asText("");
                }

                @Override
                public String description() {
                    return row.path("post_content").asText("");
                }

                @Override
                public String fileUrl() {
                    return a.fileUrl();
                }

                @Override
                public String mimeType() {
                    return a.mimeType();
                }

                @Override
                public ObjectNode meta() {
                    return TrackFacts.meta(stored);
                }

                @Override
                public boolean hasMetadata() {
                    return !TrackFacts.phpEmpty(stored);
                }

                @Override
                public OptionalInt width() {
                    return TrackFacts.dimension(stored == null ? null : stored.get("width"));
                }

                @Override
                public OptionalInt height() {
                    return TrackFacts.dimension(stored == null ? null : stored.get("height"));
                }

                @Override
                public long thumbnailId() {
                    return thumbnail;
                }

                @Override
                public Optional<ImageSource> image() {
                    return image;
                }

                @Override
                public Optional<ImageSource> thumb() {
                    return thumb;
                }

                @Override
                public String link() {
                    return TrackFacts.link(a.fileUrl(), title(), a.fileName());
                }
            });
        }
        return out;
    }

    /** The fixture attachments a gallery-shaped query reads, of status {@code inherit} and the type prefix. */
    private List<JsonNode> rows(GalleryQuery query, String mimePrefix) {
        if (query.parentMustBeVisible()) {
            JsonNode parent = ROWS.get(query.parent());
            if (parent == null
                    || !"publish".equals(parent.path("post_status").asText("publish"))
                    || (!ShortcodeValues.phpEmpty(parent.path("post_password").asText(""))
                            && !query.parentPasswordGiven())) {
                return List.of();
            }
        }
        List<JsonNode> rows = new ArrayList<>();
        List<Long> include = query.include().orElse(List.of());
        for (JsonNode row : ROWS.values()) {
            long id = row.get("ID").asLong();
            if (query.include().isPresent()) {
                if (!include.isEmpty() && !include.contains(id)) {
                    continue;
                }
            } else if (row.path("post_parent").asLong(0) != query.parent()
                    || query.exclude().contains(id)) {
                continue;
            }
            if ("attachment".equals(row.path("post_type").asText())
                    && "inherit".equals(row.path("post_status").asText())
                    && row.path("post_mime_type").asText("").startsWith(mimePrefix + "/")) {
                rows.add(row);
            }
        }
        Comparator<JsonNode> order = (a, b) -> 0;
        for (PostOrder key : query.order()) {
            Comparator<JsonNode> by = switch (key.key()) {
                case ID -> Comparator.comparingLong(r -> r.get("ID").asLong());
                case MENU_ORDER ->
                    Comparator.comparingLong(r -> r.path("menu_order").asLong(0));
                case DATE, MODIFIED ->
                    Comparator.comparing(r -> r.path("post_date").asText(""));
                case TITLE ->
                    Comparator.comparing(r -> r.path("post_title").asText("").toLowerCase(Locale.ROOT));
                case NAME -> Comparator.comparing(FixtureRenderMedia::slug);
                case PARENT ->
                    Comparator.comparingLong(r -> r.path("post_parent").asLong(0));
                // the list keys without their list, and the comment count (none stored), order nothing
                case AUTHOR, TYPE, NAME_IN, PARENT_IN, COMMENT_COUNT -> (a, b) -> 0;
                case POST_IN ->
                    Comparator.comparingInt(r -> include.indexOf(r.get("ID").asLong()));
                default -> throw new IllegalArgumentException("no fixture order " + key);
            };
            order = order.thenComparing(key.ascending() ? by : by.reversed());
        }
        rows.sort(order);
        if (query.include().isPresent() && include.isEmpty() && rows.size() > 10) {
            rows = rows.subList(0, 10);
        }
        if (query.limit().isPresent() && rows.size() > query.limit().getAsInt()) {
            rows = rows.subList(0, query.limit().getAsInt());
        }
        return rows;
    }

    @Override
    public Optional<String> attachmentPageLink(long id) {
        JsonNode row = ROWS.get(id);
        if (row == null || !"attachment".equals(row.path("post_type").asText())) {
            return Optional.empty();
        }
        JsonNode parent = ROWS.get(row.path("post_parent").asLong(0));
        // an attachment takes its parent's status: a private parent's attachment has a plain link
        if (permalinks.isEmpty()
                || (parent != null
                        && !"publish".equals(parent.path("post_status").asText("publish")))) {
            return Optional.of(MediaRenderMedia.pageLink("http://example.org/?attachment_id=" + id));
        }
        String base = parent == null ? "http://example.org/" : "http://example.org/" + slug(parent) + "/";
        return Optional.of(MediaRenderMedia.pageLink(base + slug(row) + "/"));
    }

    /** The fixture attachments of {@code post} whose type starts with the prefix, by menu order then id. */
    @Override
    public Optional<String> firstChildOfType(long post, String mimePrefix) {
        return ROWS.values().stream()
                .filter(row -> "attachment".equals(row.path("post_type").asText()))
                .filter(row -> row.path("post_parent").asLong(0) == post && post > 0)
                .filter(row -> row.path("post_mime_type").asText("").startsWith(mimePrefix + "/"))
                .sorted(Comparator.comparingInt(
                                (JsonNode row) -> row.path("menu_order").asInt(0))
                        .thenComparingLong(row -> row.get("ID").asLong()))
                .findFirst()
                .flatMap(row -> data(row.get("ID").asLong()))
                .map(AttachmentData::fileUrl);
    }

    /** The fixture's slug: its {@code post_name}, else its title made into a slug (lower case, spaces to hyphens). */
    private static String slug(JsonNode row) {
        String name = row.path("post_name").asText("");
        return name.isEmpty()
                ? row.path("post_title").asText("").toLowerCase(Locale.ROOT).replace(' ', '-')
                : name;
    }

    /** The fixture attachment {@code id} as the markup reads it. */
    Optional<AttachmentData> data(long id) {
        JsonNode row = ROWS.get(id);
        if (row == null || !"attachment".equals(row.path("post_type").asText())) {
            return Optional.empty();
        }
        JsonNode meta = row.path("meta");
        String attached = meta.path("_wp_attached_file").path(0).asText("");
        JsonNode stored = metadata.containsKey(id)
                ? metadata.get(id)
                : meta.path("_wp_attachment_metadata").path(0);
        if (stored == null) {
            stored = MissingNode.getInstance();
        }
        String folder = attached.substring(0, attached.lastIndexOf('/') + 1);
        List<AttachmentData.Size> sizes = new ArrayList<>();
        stored.path("sizes").properties().forEach(entry -> {
            JsonNode size = entry.getValue();
            String file = size.path("file").asText("");
            sizes.add(new AttachmentData.Size(
                    entry.getKey(),
                    file,
                    size.path("width").asInt(0),
                    size.path("height").asInt(0),
                    size.path("mime-type").asText(""),
                    UPLOADS + "/" + folder + file));
        });
        String fileUrl = attached.isEmpty() ? row.path("guid").asText("") : UPLOADS + "/" + attached;
        return Optional.of(secure(new AttachmentData(
                id,
                row.path("post_mime_type").asText(""),
                fileUrl,
                row.path("post_title").asText(""),
                attached.substring(attached.lastIndexOf('/') + 1),
                meta.path("_wp_attachment_image_alt").path(0).asText(""),
                dimension(stored.get("width")),
                dimension(stored.get("height")),
                sizes,
                stored.path("file").isTextual() ? stored.get("file").textValue() : "",
                UPLOADS,
                Optional.ofNullable(stored.path("original_image").textValue()),
                "")));
    }

    /** As the application's media bean: {@code https} attachment URLs once the render scope is secure. */
    private static AttachmentData secure(AttachmentData data) {
        return SecureRendering.secure() ? data.withHttps(SecureRendering.requestHost()) : data;
    }

    private static OptionalInt dimension(JsonNode value) {
        return value != null && value.isIntegralNumber() && value.canConvertToInt()
                ? OptionalInt.of(value.intValue())
                : OptionalInt.empty();
    }

    private static Map<Long, JsonNode> rows() {
        try (InputStream stream = FixtureRenderMedia.class.getResourceAsStream("/render-fixtures.json")) {
            if (stream == null) {
                throw new IllegalStateException("missing test resource /render-fixtures.json");
            }
            Map<Long, JsonNode> rows = new HashMap<>();
            for (JsonNode row : OracleJson.MAPPER.readTree(stream).path("posts")) {
                rows.put(row.get("ID").asLong(), row);
            }
            return rows;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
