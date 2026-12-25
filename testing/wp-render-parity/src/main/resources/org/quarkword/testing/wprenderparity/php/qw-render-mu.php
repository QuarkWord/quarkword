<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Plugin Name: QuarkWord render harness
 * Description: The render parity harness's must-use plugin (QuarkWord test code, written for this harness). Loaded in
 * every process of a render site: it registers the fixtures' custom post types, taxonomies, block patterns and post
 * meta keys and the harness's echo binding source, turns interactivity directive processing off, applies a render
 * case's request settings, removes what QuarkWord never prints from a page case, and registers the harness's probe
 * blocks when the case's options ask for them.
 */

// Harness rule: directives stay as the blocks emit them (QuarkWord does not process them either).
add_filter( 'interactivity_process_directives', '__return_false' );

// Harness rule: the harness never sends mail (the install's notice included).
add_filter( 'pre_wp_mail', '__return_false' );

/*
 * The fixtures' custom post types and taxonomies, from qw-render-types.json beside this plugin's folder, registered
 * on every request with WordPress's defaults plus the fixture's arguments; then the fixtures' block patterns, each
 * with register_block_pattern and only its title and content; then the fixtures' post meta keys, each with
 * register_meta and only its subtype, type, single, show_in_rest and (when given) default.
 */
add_action(
	'init',
	static function () {
		$file = WP_CONTENT_DIR . '/qw-render-types.json';
		if ( ! is_file( $file ) ) {
			return;
		}
		$types = json_decode( file_get_contents( $file ), true, 512, JSON_THROW_ON_ERROR );
		foreach ( $types['postTypes'] as $t ) {
			register_post_type(
				$t['name'],
				array(
					'label'        => $t['label'],
					'hierarchical' => $t['hierarchical'],
					'public'       => $t['public'],
					'show_in_rest' => $t['showInRest'],
					'rewrite'      => array( 'slug' => $t['rewrite'] ?? $t['name'] ),
					'has_archive'  => $t['hasArchive'] ?? false,
				)
			);
		}
		foreach ( $types['taxonomies'] as $t ) {
			register_taxonomy(
				$t['name'],
				$t['objectTypes'],
				array(
					'label'        => $t['label'],
					'hierarchical' => $t['hierarchical'],
					'public'       => $t['public'],
					'show_in_rest' => $t['showInRest'],
					'rewrite'      => array( 'slug' => $t['rewrite'] ?? $t['name'] ),
				)
			);
		}
		foreach ( $types['patterns'] as $p ) {
			register_block_pattern(
				$p['name'],
				array(
					'title'   => $p['title'],
					'content' => $p['content'],
				)
			);
		}
		foreach ( $types['metaKeys'] as $k ) {
			$args = array(
				'object_subtype' => $k['subtype'],
				'type'           => $k['type'],
				'single'         => $k['single'],
				'show_in_rest'   => $k['showInRest'],
			);
			if ( array_key_exists( 'default', $k ) ) {
				$args['default'] = $k['default'];
			}
			if ( ! register_meta( 'post', $k['key'], $args ) ) {
				throw new RuntimeException( 'register_meta refused the fixture meta key ' . $k['key'] );
			}
		}
	},
	0
);

/*
 * The harness's binding source qw-test/echo (label Echo), registered on every request: it gives its arguments' v when
 * the key is there (null, the saved value, otherwise), as the QuarkWord side's twin does.
 */
add_action(
	'init',
	static function () {
		register_block_bindings_source(
			'qw-test/echo',
			array(
				'label'              => 'Echo',
				'get_value_callback' => static function ( $args ) {
					return array_key_exists( 'v', $args ) ? $args['v'] : null;
				},
			)
		);
	}
);

/*
 * A render case's request settings, from the global the case script sets before WordPress boots: the option
 * overrides (read as stored values, as pre_option filters return them), the case's permalink structure (its rewrite
 * rules built fresh in this request) and the logged-in user.
 */
if ( isset( $GLOBALS['qw_render_case'] ) ) {
	$qw_case = $GLOBALS['qw_render_case'];
	add_action(
		'doing_it_wrong_run',
		static function ( $function_name, $message ) {
			$GLOBALS['qw_render_notices'][] = "_doing_it_wrong($function_name): " . wp_strip_all_tags( $message );
		},
		10,
		2
	);
	foreach ( $qw_case['options'] as $qw_name => $qw_value ) {
		add_filter(
			'pre_option_' . $qw_name,
			static function () use ( $qw_value ) {
				return $qw_value;
			}
		);
	}
	if ( null !== $qw_case['permalinkStructure'] ) {
		$qw_structure = $qw_case['permalinkStructure'];
		add_filter(
			'pre_option_permalink_structure',
			static function () use ( $qw_structure ) {
				return $qw_structure;
			}
		);
		// an empty rule set makes WordPress build the rules for the structure above (inside the case's transaction)
		add_filter( 'pre_option_rewrite_rules', '__return_empty_array' );
	}
	if ( null !== $qw_case['userId'] ) {
		$qw_user = (int) $qw_case['userId'];
		add_filter(
			'determine_current_user',
			static function () use ( $qw_user ) {
				return $qw_user;
			},
			1000
		);
	}
	/*
	 * A page case (mode "page") compares the whole page: WordPress's side leaves out what QuarkWord never prints by
	 * design (the emoji script and styles, the generator tag, the RSD link, oEmbed discovery links and host script, the
	 * admin bar) and the feed links (an open gap until a later slice), and prints every file style as a link (the style
	 * budget 0), so the comparison does not depend on the inlined files' text.
	 */
	if ( 'page' === $qw_case['mode'] ) {
		add_action(
			'init',
			static function () {
				remove_action( 'wp_head', 'print_emoji_detection_script', 7 );
				remove_action( 'wp_enqueue_scripts', 'wp_enqueue_emoji_styles' );
				remove_action( 'wp_print_styles', 'print_emoji_styles' );
				remove_action( 'wp_head', 'rsd_link' );
				remove_action( 'wp_head', 'wp_generator' );
				remove_action( 'wp_head', 'wp_oembed_add_discovery_links', 4 );
				remove_action( 'wp_head', 'wp_oembed_add_discovery_links' );
				remove_action( 'wp_head', 'wp_oembed_add_host_js' );
				add_filter( 'show_admin_bar', '__return_false' );
				remove_action( 'wp_head', 'feed_links', 2 );
				remove_action( 'wp_head', 'feed_links_extra', 3 );
			},
			0
		);
		add_filter( 'styles_inline_size_limit', '__return_zero' );
	}
	unset( $qw_case, $qw_name, $qw_value, $qw_structure, $qw_user );
}

/*
 * The probe blocks, registered only when the option qw_render_probes is '1'.
 *
 * qw-test/probe prints, pipe-separated and HTML-escaped inside <p class="qw-probe">: the global post's id and
 * get_the_title() of it; the block context's postId; the main query's found_posts, max_num_pages and paged query
 * variable; the true conditionals among is_home, is_singular, is_archive, is_category, is_search and is_paged
 * (space-separated, in that order); $_GET['query-1-page'] as WordPress holds it ("(unset)" when absent, "(array)" for
 * an array); wp_date('F j, Y g:i a') and human_time_diff() up to now of the global post's timestamp (empty without a
 * global post); uniqid(); and post_password_required() as 1 or 0.
 *
 * qw-test/loop walks the main query with the_post() and renders its inner blocks once per post, as a copy of itself
 * named core/null given the context postId and postType of that post, rendered with dynamic false. Each item is an
 * <li> inside <ul class="qw-loop">. It rewinds the main query and restores its post afterwards.
 *
 * qw-test/chains (context postId, postType) prints, inside <div class="qw-chains"> and one per line, unescaped: for the
 * post of the context's postId (else the global post; the div is empty without one) get_the_title(), whether
 * post_password_required() (1 or 0), get_the_password_form(), get_the_excerpt(); then for the main query
 * get_pagenum_link(2) and paginate_links() with its defaults (empty when it gives nothing).
 *
 * qw-test/patterns prints the block pattern registry: inside <pre class="qw-probe-patterns">, one line per registered
 * pattern in registry order, its name, title, description, categories, keywords, blockTypes, postTypes,
 * templateTypes, inserter, viewportWidth and source joined by "|"; then inside <pre class="qw-probe-categories">, one
 * line per registered pattern category, its name, label and description joined by "|". A list is joined by ",", a
 * boolean is 1 or 0, an absent key is "-", and each field is escaped with esc_html.
 */
add_action(
	'init',
	static function () {
		if ( '1' !== get_option( 'qw_render_probes' ) ) {
			return;
		}
		register_block_type(
			'qw-test/probe',
			array(
				'uses_context'    => array( 'postId', 'postType' ),
				'render_callback' => 'qw_render_probe',
			)
		);
		register_block_type(
			'qw-test/loop',
			array(
				'render_callback' => 'qw_render_loop',
			)
		);
		register_block_type(
			'qw-test/chains',
			array(
				'uses_context'    => array( 'postId', 'postType' ),
				'render_callback' => 'qw_render_chains',
			)
		);
		register_block_type(
			'qw-test/patterns',
			array(
				'render_callback' => 'qw_render_patterns',
			)
		);
	}
);

function qw_render_probe( $attributes, $content, $block ) {
	global $wp_query;
	$post   = get_post();
	$fields = array();
	$fields[] = $post ? (string) $post->ID : '0';
	$fields[] = $post ? get_the_title( $post ) : '';
	$fields[] = isset( $block->context['postId'] ) ? (string) $block->context['postId'] : '';
	$fields[] = (string) $wp_query->found_posts;
	$fields[] = (string) $wp_query->max_num_pages;
	$fields[] = (string) get_query_var( 'paged' );
	$true = array();
	foreach ( array( 'is_home', 'is_singular', 'is_archive', 'is_category', 'is_search', 'is_paged' ) as $conditional ) {
		if ( $conditional() ) {
			$true[] = $conditional;
		}
	}
	$fields[] = implode( ' ', $true );
	if ( ! isset( $_GET['query-1-page'] ) ) {
		$fields[] = '(unset)';
	} elseif ( is_array( $_GET['query-1-page'] ) ) {
		$fields[] = '(array)';
	} else {
		$fields[] = (string) $_GET['query-1-page'];
	}
	$timestamp = $post ? get_post_timestamp( $post ) : false;
	$fields[]  = false === $timestamp ? '' : wp_date( 'F j, Y g:i a', $timestamp );
	$fields[]  = false === $timestamp ? '' : human_time_diff( $timestamp, time() );
	$fields[]  = uniqid();
	$fields[]  = post_password_required( $post ) ? '1' : '0';
	return '<p class="qw-probe">' . esc_html( implode( '|', $fields ) ) . '</p>';
}

function qw_render_loop( $attributes, $content, $block ) {
	global $wp_query;
	$items = '';
	while ( $wp_query->have_posts() ) {
		$wp_query->the_post();
		$copy              = $block->parsed_block;
		$copy['blockName'] = 'core/null';
		$item              = new WP_Block(
			$copy,
			array(
				'postId'   => get_the_ID(),
				'postType' => get_post_type(),
			)
		);
		$items            .= '<li>' . $item->render( array( 'dynamic' => false ) ) . '</li>';
	}
	$wp_query->rewind_posts();
	wp_reset_postdata();
	return '<ul class="qw-loop">' . $items . '</ul>';
}

function qw_render_chains( $attributes, $content, $block ) {
	$post = isset( $block->context['postId'] ) ? get_post( $block->context['postId'] ) : get_post();
	if ( ! $post ) {
		return '<div class="qw-chains"></div>';
	}
	$lines   = array();
	$lines[] = 'title: ' . get_the_title( $post );
	$lines[] = 'required: ' . ( post_password_required( $post ) ? '1' : '0' );
	$lines[] = 'form: ' . get_the_password_form( $post );
	$lines[] = 'excerpt: ' . get_the_excerpt( $post );
	$lines[] = 'pagenum: ' . get_pagenum_link( 2 );
	$lines[] = 'paginate: ' . (string) paginate_links();
	return '<div class="qw-chains">' . implode( "\n", $lines ) . '</div>';
}

function qw_render_patterns_field( $item, $key ) {
	if ( ! array_key_exists( $key, $item ) ) {
		return '-';
	}
	$value = $item[ $key ];
	if ( is_array( $value ) ) {
		$value = implode( ',', $value );
	} elseif ( is_bool( $value ) ) {
		$value = $value ? '1' : '0';
	}
	return esc_html( (string) $value );
}

function qw_render_patterns( $attributes, $content, $block ) {
	$keys     = array(
		'name',
		'title',
		'description',
		'categories',
		'keywords',
		'blockTypes',
		'postTypes',
		'templateTypes',
		'inserter',
		'viewportWidth',
		'source',
	);
	$patterns = array();
	foreach ( WP_Block_Patterns_Registry::get_instance()->get_all_registered() as $pattern ) {
		$fields = array();
		foreach ( $keys as $key ) {
			$fields[] = qw_render_patterns_field( $pattern, $key );
		}
		$patterns[] = implode( '|', $fields );
	}
	$categories = array();
	foreach ( WP_Block_Pattern_Categories_Registry::get_instance()->get_all_registered() as $category ) {
		$fields = array();
		foreach ( array( 'name', 'label', 'description' ) as $key ) {
			$fields[] = qw_render_patterns_field( $category, $key );
		}
		$categories[] = implode( '|', $fields );
	}
	return '<pre class="qw-probe-patterns">' . implode( "\n", $patterns ) . '</pre>'
		. '<pre class="qw-probe-categories">' . implode( "\n", $categories ) . '</pre>';
}
