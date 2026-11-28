<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for lib-wp-html. A case is {"fn", "in", "args"}, with "in" any JSON value: the driver clears the
 * wp_kses_uri_attributes filters, runs WordPress's HTML tag processor (or WP_HTML_Processor::is_void) as "fn"
 * says, and returns {"out": result}.
 */

declare(strict_types=1);

require getenv('QW_ORACLE_HOME') . '/bootstrap.php';
require QW_WP . 'compat-utf8.php';
require QW_WP . 'compat.php';
require QW_WP . 'class-wp-token-map.php';
// the bootstrap defines wp_is_valid_utf8, so utf8.php cannot be included as a whole
qw_load_functions(QW_WP . 'utf8.php', ['wp_has_noncharacters']);
require QW_WP . 'formatting.php';
require QW_WP . 'kses.php';
qw_load_functions(QW_WP . 'http.php', [
    'wp_parse_url',
    '_get_component_from_parsed_url_array',
    '_wp_translate_php_url_constant_to_key',
]);
foreach (['html5-named-character-references', 'class-wp-html-attribute-token', 'class-wp-html-span',
    'class-wp-html-doctype-info', 'class-wp-html-text-replacement', 'class-wp-html-decoder',
    'class-wp-html-tag-processor', 'class-wp-html-unsupported-exception', 'class-wp-html-active-formatting-elements',
    'class-wp-html-open-elements', 'class-wp-html-token', 'class-wp-html-stack-event',
    'class-wp-html-processor-state', 'class-wp-html-processor'] as $qw_file) {
    require QW_WP . 'html-api/' . $qw_file . '.php';
}

/** The tag processor with read access to a bookmark's raw span, as core/image's subclass reads it. */
final class QW_Probe extends WP_HTML_Tag_Processor
{
    /** [start, length] in bytes of the current document, or null for an unknown bookmark. */
    public function qw_span(string $n): ?array
    {
        if (!isset($this->bookmarks[$n])) {
            return null;
        }
        return [$this->bookmarks[$n]->start, $this->bookmarks[$n]->length];
    }
}

// Task 1: the helpers of the reader's harness (lib.php's toks and tags) and the op script

/** Every token: its name ("/" before a closer), then {modifiable text} for a non-tag and [comment type]. */
function qw_toks(string $html): string
{
    $p = new WP_HTML_Tag_Processor($html);
    $out = [];
    while ($p->next_token()) {
        $t = $p->get_token_type();
        $s = $p->get_token_name();
        if ('#tag' === $t && $p->is_tag_closer()) {
            $s = '/' . $s;
        }
        if ('#tag' !== $t) {
            $s .= '{' . $p->get_modifiable_text() . '}';
        }
        if ('#comment' === $t) {
            $s .= '[' . $p->get_comment_type() . ']';
        }
        $out[] = $s;
    }
    if ($p->paused_at_incomplete_token()) {
        $out[] = 'INCOMPLETE';
    }
    return implode(' ', $out);
}

/** Every tag next_tag($query) finds: its name, "/" before a closer. */
function qw_tags(string $html, mixed $query): string
{
    $p = new WP_HTML_Tag_Processor($html);
    $out = [];
    while ($p->next_tag($query)) {
        $out[] = ($p->is_tag_closer() ? '/' : '') . $p->get_tag();
    }
    return implode(' ', $out);
}

/** Runs one op, [name, args...], on the processor and returns its result. */
function qw_op(QW_Probe $p, array $op): mixed
{
    return match ($op[0]) {
        'next_tag' => $p->next_tag($op[1] ?? null),
        'next_token' => $p->next_token(),
        'get_tag' => $p->get_tag(),
        'is_tag_closer' => $p->is_tag_closer(),
        'has_self_closing_flag' => $p->has_self_closing_flag(),
        'paused' => $p->paused_at_incomplete_token(),
        'token_type' => $p->get_token_type(),
        'token_name' => $p->get_token_name(),
        'text' => $p->get_modifiable_text(),
        'comment_type' => $p->get_comment_type(),
        'get' => $p->get_attribute($op[1]),
        'set' => $p->set_attribute($op[1], $op[2]),
        'remove' => $p->remove_attribute($op[1]),
        'add_class' => $p->add_class($op[1]),
        'remove_class' => $p->remove_class($op[1]),
        'has_class' => $p->has_class($op[1]),
        'class_list' => iterator_to_array($p->class_list(), false),
        'names' => $p->get_attribute_names_with_prefix($op[1]),
        'html' => $p->get_updated_html(),
        'string' => (string) $p,
        'bookmark' => $p->set_bookmark($op[1]),
        'has_bookmark' => $p->has_bookmark($op[1]),
        'release' => $p->release_bookmark($op[1]),
        'seek' => $p->seek($op[1]),
        'span' => $p->qw_span($op[1]),
        // ["each_tag", ops] or ["each_tag", q, ops]
        'each_tag' => count($op) < 3
            ? qw_each($p, fn() => $p->next_tag(), $op[1])
            : qw_each($p, fn() => $p->next_tag($op[1]), $op[2]),
        'each_token' => qw_each($p, fn() => $p->next_token(), $op[1]),
        // Task 4: post-featured-image's copy of every attribute of $op[1]'s first tag onto the current tag
        'copy' => qw_copy($p, $op[1]),
        default => throw new InvalidArgumentException('unknown op ' . $op[0]),
    };
}

/** Sets every attribute of the first tag of $source on $p, with the value get_attribute gives; the results. */
function qw_copy(QW_Probe $p, string $source): array
{
    $from = new WP_HTML_Tag_Processor($source);
    $from->next_tag();
    $out = [];
    foreach ($from->get_attribute_names_with_prefix('') as $name) {
        $out[] = $p->set_attribute((string) $name, $from->get_attribute((string) $name));
    }
    return $out;
}

/** Advances with $next while it returns true, running $ops each time (their results discarded); the count. */
function qw_each(QW_Probe $p, callable $next, array $ops): int
{
    $count = 0;
    while ($next()) {
        $count++;
        foreach ($ops as $op) {
            qw_op($p, $op);
        }
    }
    return $count;
}

/** {"html", "ops", "uri_attributes_add"?}: the ops' results, in order. */
function qw_script(array $in): array
{
    if (isset($in['uri_attributes_add'])) {
        $add = $in['uri_attributes_add'];
        add_filter('wp_kses_uri_attributes', fn($a) => array_merge($a, $add));
    }
    $p = new QW_Probe($in['html']);
    $out = [];
    foreach ($in['ops'] as $op) {
        $out[] = qw_op($p, $op);
    }
    return $out;
}

qw_run(function ($in) {
    remove_all_filters('wp_kses_uri_attributes');
    return ['out' => match ($in['fn']) {
        // Task 1
        'is_void' => array_map(fn($t) => WP_HTML_Processor::is_void($t), $in['in']),
        'toks' => qw_toks($in['in']),
        'tags' => qw_tags($in['in']['html'], $in['in']['query'] ?? null),
        'script' => qw_script($in['in']),
    }];
});
