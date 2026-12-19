package org.quarkword.testing.wprenderparity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.quarkword.testing.wprestparity.MediaFixtures;

/**
 * One site's content, built once on each side: through WordPress's own APIs on the WordPress side and through
 * QuarkWord's on the other. The two sites must hold the same content, so the format names only what both can build:
 * custom post types and taxonomies, users (one may be deleted), terms, posts of the core and custom types (posts,
 * pages, synced patterns, navigation posts, templates and template parts), attachments uploaded from
 * {@link MediaFixtures} files (images, a PDF, audio and video), classic navigation menus, options, the permalink
 * structure, the time zone, and block patterns and post meta keys registered on every request. A post's sticky flag,
 * password, format and featured image are fields of the post.
 *
 * <p>Every object has a {@code ref}, a name unique across the whole file. Posts, attachments and menu items carry an
 * explicit {@code id} from {@value #FIRST_ID} to {@value #LAST_ID} (WordPress's {@code import_id}, QuarkWord's import
 * id), so their ids are equal on both sides. Users and terms get ids each side assigns; the render output names them
 * through {@link RenderNormalizer}. Each side keeps the ids of each kind in a range of its own, apart from the other
 * side's, so that an id of one kind printed where another kind belongs names no ref and stays visible:
 *
 * <ul>
 *   <li>WordPress: users from {@value #WORDPRESS_FIRST_USER_ID} (the install's administrator included), terms
 *       ({@code wp_terms}) from {@value #WORDPRESS_FIRST_TERM_ID}, term taxonomy ids ({@code wp_term_taxonomy}) from
 *       {@value #WORDPRESS_FIRST_TERM_TAXONOMY_ID}, so a term taxonomy id never equals its term id;
 *   <li>QuarkWord: users from {@value #QUARKWORD_FIRST_USER_ID}, terms from {@value #QUARKWORD_FIRST_TERM_ID}, and any
 *       separate term taxonomy id from {@value #QUARKWORD_FIRST_TERM_TAXONOMY_ID}.
 * </ul>
 *
 * <p>Text that must hold an id (post titles, content, excerpts and meta, options, menu item URLs, and the URL, query,
 * cookies, markup, options and written posts of a {@link RenderCase}) writes {@code {id:<ref>}}, which each side
 * replaces with its own id through {@link #resolveIds(String, Map)} before it writes or requests anything.
 *
 * <p>Rules both sides follow:
 *
 * <ul>
 *   <li>The custom post types and taxonomies are registered before anything is written, and on every request.
 *   <li>The first user is the one the site is installed with and must be an administrator; posts and attachments
 *       without an {@code authorRef} belong to it ({@code "authorRef": null} means no author). A {@code deleted} user
 *       is not created: each side gives it an id in its user range that no user has, and writes that id as the author
 *       of the user's posts, as a user deleted without reassigning its posts leaves them.
 *   <li>A category with the slug {@code uncategorized} is the install's default category: it is updated, not
 *       created.
 *   <li>Every post and attachment is created with comments and pings closed ({@value #COMMENT_STATUS}); WordPress's
 *       {@code default_comment_status} and {@code default_ping_status} are set to closed before any content is
 *       written.
 *   <li>Content is stored as an administrator stores it (unfiltered HTML).
 *   <li>Options are written with WordPress's {@code update_option} (and the same save filters on QuarkWord's side),
 *       after the users, terms and posts exist.
 * </ul>
 */
public record RenderFixtures(
        List<User> users,
        List<Term> terms,
        List<Post> posts,
        List<Attachment> attachments,
        List<NavMenu> navMenus,
        Map<String, JsonNode> options,
        String permalinkStructure,
        String timezone,
        List<PostType> postTypes,
        List<Taxonomy> taxonomies,
        List<Pattern> patterns,
        List<MetaKey> metaKeys) {

    /** The smallest explicit post id: WordPress's install creates posts below it, which both sides delete. */
    public static final long FIRST_ID = 1001;
    /** The largest explicit post id, below every term id range. */
    public static final long LAST_ID = 1999;

    public static final long WORDPRESS_FIRST_USER_ID = 501;
    public static final long WORDPRESS_FIRST_TERM_ID = 2001;
    public static final long WORDPRESS_FIRST_TERM_TAXONOMY_ID = 3001;
    public static final long QUARKWORD_FIRST_USER_ID = 601;
    public static final long QUARKWORD_FIRST_TERM_ID = 4001;
    public static final long QUARKWORD_FIRST_TERM_TAXONOMY_ID = 5001;

    /** The value types a fixture meta key may have: the scalar types of a registered meta key. */
    public static final List<String> META_TYPES = List.of("string", "boolean", "integer", "number");

    /** The comment and ping status of every post and attachment, and the site's defaults for both. */
    public static final String COMMENT_STATUS = "closed";

    public static final Set<String> ROLES = Set.of("administrator", "editor", "author", "contributor", "subscriber");
    /** The core taxonomies a fixture term may use (both for posts), besides its own custom taxonomies. */
    public static final Set<String> TAXONOMIES = Set.of("category", "post_tag");
    /** The core post types a fixture post may use, besides its own custom post types. */
    public static final Set<String> POST_TYPES =
            Set.of("post", "page", "wp_block", "wp_navigation", "wp_template", "wp_template_part");
    /** Names a custom post type or taxonomy may not take: WordPress's own. */
    public static final Set<String> RESERVED_NAMES = Set.of(
            "post",
            "page",
            "attachment",
            "revision",
            "nav_menu_item",
            "custom_css",
            "customize_changeset",
            "oembed_cache",
            "user_request",
            "wp_block",
            "wp_template",
            "wp_template_part",
            "wp_global_styles",
            "wp_navigation",
            "wp_font_family",
            "wp_font_face",
            "category",
            "post_tag",
            "nav_menu",
            "link_category",
            "post_format",
            "wp_theme",
            "wp_template_part_area",
            "wp_pattern_category");
    /** The ID3 frames an mp3 fixture may carry. */
    public static final Set<String> ID3_FRAMES =
            Set.of("title", "artist", "album", "year", "track_number", "genre", "composer", "band");

    public static final Set<String> STATUSES = Set.of("publish", "future", "draft", "pending", "private");
    public static final Set<String> FORMATS =
            Set.of("aside", "gallery", "link", "image", "quote", "status", "video", "audio", "chat");

    private static final DateTimeFormatter LOCAL =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
    private static final String PLACEHOLDER = "{id:";
    private static final String FIXTURES_DIR = "org/quarkword/testing/wprenderparity/fixtures/";

    /**
     * A custom post type, registered with these arguments. {@code rewrite} is the rewrite slug (the name when absent),
     * {@code hasArchive} the archive slug (no archive when absent).
     */
    public record PostType(
            String name,
            String label,
            boolean hierarchical,
            boolean isPublic,
            boolean showInRest,
            Optional<String> rewrite,
            Optional<String> hasArchive) {}

    /**
     * A custom taxonomy for the post types {@code objectTypes}, registered with these arguments. {@code rewrite} is the
     * rewrite slug (the name when absent).
     */
    public record Taxonomy(
            String name,
            String label,
            List<String> objectTypes,
            boolean hierarchical,
            boolean isPublic,
            boolean showInRest,
            Optional<String> rewrite) {}

    /**
     * A user. {@code email} may be empty; {@code firstName} and {@code lastName} are the user meta of those names. A
     * {@code deleted} user is not created; see the class comment.
     */
    public record User(
            String ref,
            String login,
            String role,
            String displayName,
            String email,
            String description,
            String firstName,
            String lastName,
            boolean deleted) {}

    /** A term of a core or custom taxonomy; only a hierarchical taxonomy's terms have a parent. */
    public record Term(
            String ref, String taxonomy, String name, String slug, String description, Optional<String> parentRef) {}

    /**
     * A post of a core type. {@code dateLocal} is the local date ({@code yyyy-MM-dd HH:mm:ss} in the site's time zone),
     * {@code modifiedLocal} a later modification date written after the post is saved. {@code slug} is the post name
     * (each side derives it from the title when absent). {@code termRefs} are categories and tags. {@code theme} names
     * the theme a template or template part belongs to (its {@code wp_theme} term), and {@code area} a template part's
     * area. {@code meta} values are written as given; a string value may hold placeholders. Comments and pings are
     * closed ({@link #COMMENT_STATUS}).
     */
    public record Post(
            String ref,
            long id,
            String type,
            String status,
            String title,
            String content,
            String excerpt,
            Optional<String> authorRef,
            String dateLocal,
            Optional<String> modifiedLocal,
            Optional<String> slug,
            Optional<String> password,
            Optional<String> parentRef,
            int menuOrder,
            List<String> termRefs,
            boolean sticky,
            Optional<String> format,
            Optional<String> thumbnailRef,
            Optional<String> theme,
            Optional<String> area,
            Map<String, JsonNode> meta) {}

    /**
     * An uploaded file. {@code fixture} names a {@link MediaFixtures} file: {@code jpeg:<w>x<h>}, {@code png:<w>x<h>},
     * {@code gif:<w>x<h>}, {@code pdf}, {@code mp3} (one second, with the ID3 frames of {@code tags}), {@code wav} (one
     * second) or {@code mp4:<w>x<h>} (one second). It is uploaded under {@code fileName} into the upload folder of
     * {@code dateLocal}'s year and month, with the title, alternative text, caption and description given, and with
     * comments and pings closed.
     */
    public record Attachment(
            String ref,
            long id,
            String fixture,
            String fileName,
            String title,
            String alt,
            String caption,
            String description,
            Optional<String> authorRef,
            Optional<String> parentRef,
            String dateLocal,
            Map<String, String> tags) {

        public Attachment {
            tags = Collections.unmodifiableMap(new LinkedHashMap<>(tags));
        }

        /**
         * The MIME type of the fixture's kind, as QuarkWord's side declares it on upload: {@code image/jpeg}, {@code
         * image/png}, {@code image/gif}, {@code audio/mpeg}, {@code audio/wav}, {@code video/mp4}, else {@code
         * application/pdf}.
         */
        public String mimeType() {
            return switch (kind()) {
                case "jpeg" -> "image/jpeg";
                case "png" -> "image/png";
                case "gif" -> "image/gif";
                case "mp3" -> "audio/mpeg";
                case "wav" -> "audio/wav";
                case "mp4" -> "video/mp4";
                default -> "application/pdf";
            };
        }

        /** The image or video width, or 0. */
        public int width() {
            return size()[0];
        }

        /** The image or video height, or 0. */
        public int height() {
            return size()[1];
        }

        /** The file's bytes: the same on every machine and every call. */
        public byte[] bytes() {
            int[] size = size();
            return switch (kind()) {
                case "jpeg" -> MediaFixtures.jpeg(size[0], size[1]);
                case "png" -> MediaFixtures.png(size[0], size[1]);
                case "gif" -> MediaFixtures.gif(size[0], size[1], 1);
                case "mp3" -> MediaFixtures.mp3(tags, Optional.empty());
                case "wav" -> MediaFixtures.wav(1);
                case "mp4" -> MediaFixtures.mp4(size[0], size[1], 1);
                default -> MediaFixtures.pdf();
            };
        }

        private String kind() {
            int colon = fixture.indexOf(':');
            return colon < 0 ? fixture : fixture.substring(0, colon);
        }

        private int[] size() {
            int colon = fixture.indexOf(':');
            if (colon < 0) {
                return new int[] {0, 0};
            }
            String dims = fixture.substring(colon + 1);
            int x = dims.indexOf('x');
            return new int[] {Integer.parseInt(dims.substring(0, x)), Integer.parseInt(dims.substring(x + 1))};
        }

        String extension() {
            return switch (kind()) {
                case "jpeg" -> ".jpg";
                case "png" -> ".png";
                case "gif" -> ".gif";
                case "mp3" -> ".mp3";
                case "wav" -> ".wav";
                case "mp4" -> ".mp4";
                default -> ".pdf";
            };
        }
    }

    /**
     * A block pattern both sides register on every request, as {@code register_block_pattern} registers one: its
     * {@code name} ({@code <namespace>/<name>}), title and block markup. Patterns are registered before any post exists,
     * so their markup holds no id placeholder.
     */
    public record Pattern(String name, String title, String content) {}

    /**
     * A post meta key both sides register on every request, after the post types, as WordPress's
     * {@code register_meta('post', key, args)} registers one with these arguments ({@code object_subtype},
     * {@code type}, {@code single}, {@code show_in_rest} and, when present, {@code default}) and QuarkWord's
     * {@code MetaKeyProvider} with the same. {@code subtype} is a post type, or "" for every type. Registering a key
     * registers no value: values are a post's {@code meta}.
     */
    public record MetaKey(
            String key,
            String subtype,
            String type,
            boolean single,
            boolean showInRest,
            Optional<JsonNode> defaultValue) {}

    /** A classic navigation menu (a {@code nav_menu} term), assigned to the theme's {@code locations}. */
    public record NavMenu(String ref, String name, List<String> locations, List<MenuItem> items) {}

    /**
     * A menu item: a custom link ({@code url}) or a link to a post, page or term ({@code objectRef}). An empty title
     * takes the object's title, as WordPress does. Items are ordered as listed.
     */
    public record MenuItem(
            String ref,
            long id,
            String title,
            Optional<String> url,
            Optional<String> objectRef,
            Optional<String> parentRef) {}

    public RenderFixtures {
        users = List.copyOf(users);
        terms = List.copyOf(terms);
        posts = List.copyOf(posts);
        attachments = List.copyOf(attachments);
        navMenus = List.copyOf(navMenus);
        options = Collections.unmodifiableMap(new LinkedHashMap<>(options));
        postTypes = List.copyOf(postTypes);
        taxonomies = List.copyOf(taxonomies);
        patterns = List.copyOf(patterns);
        metaKeys = List.copyOf(metaKeys);
    }

    /**
     * Loads a fixture file from the class path: a bare name ({@code base}) is a file of this module's
     * {@code fixtures/} folder, anything with a slash a resource path.
     */
    public static RenderFixtures load(String resource) {
        String path = resource.contains("/") ? resource : FIXTURES_DIR + resource + ".json";
        return parse(FixtureJson.resource(path), path);
    }

    /** Reads and checks a fixture file's text; {@code source} names it in errors. */
    public static RenderFixtures parse(String json, String source) {
        FixtureJson root = FixtureJson.object(FixtureJson.parse(json, source), source);
        List<PostType> postTypes = new ArrayList<>();
        for (FixtureJson t : root.objects("postTypes")) {
            String name = t.text("name");
            postTypes.add(new PostType(
                    name,
                    t.text("label", name),
                    t.bool("hierarchical", false),
                    t.bool("public", true),
                    t.bool("showInRest", true),
                    t.optText("rewrite"),
                    t.optText("hasArchive")));
            t.end();
        }
        List<Taxonomy> taxonomies = new ArrayList<>();
        for (FixtureJson t : root.objects("taxonomies")) {
            String name = t.text("name");
            taxonomies.add(new Taxonomy(
                    name,
                    t.text("label", name),
                    t.texts("objectTypes"),
                    t.bool("hierarchical", false),
                    t.bool("public", true),
                    t.bool("showInRest", true),
                    t.optText("rewrite")));
            t.end();
        }
        List<User> users = new ArrayList<>();
        for (FixtureJson u : root.objects("users")) {
            users.add(new User(
                    u.text("ref"),
                    u.text("login"),
                    u.text("role"),
                    u.text("displayName"),
                    u.text("email", ""),
                    u.text("description", ""),
                    u.text("firstName", ""),
                    u.text("lastName", ""),
                    u.bool("deleted", false)));
            u.end();
        }
        if (users.isEmpty()) {
            throw FixtureJson.fail(source, "needs at least one user, the administrator the site is installed with");
        }
        String admin = users.get(0).ref();
        List<Term> terms = new ArrayList<>();
        for (FixtureJson t : root.objects("terms")) {
            terms.add(new Term(
                    t.text("ref"),
                    t.text("taxonomy"),
                    t.text("name"),
                    t.text("slug"),
                    t.text("description", ""),
                    t.optText("parentRef")));
            t.end();
        }
        List<Post> posts = new ArrayList<>();
        for (FixtureJson p : root.objects("posts")) {
            posts.add(readPost(p, admin));
        }
        List<Attachment> attachments = new ArrayList<>();
        for (FixtureJson a : root.objects("attachments")) {
            attachments.add(new Attachment(
                    a.text("ref"),
                    a.integer("id"),
                    a.text("fixture"),
                    a.text("fileName"),
                    a.text("title", ""),
                    a.text("alt", ""),
                    a.text("caption", ""),
                    a.text("description", ""),
                    author(a, admin),
                    a.optText("parentRef"),
                    a.text("dateLocal"),
                    a.strings("tags")));
            a.end();
        }
        List<NavMenu> menus = new ArrayList<>();
        for (FixtureJson m : root.objects("navMenus")) {
            List<MenuItem> items = new ArrayList<>();
            for (FixtureJson i : m.objects("items")) {
                items.add(new MenuItem(
                        i.text("ref"),
                        i.integer("id"),
                        i.text("title", ""),
                        i.optText("url"),
                        i.optText("objectRef"),
                        i.optText("parentRef")));
                i.end();
            }
            menus.add(new NavMenu(m.text("ref"), m.text("name"), m.texts("locations"), items));
            m.end();
        }
        List<Pattern> patterns = new ArrayList<>();
        Set<String> patternNames = new HashSet<>();
        for (FixtureJson p : root.objects("patterns")) {
            Pattern pattern = new Pattern(p.text("name"), p.text("title"), p.text("content"));
            checkPatternName(pattern.name(), p.where("name"));
            if (!patternNames.add(pattern.name())) {
                throw FixtureJson.fail(p.where("name"), pattern.name() + " is registered twice");
            }
            if (pattern.content().contains(PLACEHOLDER)) {
                throw FixtureJson.fail(
                        p.where("content"),
                        "no {id:<ref>} placeholder: patterns are registered before any post exists");
            }
            patterns.add(pattern);
            p.end();
        }
        Set<String> subtypes = new HashSet<>(POST_TYPES);
        postTypes.forEach(t -> subtypes.add(t.name()));
        subtypes.add("");
        List<MetaKey> metaKeys = new ArrayList<>();
        for (FixtureJson k : root.objects("metaKeys")) {
            MetaKey key = readMetaKey(k, subtypes);
            for (MetaKey other : metaKeys) {
                if (!other.key().equals(key.key())) {
                    continue;
                }
                if (other.subtype().equals(key.subtype())) {
                    throw FixtureJson.fail(
                            k.where("key"),
                            key.key() + " is registered twice for "
                                    + (key.subtype().isEmpty() ? "every type" : key.subtype()));
                }
                if (other.subtype().isEmpty() || key.subtype().isEmpty()) {
                    throw FixtureJson.fail(
                            k.where("key"),
                            key.key() + " is registered for every type and for "
                                    + (key.subtype().isEmpty() ? other.subtype() : key.subtype()));
                }
            }
            metaKeys.add(key);
        }
        RenderFixtures fixtures = new RenderFixtures(
                users,
                terms,
                posts,
                attachments,
                menus,
                root.values("options"),
                root.text("permalinkStructure"),
                root.text("timezone"),
                postTypes,
                taxonomies,
                patterns,
                metaKeys);
        root.end();
        fixtures.check(source);
        return fixtures;
    }

    /**
     * Reads one meta key: {@code key} (not empty and not {@code "0"}), and optionally {@code subtype} (one of
     * {@code subtypes}; "" for every type, the default), {@code type} (one of {@link #META_TYPES}; string),
     * {@code single} (false), {@code showInRest} (false) and {@code default} (a value of the key's type), WordPress's
     * defaults for {@code register_meta}.
     */
    private static MetaKey readMetaKey(FixtureJson k, Set<String> subtypes) {
        String key = k.text("key");
        if (key.isEmpty() || key.equals("0")) {
            throw k.failAt("key", "must not be empty or \"0\"");
        }
        String subtype = k.text("subtype", "");
        if (!subtypes.contains(subtype)) {
            throw k.failAt("subtype", "must be \"\" or a post type, not " + subtype);
        }
        String type = k.text("type", "string");
        if (!META_TYPES.contains(type)) {
            throw k.failAt("type", "must be one of " + String.join(", ", META_TYPES));
        }
        boolean single = k.bool("single", false);
        boolean showInRest = k.bool("showInRest", false);
        Optional<JsonNode> value = k.optValue("default");
        value.ifPresent(v -> {
            boolean typed = switch (type) {
                case "boolean" -> v.isBoolean();
                case "integer" -> v.isIntegralNumber() && v.canConvertToLong();
                case "number" -> v.isNumber();
                default -> v.isTextual();
            };
            if (!typed) {
                throw k.failAt(
                        "default",
                        switch (type) {
                            case "boolean" -> "must be true or false";
                            case "integer" -> "must be an integer";
                            case "number" -> "must be a number";
                            default -> "must be a string";
                        });
            }
        });
        k.end();
        return new MetaKey(key, subtype, type, single, showInRest, value);
    }

    /** Reads one post; posts without an author belong to {@code admin}. */
    static Post readPost(FixtureJson p, String admin) {
        Post post = new Post(
                p.text("ref"),
                p.integer("id"),
                p.text("type", "post"),
                p.text("status", "publish"),
                p.text("title", ""),
                p.text("content", ""),
                p.text("excerpt", ""),
                author(p, admin),
                p.text("dateLocal"),
                p.optText("modifiedLocal"),
                p.optText("slug"),
                p.optText("password"),
                p.optText("parentRef"),
                p.integer("menuOrder", 0),
                p.texts("termRefs"),
                p.bool("sticky", false),
                p.optText("format"),
                p.optText("thumbnailRef"),
                p.optText("theme"),
                p.optText("area"),
                p.values("meta"));
        p.end();
        return post;
    }

    private static Optional<String> author(FixtureJson o, String admin) {
        if (o.isExplicitNull("authorRef")) {
            o.optText("authorRef");
            return Optional.empty();
        }
        return Optional.of(o.text("authorRef", admin));
    }

    /** Every ref of the file, in file order: users, terms, posts, attachments, menus and their items. */
    public Set<String> refs() {
        Set<String> refs = new LinkedHashSet<>();
        users.forEach(u -> refs.add(u.ref()));
        terms.forEach(t -> refs.add(t.ref()));
        posts.forEach(p -> refs.add(p.ref()));
        attachments.forEach(a -> refs.add(a.ref()));
        for (NavMenu m : navMenus) {
            refs.add(m.ref());
            m.items().forEach(i -> refs.add(i.ref()));
        }
        return Collections.unmodifiableSet(refs);
    }

    /** The ids that are equal on both sides: posts, attachments and menu items, by ref. */
    public Map<String, Long> fixedIds() {
        Map<String, Long> ids = new LinkedHashMap<>();
        posts.forEach(p -> ids.put(p.ref(), p.id()));
        attachments.forEach(a -> ids.put(a.ref(), a.id()));
        navMenus.forEach(m -> m.items().forEach(i -> ids.put(i.ref(), i.id())));
        return Collections.unmodifiableMap(ids);
    }

    /** The refs whose ids each side assigns and the normaliser names as terms: categories, tags and menus. */
    public Set<String> termRefs() {
        Set<String> refs = new LinkedHashSet<>();
        terms.forEach(t -> refs.add(t.ref()));
        navMenus.forEach(m -> refs.add(m.ref()));
        return Collections.unmodifiableSet(refs);
    }

    /** The refs of users. */
    public Set<String> userRefs() {
        Set<String> refs = new LinkedHashSet<>();
        users.forEach(u -> refs.add(u.ref()));
        return Collections.unmodifiableSet(refs);
    }

    /**
     * The user of the fixture set whose ref is {@code ref}.
     *
     * @throws IllegalArgumentException when no user of the set has that ref
     */
    public User user(String ref) {
        return users.stream().filter(u -> u.ref().equals(ref)).findFirst().orElseThrow(() -> missing(ref));
    }

    /**
     * The term of the fixture set whose ref is {@code ref}.
     *
     * @throws IllegalArgumentException when no term of the set has that ref
     */
    public Term term(String ref) {
        return terms.stream().filter(t -> t.ref().equals(ref)).findFirst().orElseThrow(() -> missing(ref));
    }

    /**
     * The post (not an attachment) of the fixture set whose ref is {@code ref}.
     *
     * @throws IllegalArgumentException when no post of the set has that ref
     */
    public Post post(String ref) {
        return posts.stream().filter(p -> p.ref().equals(ref)).findFirst().orElseThrow(() -> missing(ref));
    }

    /**
     * The attachment of the fixture set whose ref is {@code ref}.
     *
     * @throws IllegalArgumentException when no attachment of the set has that ref
     */
    public Attachment attachment(String ref) {
        return attachments.stream().filter(a -> a.ref().equals(ref)).findFirst().orElseThrow(() -> missing(ref));
    }

    private static IllegalArgumentException missing(String ref) {
        return new IllegalArgumentException("no fixture " + ref);
    }

    /**
     * Replaces every {@code {id:<ref>}} in {@code text} with the ref's id from {@code ids}. A ref missing from
     * {@code ids} is refused; text that only looks like a placeholder ({@code {id:}}, {@code {id: x}}, no closing
     * brace) is kept.
     */
    public static String resolveIds(String text, Map<String, Long> ids) {
        int at = text.indexOf(PLACEHOLDER);
        if (at < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        int from = 0;
        while (at >= 0) {
            int end = placeholderEnd(text, at);
            if (end < 0) {
                at = text.indexOf(PLACEHOLDER, at + 1);
                continue;
            }
            String ref = text.substring(at + PLACEHOLDER.length(), end);
            Long id = ids.get(ref);
            if (id == null) {
                throw new IllegalArgumentException("no id for {id:" + ref + "}");
            }
            out.append(text, from, at).append(id);
            from = end + 1;
            at = text.indexOf(PLACEHOLDER, from);
        }
        return out.append(text, from, text.length()).toString();
    }

    /**
     * Replaces placeholders in every string of {@code value}: a string that is exactly one placeholder becomes the id
     * as a JSON number, other strings have their placeholders replaced. Object keys are kept.
     */
    public static JsonNode resolveIds(JsonNode value, Map<String, Long> ids) {
        if (value.isTextual()) {
            String text = value.textValue();
            if (text.startsWith(PLACEHOLDER) && placeholderEnd(text, 0) == text.length() - 1) {
                return JsonNodeFactory.instance.numberNode(Long.parseLong(resolveIds(text, ids)));
            }
            return JsonNodeFactory.instance.textNode(resolveIds(text, ids));
        }
        if (value.isArray()) {
            ArrayNode out = JsonNodeFactory.instance.arrayNode();
            value.forEach(v -> out.add(resolveIds(v, ids)));
            return out;
        }
        if (value.isObject()) {
            ObjectNode out = JsonNodeFactory.instance.objectNode();
            for (Iterator<Map.Entry<String, JsonNode>> it = value.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> e = it.next();
                out.set(e.getKey(), resolveIds(e.getValue(), ids));
            }
            return out;
        }
        return value.deepCopy();
    }

    /** Each value of {@code values} with its placeholders replaced, in the same order. */
    public static Map<String, JsonNode> resolveAllIds(Map<String, JsonNode> values, Map<String, Long> ids) {
        Map<String, JsonNode> out = new LinkedHashMap<>();
        values.forEach((k, v) -> out.put(k, resolveIds(v, ids)));
        return Collections.unmodifiableMap(out);
    }

    /** The index of the closing brace of a well-formed placeholder at {@code at}, or -1. */
    private static int placeholderEnd(String text, int at) {
        int i = at + PLACEHOLDER.length();
        int start = i;
        while (i < text.length() && isRefChar(text.charAt(i))) {
            i++;
        }
        return i > start && i < text.length() && text.charAt(i) == '}' ? i : -1;
    }

    /** Checks that every placeholder in {@code text} names a known ref. */
    static void checkPlaceholders(String text, Set<String> refs, String where) {
        int at = text.indexOf(PLACEHOLDER);
        while (at >= 0) {
            int end = placeholderEnd(text, at);
            if (end >= 0) {
                String ref = text.substring(at + PLACEHOLDER.length(), end);
                if (!refs.contains(ref)) {
                    throw FixtureJson.fail(where, "{id:" + ref + "} names no fixture");
                }
            }
            at = text.indexOf(PLACEHOLDER, at + 1);
        }
    }

    static void checkPlaceholders(JsonNode value, Set<String> refs, String where) {
        if (value.isTextual()) {
            checkPlaceholders(value.textValue(), refs, where);
        } else if (value.isContainerNode()) {
            value.forEach(v -> checkPlaceholders(v, refs, where));
        }
    }

    static boolean isRefChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-';
    }

    static void checkRef(String ref, String where) {
        boolean ok = !ref.isEmpty() && ref.length() <= 64 && ref.charAt(0) >= 'a' && ref.charAt(0) <= 'z';
        for (int i = 0; ok && i < ref.length(); i++) {
            ok = isRefChar(ref.charAt(i));
        }
        if (!ok) {
            throw FixtureJson.fail(
                    where, "ref " + ref + " must be 1 to 64 of a-z, 0-9, _ and -, starting with a letter");
        }
    }

    static void checkLocalDate(String value, String where) {
        try {
            LocalDateTime.parse(value, LOCAL);
        } catch (DateTimeParseException e) {
            throw FixtureJson.fail(where, value + " is not a date yyyy-MM-dd HH:mm:ss");
        }
    }

    static void checkPermalinkStructure(String value, String where) {
        if (!value.isEmpty() && !value.startsWith("/")) {
            throw FixtureJson.fail(where, "permalinkStructure must be empty (plain links) or start with /");
        }
    }

    /** Every ref of the file with its kind: user, term, post, attachment, menu or menu item. */
    Map<String, String> kinds() {
        Map<String, String> kinds = new HashMap<>();
        users.forEach(u -> kinds.put(u.ref(), "user"));
        terms.forEach(t -> kinds.put(t.ref(), "term"));
        posts.forEach(p -> kinds.put(p.ref(), "post"));
        attachments.forEach(a -> kinds.put(a.ref(), "attachment"));
        for (NavMenu m : navMenus) {
            kinds.put(m.ref(), "menu");
            m.items().forEach(i -> kinds.put(i.ref(), "menu item"));
        }
        return kinds;
    }

    /** The post types a post may have: the core ones and the custom ones. */
    public Set<String> allPostTypes() {
        Set<String> types = new LinkedHashSet<>(POST_TYPES);
        postTypes.forEach(t -> types.add(t.name()));
        return Collections.unmodifiableSet(types);
    }

    private Optional<Taxonomy> customTaxonomy(String name) {
        return taxonomies.stream().filter(t -> t.name().equals(name)).findFirst();
    }

    private boolean hierarchical(String taxonomy) {
        return taxonomy.equals("category")
                || customTaxonomy(taxonomy).map(Taxonomy::hierarchical).orElse(false);
    }

    /** Whether a term of {@code taxonomy} may be given to a post of {@code type}. */
    private boolean taxonomyFor(String taxonomy, String type) {
        if (TAXONOMIES.contains(taxonomy)) {
            return type.equals("post");
        }
        return customTaxonomy(taxonomy).map(t -> t.objectTypes().contains(type)).orElse(false);
    }

    private void check(String source) {
        Set<String> names = new HashSet<>();
        for (PostType t : postTypes) {
            String where = source + " post type " + t.name();
            checkName(t.name(), 20, where);
            if (!names.add(t.name())) {
                throw FixtureJson.fail(where, "registered twice");
            }
            t.rewrite().ifPresent(r -> checkSlug(r, where + " rewrite"));
            t.hasArchive().ifPresent(r -> checkSlug(r, where + " hasArchive"));
        }
        for (Taxonomy t : taxonomies) {
            String where = source + " taxonomy " + t.name();
            checkName(t.name(), 32, where);
            if (!names.add(t.name())) {
                throw FixtureJson.fail(where, "registered twice, or also a post type");
            }
            if (t.objectTypes().isEmpty() || !allPostTypes().containsAll(t.objectTypes())) {
                throw FixtureJson.fail(where, "objectTypes must name registered post types");
            }
            t.rewrite().ifPresent(r -> checkSlug(r, where + " rewrite"));
        }
        Map<String, String> kinds = new HashMap<>();
        Set<Long> ids = new HashSet<>();
        for (User u : users) {
            ref(kinds, u.ref(), "user", source + " user " + u.ref());
            if (!ROLES.contains(u.role())) {
                throw FixtureJson.fail(source + " user " + u.ref(), "unknown role " + u.role());
            }
        }
        if (!users.get(0).role().equals("administrator") || users.get(0).deleted()) {
            throw FixtureJson.fail(
                    source, "the first user installs the site and must be an administrator, not deleted");
        }
        for (Term t : terms) {
            ref(kinds, t.ref(), "term", source + " term " + t.ref());
            if (!TAXONOMIES.contains(t.taxonomy())
                    && customTaxonomy(t.taxonomy()).isEmpty()) {
                throw FixtureJson.fail(
                        source + " term " + t.ref(), "taxonomy must be category, post_tag or a custom taxonomy");
            }
        }
        for (Post p : posts) {
            ref(kinds, p.ref(), "post", source + " post " + p.ref());
            id(ids, p.id(), source + " post " + p.ref());
        }
        for (Attachment a : attachments) {
            ref(kinds, a.ref(), "attachment", source + " attachment " + a.ref());
            id(ids, a.id(), source + " attachment " + a.ref());
        }
        for (NavMenu m : navMenus) {
            ref(kinds, m.ref(), "menu", source + " menu " + m.ref());
            for (MenuItem i : m.items()) {
                ref(kinds, i.ref(), "menu item", source + " menu item " + i.ref());
                id(ids, i.id(), source + " menu item " + i.ref());
            }
        }
        Set<String> refs = kinds.keySet();
        for (Term t : terms) {
            String where = source + " term " + t.ref();
            if (t.parentRef().isPresent()) {
                String parent = t.parentRef().get();
                if (parent.equals(t.ref())) {
                    throw FixtureJson.fail(where, "parentRef names the term itself");
                }
                if (!"term".equals(kinds.get(parent))
                        || !term(parent).taxonomy().equals(t.taxonomy())
                        || !hierarchical(t.taxonomy())) {
                    throw FixtureJson.fail(
                            where, "parentRef must name a term of the same taxonomy, and the taxonomy be hierarchical");
                }
            }
        }
        Map<String, Optional<String>> termParents = new HashMap<>();
        terms.forEach(t -> termParents.put(t.ref(), t.parentRef()));
        noCycles(termParents, source);
        for (Post p : posts) {
            checkPost(p, kinds, source + " post " + p.ref());
        }
        Map<String, Optional<String>> postParents = new HashMap<>();
        posts.forEach(p -> postParents.put(p.ref(), p.parentRef()));
        noCycles(postParents, source);
        for (Attachment a : attachments) {
            String where = source + " attachment " + a.ref();
            checkFixture(a.fixture(), where + " fixture");
            String name = a.fileName();
            if (name.isEmpty() || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || !name.endsWith(a.extension())) {
                throw FixtureJson.fail(where, "fileName must be a plain file name ending in " + a.extension());
            }
            if (!a.tags().isEmpty()
                    && (!a.fixture().equals("mp3")
                            || !ID3_FRAMES.containsAll(a.tags().keySet()))) {
                throw FixtureJson.fail(where, "tags are ID3 frames " + new TreeSet<>(ID3_FRAMES) + " of an mp3");
            }
            a.authorRef().ifPresent(r -> kind(kinds, r, "user", where + " authorRef"));
            a.parentRef().ifPresent(r -> kind(kinds, r, "post", where + " parentRef"));
            checkLocalDate(a.dateLocal(), where + " dateLocal");
        }
        for (NavMenu m : navMenus) {
            Map<String, Optional<String>> parents = new HashMap<>();
            for (MenuItem i : m.items()) {
                String where = source + " menu item " + i.ref();
                if (i.url().isPresent() == i.objectRef().isPresent()) {
                    throw FixtureJson.fail(where, "needs exactly one of url or objectRef");
                }
                i.url().ifPresent(u -> checkPlaceholders(u, refs, where + " url"));
                if (i.objectRef().isPresent()) {
                    String kind = kinds.get(i.objectRef().get());
                    if (!"post".equals(kind) && !"term".equals(kind)) {
                        throw FixtureJson.fail(where, "objectRef must name a post or a term");
                    }
                }
                if (i.parentRef().isPresent()
                        && m.items().stream()
                                .noneMatch(o -> o.ref().equals(i.parentRef().get()))) {
                    throw FixtureJson.fail(where, "parentRef must name an item of the same menu");
                }
                parents.put(i.ref(), i.parentRef());
            }
            noCycles(parents, source);
        }
        options.forEach((k, v) -> checkPlaceholders(v, refs, source + " option " + k));
        checkPermalinkStructure(permalinkStructure, source + " permalinkStructure");
        if (timezone.isEmpty()) {
            throw FixtureJson.fail(source, "timezone must name a time zone (timezone_string)");
        }
    }

    /**
     * Checks one post against {@code kinds} (every ref with its kind; posts written by a case are added to it): its
     * type, status, dates, references, terms, flags and placeholders.
     */
    void checkPost(Post p, Map<String, String> kinds, String where) {
        if (!allPostTypes().contains(p.type())) {
            throw FixtureJson.fail(where, "type must be one of " + new TreeSet<>(allPostTypes()));
        }
        if (!STATUSES.contains(p.status())) {
            throw FixtureJson.fail(where, "status must be one of " + new TreeSet<>(STATUSES));
        }
        checkLocalDate(p.dateLocal(), where + " dateLocal");
        p.modifiedLocal().ifPresent(d -> checkLocalDate(d, where + " modifiedLocal"));
        p.authorRef().ifPresent(r -> kind(kinds, r, "user", where + " authorRef"));
        if (p.parentRef().isPresent()) {
            if (p.parentRef().get().equals(p.ref())) {
                throw FixtureJson.fail(where, "parentRef names the post itself");
            }
            kind(kinds, p.parentRef().get(), "post", where + " parentRef");
        }
        for (String term : p.termRefs()) {
            kind(kinds, term, "term", where + " termRefs");
            String taxonomy = terms.stream()
                    .filter(t -> t.ref().equals(term))
                    .findFirst()
                    .map(Term::taxonomy)
                    .orElse("");
            if (!taxonomyFor(taxonomy, p.type())) {
                throw FixtureJson.fail(where, "the term " + term + " (" + taxonomy + ") is not for " + p.type());
            }
        }
        if (p.sticky() && !p.type().equals("post")) {
            throw FixtureJson.fail(where, "only a post can be sticky");
        }
        if (p.format().isPresent()
                && (!p.type().equals("post") || !FORMATS.contains(p.format().get()))) {
            throw FixtureJson.fail(where, "format must be one of " + new TreeSet<>(FORMATS) + " on a post");
        }
        p.thumbnailRef().ifPresent(r -> kind(kinds, r, "attachment", where + " thumbnailRef"));
        boolean template = p.type().equals("wp_template") || p.type().equals("wp_template_part");
        if (template && (p.theme().isEmpty() || p.slug().isEmpty())) {
            throw FixtureJson.fail(where, "a template or template part needs a theme and a slug");
        }
        if (!template && p.theme().isPresent()) {
            throw FixtureJson.fail(where, "only templates and template parts have a theme");
        }
        if (p.area().isPresent() && !p.type().equals("wp_template_part")) {
            throw FixtureJson.fail(where, "only a template part has an area");
        }
        Set<String> refs = kinds.keySet();
        checkPlaceholders(p.title(), refs, where + " title");
        checkPlaceholders(p.content(), refs, where + " content");
        checkPlaceholders(p.excerpt(), refs, where + " excerpt");
        p.meta().forEach((k, v) -> checkPlaceholders(v, refs, where + " meta " + k));
    }

    private static void checkName(String name, int max, String where) {
        boolean ok = !name.isEmpty() && name.length() <= max && name.charAt(0) >= 'a' && name.charAt(0) <= 'z';
        for (int i = 0; ok && i < name.length(); i++) {
            char c = name.charAt(i);
            ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-';
        }
        if (!ok || RESERVED_NAMES.contains(name)) {
            throw FixtureJson.fail(
                    where, "name must be 1 to " + max + " of a-z, 0-9, _ and -, and not WordPress's own");
        }
    }

    /** A pattern name is {@code <namespace>/<name>}, each part of a-z, 0-9, {@code _} and {@code -}. */
    private static void checkPatternName(String name, String where) {
        int slash = name.indexOf('/');
        boolean ok = slash > 0 && slash < name.length() - 1 && name.indexOf('/', slash + 1) < 0;
        for (int i = 0; ok && i < name.length(); i++) {
            char c = name.charAt(i);
            ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '/';
        }
        if (!ok) {
            throw FixtureJson.fail(where, "must be <namespace>/<name>, each of a-z, 0-9, _ and -");
        }
    }

    private static void checkSlug(String slug, String where) {
        if (slug.isEmpty() || slug.startsWith("/") || slug.contains("..")) {
            throw FixtureJson.fail(where, "must be a relative slug");
        }
    }

    private static void ref(Map<String, String> kinds, String ref, String kind, String where) {
        checkRef(ref, where);
        if (kinds.putIfAbsent(ref, kind) != null) {
            throw FixtureJson.fail(where, "ref " + ref + " is used twice");
        }
    }

    static void id(Set<Long> ids, long id, String where) {
        if (id < FIRST_ID || id > LAST_ID) {
            throw FixtureJson.fail(where, "id must be from " + FIRST_ID + " to " + LAST_ID);
        }
        if (!ids.add(id)) {
            throw FixtureJson.fail(where, "id " + id + " is used twice");
        }
    }

    static void kind(Map<String, String> kinds, String ref, String kind, String where) {
        if (!kind.equals(kinds.get(ref))) {
            throw FixtureJson.fail(where, ref + " must name a " + kind);
        }
    }

    static void noCycles(Map<String, Optional<String>> parents, String source) {
        for (String start : parents.keySet()) {
            String at = start;
            for (int steps = 0; at != null; steps++) {
                if (steps > parents.size()) {
                    throw FixtureJson.fail(source, "parentRef cycle through " + start);
                }
                at = parents.getOrDefault(at, Optional.empty()).orElse(null);
            }
        }
    }

    private static void checkFixture(String fixture, String where) {
        if (fixture.equals("pdf") || fixture.equals("mp3") || fixture.equals("wav")) {
            return;
        }
        int colon = fixture.indexOf(':');
        String kind = colon < 0 ? fixture : fixture.substring(0, colon);
        boolean ok =
                colon > 0 && (kind.equals("jpeg") || kind.equals("png") || kind.equals("gif") || kind.equals("mp4"));
        if (ok) {
            String dims = fixture.substring(colon + 1);
            int x = dims.indexOf('x');
            ok = x > 0 && dimension(dims.substring(0, x)) && dimension(dims.substring(x + 1));
        }
        if (!ok) {
            throw FixtureJson.fail(
                    where,
                    fixture + " is not jpeg:<w>x<h>, png:<w>x<h>, gif:<w>x<h>, mp4:<w>x<h>, pdf, mp3 or wav"
                            + " (sides 1 to 10000)");
        }
    }

    private static boolean dimension(String digits) {
        if (digits.isEmpty() || digits.length() > 5 || digits.charAt(0) == '0') {
            return false;
        }
        for (int i = 0; i < digits.length(); i++) {
            if (digits.charAt(i) < '0' || digits.charAt(i) > '9') {
                return false;
            }
        }
        return Integer.parseInt(digits) <= 10_000;
    }
}
