package org.quarkword.lib.wphtml;

/**
 * What {@code next_tag} looks for: a tag name (ASCII case-insensitive), a class name (case-sensitive), the how-many-th
 * match counted from the current position, and whether closing tags are visited. A null name or class means no
 * restriction. Immutable.
 *
 * @param tagName the tag name to match, or null for any
 * @param className a class the tag must have, or null for any
 * @param matchOffset which match to stop at, counted from 1; a value below 1 means 1
 * @param visitClosers whether closing tags are visited
 */
public record TagQuery(String tagName, String className, int matchOffset, boolean visitClosers) {

    private static final TagQuery ANY = new TagQuery(null, null, 1, false);

    public TagQuery {
        if (matchOffset < 1) {
            matchOffset = 1;
        }
    }

    /** Any opening tag: {@code next_tag()}. */
    public static TagQuery any() {
        return ANY;
    }

    /** Opening tags with this name: {@code next_tag('p')}. */
    public static TagQuery tag(String tagName) {
        return new TagQuery(tagName, null, 1, false);
    }

    /** Opening tags with this class. */
    public static TagQuery ofClass(String className) {
        return new TagQuery(null, className, 1, false);
    }

    public TagQuery withTagName(String tagName) {
        return new TagQuery(tagName, className, matchOffset, visitClosers);
    }

    public TagQuery withClassName(String className) {
        return new TagQuery(tagName, className, matchOffset, visitClosers);
    }

    public TagQuery withMatchOffset(int matchOffset) {
        return new TagQuery(tagName, className, matchOffset, visitClosers);
    }

    /** The same query, visiting closing tags too ({@code 'tag_closers' => 'visit'}). */
    public TagQuery visitingClosers() {
        return new TagQuery(tagName, className, matchOffset, true);
    }
}
