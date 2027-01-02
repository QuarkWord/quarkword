<?php
/*
 * Copyright 2027 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Php side of the lib-wp-interactivity parity tests. It runs as
 *   php -d memory_limit=2G interactivity-driver.php <wordpress-dir> <case.json>
 * one case per process (so WordPress's interactivity singleton, its router flag and the root block slot start empty),
 * and boots WordPress without a database (wp-content/db.php: options from $GLOBALS['QW_OPTIONS'], no other rows) on the
 * classic theme qwi-classic of this directory's wp-content/themes. Every rule below that is not a WordPress call is a
 * harness rule.
 *
 * A case is one JSON object {id, fn, steps?, uri?, https?, home?, html?, htmls?, context?, namespace?}:
 *   uri     the request URI as the client sent it (default "/"), set before WordPress boots;
 *   https   true: the request came over HTTPS, set before WordPress boots;
 *   steps   [[kind, namespace, value], ...] run in order: kind "state" or "mergeState" calls
 *           wp_interactivity_state(namespace, value), "config" or "mergeConfig" wp_interactivity_config(namespace,
 *           value); the answers of "state" and "config" are reported, those of the merge kinds are not.
 * A value {"qw:derived": "<recipe>"} anywhere in a step's value or a context becomes a closure: "const:<json>" returns
 * the decoded JSON; "throw" throws; "context:<key>" returns wp_interactivity_get_context()[key]; "state:<key>" returns
 * wp_interactivity_state()[key]; "write:<key>:<json>" writes {key: decoded JSON} into the step's namespace with
 * wp_interactivity_state and returns "written"; "count" returns 1, 2, 3... on each call; "element" returns the names of
 * wp_interactivity_get_element()'s attributes joined by ",".
 *
 * It prints one JSON object {out, returns, data, dataJson, notices, warnings, throwable?}:
 *   out       the function's answer (see below), or null;
 *   returns   the shape (qwi_shape) of each reported step's answer;
 *   data      the shape of wp_interactivity()->filter_script_module_interactivity_data(array()), or null when that is
 *             the empty array;
 *   dataJson  the module data body as WordPress prints it: (string) wp_json_encode(data, the module data flags), or
 *             null when the data is the empty array;
 *   notices   [[function, message], ...] raised through _doing_it_wrong;
 *   warnings  the other PHP warnings and notices, as text (not compared).
 * Functions (fn):
 *   merge         the steps only (out null);
 *   context_attr  {context, namespace?}: wp_interactivity_data_wp_context(context, namespace), the namespace
 *                 argument left out when the case has none;
 *   self_link     {home?}: get_self_link(), with home_url() answering home when the case has one;
 *   process       {html} or {htmls}: wp_interactivity_process_directives(html) after the steps, out its answer; with
 *                 htmls each text in order on the same instance, out the list of answers.
 */
error_reporting(E_ALL & ~E_DEPRECATED);
if ($argc < 3) {
    fwrite(STDERR, "usage: php interactivity-driver.php <wordpress-dir> <case.json>\n");
    exit(2);
}
$qwAbspath = rtrim($argv[1], '/') . '/';
// the deep-state cases nest values deeper than json_decode's default depth
$GLOBALS['QWI_CASE'] = json_decode(file_get_contents($argv[2]), true, 100000, JSON_THROW_ON_ERROR);
$qwCase = $GLOBALS['QWI_CASE'];
$_SERVER['HTTP_HOST'] = 'example.org';
$_SERVER['SERVER_NAME'] = 'example.org';
$_SERVER['REQUEST_URI'] = $qwCase['uri'] ?? '/';
$_SERVER['REQUEST_METHOD'] = 'GET';
$_SERVER['SERVER_PROTOCOL'] = 'HTTP/1.1';
$_SERVER['SERVER_PORT'] = 80;
if (!empty($qwCase['https'])) {
    $_SERVER['HTTPS'] = 'on';
}
$GLOBALS['QW_OPTIONS'] = array(
    'siteurl' => 'http://example.org', 'home' => 'http://example.org', 'blogname' => 'Test', 'blogdescription' => '',
    'blog_charset' => 'UTF-8', 'template' => 'qwi-classic', 'stylesheet' => 'qwi-classic', 'active_plugins' => array(),
    'permalink_structure' => '', 'WPLANG' => '', 'db_version' => '61833', 'gmt_offset' => '0',
    'timezone_string' => '', 'date_format' => 'F j, Y', 'cron' => array('version' => 2),
);
define('ABSPATH', $qwAbspath);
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
foreach (['AUTH', 'SECURE_AUTH', 'LOGGED_IN', 'NONCE'] as $k) {
    define($k . '_KEY', 'k');
    define($k . '_SALT', 's');
}
require ABSPATH . 'wp-settings.php';

$GLOBALS['qwi_notices'] = array();
$GLOBALS['qwi_warnings'] = array();
add_action(
    'doing_it_wrong_run',
    static function ($function, $message) {
        $GLOBALS['qwi_notices'][] = array($function, $message);
    },
    10,
    2
);
set_error_handler(
    static function ($no, $text, $file, $line) {
        $GLOBALS['qwi_warnings'][] = "E$no: $text (" . basename($file) . ":$line)";
        return true;
    }
);

/** The closure a recipe stands for; $ns is the namespace of the step that holds it. */
function qwi_closure(string $recipe, string $ns): Closure {
    $parts = explode(':', $recipe, 2);
    $arg = $parts[1] ?? '';
    switch ($parts[0]) {
        case 'const':
            $value = json_decode($arg, true);
            return static function () use ($value) {
                return $value;
            };
        case 'throw':
            return static function () {
                throw new Exception('derived state that throws');
            };
        case 'context':
            return static function () use ($arg) {
                $context = wp_interactivity_get_context();
                return $context[$arg] ?? null;
            };
        case 'state':
            return static function () use ($arg) {
                $state = wp_interactivity_state();
                return $state[$arg] ?? null;
            };
        case 'write':
            $kv = explode(':', $arg, 2);
            $key = $kv[0];
            $value = json_decode($kv[1] ?? '', true);
            return static function () use ($ns, $key, $value) {
                wp_interactivity_state($ns, array($key => $value));
                return 'written';
            };
        case 'count':
            $n = 0;
            return static function () use (&$n) {
                return ++$n;
            };
        case 'element':
            return static function () {
                $element = wp_interactivity_get_element();
                return null === $element ? null : implode(',', array_keys($element['attributes']));
            };
    }
    throw new InvalidArgumentException("unknown recipe $recipe");
}

/** The value with every {"qw:derived": recipe} replaced by its closure. */
function qwi_live($value, string $ns) {
    if (is_array($value) && 1 === count($value) && isset($value['qw:derived']) && is_string($value['qw:derived'])) {
        return qwi_closure($value['qw:derived'], $ns);
    }
    if (is_array($value)) {
        foreach ($value as $k => $v) {
            $value[$k] = qwi_live($v, $ns);
        }
    }
    return $value;
}

/**
 * A PHP value as comparable text: an array as [key=>value,...] with integer keys as digits and string keys quoted, a
 * string quoted, an integer "i:<digits>", a float "d:<json_encode text>" (or INF, -INF, NAN), a closure "{closure}".
 */
function qwi_shape($value): string {
    if ($value instanceof Closure) {
        return '{closure}';
    }
    if (is_array($value)) {
        $parts = array();
        foreach ($value as $k => $v) {
            $parts[] = (is_int($k) ? (string) $k : qwi_quote((string) $k)) . '=>' . qwi_shape($v);
        }
        return '[' . implode(',', $parts) . ']';
    }
    if (is_string($value)) {
        return qwi_quote($value);
    }
    if (is_int($value)) {
        return 'i:' . $value;
    }
    if (is_float($value)) {
        if (is_nan($value)) {
            return 'd:NAN';
        }
        if (is_infinite($value)) {
            return $value > 0 ? 'd:INF' : 'd:-INF';
        }
        return 'd:' . json_encode($value);
    }
    if (is_bool($value)) {
        return $value ? 'true' : 'false';
    }
    if (null === $value) {
        return 'null';
    }
    return '{' . get_class($value) . '}';
}

function qwi_quote(string $text): string {
    return json_encode($text, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR);
}

$answer = array('out' => null, 'returns' => array());
try {
    foreach ($qwCase['steps'] ?? array() as $step) {
        list($kind, $ns, $value) = $step;
        $live = qwi_live($value, $ns);
        if ('state' === $kind || 'mergeState' === $kind) {
            $result = wp_interactivity_state($ns, $live);
        } elseif ('config' === $kind || 'mergeConfig' === $kind) {
            $result = wp_interactivity_config($ns, $live);
        } else {
            throw new InvalidArgumentException("unknown step $kind");
        }
        if ('state' === $kind || 'config' === $kind) {
            $answer['returns'][] = qwi_shape($result);
        }
    }
    switch ($qwCase['fn']) {
        case 'merge':
            break;
        case 'context_attr':
            $context = qwi_live($qwCase['context'], '');
            $answer['out'] = array_key_exists('namespace', $qwCase)
                ? wp_interactivity_data_wp_context($context, $qwCase['namespace'])
                : wp_interactivity_data_wp_context($context);
            break;
        case 'self_link':
            if (array_key_exists('home', $qwCase)) {
                $home = $qwCase['home'];
                add_filter(
                    'home_url',
                    static function () use ($home) {
                        return $home;
                    }
                );
            }
            $answer['out'] = get_self_link();
            break;
        case 'process':
            if (array_key_exists('htmls', $qwCase)) {
                $answer['out'] = array();
                foreach ($qwCase['htmls'] as $html) {
                    $answer['out'][] = wp_interactivity_process_directives($html);
                }
            } else {
                $answer['out'] = wp_interactivity_process_directives($qwCase['html']);
            }
            break;
        default:
            throw new InvalidArgumentException('unknown fn ' . $qwCase['fn']);
    }
} catch (Throwable $e) {
    $answer['throwable'] = get_class($e) . ': ' . $e->getMessage();
}
$data = wp_interactivity()->filter_script_module_interactivity_data(array());
$flags = JSON_HEX_TAG | JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_LINE_TERMINATORS;
$answer['data'] = array() === $data ? null : qwi_shape($data);
$answer['dataJson'] = array() === $data ? null : (string) wp_json_encode($data, $flags);
$answer['notices'] = $GLOBALS['qwi_notices'];
$answer['warnings'] = $GLOBALS['qwi_warnings'];
echo json_encode($answer, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR), "\n";
