package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The arrow a pagination link writes beside its label, from its block context's {@code paginationArrow}, as WordPress
 * writes it: {@code arrow} gives {@code →} or {@code ←}, {@code chevron} {@code »} or {@code «}, in
 * {@code <span class='wp-block-query-pagination-<next|previous>-arrow is-arrow-<name>' aria-hidden='true'>…</span>}
 * (single quotes); anything else ({@code none}, another text, a value that is not a text, or none at all) gives no
 * arrow.
 */
final class PaginationArrows {

    private PaginationArrows() {}

    /** The arrow of {@code paginationArrow} for a next ({@code next}) or previous link; {@code ""} for none. */
    static String arrow(JsonNode paginationArrow, boolean next) {
        if (paginationArrow == null || !paginationArrow.isTextual()) {
            return "";
        }
        String name = paginationArrow.textValue();
        String arrow;
        switch (name) {
            case "arrow" -> arrow = next ? "→" : "←";
            case "chevron" -> arrow = next ? "»" : "«";
            default -> {
                return "";
            }
        }
        String type = next ? "next" : "previous";
        return "<span class='wp-block-query-pagination-" + type + "-arrow is-arrow-" + name + "' aria-hidden='true'>"
                + arrow + "</span>";
    }
}
