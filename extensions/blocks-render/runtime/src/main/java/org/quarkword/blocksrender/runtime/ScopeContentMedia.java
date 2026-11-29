package org.quarkword.blocksrender.runtime;

import org.quarkword.blocksrender.ContentMedia;

/** The content-media bookkeeping of one render scope. Same-thread, as the scope is. */
final class ScopeContentMedia implements ContentMedia {

    /** WordPress's default {@code wp_omit_loading_attr_threshold}. */
    static final int DEFAULT_THRESHOLD = 3;

    /** WordPress's default {@code wp_min_priority_img_pixels}. */
    static final int MIN_PRIORITY_PIXELS = 50_000;

    private final int omitThreshold;
    private int count;
    private boolean prioritySlotUsed;

    ScopeContentMedia(int omitThreshold) {
        this.omitThreshold = omitThreshold;
    }

    @Override
    public int count() {
        return count;
    }

    @Override
    public void increment() {
        if (count < Integer.MAX_VALUE) {
            count++;
        }
    }

    @Override
    public boolean prioritySlotUsed() {
        return prioritySlotUsed;
    }

    @Override
    public void usePrioritySlot() {
        prioritySlotUsed = true;
    }

    @Override
    public int omitThreshold() {
        return omitThreshold;
    }

    @Override
    public int minPriorityPixels() {
        return MIN_PRIORITY_PIXELS;
    }
}
