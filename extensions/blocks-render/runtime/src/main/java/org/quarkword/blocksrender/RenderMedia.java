package org.quarkword.blocksrender;

/**
 * How the renderer reaches attachments. The default bean has no media and answers "no attachment" everywhere; with
 * the media module present, a media-backed bean replaces it. The methods grow with the shortcodes and content tags.
 */
public interface RenderMedia {

    /** Whether attachments can be read at all; false for the default bean. */
    boolean present();
}
