<!DOCTYPE html>
<html <?php language_attributes(); ?>>
<head>
<meta charset="UTF-8">
<?php wp_head(); ?>
</head>
<body <?php body_class(); ?>>
<?php wp_body_open(); ?>
<?php
echo do_blocks(
	'<!-- wp:paragraph {"className":"is-style-qwch-note"} -->
<p class="is-style-qwch-note">Note</p>
<!-- /wp:paragraph -->

<!-- wp:heading -->
<h2 class="wp-block-heading">Head</h2>
<!-- /wp:heading -->

<!-- wp:group {"style":{"css":"color:red"}} -->
<div class="wp-block-group"><!-- wp:paragraph -->
<p>Inner</p>
<!-- /wp:paragraph --></div>
<!-- /wp:group -->

<!-- wp:buttons -->
<div class="wp-block-buttons"><!-- wp:button {"className":"is-style-outline"} -->
<div class="wp-block-button is-style-outline"><a class="wp-block-button__link wp-element-button">Go</a></div>
<!-- /wp:button --></div>
<!-- /wp:buttons -->'
);
?>

<?php wp_footer(); ?>
</body>
</html>
