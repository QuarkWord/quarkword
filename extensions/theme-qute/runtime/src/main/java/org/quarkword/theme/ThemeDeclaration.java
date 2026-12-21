package org.quarkword.theme;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * A theme's {@code quarkword-theme.json}: what a theme's {@code functions.php} does in WordPress, as data. The build
 * reads and checks it ({@link org.quarkword.theme.runtime.DeclarationReader}); a theme without the file declares
 * {@link #NONE}.
 *
 * @param version the format version, always 1
 * @param compatibleWith the stylesheet of another theme whose saved templates, parts and styles apply to this one
 * @param contentWidth the content width in pixels
 * @param supports the {@code add_theme_support} calls, in order
 * @param removeSupports the {@code remove_theme_support} calls, made after every call of the theme and its parent
 * @param editorStyles the editor style sheets, relative to the theme; each adds the {@code editor-style} support
 * @param styles the style sheets the theme puts on its pages
 * @param blockStyles the block styles the theme registers
 * @param patternCategories the pattern categories the theme registers
 * @param bindingSources the names of the block binding sources the theme registers
 */
public record ThemeDeclaration(
        int version,
        Optional<String> compatibleWith,
        OptionalInt contentWidth,
        List<SupportCall> supports,
        List<String> removeSupports,
        List<String> editorStyles,
        List<Style> styles,
        List<BlockStyle> blockStyles,
        List<PatternCategory> patternCategories,
        List<String> bindingSources) {

    /** What a theme without {@code quarkword-theme.json} declares: nothing. */
    public static final ThemeDeclaration NONE = new ThemeDeclaration(
            1,
            Optional.empty(),
            OptionalInt.empty(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of());

    public ThemeDeclaration {
        supports = List.copyOf(supports);
        removeSupports = List.copyOf(removeSupports);
        editorStyles = List.copyOf(editorStyles);
        styles = List.copyOf(styles);
        blockStyles = List.copyOf(blockStyles);
        patternCategories = List.copyOf(patternCategories);
        bindingSources = List.copyOf(bindingSources);
    }

    /**
     * One {@code add_theme_support(feature, ...args)} call.
     *
     * @param feature the feature name
     * @param args the arguments as WordPress's JSON shapes (a PHP array is a JSON list or object); copied in and out
     */
    public record SupportCall(String feature, List<JsonNode> args) {

        public SupportCall {
            args = copy(args);
        }

        /** A copy of the arguments. */
        @Override
        public List<JsonNode> args() {
            return copy(args);
        }

        private static List<JsonNode> copy(List<JsonNode> args) {
            List<JsonNode> copy = new ArrayList<>(args.size());
            args.forEach(arg -> copy.add(arg.deepCopy()));
            return List.copyOf(copy);
        }
    }

    /**
     * A style sheet the theme puts on its pages.
     *
     * @param handle the style's handle
     * @param src the file, relative to the declaring theme's directory
     * @param deps the handles it comes after
     * @param ver the version added to its URL; empty means the active theme's {@code Version}
     * @param media the media it applies to
     * @param path whether the head may inline the file's text instead of linking it
     */
    public record Style(
            String handle, String src, List<String> deps, Optional<String> ver, String media, boolean path) {

        public Style {
            deps = List.copyOf(deps);
        }
    }

    /**
     * A block style.
     *
     * @param block the block name ({@code core/list})
     * @param name the style name
     * @param label the label editors see
     * @param inlineStyle the CSS that comes with it
     */
    public record BlockStyle(String block, String name, String label, Optional<String> inlineStyle) {}

    /**
     * A pattern category.
     *
     * @param name the category name
     * @param label the label editors see
     * @param description what the category holds
     */
    public record PatternCategory(String name, String label, Optional<String> description) {}
}
