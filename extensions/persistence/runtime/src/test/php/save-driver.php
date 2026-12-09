<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for the option writes of the persistence module, with WordPress's own default filters
 * (default-filters.php).
 *   {"op":"sanitize_option","option":name,"value":v,"stored":s,"roles":[...]}
 *       sanitize_option(name, v) with the option's stored value s (a refusal answers the stored value) and the site's
 *       roles (get_role answers from the list), answered as {"type": PHP's gettype of the result, "value": the result}
 *   {"op":"esc_html_twice","text":t}
 *       whether sanitize_option('blogname', sanitize_option('blogname', t)) equals sanitize_option('blogname', t)
 * Harness rules (not WordPress behaviour): the options table is a utf8mb4 long text column, so the database's
 * invalid-text check returns the text unchanged; no language pack is installed; the site is a single site.
 */

declare(strict_types=1);

require getenv('QW_ORACLE_HOME') . '/bootstrap.php';
qw_load_functions(QW_WP . 'functions.php', [
    'mbstring_binary_safe_encoding', 'reset_mbstring_encoding', 'wp_is_numeric_array', 'wp_parse_args',
]);
qw_load_functions(QW_WP . 'load.php', ['is_wp_error', 'absint']);
qw_load_functions(QW_WP . 'http.php', ['wp_parse_url', '_wp_translate_php_url_constant_to_key']);

function is_multisite()
{
    return false;
}

function get_available_languages($dir = null)
{
    return [];
}

/** The roles of the case: get_role answers whether the role is in the list. */
function get_role($role)
{
    return in_array($role, $GLOBALS['qw_roles'], true) ? (object) ['name' => $role] : null;
}

function add_settings_error($setting, $code, $message, $type = 'error')
{
    $GLOBALS['qw_settings_errors'][] = $setting . ': ' . $code;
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

function is_admin()
{
    return false;
}

function wp_is_mobile()
{
    return false;
}

final class QwOptionsTable
{
    public string $options = 'wp_options';

    /** Harness rule: the long text column holds any valid UTF-8 text as it is. */
    public function strip_invalid_text_for_column($table, $column, $value)
    {
        return $value;
    }
}

$GLOBALS['wpdb'] = new QwOptionsTable();

require QW_WP . 'default-filters.php';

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
require QW_WP . 'class-wp-error.php';

qw_run(function (array $in): array {
    switch ($in['op']) {
        case 'sanitize_option':
            $GLOBALS['qw_options'] = [$in['option'] => $in['stored'] ?? false];
            $GLOBALS['qw_roles'] = $in['roles'] ?? [];
            $value = sanitize_option($in['option'], $in['value']);
            return ['type' => gettype($value), 'value' => $value];
        case 'esc_html_twice':
            $GLOBALS['qw_options'] = [];
            $once = sanitize_option('blogname', $in['text']);
            return ['value' => $once === sanitize_option('blogname', $once)];
        default:
            throw new InvalidArgumentException('unknown op ' . $in['op']);
    }
});
