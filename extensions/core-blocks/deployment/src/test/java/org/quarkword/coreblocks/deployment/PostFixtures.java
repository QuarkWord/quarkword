package org.quarkword.coreblocks.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.imageio.ImageIO;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.Memberships;
import org.quarkword.security.NewUser;
import org.quarkword.security.ProvisionedIdentity;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserImports;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProvisioner;
import org.quarkword.taxonomy.PostFormats;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * The post blocks' test fixtures: users, posts, pages, categories, post terms, images, featured images and sites, made
 * through the modules' public APIs as the system identity (users through the import path, so WordPress's save filters
 * apply), on the main site unless a site is named. A test class adds this bean, {@link Provisioner} and {@link Jdbc}
 * to its archive and calls {@link #cleanUp} after each test: the images, posts, terms and memberships it made are
 * deleted. Users stay (no API deletes one); each has a username of its own. Sites stay, without posts.
 */
@ApplicationScoped
public class PostFixtures {

    /** The main site. */
    public static final SiteId MAIN = SiteId.of(1);

    @Inject
    Posts posts;

    @Inject
    PostMeta meta;

    @Inject
    Terms terms;

    @Inject
    PostFormats formats;

    @Inject
    UserImports imports;

    @Inject
    Media media;

    @Inject
    Memberships memberships;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private final List<PostSnapshot> createdPosts = new CopyOnWriteArrayList<>();

    private final List<TermSnapshot> createdTerms = new CopyOnWriteArrayList<>();

    private final List<MediaSnapshot> createdImages = new CopyOnWriteArrayList<>();

    private final List<Member> createdMembers = new CopyOnWriteArrayList<>();

    private record Member(SiteId site, UserId user) {}

    /**
     * The identity provider of the fixtures' users: each new username gets the subject {@code fixture-<username>}.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class Provisioner implements UserProvisioner {
        @Override
        public ProvisionedIdentity provision(NewUser user) {
            return new ProvisionedIdentity("fixture-" + user.username(), true);
        }
    }

    /** A published post's changes, of type {@code post}. */
    public static PostChanges.Builder post(String title, String content) {
        return PostChanges.builder().type("post").status("publish").title(title).content(content);
    }

    /** A published page's changes. */
    public static PostChanges.Builder page(String title, String content) {
        return PostChanges.builder().type("page").status("publish").title(title).content(content);
    }

    /** A page's changes: {@code title}, under {@code parent} (0 for none), at {@code menuOrder}, with {@code status}. */
    public static PostChanges.Builder page(String title, long parent, int menuOrder, String status) {
        PostChanges.Builder page = PostChanges.builder()
                .type("page")
                .status(status)
                .title(title)
                .content("")
                .menuOrder(menuOrder);
        return parent == 0 ? page : page.parent(parent);
    }

    /** A new user with {@code displayName} (stored as WordPress's save filters store it) and {@code email}. */
    public UserProfile user(String displayName, Optional<String> email) throws Exception {
        return user(displayName, email, "");
    }

    /**
     * A new user with {@code displayName} and {@code email}, and the biography {@code description} (stored through
     * WordPress's {@code pre_user_description} save filter; empty for none).
     */
    public UserProfile user(String displayName, Optional<String> email, String description) throws Exception {
        String username = "fx" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        NewUser user = new NewUser(
                username,
                email,
                displayName,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Set.of(),
                description);
        return system.call(() -> imports.importUser(user)).profile();
    }

    /** Makes {@code user} a member of {@code site} with {@code role}. */
    public void member(SiteId site, UserId user, String role) throws Exception {
        system.call(() -> memberships.add(site, user, role));
        createdMembers.add(new Member(site, user));
    }

    /**
     * A synced pattern (a {@code wp_block} post titled {@code Synced}) on the main site holding {@code content}, with
     * {@code status} and {@code password} (empty for none).
     */
    public PostSnapshot syncedPattern(String content, String status, String password) throws Exception {
        PostChanges.Builder changes = PostChanges.builder()
                .type("wp_block")
                .status(status)
                .title("Synced")
                .content(content);
        if (!password.isEmpty()) {
            changes.password(password);
        }
        return create(changes);
    }

    /**
     * A template part (a {@code wp_template_part} post titled and named {@code slug}) on the main site holding
     * {@code content}, with {@code status}, of theme {@code theme} and area {@code area} (none when null), both written
     * as the post's {@code wp_theme} and {@code wp_template_part_area} terms by name, as WordPress's
     * {@code wp_set_object_terms} writes them. The terms it makes are deleted with the post.
     */
    public PostSnapshot templatePart(String theme, String slug, String area, String content, String status)
            throws Exception {
        return templatePart(MAIN, theme, slug, area, content, status);
    }

    /** {@link #templatePart(String, String, String, String, String)} on {@code site}. */
    public PostSnapshot templatePart(SiteId site, String theme, String slug, String area, String content, String status)
            throws Exception {
        PostSnapshot part = create(
                site,
                PostChanges.builder()
                        .type("wp_template_part")
                        .status(status)
                        .title(slug)
                        .slug(slug)
                        .content(content));
        named(part, "wp_theme", theme);
        if (area != null) {
            named(part, "wp_template_part_area", area);
        }
        return part;
    }

    /**
     * A navigation menu (a {@code wp_navigation} post) on the main site titled {@code title}, holding {@code content},
     * with {@code status}, dated {@code date}.
     */
    public PostSnapshot navigation(String title, String content, String status, Instant date) throws Exception {
        return navigation(MAIN, title, content, status, date);
    }

    /** {@link #navigation(String, String, String, Instant)} on {@code site}. */
    public PostSnapshot navigation(SiteId site, String title, String content, String status, Instant date)
            throws Exception {
        return create(
                site,
                PostChanges.builder()
                        .type("wp_navigation")
                        .status(status)
                        .title(title)
                        .content(content)
                        .dateGmt(date));
    }

    /** Sets {@code post}'s terms of {@code taxonomy} to the term named {@code name}, made when missing. */
    private void named(PostSnapshot post, String taxonomy, String name) throws Exception {
        List<TermId> ids =
                on(post.site(), () -> terms.setPostTerms(post.id(), taxonomy, List.of(TermRef.name(name)), false));
        for (TermId id : ids) {
            TermSnapshot term = on(post.site(), () -> terms.find(id, taxonomy)).orElseThrow();
            if (createdTerms.stream().noneMatch(made -> made.id().equals(term.id()))) {
                createdTerms.add(term);
            }
        }
    }

    /** Moves {@code post} to the trash. */
    public void trash(PostSnapshot post) throws Exception {
        on(post.site(), () -> posts.trash(post.id()));
    }

    /** A post made from {@code changes} on the main site. */
    public PostSnapshot create(PostChanges.Builder changes) throws Exception {
        return create(MAIN, changes);
    }

    /** A post made from {@code changes} on {@code site}. */
    public PostSnapshot create(SiteId site, PostChanges.Builder changes) throws Exception {
        PostSnapshot post = on(site, () -> posts.create(changes.build()));
        createdPosts.add(post);
        return post;
    }

    /** {@code post} with its content replaced by {@code content}. */
    public PostSnapshot update(PostSnapshot post, String content) throws Exception {
        return on(
                post.site(),
                () -> posts.update(
                        post.id(), PostChanges.builder().content(content).build()));
    }

    /** A category of the main site named {@code name}, under {@code parent} (0 for none). */
    public TermSnapshot category(String name, long parent) throws Exception {
        return term("category", name, parent);
    }

    /**
     * A term of the main site's {@code taxonomy} named {@code name} (stored as WordPress's save filters store it),
     * under {@code parent} (0 for none; a flat taxonomy takes none).
     */
    public TermSnapshot term(String taxonomy, String name, long parent) throws Exception {
        return term(taxonomy, name, parent, "", "");
    }

    /**
     * {@link #term(String, String, long)} with {@code slug} (generated from the name when empty) and
     * {@code description}, both stored as WordPress's save filters store them.
     */
    public TermSnapshot term(String taxonomy, String name, long parent, String slug, String description)
            throws Exception {
        TermChanges.Builder changes = TermChanges.builder().name(name);
        if (parent != 0) {
            changes.parent(parent);
        }
        if (!slug.isEmpty()) {
            changes.slug(slug);
        }
        if (!description.isEmpty()) {
            changes.description(description);
        }
        TermSnapshot term = on(MAIN, () -> terms.create(taxonomy, changes.build()));
        createdTerms.add(term);
        return term;
    }

    /** A term of {@code site}'s {@code taxonomy} named {@code name}, at the top. */
    public TermSnapshot term(SiteId site, String taxonomy, String name) throws Exception {
        TermSnapshot term = on(
                site,
                () -> terms.create(taxonomy, TermChanges.builder().name(name).build()));
        createdTerms.add(term);
        return term;
    }

    /** Sets {@code post}'s terms of {@code taxonomy} to {@code ids}, in order. */
    public void terms(PostSnapshot post, String taxonomy, TermId... ids) throws Exception {
        List<TermRef> refs = Arrays.stream(ids).map(TermRef::id).toList();
        on(post.site(), () -> terms.setPostTerms(post.id(), taxonomy, refs, false));
    }

    /** Sets {@code post}'s format ({@code aside}, {@code gallery}…), a term of the {@code post_format} taxonomy. */
    public void format(PostSnapshot post, String slug) throws Exception {
        on(post.site(), () -> {
            formats.set(post.id(), slug);
            return null;
        });
    }

    /** Makes {@code post} sticky (a post of type {@code post} without a password); deleting it unsticks it. */
    public void sticky(PostSnapshot post) throws Exception {
        on(post.site(), () -> posts.stick(post.id()));
    }

    /** Unsticks {@code post}. */
    public void unsticky(PostSnapshot post) throws Exception {
        on(post.site(), () -> posts.unstick(post.id()));
    }

    /**
     * The list blocks' site, made on the main site: users alice (administrator), bob and carol; categories News,
     * Europe (under News), Empty Cat and Zeta; tags Cars, Paint and Food; eleven published posts, newest first Kilo
     * (2026-12-03), Classic, Mike, an untitled one (key {@code juliet}), India, Hotel, Echo (password {@code pw}),
     * Delta (Zeta, format aside), Charlie (carol, sticky, Cars), Bravo (bob, Europe, Cars and Paint) and Alpha (News,
     * all three tags), all others by alice; Foxtrot private, Golf a draft and Lima scheduled for 2027; and the pages
     * Parent Page with Child A (menu order 2) and Child B (menu order 1) under it, and Other Page. Keys are the names
     * in lower case ({@code parent}, {@code childa}, {@code childb} and {@code other} for the pages).
     */
    public ListSite listSite() throws Exception {
        UserProfile alice = user("alice", Optional.empty());
        member(MAIN, alice.id(), "administrator");
        UserProfile bob = user("Bob Editor", Optional.empty());
        member(MAIN, bob.id(), "editor");
        UserProfile carol = user("Carol Author", Optional.empty());
        member(MAIN, carol.id(), "author");
        Map<String, TermSnapshot> terms = new LinkedHashMap<>();
        terms.put("news", category("News", 0));
        terms.put("europe", category("Europe", terms.get("news").id().value()));
        terms.put("empty", category("Empty Cat", 0));
        terms.put("zeta", category("Zeta", 0));
        terms.put("cars", term("post_tag", "Cars", 0));
        terms.put("paint", term("post_tag", "Paint", 0));
        terms.put("food", term("post_tag", "Food", 0));
        Map<String, PostSnapshot> made = new LinkedHashMap<>();
        made.put("alpha", listPost("Alpha", "2025-01-05", alice.id()));
        made.put("bravo", listPost("Bravo", "2025-01-20", bob.id()));
        made.put("charlie", listPost("Charlie", "2025-02-10", carol.id()));
        made.put("delta", listPost("Delta", "2025-03-03", alice.id()));
        made.put("echo", create(listChanges("Echo", "2025-03-15", alice.id()).password("pw")));
        made.put(
                "foxtrot",
                create(listChanges("Foxtrot", "2025-04-01", alice.id()).status("private")));
        made.put("golf", create(listChanges("Golf", "2025-04-02", alice.id()).status("draft")));
        made.put("hotel", listPost("Hotel", "2025-05-05", alice.id()));
        made.put("india", listPost("India", "2025-05-20", alice.id()));
        made.put("juliet", listPost("", "2025-06-06", alice.id()));
        made.put("mike", listPost("Mike", "2025-07-07", alice.id()));
        made.put("classic", listPost("Classic", "2025-07-08", alice.id()));
        made.put("kilo", listPost("Kilo", "2026-12-03", alice.id()));
        made.put("lima", create(listChanges("Lima", "2027-01-01", alice.id()).status("future")));
        terms(made.get("alpha"), "category", terms.get("news").id());
        terms(
                made.get("alpha"),
                "post_tag",
                terms.get("cars").id(),
                terms.get("paint").id(),
                terms.get("food").id());
        terms(made.get("bravo"), "category", terms.get("europe").id());
        terms(
                made.get("bravo"),
                "post_tag",
                terms.get("cars").id(),
                terms.get("paint").id());
        terms(made.get("charlie"), "post_tag", terms.get("cars").id());
        terms(made.get("delta"), "category", terms.get("zeta").id());
        format(made.get("delta"), "aside");
        sticky(made.get("charlie"));
        PostSnapshot parent = create(listPage("Parent Page", "2025-01-01", 0, 0, alice.id()));
        made.put("parent", parent);
        made.put("childa", create(listPage("Child A", "2025-01-02", parent.id().value(), 2, alice.id())));
        made.put("childb", create(listPage("Child B", "2025-01-03", parent.id().value(), 1, alice.id())));
        made.put("other", create(listPage("Other Page", "2025-01-04", 0, 0, alice.id())));
        return new ListSite(made, terms, alice, bob, carol);
    }

    /** What {@link #listSite} made: posts and pages, terms by key, and the three users. */
    public record ListSite(
            Map<String, PostSnapshot> posts,
            Map<String, TermSnapshot> terms,
            UserProfile alice,
            UserProfile bob,
            UserProfile carol) {

        /** The post or page of {@code key}. */
        public PostSnapshot post(String key) {
            PostSnapshot post = posts.get(key);
            if (post == null) {
                throw new IllegalArgumentException("no post " + key);
            }
            return post;
        }

        /** The key of the post with {@code id}, or its id in digits when it is not one of the site's. */
        public String key(PostId id) {
            for (Map.Entry<String, PostSnapshot> entry : posts.entrySet()) {
                if (entry.getValue().id().equals(id)) {
                    return entry.getKey();
                }
            }
            return Long.toString(id.value());
        }
    }

    private PostSnapshot listPost(String title, String day, UserId author) throws Exception {
        return create(listChanges(title, day, author));
    }

    private static PostChanges.Builder listChanges(String title, String day, UserId author) {
        return post(title, "<p>Content of " + title + ".</p>")
                .author(author)
                .dateGmt(Instant.parse(day + "T10:00:00Z"));
    }

    private static PostChanges.Builder listPage(String title, String day, long parent, int menuOrder, UserId author) {
        return page(title, "<p>Content of " + title + ".</p>")
                .author(author)
                .parent(parent)
                .menuOrder(menuOrder)
                .dateGmt(Instant.parse(day + "T09:00:00Z"));
    }

    /** Sets {@code post}'s featured image ({@code _thumbnail_id}, stored as text as WordPress stores it). */
    public void thumbnail(PostSnapshot post, long attachment) throws Exception {
        on(post.site(), () -> meta.update(post.id(), "_thumbnail_id", TextNode.valueOf(Long.toString(attachment))));
    }

    /**
     * Makes {@code values} the values of the meta key {@code key} of {@code post}, in order (none removes the key), as
     * WordPress's {@code add_post_meta} stores them: past the meta registry, as the system.
     */
    public void meta(PostSnapshot post, String key, JsonNode... values) throws Exception {
        on(post.site(), () -> {
            meta.delete(post.id(), key);
            for (JsonNode value : values) {
                meta.add(post.id(), key, value, false);
            }
            return null;
        });
    }

    /**
     * A JPEG of {@code width} by {@code height} pixels uploaded on {@code site} as {@code name}, with the alternative
     * text {@code alt} and no generated sizes (so no srcset is written for it). The source file is deleted at once.
     */
    public MediaSnapshot image(SiteId site, String name, int width, int height, String alt) throws Exception {
        return image(site, name, width, height, alt, Optional.empty());
    }

    /** {@link #image(SiteId, String, int, int, String)}, attached to {@code parent} when given. */
    public MediaSnapshot image(SiteId site, String name, int width, int height, String alt, Optional<PostId> parent)
            throws Exception {
        Path file = Files.createTempFile(Path.of("target"), "post-fixture", ".jpg");
        try {
            ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", file.toFile());
            Upload.Builder builder = Upload.builder(name, file)
                    .declaredType("image/jpeg")
                    .altText(alt)
                    .generateSubSizes(false);
            parent.ifPresent(builder::parent);
            Upload upload = builder.build();
            // an upload is processed outside any transaction: the main site's is the default outside a site scope;
            // another site's is stored in its scope's transaction, then processed with that transaction set aside
            MediaSnapshot image;
            if (site.equals(MAIN)) {
                image = system.call(() -> media.upload(upload));
            } else {
                PostId stored = on(site, () -> media.store(upload)).post().id();
                image = sites.call(
                        site,
                        () -> QuarkusTransaction.suspendingExisting()
                                .call(() -> system.call(() -> media.process(stored))));
            }
            createdImages.add(image);
            return image;
        } finally {
            Files.deleteIfExists(file);
        }
    }

    /** A new site of the network named {@code name}. */
    public SiteId site(String name) {
        String domain = "fixtures-" + UUID.randomUUID() + ".test";
        Jdbc.update(dataSource, "insert into qw_site (domain, path, name) values (?, '/', ?)", domain, name);
        return SiteId.of(Long.parseLong(Jdbc.firstRow(dataSource, "select id from qw_site where domain = ?", domain)
                .get(0)));
    }

    /** Deletes what the fixtures made since the last clean-up: images, posts, terms, memberships, newest first. */
    public void cleanUp() throws Exception {
        List<MediaSnapshot> imagesMade = new ArrayList<>(createdImages);
        Collections.reverse(imagesMade);
        createdImages.clear();
        for (MediaSnapshot image : imagesMade) {
            on(image.post().site(), () -> media.delete(image.post().id()));
        }
        List<PostSnapshot> postsMade = new ArrayList<>(createdPosts);
        Collections.reverse(postsMade);
        createdPosts.clear();
        for (PostSnapshot post : postsMade) {
            on(post.site(), () -> posts.delete(post.id(), true));
        }
        List<TermSnapshot> termsMade = new ArrayList<>(createdTerms);
        Collections.reverse(termsMade);
        createdTerms.clear();
        for (TermSnapshot term : termsMade) {
            on(term.site(), () -> terms.delete(term.id(), term.taxonomy()));
        }
        for (Member member : createdMembers) {
            system.call(() -> memberships.remove(member.site(), member.user()));
        }
        createdMembers.clear();
    }

    /** {@code work} as the system identity on {@code site}. */
    private <T> T on(SiteId site, Callable<T> work) throws Exception {
        return sites.call(site, () -> system.call(work));
    }
}
