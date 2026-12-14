package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * {@code get_post_class('wp-block-post')} with the posts, terms and answers of WordPress 7.1.3's php runs, and the
 * classes those runs printed on post-template's items (ids as the runs gave them).
 */
class PostClassesTest {

    private static final SiteId SITE = SiteId.of(1);

    /** The answers of a run: what is sticky, required, thumbnailed, and whether the theme supports thumbnails. */
    private static final class Facts implements PostClasses.Facts {
        boolean thumbnails;
        Set<Long> sticky = Set.of();
        Set<Long> locked = Set.of();
        Map<Long, Long> thumbnailIds = Map.of();
        Set<Long> namedByTheAttachment = Set.of();

        @Override
        public boolean supportsFormats(String type) {
            return type.equals("post");
        }

        @Override
        public List<String> publicTaxonomies(String type) {
            return type.equals("post") ? List.of("category", "post_tag", "post_format") : List.of();
        }

        @Override
        public boolean passwordRequired(PostSnapshot post) {
            return locked.contains(post.id().value());
        }

        @Override
        public boolean themeSupportsThumbnails() {
            return thumbnails;
        }

        @Override
        public long thumbnailId(PostId post) {
            return thumbnailIds.getOrDefault(post.value(), 0L);
        }

        @Override
        public boolean stickyShown(PostId post) {
            return sticky.contains(post.value());
        }

        @Override
        public boolean isAttachment(PostSnapshot post) {
            return namedByTheAttachment.contains(post.id().value());
        }
    }

    @Test
    void termsGiveTheirSlugOrTheirId() {
        // Café, 日本 (stored percent-encoded), 2024, 3.5 and Ünï on Kilo, in name order
        Map<String, List<TermSnapshot>> terms = new LinkedHashMap<>();
        terms.put(
                "category",
                List.of(
                        term(10, "category", "cafe"),
                        term(1, "category", "uncategorized"),
                        term(11, "category", "%e6%97%a5%e6%9c%ac")));
        terms.put(
                "post_tag",
                List.of(term(12, "post_tag", "2024"), term(13, "post_tag", "3-5"), term(14, "post_tag", "uni")));
        assertThat(classes(post(16, "post", "publish", ""), terms, new Facts()))
                .isEqualTo("wp-block-post post-16 post type-post status-publish format-standard hentry category-cafe"
                        + " category-uncategorized category-11 tag-12 tag-3-5 tag-uni");
        // slugs 1e3, dash, 0x1a and 77
        terms.put("category", List.of(term(13, "category", "1e3"), term(1, "category", "uncategorized")));
        terms.put(
                "post_tag",
                List.of(term(11, "post_tag", "dash"), term(12, "post_tag", "0x1a"), term(10, "post_tag", "77")));
        assertThat(classes(post(16, "post", "publish", ""), terms, new Facts()))
                .isEqualTo("wp-block-post post-16 post type-post status-publish format-standard hentry category-13"
                        + " category-uncategorized tag-dash tag-0x1a tag-10");
        // slugs written straight into the database: -a-, ---, 0 (no class at all) and -0-
        terms.put("category", List.of(term(1, "category", "uncategorized")));
        terms.put(
                "post_tag",
                List.of(
                        term(12, "post_tag", "-a-"),
                        term(11, "post_tag", "---"),
                        term(13, "post_tag", "0"),
                        term(10, "post_tag", "-0-")));
        assertThat(classes(post(16, "post", "publish", ""), terms, new Facts()))
                .isEqualTo("wp-block-post post-16 post type-post status-publish format-standard hentry"
                        + " category-uncategorized tag--a- tag-11 tag-10");
    }

    @Test
    void formatsTypesAndStatuses() {
        Map<String, List<TermSnapshot>> delta = new LinkedHashMap<>();
        delta.put("category", List.of(term(5, "category", "zeta")));
        delta.put("post_format", List.of(term(9, "post_format", "post-format-aside")));
        assertThat(classes(post(7, "post", "publish", ""), delta, new Facts()))
                .isEqualTo("wp-block-post post-7 post type-post status-publish format-aside hentry category-zeta"
                        + " post_format-post-format-aside");
        Map<String, List<TermSnapshot>> uncategorized =
                Map.of("category", List.of(term(1, "category", "uncategorized")));
        assertThat(classes(post(9, "post", "private", ""), uncategorized, new Facts()))
                .isEqualTo("wp-block-post post-9 post type-post status-private format-standard hentry"
                        + " category-uncategorized");
        assertThat(classes(post(19, "page", "publish", ""), Map.of(), new Facts()))
                .isEqualTo("wp-block-post post-19 page type-page status-publish hentry");
        Facts sticky = new Facts();
        sticky.sticky = Set.of(6L);
        Map<String, List<TermSnapshot>> charlie = new LinkedHashMap<>();
        charlie.put("category", List.of(term(1, "category", "uncategorized")));
        charlie.put("post_tag", List.of(term(6, "post_tag", "cars")));
        assertThat(classes(post(6, "post", "publish", ""), charlie, sticky))
                .isEqualTo("wp-block-post post-6 post type-post status-publish format-standard sticky hentry"
                        + " category-uncategorized tag-cars");
    }

    @Test
    void passwordsAndThumbnails() {
        Map<String, List<TermSnapshot>> uncategorized =
                Map.of("category", List.of(term(1, "category", "uncategorized")));
        Facts facts = new Facts();
        facts.locked = Set.of(8L);
        facts.thumbnailIds = Map.of(11L, 22L, 8L, 22L, 22L, 22L, 16L, 22L, 15L, 22L);
        // no theme support: no thumbnail class
        assertThat(classes(post(11, "post", "publish", ""), uncategorized, facts))
                .isEqualTo("wp-block-post post-11 post type-post status-publish format-standard hentry"
                        + " category-uncategorized");
        facts.thumbnails = true;
        assertThat(classes(post(11, "post", "publish", ""), uncategorized, facts))
                .isEqualTo("wp-block-post post-11 post type-post status-publish format-standard has-post-thumbnail"
                        + " hentry category-uncategorized");
        // a required password hides the thumbnail; the password given shows it, with the protected class
        assertThat(classes(post(8, "post", "publish", "pw"), uncategorized, facts))
                .isEqualTo("wp-block-post post-8 post type-post status-publish format-standard post-password-required"
                        + " hentry category-uncategorized");
        facts.locked = Set.of();
        assertThat(classes(post(8, "post", "publish", "pw"), uncategorized, facts))
                .isEqualTo("wp-block-post post-8 post type-post status-publish format-standard post-password-protected"
                        + " has-post-thumbnail hentry category-uncategorized");
        // a published attachment listed on the home page has it like any post
        assertThat(classes(post(22, "attachment", "publish", ""), Map.of(), facts))
                .isEqualTo("wp-block-post post-22 attachment type-attachment status-publish has-post-thumbnail hentry");
        // on an attachment's page, a post that names the attachment has none
        facts.namedByTheAttachment = Set.of(16L);
        assertThat(classes(post(16, "post", "publish", ""), uncategorized, facts))
                .isEqualTo("wp-block-post post-16 post type-post status-publish format-standard hentry"
                        + " category-uncategorized");
        assertThat(classes(post(15, "post", "publish", ""), uncategorized, facts))
                .isEqualTo("wp-block-post post-15 post type-post status-publish format-standard has-post-thumbnail"
                        + " hentry category-uncategorized");
    }

    @Test
    void anAttachmentPageNamesThePostsThatHoldItsIdTitleOrSlug() {
        ZoneId utc = ZoneOffset.UTC;
        PostSnapshot pic = post(22, "attachment", "inherit", "", "Pic", "pic", "", "", 11, 0);
        // a post titled like the attachment, and one whose content is its slug or whose menu order is its id
        assertThat(PostClasses.namedBy(pic, post(16, "post", "publish", "", "Pic", "kilo", "x", "", 0, 0), utc, ""))
                .isTrue();
        assertThat(PostClasses.namedBy(
                        pic, post(15, "post", "publish", "", "Classic", "classic", "pic", "", 0, 0), utc, ""))
                .isTrue();
        assertThat(PostClasses.namedBy(pic, post(14, "post", "publish", "", "Mike", "mike", "x", "", 0, 22), utc, ""))
                .isTrue();
        // one whose parent is the attachment; an excerpt of 022 is another text than 22
        assertThat(PostClasses.namedBy(
                        pic, post(15, "post", "publish", "", "Classic", "classic", "x", "", 22, 0), utc, ""))
                .isTrue();
        assertThat(PostClasses.namedBy(pic, post(16, "post", "publish", "", "Kilo", "kilo", "x", "022", 0, 0), utc, ""))
                .isFalse();
        assertThat(PostClasses.namedBy(
                        pic, post(15, "post", "publish", "", "Classic", "classic", "x", "x", 0, 0), utc, ""))
                .isFalse();
        // an attachment listed on the page of an attachment titled like its type (php: true for the jpeg, false for
        // the gif)
        PostSnapshot typeTitled = post(900, "attachment", "inherit", "", "image/jpeg", "pic-a", "", "", 0, 0);
        PostSnapshot jpeg = post(901, "attachment", "inherit", "", "Other", "pic-b", "", "", 0, 0);
        assertThat(PostClasses.namedBy(typeTitled, jpeg, utc, "image/jpeg")).isTrue();
        assertThat(PostClasses.namedBy(typeTitled, jpeg, utc, "image/gif")).isFalse();
        // an untitled attachment names every post, through their empty fields
        PostSnapshot untitled = post(22, "attachment", "inherit", "", "", "22", "", "", 11, 0);
        assertThat(PostClasses.namedBy(
                        untitled, post(15, "post", "publish", "", "Classic", "classic", "x", "x", 0, 0), utc, ""))
                .isTrue();
    }

    private static String classes(PostSnapshot post, Map<String, List<TermSnapshot>> terms, Facts facts) {
        List<String> classes = PostClasses.classes(
                post, List.of("wp-block-post"), taxonomy -> terms.getOrDefault(taxonomy, List.of()), facts);
        return String.join(" ", classes);
    }

    private static TermSnapshot term(long id, String taxonomy, String slug) {
        return new TermSnapshot(TermId.of(id), SITE, taxonomy, slug, slug, "", Optional.empty(), 1, 1);
    }

    private static PostSnapshot post(long id, String type, String status, String password) {
        return post(id, type, status, password, "P" + id, "p" + id, "", "", 0, 0);
    }

    private static PostSnapshot post(
            long id,
            String type,
            String status,
            String password,
            String title,
            String slug,
            String content,
            String excerpt,
            long parent,
            int menuOrder) {
        Instant at = Instant.parse("2025-01-01T10:00:00Z");
        return new PostSnapshot(
                PostId.of(id),
                SITE,
                type,
                status,
                slug,
                title,
                content,
                excerpt,
                Optional.empty(),
                parent == 0 ? Optional.empty() : Optional.of(PostId.of(parent)),
                menuOrder,
                Optional.of(at),
                at,
                at,
                "closed",
                "closed",
                password,
                false,
                "",
                Map.of(),
                1);
    }
}
