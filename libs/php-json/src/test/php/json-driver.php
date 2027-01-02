<?php
/*
 * Copyright 2027 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for lib-php-json: plain PHP 8.4, no WordPress boot. A case is {"fn", ...}:
 *   json_encode  {value | typed, flags}: {value: json_encode(value, flags) (false where it fails), error:
 *                json_last_error_msg()}; flags lists names of JSON_* constants without the prefix; typed gives the
 *                value as a typed tree, for the floats JSON cannot carry (NaN, the infinities);
 *   json_decode  {text}: {value: json_decode(text, true) as a typed tree (null where it fails), error:
 *                json_last_error_msg()}.
 */

declare(strict_types=1);

require getenv('QW_ORACLE_HOME') . '/bootstrap.php';

qw_run(function (array $c): array {
    switch ($c['fn']) {
        case 'json_encode':
            $flags = 0;
            foreach ($c['flags'] as $flag) {
                $flags |= constant('JSON_' . $flag);
            }
            $value = array_key_exists('typed', $c) ? qw_untree($c['typed']) : $c['value'];
            $text = json_encode($value, $flags);
            return ['value' => $text, 'error' => json_last_error_msg()];
        case 'json_decode':
            $value = json_decode($c['text'], true);
            $ok = JSON_ERROR_NONE === json_last_error();
            return ['value' => $ok ? qw_tree($value) : null, 'error' => json_last_error_msg()];
    }
    throw new InvalidArgumentException('unknown fn: ' . $c['fn']);
});
