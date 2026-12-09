package org.quarkword.coreblocks;

import java.util.List;
import java.util.Optional;

/**
 * WordPress's icon library, as its icon registry holds it: every icon is named {@code core/<name>}
 * ({@code core/arrow-left}). A name without the {@code core/} prefix is not an icon, as in WordPress.
 */
public interface CoreIcons {

    /**
     * The icon's SVG as WordPress's icon registry holds it: the release's file after {@code wp_kses} with the
     * registry's SVG allow-list (so {@code viewBox} reads {@code viewbox} and attributes such as {@code fill} on the
     * {@code svg} element are gone); empty when nothing is left. The attributes {@code wp_get_icon} adds when it prints
     * the icon are not part of it.
     */
    Optional<String> svg(String name);

    /** The icon's label, such as {@code Arrow Left}. */
    Optional<String> label(String name);

    /** Every icon name, in the order of WordPress's icon manifest. */
    List<String> names();
}
