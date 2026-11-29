<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Writes WordPress's merged global settings and styles for a theme as the JSON resource
 * org/quarkword/blocksrender/classic-global-settings.json expects. Usage:
 *   php dump-settings.php <wordpress-dir> [theme] > classic-global-settings.json
 * The theme defaults to qwclassic (a classic theme without theme.json and without theme supports), which is the
 * case the module's default GlobalSettings bean stands for. A theme is looked up in wp-content/themes here, then in
 * the release tree's wp-content/themes (twentytwentyfive).
 */
if ($argc < 2) {
    fwrite(STDERR, "usage: php dump-settings.php <wordpress-dir> [theme]\n");
    exit(2);
}
$GLOBALS['QW_ABSPATH'] = $argv[1];
define('QW_THEME', $argv[2] ?? 'qwclassic');
$GLOBALS['QW_THEME_ROOTS'] = array(rtrim($argv[1], '/') . '/wp-content/themes');
$GLOBALS['QW_FIXTURES'] = array();
require __DIR__ . '/boot-pre.php';
require __DIR__ . '/boot.php';

$supports = array_keys($GLOBALS['_wp_theme_features'] ?? array());
sort($supports);
$supportsText = $supports === array()
    ? 'declares no theme supports'
    : 'has the theme supports ' . implode(', ', $supports) . ' (WordPress\'s own defaults included)';
$out = array(
    'about' => array(
        'WordPress 7.1.3 wp_get_global_settings() and wp_get_global_styles() for the '
            . (wp_theme_has_theme_json() ? 'theme "' : 'classic theme "') . QW_THEME . '", which '
            . (wp_theme_has_theme_json() ? 'has a theme.json' : 'has no theme.json') . ' and ' . $supportsText
            . '; written by extensions/blocks-render/runtime/src/test/php/dump-settings.php. Do not edit by hand.',
        'The values originate in WordPress, wp-includes/theme.json and the block.json files of wp-includes/blocks,'
            . ' licensed under the GNU General Public License version 2 or later (https://wordpress.org/about/license/).'
            . ' They are configuration data copied for fidelity, as the module README\'s "Source policy" says.',
    ),
    'theme_has_theme_json' => wp_theme_has_theme_json(),
    'settings' => wp_get_global_settings(),
    'styles' => wp_get_global_styles(),
);
echo json_encode($out, JSON_PRETTY_PRINT | JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION), "\n";
