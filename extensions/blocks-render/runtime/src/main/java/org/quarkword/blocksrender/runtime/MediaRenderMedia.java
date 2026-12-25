package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.UserId;
import org.quarkword.media.ImageSizes;
import org.quarkword.media.Media;
import org.quarkword.media.MediaFeature;
import org.quarkword.media.MediaQuery;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.markup.AttachmentData;
import org.quarkword.media.markup.AttachmentImage;
import org.quarkword.media.markup.ImageDimensions;
import org.quarkword.media.markup.ImageSrcset;
import org.quarkword.posts.FeaturedImages;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostPasswords;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * The renderer's media access with the media module: the current site's attachments as stored (no capability is
 * checked, as WordPress's own lookups check none), their markup from the media module's markup API. Inside a render,
 * an attachment read by id is read once per request ({@link AttachmentMemo}), as WordPress's object cache keeps it. A
 * gallery's parent, when it must be visible, is read with the posts module's read rules for the current viewer. A site
 * whose media feature is off has no attachment here. Left out of an application without the media module.
 */
@ApplicationScoped
public class MediaRenderMedia implements RenderMedia {

    /** How many listed ids one query reads: far below every database's bind limit. */
    static final int ID_CHUNK = 1000;

    private final Media media;
    private final ImageSizes sizes;
    private final ThemeSupports theme;
    private final SiteContext site;
    private final Posts posts;
    private final LinkBuilder links;

    @Inject
    public MediaRenderMedia(
            Media media, ImageSizes sizes, ThemeSupports theme, SiteContext site, Posts posts, LinkBuilder links) {
        this.media = Objects.requireNonNull(media, "media");
        this.sizes = Objects.requireNonNull(sizes, "sizes");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.site = Objects.requireNonNull(site, "site");
        this.posts = Objects.requireNonNull(posts, "posts");
        this.links = Objects.requireNonNull(links, "links");
    }

    /** Attachments can be read unless the current site's media feature is off. */
    @Override
    public boolean present() {
        return site.features().isEnabled(MediaFeature.KEY);
    }

    @Override
    public Optional<AttachmentView> attachment(long id) {
        return snapshot(id).map(MediaRenderMedia::view);
    }

    @Override
    public Map<Long, AttachmentView> attachments(Collection<Long> ids) {
        Map<Long, AttachmentView> out = new LinkedHashMap<>();
        if (!present()) {
            return out;
        }
        List<PostId> wanted = new ArrayList<>();
        for (Long id : new LinkedHashSet<>(Objects.requireNonNull(ids, "ids"))) {
            if (id != null && id > 0) {
                wanted.add(PostId.of(id));
            }
        }
        if (wanted.isEmpty()) {
            return out;
        }
        AttachmentMemo memo = memo();
        if (memo == null) {
            for (MediaSnapshot snapshot : media.read(wanted)) {
                out.put(snapshot.post().id().value(), view(snapshot));
            }
            return out;
        }
        long siteId = site.siteId().value();
        List<PostId> unread =
                wanted.stream().filter(id -> !memo.holds(siteId, id.value())).toList();
        if (!unread.isEmpty()) {
            Map<Long, MediaSnapshot> read = new HashMap<>();
            for (MediaSnapshot snapshot : media.read(unread)) {
                read.put(snapshot.post().id().value(), snapshot);
            }
            for (PostId id : unread) {
                memo.put(siteId, id.value(), Optional.ofNullable(read.get(id.value())));
            }
        }
        for (PostId id : wanted) {
            memo.get(siteId, id.value(), Optional::empty).ifPresent(snapshot -> out.put(id.value(), view(snapshot)));
        }
        return out;
    }

    @Override
    public String attachmentImage(long id, ImageSize size, Map<String, String> attr, Map<String, String> loading) {
        Objects.requireNonNull(size, "size");
        Objects.requireNonNull(attr, "attr");
        Objects.requireNonNull(loading, "loading");
        return data(id).map(a -> AttachmentImage.tag(
                        a,
                        size(size),
                        attr,
                        loading,
                        AttachmentImage.SizeOptions.of(sizes.registered(), theme.contentWidth(), "")))
                .orElse("");
    }

    @Override
    public List<GalleryAttachment> galleryAttachments(GalleryQuery query) {
        Objects.requireNonNull(query, "query");
        List<MediaSnapshot> rows = rows(query, "image");
        List<GalleryAttachment> out = new ArrayList<>(rows.size());
        rows.forEach(snapshot -> out.add(galleryAttachment(snapshot)));
        return out;
    }

    @Override
    public Optional<ImageSource> imageSrc(long id, ImageSize size) {
        Objects.requireNonNull(size, "size");
        return data(id).flatMap(a -> imageSource(a, size));
    }

    @Override
    public List<MediaTrack> mediaTracks(GalleryQuery query, String type) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(type, "type");
        List<MediaSnapshot> rows = rows(query, type);
        List<MediaTrack> out = new ArrayList<>(rows.size());
        rows.forEach(snapshot -> out.add(track(snapshot)));
        return out;
    }

    /**
     * The attachments of status {@code inherit} whose type starts with {@code mimePrefix}, as the gallery query reads
     * them, at most the query's limit.
     */
    private List<MediaSnapshot> rows(GalleryQuery query, String mimePrefix) {
        if (!present()) {
            return List.of();
        }
        if (query.parentMustBeVisible()) {
            Optional<PostSnapshot> parent =
                    query.parent() > 0 ? posts.find(PostId.of(query.parent())) : Optional.empty();
            if (parent.isEmpty() || (PostPasswords.required(parent.get()) && !query.parentPasswordGiven())) {
                return List.of();
            }
        }
        List<MediaSnapshot> rows;
        if (query.include().isPresent() && !query.include().get().isEmpty()) {
            rows = listed(query.include().get(), query.order(), mimePrefix);
        } else if (query.include().isPresent()) {
            // an id list naming no id: every attachment of the type, one page of the site's posts_per_page
            MediaQuery.Builder builder = ofType(mimePrefix);
            query.limit().ifPresent(builder::perPage);
            query.order().forEach(order -> builder.orderBy(order.key(), order.ascending()));
            rows = media.query(builder.build()).items();
        } else {
            // without exclusions a limit is the query's page; with them it is applied once they are left out
            MediaQuery.Builder builder = ofType(mimePrefix)
                    .parent(query.parent())
                    .perPage(query.exclude().isEmpty() ? query.limit().orElse(-1) : -1);
            query.order().forEach(order -> builder.orderBy(order.key(), order.ascending()));
            Set<Long> excluded = new HashSet<>(query.exclude());
            rows = new ArrayList<>();
            for (MediaSnapshot snapshot : media.query(builder.build()).items()) {
                if (!excluded.contains(snapshot.post().id().value())) {
                    rows.add(snapshot);
                }
            }
        }
        int limit = query.limit().orElse(Integer.MAX_VALUE);
        return rows.size() > limit ? rows.subList(0, limit) : rows;
    }

    /** The attachments of status {@code inherit} whose type starts with {@code mimePrefix}, as stored, whoever asks. */
    private static MediaQuery.Builder ofType(String mimePrefix) {
        return MediaQuery.builder()
                .unfiltered(true)
                .statuses(List.of("inherit"))
                .mimeTypes(List.of(mimePrefix));
    }

    /**
     * The listed attachments, read {@value #ID_CHUNK} ids at a time (so a long list stays below every database's
     * bind limit) and ordered here: each key in turn, the list position for {@code POST_IN} (reversed when
     * descending), a shuffle for {@code RAND}, titles by their ASCII-lower-cased text; the keys that order nothing
     * here ({@code COMMENT_COUNT}, every attachment counting no comment, and the other lists' keys) tie.
     */
    private List<MediaSnapshot> listed(List<Long> ids, List<PostOrder> order, String mimePrefix) {
        List<MediaSnapshot> rows = new ArrayList<>();
        for (int from = 0; from < ids.size(); from += ID_CHUNK) {
            List<PostId> chunk = new ArrayList<>();
            for (long id : ids.subList(from, Math.min(ids.size(), from + ID_CHUNK))) {
                chunk.add(PostId.of(id));
            }
            rows.addAll(
                    media.query(ofType(mimePrefix).include(chunk).perPage(-1).build())
                            .items());
        }
        Map<Long, Integer> position = new HashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            position.putIfAbsent(ids.get(i), i);
        }
        Map<Long, Integer> random = new HashMap<>();
        if (order.stream().anyMatch(key -> key.key() == OrderKey.RAND)) {
            List<Long> shuffled = new ArrayList<>(position.keySet());
            Collections.shuffle(shuffled);
            for (int i = 0; i < shuffled.size(); i++) {
                random.put(shuffled.get(i), i);
            }
        }
        Comparator<MediaSnapshot> comparator = (x, y) -> 0;
        for (PostOrder key : order) {
            Comparator<MediaSnapshot> by = key.key() == OrderKey.RAND
                    ? Comparator.comparingInt(
                            s -> random.getOrDefault(s.post().id().value(), Integer.MAX_VALUE))
                    : by(key.key(), position);
            comparator = comparator.thenComparing(key.ascending() ? by : by.reversed());
        }
        rows.sort(comparator);
        return rows;
    }

    private static Comparator<MediaSnapshot> by(OrderKey key, Map<Long, Integer> position) {
        return switch (key) {
            case ID -> Comparator.comparingLong(s -> s.post().id().value());
            case MENU_ORDER -> Comparator.comparingInt(s -> s.post().menuOrder());
            case DATE ->
                Comparator.comparing(s -> s.post().publishedAt().orElse(s.post().modifiedAt()));
            case MODIFIED -> Comparator.comparing(s -> s.post().modifiedAt());
            case TITLE -> Comparator.comparing(s -> asciiLower(s.post().title()));
            case NAME -> Comparator.comparing(s -> s.post().slug());
            case AUTHOR ->
                Comparator.comparingLong(
                        s -> s.post().author().map(UserId::value).orElse(0L));
            case PARENT ->
                Comparator.comparingLong(
                        s -> s.post().parent().map(PostId::value).orElse(0L));
            case TYPE -> Comparator.comparing(s -> s.post().type());
            case POST_IN ->
                Comparator.comparingInt(s -> position.getOrDefault(s.post().id().value(), Integer.MAX_VALUE));
            default -> (x, y) -> 0;
        };
    }

    private static String asciiLower(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return out.toString();
    }

    @Override
    public Optional<String> attachmentPageLink(long id) {
        return snapshot(id).map(snapshot -> pageLink(links.post(snapshot.post())));
    }

    /**
     * An attachment page's link as WordPress's {@code get_attachment_link} writes it: built on {@code home_url()},
     * whose scheme is {@code https} when the request being rendered is secure.
     */
    static String pageLink(String link) {
        return SecureRendering.secure() ? UrlOptions.withScheme(link, true) : link;
    }

    /** The statuses WordPress's {@code get_children} reads: every status not excluded from searches. */
    private static final List<String> CHILD_STATUSES =
            List.of("inherit", "private", "publish", "future", "draft", "pending");

    @Override
    public Optional<String> firstChildOfType(long post, String mimePrefix) {
        Objects.requireNonNull(mimePrefix, "mimePrefix");
        if (post <= 0 || !present()) {
            return Optional.empty();
        }
        MediaQuery query = MediaQuery.builder()
                .unfiltered(true)
                .statuses(CHILD_STATUSES)
                .mimeTypes(List.of(mimePrefix))
                .parent(post)
                .orderBy(OrderKey.MENU_ORDER, true)
                .orderBy(OrderKey.ID, true)
                .perPage(1)
                .build();
        // an attachment without a file URL is none, as WordPress answers null for it
        return media.query(query).items().stream()
                .findFirst()
                .map(snapshot -> data(snapshot).fileUrl())
                .filter(url -> !url.isEmpty());
    }

    private GalleryAttachment galleryAttachment(MediaSnapshot snapshot) {
        AttachmentData data = data(snapshot);
        AttachmentImage.SizeOptions options =
                AttachmentImage.SizeOptions.of(sizes.registered(), theme.contentWidth(), "");
        return new GalleryAttachment() {
            @Override
            public long id() {
                return data.id();
            }

            @Override
            public String title() {
                return snapshot.post().title();
            }

            @Override
            public String caption() {
                return snapshot.post().excerpt();
            }

            @Override
            public OptionalInt width() {
                return data.width();
            }

            @Override
            public OptionalInt height() {
                return data.height();
            }

            @Override
            public String fileUrl() {
                return data.fileUrl() == null ? "" : data.fileUrl();
            }

            @Override
            public String fileName() {
                return withoutExtension(data.fileName());
            }

            @Override
            public String pageLink() {
                return MediaRenderMedia.pageLink(links.post(snapshot.post()));
            }

            @Override
            public String image(ImageSize size, Map<String, String> attr) {
                return AttachmentImage.tag(data, size(size), attr, Map.of(), options);
            }
        };
    }

    /** PHP's {@code pathinfo(name, PATHINFO_FILENAME)} of a base name: the part before its last dot. */
    static String withoutExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }

    private MediaTrack track(MediaSnapshot snapshot) {
        AttachmentData data = data(snapshot);
        ObjectNode metadata = snapshot.wordPressMetadata();
        ObjectNode meta = TrackFacts.meta(metadata);
        OptionalInt width = TrackFacts.dimension(metadata.get("width"));
        OptionalInt height = TrackFacts.dimension(metadata.get("height"));
        long thumbnail = FeaturedImages.of(snapshot.post());
        Optional<AttachmentData> featured = thumbnail > 0 ? data(thumbnail) : Optional.empty();
        Optional<ImageSource> image = featured.flatMap(a -> imageSource(a, new Named("full")));
        Optional<ImageSource> thumb = featured.flatMap(a -> imageSource(a, new Named("thumbnail")));
        String fileUrl = data.fileUrl() == null ? "" : data.fileUrl();
        String link = TrackFacts.link(fileUrl, snapshot.post().title(), data.fileName());
        return new MediaTrack() {
            @Override
            public long id() {
                return data.id();
            }

            @Override
            public String title() {
                return snapshot.post().title();
            }

            @Override
            public String caption() {
                return snapshot.post().excerpt();
            }

            @Override
            public String description() {
                return snapshot.post().content();
            }

            @Override
            public String fileUrl() {
                return fileUrl;
            }

            @Override
            public String mimeType() {
                return snapshot.mimeType();
            }

            @Override
            public ObjectNode meta() {
                return meta.deepCopy();
            }

            @Override
            public boolean hasMetadata() {
                return !metadata.isEmpty();
            }

            @Override
            public OptionalInt width() {
                return width;
            }

            @Override
            public OptionalInt height() {
                return height;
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
                return link;
            }
        };
    }

    /** {@code wp_get_attachment_image_src(a, size)} without the icon. */
    private Optional<ImageSource> imageSource(AttachmentData a, ImageSize size) {
        AttachmentImage.SizeOptions options =
                AttachmentImage.SizeOptions.of(sizes.registered(), theme.contentWidth(), "");
        return AttachmentImage.source(a, size(size), false, options)
                .map(source -> new ImageSource(source.url(), source.width(), source.height()));
    }

    private Optional<MediaSnapshot> snapshot(long id) {
        if (id <= 0 || !present()) {
            return Optional.empty();
        }
        AttachmentMemo memo = memo();
        if (memo == null) {
            return media.read(PostId.of(id));
        }
        return memo.get(site.siteId().value(), id, () -> media.read(PostId.of(id)));
    }

    /** The request's attachment reads: a slot of the running render's scope; none outside a render. */
    private static AttachmentMemo memo() {
        RequestRenderScope scope = ScopeAccess.currentImplOrNull();
        return scope == null ? null : scope.slot(AttachmentMemo.class, AttachmentMemo::new);
    }

    private Optional<AttachmentData> data(long id) {
        return snapshot(id).map(MediaRenderMedia::data);
    }

    /**
     * The attachment with its stored file's URL, else its guid, as WordPress's attachment URL falls back; with
     * {@code https} in place of {@code http} when the request being rendered is secure.
     */
    static AttachmentData data(MediaSnapshot snapshot) {
        String fileUrl = snapshot.attachedFile().isEmpty() ? snapshot.post().guid() : snapshot.url();
        AttachmentData data = AttachmentData.of(snapshot, fileUrl, false);
        return SecureRendering.secure() ? data.withHttps(SecureRendering.requestHost()) : data;
    }

    /** The content filters' view of a stored attachment, its dimensions read from its WordPress metadata. */
    static AttachmentView view(MediaSnapshot snapshot) {
        ObjectNode metadata = snapshot.wordPressMetadata();
        return view(
                data(snapshot),
                TrackFacts.dimension(metadata.get("width")),
                TrackFacts.dimension(metadata.get("height")));
    }

    /** The content filters' view of an attachment's markup data, with the dimensions its markup data holds. */
    static AttachmentView view(AttachmentData a) {
        return view(a, a.width(), a.height());
    }

    /**
     * The content filters' view of an attachment's markup data, with {@code width} and {@code height} as its metadata
     * stores them.
     */
    static AttachmentView view(AttachmentData a, OptionalInt width, OptionalInt height) {
        return new AttachmentView() {
            @Override
            public long id() {
                return a.id();
            }

            @Override
            public boolean hasSizes() {
                return !a.sizes().isEmpty();
            }

            @Override
            public boolean editMismatch(String src) {
                return ImageSrcset.srcLacksEditMarker(a, src);
            }

            @Override
            public Optional<int[]> dimensionsForSrc(String src) {
                return ImageDimensions.fromSrc(a, src);
            }

            @Override
            public Optional<String> srcset(String src, long width, long height) {
                return ImageSrcset.srcset(a, src, width, height);
            }

            @Override
            public Optional<String> sizesFor(long width) {
                return ImageSrcset.sizes(width);
            }

            @Override
            public Optional<String> fileUrl() {
                return a.hasUrl() ? Optional.of(a.fileUrl()) : Optional.empty();
            }

            @Override
            public OptionalInt width() {
                return width;
            }

            @Override
            public OptionalInt height() {
                return height;
            }

            @Override
            public String alt() {
                return a.alt();
            }

            @Override
            public String mimeType() {
                return a.mimeType();
            }
        };
    }

    /**
     * The media module's size for this module's. Each branch returns on its own: a switch expression joins the
     * branches' types, and computing that join's stack frame loads the media module's classes when Quarkus rewrites
     * this class, which fails in an application without the module.
     */
    static AttachmentImage.ImageSize size(ImageSize size) {
        switch (size) {
            case Named named -> {
                return new AttachmentImage.Named(named.name());
            }
            case Box box -> {
                return new AttachmentImage.Box(box.width(), box.height());
            }
        }
    }
}
