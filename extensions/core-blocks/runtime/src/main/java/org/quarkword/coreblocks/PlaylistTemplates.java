package org.quarkword.coreblocks;

import java.util.Optional;

/** The Underscore templates of WordPress's playlist, as {@code wp_underscore_playlist_templates} prints them. */
public interface PlaylistTemplates {

    /** The templates' HTML; empty without the WordPress core data. */
    Optional<String> html();
}
