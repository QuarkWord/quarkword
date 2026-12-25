package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * One theme.json document of one origin, as {@code WP_Theme_JSON} holds it after construction. Immutable and
 * thread-safe: every tree it returns is a copy. Documents are made by {@link ThemeJsonEnvironment#create}.
 */
public final class ThemeJson {

    private final ThemeJsonEnvironment environment;
    private final Origin origin;
    private final JsonNode data;
    private final List<String> warnings;

    ThemeJson(ThemeJsonEnvironment environment, Origin origin, JsonNode data, List<String> warnings) {
        this.environment = Objects.requireNonNull(environment, "environment");
        this.origin = Objects.requireNonNull(origin, "origin");
        this.data = Objects.requireNonNull(data, "data");
        this.warnings = List.copyOf(warnings);
    }

    /**
     * What construction (and, for a merged document, each merge) read as absent because of the environment's
     * {@link UserDataLimits}; empty without caps.
     */
    public List<String> warnings() {
        return warnings;
    }

    /** The origin the document was built for. */
    public Origin origin() {
        return origin;
    }

    /** {@code get_raw_data()}: the document's data, a copy. */
    public JsonNode rawData() {
        return PhpArrays.copy(data);
    }

    /**
     * {@code merge($incoming)}: a new document of this document's origin and environment holding the incoming document
     * merged into this one as WordPress merges theme.json origins; neither document changes. Objects merge key by key
     * and lists index by index; preset lists per origin, {@code spacing.units} and {@code background.backgroundImage}
     * are replaced whole; spacing sizes are recomputed from the spacing scales of all origins; incoming theme presets
     * are named after and filtered by the default presets as the {@code default*} settings ask.
     */
    public ThemeJson merge(ThemeJson incoming) {
        Objects.requireNonNull(incoming, "incoming");
        List<String> mergeWarnings = new ArrayList<>();
        JsonNode merged = Merge.merge(data, incoming.data, environment, mergeWarnings);
        Set<String> all = new LinkedHashSet<>(warnings);
        all.addAll(incoming.warnings);
        all.addAll(mergeWarnings);
        return new ThemeJson(environment, origin, merged, new ArrayList<>(all));
    }

    /** {@code get_settings()}: the document's {@code settings}, a copy (an empty object when it has none). */
    public JsonNode settings() {
        JsonNode settings = PhpArrays.get(data, "settings");
        return PhpArrays.isSet(settings) ? PhpArrays.copy(settings) : PhpArrays.NODES.objectNode();
    }

    /**
     * {@code get_data()}: the view the editor and the REST API read, a new tree. Each preset list holds the theme then
     * the custom presets keyed by slug (a custom preset replaces a theme preset of the same slug in place); a settings
     * node that sets every appearance tool says {@code appearanceTools: true} instead of the tools that are
     * {@code true}; every object is sorted by key as PHP sorts array keys.
     */
    public JsonNode data() {
        return ThemeData.of(data);
    }

    /**
     * {@code get_style_nodes}: the nodes WordPress writes style rules for, in its order: the root styles
     * ({@code body}), each root element and its pseudo classes, then per block type its node, viewports, pseudo
     * classes, custom states and elements.
     *
     * @param includeBlockStyleVariations whether each block node lists the block style variations the document styles
     * @param excludeBlockNodes whether the block nodes are left out, as core's block-node filter leaves them out of the
     *     front end's stylesheet
     */
    public List<StyleNode> styleNodes(boolean includeBlockStyleVariations, boolean excludeBlockNodes) {
        return StyleNodes.styleNodes(data, environment, includeBlockStyleVariations, excludeBlockNodes);
    }

    /**
     * {@code get_setting_nodes}: the root settings ({@code :root}) and each block's settings with the block's selector
     * and feature selectors, or none when the document has no settings.
     */
    public List<StyleNode> settingNodes() {
        return StyleNodes.settingNodes(data, environment);
    }

    /**
     * {@code get_stylesheet($types, $origins, $options)}: the asked types in WordPress's order whatever the order of
     * the set: the preset and custom variables of every settings node, the root layout rules and every style node's
     * rules, the preset classes, then the root {@code styles.css} as it is. The preset origins print in the iteration
     * order of {@code origins} ({@link Origin#values()} is WordPress's default).
     */
    public String stylesheet(Set<StylesheetType> types, Set<Origin> origins, StylesheetOptions options) {
        Objects.requireNonNull(types, "types");
        Objects.requireNonNull(origins, "origins");
        Objects.requireNonNull(options, "options");
        return Stylesheets.write(this, types, origins, options, new ArrayList<>());
    }

    /** The stylesheet with WordPress's notices raised while writing it. */
    String stylesheet(
            Set<StylesheetType> types, Set<Origin> origins, StylesheetOptions options, List<String> warnings) {
        return Stylesheets.write(this, types, origins, options, warnings);
    }

    /**
     * {@code get_styles_for_block}: the rules of one style node of this document with the default options (the
     * document's settings as the site's); {@code ""} for a node without a selector.
     */
    public String stylesForBlock(StyleNode node) {
        Objects.requireNonNull(node, "node");
        return BlockRules.forNode(this, node, StylesheetOptions.defaults(), settings(), new ArrayList<>());
    }

    ThemeJsonEnvironment environment() {
        return environment;
    }

    /** The document's data itself, for the package's writers, which only read it. */
    JsonNode tree() {
        return data;
    }
}
