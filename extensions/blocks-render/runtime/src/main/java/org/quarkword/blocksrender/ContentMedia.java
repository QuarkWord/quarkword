package org.quarkword.blocksrender;

/**
 * The per-request bookkeeping WordPress keeps while it filters content tags: how many images and iframes the
 * request has shown, and whether the one high-priority image slot is taken. The methods arrive with the content
 * tags filter; a scope has one instance.
 */
public interface ContentMedia {}
