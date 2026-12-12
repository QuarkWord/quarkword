package org.quarkword.blocksrender.runtime;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.media.MediaSnapshot;

/**
 * The request's reads of attachments by id, WordPress's per-request post and meta cache for them: each attachment of a
 * site is read once per request, and a list of them in one batch ({@link MediaRenderMedia#attachments}). Attachments
 * are read whoever asks, so the reads are kept per site only. A slot of the request's render scope, so two requests
 * never share one; {@link RequestRenderScope#forgetPost} drops an attachment written in the request.
 */
final class AttachmentMemo {

    private record Key(long site, long id) {}

    private final Map<Key, Optional<MediaSnapshot>> held = new HashMap<>();

    /** Whether the attachment {@code id} of {@code site} was read in this request (found or not). */
    boolean holds(long site, long id) {
        return held.containsKey(new Key(site, id));
    }

    /** The read of the attachment {@code id} of {@code site}, made by {@code read} the first time. */
    Optional<MediaSnapshot> get(long site, long id, Supplier<Optional<MediaSnapshot>> read) {
        Key key = new Key(site, id);
        Optional<MediaSnapshot> found = held.get(key);
        if (found == null) {
            found = read.get();
            held.put(key, found);
        }
        return found;
    }

    /** Keeps {@code found} as the read of the attachment {@code id} of {@code site}. */
    void put(long site, long id, Optional<MediaSnapshot> found) {
        held.put(new Key(site, id), found);
    }

    /** Forgets every site's read of the post {@code id}. */
    void forget(long id) {
        held.keySet().removeIf(key -> key.id() == id);
    }
}
