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
 * one icon, an icon manifest, a social services function, a playlist templates function and the shared stylesheets.
 */
final class CraftedArchive {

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

    /** What the crafted media file's templates print. */
    static final String PLAYLIST = "<script type=\"text/html\" id=\"tmpl-x\">\n\t[{{ x }}]\ttail\n</script>\n\t";

    private CraftedArchive() {}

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
        entries.put("wordpress/wp-includes/assets/icon-library-manifest.php", MANIFEST);
        entries.put("wordpress/wp-includes/blocks/social-link.php", SOCIAL);
        entries.put("wordpress/wp-includes/media.php", MEDIA);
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
