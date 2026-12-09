<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Writes the fixtures through WordPress's own APIs, in two processes:
 *   php render-setup.php identities <input.json> <output.json>
 *       the time zone, the permalink structure, the users, the terms and the classic menus; answers each one's id by
 *       ref
 *   php render-setup.php content <input.json> <output.json>
 *       the posts, the attachments, the featured images, the menu items and locations, the options, and the rewrite
 *       rules; answers the ids of the post format terms it made
 * The Java side resolves every {id:<ref>} placeholder and every reference to an id before the content step, so this
 * script receives ids, never refs (except the term parents of the first step, which it resolves as it goes).
 *
 * render-case.php also requires this file, for qw_render_save_post() (a case's written posts); the steps run only
 * when this file is the script php was started with.
 */

/** The fixtures' text is stored as WordPress's own writers store it: they take slashed data and unslash it. */
function qw_render_save_post( array $p ) {
	$data = array(
		'post_type'      => $p['type'],
		'post_status'    => $p['status'],
		'post_title'     => $p['title'],
		'post_content'   => $p['content'],
		'post_excerpt'   => $p['excerpt'],
		'post_author'    => $p['author'],
		'post_date'      => $p['date'],
		'post_name'      => $p['slug'] ?? '',
		'post_password'  => $p['password'] ?? '',
		'post_parent'    => $p['parent'],
		'menu_order'     => $p['menuOrder'],
		'comment_status' => 'closed',
		'ping_status'    => 'closed',
	);
	if ( null !== $p['categories'] ) {
		$data['post_category'] = $p['categories'];
	}
	if ( $p['replace'] ) {
		$data['ID']        = $p['id'];
		$data['edit_date'] = true;
		$id                = wp_update_post( wp_slash( $data ), true );
	} else {
		$data['import_id'] = $p['id'];
		$id                = wp_insert_post( wp_slash( $data ), true );
	}
	qw_render_check( $id, $p['id'], 'post' );
	foreach ( $p['terms'] as $taxonomy => $term_ids ) {
		qw_render_check( wp_set_object_terms( $id, array_map( 'intval', $term_ids ), $taxonomy ), null, "terms of $id" );
	}
	if ( $p['sticky'] ) {
		stick_post( $id );
	} elseif ( $p['replace'] ) {
		unstick_post( $id );
	}
	if ( null !== $p['format'] ) {
		qw_render_check( set_post_format( $id, $p['format'] ), null, "format of $id" );
	} elseif ( $p['replace'] && 'post' === $p['type'] ) {
		set_post_format( $id, '' );
	}
	if ( null !== $p['theme'] ) {
		qw_render_check( wp_set_object_terms( $id, $p['theme'], 'wp_theme' ), null, "theme of $id" );
	}
	if ( null !== $p['area'] ) {
		qw_render_check( wp_set_object_terms( $id, $p['area'], 'wp_template_part_area' ), null, "area of $id" );
	}
	foreach ( $p['removeMeta'] as $key ) {
		delete_post_meta( $id, $key );
	}
	foreach ( $p['meta'] as $key => $value ) {
		update_post_meta( $id, $key, wp_slash( $value ) );
	}
	if ( null !== $p['thumbnail'] ) {
		qw_render_check( set_post_thumbnail( $id, $p['thumbnail'] ), null, "featured image of $id" );
	} elseif ( $p['replace'] ) {
		delete_post_thumbnail( $id );
	}
	qw_render_modified( $id, $p['modified'] ?? $p['date'] );
	return $id;
}

/**
 * Harness rule: a post's modification date is the fixture's (its modifiedLocal, else its date), never the time the
 * harness happened to save it. It is written through wp_update_post with the modification fields set by the
 * wp_insert_post_data filter, the only way WordPress's writers take a modification date.
 */
function qw_render_modified( $id, $local ) {
	$post = get_post( $id );
	if ( $post->post_modified === $local ) {
		return;
	}
	$gmt    = get_gmt_from_date( $local );
	$filter = static function ( $data, $postarr ) use ( $id, $local, $gmt ) {
		if ( isset( $postarr['ID'] ) && (int) $postarr['ID'] === $id ) {
			$data['post_modified']     = $local;
			$data['post_modified_gmt'] = $gmt;
		}
		return $data;
	};
	add_filter( 'wp_insert_post_data', $filter, 10, 2 );
	qw_render_check( wp_update_post( array( 'ID' => $id, 'edit_date' => true ), true ), $id, "modification date of $id" );
	remove_filter( 'wp_insert_post_data', $filter, 10 );
}

/** Fails the step on a WP_Error, a false, or an id other than the one expected. */
function qw_render_check( $result, $expected, $what ) {
	if ( is_wp_error( $result ) ) {
		throw new RuntimeException( "$what: " . $result->get_error_code() . ' ' . $result->get_error_message() );
	}
	if ( false === $result || ( null !== $expected && (int) $result !== (int) $expected ) ) {
		throw new RuntimeException( "$what: WordPress answered " . var_export( $result, true ) );
	}
	return $result;
}

function qw_render_identities( array $in ) {
	update_option( 'timezone_string', $in['timezone'] );
	// stored now, so that the content step boots with it: custom post types and taxonomies add their rewrite rules
	// only when the site uses pretty permalinks while they register
	global $wp_rewrite;
	$wp_rewrite->set_permalink_structure( $in['permalinkStructure'] );
	$ids   = array();
	$admin = $in['users'][0];
	$ids[ $admin['ref'] ] = qw_render_check(
		wp_update_user(
			wp_slash(
				array(
					'ID'           => $in['adminId'],
					'display_name' => $admin['displayName'],
					'description'  => $admin['description'],
					'first_name'   => $admin['firstName'],
					'last_name'    => $admin['lastName'],
				)
			)
		),
		$in['adminId'],
		'user ' . $admin['ref']
	);
	$deleted = array();
	foreach ( array_slice( $in['users'], 1 ) as $u ) {
		if ( $u['deleted'] ) {
			$deleted[] = $u['ref'];
			continue;
		}
		$ids[ $u['ref'] ] = qw_render_check(
			wp_insert_user(
				wp_slash(
					array(
						'user_login'   => $u['login'],
						'user_pass'    => 'qw-render',
						'user_email'   => $u['email'],
						'role'         => $u['role'],
						'display_name' => $u['displayName'],
						'description'  => $u['description'],
						'first_name'   => $u['firstName'],
						'last_name'    => $u['lastName'],
					)
				)
			),
			null,
			'user ' . $u['ref']
		);
	}
	// Harness rule: a deleted user gets the next ids after the users that exist, which no user has.
	$next = max( $ids ) + 1;
	foreach ( $deleted as $ref ) {
		$ids[ $ref ] = $next++;
	}

	// Harness rule: the install's default category (made with term id 1) is replaced by one made here, in the
	// harness's term range: the old one is renamed, the new one becomes the default, then the old one is deleted.
	$old = (int) get_option( 'default_category' );
	qw_render_check( wp_update_term( $old, 'category', array( 'slug' => 'qw-install-default' ) ), null, 'default category' );
	$default = qw_render_check( wp_insert_term( 'Uncategorized', 'category', array( 'slug' => 'uncategorized' ) ), null, 'default category' );
	update_option( 'default_category', $default['term_id'] );
	qw_render_check( wp_delete_term( $old, 'category' ), null, 'install category' );

	$pending = $in['terms'];
	while ( $pending ) {
		$left = array();
		foreach ( $pending as $t ) {
			if ( null !== $t['parentRef'] && ! isset( $ids[ $t['parentRef'] ] ) ) {
				$left[] = $t;
				continue;
			}
			$args = array(
				'slug'        => $t['slug'],
				'description' => $t['description'],
				'parent'      => null === $t['parentRef'] ? 0 : $ids[ $t['parentRef'] ],
			);
			if ( 'category' === $t['taxonomy'] && 'uncategorized' === $t['slug'] ) {
				$args['name'] = $t['name'];
				qw_render_check( wp_update_term( $default['term_id'], 'category', wp_slash( $args ) ), null, 'term ' . $t['ref'] );
				$ids[ $t['ref'] ] = (int) $default['term_id'];
				continue;
			}
			$made             = qw_render_check( wp_insert_term( wp_slash( $t['name'] ), $t['taxonomy'], wp_slash( $args ) ), null, 'term ' . $t['ref'] );
			$ids[ $t['ref'] ] = (int) $made['term_id'];
		}
		if ( count( $left ) === count( $pending ) ) {
			throw new RuntimeException( 'term parents that are never created' );
		}
		$pending = $left;
	}
	foreach ( $in['menus'] as $m ) {
		$ids[ $m['ref'] ] = qw_render_check( wp_create_nav_menu( $m['name'] ), null, 'menu ' . $m['ref'] );
	}
	return array( 'ids' => (object) array_map( 'intval', $ids ) );
}

function qw_render_content( array $in ) {
	require_once ABSPATH . 'wp-admin/includes/media.php';
	require_once ABSPATH . 'wp-admin/includes/file.php';
	require_once ABSPATH . 'wp-admin/includes/image.php';

	$thumbnails = array();
	foreach ( $in['posts'] as $p ) {
		$thumbnail      = $p['thumbnail'];
		$p['thumbnail'] = null;
		qw_render_save_post( $p );
		if ( null !== $thumbnail ) {
			$thumbnails[ $p['id'] ] = $thumbnail;
		}
	}
	foreach ( $in['attachments'] as $a ) {
		qw_render_attachment( $a );
	}
	foreach ( $thumbnails as $id => $thumbnail ) {
		qw_render_check( set_post_thumbnail( $id, $thumbnail ), null, "featured image of $id" );
	}
	$locations = array();
	foreach ( $in['menus'] as $m ) {
		foreach ( $m['items'] as $position => $item ) {
			// the item's post is created first with its fixed id, then filled in as a menu item
			qw_render_check(
				wp_insert_post(
					array(
						'import_id'   => $item['id'],
						'post_type'   => 'nav_menu_item',
						'post_status' => 'draft',
					),
					true
				),
				$item['id'],
				'menu item ' . $item['id']
			);
			$args = array(
				'menu-item-title'     => $item['title'],
				'menu-item-parent-id' => $item['parent'],
				'menu-item-position'  => $position + 1,
				'menu-item-status'    => 'publish',
			);
			if ( null !== $item['url'] ) {
				$args['menu-item-type'] = 'custom';
				$args['menu-item-url']  = $item['url'];
			} else {
				$args['menu-item-type']      = $item['type'];
				$args['menu-item-object']    = $item['object'];
				$args['menu-item-object-id'] = $item['objectId'];
			}
			qw_render_check( wp_update_nav_menu_item( $m['id'], $item['id'], wp_slash( $args ) ), $item['id'], 'menu item ' . $item['id'] );
		}
		foreach ( $m['locations'] as $location ) {
			$locations[ $location ] = $m['id'];
		}
	}
	if ( $locations ) {
		set_theme_mod( 'nav_menu_locations', $locations );
	}
	foreach ( $in['options'] as $name => $value ) {
		update_option( $name, $value );
	}
	flush_rewrite_rules( false );

	$ids = array();
	foreach ( get_terms( array( 'taxonomy' => 'post_format', 'hide_empty' => false ) ) as $term ) {
		$ids[ $term->slug ] = (int) $term->term_id;
	}
	return array( 'ids' => (object) $ids );
}

/**
 * Uploads one attachment file as WordPress's media library does (media_handle_sideload: the file moved into the
 * uploads, its metadata and sizes generated), into the upload folder of the attachment's own month.
 */
function qw_render_attachment( array $a ) {
	$subdir = '/' . substr( $a['date'], 0, 4 ) . '/' . substr( $a['date'], 5, 2 );
	$folder = static function ( $dirs ) use ( $subdir ) {
		$dirs['subdir'] = $subdir;
		$dirs['path']   = $dirs['basedir'] . $subdir;
		$dirs['url']    = $dirs['baseurl'] . $subdir;
		return $dirs;
	};
	add_filter( 'upload_dir', $folder );
	$copy = wp_tempnam( $a['fileName'] );
	copy( $a['file'], $copy );
	$data = array(
		'import_id'      => $a['id'],
		'post_excerpt'   => $a['caption'],
		'post_author'    => $a['author'],
		'post_date'      => $a['date'],
		'comment_status' => 'closed',
		'ping_status'    => 'closed',
	);
	// an empty title or description is left out, so WordPress's sideload default applies, as on QuarkWord's side
	if ( '' !== $a['title'] ) {
		$data['post_title'] = $a['title'];
	}
	if ( '' !== $a['description'] ) {
		$data['post_content'] = $a['description'];
	}
	$id = media_handle_sideload(
		array(
			'name'     => $a['fileName'],
			'tmp_name' => $copy,
		),
		$a['parent'],
		null,
		wp_slash( $data )
	);
	remove_filter( 'upload_dir', $folder );
	qw_render_check( $id, $a['id'], 'attachment ' . $a['id'] );
	if ( '' !== $a['alt'] ) {
		update_post_meta( $id, '_wp_attachment_image_alt', wp_slash( $a['alt'] ) );
	}
	qw_render_modified( $id, $a['date'] );
}

if ( PHP_SAPI === 'cli' && isset( $argv[0] ) && realpath( $argv[0] ) === __FILE__ ) {
	if ( 4 !== $argc || ! in_array( $argv[1], array( 'identities', 'content' ), true ) ) {
		fwrite( STDERR, "usage: php render-setup.php identities|content <input.json> <output.json>\n" );
		exit( 2 );
	}
	require __DIR__ . '/render-config.php';
	require ABSPATH . 'wp-settings.php';
	$qw_in = json_decode( file_get_contents( $argv[2] ), true, 512, JSON_THROW_ON_ERROR );
	// content is stored as an administrator stores it (unfiltered HTML)
	wp_set_current_user( $qw_in['adminId'] );
	$qw_out = 'identities' === $argv[1] ? qw_render_identities( $qw_in ) : qw_render_content( $qw_in );
	file_put_contents( $argv[3], json_encode( $qw_out, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR ) );
}
