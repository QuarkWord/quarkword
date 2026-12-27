package org.quarkword.it.coreblocks;

import static io.restassured.RestAssured.given;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.restassured.response.Response;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockPatternRegistry;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.core.PostId;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.front.runtime.PostPassCookies;
import org.quarkword.front.runtime.PreviewViewer;
import org.quarkword.lib.wpthemejson.PhpArrays;
import org.quarkword.media.Media;
import org.quarkword.media.Upload;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.posts.FeaturedImages;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.posts.PreviewSessions;
import org.quarkword.security.Memberships;
import org.quarkword.security.NewUser;
import org.quarkword.security.RunAs;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;
import org.quarkword.security.runtime.ProfileProvisioning;
import org.quarkword.taxonomy.PostFormats;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermField;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;
import org.quarkword.testing.wprenderparity.RenderCase;
import org.quarkword.testing.wprenderparity.RenderFixtures;
import org.quarkword.testing.wprenderparity.RenderResult;
import org.quarkword.testing.wprenderparity.WordPressRenderSite;

/**
 * QuarkWord's side of the render parity comparison, in this test application on its own database. {@link #build}
 * makes the fixtures' site through QuarkWord's own APIs, as the WordPress side makes its site through WordPress's:
 * the options, the users (profiles as an import makes them, with their roles), the terms (the default category
 * replaced by the fixture's, in the term range), the posts with their kept ids (terms, sticky, format, meta), the
 * attachments uploaded from the same files, the featured images and the fixture options. A template or template part's
 * theme and a template part's area are its {@code wp_theme} and {@code wp_template_part_area} terms, named as the
 * fixture names them. The fixtures' block patterns are registered when the application starts
 * ({@link ItParityPatterns}, for the fixture set the run's profile names). Ids follow the harness's
 * ranges for this side: users from 601 and terms from 4001; posts and attachments keep their fixture ids, and posts
 * this side makes on its own are numbered from 100001. A post's modification date is the fixture's.
 *
 * <p>{@link #render} renders one case as one front-end request through the front end's own route. The case's writes
 * are made first; the request carries the case's cookies, the visitor's post-password cookie and, for a logged-in
 * case, the user's preview session cookie; the clock is pinned to the second WordPress's render started; the case's
 * option values are read in place of the stored ones (its own permalink structure among them, so the front end's
 * rewrite rules and links follow it for the request); and {@link ParityFrontRenderer} renders the markup once the
 * front end resolved the request, or, for a page case, the whole page through the active theme, with its status.
 * Afterwards every table is put back as the fixtures left it ({@link CaseSnapshot}),
 * and rows the request itself wrote are logged.
 *
 * <p>Not supported yet, and refused when a fixture asks for them: classic menus, and a case whose {@code $_GET}
 * differs from its URL's query. A user's description is imported with the user, through WordPress's save filter.
 */
@ApplicationScoped
@SiteScopedNativeSql
public class QuarkWordRenderSide {

    /** The site's address, the WordPress side's. */
    static final String HOME = WordPressRenderSite.HOME;

    /** The first id of the posts this side makes on its own, past every fixture id. */
    static final long FIRST_FREE_POST_ID = 100_001;

    /** The option that is the site record's public flag on this side. */
    static final String BLOG_PUBLIC = "blog_public";

    static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Logger LOG = Logger.getLogger(QuarkWordRenderSide.class);

    @Inject
    SiteScope siteScope;

    @Inject
    SystemIdentity system;

    @Inject
    RunAs runAs;

    @Inject
    SiteContext site;

    @Inject
    Options options;

    @Inject
    Posts posts;

    @Inject
    PostMeta postMeta;

    @Inject
    PostTypes postTypes;

    @Inject
    FeaturedImages featured;

    @Inject
    PostFormats formats;

    @Inject
    Terms terms;

    @Inject
    Taxonomies taxonomies;

    @Inject
    BlockPatternRegistry patterns;

    @Inject
    Memberships memberships;

    @Inject
    ProfileProvisioning profiles;

    @Inject
    Media media;

    @Inject
    PreviewSessions previewSessions;

    @Inject
    PostPassCookies passCookies;

    @Inject
    TestClock clock;

    @Inject
    RenderCaseState state;

    @Inject
    GlobalSettings globalSettings;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private SiteId siteId;
    private RenderFixtures fixtures;
    private CaseSnapshot snapshot;
    private final Map<String, Long> ids = new LinkedHashMap<>();
    private ZoneId zone;

    /** This side's id of every ref, after {@link #build}. */
    public Map<String, Long> ids() {
        return Map.copyOf(ids);
    }

    /**
     * Makes the fixtures' site on the main site, which must hold none of their posts yet. {@code imageSizes} tells
     * whether the WordPress side made image sizes (it makes none without GD): this side then makes them too, or not.
     */
    public Map<String, Long> build(RenderFixtures fixtures, boolean imageSizes) throws Exception {
        this.fixtures = fixtures;
        ids.clear();
        unsupported(fixtures);
        registeredPatterns(fixtures);
        siteId = asSystem(null, () -> site.siteId());
        for (RenderFixtures.PostType type : fixtures.postTypes()) {
            if (asSystem(() -> postTypes.find(type.name()).map(PostTypeDefinition::key))
                    .isEmpty()) {
                throw new IllegalStateException("the fixtures' post type " + type.name()
                        + " is not registered in the test application: declare it there with @PostType");
            }
        }
        for (RenderFixtures.Taxonomy taxonomy : fixtures.taxonomies()) {
            if (!asSystem(() -> taxonomies.find(taxonomy.name()).isPresent())) {
                throw new IllegalStateException("the fixtures' taxonomy " + taxonomy.name()
                        + " is not registered in the test application: declare it there with @Taxonomy");
            }
        }
        if (!fixtureIdsAreFree()) {
            throw new IllegalStateException("the site holds fixture posts already: the comparison runs on a fresh"
                    + " database, with one fixture set per application");
        }
        moveCounters(RenderFixtures.QUARKWORD_FIRST_USER_ID, RenderFixtures.QUARKWORD_FIRST_TERM_ID);
        identities();
        content(imageSizes);
        // keeping a fixture id moves the post counter; posts this side makes later stay past the fixture range
        moveCounters(0, 0);
        snapshot = new CaseSnapshot(dataSource);
        snapshot.take();
        return ids();
    }

    // ---- the site

    private void identities() throws Exception {
        asSystem(() -> {
            set("home", TextNode.valueOf(HOME));
            set("siteurl", TextNode.valueOf(HOME));
            set("blogname", TextNode.valueOf(WordPressRenderSite.SITE_TITLE));
            set("default_comment_status", TextNode.valueOf(RenderFixtures.COMMENT_STATUS));
            set("default_ping_status", TextNode.valueOf(RenderFixtures.COMMENT_STATUS));
            set("timezone_string", TextNode.valueOf(fixtures.timezone()));
            set("permalink_structure", TextNode.valueOf(fixtures.permalinkStructure()));
            return null;
        });
        zone = asSystem(() -> site.zone());
        List<String> deleted = new ArrayList<>();
        long last = 0;
        for (RenderFixtures.User user : fixtures.users()) {
            if (user.deleted()) {
                deleted.add(user.ref());
                continue;
            }
            UserProfile profile = asSystem(() -> profiles.provisionImported(
                    user.login(),
                    new NewUser(
                            user.login(),
                            Optional.of(user.email()).filter(e -> !e.isEmpty()),
                            user.displayName(),
                            Optional.of(user.firstName()).filter(n -> !n.isEmpty()),
                            Optional.of(user.lastName()).filter(n -> !n.isEmpty()),
                            Optional.empty(),
                            Set.of(),
                            user.description())));
            asSystem(() -> memberships.add(siteId, profile.id(), user.role()));
            ids.put(user.ref(), profile.id().value());
            last = Math.max(last, profile.id().value());
        }
        // a deleted user: the next ids after the users that exist, which no user has
        for (String ref : deleted) {
            ids.put(ref, ++last);
        }
        // terms are written by the administrator, as the content is; the default category is replaced by one in the
        // term range: the old one renamed, the new one made the default, then the old one deleted
        TermSnapshot fresh = asAdmin(() -> {
            long old = site.options().number("default_category", 0);
            terms.update(
                    TermId.of(old),
                    "category",
                    TermChanges.builder().slug("qw-install-default").build());
            TermSnapshot made = terms.create(
                    "category",
                    TermChanges.builder()
                            .name("Uncategorized")
                            .slug("uncategorized")
                            .build());
            set("default_category", JSON.getNodeFactory().numberNode(made.id().value()));
            terms.delete(TermId.of(old), "category");
            return made;
        });
        List<RenderFixtures.Term> pending = new ArrayList<>(fixtures.terms());
        while (!pending.isEmpty()) {
            List<RenderFixtures.Term> left = new ArrayList<>();
            for (RenderFixtures.Term term : pending) {
                if (term.parentRef().isPresent()
                        && !ids.containsKey(term.parentRef().get())) {
                    left.add(term);
                    continue;
                }
                TermChanges.Builder changes = TermChanges.builder()
                        .name(term.name())
                        .slug(term.slug())
                        .description(term.description());
                term.parentRef().ifPresent(parent -> changes.parent(ids.get(parent)));
                TermSnapshot made;
                if (term.taxonomy().equals("category") && term.slug().equals("uncategorized")) {
                    made = asAdmin(() -> terms.update(fresh.id(), "category", changes.build()));
                } else {
                    made = asAdmin(() -> terms.create(term.taxonomy(), changes.build()));
                }
                ids.put(term.ref(), made.id().value());
            }
            if (left.size() == pending.size()) {
                throw new IllegalStateException("term parents that are never created");
            }
            pending = left;
        }
    }

    private void content(boolean imageSizes) throws Exception {
        for (RenderFixtures.Post post : fixtures.posts()) {
            ids.put(post.ref(), post.id());
        }
        for (RenderFixtures.Attachment attachment : fixtures.attachments()) {
            ids.put(attachment.ref(), attachment.id());
        }
        for (RenderFixtures.Post post : fixtures.posts()) {
            savePost(post, false, false);
        }
        for (RenderFixtures.Attachment attachment : fixtures.attachments()) {
            upload(attachment, imageSizes);
        }
        for (RenderFixtures.Post post : fixtures.posts()) {
            if (post.thumbnailRef().isPresent()) {
                asAdmin(() -> featured.set(
                        PostId.of(post.id()), ids.get(post.thumbnailRef().get())));
            }
        }
        asAdmin(() -> {
            for (Map.Entry<String, JsonNode> option : fixtures.options().entrySet()) {
                set(option.getKey(), RenderFixtures.resolveIds(option.getValue(), ids));
            }
            for (String slug : RenderFixtures.FORMATS) {
                terms.findBy("post_format", TermField.SLUG, "post-format-" + slug)
                        .ifPresent(
                                term -> ids.put("post-format-" + slug, term.id().value()));
            }
            return null;
        });
        for (RenderFixtures.Post post : fixtures.posts()) {
            modified(post);
        }
    }

    /**
     * Saves a fixture post as the WordPress side's {@code qw_render_save_post} does: a new post keeps its id; a post
     * that {@code replace}s one keeps the replaced post's id and loses the terms, stickiness, format, meta and featured
     * image the replacement does not have.
     */
    private void savePost(RenderFixtures.Post post, boolean replace, boolean withThumbnail) throws Exception {
        PostChanges.Builder changes = PostChanges.builder()
                .type(post.type())
                .status(post.status())
                .title(RenderFixtures.resolveIds(post.title(), ids))
                .content(RenderFixtures.resolveIds(post.content(), ids))
                .excerpt(RenderFixtures.resolveIds(post.excerpt(), ids))
                .author(post.authorRef().map(ids::get).filter(this::userExists).orElse(0L))
                .date(LocalDateTime.parse(post.dateLocal(), LOCAL))
                .slug(post.slug().orElse(""))
                .password(post.password().orElse(""))
                .parent(post.parentRef().map(ids::get).orElse(0L))
                .menuOrder(post.menuOrder())
                .commentStatus(RenderFixtures.COMMENT_STATUS)
                .pingStatus(RenderFixtures.COMMENT_STATUS);
        PostId id = PostId.of(post.id());
        asAdmin(() -> {
            boolean wasSticky = replace && posts.stickyPosts().contains(id);
            if (replace) {
                posts.update(id, changes.editDate(true).build());
            } else {
                long made =
                        posts.create(changes.importId(post.id()).build()).id().value();
                if (made != post.id()) {
                    throw new IllegalStateException("post " + post.ref() + " was given the id " + made);
                }
            }
            Map<String, List<TermRef>> byTaxonomy = new LinkedHashMap<>();
            if (replace) {
                for (String taxonomy : taxonomiesOf(post.type())) {
                    byTaxonomy.put(taxonomy, new ArrayList<>());
                }
            }
            for (String ref : post.termRefs()) {
                byTaxonomy
                        .computeIfAbsent(fixtures.term(ref).taxonomy(), t -> new ArrayList<>())
                        .add(TermRef.id(ids.get(ref)));
            }
            byTaxonomy.forEach((taxonomy, refs) -> terms.setPostTerms(id, taxonomy, refs, false));
            if (post.sticky()) {
                posts.stick(id);
            } else if (replace && (post.type().equals("post") || wasSticky)) {
                // QuarkWord refuses to unstick a post of another type that is not sticky, which WordPress's
                // unstick_post leaves as it is; a replaced row that was sticky is unstuck whatever its new type
                posts.unstick(id);
            }
            if (post.format().isPresent()) {
                formats.set(id, post.format().get());
            } else if (replace && post.type().equals("post")) {
                formats.set(id, "standard");
            }
            templateTerms(id, post);
            if (replace) {
                for (String key : postMeta.all(id).keySet()) {
                    if (!post.meta().containsKey(key) && !key.startsWith("_")) {
                        postMeta.delete(id, key);
                    }
                }
            }
            return null;
        });
        // every key is written as the system, as WordPress's update_post_meta checks nothing (QuarkWord refuses a
        // protected key, one with a leading underscore, to every user)
        for (Map.Entry<String, JsonNode> meta : post.meta().entrySet()) {
            asSystem(() -> {
                postMeta.update(id, meta.getKey(), RenderFixtures.resolveIds(meta.getValue(), ids));
                return null;
            });
        }
        // after the meta, as the WordPress side: a featured image is set, and a replaced post without one loses its
        // thumbnail id, one its meta has just written included; a new post keeps a thumbnail id its meta wrote
        if (withThumbnail && post.thumbnailRef().isPresent()) {
            asAdmin(() -> featured.set(id, ids.get(post.thumbnailRef().get())));
        } else if (withThumbnail && replace) {
            asAdmin(() -> featured.set(id, 0L));
        }
    }

    /**
     * Writes a template or template part's theme and a template part's area as the WordPress side's
     * {@code wp_set_object_terms} of the name writes them: each replaces the post's terms of its taxonomy, the term
     * found by slug or name, or made. A post without a theme or area keeps the one it has. Runs as the caller.
     */
    void templateTerms(PostId id, RenderFixtures.Post post) {
        if (post.theme().isPresent()) {
            terms.setPostTerms(id, "wp_theme", List.of(TermRef.name(post.theme().get())), false);
        }
        if (post.area().isPresent()) {
            terms.setPostTerms(
                    id,
                    "wp_template_part_area",
                    List.of(TermRef.name(post.area().get())),
                    false);
        }
    }

    private List<String> taxonomiesOf(String type) {
        List<String> names = new ArrayList<>();
        if (type.equals("post")) {
            names.add("category");
            names.add("post_tag");
        }
        for (RenderFixtures.Taxonomy taxonomy : fixtures.taxonomies()) {
            if (taxonomy.objectTypes().contains(type)) {
                names.add(taxonomy.name());
            }
        }
        return names;
    }

    private boolean userExists(long id) {
        return fixtures.users().stream().anyMatch(user -> !user.deleted() && ids.get(user.ref()) == id);
    }

    /** Uploads an attachment's file as an import keeps it: its id, its month's folder, its date and its texts. */
    private void upload(RenderFixtures.Attachment attachment, boolean imageSizes) throws Exception {
        Path folder = Files.createDirectories(Path.of("target", "render-parity-files"));
        Path file = folder.resolve(attachment.id() + "-" + attachment.fileName());
        Files.write(file, attachment.bytes());
        LocalDateTime date = LocalDateTime.parse(attachment.dateLocal(), LOCAL);
        Upload.Builder upload = Upload.builder(attachment.fileName(), file)
                .declaredType(attachment.mimeType())
                .sideloaded()
                .importId(attachment.id())
                .folder(YearMonth.from(date))
                .date(date)
                .generateSubSizes(imageSizes)
                .commentStatus(RenderFixtures.COMMENT_STATUS)
                .pingStatus(RenderFixtures.COMMENT_STATUS);
        if (!attachment.title().isEmpty()) {
            upload.title(attachment.title());
        }
        if (!attachment.caption().isEmpty()) {
            upload.caption(attachment.caption());
        }
        if (!attachment.description().isEmpty()) {
            upload.description(attachment.description());
        }
        if (!attachment.alt().isEmpty()) {
            upload.altText(attachment.alt());
        }
        attachment.parentRef().ifPresent(parent -> upload.parent(PostId.of(ids.get(parent))));
        attachment
                .authorRef()
                .map(ids::get)
                .filter(this::userExists)
                .ifPresent(author -> upload.author(UserId.of(author)));
        // the upload commits on its own: it runs outside the scope's transaction
        long made = asAdmin(() -> QuarkusTransaction.suspendingExisting()
                .call(() -> media.upload(upload.build()).post().id().value()));
        if (made != attachment.id()) {
            throw new IllegalStateException("attachment " + attachment.ref() + " was given the id " + made);
        }
    }

    /**
     * The post's modification date, the fixture's (its modifiedLocal, else its date), as WordPress's side writes it.
     */
    private void modified(RenderFixtures.Post post) throws SQLException {
        Instant at = LocalDateTime.parse(post.modifiedLocal().orElse(post.dateLocal()), LOCAL)
                .atZone(zone)
                .toInstant();
        try (Connection connection = dataSource.getConnection();
                PreparedStatement update = connection.prepareStatement(
                        "update qw_post set modified_at = ? where site_id = ? and id = ?")) {
            // as the application binds it (UTC on both databases), not through java.sql.Timestamp, which MySQL's
            // driver writes in the JVM's own zone
            boolean mysql = connection
                    .getMetaData()
                    .getDatabaseProductName()
                    .toLowerCase()
                    .contains("mysql");
            update.setObject(1, mysql ? LocalDateTime.ofInstant(at, ZoneOffset.UTC) : at.atOffset(ZoneOffset.UTC));
            update.setLong(2, siteId.value());
            update.setLong(3, post.id());
            if (update.executeUpdate() != 1) {
                throw new IllegalStateException("no post " + post.id() + " to date");
            }
        }
    }

    /**
     * Moves the id counters: users to {@code users} and terms to {@code terms} when given (above 0), and posts past
     * every fixture id. The counters are moved only forward over rows that exist.
     */
    private void moveCounters(long users, long terms) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            boolean mysql = connection
                    .getMetaData()
                    .getDatabaseProductName()
                    .toLowerCase()
                    .contains("mysql");
            List<String> sql = new ArrayList<>();
            if (users > 0) {
                sql.add(restart(mysql, "qw_user_profile", users));
            }
            if (terms > 0) {
                sql.add(restart(mysql, "qw_term", terms));
            }
            sql.add(restart(mysql, "qw_post", FIRST_FREE_POST_ID));
            for (String one : sql) {
                statement.execute(one);
            }
        }
    }

    private static String restart(boolean mysql, String table, long next) {
        return mysql
                ? "alter table " + table + " auto_increment = " + next
                : "alter table " + table + " alter column id restart with " + next;
    }

    private boolean fixtureIdsAreFree() throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement count = connection.prepareStatement(
                        "select count(*) from qw_post where site_id = ? and id between ? and ?")) {
            count.setLong(1, siteId.value());
            count.setLong(2, RenderFixtures.FIRST_ID);
            count.setLong(3, RenderFixtures.LAST_ID);
            try (var rows = count.executeQuery()) {
                rows.next();
                return rows.getLong(1) == 0;
            }
        }
    }

    private static void unsupported(RenderFixtures fixtures) {
        if (!fixtures.navMenus().isEmpty()) {
            throw new UnsupportedOperationException("the QuarkWord side cannot make these fixtures yet: classic menus");
        }
    }

    /**
     * Refuses fixtures whose patterns the application did not register at start-up: {@link ItParityPatterns} registers
     * the patterns of the fixture set the run's profile names, and the registry is read once.
     */
    private void registeredPatterns(RenderFixtures fixtures) {
        for (RenderFixtures.Pattern pattern : fixtures.patterns()) {
            boolean same = patterns.find(pattern.name())
                    .filter(p ->
                            p.title().equals(pattern.title()) && p.content().equals(pattern.content()))
                    .isPresent();
            if (!same) {
                throw new IllegalStateException("the fixtures' pattern " + pattern.name()
                        + " is not registered as given in the test application: ItParityPatterns registers the"
                        + " patterns of the fixture set " + ItParityPatterns.FIXTURES_KEY + " names");
            }
        }
    }

    /**
     * Compares the global settings this application resolves for the site's theme with what WordPress's warm-up
     * request recorded for it: {@code wp_get_global_settings()}, {@code wp_get_global_styles()} and
     * {@code wp_theme_has_theme_json()}, each in the shape {@code json_encode} gives it, key order included. Fails
     * naming the first path that differs, with both values there.
     */
    public void compareSettings(WordPressRenderSite.GlobalSettingsDump dump) throws Exception {
        Objects.requireNonNull(dump, "dump");
        ObjectNode wordpress = JSON.createObjectNode();
        wordpress.set("settings", PhpArrays.canonical(dump.settings()));
        wordpress.set("styles", PhpArrays.canonical(dump.styles()));
        wordpress.put("themeHasThemeJson", dump.themeHasThemeJson());
        ObjectNode quarkword = asSystem(() -> {
            ObjectNode resolved = JSON.createObjectNode();
            resolved.set("settings", PhpArrays.canonical(globalSettings.settings()));
            resolved.set("styles", PhpArrays.canonical(globalSettings.styles()));
            resolved.put("themeHasThemeJson", globalSettings.themeHasThemeJson());
            return resolved;
        });
        Optional<String> difference = firstDifference("", wordpress, quarkword);
        if (difference.isPresent()) {
            throw new AssertionError("the resolved global settings differ from WordPress's at " + difference.get());
        }
    }

    /**
     * The first path where {@code quarkword} differs from {@code wordpress}, with both values there (an object's keys
     * compared in order, then its values); empty when they are equal.
     */
    static Optional<String> firstDifference(String path, JsonNode wordpress, JsonNode quarkword) {
        if (wordpress.isObject() && quarkword.isObject()) {
            List<String> left = new ArrayList<>();
            wordpress.fieldNames().forEachRemaining(left::add);
            List<String> right = new ArrayList<>();
            quarkword.fieldNames().forEachRemaining(right::add);
            for (String key : left) {
                String at = path.isEmpty() ? key : path + "." + key;
                if (!quarkword.has(key)) {
                    return Optional.of(at + ": WordPress " + wordpress.get(key) + ", QuarkWord nothing");
                }
                Optional<String> inner = firstDifference(at, wordpress.get(key), quarkword.get(key));
                if (inner.isPresent()) {
                    return inner;
                }
            }
            for (String key : right) {
                if (!wordpress.has(key)) {
                    String at = path.isEmpty() ? key : path + "." + key;
                    return Optional.of(at + ": WordPress nothing, QuarkWord " + quarkword.get(key));
                }
            }
            if (!left.equals(right)) {
                return Optional.of(path + ": keys in the order " + left + " in WordPress, " + right + " in QuarkWord");
            }
            return Optional.empty();
        }
        if (wordpress.isArray() && quarkword.isArray()) {
            int shared = Math.min(wordpress.size(), quarkword.size());
            for (int i = 0; i < shared; i++) {
                Optional<String> inner = firstDifference(path + "[" + i + "]", wordpress.get(i), quarkword.get(i));
                if (inner.isPresent()) {
                    return inner;
                }
            }
            if (wordpress.size() != quarkword.size()) {
                return Optional.of(
                        path + ": " + wordpress.size() + " items in WordPress, " + quarkword.size() + " in QuarkWord");
            }
            return Optional.empty();
        }
        if (wordpress.equals(quarkword)) {
            return Optional.empty();
        }
        return Optional.of(path + ": WordPress " + wordpress + ", QuarkWord " + quarkword);
    }

    // ---- one case

    /**
     * Renders {@code c} (its placeholders not yet replaced) on this side, with the clock at {@code renderedAt}, through
     * the application at {@code root}.
     */
    public RenderResult render(RenderCase c, long renderedAt, URL root) throws Exception {
        Map<String, Long> caseIds = new LinkedHashMap<>(ids);
        for (RenderFixtures.Post written : c.writes().posts()) {
            caseIds.putIfAbsent(written.ref(), written.id());
        }
        RenderCase resolved = c.resolveIds(caseIds);
        int query = resolved.url().indexOf('?');
        String urlQuery = query < 0 ? "" : resolved.url().substring(query + 1);
        if (resolved.get().isPresent() && !resolved.get().get().equals(urlQuery)) {
            throw new UnsupportedOperationException(
                    "case " + c.id() + ": the QuarkWord side reads $_GET from the request's own query");
        }
        refuseWritesWithStructure(resolved);
        Map<String, Long> saved = new LinkedHashMap<>(ids);
        try {
            ids.putAll(caseIds);
            write(resolved);
            JsonNode publicFlag = resolved.options().get(BLOG_PUBLIC);
            if (publicFlag != null) {
                sitePublic(Integer.parseInt(publicFlag.asText().strip()));
            }
            List<String> cookies = new ArrayList<>();
            resolved.cookies().forEach((name, value) -> cookies.add(name + "=" + value));
            if (resolved.postPassword().isPresent()) {
                cookies.add(passwordCookie(resolved.postPassword().get(), renderedAt));
            }
            if (resolved.asUser().isPresent()) {
                cookies.add(previewCookie(UserId.of(ids.get(resolved.asUser().get()))));
            }
            Map<String, Long> written = snapshot.differences();
            state.begin(new RenderCaseState.Active(resolved.markup(), resolved.mode(), caseOptions(resolved)));
            clock.pin(Instant.ofEpochSecond(renderedAt));
            Response answer;
            try {
                var request = given().baseUri(root.toString())
                        .urlEncodingEnabled(false)
                        .redirects()
                        .follow(false)
                        .header("Host", ParityFrontRenderer.HOST);
                if (!cookies.isEmpty()) {
                    request.header("Cookie", String.join("; ", cookies));
                }
                answer = request.get(resolved.url().substring(1));
            } finally {
                clock.release();
                state.end();
            }
            // the restore below would hide rows the request itself wrote: they are logged, so they stay visible
            Map<String, Long> after = snapshot.differences();
            if (!after.equals(written)) {
                LOG.warnf(
                        "case %s: the request itself changed rows (rows differing from the fixtures, per table: %s"
                                + " before the request, %s after)",
                        c.id(), written, after);
            }
            if (!"1".equals(answer.header(ParityFrontRenderer.MARK))) {
                throw new IllegalStateException("case " + c.id() + ": the front end answered " + answer.statusCode()
                        + " before rendering (" + answer.header("Location") + ")");
            }
            JsonNode out = JSON.readTree(answer.asByteArray());
            if (RenderCase.PAGE.equals(resolved.mode())) {
                return new RenderResult(
                        out.get("html").asText(),
                        List.of(),
                        List.of(),
                        List.of(),
                        JSON.createObjectNode(),
                        JSON.createObjectNode(),
                        "",
                        List.of(),
                        renderedAt,
                        out.get("mainQuery").asText(),
                        List.of(),
                        caseIds,
                        out.get("status").asInt());
            }
            return new RenderResult(
                    out.get("html").asText(),
                    strings(out.get("styles")),
                    strings(out.get("scripts")),
                    strings(out.get("scriptModules")),
                    out.get("interactivityState"),
                    out.get("interactivityConfig"),
                    out.get("supportCss").asText(),
                    strings(out.get("footer")),
                    renderedAt,
                    out.get("mainQuery").asText(),
                    List.of(),
                    caseIds);
        } finally {
            // the whole case rolled back, as WordPress's side rolls it back: its writes and whatever they or the
            // request made on their own (the site record's public flag included)
            snapshot.restore();
            ids.clear();
            ids.putAll(saved);
        }
    }

    /**
     * Refuses a case that writes posts or options and sets its own permalink structure: this side reads the structure
     * only once the writes are made, while WordPress's side reads it before, so a written post's slug could differ.
     */
    static void refuseWritesWithStructure(RenderCase c) {
        boolean writes = !c.writes().posts().isEmpty() || !c.writes().options().isEmpty();
        if (writes && c.permalinkStructure().isPresent()) {
            throw new UnsupportedOperationException("case " + c.id()
                    + ": a case that writes and sets its own permalink structure is not supported on the QuarkWord"
                    + " side yet");
        }
    }

    /**
     * The option values {@code c} reads in place of the stored ones: its own, then its permalink structure, when it has
     * one, as {@code permalink_structure} (read after the case's options, as the WordPress side's filter is added).
     */
    static Map<String, JsonNode> caseOptions(RenderCase c) {
        Map<String, JsonNode> options = new LinkedHashMap<>(c.options());
        c.permalinkStructure().ifPresent(structure -> {
            options.remove("permalink_structure");
            options.put("permalink_structure", TextNode.valueOf(structure));
        });
        return options;
    }

    /**
     * Sets the site record's public flag: WordPress's {@value #BLOG_PUBLIC} option is that flag in QuarkWord, not an
     * option, so a case that reads its own value (search engines discouraged) sets the record for the case, as
     * WordPress's side answers the option's reads with it; the case's snapshot restore puts the record back.
     */
    private void sitePublic(int flag) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement update =
                        connection.prepareStatement("update qw_site set public_flag = ? where id = ?")) {
            update.setShort(1, (short) flag);
            update.setLong(2, siteId.value());
            if (update.executeUpdate() != 1) {
                throw new IllegalStateException("no site " + siteId.value() + " to flag");
            }
        }
    }

    private void write(RenderCase c) throws Exception {
        for (RenderFixtures.Post post : c.writes().posts()) {
            savePost(post, fixtures.fixedIds().containsKey(post.ref()), true);
            modified(post);
        }
        asAdmin(() -> {
            for (Map.Entry<String, JsonNode> option : c.writes().options().entrySet()) {
                set(option.getKey(), option.getValue());
            }
            return null;
        });
    }

    /** The post-password cookie this side's password form sets for {@code password}: name and value as sent back. */
    private String passwordCookie(String password, long renderedAt) throws Exception {
        String header = asSystem(() -> passCookies
                .setCookie(password, false, passCookies.cookiePath(), Instant.ofEpochSecond(renderedAt))
                .orElseThrow());
        return header.substring(0, header.indexOf(';'));
    }

    /** The preview session cookie of a new session of {@code user}, the front end's logged-in viewer. */
    private String previewCookie(UserId user) throws Exception {
        PreviewSessions.Session session =
                siteScope.call(siteId, () -> runAs.call(user, () -> previewSessions.open(user)));
        return PreviewViewer.COOKIE + "=" + session.token();
    }

    // ---- helpers

    private void set(String name, JsonNode value) {
        options.set(name, value);
    }

    /**
     * Runs {@code work} as the fixtures' first user, the site's administrator, as WordPress's side writes the content:
     * the text is stored as an administrator stores it.
     */
    private <T> T asAdmin(Callable<T> work) throws Exception {
        UserId admin = UserId.of(ids.get(fixtures.users().get(0).ref()));
        return siteScope.call(siteId, () -> runAs.call(admin, work));
    }

    private <T> T asSystem(Callable<T> work) throws Exception {
        return asSystem(siteId, work);
    }

    private <T> T asSystem(SiteId on, Callable<T> work) throws Exception {
        SiteId target = on != null ? on : mainSite();
        return siteScope.call(target, () -> system.call(work));
    }

    private static SiteId mainSite() {
        return SiteId.of(1);
    }

    private static List<String> strings(JsonNode array) {
        List<String> out = new ArrayList<>();
        if (array != null) {
            array.forEach(value -> out.add(value.asText()));
        }
        return out;
    }
}
