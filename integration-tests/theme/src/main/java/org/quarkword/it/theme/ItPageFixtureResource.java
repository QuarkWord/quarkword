package org.quarkword.it.theme;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.SiteInfo;
import org.quarkword.core.UserId;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.Posts;
import org.quarkword.security.Capabilities;
import org.quarkword.security.Memberships;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermField;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.Terms;

/**
 * Test scaffolding, not part of any API: the content of the whole-page tests, written through the modules' Java
 * services as the system, since the REST API (wp/v2) neither makes users nor stores a page template that the active
 * theme does not offer. {@code /it/page-sites} makes a site on a domain of its own; {@code /it/page-sites/content}
 * writes WordPress's page fixture on the site the request is bound to (by its Host header), which the body names by
 * its id too, and answers the ids it made; {@code /it/page-sites/public} sets a site's {@code public} flag. The content
 * is written in that site's own scope on a thread of its own, outside the HTTP request (as the system identity
 * requires). Every call is for a caller with {@code manage_options}; a content request naming another site than its
 * own is refused before anything is written.
 */
@Path("/it/page-sites")
@Produces(MediaType.APPLICATION_JSON)
public class ItPageFixtureResource {

    /** A new site at the root of {@code domain}, titled {@code title}. */
    public record SiteRequest(String domain, String title) {}

    /**
     * The site {@code site}, its uploaded image {@code image} and the address of the image's {@code large} size, which
     * the first post shows.
     */
    public record ContentRequest(long site, long image, String large) {}

    /** The site {@code site} and its {@code public} flag {@code value}. */
    public record PublicRequest(long site, int value) {}

    /** The first post: a paragraph, the image, a heading and a constrained group. */
    static final String FIRST_POST = "<!-- wp:paragraph -->\n<p>Hello \"quoted\" world -- it's here...</p>\n"
            + "<!-- /wp:paragraph -->\n\n<!-- wp:image {\"id\":%1$d,\"sizeSlug\":\"large\"} -->\n<figure"
            + " class=\"wp-block-image size-large\"><img src=\"%2$s\" alt=\"A sunset\" class=\"wp-image-%1$d\"/>"
            + "</figure>\n<!-- /wp:image -->\n\n<!-- wp:heading -->\n<h2 class=\"wp-block-heading\">Section</h2>\n"
            + "<!-- /wp:heading -->\n\n<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"500px\"}}"
            + " -->\n<div class=\"wp-block-group\"><!-- wp:paragraph -->\n<p>Inside a group :)</p>\n"
            + "<!-- /wp:paragraph --></div>\n<!-- /wp:group -->";

    @Inject
    SiteContext bound;

    @Inject
    SiteScope scope;

    @Inject
    SystemIdentity system;

    @Inject
    Sites sites;

    @Inject
    Posts posts;

    @Inject
    PostMeta meta;

    @Inject
    Terms terms;

    @Inject
    Memberships memberships;

    @Inject
    Capabilities capabilities;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** Creates a site at the root of the requested domain; answers its id. */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Map<String, Object> site(SiteRequest request) throws Exception {
        requireManageOptions();
        SiteInfo created = sites.create(NewSite.of(request.domain(), "/", request.title()));
        return Map.of("id", created.id().value());
    }

    /**
     * Writes the fixture on the site and answers its ids by name: the author {@code jane} (one user of the
     * network, made once), the category News ({@code news}) and the tag Featured ({@code featured}); the post
     * "First post" of 2026-01-05 by jane ({@code first}, in News, tagged Featured, the image as its featured image);
     * the posts "Filler 1" to "Filler 11" of 2025-12-01 to 2025-12-11 ({@code filler1} ... {@code filler11}); the
     * protected post "Secret" of 2026-01-06 (password {@code pw1}); the draft "Draft idea" of 2026-01-07; the page
     * "About" of 2026-01-04 09:00 ({@code about}, page template {@code templates/wide.php}), its child "Team"
     * ({@code team}, 10:00) and the page "Contact" ({@code contact}, 11:00). Every post but the first is in
     * Uncategorized; every post and page but the first is by a new administrator of the site.
     */
    @POST
    @Path("/content")
    @Consumes(MediaType.APPLICATION_JSON)
    public Map<String, Long> content(ContentRequest request) throws Exception {
        requireManageOptions();
        SiteId site = SiteId.of(request.site());
        if (!site.equals(bound.siteId())) {
            throw new ForbiddenException();
        }
        // a thread without the request's context: the site's scope then runs as the system, in its own transaction
        try (ExecutorService thread = Executors.newVirtualThreadPerTaskExecutor()) {
            return thread.submit(() -> scope.call(site, () -> system.call(() -> write(site, request))))
                    .get();
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception cause ? cause : e;
        }
    }

    private Map<String, Long> write(SiteId site, ContentRequest request) throws Exception {
        Map<String, Long> ids = new LinkedHashMap<>();
        long jane = profile("jane", "Jane Doe");
        long admin = profile("admin-" + UUID.randomUUID().toString().substring(0, 8), "Site Admin");
        memberships.add(site, UserId.of(jane), "author");
        memberships.add(site, UserId.of(admin), "administrator");
        ids.put("jane", jane);
        long news = terms.create(
                        "category",
                        TermChanges.builder()
                                .name("News")
                                .slug("news")
                                .description("News items")
                                .build())
                .id()
                .value();
        long featured = terms.create(
                        "post_tag",
                        TermChanges.builder().name("Featured").slug("featured").build())
                .id()
                .value();
        long uncategorized = terms.findBy("category", TermField.SLUG, "uncategorized")
                .map(term -> term.id().value())
                .orElse(0L);
        ids.put("news", news);
        ids.put("featured", featured);
        PostId first = create(
                post("post", "first-post", "First post", "2026-01-05T09:00:00Z", jane)
                        .content(String.format(FIRST_POST, request.image(), request.large())),
                news);
        tag(first, featured);
        meta.update(first, "_thumbnail_id", TextNode.valueOf(Long.toString(request.image())));
        ids.put("first", first.value());
        for (int i = 1; i <= 11; i++) {
            PostId filler = create(
                    post("post", "filler-" + i, "Filler " + i, String.format("2025-12-%02dT12:00:00Z", i), admin)
                            .content(paragraph("Filler body " + i + ".")),
                    uncategorized);
            ids.put("filler" + i, filler.value());
        }
        PostId secret = create(
                post("post", "secret", "Secret", "2026-01-06T09:00:00Z", admin)
                        .password("pw1")
                        .content(paragraph("Hidden body.")),
                uncategorized);
        ids.put("secret", secret.value());
        PostId draft = create(
                PostChanges.builder()
                        .type("post")
                        .status("draft")
                        .title("Draft idea")
                        .author(UserId.of(admin))
                        .dateGmt(Instant.parse("2026-01-07T09:00:00Z"))
                        .content(paragraph("Draft body.")),
                uncategorized);
        ids.put("draft", draft.value());
        PostId about = create(
                post("page", "about", "About", "2026-01-04T09:00:00Z", admin).content(paragraph("About us.")), 0);
        meta.update(about, "_wp_page_template", TextNode.valueOf("templates/wide.php"));
        ids.put("about", about.value());
        PostId team = create(
                post("page", "team", "Team", "2026-01-04T10:00:00Z", admin)
                        .parent(about)
                        .content(paragraph("The team.")),
                0);
        ids.put("team", team.value());
        PostId contact = create(
                post("page", "contact", "Contact", "2026-01-04T11:00:00Z", admin)
                        .content(paragraph("Write to us.")),
                0);
        ids.put("contact", contact.value());
        return ids;
    }

    /**
     * Sets a site's {@code public} flag (0: search engines are asked not to index it), as the caller (a network
     * administrator), from the request's own site: a site's record is never changed from a transaction bound to it.
     */
    @PUT
    @Path("/public")
    @Consumes(MediaType.APPLICATION_JSON)
    public Map<String, Object> setPublic(PublicRequest request) throws Exception {
        requireManageOptions();
        sites.setPublic(SiteId.of(request.site()), request.value());
        return Map.of("public", request.value());
    }

    private static PostChanges.Builder post(String type, String slug, String title, String date, long author) {
        return PostChanges.builder()
                .type(type)
                .status("publish")
                .slug(slug)
                .title(title)
                .author(UserId.of(author))
                .dateGmt(Instant.parse(date));
    }

    private static String paragraph(String text) {
        return "<!-- wp:paragraph -->\n<p>" + text + "</p>\n<!-- /wp:paragraph -->";
    }

    /** The post made from {@code changes}, in the category {@code category} (none for 0). */
    private PostId create(PostChanges.Builder changes, long category) throws Exception {
        PostId post = posts.create(changes.build()).id();
        if (category != 0) {
            terms.setPostTerms(post, "category", List.of(TermRef.id(category)), false);
        }
        return post;
    }

    private void tag(PostId post, long tag) throws Exception {
        terms.setPostTerms(post, "post_tag", List.of(TermRef.id(tag)), false);
    }

    /** The id of the network's user named {@code nicename}, made with {@code displayName} when missing. */
    private long profile(String nicename, String displayName) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            Long found = idOf(connection, nicename);
            if (found != null) {
                return found;
            }
            try (PreparedStatement insert = connection.prepareStatement(
                    "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)")) {
                insert.setString(1, nicename + "-" + UUID.randomUUID());
                insert.setString(2, displayName);
                insert.setString(3, nicename);
                insert.executeUpdate();
            }
            return idOf(connection, nicename);
        }
    }

    private static Long idOf(Connection connection, String nicename) throws SQLException {
        try (PreparedStatement select =
                connection.prepareStatement("select id from qw_user_profile where nicename = ? order by id")) {
            select.setString(1, nicename);
            try (ResultSet rows = select.executeQuery()) {
                return rows.next() ? rows.getLong(1) : null;
            }
        }
    }

    private void requireManageOptions() {
        if (!capabilities.can("manage_options")) {
            throw new ForbiddenException();
        }
    }
}
