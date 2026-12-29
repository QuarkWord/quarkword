<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Php side of the global-styles parity tests. It runs as
 *   php -d memory_limit=2G global-styles-driver.php <wordpress-dir> <session.json>
 * and boots WordPress without a database (wp-content/db.php: options from $GLOBALS['QW_OPTIONS'], no other rows) on
 * the session's theme: a theme of this directory's wp-content/themes, or of the release tree's wp-content/themes
 * (registered with register_theme_directory). The session is one JSON object:
 *   theme          the stylesheet;
 *   template       the template (default: the theme);
 *   supports       {name: value} declared with add_theme_support (wp-content/mu-plugins/qwgs-harness.php);
 *   userContent    the stored content of the user's global styles post, or null for no post;
 *   blockStyles    {block: [names]} registered with register_block_style at init, priority 10, as theme code
 *                  declares block styles (wp-content/mu-plugins/qwgs-harness.php; absent: none);
 *   cases          [{id, fn, ...}], run in order in this one process.
 * It prints one JSON object {"results": {id: value}, "notices": {id: [text]}, "errors": {id: [text]}, "boot":
 * seconds}. A case whose function throws answers {"__throwable": "<class>: <message>"}; a value json_encode cannot
 * write answers {"__unencodable": "<json error>"}. Functions (fn):
 *   blocks             every registered block type in registration order {name, selectors, supports, styles: [names]}
 *                      and the block style registry {block: [names]}, after WP_Theme_JSON_Resolver::get_merged_data();
 *   declared_styles    the block style registry at wp_loaded, before anything built the theme origin: {block: [names]};
 *   supports           {name: get_theme_support(name)} for every theme support the active theme holds, in order;
 *   has_json           wp_theme_has_theme_json();
 *   settings           wp_get_global_settings();
 *   styles             wp_get_global_styles();
 *   merged             {origin}: WP_Theme_JSON_Resolver::get_merged_data(origin)->get_raw_data();
 *   theme_origin       WP_Theme_JSON_Resolver::get_theme_data()->get_raw_data();
 *   variations         {scope}: WP_Theme_JSON_Resolver::get_style_variations(scope), after get_merged_data() (the
 *                      block style partials registered);
 *   registry           the block style registry {block: [names]} after get_merged_data();
 *   user_post          the id of the user's global styles post WP_Theme_JSON_Resolver finds for the active theme
 *                      (get_user_data_from_wp_global_styles without creating one), or null;
 *   sanitize_title     {text};
 *   notices            every notice collected so far, by case id;
 *   stylesheet-global  wp_get_global_stylesheet(): {sha256, bytes}.
 * Front-end functions (run after the others: wp_enqueue_global_styles() leaves a filter in place):
 *   front              {queue, onDemand}: the inline items of the global-styles handle wp_enqueue_global_styles()
 *                      leaves when the style queue holds queue (a list of handles, or "core": the style handle
 *                      wp-block-<name> of every registered core/<name> block type), block assets loading on demand
 *                      unless onDemand is false; the theme.json caches are cleared first, and the handles, the
 *                      global-styles handle and the on-demand filter are taken away afterwards.
 * Block style variation instances (the instances share the process's unique id counter):
 *   variation_css      every (block type, variation name) pair of wp_get_global_styles()['blocks'][*]['variations'],
 *                      in that order, each through wp_render_block_style_variation_support_styles on a block of that
 *                      type whose className is is-style-<name>, without inner blocks: [{block, name, className: the
 *                      block's className after the call, css: the inline style the call added to
 *                      block-style-variation-styles ("" for none), ref: whether the variation holds a ref key at any
 *                      depth}].
 * Font faces:
 *   fonts              what wp_print_font_faces() prints for the merged settings' font families (the wp-fonts-local
 *                      element, "" for none); the notices of the faces it leaves out are the case's notices.
 */
error_reporting(E_ALL & ~E_DEPRECATED);
$qwStart = microtime(true);
if ($argc !== 3) {
    fwrite(STDERR, "usage: php global-styles-driver.php <wordpress-dir> <session.json>\n");
    exit(2);
}
$qwAbspath = rtrim($argv[1], '/') . '/';
$GLOBALS['QWGS_SESSION'] = json_decode(file_get_contents($argv[2]), true, 100000, JSON_THROW_ON_ERROR);
$qwTheme = $GLOBALS['QWGS_SESSION']['theme'];
$qwTemplate = $GLOBALS['QWGS_SESSION']['template'] ?? $qwTheme;
$qwContent = __DIR__ . '/wp-content';
$qwReleaseThemes = $qwAbspath . 'wp-content/themes';
$qwExternal = !is_dir($qwContent . '/themes/' . $qwTheme);
$_SERVER['HTTP_HOST'] = 'example.org';
$_SERVER['SERVER_NAME'] = 'example.org';
$_SERVER['REQUEST_URI'] = '/';
$_SERVER['REQUEST_METHOD'] = 'GET';
$_SERVER['SERVER_PROTOCOL'] = 'HTTP/1.1';
$_SERVER['SERVER_PORT'] = 80;
$GLOBALS['QW_OPTIONS'] = array(
    'siteurl' => 'http://example.org', 'home' => 'http://example.org', 'blogname' => 'Test', 'blogdescription' => '',
    'blog_charset' => 'UTF-8', 'template' => $qwTemplate, 'stylesheet' => $qwTheme, 'active_plugins' => array(),
    'permalink_structure' => '', 'WPLANG' => '', 'db_version' => '61833', 'gmt_offset' => '0',
    'timezone_string' => '', 'fresh_site' => '0', 'wp_user_roles' => array(), 'cron' => array('version' => 2),
);
if ($qwExternal) {
    // a theme outside the default root: WordPress stores that root in these two options
    $GLOBALS['QW_OPTIONS']['template_root'] = $qwReleaseThemes;
    $GLOBALS['QW_OPTIONS']['stylesheet_root'] = $qwReleaseThemes;
    // registered before plugin.php loads, as a hook set up ahead of WordPress
    $GLOBALS['wp_filter']['setup_theme'][1][] = array(
        'function' => static function () use ($qwReleaseThemes): void {
            register_theme_directory($qwReleaseThemes);
        },
        'accepted_args' => 1,
    );
}
define('ABSPATH', $qwAbspath);
define('WP_CONTENT_DIR', $qwContent);
define('WP_CONTENT_URL', 'http://example.org/wp-content');
define('DB_NAME', 'fake');
define('DB_USER', '');
define('DB_PASSWORD', '');
define('DB_HOST', '');
define('DISABLE_WP_CRON', true);
define('WP_HTTP_BLOCK_EXTERNAL', true);
define('WP_DEBUG', false);
define('AUTOMATIC_UPDATER_DISABLED', true);
define('WP_USE_THEMES', true);
$table_prefix = 'wp_';
foreach (['AUTH', 'SECURE_AUTH', 'LOGGED_IN', 'NONCE'] as $k) {
    define($k . '_KEY', 'k');
    define($k . '_SALT', 's');
}
require ABSPATH . 'wp-settings.php';

if (get_stylesheet() !== $qwTheme || get_template() !== $qwTemplate) {
    fwrite(STDERR, "the theme $qwTheme (template $qwTemplate) is not active\n");
    exit(3);
}
$qwBoot = microtime(true) - $qwStart;

function qwgs_registry() {
    $registry = array();
    foreach (WP_Block_Styles_Registry::get_instance()->get_all_registered() as $block => $styles) {
        $registry[$block] = array_map('strval', array_keys($styles));
    }
    return (object) $registry;
}

function qwgs_blocks() {
    WP_Theme_JSON_Resolver::get_merged_data();
    $types = array();
    foreach (WP_Block_Type_Registry::get_instance()->get_all_registered() as $name => $type) {
        $styles = array();
        foreach (is_array($type->styles) ? $type->styles : array() as $style) {
            $styles[] = is_array($style) ? ($style['name'] ?? null) : null;
        }
        $types[] = array(
            'name' => $name,
            'selectors' => $type->selectors,
            'supports' => $type->supports,
            'styles' => $styles,
        );
    }
    return array('types' => $types, 'registry' => qwgs_registry());
}

function qwgs_core_handles() {
    $handles = array();
    foreach (array_keys(WP_Block_Type_Registry::get_instance()->get_all_registered()) as $name) {
        if (str_starts_with($name, 'core/')) {
            $handles[] = 'wp-block-' . substr($name, strlen('core/'));
        }
    }
    return $handles;
}

function qwgs_front($queue, bool $on_demand) {
    $handles = 'core' === $queue ? qwgs_core_handles() : (array) $queue;
    if (!$on_demand) {
        add_filter('should_load_block_assets_on_demand', '__return_false');
    }
    wp_clean_theme_json_cache();
    foreach ($handles as $handle) {
        wp_enqueue_style($handle);
    }
    wp_enqueue_global_styles();
    $after = wp_styles()->get_data('global-styles', 'after');
    foreach ($handles as $handle) {
        wp_dequeue_style($handle);
    }
    wp_dequeue_style('global-styles');
    wp_deregister_style('global-styles');
    if (!$on_demand) {
        remove_filter('should_load_block_assets_on_demand', '__return_false');
    }
    return is_array($after) ? array_values($after) : array();
}

// block style variation instances: block-style-variation-styles

/** Whether the value holds a ref key at any depth. */
function qwgs_has_ref($value): bool {
    if (!is_array($value)) {
        return false;
    }
    if (array_key_exists('ref', $value)) {
        return true;
    }
    foreach ($value as $child) {
        if (qwgs_has_ref($child)) {
            return true;
        }
    }
    return false;
}

function qwgs_variation_css() {
    $out = array();
    $styles = wp_get_global_styles();
    foreach (is_array($styles['blocks'] ?? null) ? $styles['blocks'] : array() as $block => $node) {
        $variations = is_array($node) && is_array($node['variations'] ?? null) ? $node['variations'] : array();
        foreach ($variations as $name => $variation) {
            $before = wp_styles()->get_data('block-style-variation-styles', 'after');
            $before = is_array($before) ? count($before) : 0;
            $parsed = array(
                'blockName' => (string) $block,
                'attrs' => array('className' => 'is-style-' . $name),
                'innerBlocks' => array(),
                'innerHTML' => '',
                'innerContent' => array(),
            );
            $rendered = wp_render_block_style_variation_support_styles($parsed);
            $after = wp_styles()->get_data('block-style-variation-styles', 'after');
            $added = is_array($after) ? array_slice($after, $before) : array();
            $out[] = array(
                'block' => (string) $block,
                'name' => (string) $name,
                'className' => $rendered['attrs']['className'] ?? null,
                'css' => implode("\n", $added),
                'ref' => qwgs_has_ref($variation),
            );
        }
    }
    return $out;
}

// font faces: wp-fonts-local

function qwgs_fonts() {
    ob_start();
    wp_print_font_faces();
    return ob_get_clean();
}

function qwgs_fn(array $c) {
    switch ($c['fn']) {
        case 'blocks':
            return qwgs_blocks();
        case 'declared_styles':
            return (object) $GLOBALS['qwgs_declared'];
        case 'supports':
            $supports = array();
            foreach (array_keys($GLOBALS['_wp_theme_features'] ?? array()) as $name) {
                $supports[$name] = get_theme_support($name);
            }
            return (object) $supports;
        case 'has_json':
            return wp_theme_has_theme_json();
        case 'settings':
            return wp_get_global_settings();
        case 'styles':
            return wp_get_global_styles();
        case 'merged':
            return WP_Theme_JSON_Resolver::get_merged_data($c['origin'])->get_raw_data();
        case 'theme_origin':
            return WP_Theme_JSON_Resolver::get_theme_data()->get_raw_data();
        case 'variations':
            WP_Theme_JSON_Resolver::get_merged_data();
            return WP_Theme_JSON_Resolver::get_style_variations($c['scope'] ?? 'theme');
        case 'registry':
            WP_Theme_JSON_Resolver::get_merged_data();
            return qwgs_registry();
        case 'user_post':
            $post = WP_Theme_JSON_Resolver::get_user_data_from_wp_global_styles(wp_get_theme());
            return isset($post['ID']) ? $post['ID'] : null;
        case 'sanitize_title':
            return sanitize_title($c['text']);
        case 'notices':
            return (object) $GLOBALS['qwgs_notices'];
        case 'stylesheet-global':
            $css = wp_get_global_stylesheet();
            return array('sha256' => hash('sha256', $css), 'bytes' => strlen($css));
        case 'front':
            return qwgs_front($c['queue'] ?? array(), $c['onDemand'] ?? true);
        case 'variation_css':
            return qwgs_variation_css();
        case 'fonts':
            return qwgs_fonts();
    }
    throw new InvalidArgumentException('unknown function ' . $c['fn']);
}

$qwFlags = JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION;
$qwErrors = array();
set_error_handler(static function ($no, $text, $file, $line) use (&$qwErrors) {
    $qwErrors[$GLOBALS['qwgs_case'] ?? 'boot'][] = "E$no: $text (" . basename($file) . ":$line)";
    return true;
});
$qwResults = array();
foreach ($GLOBALS['QWGS_SESSION']['cases'] as $qwCase) {
    $GLOBALS['qwgs_case'] = $qwCase['id'];
    try {
        $qwValue = qwgs_fn($qwCase);
    } catch (Throwable $e) {
        $qwValue = array('__throwable' => get_class($e) . ': ' . $e->getMessage());
    }
    $qwText = json_encode($qwValue, $qwFlags, 100000);
    if (false === $qwText) {
        $qwText = json_encode(array('__unencodable' => json_last_error_msg()));
    }
    $qwResults[] = json_encode((string) $qwCase['id'], $qwFlags) . ':' . $qwText;
}
restore_error_handler();
echo '{"results":{', implode(',', $qwResults), '},"notices":',
    json_encode((object) $GLOBALS['qwgs_notices'], $qwFlags | JSON_INVALID_UTF8_SUBSTITUTE), ',"errors":',
    json_encode((object) $qwErrors, $qwFlags | JSON_INVALID_UTF8_SUBSTITUTE), ',"boot":', json_encode($qwBoot), "}\n";
