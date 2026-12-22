package org.quarkword.blocksrender;

import java.util.List;
import java.util.Optional;

/**
 * Where a registered style's stylesheet is, as WordPress's {@code wp_register_style} holds it: a source answers the
 * handles it registers. The core blocks module answers WordPress's own handles; the theme module answers the styles a
 * theme declares. Without the theme module nothing asks a source: the page prints only inline CSS.
 */
public interface StyleSource {

    /** The handle's registration when this source registers it, for a page of {@code siteUrl}; empty otherwise. */
    Optional<RegisteredStyle> style(String handle, String siteUrl);

    /**
     * A registered style.
     *
     * @param handle the handle
     * @param src the stylesheet's address as registered: an absolute URL, or a path from the site root such as
     *     {@code /wp-includes/...}; empty for a handle registered without a file, which prints only its inline CSS
     * @param deps the handles printed before it, in order
     * @param ver the value of the {@code ver} query argument; empty for none
     * @param media the {@code media} attribute's value
     * @param path the file the head may print inline in place of the link; empty when it is never inlined
     */
    record RegisteredStyle(
            String handle,
            Optional<String> src,
            List<String> deps,
            Optional<String> ver,
            String media,
            Optional<StyleFile> path) {

        public RegisteredStyle {
            handle = handle == null ? "" : handle;
            src = src == null ? Optional.empty() : src;
            deps = deps == null ? List.of() : List.copyOf(deps);
            ver = ver == null ? Optional.empty() : ver;
            media = media == null ? "all" : media;
            path = path == null ? Optional.empty() : path;
        }
    }

    /** A stylesheet file the head may inline: its size, known without reading it, and its text, read on demand. */
    interface StyleFile {

        /** The file's size in bytes. */
        long size();

        /** The file's text now; empty when it can no longer be read. */
        Optional<String> text();
    }
}
