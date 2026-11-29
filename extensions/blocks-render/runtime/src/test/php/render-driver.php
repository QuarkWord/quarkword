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
 *              runs (with the prettify option when given), and the queued core-block-supports, wp-style-engine-* and
 *              inline handles print in that order; the support styles are added with wp_enqueue_block_support_styles
 *              and the hook callbacks they added are run in priority order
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
$GLOBALS['QW_FIXTURES'] = json_decode(file_get_contents(__DIR__ . '/../resources/render-fixtures.json'), true);
require __DIR__ . '/boot-pre.php';
require __DIR__ . '/boot.php';
qw_prime_fixtures();
require __DIR__ . '/test-blocks.php';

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
        default:
            throw new InvalidArgumentException("unknown fn $fn");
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
    if (in_array('core-block-supports', $queue, true)) {
        $print('core-block-supports');
    }
    foreach ($queue as $handle) {
        if (str_starts_with((string) $handle, 'wp-style-engine-')) {
            $print((string) $handle);
        }
    }
    foreach ($queue as $handle) {
        if (isset($inline[$handle]) && 'core-block-supports' !== $handle && !str_starts_with((string) $handle, 'wp-style-engine-')) {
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
