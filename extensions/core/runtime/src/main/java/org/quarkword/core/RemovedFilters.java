package org.quarkword.core;

/**
 * WordPress's {@code remove_filter} for the rest of one request: a callback a page takes off a filter, as the template
 * loader takes {@code prepend_attachment} off {@code the_content} when an attachment template wins. A filter bean asks
 * {@link #removed} with its WordPress callback name and leaves the value alone while it is removed. A removal lasts
 * until the request ends and never reaches another request. Outside an active request context (a job, a start-up
 * observer) nothing is ever removed, and neither method throws.
 */
public interface RemovedFilters {

    /**
     * Takes the callback named {@code name} off for the rest of the current request; nothing outside an active request
     * context or for a {@code null} name.
     */
    void remove(String name);

    /**
     * Whether the callback named {@code name} was taken off in the current request; false outside an active request
     * context and for a {@code null} name.
     */
    boolean removed(String name);
}
