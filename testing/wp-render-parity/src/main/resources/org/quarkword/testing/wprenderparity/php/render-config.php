<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * The render harness's WordPress configuration, required by every harness script before wp-settings.php. Everything
 * that differs between runs comes from the environment the Java side sets:
 *   QW_RENDER_ABSPATH      the release tree (ends with /)
 *   QW_RENDER_CONTENT_DIR  the run's own wp-content (themes linked from the tree, the harness's must-use plugin,
 *                          the database drop-in and the uploads)
 *   QW_RENDER_DB           the site's database
 *   QW_DB_HOST, QW_DB_PORT, QW_DB_USER, QW_DB_PASSWORD  the MySQL server
 * Every key and salt is a constant, so WordPress never writes random ones and nonces and cookie hashes are the same
 * in every process.
 */

function qw_render_env( $name ) {
	$value = getenv( $name );
	if ( false === $value || '' === $value ) {
		fwrite( STDERR, "the environment variable $name is not set\n" );
		exit( 2 );
	}
	return $value;
}

error_reporting( E_ALL & ~E_DEPRECATED );

define( 'QW_RENDER_HOME', 'http://example.org' );
define( 'ABSPATH', qw_render_env( 'QW_RENDER_ABSPATH' ) );
define( 'WP_CONTENT_DIR', qw_render_env( 'QW_RENDER_CONTENT_DIR' ) );
define( 'WP_CONTENT_URL', QW_RENDER_HOME . '/wp-content' );
define( 'WP_HOME', QW_RENDER_HOME );
define( 'WP_SITEURL', QW_RENDER_HOME );

define( 'DB_NAME', qw_render_env( 'QW_RENDER_DB' ) );
define( 'DB_USER', qw_render_env( 'QW_DB_USER' ) );
define( 'DB_PASSWORD', qw_render_env( 'QW_DB_PASSWORD' ) );
define( 'DB_HOST', qw_render_env( 'QW_DB_HOST' ) . ':' . qw_render_env( 'QW_DB_PORT' ) );
define( 'DB_CHARSET', 'utf8mb4' );
define( 'DB_COLLATE', '' );

define( 'AUTH_KEY', 'qw-render-auth-key' );
define( 'SECURE_AUTH_KEY', 'qw-render-secure-auth-key' );
define( 'LOGGED_IN_KEY', 'qw-render-logged-in-key' );
define( 'NONCE_KEY', 'qw-render-nonce-key' );
define( 'AUTH_SALT', 'qw-render-auth-salt' );
define( 'SECURE_AUTH_SALT', 'qw-render-secure-auth-salt' );
define( 'LOGGED_IN_SALT', 'qw-render-logged-in-salt' );
define( 'NONCE_SALT', 'qw-render-nonce-salt' );

define( 'WP_DEBUG', false );
define( 'WP_CACHE', false );
define( 'DISABLE_WP_CRON', true );
define( 'AUTOMATIC_UPDATER_DISABLED', true );
define( 'WP_HTTP_BLOCK_EXTERNAL', true );

$table_prefix = 'wp_';

$_SERVER['HTTP_HOST']       = 'example.org';
$_SERVER['SERVER_NAME']     = 'example.org';
$_SERVER['SERVER_PORT']     = '80';
$_SERVER['REQUEST_METHOD']  = 'GET';
$_SERVER['SERVER_PROTOCOL'] = 'HTTP/1.1';
if ( ! isset( $_SERVER['REQUEST_URI'] ) ) {
	$_SERVER['REQUEST_URI'] = '/';
}
