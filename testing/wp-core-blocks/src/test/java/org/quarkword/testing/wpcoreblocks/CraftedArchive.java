package org.quarkword.testing.wpcoreblocks;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A small archive shaped like a WordPress release, with made-up data in the places the extractor reads: one block,
 * one icon, an icon manifest, a social services function, a playlist templates function, the shared stylesheets, a
 * core patterns registration function with two listed pattern files and one unlisted, and a core theme.json with its
 * translatable paths.
 */
final class CraftedArchive {

    /**
     * A made-up core {@code theme.json}: carriage returns, a non-ASCII character and no final line feed, which the
     * extraction keeps byte for byte.
     */
    static final String CORE_THEME_JSON =
            "{\r\n\t\"version\": 3,\r\n\t\"settings\": { \"custom\": { \"made-up\": \"caf\u00e9 \\/ x\" } }\r\n}";

    /** A made-up core {@code theme-i18n.json}. */
    static final String CORE_THEME_I18N = "{\n  \"settings\": { \"custom\": { \"made-up\": \"Made-up label\" } }\n}\n";

    static final String MANIFEST = """
            <?php
            // Generated for a test.
            if ( ! defined( 'ABSPATH' ) ) {
            \tdie( 'Nothing here.' );
            }

            return array(
            \t'alpha' => array(
            \t\t'label'    => _x( 'Alpha', 'icon label' ),
            \t\t'filePath' => 'alpha.svg',
            \t),
            );
            """;

    static final String SOCIAL = """
            <?php
            /**
             * Made-up services.
             */
            function block_core_social_link_services( $service = '', $field = '' ) {
            \t$services_data = array(
            \t\t'one' => array(
            \t\t\t'name' => _x( 'One', 'ctx' ),
            \t\t\t'icon' => '<svg>it\\'s a \\\\ path</svg>',
            \t\t),
            \t);
            \t/** A filter. */
            \t$services_data = apply_filters( 'block_core_social_link_get_services', $services_data );
            \treturn $services_data;
            }
            """;

    static final String MEDIA = """
            <?php
            function other() {}
            function wp_underscore_playlist_templates() {
            \t?>
            <script type="text/html" id="tmpl-x">
            \t<?php
            \t/* a comment */
            \tprintf( _x( '[%s]', 'item' ), '{{ x }}' );
            \t?>
            \ttail
            </script>
            \t<?php
            }
            """;

    static final String PATTERNS = """
            <?php
            /**
             * Made-up patterns.
             */
            function _register_core_block_patterns_and_categories() {
            	$should_register = get_theme_support( 'core-block-patterns' );

            	if ( $should_register ) {
            		$names = array(
            			'alpha-posts',
            			'beta',
            		);

            		foreach ( $names as $name ) {
            			$pattern           = require __DIR__ . '/block-patterns/' . $name . '.php';
            			$pattern['source'] = 'core';
            			register_block_pattern( 'core/' . $name, $pattern );
            		}
            	}

            	register_block_pattern_category(
            		'one',
            		array(
            			'label'       => _x( 'One', 'Block pattern category' ),
            			'description' => __( 'The first.' ),
            		)
            	);
            	register_block_pattern_category( 'two', array( 'label' => _x( 'Two', 'c' ), \
            'description' => __( 'It\\'s <b>' ) ) );
            }

            /** Never read: the rest of the file. */
            function other_logic( $x ) {
            	if ( $x ) {
            		return wp_remote_get( $x );
            	}
            }
            """;

    static final String ALPHA = """
            <?php
            /**
             * A made-up pattern.
             */

            return array(
            	'title'      => _x( 'Alpha posts', 'Block pattern title' ),
            	'blockTypes' => array( 'core/query' ),
            	'categories' => array( 'one' ),
            	'content'    => '<!-- wp:paragraph --><p>' . esc_attr( __( 'It\\'s <b> & &amp; "q"' ) ) \
            . '</p><!-- /wp:paragraph -->'
            		. esc_html( __( 'x' ) ),
            );
            """;

    static final String BETA = """
            <?php
            return array(
            	'title'      => _x( 'Beta', 'Block pattern title' ),
            	'categories' => array( 'two' ),
            	'content'    => '<p>b</p>',
            );
            """;

    /** Not in the registration function's list, so never read: it holds what the evaluator refuses. */
    static final String UNLISTED = "<?php\nreturn array( 'title' => 'U', 'viewportWidth' => 500, 'content' => $x );\n";

    /** What the crafted media file's templates print. */
    static final String PLAYLIST = "<script type=\"text/html\" id=\"tmpl-x\">\n\t[{{ x }}]\ttail\n</script>\n\t";

    /** Where the release keeps its default theme. */
    static final String THEME = "wordpress/wp-content/themes/twentytwentyfive/";

    /** A made-up pattern file of the default theme that prints plain text. */
    static final String THEME_A = """
            <?php
            /**
             * Title: A
             * Slug: twentytwentyfive/a
             * Categories: text
             */

            ?>
            <!-- wp:paragraph -->
            <p><?php esc_html_e( 'Plain text', 'twentytwentyfive' ); ?></p>
            <!-- /wp:paragraph -->
            """;

    /** A made-up pattern file of the default theme with the two shapes of the theme's URL. */
    static final String THEME_B = """
            <?php
            /**
             * Title: B
             * Slug: twentytwentyfive/b
             */

            ?>
            <!-- wp:image -->
            <figure class="wp-block-image"><img src="<?php echo esc_url( get_template_directory_uri() ); ?>\
            /assets/a.png" alt=""/></figure>
            <!-- /wp:image -->
            <!-- wp:image {"id":1} -->
            <figure class="wp-block-image"><img src="<?php echo esc_url( get_template_directory_uri() \
            . '/assets/b.png' ); ?>" alt=""/></figure>
            <!-- /wp:image -->
            """;

    /**
     * A made-up {@code functions.php} of the default theme in the shape the conversion reads: guarded functions, each
     * hooked, registering a post format support, an editor style sheet, the theme's style sheet with the file to
     * inline, a block style, two pattern categories and the format binding source, whose callback is a guarded
     * function without a hook.
     */
    static final String THEME_FUNCTIONS = """
            <?php
            /**
             * Made-up functions of a test theme.
             */

            if ( ! function_exists( 'madeup_formats' ) ) :
            	/**
            	 * Adds the post formats.
            	 */
            	function madeup_formats() {
            		add_theme_support( 'post-formats', array( 'aside', 'video' ) );
            	}
            endif;
            add_action( 'after_setup_theme', 'madeup_formats' );

            if ( ! function_exists( 'madeup_editor_style' ) ) :
            	function madeup_editor_style() {
            		add_editor_style( 'assets/css/editor.css' );
            	}
            endif;
            add_action( 'after_setup_theme', 'madeup_editor_style' );

            if ( ! function_exists( 'madeup_styles' ) ) :
            	function madeup_styles() {
            		$suffix = SCRIPT_DEBUG ? '' : '.min';
            		$src    = 'style' . $suffix . '.css';

            		wp_enqueue_style(
            			'madeup-style',
            			get_parent_theme_file_uri( $src ),
            			array(),
            			wp_get_theme()->get( 'Version' )
            		);
            		wp_style_add_data(
            			'madeup-style',
            			'path',
            			get_parent_theme_file_path( $src )
            		);
            	}
            endif;
            add_action( 'wp_enqueue_scripts', 'madeup_styles' );

            if ( ! function_exists( 'madeup_block_styles' ) ) :
            	function madeup_block_styles() {
            		register_block_style(
            			'core/list',
            			array(
            				'name'         => 'dashes',
            				'label'        => __( 'Dashes', 'madeup' ),
            				'inline_style' => 'ul.is-style-dashes { list-style-type: "-"; }',
            			)
            		);
            	}
            endif;
            add_action( 'init', 'madeup_block_styles' );

            if ( ! function_exists( 'madeup_categories' ) ) :
            	function madeup_categories() {
            		register_block_pattern_category(
            			'madeup_page',
            			array(
            				'label'       => __( 'Made-up pages', 'madeup' ),
            				'description' => __( 'Pages for a test.', 'madeup' ),
            			)
            		);
            		register_block_pattern_category(
            			'madeup_other',
            			array(
            				'label'       => __( 'Others', 'madeup' ),
            				'description' => __( 'Other things.', 'madeup' ),
            			)
            		);
            	}
            endif;
            add_action( 'init', 'madeup_categories' );

            if ( ! function_exists( 'madeup_bindings' ) ) :
            	function madeup_bindings() {
            		register_block_bindings_source(
            			'twentytwentyfive/format',
            			array(
            				'label'              => _x( 'Format', 'Label for a test', 'madeup' ),
            				'get_value_callback' => 'madeup_format_value',
            			)
            		);
            	}
            endif;
            add_action( 'init', 'madeup_bindings' );

            if ( ! function_exists( 'madeup_format_value' ) ) :
            	function madeup_format_value() {
            		$slug = get_post_format();
            		if ( $slug && 'standard' !== $slug ) {
            			return get_post_format_string( $slug ) . '}';
            		}
            	}
            endif;
            """;

    private CraftedArchive() {}

    /**
     * The entries of an archive holding a made-up default theme (no WordPress text): the root files the conversion
     * copies, reads or skips, files in each copied folder, two pattern files and folder entries, beside a file of
     * another theme and one of wp-includes, which the conversion never reads.
     */
    static Map<String, String> themeEntries() {
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("wordpress/", "");
        entries.put("wordpress/wp-includes/version.php", "<?php\n");
        entries.put("wordpress/wp-content/themes/other/functions.php", "<?php\n");
        entries.put(THEME, "");
        entries.put(THEME + "style.css", "/*\nTheme Name: Made up\n*/\n");
        entries.put(THEME + "style.min.css", "a{}");
        entries.put(THEME + "theme.json", "{\"version\":3}\n");
        entries.put(THEME + "screenshot.png", "not really a png");
        entries.put(THEME + "readme.txt", "notices");
        entries.put(THEME + "contributing.txt", "how to");
        entries.put(THEME + "package.json", "{}");
        entries.put(THEME + "package-lock.json", "{}");
        entries.put(THEME + "functions.php", THEME_FUNCTIONS);
        entries.put(THEME + "templates/", "");
        entries.put(THEME + "templates/index.html", "<!-- wp:paragraph --><p>i</p><!-- /wp:paragraph -->\n");
        entries.put(THEME + "parts/header.html", "<!-- wp:paragraph --><p>h</p><!-- /wp:paragraph -->\n");
        entries.put(THEME + "styles/a.json", "{}\n");
        entries.put(THEME + "styles/blocks/b.json", "{\"x\":1}\n");
        entries.put(THEME + "assets/", "");
        entries.put(THEME + "assets/fonts/", "");
        entries.put(THEME + "assets/fonts/f/f.woff2", "font");
        entries.put(THEME + "assets/a.png", "image");
        entries.put(THEME + "assets/css/editor.css", "p{}");
        entries.put(THEME + "patterns/", "");
        entries.put(THEME + "patterns/a.php", THEME_A);
        entries.put(THEME + "patterns/b.php", THEME_B);
        return entries;
    }

    /** The entries of a valid crafted archive, by name. */
    static Map<String, String> entries() {
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("wordpress/", "");
        entries.put("wordpress/wp-settings.php", "<?php\n");
        entries.put("wordpress/wp-includes/blocks/alpha/block.json", "{\"name\":\"core/alpha\"}\n");
        entries.put("wordpress/wp-includes/blocks/alpha/style.min.css", ".a{}");
        entries.put("wordpress/wp-includes/blocks/alpha/editor.css", ".a{}");
        // the two widget blocks register first; omega is rendered on the server (it has omega.php), alpha is not
        entries.put("wordpress/wp-includes/blocks/widget-group/block.json", "{\"name\":\"core/widget-group\"}\n");
        entries.put("wordpress/wp-includes/blocks/widget-group.php", "<?php\n");
        entries.put("wordpress/wp-includes/blocks/legacy-widget/block.json", "{\"name\":\"core/legacy-widget\"}\n");
        entries.put("wordpress/wp-includes/blocks/legacy-widget.php", "<?php\n");
        entries.put("wordpress/wp-includes/blocks/omega/block.json", "{\"name\":\"core/omega\"}\n");
        entries.put("wordpress/wp-includes/blocks/omega.php", "<?php\n");
        entries.put("wordpress/wp-includes/images/icon-library/alpha.svg", "<svg/>");
        entries.put("wordpress/wp-includes/theme.json", CORE_THEME_JSON);
        entries.put("wordpress/wp-includes/theme-i18n.json", CORE_THEME_I18N);
        entries.put("wordpress/wp-includes/assets/icon-library-manifest.php", MANIFEST);
        entries.put("wordpress/wp-includes/blocks/social-link.php", SOCIAL);
        entries.put("wordpress/wp-includes/media.php", MEDIA);
        entries.put("wordpress/wp-includes/block-patterns.php", PATTERNS);
        entries.put("wordpress/wp-includes/block-patterns/alpha-posts.php", ALPHA);
        entries.put("wordpress/wp-includes/block-patterns/beta.php", BETA);
        entries.put("wordpress/wp-includes/block-patterns/unlisted.php", UNLISTED);
        for (String css : new String[] {
            "css/dist/block-library/common.min.css",
            "css/dist/block-library/theme.min.css",
            "css/dist/block-editor/style.min.css",
            "css/dist/block-editor/content.min.css",
            "css/dist/block-directory/style.min.css",
            "css/wp-block-template-skip-link.min.css"
        }) {
            entries.put("wordpress/wp-includes/" + css, "x{}");
        }
        return entries;
    }

    /** Writes {@code entries} (name to UTF-8 text) as a zip archive at {@code zip}. */
    static Path write(Path zip, Map<String, String> entries) throws IOException {
        try (OutputStream file = Files.newOutputStream(zip);
                ZipOutputStream out = new ZipOutputStream(file)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return zip;
    }
}
