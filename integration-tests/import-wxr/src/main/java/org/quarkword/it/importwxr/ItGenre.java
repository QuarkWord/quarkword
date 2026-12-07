package org.quarkword.it.importwxr;

import org.quarkword.taxonomy.Taxonomy;

/**
 * The hierarchical taxonomy {@code genre} on posts, labelled Genre, in REST under {@code genre}, which the exports of the import parity comparison
 * use. The WordPress side of the comparison registers the same taxonomy through its must-use plugin.
 */
@Taxonomy(key = "genre", objectTypes = "post", name = "Genre", hierarchical = true, restBase = "genre")
public final class ItGenre {

    private ItGenre() {}
}
