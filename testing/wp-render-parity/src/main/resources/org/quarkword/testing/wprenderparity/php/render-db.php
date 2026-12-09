<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * The render harness's database drop-in (copied to the run's wp-content/db.php). In a render case (the constant
 * QW_RENDER_TRANSACTION) it opens WordPress's connection itself and starts a transaction on it before WordPress runs
 * a single query, so every write of the request, the ones made while WordPress boots included, is rolled back when
 * the process ends. Elsewhere (install, set-up, warm-up) it does nothing and WordPress connects as usual.
 */

if ( defined( 'QW_RENDER_TRANSACTION' ) ) {
	$GLOBALS['wpdb'] = new wpdb( DB_USER, DB_PASSWORD, DB_NAME, DB_HOST );
	if ( false === $GLOBALS['wpdb']->query( 'START TRANSACTION' ) ) {
		fwrite( STDERR, "cannot start the case's transaction\n" );
		exit( 4 );
	}
	register_shutdown_function(
		static function () {
			$GLOBALS['wpdb']->query( 'ROLLBACK' );
		}
	);
}
