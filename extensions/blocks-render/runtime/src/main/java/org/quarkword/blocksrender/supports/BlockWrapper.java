package org.quarkword.blocksrender.supports;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;

/**
 * WordPress's {@code get_block_wrapper_attributes}: the attribute string a dynamic block's renderer writes into its
 * wrapper tag, {@code style="…" class="…" id="…" aria-label="…"} and the caller's other attributes after them, from
 * the block being rendered ({@code RenderScope.blockToRender()}) and the {@link WrapperSupport} beans. Outside a
 * dynamic block's render callback the result is {@code ""} unless extras are given, which are then printed on their
 * own, as in WordPress.
 *
 * <p>The merge follows WordPress: the support values and the extras are read for {@code style}, {@code class},
 * {@code id} and {@code aria-label} in that order; a value that is not scalar, or is a boolean, counts as {@code ""};
 * numbers print as PHP casts them. Styles are trimmed, lose their trailing semicolons, join on {@code ;} with the
 * support CSS first and pass through {@code safecss_filter_attr} ({@code style=""} is printed when nothing survives);
 * classes split on runs of ASCII white space with the extra classes first and duplicates dropped; {@code id} and
 * {@code aria-label} take the extra value unless it is {@code ""}. Every other extra follows in the caller's order,
 * skipping non-scalar and boolean values. Values are attribute-escaped; attribute names are printed as given, so a
 * caller passes only names it trusts.
 */
public interface BlockWrapper {

    /** {@code get_block_wrapper_attributes()}: the support attributes alone. */
    String attributes();

    /**
     * {@code get_block_wrapper_attributes($extra_attributes)}: the support attributes merged with {@code extra}, an
     * insertion-ordered map whose values are {@code String}, {@code Long}/{@code Integer}, {@code Double},
     * {@code Boolean} or other values (a Jackson node is read as the JSON scalar it holds; anything else is not a
     * scalar).
     */
    String attributes(Map<String, ?> extra);

    /**
     * WordPress's {@code apply_block_supports}: the raw support output before the merge, each {@link WrapperSupport}
     * asked in order and the values of one name joined by single spaces (so a style value may end in {@code ;}).
     * Empty outside a dynamic block's render callback and for an unregistered block type.
     */
    Map<String, String> applyBlockSupports();

    /**
     * WordPress's {@code wp_apply_colors_support} for a block type whose {@code supports.color} is {@code true}, over
     * {@code attributes} as given: {@code class} (each present {@code textColor} and {@code backgroundColor} as
     * {@code has-text-color has-<slug>-color} and {@code has-background has-<slug>-background-color}, a custom
     * {@code style.color} value as {@code has-text-color} or {@code has-background}) and {@code style} (the custom
     * values as inline CSS), each only when it has something. A renderer that writes the colours of its block on an
     * inner element whatever the type supports, as navigation-submenu does, uses it.
     */
    Map<String, String> colorsSupport(ObjectNode attributes);

    /**
     * {@link #attributes(Map)} as if the type of the block being rendered had {@code supports.color} set to
     * {@code true}: the colour support's values join the other supports' in their usual place. The registered type is
     * not changed. A renderer that follows WordPress's switching on of a block's colour support for the rest of the
     * request (navigation-submenu) keeps that switch in the request's render scope and calls this while it holds.
     */
    String attributesWithColors(Map<String, ?> extra);
}
