package org.quarkword.importwxr.runtime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.quarkword.lib.wxr.WxrBytes;
import org.quarkword.lib.wxr.WxrComment;
import org.quarkword.lib.wxr.WxrItem;
import org.quarkword.lib.wxr.WxrItemTerm;
import org.quarkword.lib.wxr.WxrMeta;

/**
 * An item read with its invalid bytes kept (see {@link WxrBytes}), sorted out as WordPress's importer sorts them, per
 * object:
 *
 * <ul>
 *   <li>bytes in the title, content, excerpt or guid make the post one that cannot be stored ({@link #postInvalid});
 *       when the title holds them, WordPress shows it empty ({@link #shownTitle});
 *   <li>a meta row with them is left out ({@link #droppedMeta}), and so are a term the item names
 *       ({@link #droppedTerms}) and a comment;
 *   <li>the slug reads them as Latin-1 chars, which the slug rule then turns into letters ({@code s\xFF} is
 *       {@code sy});
 *   <li>any other field gets U+FFFD for them.
 * </ul>
 *
 * @param item the item to import: without the dropped rows and terms, no invalid byte left in it
 * @param postInvalid whether the post cannot be stored
 * @param shownTitle the title as the problem lines show it: empty when it holds invalid bytes
 * @param droppedMeta the keys of the meta rows left out, as shown
 * @param droppedTerms the terms left out, as {@code taxonomy} → the name as shown (empty when it holds invalid bytes)
 */
record InvalidBytes(
        WxrItem item,
        boolean postInvalid,
        String shownTitle,
        List<String> droppedMeta,
        List<Map.Entry<String, String>> droppedTerms) {

    /** {@code item} sorted out; the item itself when it holds no invalid byte. */
    static InvalidBytes of(WxrItem item) {
        if (!holdsAny(item)) {
            return new InvalidBytes(item, false, item.title() == null ? "" : item.title(), List.of(), List.of());
        }
        boolean titleInvalid = WxrBytes.invalid(item.title());
        boolean postInvalid = titleInvalid
                || WxrBytes.invalid(item.content())
                || WxrBytes.invalid(item.excerpt())
                || WxrBytes.invalid(item.guid());
        List<String> droppedMeta = new ArrayList<>();
        List<WxrMeta> meta = new ArrayList<>(item.postMeta().size());
        for (WxrMeta row : item.postMeta()) {
            if (WxrBytes.invalid(row.key()) || WxrBytes.invalid(row.value())) {
                droppedMeta.add(WxrBytes.replaced(row.key() == null ? "" : row.key()));
            } else {
                meta.add(row);
            }
        }
        List<Map.Entry<String, String>> droppedTerms = new ArrayList<>();
        List<WxrItemTerm> terms = new ArrayList<>(item.terms().size());
        for (WxrItemTerm term : item.terms()) {
            if (WxrBytes.invalid(term.domain()) || WxrBytes.invalid(term.nicename()) || WxrBytes.invalid(term.name())) {
                String taxonomy = WxrBytes.replaced(term.taxonomy());
                droppedTerms.add(Map.entry(taxonomy, WxrBytes.invalid(term.name()) ? "" : term.name()));
            } else {
                terms.add(term);
            }
        }
        List<WxrComment> comments = new ArrayList<>(item.comments().size());
        for (WxrComment comment : item.comments()) {
            if (!invalid(comment)) {
                comments.add(comment);
            }
        }
        Map<String, String> raw = new LinkedHashMap<>();
        item.rawFields().forEach((key, value) -> raw.put(WxrBytes.replaced(key), WxrBytes.replaced(value)));
        WxrItem cleaned = item.toBuilder()
                .title(WxrBytes.replaced(item.title()))
                .link(WxrBytes.replaced(item.link()))
                .pubDate(WxrBytes.replaced(item.pubDate()))
                .creator(WxrBytes.replaced(item.creator()))
                .guid(WxrBytes.replaced(item.guid()))
                .description(WxrBytes.replaced(item.description()))
                .content(WxrBytes.replaced(item.content()))
                .excerpt(WxrBytes.replaced(item.excerpt()))
                .postDate(WxrBytes.replaced(item.postDate()))
                .postDateGmt(WxrBytes.replaced(item.postDateGmt()))
                .postModified(WxrBytes.replaced(item.postModified()))
                .postModifiedGmt(WxrBytes.replaced(item.postModifiedGmt()))
                .commentStatus(WxrBytes.replaced(item.commentStatus()))
                .pingStatus(WxrBytes.replaced(item.pingStatus()))
                .postName(WxrBytes.latin1(item.postName()))
                .status(WxrBytes.replaced(item.status()))
                .postType(WxrBytes.replaced(item.postType()))
                .postPassword(WxrBytes.replaced(item.postPassword()))
                .attachmentUrl(WxrBytes.replaced(item.attachmentUrl()))
                .terms(terms)
                .postMeta(meta)
                .comments(comments)
                .rawFields(raw)
                .build();
        return new InvalidBytes(
                cleaned,
                postInvalid,
                titleInvalid ? "" : item.title(),
                List.copyOf(droppedMeta),
                List.copyOf(droppedTerms));
    }

    /** Whether a field or meta row of {@code comment} holds an invalid byte. */
    private static boolean invalid(WxrComment comment) {
        if (WxrBytes.invalid(comment.author())
                || WxrBytes.invalid(comment.authorEmail())
                || WxrBytes.invalid(comment.authorUrl())
                || WxrBytes.invalid(comment.authorIp())
                || WxrBytes.invalid(comment.date())
                || WxrBytes.invalid(comment.dateGmt())
                || WxrBytes.invalid(comment.content())
                || WxrBytes.invalid(comment.approved())
                || WxrBytes.invalid(comment.type())) {
            return true;
        }
        for (WxrMeta row : comment.commentMeta()) {
            if (WxrBytes.invalid(row.key()) || WxrBytes.invalid(row.value())) {
                return true;
            }
        }
        for (Map.Entry<String, String> raw : comment.rawFields().entrySet()) {
            if (WxrBytes.invalid(raw.getKey()) || WxrBytes.invalid(raw.getValue())) {
                return true;
            }
        }
        return false;
    }

    private static boolean holdsAny(WxrItem item) {
        if (WxrBytes.invalid(item.title())
                || WxrBytes.invalid(item.link())
                || WxrBytes.invalid(item.pubDate())
                || WxrBytes.invalid(item.creator())
                || WxrBytes.invalid(item.guid())
                || WxrBytes.invalid(item.description())
                || WxrBytes.invalid(item.content())
                || WxrBytes.invalid(item.excerpt())
                || WxrBytes.invalid(item.postDate())
                || WxrBytes.invalid(item.postDateGmt())
                || WxrBytes.invalid(item.postModified())
                || WxrBytes.invalid(item.postModifiedGmt())
                || WxrBytes.invalid(item.commentStatus())
                || WxrBytes.invalid(item.pingStatus())
                || WxrBytes.invalid(item.postName())
                || WxrBytes.invalid(item.status())
                || WxrBytes.invalid(item.postType())
                || WxrBytes.invalid(item.postPassword())
                || WxrBytes.invalid(item.attachmentUrl())) {
            return true;
        }
        for (WxrMeta row : item.postMeta()) {
            if (WxrBytes.invalid(row.key()) || WxrBytes.invalid(row.value())) {
                return true;
            }
        }
        for (WxrItemTerm term : item.terms()) {
            if (WxrBytes.invalid(term.domain()) || WxrBytes.invalid(term.nicename()) || WxrBytes.invalid(term.name())) {
                return true;
            }
        }
        for (WxrComment comment : item.comments()) {
            if (invalid(comment)) {
                return true;
            }
        }
        for (Map.Entry<String, String> raw : item.rawFields().entrySet()) {
            if (WxrBytes.invalid(raw.getKey()) || WxrBytes.invalid(raw.getValue())) {
                return true;
            }
        }
        return false;
    }
}
