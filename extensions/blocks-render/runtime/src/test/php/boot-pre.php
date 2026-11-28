<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Pre-initialised hooks, required before boot.php (so before plugin.php loads): the posts of render-fixtures.json
 * stand in for the database (harness rule, not WordPress behaviour). qw_prime_fixtures() puts every fixture post
 * and its meta into the object cache once WordPress has loaded; posts_pre_query answers the attachment-children
 * queries the core shortcodes make (post_type attachment with post_parent, or post__in/include) from the same
 * fixtures, so that get_posts() and get_children() never reach the fake database. Every other query returns no
 * rows.
 */

/** The fixture file's posts, keyed by id, in file order. */
function qw_fixture_posts(): array
{
    static $posts = null;
    if (null === $posts) {
        $posts = array();
        foreach ($GLOBALS['QW_FIXTURES']['posts'] ?? array() as $row) {
            $posts[(int) $row['ID']] = $row;
        }
    }
    return $posts;
}

/** A fixture row as the WP_Post WordPress would read from its database. */
function qw_fixture_post(array $row): WP_Post
{
    $date = $row['post_date'] ?? '2026-01-01 00:00:00';
    return new WP_Post((object) array(
        'ID' => (int) $row['ID'],
        'post_author' => (int) ($row['post_author'] ?? 1),
        'post_date' => $date,
        'post_date_gmt' => $date,
        'post_content' => (string) ($row['post_content'] ?? ''),
        'post_title' => (string) ($row['post_title'] ?? ''),
        'post_excerpt' => (string) ($row['post_excerpt'] ?? ''),
        'post_status' => (string) ($row['post_status'] ?? 'publish'),
        'comment_status' => 'closed',
        'ping_status' => 'closed',
        'post_password' => (string) ($row['post_password'] ?? ''),
        'post_name' => (string) ($row['post_name'] ?? sanitize_title($row['post_title'] ?? ('post-' . $row['ID']))),
        'to_ping' => '',
        'pinged' => '',
        'post_modified' => $date,
        'post_modified_gmt' => $date,
        'post_content_filtered' => '',
        'post_parent' => (int) ($row['post_parent'] ?? 0),
        'guid' => (string) ($row['guid'] ?? ('http://example.org/?p=' . $row['ID'])),
        'menu_order' => (int) ($row['menu_order'] ?? 0),
        'post_type' => (string) ($row['post_type'] ?? 'post'),
        'post_mime_type' => (string) ($row['post_mime_type'] ?? ''),
        'comment_count' => 0,
        'filter' => 'raw',
    ));
}

/** Primes the object cache with every fixture post and its meta (values stored as the database holds them). */
function qw_prime_fixtures(): void
{
    foreach (qw_fixture_posts() as $id => $row) {
        wp_cache_add($id, qw_fixture_post($row), 'posts');
        $meta = array();
        foreach ($row['meta'] ?? array() as $key => $values) {
            foreach ($values as $value) {
                $meta[$key][] = maybe_serialize($value);
            }
        }
        wp_cache_add($id, $meta, 'post_meta');
    }
}

/** The fixture posts a WP_Query for attachments (or an explicit id list) would select, in the query's order. */
function qw_fixture_query(WP_Query $q): ?array
{
    $vars = $q->query_vars;
    $ids = array_filter(array_map('intval', (array) ($vars['post__in'] ?? array())));
    if (array() === $ids && !empty($vars['include'])) {
        $ids = wp_parse_id_list($vars['include']);
    }
    $parent = isset($vars['post_parent']) && '' !== $vars['post_parent'] ? (int) $vars['post_parent'] : null;
    $type = $vars['post_type'] ?? '';
    if (array() === $ids && (null === $parent || 'attachment' !== $type)) {
        return null;
    }
    $rows = array();
    foreach (qw_fixture_posts() as $id => $row) {
        if (array() !== $ids && !in_array($id, $ids, true)) {
            continue;
        }
        if (array() === $ids) {
            if ((int) ($row['post_parent'] ?? 0) !== $parent || 'attachment' !== ($row['post_type'] ?? 'post')) {
                continue;
            }
            $status = $vars['post_status'] ?? '';
            if ('' !== $status && 'any' !== $status && ($row['post_status'] ?? 'publish') !== $status) {
                continue;
            }
            $mime = $vars['post_mime_type'] ?? '';
            if ('' !== $mime && !wp_match_mime_types($mime, $row['post_mime_type'] ?? '')) {
                continue;
            }
        }
        if (!empty($vars['post__not_in']) && in_array($id, array_map('intval', (array) $vars['post__not_in']), true)) {
            continue;
        }
        $rows[] = qw_fixture_post($row);
    }
    $orderby = is_string($vars['orderby'] ?? '') ? trim((string) ($vars['orderby'] ?? '')) : '';
    $order = strtoupper((string) ($vars['order'] ?? 'DESC')) === 'ASC' ? 1 : -1;
    if ('post__in' === $orderby && array() !== $ids) {
        $rank = array_flip(array_values($ids));
        usort($rows, static fn($a, $b) => $rank[$a->ID] <=> $rank[$b->ID]);
    } elseif ('rand' === $orderby || 'none' === $orderby) {
        // keep file order: the harness has no random order
    } else {
        $keys = '' === $orderby ? array('post_date') : preg_split('/\s+/', $orderby);
        usort($rows, static function ($a, $b) use ($keys, $order) {
            foreach ($keys as $key) {
                $field = 'ID' === $key ? 'ID' : (str_starts_with($key, 'post_') || 'menu_order' === $key ? $key : 'post_' . $key);
                $c = property_exists($a, $field) ? ($a->$field <=> $b->$field) : 0;
                if (0 !== $c) {
                    return $order * $c;
                }
            }
            return $order * ($a->ID <=> $b->ID);
        });
    }
    return $rows;
}

$GLOBALS['wp_filter']['posts_pre_query'][10][] = array(
    'function' => static function ($posts, $q) {
        if (null !== $posts || $q->is_main_query()) {
            return $posts;
        }
        $rows = qw_fixture_query($q);
        if (null === $rows) {
            return $posts;
        }
        $q->found_posts = count($rows);
        $q->max_num_pages = 1;
        return $rows;
    },
    'accepted_args' => 2,
);
