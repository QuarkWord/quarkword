package org.quarkword.coreblocks.deployment;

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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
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
        TermChanges.Builder changes = TermChanges.builder().name(name);
        if (parent != 0) {
            changes.parent(parent);
        }
        TermSnapshot term = on(MAIN, () -> terms.create(taxonomy, changes.build()));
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

    /** Sets {@code post}'s featured image ({@code _thumbnail_id}, stored as text as WordPress stores it). */
    public void thumbnail(PostSnapshot post, long attachment) throws Exception {
        on(post.site(), () -> meta.update(post.id(), "_thumbnail_id", TextNode.valueOf(Long.toString(attachment))));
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
