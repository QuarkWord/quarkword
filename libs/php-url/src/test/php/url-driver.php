<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for lib-php-url. A case is {"fn", ...} with its strings and arrays as typed trees; the driver runs the
 * named function and returns {"value": typed tree, "warnings": [...]}. Functions: PHP's parse_url, parse_str,
 * urlencode, rawurlencode, urldecode, rawurldecode and html_entity_decode, and WordPress's build_query,
 * add_query_arg (array form "args" or key form "key"/"value"), remove_query_arg, get_pagenum_link and
 * paginate_links. The last two run for a site whose home URL, permalink structure and request URI the case gives
 * ("home", "permalink_structure", "request_uri"); paginate_links also gets the main query's "max_num_pages" and
 * "paged".
 */

declare(strict_types=1);

require getenv('QW_ORACLE_HOME') . '/bootstrap.php';

/** Environment stub: translation with context returns the English text. */
function _x($text, $context, $domain = 'default')
{
    return $text;
}

/** Environment stub: a front-end request. */
function is_admin()
{
    return false;
}

/** Environment stub: the request is not over HTTPS. */
function is_ssl()
{
    return false;
}

/** Environment stub: a single site. */
function is_multisite()
{
    return false;
}

/** Environment stub: the main query's variables of the case. */
function get_query_var($query_var, $default_value = '')
{
    return $GLOBALS['qw_query_vars'][$query_var] ?? $default_value;
}

function _deprecated_argument($function_name, $version, $message = '')
{
}

function wp_upload_dir($time = null, $create_dir = true, $refresh_cache = false)
{
    return ['url' => 'http://example.org/wp-content/uploads'];
}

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
require QW_WP . 'class-wp-locale.php';
require QW_WP . 'class-wp-rewrite.php';
qw_load_functions(QW_WP . 'http.php', ['wp_parse_url', '_get_component_from_parsed_url_array',
    '_wp_translate_php_url_constant_to_key']);
qw_load_functions(QW_WP . 'functions.php', ['add_query_arg', 'remove_query_arg', 'build_query', '_http_build_query',
    'wp_parse_args', 'number_format_i18n']);
qw_load_functions(QW_WP . 'load.php', ['absint']);
qw_load_functions(QW_WP . 'link-template.php', ['get_pagenum_link', 'user_trailingslashit', 'home_url',
    'get_home_url', 'set_url_scheme']);
qw_load_functions(QW_WP . 'general-template.php', ['paginate_links', 'get_bloginfo']);

$GLOBALS['wp_locale'] = new WP_Locale();

/** Runs $work with warnings collected; returns {"value", "warnings"} or {"fatal", "message", "warnings"}. */
function qw_call(callable $work): array
{
    $warnings = [];
    set_error_handler(static function (int $level, string $message) use (&$warnings): bool {
        $warnings[] = $message;
        return true;
    });
    try {
        return ['value' => qw_tree($work()), 'warnings' => $warnings];
    } catch (InvalidArgumentException $e) {
        throw $e;
    } catch (Throwable $e) {
        return ['fatal' => get_class($e), 'message' => $e->getMessage(), 'warnings' => $warnings];
    } finally {
        restore_error_handler();
    }
}

/** Sets up the site and the request of a get_pagenum_link or paginate_links case. */
function qw_site(array $in): void
{
    $GLOBALS['qw_options'] = [
        'home' => $in['home'],
        'siteurl' => $in['home'],
        'permalink_structure' => $in['permalink_structure'],
    ];
    $_SERVER['REQUEST_URI'] = qw_untree($in['request_uri']);
    $GLOBALS['wp_rewrite'] = new WP_Rewrite();
    $GLOBALS['wp_query'] = (object) ['max_num_pages' => $in['max_num_pages'] ?? 0];
    $GLOBALS['qw_query_vars'] = ['paged' => $in['paged'] ?? 0];
}

qw_run(function (array $in): array {
    return qw_call(static function () use ($in) {
        switch ($in['fn']) {
            case 'parse_url':
                return parse_url(qw_untree($in['url']));
            case 'parse_str':
                parse_str(qw_untree($in['query']), $result);
                return $result;
            case 'urlencode':
                return urlencode(qw_untree($in['text']));
            case 'rawurlencode':
                return rawurlencode(qw_untree($in['text']));
            case 'urldecode':
                return urldecode(qw_untree($in['text']));
            case 'rawurldecode':
                return rawurldecode(qw_untree($in['text']));
            case 'html_entity_decode':
                return html_entity_decode(qw_untree($in['text']));
            case 'build_query':
                return build_query(qw_untree($in['data']));
            case 'add_query_arg':
                return isset($in['key'])
                    ? add_query_arg(qw_untree($in['key']), qw_untree($in['value']), qw_untree($in['uri']))
                    : add_query_arg(qw_untree($in['args']), qw_untree($in['uri']));
            case 'remove_query_arg':
                return remove_query_arg(qw_untree($in['keys']), qw_untree($in['uri']));
            case 'get_pagenum_link':
                qw_site($in);
                return get_pagenum_link($in['page'], $in['escape']);
            case 'paginate_links':
                qw_site($in);
                return paginate_links(qw_untree($in['args']));
            default:
                throw new InvalidArgumentException('unknown function ' . $in['fn']);
        }
    });
});
