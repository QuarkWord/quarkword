<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Php side of CoreAssetPhpParityTest. It runs as
 *   php core-assets-driver.php <wordpress-dir> <theme>
 * and boots WordPress 7.1.3 without a database (wp-content/db.php: options from $GLOBALS['QW_OPTIONS'], no other
 * rows) on <theme>: 'classic' (this directory's wp-content/themes) or a theme of the release tree's
 * wp-content/themes, such as 'twentytwentyfive'. After init it prints one JSON object:
 *   icons     the icon library manifest the release includes, _x() giving its text;
 *   social    block_core_social_link_services();
 *   playlist  the output of wp_underscore_playlist_templates();
 *   styles    every registered style handle starting with "wp-block-", mapped to its src (false when none);
 *   order     the registered core block type names, in registration order;
 *   patterns  every registered pattern named "core/...", as the pattern registry lists them, in its order;
 *   corePatternFiles  each of those patterns' file as WordPress requires it (the array it returns), by name;
 *   categories  every registered pattern category, as the category registry lists them, in its order;
 *   templateUri  get_template_directory_uri();
 *   themePatterns  for each PHP file of the active theme's patterns/ folder, by file name, what including it prints
 *              (ob_start, include, ob_get_clean, as the pattern registry reads a theme's pattern file);
 *   themeFiles  the active theme's files as WordPress lists them (wp_get_theme()->get_files(null, -1, true) keys,
 *              relative to the theme folder, in WordPress's order);
 *   themeRegistered  every registered pattern whose name starts with the active theme's slug and "/", as the pattern
 *              registry lists them, in its order (the registry drops a pattern's filePath once it has read the file);
 *   themePatternFiles  the active theme's pattern files as the theme reads them (wp_get_theme()->get_block_patterns()),
 *              by file name relative to patterns/, each with its slug;
 *   templateDir  get_template_directory();
 *   themeVersion  wp_get_theme()->get('Version');
 *   themeSupports  get_theme_support() of post-formats and editor-style, and the editor_styles global;
 *   themeStyles  after do_action('wp_enqueue_scripts') (its output discarded): every registered style handle whose src
 *              lies in the active theme's or its parent's folder, with its src, deps, ver, args (the media) and extra
 *              data, in registration order, and those of them in the style queue;
 *   blockStyles  WP_Block_Styles_Registry's registered block styles, by block type and style name;
 *   bindingSources  every registered block bindings source, by name, with its name and label.
 */
error_reporting(E_ALL & ~E_DEPRECATED);
if ($argc !== 3) {
    fwrite(STDERR, "usage: php core-assets-driver.php <wordpress-dir> <theme>\n");
    exit(2);
}
$qwAbspath = rtrim($argv[1], '/') . '/';
$qwTheme = $argv[2];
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
    'blog_charset' => 'UTF-8', 'template' => $qwTheme, 'stylesheet' => $qwTheme, 'active_plugins' => array(),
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

if (get_stylesheet() !== $qwTheme) {
    fwrite(STDERR, "the theme $qwTheme is not active\n");
    exit(3);
}
ob_start();
wp_underscore_playlist_templates();
$playlist = ob_get_clean();
$styles = array();
foreach (wp_styles()->registered as $handle => $dependency) {
    if (0 === strpos($handle, 'wp-block-')) {
        $styles[$handle] = $dependency->src;
    }
}
$qwPatterns = array();
$qwPatternFiles = array();
foreach (WP_Block_Patterns_Registry::get_instance()->get_all_registered() as $qwPattern) {
    if (0 === strpos($qwPattern['name'], 'core/')) {
        $qwPatterns[] = $qwPattern;
        $qwPatternFiles[$qwPattern['name']] =
            require ABSPATH . WPINC . '/block-patterns/' . substr($qwPattern['name'], 5) . '.php';
    }
}
$qwThemePatterns = array();
foreach (glob(get_template_directory() . '/patterns/*.php') ?: array() as $qwFile) {
    ob_start();
    include $qwFile;
    $qwThemePatterns[basename($qwFile)] = ob_get_clean();
}
$qwThemeFiles = array_keys(wp_get_theme()->get_files(null, -1, true));
$qwThemeRegistered = array();
foreach (WP_Block_Patterns_Registry::get_instance()->get_all_registered() as $qwPattern) {
    if (0 === strpos($qwPattern['name'], get_stylesheet() . '/')) {
        $qwThemeRegistered[] = $qwPattern;
    }
}
$qwThemePatternFiles = array();
foreach (wp_get_theme()->get_block_patterns() as $qwFile => $qwData) {
    $qwThemePatternFiles[$qwFile] = array('slug' => $qwData['slug'] ?? null);
}
$qwSupports = array(
    'post-formats' => get_theme_support('post-formats'),
    'editor-style' => get_theme_support('editor-style'),
    'editor_styles' => $GLOBALS['editor_styles'] ?? null,
);
ob_start();
do_action('wp_enqueue_scripts');
ob_end_clean();
$qwThemeStyles = array();
$qwThemeQueue = array();
foreach (wp_styles()->registered as $qwHandle => $qwDependency) {
    $qwSrc = is_string($qwDependency->src) ? $qwDependency->src : '';
    if (0 === strpos($qwSrc, get_template_directory_uri() . '/')
            || 0 === strpos($qwSrc, get_stylesheet_directory_uri() . '/')) {
        $qwThemeStyles[$qwHandle] = array(
            'src' => $qwDependency->src,
            'deps' => $qwDependency->deps,
            'ver' => $qwDependency->ver,
            'args' => $qwDependency->args,
            'extra' => (object) $qwDependency->extra,
        );
        if (in_array($qwHandle, wp_styles()->queue, true)) {
            $qwThemeQueue[] = $qwHandle;
        }
    }
}
$qwBindingSources = array();
foreach (get_all_registered_block_bindings_sources() as $qwName => $qwSource) {
    $qwBindingSources[$qwName] = array('name' => $qwSource->name, 'label' => $qwSource->label);
}
$out = json_encode(
    array(
        'icons' => include ABSPATH . WPINC . '/assets/icon-library-manifest.php',
        'social' => block_core_social_link_services(),
        'playlist' => $playlist,
        'styles' => $styles,
        'order' => array_values(array_filter(
            array_keys(WP_Block_Type_Registry::get_instance()->get_all_registered()),
            function ($name) { return 0 === strpos($name, 'core/'); }
        )),
        'patterns' => $qwPatterns,
        'corePatternFiles' => (object) $qwPatternFiles,
        'categories' => WP_Block_Pattern_Categories_Registry::get_instance()->get_all_registered(),
        'templateUri' => get_template_directory_uri(),
        'themePatterns' => (object) $qwThemePatterns,
        'themeFiles' => $qwThemeFiles,
        'themeRegistered' => $qwThemeRegistered,
        'themePatternFiles' => (object) $qwThemePatternFiles,
        'templateDir' => get_template_directory(),
        'themeVersion' => wp_get_theme()->get('Version'),
        'themeSupports' => $qwSupports,
        'themeStyles' => array('registered' => (object) $qwThemeStyles, 'queue' => $qwThemeQueue),
        'blockStyles' => (object) WP_Block_Styles_Registry::get_instance()->get_all_registered(),
        'bindingSources' => (object) $qwBindingSources,
    ),
    JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR
);
echo $out, "\n";
