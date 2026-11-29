<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * A full WordPress 7.1.3 front-end load without a database (harness rule, not WordPress behaviour): the options
 * come from $GLOBALS['QW_OPTIONS'], every other query returns no rows (wp-content/db.php), and the content lives
 * in the posts the caller primes into the object cache (boot-pre.php). Usage: define QW_THEME (a theme under
 * wp-content/themes: 'qwclassic', 'quarkword') and set $GLOBALS['QW_ABSPATH'] to the release tree's wordpress/
 * directory before requiring this file. The site is http://example.org, the uploads base URL
 * http://example.org/wp-content/uploads. $GLOBALS['QW_THEME_ROOTS'] (optional) lists further theme directories,
 * such as the release tree's wp-content/themes for Twenty Twenty-Five: they are registered before the theme is set
 * up, and a QW_THEME found in one of them gets that root in the stylesheet_root and template_root options, as
 * WordPress stores for a theme outside the default root.
 */
error_reporting(E_ALL & ~E_DEPRECATED);
$R = __DIR__;
if (!defined('QW_THEME')) {
    define('QW_THEME', 'qwclassic');
}
if (empty($GLOBALS['QW_ABSPATH'])) {
    fwrite(STDERR, "boot.php: set \$GLOBALS['QW_ABSPATH'] to the WordPress tree first\n");
    exit(2);
}
$_SERVER['HTTP_HOST'] = 'example.org';
$_SERVER['SERVER_NAME'] = 'example.org';
$_SERVER['REQUEST_URI'] = '/';
$_SERVER['REQUEST_METHOD'] = 'GET';
$_SERVER['SERVER_PROTOCOL'] = 'HTTP/1.1';
$_SERVER['SERVER_PORT'] = 80;
$GLOBALS['QW_THEME_ROOTS'] = array_values(array_filter((array) ($GLOBALS['QW_THEME_ROOTS'] ?? array()), 'is_dir'));
foreach ($GLOBALS['QW_THEME_ROOTS'] as $qwRoot) {
    if (is_dir($qwRoot . '/' . QW_THEME) && !is_dir($R . '/wp-content/themes/' . QW_THEME)) {
        $GLOBALS['QW_EXTRA_OPTIONS'] = array_merge(
            array('template_root' => $qwRoot, 'stylesheet_root' => $qwRoot),
            $GLOBALS['QW_EXTRA_OPTIONS'] ?? array()
        );
        break;
    }
}
if ($GLOBALS['QW_THEME_ROOTS']) {
    // before plugin.php loads, so the hook is registered the way boot-pre.php registers its own
    $GLOBALS['wp_filter']['setup_theme'][1][] = array(
        'function' => static function (): void {
            foreach ($GLOBALS['QW_THEME_ROOTS'] as $root) {
                register_theme_directory($root);
            }
        },
        'accepted_args' => 1,
    );
}
$GLOBALS['QW_OPTIONS'] = array_merge(array(
    'siteurl' => 'http://example.org', 'home' => 'http://example.org', 'blogname' => 'Test', 'blogdescription' => '',
    'blog_charset' => 'UTF-8', 'template' => QW_THEME, 'stylesheet' => QW_THEME, 'active_plugins' => array(),
    'permalink_structure' => '', 'WPLANG' => '', 'db_version' => '61833', 'use_smilies' => '1', 'gmt_offset' => '0',
    'timezone_string' => '', 'date_format' => 'F j, Y', 'time_format' => 'g:i a', 'posts_per_page' => '10',
    'show_on_front' => 'posts', 'rewrite_rules' => '', 'fresh_site' => '0', 'default_comment_status' => 'open',
    'uploads_use_yearmonth_folders' => '1', 'upload_path' => '', 'wp_user_roles' => array(), 'cron' => array('version' => 2),
), $GLOBALS['QW_EXTRA_OPTIONS'] ?? array());
define('ABSPATH', rtrim($GLOBALS['QW_ABSPATH'], '/') . '/');
define('WP_CONTENT_DIR', $R . '/wp-content');
define('WP_CONTENT_URL', 'http://example.org/wp-content');
define('DB_NAME', 'fake');
define('DB_USER', '');
define('DB_PASSWORD', '');
define('DB_HOST', '');
if (getenv('QW_SCRIPT_DEBUG')) {
    define('SCRIPT_DEBUG', true);
}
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
