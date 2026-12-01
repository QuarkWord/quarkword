<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * The template of the driver's page function (harness rule, not WordPress behaviour): a classic-theme page whose
 * head and footer are WordPress's wp_head and wp_footer, with markers around the loop so the driver can cut the page.
 */
?><!DOCTYPE html><html><head><?php wp_head(); ?></head><body><!--qw:content--><?php while ( have_posts() ) : the_post(); ?><article><?php the_content(); ?></article><?php endwhile; ?><!--qw:footer--><?php wp_footer(); ?></body></html>
