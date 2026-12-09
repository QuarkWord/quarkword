<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Installs WordPress into the site's empty database:
 *   php render-install.php <input.json> <output.json>
 * The input names the site title, the administrator (the fixtures' first user: login, e-mail) and the theme.
 *
 * Harness rules, applied here and nowhere else:
 * - the tables are created first and their id counters moved apart (users from 501, terms from 2001, term taxonomy
 *   ids from 3001), so the administrator the install creates is user 501 and an id of one kind never names another.
 *   After the install's content is deleted, posts WordPress makes on its own (revisions, the navigation fallback,
 *   global styles) get ids from 100001, so they never take a fixture's fixed id (1001 to 1999);
 * - comments and pings default to closed before any content is written;
 * - the content the install writes (its posts, pages and comment) is deleted, so that the fixtures' posts are the
 *   site's only ones.
 * The install's default category is replaced in render-setup.php, where the fixtures' terms are written.
 */

define( 'WP_INSTALLING', true );
require __DIR__ . '/render-config.php';
require ABSPATH . 'wp-settings.php';
require_once ABSPATH . 'wp-admin/includes/upgrade.php';

$qw_in = json_decode( file_get_contents( $argv[1] ), true, 512, JSON_THROW_ON_ERROR );

global $wpdb;
make_db_current_silent();
foreach ( array( 'users' => 501, 'terms' => 2001, 'term_taxonomy' => 3001 ) as $qw_table => $qw_first ) {
	$wpdb->query( "ALTER TABLE {$wpdb->prefix}{$qw_table} AUTO_INCREMENT = $qw_first" );
}

$qw_result = wp_install( $qw_in['title'], $qw_in['login'], $qw_in['email'], true, '', wp_slash( 'qw-render-admin' ) );
update_option( 'default_comment_status', 'closed' );
update_option( 'default_ping_status', 'closed' );

foreach ( get_posts( array( 'post_type' => 'any', 'post_status' => 'any', 'numberposts' => -1, 'fields' => 'ids' ) ) as $qw_id ) {
	wp_delete_post( $qw_id, true );
}
// moved only now: the install's own content refers to its first post by the fixed id 1
$wpdb->query( "ALTER TABLE {$wpdb->posts} AUTO_INCREMENT = 100001" );

switch_theme( $qw_in['theme'] );

$qw_out = array(
	'userId'      => (int) $qw_result['user_id'],
	'theme'       => get_stylesheet(),
	'imageEditor' => wp_image_editor_supports( array( 'mime_type' => 'image/jpeg' ) ),
	'posts'       => (int) $wpdb->get_var( "SELECT COUNT(*) FROM {$wpdb->posts}" ),
);
file_put_contents( $argv[2], json_encode( $qw_out, JSON_UNESCAPED_SLASHES | JSON_THROW_ON_ERROR ) );
