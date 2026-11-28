<!DOCTYPE html><html><head><?php wp_head(); ?></head><body>
<?php while ( have_posts() ) : the_post(); ?><article><?php the_content(); ?></article><?php endwhile; ?>
<?php wp_footer(); ?></body></html>
