<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for the save filters of user names, with WordPress's own default filters (default-filters.php).
 *   {"op":"sanitize_user_field","field":f,"text":t}
 *       the unslashed result of sanitize_user_field(f, wp_slash(t), 0, 'db'): what wp_insert_user stores for the
 *       field when a caller hands it t correctly slashed
 *   {"op":"display_name","display":d,"first":f,"last":l,"login":u}
 *       the display name wp_insert_user stores for a new user: the filtered first and last name (pre_user_first_name,
 *       pre_user_last_name); when d is empty, "first last" when both are set, else the one that is, else the login;
 *       then pre_user_display_name, unslashed. The steps of wp_insert_user it needs are applied by the driver.
 * The user-name filters do not depend on the current user's capabilities.
 */

declare(strict_types=1);

require getenv('QW_ORACLE_HOME') . '/bootstrap.php';

function is_admin()
{
    return false;
}

function wp_is_mobile()
{
    return false;
}

function current_user_can($capability, ...$args)
{
    return false;
}

function _deprecated_argument($function_name, $version, $message = '')
{
}

function _x($text, $context, $domain = 'default')
{
    return $text;
}

function get_post($post = null)
{
    return null;
}

require QW_WP . 'default-filters.php';
qw_load_functions(QW_WP . 'functions.php', [
    'mbstring_binary_safe_encoding', 'reset_mbstring_encoding', 'wp_is_numeric_array', 'wp_parse_args',
]);
qw_load_functions(QW_WP . 'load.php', ['is_wp_error', 'absint']);
qw_load_functions(QW_WP . 'http.php', ['wp_parse_url', '_wp_translate_php_url_constant_to_key']);
require QW_WP . 'compat.php';
require QW_WP . 'formatting.php';
require QW_WP . 'class-wp-token-map.php';
foreach (['class-wp-html-attribute-token', 'class-wp-html-span', 'class-wp-html-text-replacement',
    'class-wp-html-decoder', 'class-wp-html-doctype-info', 'class-wp-html-unsupported-exception',
    'class-wp-html-tag-processor'] as $qw_file) {
    require QW_WP . 'html-api/' . $qw_file . '.php';
}
require QW_WP . 'html-api/html5-named-character-references.php';
require QW_WP . 'kses.php';
require QW_WP . 'class-wp-block-parser-block.php';
require QW_WP . 'class-wp-block-parser-frame.php';
require QW_WP . 'class-wp-block-parser.php';
require QW_WP . 'blocks.php';
qw_load_functions(QW_WP . 'user.php', ['sanitize_user_field']);

function qw_user_field(string $field, string $slashed): string
{
    return (string) sanitize_user_field($field, $slashed, 0, 'db');
}

qw_run(function (array $in): array {
    switch ($in['op']) {
        case 'sanitize_user_field':
            return ['value' => wp_unslash(qw_user_field($in['field'], wp_slash($in['text'])))];
        case 'display_name':
            $first = qw_user_field('first_name', wp_slash($in['first']));
            $last = qw_user_field('last_name', wp_slash($in['last']));
            $display = wp_slash($in['display']);
            if (empty($display)) {
                if ($first && $last) {
                    $display = $first . ' ' . $last;
                } elseif ($first) {
                    $display = $first;
                } elseif ($last) {
                    $display = $last;
                } else {
                    $display = wp_slash($in['login']);
                }
            }
            return ['value' => wp_unslash(qw_user_field('display_name', $display))];
        default:
            throw new InvalidArgumentException('unknown op ' . $in['op']);
    }
});
