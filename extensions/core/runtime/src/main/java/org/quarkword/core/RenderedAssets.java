package org.quarkword.core;

/**
 * What a page prints for the assets its rendering collected: the markup that goes right before {@code </head>}
 * (the styles WordPress hoists into the head after the content rendered) and the markup at the end of the body.
 * A page renders its content first, then asks. Without a bean of this type, a page prints nothing.
 */
public interface RenderedAssets {

    /** The markup printed before {@code </head>}; {@code ""} when nothing was collected. */
    String lateHeadMarkup();

    /** The markup printed at the end of the body; {@code ""} when nothing was collected. */
    String footerMarkup();
}
