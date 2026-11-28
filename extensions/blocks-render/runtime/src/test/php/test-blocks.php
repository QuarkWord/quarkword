<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * The test block types of the render-pipeline reader's harness (harness rule, not WordPress behaviour), registered
 * on top of the core block types the boot registered: a dynamic block that wraps its content and prints its
 * attributes, a context provider and a consumer, a block that skips its inner blocks, and a static one.
 */

/** JSON as the harness prints it: unescaped slashes and unicode, zero fractions kept. */
function j($v)
{
    return json_encode($v, JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION);
}

register_block_type('test/dyn', array(
    'attributes' => array('label' => array('type' => 'string', 'default' => 'L')),
    'render_callback' => static function ($attrs, $content, $block) {
        return '<div class="dyn" data-attrs="' . esc_attr(j($attrs)) . '">' . $content . '</div>';
    },
));
register_block_type('test/provider', array(
    'attributes' => array('x' => array('type' => 'string', 'default' => 'dx'), 'n' => array('type' => 'integer')),
    'provides_context' => array('test/x' => 'x', 'test/n' => 'n'),
    'render_callback' => static function ($attrs, $content, $block) {
        return '<section ctx="' . esc_attr(j($block->context)) . '">' . $content . '</section>';
    },
));
register_block_type('test/consumer', array(
    'uses_context' => array('test/x', 'test/n', 'postId', 'postType'),
    'render_callback' => static function ($attrs, $content, $block) {
        return '<i ctx="' . esc_attr(j($block->context)) . '">' . $content . '</i>';
    },
));
register_block_type('test/skip', array(
    'skip_inner_blocks' => true,
    'render_callback' => static function ($attrs, $content, $block) {
        return '<s>content=' . j($content) . ' inner=' . count($block->inner_blocks) . '</s>';
    },
));
register_block_type('test/static', array('attributes' => array('a' => array('type' => 'string', 'default' => 'A'))));
