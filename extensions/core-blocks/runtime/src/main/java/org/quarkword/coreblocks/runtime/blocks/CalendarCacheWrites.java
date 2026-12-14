package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Reception;
import jakarta.inject.Inject;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.OptionChanged;
import org.quarkword.posts.PostDeleted;
import org.quarkword.posts.PostRestored;
import org.quarkword.posts.PostSaved;
import org.quarkword.posts.PostTrashed;

/**
 * The writes of a request that make its calendar forget what it keeps, as WordPress's hooks delete its calendar cache
 * ({@code save_post}, {@code delete_post}, and updates of {@code start_of_week} and {@code gmt_offset}) and refresh its
 * "has published posts" flag: a post saved, trashed, restored or deleted, and a changed value of either option.
 * Created in a request when a calendar renders ({@link #watch}), so a request without a calendar pays nothing. Public
 * like the core renderers that inject it; it is not an API.
 */
@RequestScoped
public class CalendarCacheWrites {

    @Inject
    BlockRenders renders;

    /** Makes sure the request's observer exists, so the writes that follow are seen. */
    public void watch() {
        // creating the bean is the point
    }

    void postSaved(@Observes(notifyObserver = Reception.IF_EXISTS) PostSaved event) {
        forget();
    }

    void postTrashed(@Observes(notifyObserver = Reception.IF_EXISTS) PostTrashed event) {
        forget();
    }

    void postRestored(@Observes(notifyObserver = Reception.IF_EXISTS) PostRestored event) {
        forget();
    }

    void postDeleted(@Observes(notifyObserver = Reception.IF_EXISTS) PostDeleted event) {
        forget();
    }

    void optionChanged(@Observes(notifyObserver = Reception.IF_EXISTS) OptionChanged event) {
        // WordPress forgets the tables when either option is updated: a new or a deleted option leaves them
        if ((event.name().equals("start_of_week") || event.name().equals("gmt_offset"))
                && !event.before().isMissingNode()
                && !event.after().isMissingNode()) {
            CalendarRenderer.CalendarCache.of(renders.scope()).forgetTables();
        }
    }

    private void forget() {
        CalendarRenderer.CalendarCache.of(renders.scope()).forget();
    }
}
