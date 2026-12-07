package org.quarkword.importwxr.runtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.quarkword.lib.wxr.WxrBytes;
import org.quarkword.lib.wxr.WxrCategory;
import org.quarkword.lib.wxr.WxrMeta;
import org.quarkword.lib.wxr.WxrTag;
import org.quarkword.lib.wxr.WxrTerm;

/**
 * The term definitions of an export in the order an import handles them: every category, then every tag, then every
 * other term, each group in file order. Each entry gets the key of its row in the import's map.
 *
 * <p>A key is {@code <taxonomy>:<old term id>}, or {@code <taxonomy>:slug:<slug>} for an entry without an id. An
 * export may write the same id or slug twice; from the second time on the key is {@code <taxonomy>:again:<n>:<rest>},
 * with {@code n} counting from 2 and skipping any number whose key another entry has, so every entry has a key of
 * its own and an export read again gives the same keys.
 * A key the map's column cannot hold or tell from another (longer than {@value #MAX_KEY} characters, ending in a
 * space, holding a control character or half a surrogate pair, or looking like a hash itself) is replaced by
 * {@code sha256:} and the SHA-256 of that key.
 */
final class TermEntries {

    /** The longest key a map row holds as it is. */
    static final int MAX_KEY = 255;

    static final String CATEGORY = "category";

    static final String POST_TAG = "post_tag";

    private static final String HASHED = "sha256:";

    /** The group an entry came from: what an export writes as a category, a tag or a term of any taxonomy. */
    enum Group {
        CATEGORY,
        TAG,
        TERM
    }

    /**
     * One term definition; no field is null.
     *
     * @param slug the slug as written; may be empty
     * @param parent the parent as written, a slug or a name; empty for tags and for top-level terms
     * @param key the key of the entry's map row
     * @param invalidBytes whether its name or description held bytes that are not UTF-8: WordPress cannot create such a
     *     term. The name is then empty (as WordPress shows it), and the description has U+FFFD for them; the slug and
     *     the parent read them as Latin-1 chars, and a meta row that holds them is left out where meta is added.
     */
    record Entry(
            Group group,
            String taxonomy,
            String slug,
            String name,
            String description,
            String parent,
            List<WxrMeta> meta,
            String key,
            boolean invalidBytes) {

        Entry(
                Group group,
                String taxonomy,
                String slug,
                String name,
                String description,
                String parent,
                List<WxrMeta> meta,
                String key) {
            this(group, taxonomy, slug, name, description, parent, meta, key, false);
        }
    }

    private TermEntries() {}

    /** The entries of {@code first}: its categories, then its tags, then its other terms. */
    static List<Entry> of(FirstPass first) {
        List<Entry> entries = new ArrayList<>(
                first.categories().size() + first.tags().size() + first.terms().size());
        Map<String, Integer> seen = new HashMap<>();
        for (WxrCategory category : first.categories()) {
            String slug = WxrBytes.latin1(text(category.nicename()));
            entries.add(entry(
                    Group.CATEGORY,
                    CATEGORY,
                    slug,
                    category.name(),
                    category.description(),
                    category.parent(),
                    category.termMeta(),
                    key(seen, CATEGORY, category.termId(), slug)));
        }
        for (WxrTag tag : first.tags()) {
            String slug = WxrBytes.latin1(text(tag.slug()));
            entries.add(entry(
                    Group.TAG,
                    POST_TAG,
                    slug,
                    tag.name(),
                    tag.description(),
                    "",
                    tag.termMeta(),
                    key(seen, POST_TAG, tag.termId(), slug)));
        }
        for (WxrTerm term : first.terms()) {
            String taxonomy = WxrBytes.replaced(text(term.taxonomy()));
            String slug = WxrBytes.latin1(text(term.slug()));
            entries.add(entry(
                    Group.TERM,
                    taxonomy,
                    slug,
                    term.name(),
                    term.description(),
                    term.parent(),
                    term.termMeta(),
                    key(seen, taxonomy, term.termId(), slug)));
        }
        return entries;
    }

    /** An entry, its bytes that are not UTF-8 sorted out (see {@link Entry#invalidBytes()}). */
    private static Entry entry(
            Group group,
            String taxonomy,
            String slug,
            String name,
            String description,
            String parent,
            List<WxrMeta> meta,
            String key) {
        boolean badName = WxrBytes.invalid(name);
        boolean invalid = badName || WxrBytes.invalid(description);
        return new Entry(
                group,
                taxonomy,
                slug,
                badName ? "" : text(name),
                WxrBytes.replaced(text(description)),
                WxrBytes.latin1(text(parent)),
                meta,
                key,
                invalid);
    }

    private static String text(String field) {
        return field == null ? "" : field;
    }

    /**
     * The key of the next entry with this taxonomy, id and slug; {@code seen} holds every key given so far, a first
     * key with the number of entries that share it. The key of a repeat is drawn until nobody has it: a taxonomy
     * whose own name holds a colon could spell another entry's key.
     */
    private static String key(Map<String, Integer> seen, String taxonomy, Long id, String slug) {
        String rest = id == null ? "slug:" + slug : Long.toString(id);
        String first = storable(taxonomy + ":" + rest);
        int occurrence = seen.merge(first, 1, Integer::sum);
        if (occurrence == 1) {
            return first;
        }
        String key = storable(taxonomy + ":again:" + occurrence + ":" + rest);
        while (seen.putIfAbsent(key, 1) != null) {
            occurrence++;
            key = storable(taxonomy + ":again:" + occurrence + ":" + rest);
        }
        return key;
    }

    /**
     * The key of the row of a term that has no id in the export and is known by its slug alone: the form of a
     * definition without an id, which a term an item names and the import creates shares.
     */
    static String slugKey(String taxonomy, String slug) {
        return storable(taxonomy + ":slug:" + slug);
    }

    /** {@code key} when a map row can hold it as it is, else its hash. */
    private static String storable(String key) {
        return plain(key) ? key : HASHED + ImportMap.hash(key);
    }

    private static boolean plain(String key) {
        if (key.length() > MAX_KEY || key.endsWith(" ") || key.startsWith(HASHED)) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return false;
            }
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= key.length() || !Character.isLowSurrogate(key.charAt(i + 1))) {
                    return false;
                }
                i++;
            } else if (Character.isLowSurrogate(c)) {
                return false;
            }
        }
        return true;
    }
}
