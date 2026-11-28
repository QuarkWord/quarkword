<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for the media module's pure rules. WordPress's own functions are loaded from media.php,
 * functions.php, formatting.php and compat.php; no filter is registered, so apply_filters hands back its value unchanged.
 *   {"op":"constrain","w0":…,"h0":…,"width":…,"height":…}
 *       wp_constrain_dimensions(w0, h0, width, height) → {"size":[w, h]}
 *   {"op":"resize","w0":…,"h0":…,"width":…,"height":…,"crop":false|true|[x, y]}
 *       image_resize_dimensions(w0, h0, width, height, crop) → {"region":[8 integers]} or {"region":false}
 *   {"op":"sanitize_file_name","name":…,"unfiltered_html":true|false,"locale":"en_US"|…}
 *       sanitize_file_name(name) → {"name": base64 of the result's bytes}
 *   {"op":"frac2dec","text":…}
 *       wp_exif_frac2dec(text) → {"type": gettype of the result, "text": the result as a string}
 *   {"op":"date2ts","text":…}
 *       wp_exif_date2ts(text) → {"ts": seconds or false}
 *   {"op":"round","value":…,"places":…}
 *       round(value, places) → {"bits": the result's IEEE 754 bits as 16 hex digits}
 *   {"op":"srcset","meta":{…},"src":…,"width":…,"height":…,"baseurl":…,"ssl":true|false,"host":…}
 *       wp_calculate_image_srcset([width, height], src, meta) → {"srcset": the srcset or false}
 *   {"op":"sizes","width":…,"height":…}
 *       wp_calculate_image_sizes([width, height]) → {"sizes": the value or false}
 *   {"op":"ratio","w1":…,"h1":…,"w2":…,"h2":…}
 *       wp_image_matches_ratio(w1, h1, w2, h2) → {"match": true|false}
 *   {"op":"src_dimensions","meta":{…},"src":…}
 *       wp_image_src_get_dimensions(src, meta) → {"size": [w, h] or false}
 *   {"op":"imagesize","file":…}
 *       wp_getimagesize(file) → {"size":[w, h, mime] or false, "php":[w, h, mime] or false (PHP's getimagesize
 *       alone), "reader":[w, h] or false (wp_get_avif_info, WordPress's bundled AVIF reader)}
 * Harness rules, not WordPress behaviour: wp_get_upload_dir answers the case's baseurl, is_ssl the case's ssl and
 * the request's Host is the case's host; current_user_can answers only unfiltered_html, from the case; get_locale
 * returns the case's locale (en_US when absent); wp_is_valid_utf8 is the oracle bootstrap's; the default time zone
 * is UTC, as WordPress sets it when it loads; no image editor is available (wp_get_image_editor gives an error), as
 * QuarkWord reads sizes without one.
 */

declare(strict_types=1);

require getenv('QW_ORACLE_HOME') . '/bootstrap.php';
qw_load_functions(QW_WP . 'functions.php', [
    'wp_fuzzy_number_match', 'wp_check_filetype', 'wp_get_mime_types', 'get_allowed_mime_types',
    'mbstring_binary_safe_encoding', 'reset_mbstring_encoding', 'wp_get_image_mime', 'wp_is_heic_image_mime_type',
]);
qw_load_functions(QW_WP . 'load.php', ['absint']);
qw_load_functions(QW_WP . 'link-template.php', ['set_url_scheme']);
qw_load_functions(QW_WP . 'media.php', [
    'image_resize_dimensions', 'wp_constrain_dimensions', 'wp_getimagesize', 'wp_get_avif_info', 'wp_get_webp_info',
    'wp_calculate_image_srcset', 'wp_calculate_image_sizes', 'wp_image_matches_ratio', 'wp_image_src_get_dimensions',
    '_wp_get_attachment_relative_path',
]);
qw_load_functions(QW_WP . 'formatting.php', [
    'sanitize_file_name', 'remove_accents', 'seems_utf8', 'wp_basename', 'trailingslashit', 'untrailingslashit',
]);
qw_load_functions(QW_WP . 'compat.php', ['_wp_can_use_pcre_u']);
qw_load_functions(ABSPATH . 'wp-admin/includes/image.php', ['wp_exif_frac2dec', 'wp_exif_date2ts']);

// Harness rule, not WordPress behaviour: WordPress sets the default time zone to UTC when it loads.
date_default_timezone_set('UTC');

$GLOBALS['qw_case'] = [];

/** Harness rule: the acting user's unfiltered_html capability comes from the case; nothing else is granted. */
function current_user_can($capability, ...$args)
{
    return 'unfiltered_html' === $capability && true === ($GLOBALS['qw_case']['unfiltered_html'] ?? false);
}

/** Harness rule: the site locale comes from the case. */
function get_locale()
{
    return $GLOBALS['qw_case']['locale'] ?? 'en_US';
}

/** Harness rule: the error WordPress's editor lookup gives when no editor can open a file. */
final class WP_Error
{
}

function is_wp_error($thing)
{
    return $thing instanceof WP_Error;
}

/** Harness rule: no image editor is available. */
function wp_get_image_editor($path, $args = [])
{
    return new WP_Error();
}

/** Harness rule: the uploads folder's URL comes from the case. */
function wp_get_upload_dir()
{
    return ['baseurl' => $GLOBALS['qw_case']['baseurl'] ?? 'http://example.org/wp-content/uploads', 'error' => false];
}

/** Harness rule: whether the request is secure comes from the case. */
function is_ssl()
{
    return true === ($GLOBALS['qw_case']['ssl'] ?? false);
}

/** The width, height and type of a getimagesize-shaped answer, or false. */
function qw_size($info): array|false
{
    return is_array($info) ? [$info[0], $info[1], $info['mime']] : false;
}

qw_run(function (array $in): array {
    $GLOBALS['qw_case'] = $in;
    switch ($in['op']) {
        case 'constrain':
            return ['size' => wp_constrain_dimensions($in['w0'], $in['h0'], $in['width'], $in['height'])];
        case 'resize':
            return ['region' => image_resize_dimensions($in['w0'], $in['h0'], $in['width'], $in['height'], $in['crop'])];
        case 'sanitize_file_name':
            return ['name' => base64_encode(sanitize_file_name($in['name']))];
        case 'frac2dec':
            $value = wp_exif_frac2dec($in['text']);
            return ['type' => gettype($value), 'text' => (string) $value];
        case 'date2ts':
            return ['ts' => wp_exif_date2ts($in['text'])];
        case 'round':
            return ['bits' => bin2hex(pack('E', round((float) $in['value'], $in['places'])))];
        case 'srcset':
            $_SERVER['HTTP_HOST'] = $in['host'] ?? 'example.org';
            return ['srcset' => wp_calculate_image_srcset([$in['width'], $in['height']], $in['src'], $in['meta'])];
        case 'sizes':
            return ['sizes' => wp_calculate_image_sizes([$in['width'], $in['height']])];
        case 'ratio':
            return ['match' => wp_image_matches_ratio($in['w1'], $in['h1'], $in['w2'], $in['h2'])];
        case 'src_dimensions':
            return ['size' => wp_image_src_get_dimensions($in['src'], $in['meta'])];
        case 'imagesize':
            $reader = wp_get_avif_info($in['file']);
            return [
                'size' => qw_size(wp_getimagesize($in['file'])),
                'php' => qw_size(@getimagesize($in['file'])),
                'reader' => $reader['width'] && $reader['height'] ? [$reader['width'], $reader['height']] : false,
            ];
        default:
            throw new InvalidArgumentException('unknown op ' . $in['op']);
    }
});
