<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Boots WordPress 7.1.3 without a database for the core blocks' markup comparison (harness rule, not WordPress
 * behaviour): the options come from $GLOBALS['QW_OPTIONS'], every other query returns no rows (wp-content/db.php).
 * Set $GLOBALS['QW_ABSPATH'] to the release tree's wordpress/ directory before requiring this file. The theme is the
 * environment variable QW_THEME (a theme under wp-content/themes here: qwclassic, lb or lbtop; default qwclassic).
 * The site is http://example.org, with QuarkWord's default time zone options (no zone name, offset 0) and date format.
 */
error_reporting(E_ALL & ~E_DEPRECATED);
if (empty($GLOBALS['QW_ABSPATH'])) {
    fwrite(STDERR, "boot.php: set \$GLOBALS['QW_ABSPATH'] to the WordPress tree first\n");
    exit(2);
}
$qwTheme = getenv('QW_THEME') ?: 'qwclassic';
if (!in_array($qwTheme, array('qwclassic', 'lb', 'lbtop'), true)) {
    fwrite(STDERR, "boot.php: unknown theme $qwTheme\n");
    exit(2);
}
define('QW_THEME', $qwTheme);
$_SERVER['HTTP_HOST'] = 'example.org';
$_SERVER['SERVER_NAME'] = 'example.org';
$_SERVER['REQUEST_URI'] = '/';
$_SERVER['REQUEST_METHOD'] = 'GET';
$_SERVER['SERVER_PROTOCOL'] = 'HTTP/1.1';
$_SERVER['SERVER_PORT'] = 80;
define('ABSPATH', rtrim($GLOBALS['QW_ABSPATH'], '/') . '/');
require ABSPATH . 'wp-includes/version.php';
$GLOBALS['QW_OPTIONS'] = array(
    'siteurl' => 'http://example.org', 'home' => 'http://example.org', 'blogname' => 'Test', 'blogdescription' => '',
    'blog_charset' => 'UTF-8', 'template' => QW_THEME, 'stylesheet' => QW_THEME, 'active_plugins' => array(),
    'db_version' => (string) $wp_db_version, 'permalink_structure' => '', 'WPLANG' => '', 'timezone_string' => '',
    'gmt_offset' => '0', 'date_format' => 'F j, Y', 'use_smilies' => '1', 'cron' => array('version' => 2),
);
define('WP_CONTENT_DIR', __DIR__ . '/wp-content');
define('WP_CONTENT_URL', 'http://example.org/wp-content');
define('DB_NAME', 'fake');
define('DB_USER', '');
define('DB_PASSWORD', '');
define('DB_HOST', '');
define('DB_CHARSET', 'utf8mb4');
define('DB_COLLATE', '');
define('DISABLE_WP_CRON', true);
define('WP_HTTP_BLOCK_EXTERNAL', true);
define('WP_DEBUG', false);
define('AUTOMATIC_UPDATER_DISABLED', true);
define('WP_USE_THEMES', true);
$table_prefix = 'wp_';
require ABSPATH . 'wp-settings.php';
