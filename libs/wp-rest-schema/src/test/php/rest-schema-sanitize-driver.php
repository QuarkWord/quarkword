<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for lib-wp-rest-schema's sanitizing. A case is {"value", "schema", "param"}: the value and the schema
 * are JSON texts, decoded as WordPress's REST server decodes a JSON body (objects become arrays), and the driver returns
 * what rest_sanitize_value_from_schema answers, flattened so that deep values stay shallow JSON: {"value": [...]} with
 * one line per PHP value in pre-order, "<depth> <key> <type>:<value>" (keys as "i:<int>" or "s:<string>", the top
 * one "-"; integers, floats as serialize() writes them, strings as they are, arrays as their size). A WP_Error answer
 * is {"error": [code, message], "data": [...lines]} ("data" empty without data); a WP_Error left inside the sanitized
 * value is written as the JSON WordPress's encoder gives it (its public "errors" and "error_data"). A PHP failure
 * inside WordPress is returned as {"fatal": "<class>: <message>"}.
 */

declare(strict_types=1);

require getenv('QW_ORACLE_HOME') . '/bootstrap.php';
require QW_WP . 'compat.php';
require QW_WP . 'formatting.php';
require QW_WP . 'kses.php';
require QW_WP . 'class-wp-token-map.php';
require QW_WP . 'html-api/html5-named-character-references.php';
require QW_WP . 'html-api/class-wp-html-decoder.php';
require QW_WP . 'http.php';
require QW_WP . 'class-wp-error.php';
require QW_WP . 'class-wp-list-util.php';
require QW_WP . 'Requests/src/Exception.php';
require QW_WP . 'Requests/src/Exception/InvalidArgument.php';
require QW_WP . 'Requests/src/Utility/InputValidator.php';
require QW_WP . 'Requests/src/Ipv6.php';
require QW_WP . 'rest-api.php';
qw_load_functions(QW_WP . 'load.php', ['is_wp_error', 'absint']);
qw_load_functions(QW_WP . 'functions.php', [
    'wp_parse_args',
    'wp_parse_list',
    'wp_is_numeric_array',
    'wp_is_uuid',
    'wp_json_encode',
    '_wp_json_sanity_check',
    '_wp_json_convert_string',
    'wp_list_pluck',
    'wp_array_slice_assoc',
    'number_format_i18n',
]);

/** Environment stub: plural translation without a loaded translation picks the English form by the count. */
function _n($single, $plural, $number, $domain = 'default')
{
    return 1 === (int) $number ? $single : $plural;
}

/** Environment: default-filters.php hooks the list placeholder of wp_sprintf (WordPress's own function). */
add_filter('wp_sprintf', 'wp_sprintf_l', 10, 2);

/** A WP_Error inside a value as json_encode writes it, decoded back to arrays; anything else as it is. */
function qw_encoded_errors(mixed $value): mixed
{
    if ($value instanceof WP_Error) {
        return json_decode(json_encode($value, JSON_PRESERVE_ZERO_FRACTION | JSON_THROW_ON_ERROR), true, QW_JSON_DEPTH);
    }
    if (is_array($value)) {
        foreach ($value as $key => $item) {
            $value[$key] = qw_encoded_errors($item);
        }
    }
    return $value;
}

/** The value's lines, as described above. */
function qw_flat(mixed $value, int $depth, string $key, array &$out): void
{
    $prefix = $depth . ' ' . $key . ' ';
    if (null === $value) {
        $out[] = $prefix . 'null';
    } elseif (is_bool($value)) {
        $out[] = $prefix . ($value ? 'true' : 'false');
    } elseif (is_int($value)) {
        $out[] = $prefix . 'int:' . $value;
    } elseif (is_float($value)) {
        $out[] = $prefix . 'float:' . qw_float($value);
    } elseif (is_string($value)) {
        $out[] = $prefix . 'string:' . $value;
    } elseif (is_array($value)) {
        $out[] = $prefix . 'array:' . count($value);
        foreach ($value as $k => $item) {
            qw_flat($item, $depth + 1, (is_int($k) ? 'i:' : 's:') . $k, $out);
        }
    } else {
        $out[] = $prefix . 'object:' . get_class($value);
    }
}

qw_run(static function (array $in): mixed {
    $value = json_decode($in['value'], true, QW_JSON_DEPTH, JSON_THROW_ON_ERROR);
    $schema = json_decode($in['schema'], true, QW_JSON_DEPTH, JSON_THROW_ON_ERROR);
    try {
        $result = rest_sanitize_value_from_schema($value, $schema, $in['param'] ?? 'p');
    } catch (Throwable $e) {
        return ['fatal' => get_class($e) . ': ' . $e->getMessage()];
    }
    $lines = [];
    if (is_wp_error($result)) {
        $code = $result->get_error_code();
        $data = $result->get_error_data($code);
        if (null !== $data) {
            qw_flat($data, 0, '-', $lines);
        }
        return ['error' => [(string) $code, $result->get_error_message($code)], 'data' => $lines];
    }
    try {
        qw_flat(qw_encoded_errors($result), 0, '-', $lines);
    } catch (Throwable $e) {
        return ['fatal' => get_class($e) . ': ' . $e->getMessage()];
    }
    return ['value' => $lines];
});
