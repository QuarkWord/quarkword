package org.quarkword.theme.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.PostId;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.SiteContext;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.theme.TemplateNames;
import org.quarkword.core.theme.TemplateNames.DefaultTemplateType;
import org.quarkword.core.theme.ThemeTermNames;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.security.Capabilities;
import org.quarkword.security.UserProfiles;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermField;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;
import org.quarkword.taxonomy.ThemeTermPosts;
import org.quarkword.taxonomy.ThemeTermPosts.ThemeTermPost;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.BlockTemplate;
import org.quarkword.theme.BlockTemplates;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.ThemeJsonLists;
import org.quarkword.theme.ThemeJsonLists.CustomTemplateEntry;
import org.quarkword.theme.ThemeRegistry;

/**
 * The block templates of the current site's active theme: its published {@code wp_template} rows, read through the
 * {@code wp_theme} term on every call, and its template files, indexed once per installed theme when the bean is made.
 * Each theme's index maps every {@code .html} file (the extension in any case) under the theme's own templates folder,
 * at any depth, to its slug (the path below the folder without the extension), in the order of the theme's file index;
 * dot-named files and folders are never in it. Its template part files are indexed alike, for the block templates
 * view. Nothing is kept per site.
 *
 * <p>A row whose title is empty in PHP's sense ({@code ""} or {@code "0"}) or equal to its slug, and whose excerpt is
 * empty in that sense, gets the title WordPress derives for a slug of the hierarchy, once, when it becomes a
 * {@link BlockTemplate}: for {@code single-{type}-{slug}}, {@code page-{slug}}, {@code author-{nicename}},
 * {@code category-{slug}}, {@code tag-{slug}} and {@code taxonomy-{taxonomy}-{slug}} the object's name after its
 * kind ({@code Post: First post}, {@code Page: About}, {@code Author: Jane Doe}, {@code Category: News},
 * {@code Genre: Sci-Fi &amp; more}), or {@code Not found: Post (slug)} and {@code Deleted author: nicename} when it is
 * missing; an author is a user of the current site who can {@code edit_posts}, anyone else is missing. Posts count only
 * when published; names are the stored ones, unescaped; a type or taxonomy that is not registered leaves the title as
 * stored. With several types matching a {@code single-} slug, the types are tried in registration order and the first
 * whose post is found wins; with none found, the last one names the missing post.
 */
@ApplicationScoped
public class ThemeBlockTemplates implements BlockTemplates {

    private static final String TEMPLATE = "wp_template";
    /** The meta key the Site Editor sets on a template it made from one of its suggestions. */
    private static final String SUGGESTION = "is_wp_suggestion";

    private static final String HTML = ".html";

    private static final String SINGLE = "single-";
    private static final String PAGE = "page-";
    private static final String AUTHOR = "author-";
    private static final String CATEGORY = "category-";
    private static final String TAG = "tag-";
    private static final String TAXONOMY = "taxonomy-";

    /** How many posts of one slug are read to find the one whose stored slug is exactly the asked one. */
    private static final int PUBLISHED_PROBE = 20;

    private final ThemeRegistry registry;
    private final ThemeTermPosts themePosts;
    private final Posts posts;
    private final BlockRenders renders;
    private final PostTypes types;
    private final Taxonomies taxonomies;
    private final Terms terms;
    private final UserProfiles users;
    private final Capabilities capabilities;
    private final SiteContext site;

    /** Each installed theme's template files by slug, keyed by the theme's stylesheet. */
    private final Map<String, Map<String, ThemeFile>> files;

    /** Each installed theme's template part files by slug, keyed by the theme's stylesheet. */
    private final Map<String, Map<String, ThemeFile>> parts;

    @Inject
    public ThemeBlockTemplates(
            ThemeRegistry registry,
            ThemeTermPosts themePosts,
            Posts posts,
            BlockRenders renders,
            PostTypes types,
            Taxonomies taxonomies,
            Terms terms,
            UserProfiles users,
            Capabilities capabilities,
            SiteContext site) {
        this.registry = registry;
        this.themePosts = themePosts;
        this.posts = posts;
        this.renders = renders;
        this.types = types;
        this.taxonomies = taxonomies;
        this.terms = terms;
        this.users = users;
        this.capabilities = capabilities;
        this.site = site;
        Map<String, Map<String, ThemeFile>> index = new HashMap<>();
        Map<String, Map<String, ThemeFile>> partIndex = new HashMap<>();
        for (InstalledTheme theme : registry.all()) {
            index.put(theme.stylesheet(), index(theme, theme.templatesFolder()));
            partIndex.put(theme.stylesheet(), index(theme, theme.partsFolder()));
        }
        this.files = Collections.unmodifiableMap(index);
        this.parts = Collections.unmodifiableMap(partIndex);
    }

    /** The theme's {@code .html} files under {@code folder} by slug, in index order. */
    private static Map<String, ThemeFile> index(InstalledTheme theme, String folder) {
        String prefix = folder + "/";
        Map<String, ThemeFile> bySlug = new LinkedHashMap<>();
        for (ThemeFile file : theme.files(folder)) {
            String path = file.path();
            if (path.startsWith(prefix) && endsWithHtml(path)) {
                bySlug.putIfAbsent(path.substring(prefix.length(), path.length() - HTML.length()), file);
            }
        }
        return Collections.unmodifiableMap(bySlug);
    }

    /** Whether the path ends with {@code .html} in any ASCII case, as PHP's byte-wise lower-casing compares it. */
    private static boolean endsWithHtml(String path) {
        if (path.length() < HTML.length()) {
            return false;
        }
        int start = path.length() - HTML.length();
        for (int i = 0; i < HTML.length(); i++) {
            char c = path.charAt(start + i);
            char lower = c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
            if (lower != HTML.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public List<BlockTemplate> find(List<String> slugs) {
        if (slugs == null || slugs.isEmpty()) {
            return List.of();
        }
        ActiveThemeView view = registry.active();
        if (!supportsBlockTemplates(view)) {
            return List.of();
        }
        return resolve(view, slugs);
    }

    /**
     * {@link #find}'s answer for the theme {@code view} shows, whether or not it supports block templates: WordPress's
     * template lookup over REST resolves on any theme.
     */
    List<BlockTemplate> resolve(ActiveThemeView view, List<String> slugs) {
        if (slugs == null || slugs.isEmpty()) {
            return List.of();
        }
        // the asked slugs, each once, at its last position (WordPress's array_flip keeps the last index of a repeated
        // slug); a null element asks for nothing
        Map<String, Integer> positions = new LinkedHashMap<>();
        for (int i = 0; i < slugs.size(); i++) {
            String slug = slugs.get(i);
            if (slug != null) {
                positions.put(slug, i);
            }
        }
        if (positions.isEmpty()) {
            return List.of();
        }
        // sanitised for the rows as WordPress's post_name__in is: a byte that is not UTF-8 (an unpaired surrogate) is
        // stripped there, so page- plus such a byte asks for page
        List<ThemeTermPost> rows =
                themePosts.templates(TEMPLATE, themeNames(view), new ArrayList<>(positions.keySet()), positions.size());
        List<BlockTemplate> found = new ArrayList<>(fromRows(view, rows));
        found.addAll(fromFiles(view, positions.keySet(), stored(rows)));
        // the registry of plugin templates is empty in QuarkWord
        List<BlockTemplate> sorted = new ArrayList<>(found);
        // a row's stored slug that was not asked as such sorts at position 0, as WordPress's priority map has it
        sorted.sort(
                (a, b) -> Integer.compare(positions.getOrDefault(a.slug(), 0), positions.getOrDefault(b.slug(), 0)));
        return List.copyOf(sorted);
    }

    @Override
    public List<BlockTemplate> all() {
        ActiveThemeView view = registry.active();
        if (!supportsBlockTemplates(view)) {
            return List.of();
        }
        List<ThemeTermPost> rows = themePosts.templates(TEMPLATE, themeNames(view));
        List<BlockTemplate> found = new ArrayList<>(fromRows(view, rows));
        found.addAll(fromFiles(view, null, stored(rows)));
        return List.copyOf(found);
    }

    /**
     * The template files of the theme {@code view} shows, then of its parent, in index order, leaving out the slugs in
     * {@code taken} and, for the parent, the slugs the theme has: the file half of {@link #all()}.
     */
    List<BlockTemplate> files(ActiveThemeView view, Set<String> taken) {
        return fromFiles(view, null, taken);
    }

    /** The template part files by slug of an installed theme, in index order; empty for any other name. */
    Map<String, ThemeFile> partFiles(String stylesheet) {
        return parts.getOrDefault(stylesheet, Map.of());
    }

    /** WordPress's {@code block-templates} support: a block theme, or a theme with a {@code theme.json}. */
    private static boolean supportsBlockTemplates(ActiveThemeView view) {
        return view.theme().supports().has("block-templates");
    }

    /** The {@code wp_theme} term names the theme's rows are stored under. */
    private static List<String> themeNames(ActiveThemeView view) {
        return ThemeTermNames.of(view.theme().stylesheet(), view.theme().info().compatibleWith());
    }

    private static Set<String> stored(List<ThemeTermPost> rows) {
        Set<String> slugs = new HashSet<>();
        for (ThemeTermPost row : rows) {
            slugs.add(row.slug());
        }
        return slugs;
    }

    /** The rows' templates in the rows' order; a row the viewer cannot read is left out. */
    private List<BlockTemplate> fromRows(ActiveThemeView view, List<ThemeTermPost> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<PostId> ids = new ArrayList<>(rows.size());
        for (ThemeTermPost row : rows) {
            ids.add(row.id());
        }
        Map<PostId, PostSnapshot> read = new HashMap<>();
        for (PostSnapshot post : posts.find(ids)) {
            read.put(post.id(), post);
        }
        String stylesheet = view.theme().stylesheet();
        List<BlockTemplate> out = new ArrayList<>(rows.size());
        for (ThemeTermPost row : rows) {
            PostSnapshot post = read.get(row.id());
            if (post == null) {
                continue;
            }
            String slug = row.slug();
            Optional<ThemeFile> file = file(view, slug);
            List<String> postTypes = file.isPresent() ? postTypes(view.themeJsonLists(), slug) : List.of();
            out.add(new BlockTemplate(
                    stylesheet + "//" + slug,
                    stylesheet,
                    slug,
                    BlockTemplate.CUSTOM,
                    Optional.of(row.id()),
                    file.isPresent(),
                    !isDefaultType(slug) && !isSuggestion(post),
                    rowTitle(slug, post),
                    postTypes,
                    renders.applyBlockHooksToTemplate(post.content(), Optional.of(post)),
                    file));
        }
        return out;
    }

    /**
     * The template files of the theme, then of its parent, whose slug is in {@code asked} (every slug when it is
     * {@code null}) and not in {@code taken}; a file that can no longer be read counts as absent.
     */
    private List<BlockTemplate> fromFiles(ActiveThemeView view, Set<String> asked, Set<String> taken) {
        Set<String> seen = new LinkedHashSet<>(taken);
        List<BlockTemplate> out = new ArrayList<>();
        for (InstalledTheme theme : view.chain()) {
            for (Map.Entry<String, ThemeFile> entry :
                    files.getOrDefault(theme.stylesheet(), Map.of()).entrySet()) {
                String slug = entry.getKey();
                if ((asked != null && !asked.contains(slug)) || seen.contains(slug)) {
                    continue;
                }
                Optional<BlockTemplate> template = fileTemplate(view, slug, entry.getValue());
                if (template.isEmpty()) {
                    continue;
                }
                seen.add(slug);
                out.add(template.get());
            }
        }
        return out;
    }

    /**
     * The template WordPress builds from the template file {@code file} of slug {@code slug} under the theme
     * {@code view} shows (its own file or its parent's): the active stylesheet's id, the default type's title, else
     * the {@code customTemplates} title, else the slug. Empty when the file can no longer be read.
     */
    Optional<BlockTemplate> fileTemplate(ActiveThemeView view, String slug, ThemeFile file) {
        Optional<byte[]> bytes = file.read();
        if (bytes.isEmpty()) {
            return Optional.empty();
        }
        String stylesheet = view.theme().stylesheet();
        ThemeJsonLists lists = view.themeJsonLists();
        DefaultTemplateType type = TemplateNames.defaultTypes().get(slug);
        return Optional.of(new BlockTemplate(
                stylesheet + "//" + slug,
                stylesheet,
                slug,
                BlockTemplate.THEME,
                Optional.empty(),
                true,
                type == null,
                type != null ? type.title() : customTitle(lists, slug),
                postTypes(lists, slug),
                renders.applyBlockHooksToTemplate(new String(bytes.get(), StandardCharsets.UTF_8), Optional.empty()),
                Optional.of(file)));
    }

    /**
     * A row's title: its post title, or the title WordPress derives for its slug when the title is empty or the slug
     * and the excerpt is empty (see the class description).
     */
    private String rowTitle(String slug, PostSnapshot post) {
        return rowText(slug, post.title(), post.excerpt()).title();
    }

    /**
     * A row's title and description: its post title and excerpt, or, when the title is empty in PHP's sense or the
     * slug and the excerpt is empty in that sense, the title WordPress derives for its slug (see the class
     * description) and, when the object it names was found, the description {@code Template for <its name>}; a
     * missing object leaves the excerpt as the description.
     */
    RowText rowText(String slug, String storedTitle, String storedExcerpt) {
        String title = storedTitle == null ? "" : storedTitle;
        String excerpt = storedExcerpt == null ? "" : storedExcerpt;
        if ((!phpEmpty(title) && !title.equals(slug)) || !phpEmpty(excerpt)) {
            return new RowText(title, excerpt);
        }
        return derivedTitle(slug)
                .map(derived -> new RowText(
                        derived.title(),
                        derived.name().map(name -> "Template for " + name).orElse(excerpt)))
                .orElseGet(() -> new RowText(title, excerpt));
    }

    /** A row's title and description. */
    record RowText(String title, String description) {}

    /** A derived title and the name of the object it names, when that was found. */
    private record Derived(String title, Optional<String> name) {

        static Derived found(String kind, String name) {
            return new Derived(kind + ": " + name, Optional.of(name));
        }

        static Derived missing(String title) {
            return new Derived(title, Optional.empty());
        }
    }

    /** The title WordPress derives for a slug of the hierarchy; empty for any other slug. */
    private Optional<Derived> derivedTitle(String slug) {
        if (slug.startsWith(SINGLE)) {
            return singleTitle(slug.substring(SINGLE.length()));
        }
        if (slug.startsWith(PAGE)) {
            return types.find("page").map(page -> postTitle(page, slug.substring(PAGE.length())));
        }
        if (slug.startsWith(AUTHOR)) {
            String nicename = slug.substring(AUTHOR.length());
            // only a user of this site who can edit posts is an author, as WordPress's author lookup has it
            return Optional.of(users.findByNicename(nicename)
                    .filter(user -> capabilities.userCan(user.id(), site.siteId(), "edit_posts", Optional.empty()))
                    .map(user -> Derived.found("Author", user.displayName()))
                    .orElse(Derived.missing("Deleted author: " + nicename)));
        }
        if (slug.startsWith(CATEGORY)) {
            return taxonomies.find("category").map(tax -> termTitle(tax, slug.substring(CATEGORY.length())));
        }
        if (slug.startsWith(TAG)) {
            return taxonomies.find("post_tag").map(tax -> termTitle(tax, slug.substring(TAG.length())));
        }
        if (slug.startsWith(TAXONOMY)) {
            return taxonomyTitle(slug.substring(TAXONOMY.length()));
        }
        return Optional.empty();
    }

    /**
     * {@code single-{type}-{slug}}: the registered types, in registration order, whose name and a hyphen start
     * {@code rest}; the first whose post is found names it, else the last one names the missing post.
     */
    private Optional<Derived> singleTitle(String rest) {
        Optional<Derived> title = Optional.empty();
        for (PostTypeDefinition type : types.all()) {
            String prefix = type.key() + "-";
            if (!rest.startsWith(prefix)) {
                continue;
            }
            String name = rest.substring(prefix.length());
            Optional<PostSnapshot> found = publishedPost(type.key(), name);
            if (found.isPresent()) {
                return Optional.of(Derived.found(singular(type.labels()), titleOf(found.get())));
            }
            title = Optional.of(Derived.missing(notFound(type.labels(), name)));
        }
        return title;
    }

    /** {@code taxonomy-{taxonomy}-{slug}}, the taxonomies tried as {@link #singleTitle} tries the types. */
    private Optional<Derived> taxonomyTitle(String rest) {
        Optional<Derived> title = Optional.empty();
        for (TaxonomyDefinition taxonomy : taxonomies.all()) {
            String prefix = taxonomy.key() + "-";
            if (!rest.startsWith(prefix)) {
                continue;
            }
            String name = rest.substring(prefix.length());
            Optional<TermSnapshot> found = term(taxonomy.key(), name);
            if (found.isPresent()) {
                return Optional.of(
                        Derived.found(singular(taxonomy.labels()), found.get().name()));
            }
            title = Optional.of(Derived.missing(notFound(taxonomy.labels(), name)));
        }
        return title;
    }

    private Derived postTitle(PostTypeDefinition type, String name) {
        return publishedPost(type.key(), name)
                .map(post -> Derived.found(singular(type.labels()), titleOf(post)))
                .orElseGet(() -> Derived.missing(notFound(type.labels(), name)));
    }

    private Derived termTitle(TaxonomyDefinition taxonomy, String name) {
        return term(taxonomy.key(), name)
                .map(term -> Derived.found(singular(taxonomy.labels()), term.name()))
                .orElseGet(() -> Derived.missing(notFound(taxonomy.labels(), name)));
    }

    /** The newest published post of {@code type} whose slug is exactly {@code name}. */
    private Optional<PostSnapshot> publishedPost(String type, String name) {
        if (name.isEmpty()) {
            return Optional.empty();
        }
        PostQuery query = PostQuery.builder()
                .types(type)
                .statuses("publish")
                .name(name)
                .noFoundRows(true)
                .perPage(PUBLISHED_PROBE)
                .build();
        for (PostSnapshot post : posts.query(query).posts()) {
            if (name.equals(post.slug()) && "publish".equals(post.status())) {
                return Optional.of(post);
            }
        }
        return Optional.empty();
    }

    private Optional<TermSnapshot> term(String taxonomy, String name) {
        if (name.isEmpty()) {
            return Optional.empty();
        }
        return terms.findBy(taxonomy, TermField.SLUG, name);
    }

    private static String titleOf(PostSnapshot post) {
        return post.title() == null ? "" : post.title();
    }

    private static String singular(Map<String, String> labels) {
        return labels.getOrDefault("singular_name", "");
    }

    private static String notFound(Map<String, String> labels, String name) {
        return "Not found: " + singular(labels) + " (" + name + ")";
    }

    /** PHP's {@code empty()} for a text: {@code ""} and {@code "0"}. */
    private static boolean phpEmpty(String text) {
        return text.isEmpty() || text.equals("0");
    }

    /** The template file of {@code slug} in the theme, else in its parent. */
    Optional<ThemeFile> file(ActiveThemeView view, String slug) {
        for (InstalledTheme theme : view.chain()) {
            ThemeFile file = files.getOrDefault(theme.stylesheet(), Map.of()).get(slug);
            if (file != null) {
                return Optional.of(file);
            }
        }
        return Optional.empty();
    }

    static boolean isDefaultType(String slug) {
        return TemplateNames.defaultTypes().containsKey(slug);
    }

    /**
     * Whether the row was made from one of the Site Editor's suggestions: its first {@code is_wp_suggestion} value is
     * not empty in PHP's sense. Absent, null, false, zero, {@code ""}, {@code "0"} and an empty list are empty; any
     * other text ({@code "false"}, {@code "0.0"}, a space) is not, and neither is an object (a PHP object, which PHP
     * never takes as empty; a PHP array with keys is never empty either).
     */
    static boolean isSuggestion(PostSnapshot post) {
        List<JsonNode> values = post.meta(SUGGESTION);
        if (values.isEmpty()) {
            return false;
        }
        JsonNode value = values.get(0);
        if (value == null || value.isNull() || value.isMissingNode()) {
            return false;
        }
        if (value.isBoolean()) {
            return value.booleanValue();
        }
        if (value.isNumber()) {
            return value.decimalValue().signum() != 0;
        }
        if (value.isTextual()) {
            return !value.textValue().isEmpty() && !value.textValue().equals("0");
        }
        if (value.isArray()) {
            return !value.isEmpty();
        }
        return true;
    }

    /** The {@code customTemplates} title when PHP takes it as true (neither empty nor {@code "0"}), else the slug. */
    static String customTitle(ThemeJsonLists lists, String slug) {
        CustomTemplateEntry entry = lists.customTemplates().get(slug);
        if (entry == null || entry.title().isEmpty() || entry.title().equals("0")) {
            return slug;
        }
        return entry.title();
    }

    static List<String> postTypes(ThemeJsonLists lists, String slug) {
        CustomTemplateEntry entry = lists.customTemplates().get(slug);
        return entry == null ? List.of() : entry.postTypes();
    }
}
