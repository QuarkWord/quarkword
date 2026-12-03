<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * The probe block types of the two block-supports recordings (harness rule, not WordPress behaviour): the
 * bs-<theme>.jsonl plugin qw-test-blocks.php (dynamic blocks whose render callback echoes get_block_wrapper_attributes(), one per supports
 * shape, plus acme/box and the "tight" style of core/group) and the bt.jsonl plugin probe-blocks.php (the qw/dyn* wrapper
 * probes, the static background, custom-CSS, visibility, settings and elements probes, qw/duo with a duotone selector,
 * and the auto-register pair). The recordings registered them on init (priorities 5 and 10, before
 * WP_Block_Supports::init at 22). The parity driver boots once for every request group, and registering these types
 * changes wp_get_global_styles() (a null blockGap placeholder for qw/layout-default-gap), which the settings cases
 * must not see; so qw_supports_activate() registers them on demand inside the forked child of a group that uses
 * them, then runs WP_Block_Supports::init() again (it only adds the missing support attributes) and clears the
 * theme.json caches, which gives the same types, attributes and global styles as the recordings' boots did.
 */

/** The bt.jsonl wrapper callback: get_block_wrapper_attributes with the case's extra attributes. */
function qw_probe_wrapper($attributes, $content)
{
    $extra = $GLOBALS['qw_extra'] ?? array();
    return '<div ' . get_block_wrapper_attributes($extra) . '>' . $content . '</div>';
}

/** The bs-<theme>.jsonl types (qw-test-blocks.php, init priority 5). */
function qw_supports_register_reader_c_blocks(): void
{
    $all = array(
        'color' => array('gradients' => true, 'link' => true),
        'spacing' => array('padding' => true, 'margin' => true, 'blockGap' => true),
        'typography' => array(
            'fontSize' => true, 'lineHeight' => true, 'textAlign' => true, 'textColumns' => true, 'textIndent' => true,
            '__experimentalFontFamily' => true, '__experimentalFontStyle' => true, '__experimentalFontWeight' => true,
            '__experimentalLetterSpacing' => true, '__experimentalTextDecoration' => true, '__experimentalTextTransform' => true,
            '__experimentalWritingMode' => true,
        ),
        '__experimentalBorder' => array('color' => true, 'radius' => true, 'style' => true, 'width' => true),
        'dimensions' => array('minHeight' => true, 'minWidth' => true, 'height' => true, 'width' => true, 'aspectRatio' => true),
        'position' => array('sticky' => true),
    );
    $cb = function ($a, $c) {
        return '<div ' . get_block_wrapper_attributes() . '>' . $c . '</div>';
    };
    $cbx = function ($a, $c) {
        return '<div ' . get_block_wrapper_attributes(array('class' => 'extra  qw-x', 'style' => ' color: blue; ', 'id' => 'given', 'data-x' => 5, 'data-b' => true)) . '>' . $c . '</div>';
    };
    $reg = function ($name, $supports, $cb) {
        register_block_type($name, array('api_version' => 3, 'supports' => $supports, 'render_callback' => $cb));
    };
    $reg('qw/all', $all, $cb);
    $reg('qw/extra', $all, $cbx);
    $reg('qw/color-true', array('color' => true), $cb);
    $reg('qw/color-textonly', array('color' => array('background' => false)), $cb);
    $reg('qw/skip-color-all', array('color' => array('gradients' => true, '__experimentalSkipSerialization' => true)), $cb);
    $reg('qw/skip-color-text', array('color' => array('gradients' => true, '__experimentalSkipSerialization' => array('text'))), $cb);
    $reg('qw/skip-color-plain', array('color' => array('gradients' => true, 'skipSerialization' => true)), $cb);
    $reg('qw/skip-spacing', array('spacing' => array('padding' => true, 'margin' => true, '__experimentalSkipSerialization' => array('padding'))), $cb);
    $reg('qw/skip-spacing-all', array('spacing' => array('padding' => true, 'margin' => true, '__experimentalSkipSerialization' => true)), $cb);
    $reg('qw/skip-typo', array('typography' => array('fontSize' => true, 'lineHeight' => true, 'textAlign' => true, '__experimentalSkipSerialization' => array('fontSize', 'textAlign'))), $cb);
    $reg('qw/skip-typo-all', array('typography' => array('fontSize' => true, 'lineHeight' => true, '__experimentalSkipSerialization' => true)), $cb);
    $reg('qw/skip-border', array('__experimentalBorder' => array('color' => true, 'radius' => true, 'width' => true, 'style' => true, '__experimentalSkipSerialization' => array('radius', 'color'))), $cb);
    $reg('qw/skip-border-all', array('__experimentalBorder' => array('color' => true, 'radius' => true, 'width' => true, 'style' => true, '__experimentalSkipSerialization' => true)), $cb);
    $reg('qw/skip-border-key', array('__experimentalBorder' => array('color' => true, 'radius' => true), 'border' => array('__experimentalSkipSerialization' => true)), $cb);
    $reg('qw/border-true', array('__experimentalBorder' => true), $cb);
    $reg('qw/border-plain', array('border' => array('color' => true, 'radius' => true)), $cb);
    $reg('qw/skip-dims', array('dimensions' => array('minHeight' => true, 'width' => true, 'aspectRatio' => true, '__experimentalSkipSerialization' => array('minHeight', 'aspectRatio'))), $cb);
    $reg('qw/layout', array('layout' => true, 'spacing' => array('blockGap' => true)), $cb);
    $reg('qw/layout-skipgap', array('layout' => true, 'spacing' => array('blockGap' => true, '__experimentalSkipSerialization' => array('blockGap'))), $cb);
    $reg('qw/layout-skipgap-plain', array('layout' => true, 'spacing' => array('blockGap' => true, 'skipSerialization' => array('blockGap'))), $cb);
    $reg('qw/layout-exp', array('__experimentalLayout' => array('default' => array('type' => 'flex'))), $cb);
    $reg('qw/layout-default-gap', array('layout' => array('default' => array('type' => 'grid')), 'spacing' => array('blockGap' => array('__experimentalDefault' => '3rem'))), $cb);
    $reg('acme/box', array('layout' => true), $cb);
    $reg('qw/nothing', array(), $cb);
    $reg('qw/margin-tb', array('spacing' => array('margin' => array('top', 'bottom'), 'padding' => false)), $cb);
    register_block_style('core/group', array('name' => 'tight', 'label' => 'Tight'));
}

/** The bt.jsonl types (probe-blocks.php, init priority 10). */
function qw_supports_register_reader_d_blocks(): void
{
    $defs = array(
        'qw/dyn' => array('align' => true, 'anchor' => true, 'ariaLabel' => true, 'shadow' => true, 'color' => array('text' => true, 'background' => true), 'spacing' => array('padding' => true)),
        'qw/dyn-plain' => array(),
        'qw/dyn-noclass' => array('className' => false, 'customClassName' => false),
        'qw/dyn-skip' => array('shadow' => array('__experimentalSkipSerialization' => true), 'ariaLabel' => array('__experimentalSkipSerialization' => true)),
        'qw/dyn-alignw' => array('align' => array('wide')),
        'qw/dyn-ownalign' => array('align' => true),
        'qw/bg' => array('background' => array('backgroundImage' => true, 'gradient' => true)),
        'qw/bg-img' => array('background' => array('backgroundImage' => true)),
        'qw/bg-skipgrad' => array('background' => array('backgroundImage' => true, 'gradient' => true, '__experimentalSkipSerialization' => array('gradient'))),
        'qw/bg-skipall' => array('background' => array('backgroundImage' => true, 'gradient' => true, '__experimentalSkipSerialization' => true)),
        'qw/nocss' => array('customCSS' => false),
        'qw/novis' => array('visibility' => false),
        'qw/settings' => array('__experimentalSettings' => true),
        'qw/elskip' => array('color' => array('link' => true, 'heading' => true, '__experimentalSkipSerialization' => array('link'))),
        'qw/duo' => array('filter' => array('duotone' => true)),
    );
    $static = array('qw/bg', 'qw/bg-img', 'qw/bg-skipgrad', 'qw/bg-skipall', 'qw/nocss', 'qw/novis', 'qw/settings', 'qw/elskip');
    foreach ($defs as $name => $supports) {
        $args = array('supports' => $supports, 'render_callback' => 'qw_probe_wrapper', 'api_version' => 3);
        if ('qw/dyn-ownalign' === $name) {
            $args['attributes'] = array('align' => array('type' => 'string'));
        }
        if ('qw/duo' === $name) {
            $args['selectors'] = array('filter' => array('duotone' => '.wp-block-qw-duo img, .wp-block-qw-duo .placeholder'));
        }
        if (in_array($name, $static, true)) {
            unset($args['render_callback']);
        }
        register_block_type($name, $args);
    }
    register_block_type('qw/auto', array(
        'supports' => array('autoRegister' => true),
        'attributes' => array(
            'title' => array('type' => 'string'), 'count' => array('type' => 'integer'), 'ratio' => array('type' => 'number'),
            'on' => array('type' => 'boolean'), 'items' => array('type' => 'array'), 'obj' => array('type' => 'object'),
            'html' => array('type' => 'string', 'source' => 'html', 'selector' => 'p'), 'priv' => array('type' => 'string', 'role' => 'local'),
            'multi' => array('type' => array('string', 'number')),
        ),
        'render_callback' => 'qw_probe_wrapper',
    ));
    register_block_type('qw/noauto', array('attributes' => array('title' => array('type' => 'string'))));
}

/** The names the two functions above register, for the Java side's SupportTestBlocks and for unregistering. */
function qw_supports_block_names(): array
{
    return array(
        'qw/all', 'qw/extra', 'qw/color-true', 'qw/color-textonly', 'qw/skip-color-all', 'qw/skip-color-text',
        'qw/skip-color-plain', 'qw/skip-spacing', 'qw/skip-spacing-all', 'qw/skip-typo', 'qw/skip-typo-all', 'qw/skip-border',
        'qw/skip-border-all', 'qw/skip-border-key', 'qw/border-true', 'qw/border-plain', 'qw/skip-dims', 'qw/layout',
        'qw/layout-skipgap', 'qw/layout-skipgap-plain', 'qw/layout-exp', 'qw/layout-default-gap', 'acme/box', 'qw/nothing',
        'qw/margin-tb', 'qw/dyn', 'qw/dyn-plain', 'qw/dyn-noclass', 'qw/dyn-skip', 'qw/dyn-alignw', 'qw/dyn-ownalign', 'qw/bg',
        'qw/bg-img', 'qw/bg-skipgrad', 'qw/bg-skipall', 'qw/nocss', 'qw/novis', 'qw/settings', 'qw/elskip', 'qw/duo', 'qw/auto',
        'qw/noauto',
    );
}

/**
 * Registers the probe types once in this process, as the recordings' init callbacks did, then re-runs the support
 * attribute registration for them and drops the theme.json caches so the global styles see the new types.
 */
function qw_supports_activate(): void
{
    static $done = false;
    if ($done) {
        return;
    }
    $done = true;
    if (!did_action('init')) {
        add_action('init', 'qw_supports_register_reader_c_blocks', 5);
        add_action('init', 'qw_supports_register_reader_d_blocks', 10);
        return;
    }
    qw_supports_register_reader_c_blocks();
    qw_supports_register_reader_d_blocks();
    WP_Block_Supports::init();
    WP_Theme_JSON_Resolver::clean_cached_data();
    wp_clean_theme_json_cache();
}
