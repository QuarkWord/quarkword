package org.quarkword.blocksrender;

/**
 * The per-request bookkeeping WordPress keeps while it optimises the loading of content media: how many images and
 * iframes the request has counted in the main loop, and whether the one high-priority image slot is taken. Neither is
 * reset between posts or between content filter runs: every image of one request shares them. A scope has one
 * instance.
 */
public interface ContentMedia {

    /** How many media the request has counted so far. */
    int count();

    /** Counts one more medium. */
    void increment();

    /** Whether an image has taken the request's one {@code fetchpriority="high"}. */
    boolean prioritySlotUsed();

    /** Marks the high-priority slot as taken. */
    void usePrioritySlot();

    /**
     * How many media of the main loop load eagerly before the rest are lazy (WordPress's
     * {@code wp_omit_loading_attr_threshold}): {@code quarkword.blocks-render.omit-loading-threshold}, 3 by default.
     */
    int omitThreshold();

    /** The fewest pixels (width times height) an image needs to take the high-priority slot: 50,000. */
    int minPriorityPixels();
}
