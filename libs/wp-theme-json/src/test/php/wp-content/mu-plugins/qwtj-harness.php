<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Harness hooks of theme-json-driver.php (not WordPress behaviour), driven by the session in $GLOBALS['QWTJ_SESSION']:
 * - notices: the actions WordPress fires for _doing_it_wrong, wp_trigger_error and the deprecation helpers whatever
 *   WP_DEBUG says, collected per running case ($GLOBALS['qwtj_case'], "boot" before the first case);
 * - supports: each declared with add_theme_support at after_setup_theme, priority 99 (true: no arguments);
 * - blockTypes: each {name, selectors, supports, styles: [names]} registered at init, priority 20;
 * - blockStyles: {block: [names]} registered in the block style registry at init, priority 21;
 * - userContent: the content of a published wp_global_styles post for the active stylesheet, answered in memory to
 *   WP_Query through posts_pre_query (no post when null);
 * - customizerCss: what wp_get_custom_css returns (unchanged when null).
 */
if ( ! isset( $GLOBALS['QWTJ_SESSION'] ) ) {
	return;
}
$GLOBALS['qwtj_notices'] = array();

function qwtj_notice( $text ) {
	$GLOBALS['qwtj_notices'][ $GLOBALS['qwtj_case'] ?? 'boot' ][] = $text;
}
add_action( 'doing_it_wrong_run', static function ( $function_name, $message ) {
	qwtj_notice( "_doing_it_wrong($function_name): $message" );
}, 10, 2 );
add_action( 'wp_trigger_error_always_run', static function ( $function_name, $message ) {
	qwtj_notice( "wp_trigger_error($function_name): $message" );
}, 10, 2 );
add_action( 'deprecated_function_run', static function ( $function_name, $replacement ) {
	qwtj_notice( "_deprecated_function($function_name): $replacement" );
}, 10, 2 );
add_action( 'deprecated_argument_run', static function ( $function_name, $message ) {
	qwtj_notice( "_deprecated_argument($function_name): $message" );
}, 10, 2 );

if ( is_array( $GLOBALS['QWTJ_SESSION']['supports'] ?? null ) ) {
	add_action( 'after_setup_theme', static function () {
		foreach ( $GLOBALS['QWTJ_SESSION']['supports'] as $qwtj_name => $qwtj_value ) {
			if ( true === $qwtj_value ) {
				add_theme_support( $qwtj_name );
			} else {
				add_theme_support( $qwtj_name, $qwtj_value );
			}
		}
	}, 99 );
}

if ( is_array( $GLOBALS['QWTJ_SESSION']['blockTypes'] ?? null ) ) {
	add_action( 'init', static function () {
		foreach ( $GLOBALS['QWTJ_SESSION']['blockTypes'] as $qwtj_type ) {
			$qwtj_args = array();
			foreach ( array( 'selectors', 'supports' ) as $qwtj_key ) {
				if ( array_key_exists( $qwtj_key, $qwtj_type ) ) {
					$qwtj_args[ $qwtj_key ] = $qwtj_type[ $qwtj_key ];
				}
			}
			if ( isset( $qwtj_type['styles'] ) ) {
				$qwtj_args['styles'] = array();
				foreach ( $qwtj_type['styles'] as $qwtj_style ) {
					$qwtj_args['styles'][] = array( 'name' => $qwtj_style, 'label' => $qwtj_style );
				}
			}
			register_block_type( $qwtj_type['name'], $qwtj_args );
		}
	}, 20 );
}

if ( is_array( $GLOBALS['QWTJ_SESSION']['blockStyles'] ?? null ) ) {
	add_action( 'init', static function () {
		foreach ( $GLOBALS['QWTJ_SESSION']['blockStyles'] as $qwtj_block => $qwtj_names ) {
			foreach ( $qwtj_names as $qwtj_name ) {
				register_block_style( $qwtj_block, array( 'name' => $qwtj_name, 'label' => $qwtj_name ) );
			}
		}
	}, 21 );
}

if ( is_string( $GLOBALS['QWTJ_SESSION']['userContent'] ?? null ) ) {
	add_filter( 'posts_pre_query', static function ( $posts, $query ) {
		if ( 'wp_global_styles' !== $query->get( 'post_type' ) ) {
			return $posts;
		}
		$post = new WP_Post( (object) array(
			'ID'           => 4242,
			'post_type'    => 'wp_global_styles',
			'post_status'  => 'publish',
			'post_title'   => 'Custom Styles',
			'post_content' => $GLOBALS['QWTJ_SESSION']['userContent'],
			'post_date'    => '2026-01-01 00:00:00',
			'post_name'    => 'wp-global-styles-' . get_stylesheet(),
			'filter'       => 'raw',
		) );
		return 'ids' === $query->get( 'fields' ) ? array( 4242 ) : array( $post );
	}, 10, 2 );
}

if ( is_string( $GLOBALS['QWTJ_SESSION']['customizerCss'] ?? null ) ) {
	add_filter( 'wp_get_custom_css', static function () {
		return $GLOBALS['QWTJ_SESSION']['customizerCss'];
	} );
}
