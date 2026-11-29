<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Reader D's run.php as a recorder (harness rule, not WordPress behaviour): runs one probe case of the reader's
 * cases.php in a fresh WordPress process and prints one JSON object, the line of
 * src/test/resources/supports-cases/bt.jsonl that the parity test replays through supports_render / supports_call.
 * The cases file is the reader's local scratch harness (.superpowers/sdd/.../scratch/readerD/cases.php), which is not in the
 * tree: the committed result is bt.jsonl, and this recorder only runs where that harness exists.
 *   php reader-d-json.php <wordpress-dir> <cases.php> <index> [theme]
 * Exit status 3 when the index is past the last case; 4 (printing the theme name) when the case wants another theme,
 * as run.php does, so a shell loop reruns it with that theme. The recording itself (html, result, css, inline styles,
 * duotone collections, the "after" probe, notes) comes from the reader's own closures. The replay descriptors
 * ("setup", "after", "replay") are this file's tables keyed by the case title: the data the closures used, so the
 * driver can do the same without PHP code in the recording; a call the driver cannot express (a closure that reaches
 * into statics or loops) has no "replay" and stays a recorded value for the Java side to match.
 */
if ($argc < 4) {
    fwrite(STDERR, "usage: php reader-d-json.php <wordpress-dir> <cases.php> <index> [theme]\n");
    exit(2);
}
$GLOBALS['QW_ABSPATH'] = $argv[1];
define('QW_THEME', $argv[4] ?? 'twentytwentyfive');
$GLOBALS['QW_THEME_ROOTS'] = array(rtrim($argv[1], '/') . '/wp-content/themes');
$GLOBALS['QW_FIXTURES'] = array();
require __DIR__ . '/boot-pre.php';
require __DIR__ . '/boot.php';
require __DIR__ . '/supports-blocks.php';
qw_supports_activate();
require $argv[2];

/** The setup data of the cases that have a setup closure, by title. */
function qw_rd_setup(string $title): ?array
{
    $themeDuotone = array('version' => 3, 'styles' => array('blocks' => array('core/image' => array('filter' => array('duotone' => 'var:preset|duotone|magenta-yellow')))));
    $table = array(
        'Extra attributes merge: extra classes come first, extra style after support style, extra id and aria-label win, other extras appended in given order'
            => array('extra' => array('data-x' => '1', 'class' => 'extra user', 'style' => 'color:blue;', 'id' => 'extra-id', 'aria-label' => 'Extra label', 'role' => 'region')),
        'Extra id of empty string falls back to the anchor id' => array('extra' => array('id' => '')),
        'Extra style is joined with ";" after trimming and stripping trailing semicolons, then the whole string goes through safecss_filter_attr'
            => array('extra' => array('style' => '  color:blue;;  behavior:url(x.htc); width: expression(1);')),
        'Extra style only (no support style)' => array('extra' => array('style' => 'margin-top:0;')),
        'Extra class with runs of whitespace and duplicates of support classes: split on whitespace, de-duplicated (first wins)'
            => array('extra' => array('class' => "  alignwide\t\nwp-block-qw-dyn  is-x ")),
        'Extra values of non-string types: integers are cast, booleans, null and arrays are dropped'
            => array('extra' => array('class' => 0, 'data-n' => 5, 'data-f' => 1.5, 'data-t' => true, 'data-null' => null, 'data-arr' => array('a'), 'id' => false, 'tabindex' => '0')),
        'Values are escaped with esc_attr; attribute names are not escaped or validated'
            => array('extra' => array('data-q' => 'it\'s & "quoted"', 'data-x" onload="alert(1)' => 'v')),
        'Extra style that safecss rejects entirely: the merged style is "" but the attribute is still printed as style=""'
            => array('extra' => array('style' => 'behavior:url(x)')),
        'block_default_classname filter can change or empty the generated class' => array('defaultClassnameFilter' => true),
        'Duotone from theme.json styles.blocks.core/image.filter.duotone (no attribute)' => array('themeJson' => $themeDuotone),
        'Attribute "unset" overrides a theme.json block duotone' => array('themeJson' => $themeDuotone),
        'Variation registered via theme.json block variation with elements and inner blocks' => array(
            'themeJson' => array('version' => 3, 'styles' => array('blocks' => array('core/group' => array('variations' => array('qwv' => array(
                'color' => array('background' => '#000000', 'text' => '#ffffff'),
                'elements' => array('link' => array('color' => array('text' => '#ffff00'))),
                'blocks' => array('core/paragraph' => array('typography' => array('fontSize' => '20px'))),
            )))))),
            'blockStyles' => array('core/group' => array(array('name' => 'qwv', 'label' => 'QWV'))),
        ),
        'Custom theme viewport breakpoints (settings.viewport mobile 600px, tablet 64em): units kept in the media queries'
            => array('themeJson' => array('version' => 3, 'settings' => array('viewport' => array('mobile' => '600px', 'tablet' => '64em')))),
    );
    return $table[$title] ?? null;
}

/** The named "after" probe of the cases that have an after closure, by title. */
function qw_rd_after(string $title): ?string
{
    $table = array(
        'core/group with settings.color.palette: wp-settings-{md5} class and scoped preset CSS printed in wp_head (block theme)' => 'head_styles',
        'Settings with spacing sizes and font sizes' => 'head_styles',
        'Settings on a block without __experimentalSettings: nothing' => 'head_styles',
        'Settings plus an element link colour: render_block_data changes className before render_block hashes, so the wrapper class differs from the CSS scope' => 'head_styles',
        'Settings palette with a CSS-breaking colour value is NOT removed by remove_insecure_properties: it is printed and injects a rule' => 'head_styles',
        'Settings group nested in a group that has a layout attribute: parentLayout is added by render_block_data, so the wrapper class and the CSS scope differ' => 'head_styles',
        'Block theme page: where render-time CSS and SVG are printed (wp_head / wp_footer)' => 'page_styles',
        'Classic theme (no theme.json) page: same blocks' => 'page_styles',
        'Classic theme: block-level presets CSS is printed in wp_footer' => 'presets_placement',
    );
    return $table[$title] ?? null;
}

/** The supports_call form of the call cases the driver can express, by title. */
function qw_rd_replay(string $title): ?array
{
    foreach (array('core/group', 'core-embed/youtube', 'my-plugin/foo-bar', 'core/navigation-link', 'acme/core-thing', 'plain') as $n) {
        if ("wp_get_block_default_classname('$n')" === $title) {
            return array('fn' => 'wp_get_block_default_classname', 'args' => array($n));
        }
    }
    $table = array(
        'get_block_wrapper_attributes outside any block render, no extras' => array('fn' => 'get_block_wrapper_attributes', 'args' => array()),
        'get_block_wrapper_attributes outside any block render, with extras' => array('fn' => 'get_block_wrapper_attributes', 'args' => array(array('class' => 'x', 'style' => 'color:red'))),
        'migrate_experimental_duotone_support_flag: color.__experimentalDuotone selector string becomes filter.duotone=true'
            => array('fn' => 'WP_Duotone::migrate_experimental_duotone_support_flag', 'args' => array(array('supports' => array()), array('supports' => array('color' => array('__experimentalDuotone' => '> img'))))),
        'wp_get_block_style_variation_name_from_class on a mixed string'
            => array('fn' => 'wp_get_block_style_variation_name_from_class', 'args' => array('a is-style-x is-style-default is-style-y-z is-style-defaults b-is-style-q')),
        '_wp_get_presets_class_name hashes PHP serialize() of the parsed block'
            => array('fn' => '_wp_get_presets_class_name', 'args' => array(array('blockName' => 'core/group', 'attrs' => array('settings' => array('a' => 1)), 'innerBlocks' => array(), 'innerHTML' => '', 'innerContent' => array()))),
        'Content-save stripping is active only for users without edit_css (anonymous user here)'
            => array('fn' => 'has_filter', 'args' => array('content_save_pre', 'wp_strip_custom_css_from_blocks')),
        'wp_normalize_state_preset_vars'
            => array('fn' => 'wp_normalize_state_preset_vars', 'args' => array(array('a' => 'var:preset|color|base', 'b' => array('c' => 'var:preset|spacing|20'), 'd' => 'var:custom|x'))),
        'autoRegister filter direct call: attributes not an array → args untouched'
            => array('fn' => 'wp_mark_auto_generate_control_attributes', 'args' => array(array('supports' => array('autoRegister' => true), 'attributes' => 'x'))),
        'Custom CSS class = "wp-custom-css-" + first 8 hex of md5(wp_json_encode(parsed block)) — recomputed from parse_blocks for G118 input'
            => array('fn' => 'wp_unique_id_from_values', 'args' => array(array('$parse_block' => '<!-- wp:paragraph {"style":{"css":"color: red; padding: 4px;"}} --><p>a</p><!-- /wp:paragraph -->'), 'wp-custom-css-')),
    );
    return $table[$title] ?? null;
}

$cases = qw_cases();
$i = (int) $argv[3];
if (!isset($cases[$i])) {
    exit(3);
}
$c = $cases[$i];
if (($c['theme'] ?? 'twentytwentyfive') !== get_stylesheet()) {
    echo $c['theme'] ?? 'twentytwentyfive';
    exit(4);
}
$GLOBALS['qw_notes'] = array();
add_action('doing_it_wrong_run', function ($f, $m) {
    $GLOBALS['qw_notes'][] = "_doing_it_wrong($f): $m";
}, 10, 2);
set_error_handler(function ($no, $str) {
    if ($no & (E_DEPRECATED | E_USER_DEPRECATED)) {
        return true;
    }
    $GLOBALS['qw_notes'][] = "PHP warning: $str";
    return true;
});
$rec = array(
    'g' => $i + 1,
    'theme' => get_stylesheet(),
    'title' => $c['title'],
    'markup' => $c['markup'] ?? null,
    'call' => $c['desc_call'] ?? null,
    'setup' => isset($c['setup']) ? qw_rd_setup($c['title']) : null,
    'after' => isset($c['after']) ? qw_rd_after($c['title']) : null,
    'replay' => isset($c['call']) ? qw_rd_replay($c['title']) : null,
);
if (isset($c['setup']) && null === $rec['setup']) {
    fwrite(STDERR, "no setup data for case $i: {$c['title']}\n");
    exit(5);
}
if (isset($c['after']) && null === $rec['after']) {
    fwrite(STDERR, "no after probe for case $i: {$c['title']}\n");
    exit(5);
}
if (isset($c['setup'])) {
    ($c['setup'])();
}
if (isset($c['markup'])) {
    $rec['html'] = do_blocks($c['markup']);
}
if (isset($c['call'])) {
    $rec['result'] = ($c['call'])();
}
$rec['css'] = (string) wp_style_engine_get_stylesheet_from_context('block-supports', array('prettify' => false));
$inline = array();
foreach (array('block-style-variation-styles', 'wp-block-custom-css') as $h) {
    $after = wp_styles()->get_data($h, 'after');
    if ($after) {
        $inline[$h] = implode("\n", $after);
    }
}
$rec['inline'] = (object) $inline;
$rc = new ReflectionClass('WP_Duotone');
$bcd = $rc->getProperty('block_css_declarations')->getValue();
$svg = $rc->getProperty('used_svg_filter_data')->getValue();
$gp = $rc->getProperty('used_global_styles_presets')->getValue();
$duotone = array();
if ($bcd) {
    $duotone['css'] = wp_style_engine_get_stylesheet_from_css_rules($bcd, array('prettify' => false));
}
if ($gp) {
    $duotone['presets'] = $rc->getMethod('get_global_styles_presets')->invoke(null, $gp);
}
if ($svg) {
    $duotone['svg'] = $rc->getMethod('get_svg_definitions')->invoke(null, $svg);
}
$rec['duotone'] = (object) $duotone;
$rec['after_out'] = isset($c['after']) ? ($c['after'])() : null;
$rec['notes'] = $GLOBALS['qw_notes'];
echo json_encode($rec, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION | JSON_INVALID_UTF8_SUBSTITUTE), "\n";
