<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Harness hooks of global-styles-driver.php (not WordPress behaviour), driven by the session in
 * $GLOBALS['QWGS_SESSION']:
 * - notices: the actions WordPress fires for _doing_it_wrong, wp_trigger_error and the deprecation helpers whatever
 *   WP_DEBUG says, collected per running case ($GLOBALS['qwgs_case'], "boot" before the first case);
 * - supports: each declared with add_theme_support at after_setup_theme, priority 99 (true: no arguments);
 * - declared styles: the block style registry as it stands at wp_loaded, before anything has built the theme
 *   origin, kept in $GLOBALS['qwgs_declared'] ({block: [names]});
 * - userContent: the content of a published wp_global_styles post for the active stylesheet, answered in memory to
 *   WP_Query through posts_pre_query (no post when null).
 */
if ( ! isset( $GLOBALS['QWGS_SESSION'] ) ) {
	return;
}
$GLOBALS['qwgs_notices'] = array();
$GLOBALS['qwgs_declared'] = array();

function qwgs_notice( $text ) {
	$GLOBALS['qwgs_notices'][ $GLOBALS['qwgs_case'] ?? 'boot' ][] = $text;
}
add_action( 'doing_it_wrong_run', static function ( $function_name, $message ) {
	qwgs_notice( "_doing_it_wrong($function_name): $message" );
}, 10, 2 );
add_action( 'wp_trigger_error_always_run', static function ( $function_name, $message ) {
	qwgs_notice( "wp_trigger_error($function_name): $message" );
}, 10, 2 );
add_action( 'deprecated_function_run', static function ( $function_name, $replacement ) {
	qwgs_notice( "_deprecated_function($function_name): $replacement" );
}, 10, 2 );
add_action( 'deprecated_argument_run', static function ( $function_name, $message ) {
	qwgs_notice( "_deprecated_argument($function_name): $message" );
}, 10, 2 );

if ( is_array( $GLOBALS['QWGS_SESSION']['supports'] ?? null ) ) {
	add_action( 'after_setup_theme', static function () {
		foreach ( $GLOBALS['QWGS_SESSION']['supports'] as $qwgs_name => $qwgs_value ) {
			if ( true === $qwgs_value ) {
				add_theme_support( $qwgs_name );
			} else {
				add_theme_support( $qwgs_name, $qwgs_value );
			}
		}
	}, 99 );
}

add_action( 'wp_loaded', static function () {
	$qwgs_registry = array();
	foreach ( WP_Block_Styles_Registry::get_instance()->get_all_registered() as $qwgs_block => $qwgs_styles ) {
		$qwgs_registry[ $qwgs_block ] = array_map( 'strval', array_keys( $qwgs_styles ) );
	}
	$GLOBALS['qwgs_declared'] = $qwgs_registry;
}, 1 );

if ( is_string( $GLOBALS['QWGS_SESSION']['userContent'] ?? null ) ) {
	add_filter( 'posts_pre_query', static function ( $posts, $query ) {
		if ( 'wp_global_styles' !== $query->get( 'post_type' ) ) {
			return $posts;
		}
		$post = new WP_Post( (object) array(
			'ID'           => 4242,
			'post_type'    => 'wp_global_styles',
			'post_status'  => 'publish',
			'post_title'   => 'Custom Styles',
			'post_content' => $GLOBALS['QWGS_SESSION']['userContent'],
			'post_date'    => '2026-01-01 00:00:00',
			'post_name'    => 'wp-global-styles-' . get_stylesheet(),
			'filter'       => 'raw',
		) );
		return 'ids' === $query->get( 'fields' ) ? array( 4242 ) : array( $post );
	}, 10, 2 );
}

/*
 * blockStyles: {block: [names]} registered with register_block_style at init, priority 10, as theme code declares
 * them (the label is the name).
 */
if ( is_array( $GLOBALS['QWGS_SESSION']['blockStyles'] ?? null ) ) {
	add_action( 'init', static function () {
		foreach ( $GLOBALS['QWGS_SESSION']['blockStyles'] as $qwgs_block => $qwgs_names ) {
			foreach ( $qwgs_names as $qwgs_name ) {
				register_block_style( $qwgs_block, array( 'name' => $qwgs_name, 'label' => $qwgs_name ) );
			}
		}
	}, 10 );
}
