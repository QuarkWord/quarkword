<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for lib-php-date. A case is {"fn", ...}: the driver sets the case's timezone_string and gmt_offset
 * options, runs the named function and returns {"value": typed tree, "warnings": [...]}, or {"fatal": class, ...}
 * when PHP throws. Functions: php_date (DateTime::format in a named zone), wp_date, date_i18n, mysql2date,
 * human_time_diff, wp_timezone_string, zone_letters ({"string": wp_timezone_string(), "letters": wp_date of
 * "P Z|e|T|I|p"}) and strtotime (of "text", in the zone UTC that WordPress sets). Where WordPress fails or warns on
 * an input, "absent" holds its value with that input absent (an empty timezone_string, an empty date_i18n result,
 * the NUL a trailing backslash prints dropped). With "probe", the case also returns what the zone data says at that
 * Unix time ("z": offsets a day, two hours and one hour around it, "t", "i" and "p" there). The case
 * {"fn": "versions"} returns PHP's time zone data version.
 */

declare(strict_types=1);

require getenv('QW_ORACLE_HOME') . '/bootstrap.php';
require QW_WP . 'class-wp-locale.php';
qw_load_functions(QW_WP . 'functions.php', [
    'wp_date', 'date_i18n', 'mysql2date', 'wp_timezone_string', 'wp_timezone', 'current_time', 'wp_maybe_decline_date',
]);
qw_load_functions(QW_WP . 'formatting.php', ['backslashit', 'human_time_diff', 'zeroise']);

const MINUTE_IN_SECONDS = 60;
const HOUR_IN_SECONDS = 60 * MINUTE_IN_SECONDS;
const DAY_IN_SECONDS = 24 * HOUR_IN_SECONDS;
const WEEK_IN_SECONDS = 7 * DAY_IN_SECONDS;
const MONTH_IN_SECONDS = 30 * DAY_IN_SECONDS;
const YEAR_IN_SECONDS = 365 * DAY_IN_SECONDS;

/** Environment stub: translation with context returns the English text. */
function _x($text, $context, $domain = 'default')
{
    return $text;
}

/** Environment stub: English plural selection. */
function _n($single, $plural, $number, $domain = 'default')
{
    return 1 == $number ? $single : $plural;
}

/** Environment stub: the site language is en_US. */
function get_locale()
{
    return 'en_US';
}

/** Environment stub: English is written left to right. */
function is_rtl()
{
    return false;
}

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

/** The zone's offsets around $ts and its abbreviation, flag and "p" at $ts: what the zone data says there. */
function qw_probe(DateTimeZone $zone, int $ts): array
{
    $offsets = [];
    foreach ([-86400, -7200, -3600, 0, 3600, 7200, 86400] as $delta) {
        $at = $ts + $delta;
        $offsets[] = is_int($at) ? (new DateTime('@' . $at))->setTimezone($zone)->getOffset() : null;
    }
    $here = (new DateTime('@' . $ts))->setTimezone($zone);
    return ['z' => $offsets, 't' => $here->format('T'), 'i' => $here->format('I'), 'p' => $here->format('p')];
}

/** PHP's strtotime in WordPress's default zone, UTC. */
function qw_strtotime(string $text): int|false
{
    date_default_timezone_set('UTC');
    return strtotime($text);
}

/** A function's value; "absent" is WordPress's value when the input it fails on is absent. */
function qw_case(array $in): array
{
    if ('zone_letters' === $in['fn']) {
        $letters = qw_call(static fn() => wp_date('P Z|e|T|I|p', (int) $in['ts']));
        $out = ['string' => qw_call(static fn() => wp_timezone_string()), 'letters' => $letters];
        if (isset($letters['fatal'])) {
            $GLOBALS['qw_options']['timezone_string'] = '';
            $out['absent'] = qw_call(static fn() => wp_date('P Z|e|T|I|p', (int) $in['ts']));
        }
        return $out;
    }
    $out = qw_call(static fn() => match ($in['fn']) {
        'php_date' => (new DateTime('@' . $in['ts']))
            ->setTimezone(new DateTimeZone($in['zone']))
            ->format($in['format']),
        'wp_date' => wp_date($in['format'], (int) $in['ts']),
        'date_i18n' => date_i18n($in['format'], (int) $in['ts'], $in['gmt']),
        'mysql2date' => mysql2date($in['format'], $in['date'], $in['translate']),
        'human_time_diff' => human_time_diff((int) $in['from'], (int) $in['to']),
        'wp_timezone_string' => wp_timezone_string(),
        'strtotime' => qw_strtotime($in['text']),
        default => throw new InvalidArgumentException('unknown function ' . $in['fn']),
    });
    if (isset($out['fatal']) && 'date_i18n' === $in['fn']) {
        $out['absent'] = qw_tree('');
    }
    if (isset($out['value']) && 'string' === $out['value']['t'] && [] !== $out['warnings']) {
        $text = base64_decode($out['value']['b64'], true);
        if (str_ends_with($text, "\0")) {
            // the format ended in a single backslash: WordPress warned and printed a NUL for it
            $out['absent'] = qw_tree(substr($text, 0, -1));
        }
    }
    return $out;
}

qw_run(function (array $in): array {
    if ('versions' === $in['fn']) {
        $zi = @fopen('/usr/share/zoneinfo/tzdata.zi', 'rb');
        $line = false === $zi ? '' : trim((string) fgets($zi));
        return ['php' => timezone_version_get(), 'tzdata' => str_starts_with($line, '# version ') ? substr($line, 10) : ''];
    }
    $GLOBALS['qw_options'] = [
        'timezone_string' => $in['timezone_string'] ?? '',
        'gmt_offset' => $in['gmt_offset'] ?? '0',
    ];
    $out = qw_case($in);
    if (isset($in['probe'])) {
        $GLOBALS['qw_options'] = [
            'timezone_string' => $in['timezone_string'] ?? '',
            'gmt_offset' => $in['gmt_offset'] ?? '0',
        ];
        try {
            $zone = 'php_date' === $in['fn'] ? new DateTimeZone($in['zone']) : wp_timezone();
            $out['probe'] = qw_probe($zone, (int) $in['probe']);
        } catch (DateInvalidTimeZoneException) {
            // no zone to probe
        }
    }
    return $out;
});
