<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Renders one case in this fresh process, as one front-end request:
 *   php render-case.php <input.json> <output.json>
 * The Java side has resolved every ref of the case to WordPress's ids. Order:
 * 1. the request: $_SERVER['REQUEST_URI'], $_GET (parsed from the case's query), $_COOKIE; the case's option
 *    overrides, permalink structure and user reach WordPress through the harness's must-use plugin;
 * 2. WordPress boots. In a case (input "transaction" true) the database drop-in starts a transaction on WordPress's
 *    connection before its first query, and rolls it back when the process ends: nothing the case writes stays;
 * 3. the visitor's post password, as the cookie WordPress's password form sets;
 * 4. the case's writes (posts and options), stored as an administrator stores them;
 * 5. wp() runs the main query for the request;
 * 6. the markup is rendered with do_blocks, or in the_content mode through the_content filters with the main query's
 *    first post set up; the second the render starts is recorded. In page mode WP_USE_THEMES is defined before
 *    WordPress boots, output buffering starts before wp(), and after it the template loader renders the whole page,
 *    as a visitor's request does; the page is the buffer, taken once every buffer WordPress opened above it is flushed
 *    into it (its callbacks run, as they do when a visitor's request ends: the classic theme's late styles are hoisted
 *    into the head there). A page request that exits (a redirect) writes no output,
 *    so the case fails; a shutdown function names the status it exited with.
 * The output holds the html (the page in page mode), the style, script and script module handles queued during the
 * render (in queue order), the interactivity state and config, the block-supports styles the render stored
 * (unprettified), the footer markup the render added (the non-empty output of each wp_footer callback added during
 * the render, run with output buffering, in priority order; none in page mode, where the page holds the footer), the
 * main query as "<found_posts> <max_num_pages> <paged>", the notices and the status (http_response_code() in page
 * mode, 200 otherwise). When the input asks for it ("globalSettings" true, the warm-up request), the output also holds
 * the active theme's wp_get_global_settings(), wp_get_global_styles() and wp_theme_has_theme_json().
 */

if ( 3 !== $argc ) {
	fwrite( STDERR, "usage: php render-case.php <input.json> <output.json>\n" );
	exit( 2 );
}
$qw_in   = json_decode( file_get_contents( $argv[1] ), true, 512, JSON_THROW_ON_ERROR );
$qw_page = 'page' === $qw_in['mode'];
if ( $qw_page ) {
	define( 'WP_USE_THEMES', true );
}

if ( $qw_in['transaction'] ) {
	define( 'QW_RENDER_TRANSACTION', true );
}
$_SERVER['REQUEST_URI'] = $qw_in['url'];
$qw_query               = parse_url( $qw_in['url'], PHP_URL_QUERY );
$_SERVER['QUERY_STRING'] = null === $qw_query || false === $qw_query ? '' : $qw_query;
$_GET                   = array();
parse_str( $qw_in['get'], $_GET );
$_POST    = array();
$_COOKIE  = $qw_in['cookies'];
$_REQUEST = $_GET;

$GLOBALS['qw_render_case']    = array(
	'options'            => $qw_in['options'],
	'permalinkStructure' => $qw_in['permalinkStructure'],
	'userId'             => $qw_in['userId'],
	'mode'               => $qw_in['mode'],
);
$GLOBALS['qw_render_notices'] = array();
set_error_handler(
	static function ( $level, $message, $file, $line ) {
		if ( in_array( $level, array( E_DEPRECATED, E_USER_DEPRECATED ), true ) ) {
			return true;
		}
		// an error silenced with @ is not a notice of the case
		if ( 0 === ( error_reporting() & E_WARNING ) ) {
			return false;
		}
		$GLOBALS['qw_render_notices'][] = "PHP warning: $message (" . basename( $file ) . ":$line)";
		return true;
	}
);

require __DIR__ . '/render-config.php';
require_once __DIR__ . '/render-setup.php';
require ABSPATH . 'wp-settings.php';

if ( null !== $qw_in['postPassword'] ) {
	require_once ABSPATH . WPINC . '/class-phpass.php';
	$qw_hasher = new PasswordHash( 8, true );
	$_COOKIE[ 'wp-postpass_' . COOKIEHASH ] = wp_slash( $qw_hasher->HashPassword( $qw_in['postPassword'] ) );
}

if ( $qw_in['writes']['posts'] || $qw_in['writes']['options'] ) {
	$qw_visitor = get_current_user_id();
	wp_set_current_user( $qw_in['adminId'] );
	foreach ( $qw_in['writes']['posts'] as $qw_post ) {
		qw_render_save_post( $qw_post );
	}
	foreach ( $qw_in['writes']['options'] as $qw_name => $qw_value ) {
		update_option( $qw_name, $qw_value );
	}
	wp_set_current_user( $qw_visitor );
}

if ( $qw_page ) {
	$GLOBALS['qw_render_page_done'] = false;
	register_shutdown_function(
		static function () {
			if ( $GLOBALS['qw_render_page_done'] ) {
				return;
			}
			while ( ob_get_level() > 0 ) {
				ob_end_clean();
			}
			fwrite(
				STDERR,
				'the request exited before its page was rendered, with status ' . (int) http_response_code() . "\n"
			);
		}
	);
	ob_start();
	$qw_page_level = ob_get_level();
}

wp();

global $wp_query;
$qw_main = $wp_query->found_posts . ' ' . $wp_query->max_num_pages . ' ' . (int) get_query_var( 'paged' );

function qw_render_modules() {
	$queue = new ReflectionProperty( 'WP_Script_Modules', 'queue' );
	return array_values( array_map( 'strval', (array) $queue->getValue( wp_script_modules() ) ) );
}

function qw_render_queued( array $before, array $after ) {
	return array_values( array_diff( $after, $before ) );
}

function qw_render_object( $value ) {
	return empty( $value ) ? new stdClass() : $value;
}

/** The wp_footer callbacks, by priority and then by their unique ids. */
function qw_render_footer_callbacks() {
	$hook = $GLOBALS['wp_filter']['wp_footer'] ?? null;
	if ( ! $hook instanceof WP_Hook ) {
		return array();
	}
	$out = array();
	foreach ( $hook->callbacks as $priority => $callbacks ) {
		foreach ( $callbacks as $id => $callback ) {
			$out[ $priority ][ $id ] = $callback;
		}
	}
	return $out;
}

/** The non-empty output of each wp_footer callback added since $before, lowest priority first. */
function qw_render_new_footer( array $before ) {
	$after = qw_render_footer_callbacks();
	ksort( $after, SORT_NUMERIC );
	$out = array();
	foreach ( $after as $priority => $callbacks ) {
		foreach ( $callbacks as $id => $callback ) {
			if ( isset( $before[ $priority ][ $id ] ) ) {
				continue;
			}
			ob_start();
			call_user_func_array( $callback['function'], array_slice( array( '' ), 0, (int) $callback['accepted_args'] ) );
			$printed = (string) ob_get_clean();
			// a callback that prints nothing adds nothing to the page
			if ( '' !== $printed ) {
				$out[] = $printed;
			}
		}
	}
	return $out;
}

$qw_styles  = wp_styles()->queue;
$qw_scripts = wp_scripts()->queue;
$qw_modules = qw_render_modules();
$qw_footer  = qw_render_footer_callbacks();
$qw_at      = time();
if ( $qw_page ) {
	require ABSPATH . WPINC . '/template-loader.php';
	while ( ob_get_level() > $qw_page_level ) {
		ob_end_flush();
	}
	$qw_html                        = (string) ob_get_clean();
	$GLOBALS['qw_render_page_done'] = true;
} elseif ( 'the_content' === $qw_in['mode'] ) {
	if ( have_posts() ) {
		the_post();
	}
	$qw_html = apply_filters( 'the_content', $qw_in['markup'] );
} else {
	$qw_html = do_blocks( $qw_in['markup'] );
}

$qw_interactivity = wp_interactivity();
$qw_state         = new ReflectionProperty( 'WP_Interactivity_API', 'state_data' );
$qw_config        = new ReflectionProperty( 'WP_Interactivity_API', 'config_data' );
$qw_out           = array(
	'html'                  => $qw_html,
	'styles'                => qw_render_queued( $qw_styles, wp_styles()->queue ),
	'scripts'               => qw_render_queued( $qw_scripts, wp_scripts()->queue ),
	'scriptModules'         => qw_render_queued( $qw_modules, qw_render_modules() ),
	'interactivityState'    => qw_render_object( $qw_state->getValue( $qw_interactivity ) ),
	'interactivityConfig'   => qw_render_object( $qw_config->getValue( $qw_interactivity ) ),
	'supportCss'            => (string) wp_style_engine_get_stylesheet_from_context( 'block-supports', array( 'prettify' => false ) ),
	'footer'                => $qw_page ? array() : qw_render_new_footer( $qw_footer ),
	'renderedAtEpochSecond' => $qw_at,
	'mainQuery'             => $qw_main,
	'notices'               => $GLOBALS['qw_render_notices'],
	'status'                => $qw_page ? (int) http_response_code() : 200,
);
if ( ! empty( $qw_in['globalSettings'] ) ) {
	$qw_out['globalSettings']    = qw_render_object( wp_get_global_settings() );
	$qw_out['globalStyles']      = qw_render_object( wp_get_global_styles() );
	$qw_out['themeHasThemeJson'] = wp_theme_has_theme_json();
}
file_put_contents( $argv[2], json_encode( $qw_out, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR ) );
