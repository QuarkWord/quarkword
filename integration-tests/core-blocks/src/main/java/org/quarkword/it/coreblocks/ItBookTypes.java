package org.quarkword.it.coreblocks;

import org.quarkword.posts.PostType;
import org.quarkword.taxonomy.Taxonomy;

/**
 * Test scaffolding, not part of any API: the custom post type {@code book} and its taxonomy {@code genre}, registered
 * as the render comparison's {@code singular} fixtures declare them, so that the WordPress side and this application
 * hold the same types. The fixtures give the type only its label, an archive and WordPress's defaults (public, in
 * REST), and the taxonomy only its post type and its hierarchy (public, in REST, labelled with its name).
 */
public final class ItBookTypes {

    private ItBookTypes() {}

    /** The post type {@code book}: public, in REST, with an archive under {@code books}. */
    @PostType(
            key = "book",
            name = "Book <i>Archives</i>",
            publicly = true,
            hasArchive = true,
            archiveSlug = "books",
            restBase = "book")
    public static final class Book {
        private Book() {}
    }

    /** The hierarchical taxonomy {@code genre} of books: public and in REST. */
    @Taxonomy(key = "genre", objectTypes = "book", name = "genre", hierarchical = true, restBase = "genre")
    public static final class Genre {
        private Genre() {}
    }
}
