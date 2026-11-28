package org.quarkword.blocksrender;

/**
 * Collects what rendering enqueues for the page: generated CSS by handle, block style handles and footer markup, in
 * WordPress's order, with a snapshot and rollback for a block whose render is dropped. The methods arrive with the
 * pipeline and the asset tasks; a scope has one instance.
 */
public interface AssetCollector {}
