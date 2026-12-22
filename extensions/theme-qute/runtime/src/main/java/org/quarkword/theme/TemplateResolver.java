package org.quarkword.theme;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.quarkword.core.theme.TemplateNames;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.Viewer;

/**
 * WordPress's template loader for a front-end request on the current site's active theme, with Qute templates where
 * WordPress has PHP files: a candidate {@code <name>.php} of the template ladder stands for {@code qute/<name>.html}.
 *
 * <p>Each getter of {@link TemplateHierarchy#ladder} is tried in turn, as WordPress does:
 * <ul>
 *   <li>The Qute template is the first candidate, in list order, whose {@code qute/<name>.html} the active theme has,
 *       else its parent. Only a candidate ending in {@code .php} names one, and not when the name has an empty,
 *       {@code .} or {@code ..} segment, a backslash, a colon or a NUL, or is longer than 4,096 characters, and not
 *       {@code document.php}: {@code qute/document.html} is the document shell, never a template. Dot-named files are
 *       never theme files, and there is no core compatibility file.
 *   <li>Without block-templates support the Qute template wins, else the next getter is tried.
 *   <li>With it, the block templates of the candidates up to the Qute template's (all of them without one), each
 *       without its {@code .php} or {@code .html}, are asked of {@link BlockTemplates#find}. The first wins over the
 *       Qute template, except once: when the Qute template is the child theme's, the first block template has its
 *       name, and it is a file of the parent, it is passed over and the next one, if any, wins.
 *   <li>With nothing found the next getter is tried; the {@code index} getter then gives the block canvas with no
 *       template on a theme with block-templates support, and nothing at all without it.
 * </ul>
 *
 * <p>A block template whose content is empty as PHP reads it ({@code ""} or {@code "0"}) is answered with the
 * empty-template alert for a logged-in viewer; for a visitor, with the text of its theme file as stored, when it has
 * one. Nothing is kept between calls, and no request or stored value makes it throw.
 */
@ApplicationScoped
public class TemplateResolver {

    /** The longest name the file system resolves. */
    static final int NAME_MAX = InstalledTheme.PATH_MAX;

    private static final String PHP = ".php";
    private static final String INDEX = "index";

    /** The document shell's name: {@code qute/document.html} prints the page around the template, never as one. */
    static final String SHELL = "document";

    private static final String SUPPORT = "block-templates";

    @Inject
    ThemeRegistry registry;

    @Inject
    TemplateHierarchy hierarchy;

    @Inject
    BlockTemplates templates;

    /**
     * The template WordPress's loader settles on for {@code request} and {@code viewer} (anonymous when
     * {@code null}), on the current site's active theme.
     */
    public ResolvedTemplate resolve(FrontRequest request, Viewer viewer) {
        ActiveThemeView view = registry.active();
        boolean blocks = view.theme().supports().has(SUPPORT);
        boolean loggedIn = viewer != null && viewer.user().isPresent();
        String type = INDEX;
        for (TemplateRung rung : hierarchy.ladder(request)) {
            type = rung.type();
            Optional<ResolvedTemplate> found = rung(view, blocks, loggedIn, rung);
            if (found.isPresent()) {
                return found.get();
            }
        }
        return new ResolvedTemplate.None(type);
    }

    private Optional<ResolvedTemplate> rung(ActiveThemeView view, boolean blocks, boolean loggedIn, TemplateRung rung) {
        List<String> names = rung.names();
        Slot slot = null;
        int position = -1;
        for (int i = 0; i < names.size() && slot == null; i++) {
            slot = slot(view, names.get(i)).orElse(null);
            position = i;
        }
        if (blocks) {
            int end = slot == null ? names.size() : position + 1;
            List<String> slugs = new ArrayList<>(end);
            for (int i = 0; i < end; i++) {
                slugs.add(TemplateNames.slugOf(names.get(i)));
            }
            List<BlockTemplate> found = templates.find(slugs);
            if (slot != null && !found.isEmpty() && passedOver(view, slot, found.get(0))) {
                found = found.subList(1, found.size());
            }
            if (!found.isEmpty()) {
                return Optional.of(block(rung.type(), found.get(0), loggedIn));
            }
        }
        if (slot != null) {
            return Optional.of(new ResolvedTemplate.Qute(rung.type(), slot.theme(), slot.file(), slot.name()));
        }
        if (blocks && INDEX.equals(rung.type())) {
            return Optional.of(new ResolvedTemplate.Canvas(rung.type()));
        }
        return Optional.empty();
    }

    /**
     * Whether the block template is the parent's file of the child's Qute template's name: WordPress keeps a child
     * theme's PHP file over its parent's block template of the same name.
     */
    private static boolean passedOver(ActiveThemeView view, Slot slot, BlockTemplate template) {
        if (view.parent().isEmpty() || slot.theme() != view.theme()) {
            return false;
        }
        if (!BlockTemplate.THEME.equals(template.source()) || !template.slug().equals(slot.name())) {
            return false;
        }
        InstalledTheme parent = view.parent().get();
        return template.file()
                .filter(file ->
                        parent.file(file.path()).filter(own -> own == file).isPresent())
                .isPresent();
    }

    /** The block template as the canvas renders it for this viewer: WordPress's rules for an empty template. */
    private static ResolvedTemplate block(String type, BlockTemplate template, boolean loggedIn) {
        String content = template.content() == null ? "" : template.content();
        boolean empty = content.isEmpty() || content.equals("0");
        if (!empty) {
            return new ResolvedTemplate.Block(type, template, content, false);
        }
        if (loggedIn) {
            return new ResolvedTemplate.Block(type, template, content, true);
        }
        if (template.hasThemeFile()) {
            Optional<String> raw =
                    template.file().flatMap(ThemeFile::read).map(bytes -> new String(bytes, StandardCharsets.UTF_8));
            if (raw.isPresent()) {
                return new ResolvedTemplate.Block(type, template, raw.get(), false);
            }
        }
        return new ResolvedTemplate.Block(type, template, content, false);
    }

    /** The Qute template a candidate names in the theme, else in its parent. */
    private static Optional<Slot> slot(ActiveThemeView view, String candidate) {
        if (candidate == null || candidate.length() > NAME_MAX || !candidate.endsWith(PHP)) {
            return Optional.empty();
        }
        String name = candidate.substring(0, candidate.length() - PHP.length());
        if (!plainName(name) || name.equals(SHELL)) {
            return Optional.empty();
        }
        String path = "qute/" + name + ".html";
        for (InstalledTheme theme : view.chain()) {
            Optional<ThemeFile> file = theme.file(path);
            if (file.isPresent()) {
                return Optional.of(new Slot(theme, file.get(), name));
            }
        }
        return Optional.empty();
    }

    /** A name of {@code /}-separated segments, none of them empty, {@code .} or {@code ..}, with no {@code \ : NUL}. */
    private static boolean plainName(String name) {
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '\\' || c == ':' || c == '\u0000') {
                return false;
            }
        }
        for (String segment : name.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                return false;
            }
        }
        return true;
    }

    /** A Qute template found for a candidate: its theme, its file and its name. */
    private record Slot(InstalledTheme theme, ThemeFile file, String name) {}
}
