package org.quarkword.front.runtime;

import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Reception;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.PostId;
import org.quarkword.core.PostStatusDefinition;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.front.FrontUrls;
import org.quarkword.front.Permalinks;
import org.quarkword.lib.phpurl.PagenumLinks;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.posts.AttachmentAdded;
import org.quarkword.posts.AttachmentEdited;
import org.quarkword.posts.PostDeleted;
import org.quarkword.posts.PostParentChanged;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostRestored;
import org.quarkword.posts.PostSaved;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostStatuses;
import org.quarkword.posts.PostTrashed;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.runtime.Hierarchy;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.PostRepository;
import org.quarkword.posts.runtime.PostRules;
import org.quarkword.posts.runtime.Slugs;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermCreated;
import org.quarkword.taxonomy.TermDeleted;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.TermUpdated;
import org.quarkword.taxonomy.Terms;
import org.quarkword.taxonomy.runtime.TermEntity;
import org.quarkword.taxonomy.runtime.TermHierarchy;
import org.quarkword.taxonomy.runtime.TermRepository;

/**
 * WordPress's link template over the current site's options and registries. A post's link is plain when its status
 * is not viewable, unless it is private and the current visitor may read it (or protected and the editor's template
 * is wanted); an attachment takes its parent's status. Parents and the pages of the reading settings are read as
 * stored, without capability checks, as WordPress reads them while building a link. The structure is read once per
 * request. Each parent read for a link path (a page's ancestors, a hierarchical term's) is kept for the rest of the
 * request, as WordPress's object cache keeps them, so a trail of links to every level of a deep hierarchy reads each
 * level once; a saved, trashed, restored or deleted post and a created, updated or deleted term empty the kept reads.
 */
@RequestScoped
public class DefaultPermalinks implements Permalinks {

    private static final String POST_FORMAT_PREFIX = "post-format-";

    @Inject
    SiteContext site;

    @Inject
    FrontUrls urls;

    @Inject
    PostTypes types;

    @Inject
    PostStatuses statuses;

    @Inject
    PostPermissions permissions;

    @Inject
    PostRepository posts;

    @Inject
    Terms terms;

    @Inject
    Taxonomies taxonomies;

    @Inject
    UserProfiles profiles;

    @Inject
    TermRepository termRows;

    private Structure structure;

    /**
     * The parent and slug of each post read for a link path in this request, by site and id; forgotten on any post
     * save, trash, restore or deletion, an import's parent change and an attachment's addition or edit.
     */
    private final Map<PostKey, Optional<Node>> storedPosts = new HashMap<>();

    /** The parent and slug of each term read for a link path in this request, by site, taxonomy and id. */
    private final Map<TermKey, Optional<Node>> storedTerms = new HashMap<>();

    /** A post read for a link path: its site and id. */
    private record PostKey(SiteId site, long id) {}

    /** A term read for a link path: its site, taxonomy and id. */
    private record TermKey(SiteId site, String taxonomy, long id) {}

    /** A stored row's parent id (empty for none) and slug. */
    private record Node(Optional<Long> parent, String slug) {}

    Structure structure() {
        if (structure == null) {
            structure = Structure.of(option("permalink_structure"), option("category_base"), option("tag_base"));
        }
        return structure;
    }

    @Override
    public boolean plain() {
        return structure().plain();
    }

    @Override
    public boolean trailingSlashes() {
        return structure().trailingSlashes();
    }

    @Override
    public String post(PostSnapshot post) {
        return link(post, false);
    }

    /**
     * The link to content page {@code page} of {@code post} ({@code _wp_link_page} without preview arguments): the
     * permalink for page 1 (or below); the {@code page} query argument on it with an empty structure or for a draft
     * or pending post; {@code page/<n>} after it for the static front page; {@code <n>} after it otherwise; a path
     * segment with the structure's trailing-slash rule.
     */
    String postPage(PostSnapshot post, int page) {
        String permalink = post(post);
        if (page <= 1) {
            return permalink;
        }
        String number = Integer.toString(page);
        if (plain() || post.status().equals("draft") || post.status().equals("pending")) {
            return PhpUrls.addQueryArg("page", number, permalink);
        }
        boolean frontPage = option("show_on_front").equals("page")
                && number("page_on_front") == post.id().value();
        return structure().trailing(PhpUrls.trailingslashit(permalink) + (frontPage ? "page/" + number : number));
    }

    @Override
    public String postSample(PostSnapshot post) {
        return plain() ? link(post, false) : link(post, true);
    }

    private String link(PostSnapshot post, boolean sample) {
        return switch (post.type()) {
            case "page" -> page(post, sample, true);
            case "attachment" -> attachment(post, sample);
            default -> {
                Optional<PostTypeDefinition> custom = types.find(post.type()).filter(type -> !type.builtIn());
                yield custom.isPresent() ? custom(post, custom.get(), sample) : postLink(post, sample);
            }
        };
    }

    /** The post structure for {@code post} and the other built-in types. */
    private String postLink(PostSnapshot post, boolean sample) {
        if (plain() || plainForced(post, post.status(), sample)) {
            return urls.home("?p=" + post.id().value());
        }
        return pretty(TagValues.substitute(structure().value(), values(post), sample));
    }

    private String page(PostSnapshot page, boolean sample, boolean frontPageAsHome) {
        long id = page.id().value();
        if (frontPageAsHome && option("show_on_front").equals("page") && number("page_on_front") == id) {
            return urls.home("/");
        }
        if (!plain() && (sample || !plainForced(page, page.status(), false))) {
            String uri = sample ? parentPath(page) + "%pagename%" : uri(page);
            return pretty(structure().root() + uri);
        }
        return urls.home("?page_id=" + id);
    }

    private String attachment(PostSnapshot attachment, boolean sample) {
        SiteId siteId = site.siteId();
        Optional<PostSnapshot> parent = attachment
                .parent()
                .filter(id -> !id.equals(attachment.id()))
                .flatMap(id -> posts.findPost(siteId, id))
                .map(PostEntity::toSnapshot);
        String status = attachmentStatus(attachment, parent);
        if (!plain() && !plainForced(attachment, status, false)) {
            if (attachment.parent().isEmpty()) {
                // the sample form of an unattached attachment is the plain one
                return sample ? urls.home("?attachment_id=" + attachment.id().value()) : pretty(attachment.slug());
            }
            boolean parentViewable = parent.flatMap(found -> types.find(found.type()))
                    .filter(PostPermissions::typeViewable)
                    .isPresent();
            if (parentViewable) {
                PostSnapshot found = parent.get();
                String parentLink = found.type().equals("page") ? page(found, false, false) : link(found, false);
                if (!parentLink.contains("?")) {
                    String name = sample ? "%postname%" : attachmentSegment(attachment.slug());
                    return structure().trailing(withoutTrailingSlashes(parentLink) + "/" + name);
                }
            }
        }
        return urls.home("?attachment_id=" + attachment.id().value());
    }

    /**
     * WordPress's {@code get_post_status} of an attachment: {@code inherit} is the parent's status ({@code publish}
     * without a parent); a status of its own is kept when private, trashed or auto-draft and reads as {@code publish}
     * otherwise.
     */
    private static String attachmentStatus(PostSnapshot attachment, Optional<PostSnapshot> parent) {
        String own = attachment.status();
        if (own.equals("inherit")) {
            return parent.map(PostSnapshot::status).orElse("publish");
        }
        return own.equals("private") || own.equals("trash") || own.equals("auto-draft") ? own : "publish";
    }

    private String attachmentSegment(String slug) {
        return phpNumeric(slug) || structure().value().contains("%category%") ? "attachment/" + slug : slug;
    }

    private String custom(PostSnapshot post, PostTypeDefinition type, boolean sample) {
        boolean forced = plainForced(post, post.status(), false);
        Optional<String> permastruct = structure().postTypeStructure(type);
        if (permastruct.isPresent() && (!forced || sample)) {
            String slug;
            if (sample) {
                slug = type.hierarchical() ? parentPath(post) + "%pagename%" : "%pagename%";
            } else {
                slug = type.hierarchical() ? uri(post) : post.slug();
            }
            return pretty(permastruct.get().replace("%" + type.key() + "%", slug));
        }
        if (type.queryVar().isPresent() && !forced) {
            return urls.home("?" + type.queryVar().get() + "=" + post.slug());
        }
        return urls.home("?post_type=" + type.key() + "&p=" + post.id().value());
    }

    /** The statuses {@code get_sample_permalink} reads as published. */
    private static final Set<String> SAMPLE_AS_PUBLISHED = Set.of("draft", "pending", "auto-draft", "future");

    /**
     * WordPress's {@code wp_force_plain_post_permalink} for {@code status}: a missing status or type forces a plain
     * link; a viewable status never does; a private one does unless the visitor may read the post; a protected one
     * does unless the editor's template is wanted. For the editor's template a draft, pending, scheduled or
     * auto-draft post reads as published, as {@code get_sample_permalink} makes it.
     */
    private boolean plainForced(PostSnapshot post, String status, boolean sample) {
        if (sample && SAMPLE_AS_PUBLISHED.contains(status)) {
            return false;
        }
        Optional<PostStatusDefinition> definition = statuses.find(status);
        if (definition.isEmpty() || types.find(post.type()).isEmpty()) {
            return true;
        }
        PostStatusDefinition found = definition.get();
        if (PostPermissions.statusViewable(found)) {
            return false;
        }
        if (found.privateStatus() && permissions.can("read_post", post)) {
            return false;
        }
        return !(found.protectedStatus() && sample);
    }

    private Map<String, String> values(PostSnapshot post) {
        Map<String, String> values = new LinkedHashMap<>(TagValues.date(post.localDate(site.zone())));
        values.put("postname", post.slug());
        values.put("pagename", post.slug());
        values.put("post_id", Long.toString(post.id().value()));
        String permalink = structure().value();
        if (permalink.contains("%category%")) {
            values.put("category", categoryPath(post));
        }
        if (permalink.contains("%author%")) {
            values.put(
                    "author",
                    post.author()
                            .flatMap(profiles::find)
                            .map(UserProfile::nicename)
                            .orElse(""));
        }
        return values;
    }

    /** The lowest-id category of the post with its ancestors, else the default category's bare slug, else nothing. */
    private String categoryPath(PostSnapshot post) {
        Optional<TermSnapshot> category = terms.postTerms(post.id(), "category").stream()
                .min(Comparator.comparingLong(term -> term.id().value()));
        if (category.isPresent()) {
            return hierarchicalSlug(category.get(), "category");
        }
        long fallback = number("default_category");
        Optional<TermSnapshot> defaultCategory =
                fallback > 0 ? terms.find(TermId.of(fallback), "category") : Optional.empty();
        return defaultCategory.map(TermSnapshot::slug).orElse("");
    }

    /**
     * The slugs of the term's ancestors, farthest first, then its own, joined with slashes. The ancestors are
     * WordPress's {@code get_ancestors} (none for a taxonomy without hierarchy), read as stored.
     */
    private String hierarchicalSlug(TermSnapshot term, String taxonomy) {
        boolean hierarchical =
                taxonomies.find(taxonomy).map(TaxonomyDefinition::hierarchical).orElse(false);
        SiteId siteId = site.siteId();
        List<TermId> ancestors = hierarchical
                ? TermHierarchy.ancestors(term.id(), id -> storedTermParent(siteId, taxonomy, id))
                : List.of();
        List<String> slugs = new ArrayList<>();
        for (int i = ancestors.size() - 1; i >= 0; i--) {
            storedTerm(siteId, taxonomy, ancestors.get(i)).ifPresent(ancestor -> slugs.add(ancestor.slug()));
        }
        slugs.add(term.slug());
        return String.join("/", slugs);
    }

    /** The stored parent of the term when that parent is a term of the same taxonomy, as the taxonomy module reads it. */
    private Optional<TermId> storedTermParent(SiteId siteId, String taxonomy, TermId id) {
        return storedTerm(siteId, taxonomy, id)
                .flatMap(Node::parent)
                .map(TermId::of)
                .filter(parent -> storedTerm(siteId, taxonomy, parent).isPresent());
    }

    /** The term's stored parent and slug, read once per request. */
    private Optional<Node> storedTerm(SiteId siteId, String taxonomy, TermId id) {
        TermKey key = new TermKey(siteId, taxonomy, id.value());
        Optional<Node> held = storedTerms.get(key);
        if (held == null) {
            held = termRows.findTerm(siteId, id, taxonomy)
                    .map((TermEntity row) -> new Node(Optional.ofNullable(row.parentId), row.slug));
            storedTerms.put(key, held);
        }
        return held;
    }

    /** WordPress's {@code get_page_uri}: the ancestors' slugs, farthest first, then the post's own. */
    private String uri(PostSnapshot post) {
        String parents = parentPath(post);
        return parents + post.slug();
    }

    /** The ancestors' slugs, farthest first, each followed by a slash; empty for a top-level post. */
    private String parentPath(PostSnapshot post) {
        SiteId siteId = site.siteId();
        List<PostId> ancestors = Hierarchy.ancestors(
                post.id(),
                post.parent(),
                id -> storedPost(siteId, id).flatMap(Node::parent).map(PostId::of));
        StringBuilder path = new StringBuilder();
        for (PostId ancestor : ancestors) {
            Optional<Node> row = storedPost(siteId, ancestor);
            if (row.isPresent() && !PostRules.phpEmpty(row.get().slug())) {
                path.insert(0, row.get().slug() + "/");
            }
        }
        return path.toString();
    }

    /** The post's stored parent and slug, read once per request. */
    private Optional<Node> storedPost(SiteId siteId, PostId id) {
        PostKey key = new PostKey(siteId, id.value());
        Optional<Node> held = storedPosts.get(key);
        if (held == null) {
            held = posts.findPost(siteId, id)
                    .map((PostEntity row) -> new Node(Optional.ofNullable(row.parentId), row.slug));
            storedPosts.put(key, held);
        }
        return held;
    }

    void postSaved(@Observes(notifyObserver = Reception.IF_EXISTS) PostSaved event) {
        storedPosts.clear();
    }

    void postTrashed(@Observes(notifyObserver = Reception.IF_EXISTS) PostTrashed event) {
        storedPosts.clear();
    }

    void postRestored(@Observes(notifyObserver = Reception.IF_EXISTS) PostRestored event) {
        storedPosts.clear();
    }

    void postDeleted(@Observes(notifyObserver = Reception.IF_EXISTS) PostDeleted event) {
        storedPosts.clear();
    }

    void parentChanged(@Observes(notifyObserver = Reception.IF_EXISTS) PostParentChanged event) {
        storedPosts.clear();
    }

    void attachmentAdded(@Observes(notifyObserver = Reception.IF_EXISTS) AttachmentAdded event) {
        storedPosts.clear();
    }

    void attachmentEdited(@Observes(notifyObserver = Reception.IF_EXISTS) AttachmentEdited event) {
        storedPosts.clear();
    }

    void termCreated(@Observes(notifyObserver = Reception.IF_EXISTS) TermCreated event) {
        storedTerms.clear();
    }

    void termUpdated(@Observes(notifyObserver = Reception.IF_EXISTS) TermUpdated event) {
        storedTerms.clear();
    }

    void termDeleted(@Observes(notifyObserver = Reception.IF_EXISTS) TermDeleted event) {
        storedTerms.clear();
    }

    @Override
    public String term(String taxonomy, TermSnapshot term) {
        Optional<TaxonomyDefinition> definition = taxonomies.find(taxonomy);
        String slug = formatSlug(taxonomy, term.slug());
        Optional<String> permastruct = definition.flatMap(structure()::taxonomyStructure);
        if (permastruct.isEmpty()) {
            return plainTerm(taxonomy, term.id().value(), slug);
        }
        boolean hierarchical = definition
                .flatMap(TaxonomyDefinition::rewrite)
                .map(TaxonomyDefinition.Rewrite::hierarchical)
                .orElse(false);
        String path = hierarchical ? hierarchicalSlug(term, taxonomy) : slug;
        return pretty(permastruct.get().replace("%" + taxonomy + "%", path));
    }

    /** The plain-mode term link: the category's id, the taxonomy's query variable, or taxonomy and term. */
    String plainTerm(String taxonomy, long id, String slug) {
        if (taxonomy.equals("category")) {
            return urls.home("?cat=" + id);
        }
        Optional<String> queryVar = taxonomies.find(taxonomy).flatMap(TaxonomyDefinition::queryVar);
        String value = formatSlug(taxonomy, slug);
        return queryVar.isPresent()
                ? urls.home("?" + queryVar.get() + "=" + value)
                : urls.home("?taxonomy=" + taxonomy + "&term=" + value);
    }

    /** A post format term's slug without any {@code post-format-} in it, as WordPress's format links name it. */
    private static String formatSlug(String taxonomy, String slug) {
        return taxonomy.equals("post_format") ? slug.replace(POST_FORMAT_PREFIX, "") : slug;
    }

    @Override
    public String author(UserProfile author) {
        return author(author.id().value(), author.nicename());
    }

    /** The author archive of the user {@code id} with {@code nicename} (empty for a user without profile). */
    String author(long id, String nicename) {
        return structure()
                .authorStructure()
                .map(permastruct -> pretty(permastruct.replace("%author%", nicename)))
                .orElseGet(() -> urls.home("?author=" + id));
    }

    @Override
    public String year(int year) {
        return date(structure().yearStructure(), year, 0, 0);
    }

    @Override
    public String month(int year, int month) {
        return date(structure().monthStructure(), year, month, 0);
    }

    @Override
    public String day(int year, int month, int day) {
        return date(structure().dateStructure(), year, month, day);
    }

    private String date(Optional<String> permastruct, int year, int month, int day) {
        if (permastruct.isEmpty()) {
            // the year as given, never padded, as WordPress's date links write it; month and day zeroised
            StringBuilder value = new StringBuilder("?m=").append(year);
            if (month > 0) {
                value.append(String.format(Locale.ROOT, "%02d", month));
                if (day > 0) {
                    value.append(String.format(Locale.ROOT, "%02d", day));
                }
            }
            return urls.home(value.toString());
        }
        Map<String, String> values = new LinkedHashMap<>();
        values.put("year", Integer.toString(year));
        values.put("monthnum", String.format(Locale.ROOT, "%02d", month));
        values.put("day", String.format(Locale.ROOT, "%02d", day));
        return pretty(TagValues.substitute(permastruct.get(), values, false));
    }

    @Override
    public String search(String query) {
        String encoded = Slugs.phpUrlencode(query);
        return structure()
                .searchStructure()
                .map(permastruct -> pretty(permastruct.replace("%search%", encoded.replace("%2F", "/"))))
                .orElseGet(() -> urls.home("?s=" + encoded));
    }

    @Override
    public Optional<String> postTypeArchive(String type) {
        if (type.equals("post")) {
            long postsPage = number("page_for_posts");
            if (option("show_on_front").equals("page") && postsPage > 0) {
                return posts.findPost(site.siteId(), PostId.of(postsPage))
                        .map(PostEntity::toSnapshot)
                        .map(this::post);
            }
            return Optional.of(urls.home());
        }
        Optional<PostTypeDefinition> definition = types.find(type).filter(PostTypeDefinition::hasArchive);
        if (definition.isEmpty()) {
            return Optional.empty();
        }
        if (!plain() && definition.get().rewrite().isPresent()) {
            return structure().postTypeArchive(definition.get()).map(this::pretty);
        }
        return Optional.of(urls.home("?post_type=" + definition.get().key()));
    }

    @Override
    public String postFormat(String format) {
        return structure()
                .postFormatStructure()
                .map(permastruct -> pretty(permastruct.replace("%post_format%", format)))
                .orElseGet(() -> urls.home("?post_format=" + format));
    }

    @Override
    public String paged(String requestPathAndQuery, long n) {
        // WordPress reads REQUEST_URI as wp_magic_quotes left it: slashed
        return PagenumLinks.link(
                urls.home(), PhpStrings.addslashes(requestPathAndQuery), option("permalink_structure"), n, false);
    }

    /** {@code home_url(path)} with the trailing-slash rule, as every pretty link is composed. */
    private String pretty(String path) {
        return structure().trailing(urls.home(path));
    }

    private String option(String name) {
        return site.options().string(name, "");
    }

    private long number(String name) {
        return site.options().number(name, 0);
    }

    /**
     * PHP's {@code is_numeric} for a slug: digits with an optional fraction and an optional exponent ({@code 1e5},
     * {@code 1e-5}); nothing else a sanitized slug can hold is numeric.
     */
    static boolean phpNumeric(String text) {
        int i = 0;
        int length = text.length();
        if (i < length && (text.charAt(i) == '-' || text.charAt(i) == '+')) {
            i++;
        }
        int wholeDigits = digitsFrom(text, i);
        i += wholeDigits;
        int fractionDigits = 0;
        if (i < length && text.charAt(i) == '.') {
            fractionDigits = digitsFrom(text, i + 1);
            i += 1 + fractionDigits;
        }
        if (wholeDigits + fractionDigits == 0) {
            return false;
        }
        if (i < length && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            i++;
            if (i < length && (text.charAt(i) == '-' || text.charAt(i) == '+')) {
                i++;
            }
            int exponentDigits = digitsFrom(text, i);
            if (exponentDigits == 0) {
                return false;
            }
            i += exponentDigits;
        }
        return i == length;
    }

    private static int digitsFrom(String text, int start) {
        int i = start;
        while (i < text.length() && isAsciiDigit(text.charAt(i))) {
            i++;
        }
        return i - start;
    }

    private static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static String withoutTrailingSlashes(String path) {
        int end = path.length();
        while (end > 0 && path.charAt(end - 1) == '/') {
            end--;
        }
        return path.substring(0, end);
    }
}
