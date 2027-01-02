<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for lib-wp-html. A case is {"fn", "in", "args"}, with "in" any JSON value: the driver clears the
 * wp_kses_uri_attributes filters, runs WordPress's HTML tag processor (or WP_HTML_Processor::is_void) as "fn"
 * says, and returns {"out": result}. Op scripts run on the interactivity directives processor, the tag processor's
 * subclass that adds the balanced-tag methods; every tag processor op behaves on it as on the tag processor.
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
require QW_WP . 'interactivity-api/class-wp-interactivity-api-directives-processor.php';

/**
 * Harness rule: [start, length] in bytes of a bookmark's raw span in the current document, or null for an unknown
 * bookmark, as core/image's subclass reads it. The directives processor is final, so the protected bookmarks are read
 * through a closure bound to the processor.
 */
function qw_span(WP_HTML_Tag_Processor $p, string $n): ?array
{
    return (function (string $n): ?array {
        if (!isset($this->bookmarks[$n])) {
            return null;
        }
        return [$this->bookmarks[$n]->start, $this->bookmarks[$n]->length];
    })->call($p, $n);
}

/**
 * Harness rule: the doing-it-wrong notices recorded so far that lib-wp-html answers for: those of the directives
 * processor's balanced-tag methods and the tag processor's refused seeks. The tag processor's other notices (unknown
 * bookmarks, invalid names) are the typed API's difference, D2.
 */
function qw_balanced_notices(): array
{
    $seek = 'WP_HTML_Tag_Processor::seek: Too many calls to seek() - this can lead to performance issues.';
    return array_values(array_filter(
        $GLOBALS['qw_notices'] ?? [],
        fn($n) => $seek === $n || str_starts_with($n, 'WP_Interactivity_API_Directives_Processor::')
    ));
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
function qw_op(WP_Interactivity_API_Directives_Processor $p, array $op): mixed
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
        'span' => qw_span($p, $op[1]),
        // ["each_tag", ops] or ["each_tag", q, ops]
        'each_tag' => count($op) < 3
            ? qw_each($p, fn() => $p->next_tag(), $op[1])
            : qw_each($p, fn() => $p->next_tag($op[1]), $op[2]),
        'each_token' => qw_each($p, fn() => $p->next_token(), $op[1]),
        // Task 4: post-featured-image's copy of every attribute of $op[1]'s first tag onto the current tag
        'copy' => qw_copy($p, $op[1]),
        // the directives processor's balanced-tag methods; names_or_null keeps WordPress's null off an opener
        'names_or_null' => $p->get_attribute_names_with_prefix($op[1]),
        'visits_closer' => $p->has_and_visits_its_closer_tag(),
        'next_balanced_closer' => $p->next_balanced_tag_closer_tag(),
        'skip_to_closer' => $p->skip_to_tag_closer(),
        'template_content' => $p->get_content_between_balanced_template_tags(),
        'set_balanced_content' => $p->set_content_between_balanced_tags($op[1]),
        'append_after_template' => $p->append_content_after_template_tag_closer($op[1]),
        'notices' => qw_balanced_notices(),
        default => throw new InvalidArgumentException('unknown op ' . $op[0]),
    };
}

/** Sets every attribute of the first tag of $source on $p, with the value get_attribute gives; the results. */
function qw_copy(WP_Interactivity_API_Directives_Processor $p, string $source): array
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
function qw_each(WP_Interactivity_API_Directives_Processor $p, callable $next, array $ops): int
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
    $p = new WP_Interactivity_API_Directives_Processor($in['html']);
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
