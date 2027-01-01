package org.quarkword.theme.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.theme.BlockTemplatesView;
import org.quarkword.core.theme.TemplateNames;
import org.quarkword.core.theme.TemplateNames.DefaultTemplateType;
import org.quarkword.core.theme.ThemeTermNames;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.taxonomy.ThemeTermPosts;
import org.quarkword.taxonomy.ThemeTermPosts.TemplateRow;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.BlockTemplate;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.TemplateHierarchy;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.ThemeJsonLists.CustomTemplateEntry;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.ThemeTemplateParts;
import org.quarkword.theme.ThemeTemplateParts.PartFile;

/**
 * The block templates and template parts of the current site for the REST routes, as WordPress builds them: the
 * site's stored rows (read through their {@code wp_theme} terms, every call) and the active theme's files (from the
 * indexes {@link ThemeBlockTemplates} keeps per installed theme). Nothing is kept per site or between calls.
 *
 * <ul>
 *   <li>A list holds the published rows of the type under a {@code wp_theme} term named the active stylesheet or the
 *       name the theme declares itself compatible with, the newest first and the lower id first among equal dates;
 *       then the theme's files, then its parent's for slugs the theme has not, each in the theme's index order,
 *       leaving out the slugs of the listed rows. With {@code wpId} it holds that row alone, of any theme, when it is
 *       of the type and an auto-draft, draft or published; with {@code area} the parts of that area (a row matches
 *       through any of its area terms, a file through its {@code templateParts} entry; ignored with {@code wpId});
 *       with {@code postType} the templates offered for that type (a file by its {@code customTemplates} entry, else
 *       when it is no default type; a stored custom template unless its entry and theme file exclude the type; a
 *       type PHP reads as false filters the files alone). Lists
 *       are not limited to the block-templates support: a classic theme lists the rows stored for it.
 *   <li>An item {@code theme//slug} (split at the first {@code //}) is the newest row of the type under the term
 *       named exactly {@code theme} with the stored slug exactly {@code slug}, auto-draft, draft, published or
 *       trashed; else, when {@code theme} is the active stylesheet, the file of that name in the theme or its parent,
 *       resolved as the file system resolves it and kept inside the theme's folder of the type.
 *   <li>A stored template takes its id and theme from its first {@code wp_theme} term in WordPress's order (the
 *       collation of WordPress's term table): a row under {@code qwrest} and {@code aaa-theme} is
 *       {@code aaa-theme//<slug>}, listed for {@code qwrest} and hiding its file of that slug. It has a theme file when
 *       that term is the active stylesheet or its declared compatible name and the theme or its parent has the file.
 *       A stored template's title and description are derived as {@link ThemeBlockTemplates} derives a row's title; a
 *       stored part keeps its post title and excerpt.
 *   <li>A revision or autosave (the revisions module's, handed in by the caller) is its stored template's object with
 *       the revision's status {@code inherit}, author, dates, title, excerpt and content, and the revision's id as
 *       {@code wp_id}: its id and theme follow the template's first term as above.
 *   <li>The lookup resolves WordPress's hierarchy of the slug ({@link TemplateHierarchy#forSlug}) as the front's
 *       resolution resolves it, each entry without a final {@code .php} or {@code .html}; while the template found has
 *       empty content ({@code ""} or {@code "0"}) and the hierarchy has more entries, its first entry is dropped and it
 *       resolves again. A slug that PHP reads as false finds nothing.
 * </ul>
 *
 * <p>No id, slug or prefix makes a call throw; a name with a NUL or longer than the database or the file system holds
 * finds nothing.
 */
@ApplicationScoped
public class ThemeBlockTemplatesView implements BlockTemplatesView {

    /** The statuses of the rows a list shows. */
    private static final List<String> LISTED = List.of("publish");

    /** The statuses of the row a {@code wp_id} list shows. */
    private static final List<String> BY_ID = List.of("auto-draft", "draft", "publish");

    /** The statuses of the rows an item finds. */
    private static final List<String> FOUND = List.of("auto-draft", "draft", "publish", "trash");

    private static final String REVISION = "revision";
    private static final String ORIGIN = "origin";
    private static final String PUBLISH = "publish";

    private final ThemeRegistry registry;
    private final ThemeBlockTemplates templates;
    private final ThemeTermPosts themePosts;
    private final BlockRenders renders;
    private final TemplateHierarchy hierarchy;
    private final SiteContext site;

    @Inject
    public ThemeBlockTemplatesView(
            ThemeRegistry registry,
            ThemeBlockTemplates templates,
            ThemeTermPosts themePosts,
            BlockRenders renders,
            TemplateHierarchy hierarchy,
            SiteContext site) {
        this.registry = registry;
        this.templates = templates;
        this.themePosts = themePosts;
        this.renders = renders;
        this.hierarchy = hierarchy;
        this.site = site;
    }

    @Override
    public List<TemplateView> templates(String type, TemplateQuery query) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(query, "query");
        if (!known(type)) {
            return List.of();
        }
        ActiveThemeView view = registry.active();
        List<TemplateView> out = new ArrayList<>();
        if (query.wpId().isPresent()) {
            themePosts
                    .templateRow(query.wpId().get())
                    .filter(row -> type.equals(row.post().type())
                            && BY_ID.contains(row.post().status()))
                    .flatMap(row -> fromRow(view, type, row, row))
                    // with wp_id WordPress's query skips the area terms; only the post type is checked
                    .filter(found -> !TEMPLATE.equals(type) || rowFits(view, found, query))
                    .ifPresent(out::add);
            return List.copyOf(out);
        }
        Set<String> taken = new HashSet<>();
        // a wp_id of zero or less lists the stored rows a wp_id may show, and no file
        List<String> statuses = query.storedOnly() ? BY_ID : LISTED;
        for (TemplateRow row : themePosts.templateRows(type, statuses, themeNames(view), Optional.empty())) {
            Optional<TemplateView> found = fromRow(view, type, row, row);
            boolean fits = PART.equals(type)
                    ? query.area().map(area -> row.areas().contains(area)).orElse(true)
                    : found.isPresent() && rowFits(view, found.get(), query);
            if (found.isPresent() && fits) {
                out.add(found.get());
                taken.add(found.get().slug());
            }
        }
        if (query.storedOnly()) {
            return List.copyOf(out);
        }
        if (TEMPLATE.equals(type)) {
            for (BlockTemplate file : templates.files(view, taken)) {
                TemplateView found = fileView(file);
                if (fileFits(view, found, query)) {
                    out.add(found);
                }
            }
        } else {
            Set<String> seen = new HashSet<>(taken);
            for (InstalledTheme theme : view.chain()) {
                for (Map.Entry<String, ThemeFile> entry :
                        templates.partFiles(theme.stylesheet()).entrySet()) {
                    if (seen.contains(entry.getKey())) {
                        continue;
                    }
                    Optional<PartFile> part =
                            ThemeTemplateParts.fromFile(view, entry.getKey(), entry.getValue(), theme);
                    if (part.isEmpty()) {
                        continue;
                    }
                    seen.add(entry.getKey());
                    TemplateView found = partView(part.get());
                    if (query.area().isEmpty() || found.area().equals(query.area())) {
                        out.add(found);
                    }
                }
            }
        }
        return List.copyOf(out);
    }

    @Override
    public Optional<TemplateView> template(String id, String type, boolean fileOnly) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        int split = id.indexOf("//");
        if (!known(type) || split < 0) {
            return Optional.empty();
        }
        String theme = id.substring(0, split);
        String slug = id.substring(split + 2);
        if (theme.isEmpty() || slug.isEmpty()) {
            return Optional.empty();
        }
        ActiveThemeView view = registry.active();
        if (!fileOnly) {
            List<TemplateRow> rows = themePosts.templateRows(type, FOUND, List.of(theme), Optional.of(slug));
            if (!rows.isEmpty()) {
                return fromRow(view, type, rows.get(0), rows.get(0));
            }
        }
        if (!theme.equals(view.theme().stylesheet())) {
            return Optional.empty();
        }
        if (PART.equals(type)) {
            return ThemeTemplateParts.file(view, slug).map(this::partView);
        }
        for (InstalledTheme from : view.chain()) {
            String folder = from.templatesFolder();
            Optional<ThemeFile> file = from.resolvedFile(folder, folder + "/" + slug + ".html");
            if (file.isPresent()) {
                Optional<BlockTemplate> found = templates.fileTemplate(view, slug, file.get());
                if (found.isPresent()) {
                    return Optional.of(fileView(found.get()));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<TemplateView> lookup(String slug, boolean isCustom, Optional<String> templatePrefix) {
        Objects.requireNonNull(slug, "slug");
        Objects.requireNonNull(templatePrefix, "templatePrefix");
        if (phpEmpty(slug)) {
            return Optional.empty();
        }
        ActiveThemeView view = registry.active();
        List<String> slugs = new ArrayList<>(hierarchy.forSlug(slug, isCustom, templatePrefix));
        Optional<TemplateView> found = Optional.empty();
        while (!slugs.isEmpty()) {
            found = resolved(view, slugs);
            if (found.isEmpty() || !phpEmpty(found.get().content())) {
                return found;
            }
            slugs.remove(0);
        }
        return found;
    }

    @Override
    public Optional<TemplateView> fromPost(PostId post, String type) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(type, "type");
        if (!known(type)) {
            return Optional.empty();
        }
        Optional<TemplateRow> row = themePosts.templateRow(post);
        if (row.isEmpty()) {
            return Optional.empty();
        }
        ActiveThemeView view = registry.active();
        PostSnapshot stored = row.get().post();
        if (type.equals(stored.type())) {
            return fromRow(view, type, row.get(), row.get());
        }
        if (REVISION.equals(stored.type()) && stored.parent().isPresent()) {
            return themePosts
                    .templateRow(stored.parent().get())
                    .filter(parent -> type.equals(parent.post().type()))
                    .flatMap(parent -> fromRow(view, type, parent, row.get()));
        }
        return Optional.empty();
    }

    @Override
    public Optional<TemplateView> fromRevision(PostId parent, String type, TemplateRevision revision) {
        Objects.requireNonNull(parent, "parent");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(revision, "revision");
        if (!known(type) || revision.id() <= 0) {
            return Optional.empty();
        }
        Optional<TemplateRow> row = themePosts
                .templateRow(parent)
                .filter(found -> type.equals(found.post().type()));
        if (row.isEmpty()) {
            return Optional.empty();
        }
        PostSnapshot owner = row.get().post();
        // the revision as WordPress's revision post: its own texts, author and time, its parent the template
        PostSnapshot own = new PostSnapshot(
                PostId.of(revision.id()),
                owner.site(),
                REVISION,
                "inherit",
                owner.id().value() + "-revision-v1",
                revision.title(),
                revision.content(),
                revision.excerpt(),
                revision.author(),
                Optional.of(owner.id()),
                0,
                Optional.of(revision.time()),
                revision.time(),
                revision.time(),
                "closed",
                "closed",
                "",
                false,
                "",
                Map.of(),
                0);
        return fromRow(registry.active(), type, row.get(), new TemplateRow(own, List.of(), List.of()));
    }

    /** The first template the hierarchy resolves to, as the front's resolution finds it. */
    private Optional<TemplateView> resolved(ActiveThemeView view, List<String> slugs) {
        List<String> names = new ArrayList<>(slugs.size());
        for (String slug : slugs) {
            names.add(withoutFileSuffix(slug));
        }
        List<BlockTemplate> found = templates.resolve(view, names);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        BlockTemplate first = found.get(0);
        if (first.wpId().isEmpty()) {
            return Optional.of(fileView(first));
        }
        return themePosts.templateRow(first.wpId().get()).flatMap(row -> fromRow(view, TEMPLATE, row, row));
    }

    /**
     * WordPress's template object of a stored post: the slug, theme terms, area terms and meta of {@code template},
     * the status, author, dates, title, excerpt and content of {@code stored} (the same row, or one of its revisions).
     * Empty without a theme term.
     */
    private Optional<TemplateView> fromRow(
            ActiveThemeView view, String type, TemplateRow template, TemplateRow stored) {
        if (template.themes().isEmpty()) {
            return Optional.empty();
        }
        PostSnapshot owner = template.post();
        PostSnapshot own = stored.post();
        String slug = owner.slug();
        String theme = template.themes().get(0);
        boolean part = PART.equals(type);
        boolean ownsFiles = themeNames(view).contains(theme);
        boolean hasThemeFile = ownsFiles
                && (part
                        ? ThemeTemplateParts.file(view, slug).isPresent()
                        : templates.file(view, slug).isPresent());
        // only templates get a derived title; a part keeps its stored title and excerpt
        ThemeBlockTemplates.RowText text = part
                ? new ThemeBlockTemplates.RowText(text(own.title()), text(own.excerpt()))
                : templates.rowText(slug, own.title(), own.excerpt());
        ZoneId zone = site.zone();
        return Optional.of(new TemplateView(
                theme + "//" + slug,
                theme,
                part
                        ? renders.applyBlockHooksToTemplatePart(own.content(), Optional.of(own))
                        : renders.applyBlockHooksToTemplate(own.content(), Optional.of(own)),
                slug,
                BlockTemplate.CUSTOM,
                origin(owner),
                type,
                text.description(),
                text.title(),
                own.status(),
                Optional.of(own.id()),
                hasThemeFile,
                part || (!ThemeBlockTemplates.isDefaultType(slug) && !ThemeBlockTemplates.isSuggestion(owner)),
                own.author(),
                part ? template.areas().stream().findFirst() : Optional.empty(),
                Optional.of(own.localModified(zone)),
                Optional.of(own.localDate(zone)),
                !part && hasThemeFile ? ThemeBlockTemplates.postTypes(view.themeJsonLists(), slug) : List.of()));
    }

    /** A template file's object. */
    private static TemplateView fileView(BlockTemplate file) {
        DefaultTemplateType type = TemplateNames.defaultTypes().get(file.slug());
        return new TemplateView(
                file.id(),
                file.theme(),
                file.content(),
                file.slug(),
                BlockTemplate.THEME,
                Optional.empty(),
                TEMPLATE,
                type == null ? "" : type.description(),
                file.title(),
                PUBLISH,
                Optional.empty(),
                true,
                file.isCustom(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                file.postTypes());
    }

    /** A template part file's object, its content through the block-hooks pass of parts. */
    private TemplateView partView(PartFile part) {
        return new TemplateView(
                part.theme() + "//" + part.slug(),
                part.theme(),
                renders.applyBlockHooksToTemplatePart(part.content(), Optional.empty()),
                part.slug(),
                BlockTemplate.THEME,
                Optional.empty(),
                PART,
                "",
                part.title(),
                PUBLISH,
                Optional.empty(),
                true,
                true,
                Optional.empty(),
                Optional.of(part.area()),
                Optional.empty(),
                Optional.empty(),
                List.of());
    }

    /**
     * Whether a stored template passes the {@code post_type} filter: a custom template whose slug has no
     * {@code customTemplates} entry or no theme file, or whose entry offers it for the type. A type PHP reads as false
     * ({@code ""}, {@code "0"}) filters no row, as WordPress tests it there (the files are still filtered by it).
     */
    private static boolean rowFits(ActiveThemeView view, TemplateView template, TemplateQuery query) {
        if (query.postType().filter(type -> !phpEmpty(type)).isEmpty()) {
            return true;
        }
        CustomTemplateEntry entry = view.themeJsonLists().customTemplates().get(template.slug());
        return template.isCustom()
                && (entry == null
                        || !template.hasThemeFile()
                        || entry.postTypes().contains(query.postType().get()));
    }

    /**
     * Whether a template file passes the {@code post_type} filter: its {@code customTemplates} entry offers it for the
     * type, or it has no entry and is no default template type.
     */
    private static boolean fileFits(ActiveThemeView view, TemplateView template, TemplateQuery query) {
        if (query.postType().isEmpty()) {
            return true;
        }
        CustomTemplateEntry entry = view.themeJsonLists().customTemplates().get(template.slug());
        return entry != null
                ? entry.postTypes().contains(query.postType().get())
                : !ThemeBlockTemplates.isDefaultType(template.slug());
    }

    /**
     * A hierarchy entry without a final {@code .php} or {@code .html}, as WordPress strips it before resolving (a
     * suffix followed by one final line feed is stripped too, the line feed kept).
     */
    static String withoutFileSuffix(String slug) {
        String end = slug.endsWith("\n") ? "\n" : "";
        String name = slug.substring(0, slug.length() - end.length());
        for (String suffix : List.of(".php", ".html")) {
            if (name.endsWith(suffix)) {
                return name.substring(0, name.length() - suffix.length()) + end;
            }
        }
        return slug;
    }

    /** The row's {@code origin} meta as WordPress reads its first value; empty without one. */
    private static Optional<String> origin(PostSnapshot post) {
        List<JsonNode> values = post.meta(ORIGIN);
        if (values.isEmpty()
                || values.get(0) == null
                || !values.get(0).isValueNode()
                || values.get(0).isNull()) {
            return Optional.empty();
        }
        return Optional.of(values.get(0).asText());
    }

    /** The {@code wp_theme} term names whose rows the theme lists and owns files for. */
    private static List<String> themeNames(ActiveThemeView view) {
        return ThemeTermNames.of(view.theme().stylesheet(), view.theme().info().compatibleWith());
    }

    private static boolean known(String type) {
        return TEMPLATE.equals(type) || PART.equals(type);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    /** PHP's {@code empty()} for a text: {@code ""} and {@code "0"}. */
    private static boolean phpEmpty(String text) {
        return text.isEmpty() || text.equals("0");
    }
}
