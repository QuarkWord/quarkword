package org.quarkword.posts;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Objects;
import org.quarkword.core.PostId;

/**
 * The writes an importer makes below the posts service, as WordPress's importer makes them: meta of any key, protected
 * ones included, sticky on any post, and the parent and text backfills it writes with plain SQL. Every method needs the
 * {@code import} capability on the current site (else Quarkus's {@code ForbiddenException}, or
 * {@code UnauthorizedException} for nobody) and a post of the current site ({@code invalid_post} otherwise); refusals
 * come before any write. Each joins the caller's transaction and takes the site's post lock and the post's row lock.
 * None of them changes the post's modification date, fires a save event or makes a revision.
 */
public interface PostImports {

    /** One meta row to add: a key and its value. */
    record MetaEntry(String key, JsonNode value) {

        public MetaEntry {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(value, "value");
        }
    }

    /**
     * {@code add_post_meta} for each entry, in order, duplicates included; an entry whose key is empty or {@code "0"}
     * is skipped, as WordPress skips it. A key registered for the post's type ({@link RegisteredMeta}) is sanitized
     * first by its sanitizer with the caller's identity, as {@code sanitize_meta} does (so {@code footnotes} pass kses
     * for a caller without {@code unfiltered_html}); any other key, protected ones included, is stored as given. With
     * {@code skipIdentical}, an entry is skipped when its key held an equal value before this call, compared as
     * WordPress compares stored values (scalars as PHP strings, so the number 1 equals "1"), so importing the same rows
     * into a post again adds nothing. Returns how many rows were added.
     */
    int addMeta(PostId post, List<MetaEntry> entries, boolean skipIdentical);

    /**
     * The values of {@code key} become {@code values}, in order; the key goes when there is none. Any key; a registered
     * key's values are sanitized as {@link #addMeta} sanitizes them.
     */
    void replaceMeta(PostId post, String key, List<JsonNode> values);

    /**
     * Makes the post sticky whatever its type and password, as the importer's {@code stick_post} does; a post that is
     * sticky already is left as it is. A change fires {@link StickyChanged}.
     */
    void stick(PostId post);

    /** Sets the post's parent, which must be a post of the same site ({@code invalid_parent}); no loop check. */
    void setParent(PostId post, PostId parent);

    /**
     * Replaces the post's content and excerpt as given: no kses or other save filter runs. The caller passes text that
     * was already filtered for the importing user (text a save stored, then rewrote without adding markup); this is the
     * importer's backfill, not a way to store unfiltered text.
     */
    void replaceText(PostId post, String content, String excerpt);
}
