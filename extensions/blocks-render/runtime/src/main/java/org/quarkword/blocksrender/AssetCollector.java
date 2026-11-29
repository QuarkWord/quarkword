package org.quarkword.blocksrender;

import java.util.List;

/**
 * Collects what rendering enqueues for the page, in WordPress's order: the style, script and script-module handles
 * blocks enqueue (each at most once, as {@code wp_enqueue_*} queues them), with a snapshot and rollback for a block
 * whose render turns out empty. The generated CSS and footer markup arrive with the style tasks. A scope has one
 * instance.
 */
public interface AssetCollector {

    /** Queues a style handle ({@code wp_enqueue_style}); a handle already queued stays where it is. */
    void enqueueStyle(String handle);

    /** Queues a script handle ({@code wp_enqueue_script}). */
    void enqueueScript(String handle);

    /** Queues a script module id ({@code wp_enqueue_script_module}). */
    void enqueueScriptModule(String id);

    /** The queue lengths now, to roll back to. */
    Snapshot snapshot();

    /** Drops every handle queued since {@code snapshot} was taken. */
    void rollbackTo(Snapshot snapshot);

    /** The queued style handles, in order. */
    List<String> styles();

    /** The queued script handles, in order. */
    List<String> scripts();

    /** The queued script module ids, in order. */
    List<String> scriptModules();

    /** The lengths of the three queues at one moment. */
    record Snapshot(int styles, int scripts, int modules) {}
}
