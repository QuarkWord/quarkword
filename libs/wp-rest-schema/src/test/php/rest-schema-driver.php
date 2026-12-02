<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for lib-wp-rest-schema. A case is {"value", "schema", "param"}: the value and the schema are JSON
 * texts, decoded as WordPress's REST server decodes a JSON body (objects become arrays), and the driver returns what
 * rest_validate_value_from_schema answers: true, or the WP_Error as {"code", "message", "data"} ("data" left out when
 * null; an error with several codes or messages as {"errors": [{"code", "messages", "data"}...]}). A PHP failure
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

qw_run(static function (array $in): mixed {
    $value = json_decode($in['value'], true, QW_JSON_DEPTH, JSON_THROW_ON_ERROR);
    $schema = json_decode($in['schema'], true, QW_JSON_DEPTH, JSON_THROW_ON_ERROR);
    try {
        $result = rest_validate_value_from_schema($value, $schema, $in['param'] ?? 'p');
    } catch (Throwable $e) {
        return ['fatal' => get_class($e) . ': ' . $e->getMessage()];
    }
    if (true === $result) {
        return true;
    }
    if (!is_wp_error($result)) {
        return ['other' => qw_safe_tree($result)];
    }
    $codes = $result->get_error_codes();
    $messages = $result->get_error_messages($codes[0] ?? '');
    if (1 === count($codes) && 1 === count($messages)) {
        $error = ['code' => (string) $codes[0], 'message' => $messages[0]];
        if (null !== $result->get_error_data($codes[0])) {
            $error['data'] = $result->get_error_data($codes[0]);
        }
        return $error;
    }
    $errors = [];
    foreach ($codes as $code) {
        $errors[] = [
            'code' => (string) $code,
            'messages' => $result->get_error_messages($code),
            'data' => $result->get_error_data($code),
        ];
    }
    return ['errors' => $errors];
});
