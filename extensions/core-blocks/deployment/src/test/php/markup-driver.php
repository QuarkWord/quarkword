<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for the core blocks' markup comparison. It runs as
 *   php markup-driver.php <wordpress-dir> <input.jsonl> <output.jsonl>
 * and boots WordPress 7.1.3 once, without a database (boot.php), on the theme QW_THEME (environment: qwclassic, lb
 * or lbtop). Each input line is {"id": ..., "in": {"fn": "...", ...}}. Every case runs in a child forked from the
 * booted process, so every PHP static, every queue and the wp_unique_id counter start fresh for it, as in a new
 * request. Each result line is {"id": ..., "out": <the function's answer>}; a case that threw gives {"id": ...,
 * "error": "..."}, and a child that died gives an error row. The output file must lie in a directory called target
 * (or below one): the driver writes nothing else. Interactivity directives are not processed.
 *
 * Functions:
 *   settings   in {} → {"settings": wp_get_global_settings(), "styles": wp_get_global_styles(),
 *              "theme_has_theme_json": bool, "block_theme": wp_is_block_theme(), "supports": {"features": [the
 *              declared theme features], "html5": [the html5 markup kinds] | false, "content_width": n | null,
 *              "stylesheet": get_stylesheet()}}
 *   do_blocks  in {"markup": "...", "content": bool} → do_blocks(markup), or with content true
 *              apply_filters('the_content', markup) with a post of id 1 holding the markup as the global $post
 *              (set up as the loop would, outside the loop), answered as {"html", "styles" (style handles queued
 *              during the render), "scriptModules" (script modules queued during it), "interactivityState",
 *              "interactivityConfig" (the whole stores, {} when empty), "supportCss" (the block-supports store,
 *              unprettified), "footer" (the non-empty output of each wp_footer callback the render added, in priority
 *              order), "notices" (the PHP errors raised: warnings, notices, and a throwable that stopped the
 *              render), "renderedAtEpochSecond" (time() before the render)}
 */
if (4 !== $argc) {
    fwrite(STDERR, "usage: php markup-driver.php <wordpress-dir> <input.jsonl> <output.jsonl>\n");
    exit(2);
}
if (!function_exists('pcntl_fork')) {
    fwrite(STDERR, "markup-driver.php needs the pcntl extension\n");
    exit(3);
}
$qwOutDir = realpath(dirname($argv[3]));
if (false === $qwOutDir || !in_array('target', explode('/', $qwOutDir), true)) {
    fwrite(STDERR, "markup-driver.php writes only under a target directory, not to {$argv[3]}\n");
    exit(2);
}
$GLOBALS['QW_ABSPATH'] = $argv[1];
require __DIR__ . '/boot.php';
add_filter('interactivity_process_directives', '__return_false');

/*
 * The comparison's binding source qw-test/echo (label Echo), registered once before the cases, so every case's child
 * has it: it gives its arguments' v when the key is there (null, the saved value, otherwise), as the QuarkWord side's
 * twin does.
 */
register_block_bindings_source(
    'qw-test/echo',
    array(
        'label' => 'Echo',
        'get_value_callback' => static function ($args) {
            return array_key_exists('v', $args) ? $args['v'] : null;
        },
    )
);

const QW_JSON_FLAGS = JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION
    | JSON_INVALID_UTF8_SUBSTITUTE | JSON_THROW_ON_ERROR;

/** The theme's global settings and styles, and what it declares. */
function qw_settings(): array
{
    $features = array_keys($GLOBALS['_wp_theme_features'] ?? array());
    sort($features);
    $html5 = get_theme_support('html5');
    return array(
        'settings' => wp_get_global_settings(),
        'styles' => wp_get_global_styles(),
        'theme_has_theme_json' => wp_theme_has_theme_json(),
        'block_theme' => wp_is_block_theme(),
        'supports' => array(
            'features' => $features,
            'html5' => is_array($html5) && isset($html5[0]) && is_array($html5[0]) ? array_values($html5[0]) : false,
            'content_width' => isset($GLOBALS['content_width']) ? (int) $GLOBALS['content_width'] : null,
            'stylesheet' => get_stylesheet(),
        ),
    );
}

/** The queued script modules, in queue order. */
function qw_modules(): array
{
    $queue = new ReflectionProperty('WP_Script_Modules', 'queue');
    return array_values(array_map('strval', (array) $queue->getValue(wp_script_modules())));
}

/** The wp_footer callbacks by priority, then by their unique ids in order. */
function qw_footer_callbacks(): array
{
    $hook = $GLOBALS['wp_filter']['wp_footer'] ?? null;
    if (!$hook instanceof WP_Hook) {
        return array();
    }
    $out = array();
    foreach ($hook->callbacks as $priority => $callbacks) {
        foreach ($callbacks as $id => $callback) {
            $out[$priority][$id] = $callback;
        }
    }
    return $out;
}

/** The non-empty output of each wp_footer callback added since $before, lowest priority first. */
function qw_new_footer_output(array $before): array
{
    $after = qw_footer_callbacks();
    ksort($after, SORT_NUMERIC);
    $out = array();
    foreach ($after as $priority => $callbacks) {
        foreach ($callbacks as $id => $callback) {
            if (isset($before[$priority][$id])) {
                continue;
            }
            ob_start();
            call_user_func_array($callback['function'], array_slice(array(''), 0, (int) $callback['accepted_args']));
            $printed = (string) ob_get_clean();
            // a callback that prints nothing adds nothing to the page
            if ('' !== $printed) {
                $out[] = $printed;
            }
        }
    }
    return $out;
}

/** A post of id 1 holding the markup, made the global $post as the_content's caller sets it. */
function qw_content_post(string $markup): void
{
    $post = new WP_Post((object) array(
        'ID' => 1, 'post_author' => 1, 'post_date' => '2026-01-01 00:00:00', 'post_date_gmt' => '2026-01-01 00:00:00',
        'post_content' => $markup, 'post_title' => 'Post 1', 'post_excerpt' => '', 'post_status' => 'publish',
        'comment_status' => 'closed', 'ping_status' => 'closed', 'post_password' => '', 'post_name' => 'post-1',
        'to_ping' => '', 'pinged' => '', 'post_modified' => '2026-01-01 00:00:00',
        'post_modified_gmt' => '2026-01-01 00:00:00', 'post_content_filtered' => '', 'post_parent' => 0,
        'guid' => 'http://example.org/?p=1', 'menu_order' => 0, 'post_type' => 'post', 'post_mime_type' => '',
        'comment_count' => 0, 'filter' => 'raw',
    ));
    wp_cache_set(1, $post, 'posts');
    wp_cache_set(1, array(), 'post_meta');
    $GLOBALS['post'] = get_post(1);
    setup_postdata($GLOBALS['post']);
}

function qw_object($value)
{
    return empty($value) ? new stdClass() : $value;
}

/** One render, with what it queued, stored and added to the footer. */
function qw_do_blocks(array $in): array
{
    $markup = (string) ($in['markup'] ?? '');
    $notices = array();
    set_error_handler(
        static function ($level, $message, $file, $line) use (&$notices) {
            if (in_array($level, array(E_DEPRECATED, E_USER_DEPRECATED), true)) {
                return true;
            }
            // an error silenced with @ is not a notice of the case
            if (0 === (error_reporting() & $level)) {
                return false;
            }
            $notices[] = "PHP error $level: $message (" . basename($file) . ":$line)";
            return true;
        }
    );
    $styles = wp_styles()->queue;
    $modules = qw_modules();
    $footer = qw_footer_callbacks();
    $at = time();
    try {
        if (!empty($in['content'])) {
            qw_content_post($markup);
            $html = apply_filters('the_content', $markup);
        } else {
            $html = do_blocks($markup);
        }
    } catch (Throwable $e) {
        $notices[] = 'PHP ' . get_class($e) . ': ' . $e->getMessage();
        $html = '';
    }
    $interactivity = wp_interactivity();
    $state = new ReflectionProperty('WP_Interactivity_API', 'state_data');
    $config = new ReflectionProperty('WP_Interactivity_API', 'config_data');
    $out = array(
        'html' => (string) $html,
        'styles' => array_values(array_diff(wp_styles()->queue, $styles)),
        'scriptModules' => array_values(array_diff(qw_modules(), $modules)),
        'interactivityState' => qw_object($state->getValue($interactivity)),
        'interactivityConfig' => qw_object($config->getValue($interactivity)),
        'supportCss' => (string) wp_style_engine_get_stylesheet_from_context('block-supports', array('prettify' => false)),
    );
    try {
        $out['footer'] = qw_new_footer_output($footer);
    } catch (Throwable $e) {
        $notices[] = 'PHP ' . get_class($e) . ' in the footer: ' . $e->getMessage();
        $out['footer'] = array();
    }
    restore_error_handler();
    $out['notices'] = $notices;
    $out['renderedAtEpochSecond'] = $at;
    return $out;
}

function qw_run_case(array $case): array
{
    $in = $case['in'] ?? array();
    switch ($in['fn'] ?? '') {
        case 'settings':
            return qw_settings();
        case 'do_blocks':
            return qw_do_blocks($in);
        default:
            throw new InvalidArgumentException('unknown fn ' . json_encode($in['fn'] ?? null));
    }
}

$in = fopen($argv[2], 'rb');
$out = fopen($argv[3], 'wb');
if (false === $in || false === $out) {
    fwrite(STDERR, "cannot open the input or output file\n");
    exit(4);
}
$cases = array();
while (false !== ($line = fgets($in))) {
    if ('' !== trim($line)) {
        $cases[] = json_decode($line, true, 100000, JSON_THROW_ON_ERROR);
    }
}
fclose($in);

foreach ($cases as $case) {
    fflush($out);
    $pid = pcntl_fork();
    if (-1 === $pid) {
        fwrite(STDERR, "cannot fork for case {$case['id']}\n");
        exit(5);
    }
    if (0 === $pid) {
        try {
            $json = json_encode(array('id' => $case['id'], 'out' => qw_run_case($case)), QW_JSON_FLAGS);
        } catch (Throwable $e) {
            $json = json_encode(array('id' => $case['id'], 'error' => get_class($e) . ': ' . $e->getMessage()), QW_JSON_FLAGS);
        }
        fwrite($out, $json . "\n");
        fflush($out);
        exit(0);
    }
    pcntl_waitpid($pid, $status);
    if (pcntl_wifexited($status) && 0 === pcntl_wexitstatus($status)) {
        continue;
    }
    $why = pcntl_wifsignaled($status) ? 'signal ' . pcntl_wtermsig($status) : 'exit status ' . pcntl_wexitstatus($status);
    fwrite($out, json_encode(array('id' => $case['id'], 'error' => "the case's process died ($why)"), QW_JSON_FLAGS) . "\n");
}
fclose($out);
