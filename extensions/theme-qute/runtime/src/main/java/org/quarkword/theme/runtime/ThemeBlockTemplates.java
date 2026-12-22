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
import org.quarkword.core.theme.TemplateNames;
import org.quarkword.core.theme.TemplateNames.DefaultTemplateType;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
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
 * dot-named files and folders are never in it. Nothing is kept per site.
 */
@ApplicationScoped
public class ThemeBlockTemplates implements BlockTemplates {

    private static final String TEMPLATE = "wp_template";
    /** The meta key the Site Editor sets on a template it made from one of its suggestions. */
    private static final String SUGGESTION = "is_wp_suggestion";

    private static final String HTML = ".html";

    private final ThemeRegistry registry;
    private final ThemeTermPosts themePosts;
    private final Posts posts;
    private final BlockRenders renders;

    /** Each installed theme's template files by slug, keyed by the theme's stylesheet. */
    private final Map<String, Map<String, ThemeFile>> files;

    @Inject
    public ThemeBlockTemplates(ThemeRegistry registry, ThemeTermPosts themePosts, Posts posts, BlockRenders renders) {
        this.registry = registry;
        this.themePosts = themePosts;
        this.posts = posts;
        this.renders = renders;
        Map<String, Map<String, ThemeFile>> index = new HashMap<>();
        for (InstalledTheme theme : registry.all()) {
            index.put(theme.stylesheet(), index(theme));
        }
        this.files = Collections.unmodifiableMap(index);
    }

    /** The theme's template files by slug, in index order. */
    private static Map<String, ThemeFile> index(InstalledTheme theme) {
        String prefix = theme.templatesFolder() + "/";
        Map<String, ThemeFile> bySlug = new LinkedHashMap<>();
        for (ThemeFile file : theme.files(theme.templatesFolder())) {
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

    /** WordPress's {@code block-templates} support: a block theme, or a theme with a {@code theme.json}. */
    private static boolean supportsBlockTemplates(ActiveThemeView view) {
        return view.theme().supports().has("block-templates");
    }

    /**
     * The names the theme's rows are stored under: its stylesheet, then the name it declares itself compatible with
     * (its own declaration only, never its parent's) when that is another, non-empty name.
     */
    private static List<String> themeNames(ActiveThemeView view) {
        String stylesheet = view.theme().stylesheet();
        return view.theme()
                .info()
                .compatibleWith()
                .filter(name -> !name.isEmpty() && !name.equals(stylesheet))
                .map(name -> List.of(stylesheet, name))
                .orElseGet(() -> List.of(stylesheet));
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
                    post.title(),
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
        String stylesheet = view.theme().stylesheet();
        ThemeJsonLists lists = view.themeJsonLists();
        Set<String> seen = new LinkedHashSet<>(taken);
        List<BlockTemplate> out = new ArrayList<>();
        for (InstalledTheme theme : view.chain()) {
            for (Map.Entry<String, ThemeFile> entry :
                    files.getOrDefault(theme.stylesheet(), Map.of()).entrySet()) {
                String slug = entry.getKey();
                if ((asked != null && !asked.contains(slug)) || seen.contains(slug)) {
                    continue;
                }
                Optional<byte[]> bytes = entry.getValue().read();
                if (bytes.isEmpty()) {
                    continue;
                }
                seen.add(slug);
                DefaultTemplateType type = TemplateNames.defaultTypes().get(slug);
                out.add(new BlockTemplate(
                        stylesheet + "//" + slug,
                        stylesheet,
                        slug,
                        BlockTemplate.THEME,
                        Optional.empty(),
                        true,
                        type == null,
                        type != null ? type.title() : customTitle(lists, slug),
                        postTypes(lists, slug),
                        renders.applyBlockHooksToTemplate(
                                new String(bytes.get(), StandardCharsets.UTF_8), Optional.empty()),
                        Optional.of(entry.getValue())));
            }
        }
        return out;
    }

    /** The template file of {@code slug} in the theme, else in its parent. */
    private Optional<ThemeFile> file(ActiveThemeView view, String slug) {
        for (InstalledTheme theme : view.chain()) {
            ThemeFile file = files.getOrDefault(theme.stylesheet(), Map.of()).get(slug);
            if (file != null) {
                return Optional.of(file);
            }
        }
        return Optional.empty();
    }

    private static boolean isDefaultType(String slug) {
        return TemplateNames.defaultTypes().containsKey(slug);
    }

    /**
     * Whether the row was made from one of the Site Editor's suggestions: its first {@code is_wp_suggestion} value is
     * not empty in PHP's sense. Absent, null, false, zero, {@code ""}, {@code "0"} and an empty list are empty; any
     * other text ({@code "false"}, {@code "0.0"}, a space) is not, and neither is an object (a PHP object, which PHP
     * never takes as empty; a PHP array with keys is never empty either).
     */
    private static boolean isSuggestion(PostSnapshot post) {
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
    private static String customTitle(ThemeJsonLists lists, String slug) {
        CustomTemplateEntry entry = lists.customTemplates().get(slug);
        if (entry == null || entry.title().isEmpty() || entry.title().equals("0")) {
            return slug;
        }
        return entry.title();
    }

    private static List<String> postTypes(ThemeJsonLists lists, String slug) {
        CustomTemplateEntry entry = lists.customTemplates().get(slug);
        return entry == null ? List.of() : entry.postTypes();
    }
}
