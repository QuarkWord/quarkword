<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for blocks-render. It runs as
 *   php render-driver.php <wordpress-dir> <input.jsonl> <output.jsonl>
 * and boots WordPress 7.1.3 once, without a database (boot.php, boot-pre.php), on the theme QW_THEME (environment,
 * default qwclassic), with the fixture posts of ../resources/render-fixtures.json in the object cache and the
 * harness block types of test-blocks.php. Each input line is {"id": ..., "in": {"request": "<group>", "fn": "...",
 * "in": {...}}}. The cases of one request group run in order inside one forked child, so they share one WordPress
 * "request" (its statics and counters); the parent forks the groups one after another in first-seen order. Each
 * result line is {"id": ..., "out": {"out": <the function's answer>, "styles": <the block-supports store's CSS>,
 * "queued": [<the enqueued style handles>]}}; a case that threw gives {"id": ..., "error": "..."}, and a child that
 * died gives an error row for each of its unanswered cases.
 *
 * Functions (each task adds its own):
 *   do_blocks     in {"content": "...", "post": <see below>, "filters": [<test filter names>, optional]} →
 *                 do_blocks(content), with the test filters of test-blocks.php added for the call
 *   render_block  in {"content": "...", "post": ..., "filters": [...]} → render_block(parse_blocks(content)[0])
 *   The optional "post" is a fixture post id, or {"ID": n, "post_type": "..."} for an ad-hoc post; it becomes the
 *   global $post for the call (null clears it).
 *   settings   in {} → {"theme_has_theme_json": bool, "settings": wp_get_global_settings(),
 *              "styles": wp_get_global_styles()}
 *   apply_block_hooks  in {"content": "...", "post": ..., "meta": {"<key>": ["<value>", ...], optional, for an
 *              ad-hoc post}, "types": [<hooked test type names of test-blocks.php>, optional]} →
 *              apply_block_hooks_to_content_from_post_object(content) with the post as the global $post (null
 *              clears it), the meta in the post-meta cache and the hooked types registered, all for the call only
 *   unique_ids  in {"calls": [{"fn": "unique_id" | "unique_prefixed_id" | "from_values", "prefix": ..., "data": ...}]} →
 *              the list of results of wp_unique_id(prefix), wp_unique_prefixed_id(prefix) and
 *              wp_unique_id_from_values(data, prefix), in order; the counters are the request's
 *   stored_styles  in {"rules": [{"context": "<store, default block-supports>", "rules": [<css rule entries>]}],
 *              "inline": [{"handle": ..., "css": ...}], "enqueue": [<handles>], "support": [{"css": ..., "priority": n}],
 *              "prettify": bool | null} → {"stored": <the markup of the stored styles>, "support": <the bare tags>}:
 *              the stores and the stored-style handles are cleared first, the rules go through
 *              wp_style_engine_get_stylesheet_from_css_rules with the context, each inline handle is registered without
 *              a source and given its css with wp_add_inline_style, the handles are enqueued, wp_enqueue_stored_styles
 *              runs (with the prettify option when given), and the queue prints in order (the case's inline handles,
 *              core-block-supports and wp-style-engine-*); the support styles are added with wp_enqueue_block_support_styles
 *              and the hook callbacks they added are run in priority order
 *   supports_render, supports_call, dump_theme  the block-supports functions of supports-driver.php (see its header);
 *              every fn this file does not know is handed to it. The theme is QW_THEME (one oracle process per theme,
 *              the Java side starts them), found in wp-content/themes here or in the release tree's wp-content/themes
 *              (Twenty Twenty-Five); the probe block types of supports-blocks.php are registered inside a request group
 *              that uses them.
 *   the_content  in {"content": "...", "post": <fixture id | {ID, post_type} | null>, "remove": [<WordPress callback
 *              names>, optional]} → apply_filters('the_content', content) with the post as the global $post, the
 *              test shortcodes of qw_test_shortcodes() registered for the call, and the named the_content callbacks
 *              QuarkWord has not built yet (run_shortcode, autoembed, prepend_attachment,
 *              wp_replace_insecure_home_url, wp_filter_content_tags) removed for the call and re-added afterwards
 *              (at the end of their priority). What a block post does to the hook table (wpautop re-added after
 *              shortcode_unautop by _restore_wpautop_hook) is WordPress's request state and is left as it is, so the
 *              cases of one request group see it as one WordPress request would.
 *   the_title  in {"title": "...", "post": <fixture id | {ID, post_type} | null>} → apply_filters('the_title', title,
 *              post id) with the test shortcodes registered (wptexturize leaves registered tags alone)
 *   get_the_excerpt  in {"excerpt": "...", "content": "...", "post": {"ID": n, "post_type": "..."} | null,
 *              "excerpt_length": n | null, "remove": [<the_content callback names, as for the_content>],
 *              "remove_excerpt": [<the_excerpt callback names: wp_replace_insecure_home_url, wp_filter_content_tags>]}
 *              → apply_filters('get_the_excerpt', excerpt, post) as the REST API calls it: an ad-hoc post with the
 *              content and the excerpt is put in the object cache, made the global $post and set up with
 *              setup_postdata (outside the loop: the more flag is 0, the page 1), the excerpt_length filter added for
 *              the call when given, the test shortcodes registered; null gives no post
 *   the_excerpt  the same input → apply_filters('the_excerpt', apply_filters('get_the_excerpt', excerpt, post)), the
 *              REST API's rendered excerpt
 *   excerpt_remove_blocks  in {"content": "...", "post": ...} → excerpt_remove_blocks(content) with the post as the
 *              global $post
 *   content_tags  in {"content": "...", "loop": bool (default true), "filter": "the_content" (default) | "the_excerpt"
 *              | "widget_block_content" | null, "context": "..." (with a null filter), "threshold": n | null, "lazy":
 *              bool (default true), "meta": {"<attachment id>": <metadata> | null}} → wp_filter_content_tags as the
 *              only callback of the filter hook (priority 12; a null filter calls it directly with the context), in
 *              the loop of P4 (a one-post main query, as a theme's single template loops) unless loop is false, the
 *              attachments' metadata replaced for the call, wp_omit_loading_attr_threshold returning threshold and
 *              wp_lazy_loading_enabled false when lazy is false (the threshold is read once per request)
 *   attachment_image  in {"calls": [{"id": n, "size": "<name>" | [w, h], "attr": {...}, "icon": bool}], "loop": bool,
 *              "in_content": bool, "meta": {...}, "options": {"<thumbnail|medium|medium_large|large>_size_<w|h>": n},
 *              "content_width": n | null, "threshold": n | null, "lazy": bool} → the list of
 *              wp_get_attachment_image(id, size, icon, attr) results, in the loop of P4 unless loop is false, inside a
 *              running the_content when in_content, with the size options and $content_width set for the call
 */
if (4 !== $argc) {
    fwrite(STDERR, "usage: php render-driver.php <wordpress-dir> <input.jsonl> <output.jsonl>\n");
    exit(2);
}
if (!function_exists('pcntl_fork')) {
    fwrite(STDERR, "render-driver.php needs the pcntl extension\n");
    exit(3);
}
$GLOBALS['QW_ABSPATH'] = $argv[1];
define('QW_THEME', getenv('QW_THEME') ?: 'qwclassic');
$GLOBALS['QW_THEME_ROOTS'] = array(rtrim($argv[1], '/') . '/wp-content/themes');
$GLOBALS['QW_FIXTURES'] = json_decode(file_get_contents(__DIR__ . '/../resources/render-fixtures.json'), true);
require __DIR__ . '/boot-pre.php';
require __DIR__ . '/boot.php';
qw_prime_fixtures();
require __DIR__ . '/test-blocks.php';
require __DIR__ . '/supports-driver.php';

const QW_JSON_FLAGS = JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION
    | JSON_INVALID_UTF8_SUBSTITUTE | JSON_THROW_ON_ERROR;

/** The stored CSS of the block-supports store, as wp_enqueue_stored_styles would print it (unprettified). */
function qw_stored_styles(): string
{
    return (string) wp_style_engine_get_stylesheet_from_context('block-supports', array('prettify' => false));
}

/** Sets WordPress's global $post from a fixture id or an ad-hoc {ID, post_type} row, as the loop would; null clears it. */
function qw_set_post($id): void
{
    if (null === $id) {
        $GLOBALS['post'] = null;
        return;
    }
    if (is_array($id)) {
        $GLOBALS['post'] = new WP_Post((object) array('ID' => (int) $id['ID'], 'post_type' => (string) ($id['post_type'] ?? 'post')));
        return;
    }
    $post = get_post((int) $id);
    if (!$post) {
        throw new RuntimeException("no fixture post $id");
    }
    $GLOBALS['post'] = $post;
}

/** One case: the function's answer. */
function qw_render_case(string $fn, array $in): mixed
{
    switch ($fn) {
        case 'do_blocks':
        case 'render_block':
            qw_set_post($in['post'] ?? null);
            $filters = (array) ($in['filters'] ?? array());
            qw_add_test_filters($filters);
            try {
                if ('render_block' === $fn) {
                    $blocks = parse_blocks((string) ($in['content'] ?? ''));
                    return render_block($blocks[0]);
                }
                return do_blocks((string) ($in['content'] ?? ''));
            } finally {
                qw_remove_test_filters($filters);
            }
        case 'settings':
            return array(
                'theme_has_theme_json' => wp_theme_has_theme_json(),
                'settings' => wp_get_global_settings(),
                'styles' => wp_get_global_styles(),
            );
        case 'apply_block_hooks':
            // Task 5
            qw_set_post($in['post'] ?? null);
            $types = (array) ($in['types'] ?? array());
            $metaPost = qw_set_post_meta($in['post'] ?? null, (array) ($in['meta'] ?? array()));
            qw_register_hooked_types($types);
            try {
                // the global post is passed as the_content's callback finds it with get_post(); an ad-hoc post is not
                // in the object cache, which get_post() would consult, so it goes in directly
                return apply_block_hooks_to_content_from_post_object((string) ($in['content'] ?? ''), $GLOBALS['post']);
            } finally {
                qw_unregister_hooked_types($types);
                if (null !== $metaPost) {
                    wp_cache_delete($metaPost, 'post_meta');
                }
            }
        case 'unique_ids':
            // Task 6
            $out = array();
            foreach ((array) ($in['calls'] ?? array()) as $call) {
                $prefix = $call['prefix'] ?? '';
                switch ((string) $call['fn']) {
                    case 'unique_id':
                        $out[] = wp_unique_id($prefix);
                        break;
                    case 'unique_prefixed_id':
                        $out[] = wp_unique_prefixed_id($prefix);
                        break;
                    case 'from_values':
                        $out[] = wp_unique_id_from_values((array) ($call['data'] ?? array()), (string) $prefix);
                        break;
                    default:
                        throw new InvalidArgumentException("unknown unique_ids call {$call['fn']}");
                }
            }
            return $out;
        case 'stored_styles':
            // Task 6
            return qw_stored_styles_case($in);
        case 'the_content':
            // Task 7
            qw_set_post($in['post'] ?? null);
            $removed = qw_remove_content_callbacks((array) ($in['remove'] ?? array()));
            qw_add_test_shortcodes();
            try {
                return apply_filters('the_content', (string) ($in['content'] ?? ''));
            } finally {
                qw_remove_test_shortcodes();
                qw_restore_content_callbacks($removed);
            }
        case 'the_title':
            // Task 8
            qw_set_post($in['post'] ?? null);
            qw_add_test_shortcodes();
            try {
                return apply_filters('the_title', (string) ($in['title'] ?? ''), $GLOBALS['post'] ? $GLOBALS['post']->ID : 0);
            } finally {
                qw_remove_test_shortcodes();
            }
        case 'get_the_excerpt':
        case 'the_excerpt':
            // Task 8
            return qw_excerpt_case($fn, $in);
        case 'excerpt_remove_blocks':
            // Task 8
            qw_set_post($in['post'] ?? null);
            return excerpt_remove_blocks((string) ($in['content'] ?? ''));
        case 'content_tags':
            // Task 9
            return qw_content_tags_case($in);
        case 'attachment_image':
            // Task 9
            return qw_attachment_image_case($in);
        default:
            // the block-supports functions (supports-driver.php), which throws for a name nobody knows
            return qw_supports_case($fn, $in);
    }
}

/**
 * Task 5: primes the post-meta cache of an ad-hoc post ({ID, post_type}) with the case's meta, each key a list of
 * stored string values, and returns the post id to clear afterwards; a fixture post or no post leaves the cache
 * alone and returns null.
 */
function qw_set_post_meta($id, array $meta): ?int
{
    if (!is_array($id) || array() === $meta) {
        return null;
    }
    $rows = array();
    foreach ($meta as $key => $values) {
        $rows[(string) $key] = array_map('strval', (array) $values);
    }
    wp_cache_set((int) $id['ID'], $rows, 'post_meta');
    return (int) $id['ID'];
}

/** Task 6: forgets a style handle: dequeued and deregistered, with its inline data. */
function qw_forget_style(string $handle): void
{
    wp_dequeue_style($handle);
    wp_styles()->remove($handle);
}

/** Task 6: the hook wp_enqueue_block_support_styles uses for the active theme. */
function qw_support_styles_hook(): string
{
    return wp_is_block_theme() ? 'wp_head' : 'wp_footer';
}

/** Task 6: one stored_styles case (see the header); the stores and stored-style handles start empty. */
function qw_stored_styles_case(array $in): array
{
    WP_Style_Engine_CSS_Rules_Store::remove_all_stores();
    qw_forget_style('core-block-supports');
    foreach (array_keys(wp_styles()->registered) as $handle) {
        if (str_starts_with((string) $handle, 'wp-style-engine-')) {
            qw_forget_style((string) $handle);
        }
    }
    foreach ((array) ($in['rules'] ?? array()) as $batch) {
        wp_style_engine_get_stylesheet_from_css_rules(
            (array) ($batch['rules'] ?? array()),
            array('context' => (string) ($batch['context'] ?? 'block-supports'))
        );
    }
    $inline = array();
    foreach ((array) ($in['inline'] ?? array()) as $i) {
        $handle = (string) $i['handle'];
        if (!isset(wp_styles()->registered[$handle])) {
            wp_register_style($handle, false);
        }
        wp_add_inline_style($handle, (string) $i['css']);
        $inline[$handle] = true;
    }
    $enqueued = array();
    foreach ((array) ($in['enqueue'] ?? array()) as $handle) {
        wp_enqueue_style((string) $handle);
        $enqueued[] = (string) $handle;
    }
    $options = array_key_exists('prettify', $in) && null !== $in['prettify'] ? array('prettify' => (bool) $in['prettify']) : array();
    wp_enqueue_stored_styles($options);
    $queue = wp_styles()->queue;
    $printed = '';
    $print = function (string $handle) use (&$printed) {
        ob_start();
        wp_styles()->do_item($handle);
        $printed .= ob_get_clean();
    };
    // the queue in order, as wp_print_styles prints it: the case's handles and the stored-style handles only
    foreach ($queue as $handle) {
        if (isset($inline[$handle]) || 'core-block-supports' === $handle || str_starts_with((string) $handle, 'wp-style-engine-')) {
            $print((string) $handle);
        }
    }
    global $wp_filter;
    $hook = qw_support_styles_hook();
    $before = isset($wp_filter[$hook]) ? $wp_filter[$hook]->callbacks : array();
    foreach ((array) ($in['support'] ?? array()) as $s) {
        wp_enqueue_block_support_styles((string) $s['css'], (int) ($s['priority'] ?? 10));
    }
    $support = '';
    if (isset($wp_filter[$hook])) {
        $after = $wp_filter[$hook]->callbacks;
        ksort($after);
        foreach ($after as $priority => $callbacks) {
            foreach ($callbacks as $key => $callback) {
                if (!isset($before[$priority][$key])) {
                    ob_start();
                    call_user_func($callback['function']);
                    $support .= ob_get_clean();
                    remove_action($hook, $callback['function'], $priority);
                }
            }
        }
    }
    foreach (array_keys($inline) as $handle) {
        qw_forget_style((string) $handle);
    }
    foreach ($enqueued as $handle) {
        wp_dequeue_style(explode('?', $handle)[0]);
    }
    return array('stored' => $printed, 'support' => $support);
}

/**
 * Task 7: the test shortcodes of the the_content cases, mirrored by TestChain in Java: u (a URL with the p attribute),
 * q (quote and angle brackets), qt (the content in straight quotes, raw), blk (a block element with blank lines),
 * wp (the misspelt product name) and n (its content expanded again, nesting).
 */
function qw_test_shortcodes(): array
{
    return array(
        'u' => static fn($a) => 'http://x.org/' . (is_array($a) && isset($a['p']) ? $a['p'] : ''),
        'q' => static fn() => 'a"b<c>',
        'qt' => static fn($a, $c = '') => '"' . $c . '" -- raw',
        'blk' => static fn($a, $c = '') => "<div>\n\n" . $c . "\n\n</div>",
        'wp' => static fn() => 'Wordpress',
        'n' => static fn($a, $c = '') => '<n>' . do_shortcode($c) . '</n>',
    );
}

function qw_add_test_shortcodes(): void
{
    foreach (qw_test_shortcodes() as $tag => $fn) {
        add_shortcode($tag, $fn);
    }
}

function qw_remove_test_shortcodes(): void
{
    foreach (array_keys(qw_test_shortcodes()) as $tag) {
        remove_shortcode($tag);
    }
}

/** Task 7: the the_content callbacks a case may name under "remove", with their callable and priority. */
function qw_content_callbacks(): array
{
    global $wp_embed;
    return array(
        'run_shortcode' => array(array($wp_embed, 'run_shortcode'), 8),
        'autoembed' => array(array($wp_embed, 'autoembed'), 8),
        'prepend_attachment' => array('prepend_attachment', 10),
        'wp_replace_insecure_home_url' => array('wp_replace_insecure_home_url', 10),
        'wp_filter_content_tags' => array('wp_filter_content_tags', 12),
    );
}

/** Task 7: removes the named callbacks from the_content and returns those that were hooked, for qw_restore_content_callbacks(). */
function qw_remove_content_callbacks(array $names): array
{
    $removed = array();
    $known = qw_content_callbacks();
    foreach ($names as $name) {
        if (!isset($known[$name])) {
            throw new InvalidArgumentException("unknown the_content callback $name");
        }
        list($fn, $priority) = $known[$name];
        if (remove_filter('the_content', $fn, $priority)) {
            $removed[] = array($fn, $priority);
        }
    }
    return $removed;
}

function qw_restore_content_callbacks(array $removed): void
{
    foreach ($removed as $r) {
        add_filter('the_content', $r[0], $r[1]);
    }
}

/**
 * Task 8: sets up an ad-hoc post with the case's content and excerpt as the REST API's response preparation would:
 * in the object cache, the global $post, setup_postdata; null clears the global post. Returns the post or null.
 */
function qw_set_excerpt_post($id, string $content, string $excerpt): ?WP_Post
{
    if (null === $id) {
        $GLOBALS['post'] = null;
        return null;
    }
    $post = new WP_Post((object) array(
        'ID' => (int) $id['ID'],
        'post_type' => (string) ($id['post_type'] ?? 'post'),
        'post_status' => 'publish',
        'post_content' => $content,
        'post_excerpt' => $excerpt,
        'post_password' => '',
        'post_title' => 'T',
    ));
    wp_cache_set($post->ID, $post, 'posts');
    $GLOBALS['post'] = $post;
    setup_postdata($post);
    return $post;
}

/** Task 8: the the_excerpt callbacks a case may name under "remove_excerpt", with their callable and priority. */
function qw_excerpt_callbacks(): array
{
    return array(
        'wp_replace_insecure_home_url' => array('wp_replace_insecure_home_url', 10),
        'wp_filter_content_tags' => array('wp_filter_content_tags', 12),
    );
}

/** Task 8: removes the named callbacks from the_excerpt and returns those that were hooked. */
function qw_remove_excerpt_callbacks(array $names): array
{
    $removed = array();
    $known = qw_excerpt_callbacks();
    foreach ($names as $name) {
        if (!isset($known[$name])) {
            throw new InvalidArgumentException("unknown the_excerpt callback $name");
        }
        list($fn, $priority) = $known[$name];
        if (remove_filter('the_excerpt', $fn, $priority)) {
            $removed[] = array($fn, $priority);
        }
    }
    return $removed;
}

function qw_restore_excerpt_callbacks(array $removed): void
{
    foreach ($removed as $r) {
        add_filter('the_excerpt', $r[0], $r[1]);
    }
}

/** Task 8: one get_the_excerpt or the_excerpt case (see the header). */
function qw_excerpt_case(string $fn, array $in): string
{
    $excerpt = (string) ($in['excerpt'] ?? '');
    $post = qw_set_excerpt_post($in['post'] ?? null, (string) ($in['content'] ?? ''), $excerpt);
    $removed = qw_remove_content_callbacks((array) ($in['remove'] ?? array()));
    $removedExcerpt = qw_remove_excerpt_callbacks((array) ($in['remove_excerpt'] ?? array()));
    $length = null;
    if (array_key_exists('excerpt_length', $in) && null !== $in['excerpt_length']) {
        $n = (int) $in['excerpt_length'];
        $length = static fn() => $n;
        add_filter('excerpt_length', $length, PHP_INT_MAX);
    }
    qw_add_test_shortcodes();
    try {
        $out = apply_filters('get_the_excerpt', $excerpt, $post);
        if ('the_excerpt' === $fn) {
            $out = apply_filters('the_excerpt', $out);
        }
        return (string) $out;
    } finally {
        if (null !== $length) {
            remove_filter('excerpt_length', $length, PHP_INT_MAX);
        }
        qw_remove_test_shortcodes();
        qw_restore_excerpt_callbacks($removedExcerpt);
        qw_restore_content_callbacks($removed);
    }
}

/**
 * Task 9: runs $fn inside the main query's loop over one post, as a theme's single template does (have_posts,
 * the_post); the query is built without the database (harness rule): its one post is the fixture post.
 */
function qw_in_loop(int $postId, callable $fn)
{
    global $wp_query, $wp_the_query;
    $saved = array($wp_query, $wp_the_query, $GLOBALS['post'] ?? null);
    $q = new WP_Query();
    $q->query_vars = $q->fill_query_vars(array());
    $q->query_vars['update_post_term_cache'] = false;
    $q->query_vars['update_post_meta_cache'] = false;
    $q->posts = array(get_post($postId));
    $q->post_count = 1;
    $q->found_posts = 1;
    $q->max_num_pages = 1;
    $wp_query = $q;
    $wp_the_query = $q;
    try {
        $out = null;
        while (have_posts()) {
            the_post();
            $out = $fn();
        }
        return $out;
    } finally {
        list($wp_query, $wp_the_query, $GLOBALS['post']) = $saved;
    }
}

/**
 * Task 9: the case's attachment metadata replacements, size options, threshold and lazy switch as filters; returns
 * a function that removes them again (the threshold is a static WordPress reads once per request).
 */
function qw_media_filters(array $in): callable
{
    $added = array();
    $meta = array();
    foreach ((array) ($in['meta'] ?? array()) as $id => $m) {
        $meta[(int) $id] = $m;
    }
    if (array() !== $meta) {
        $fn = static fn($value, $id) => array_key_exists((int) $id, $meta) ? (null === $meta[(int) $id] ? false : $meta[(int) $id]) : $value;
        add_filter('wp_get_attachment_metadata', $fn, PHP_INT_MAX, 2);
        $added[] = array('wp_get_attachment_metadata', $fn, PHP_INT_MAX);
    }
    $options = array('thumbnail_size_w' => 150, 'thumbnail_size_h' => 150, 'medium_size_w' => 300, 'medium_size_h' => 300,
        'medium_large_size_w' => 768, 'medium_large_size_h' => 0, 'large_size_w' => 1024, 'large_size_h' => 1024);
    foreach ($options as $name => $default) {
        $value = (int) ($in['options'][$name] ?? $default);
        $fn = static fn() => $value;
        add_filter('pre_option_' . $name, $fn);
        $added[] = array('pre_option_' . $name, $fn, 10);
    }
    if (array_key_exists('threshold', $in) && null !== $in['threshold']) {
        $n = (int) $in['threshold'];
        $fn = static fn() => $n;
        add_filter('wp_omit_loading_attr_threshold', $fn);
        $added[] = array('wp_omit_loading_attr_threshold', $fn, 10);
    }
    if (false === ($in['lazy'] ?? true)) {
        add_filter('wp_lazy_loading_enabled', '__return_false');
        $added[] = array('wp_lazy_loading_enabled', '__return_false', 10);
    }
    $savedWidth = $GLOBALS['content_width'] ?? null;
    if (array_key_exists('content_width', $in) && null !== $in['content_width']) {
        $GLOBALS['content_width'] = (int) $in['content_width'];
    }
    return static function () use ($added, $savedWidth): void {
        foreach ($added as $a) {
            remove_filter($a[0], $a[1], $a[2]);
        }
        $GLOBALS['content_width'] = $savedWidth;
    };
}

/** Task 9: one content_tags case (see the header). */
function qw_content_tags_case(array $in): string
{
    $content = (string) ($in['content'] ?? '');
    $filter = array_key_exists('filter', $in) ? $in['filter'] : 'the_content';
    $undo = qw_media_filters($in);
    $run = static function () use ($content, $filter, $in) {
        if (null === $filter) {
            return wp_filter_content_tags($content, (string) ($in['context'] ?? ''));
        }
        global $wp_filter;
        $saved = $wp_filter[$filter] ?? null;
        $wp_filter[$filter] = new WP_Hook();
        add_filter($filter, 'wp_filter_content_tags', 12);
        try {
            return apply_filters($filter, $content);
        } finally {
            if (null === $saved) {
                unset($wp_filter[$filter]);
            } else {
                $wp_filter[$filter] = $saved;
            }
        }
    };
    try {
        return (string) (false === ($in['loop'] ?? true) ? $run() : qw_in_loop(7, $run));
    } finally {
        $undo();
    }
}

/** Task 9: one attachment_image case (see the header). */
function qw_attachment_image_case(array $in): array
{
    $undo = qw_media_filters($in);
    $run = static function () use ($in) {
        $out = array();
        foreach ((array) ($in['calls'] ?? array()) as $call) {
            $size = $call['size'] ?? 'thumbnail';
            $attr = (array) ($call['attr'] ?? array());
            $out[] = wp_get_attachment_image((int) $call['id'], $size, (bool) ($call['icon'] ?? false), array() === $attr ? '' : $attr);
        }
        return $out;
    };
    $inContent = static function () use ($run) {
        global $wp_filter;
        $saved = $wp_filter['the_content'] ?? null;
        $wp_filter['the_content'] = new WP_Hook();
        $result = null;
        add_filter('the_content', static function ($c) use ($run, &$result) {
            $result = $run();
            return $c;
        });
        try {
            apply_filters('the_content', '');
            return $result;
        } finally {
            $wp_filter['the_content'] = $saved;
        }
    };
    $body = true === ($in['in_content'] ?? false) ? $inContent : $run;
    try {
        return (array) (false === ($in['loop'] ?? true) ? $body() : qw_in_loop(7, $body));
    } finally {
        $undo();
    }
}

/** Runs the cases of one request group in order and writes their result rows. */
function qw_run_group(array $cases, $out): void
{
    foreach ($cases as $case) {
        try {
            $answer = qw_render_case((string) $case['in']['fn'], (array) ($case['in']['in'] ?? array()));
            $row = array('id' => $case['id'], 'out' => array(
                'out' => $answer,
                'styles' => qw_stored_styles(),
                'queued' => array_values(wp_styles()->queue),
            ));
            $json = json_encode($row, QW_JSON_FLAGS);
        } catch (Throwable $e) {
            $json = json_encode(array('id' => $case['id'], 'error' => get_class($e) . ': ' . $e->getMessage()), QW_JSON_FLAGS);
        }
        fwrite($out, $json . "\n");
        fflush($out);
    }
}

$in = fopen($argv[2], 'rb');
$out = fopen($argv[3], 'wb');
if (false === $in || false === $out) {
    fwrite(STDERR, "cannot open the input or output file\n");
    exit(4);
}
$groups = array();
while (false !== ($line = fgets($in))) {
    if ('' === trim($line)) {
        continue;
    }
    $case = json_decode($line, true, 100000, JSON_THROW_ON_ERROR);
    $groups[(string) ($case['in']['request'] ?? '')][] = $case;
}
fclose($in);

foreach ($groups as $group => $cases) {
    fflush($out);
    $pid = pcntl_fork();
    if (-1 === $pid) {
        fwrite(STDERR, "cannot fork for request group $group\n");
        exit(5);
    }
    if (0 === $pid) {
        qw_run_group($cases, $out);
        exit(0);
    }
    pcntl_waitpid($pid, $status);
    if (!pcntl_wifexited($status) || 0 !== pcntl_wexitstatus($status)) {
        // the child died: the rows it wrote stand, the rest of the group becomes error rows
        $written = array();
        $handle = fopen($argv[3], 'rb');
        while (false !== ($line = fgets($handle))) {
            if ('' !== trim($line)) {
                $written[json_decode($line, true)['id']] = true;
            }
        }
        fclose($handle);
        $why = pcntl_wifsignaled($status) ? 'signal ' . pcntl_wtermsig($status) : 'exit status ' . pcntl_wexitstatus($status);
        foreach ($cases as $case) {
            if (!isset($written[$case['id']])) {
                fwrite($out, json_encode(array('id' => $case['id'], 'error' => "the request group $group died ($why)"), QW_JSON_FLAGS) . "\n");
            }
        }
    }
}
fclose($out);
