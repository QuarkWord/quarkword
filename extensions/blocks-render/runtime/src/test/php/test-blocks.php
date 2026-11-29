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

// The attribute, context, asset and callback-shape types of the reader's g-attrs.php, g-misc.php and g-pipeline.php.
register_block_type('test/attrs', array(
    'attributes' => array(
        's' => array('type' => 'string', 'default' => 'S'),
        's_nodef' => array('type' => 'string'),
        'b' => array('type' => 'boolean', 'default' => false),
        'i' => array('type' => 'integer', 'default' => 3),
        'n' => array('type' => 'number', 'default' => 1.5),
        'e' => array('type' => 'string', 'enum' => array('a', 'b'), 'default' => 'a'),
        'e_nodef' => array('enum' => array('x', 1, true)),
        'o' => array('type' => 'object', 'default' => array('k' => 'v')),
        'arr' => array('type' => 'array', 'default' => array()),
        'nul' => array('type' => 'null'),
        'multi' => array('type' => array('string', 'null')),
        'nulldef' => array('type' => 'string', 'default' => null),
        'rt' => array('type' => 'rich-text', 'source' => 'rich-text', 'selector' => 'p'),
        'src' => array('type' => 'string', 'source' => 'attribute', 'selector' => 'a', 'attribute' => 'href', 'default' => 'D'),
        'notype' => array('default' => 'NT'),
        'objstrict' => array('type' => 'object', 'properties' => array('a' => array('type' => 'integer')), 'additionalProperties' => false),
        'strlen' => array('type' => 'string', 'minLength' => 2, 'default' => 'xx'),
    ),
    'render_callback' => static function ($a) {
        return j($a);
    },
));
register_block_type('test/provider2', array(
    'attributes' => array('x' => array('type' => 'string', 'default' => 'dx')),
    'provides_context' => array('test/x' => 'x'),
    'render_callback' => static function ($a, $c) {
        return '<p2 x="' . $a['x'] . '">' . $c . '</p2>';
    },
));
wp_register_style('qw-a', false);
register_block_type('test/enq', array(
    'style_handles' => array('qw-a'),
    'attributes' => array('out' => array('type' => 'string')),
    'render_callback' => static function ($a) {
        return $a['out'] ?? '';
    },
));
register_block_type('test/int', array('render_callback' => static function () {
    return 42;
}));
register_block_type('test/null', array('render_callback' => static function () {
    return null;
}));
register_block_type('test/false', array('render_callback' => static function () {
    return false;
}));
register_block_type('test/postswap', array('render_callback' => static function ($a, $c, $blk) {
    global $post;
    $was = WP_Block_Supports::$block_to_render['blockName'];
    $post = null;
    return '<u>btr=' . $was . '</u>';
}));

/*
 * The reader's test filters (g-pipeline.php, g-context.php, g-attrs.php), each added by qw_add_test_filters() for
 * the names a case lists and removed again by qw_remove_test_filters(). The pipeline mirrors them in Java.
 */
$GLOBALS['QW_TEST_FILTERS'] = array(
    // pre_render_block returns [PRE] for a paragraph whose saved HTML mentions "skip"
    'pre' => array('pre_render_block', static function ($pre, $pb) {
        return ('core/paragraph' === $pb['blockName'] && str_contains($pb['innerHTML'], 'skip')) ? '[PRE]' : $pre;
    }, 10, 2),
    // pre_render_block returns "" for every paragraph
    'pre-empty' => array('pre_render_block', static function ($pre, $pb) {
        return 'core/paragraph' === $pb['blockName'] ? '' : $pre;
    }, 10, 2),
    // render_block_data sets label=FROM-FILTER on test/dyn
    'data' => array('render_block_data', static function ($pb) {
        if ('test/dyn' === $pb['blockName']) {
            $pb['attrs']['label'] = 'FROM-FILTER';
        }
        return $pb;
    }, 10, 1),
    // render_block_data replaces a paragraph's inner content
    'data-inner' => array('render_block_data', static function ($pb) {
        if ('core/paragraph' === $pb['blockName']) {
            $pb['innerContent'] = array('<p>REPLACED</p>');
        }
        return $pb;
    }, 10, 1),
    // render_block_data sets x=via-data on the providers
    'data-provider' => array('render_block_data', static function ($pb) {
        if ('test/provider' === $pb['blockName'] || 'test/provider2' === $pb['blockName']) {
            $pb['attrs']['x'] = 'via-data';
        }
        return $pb;
    }, 10, 1),
    // render_block_context on an inner consumer adds extra=E and sets test/x=filtered
    'context' => array('render_block_context', static function ($ctx, $pb, $parent) {
        if ('test/consumer' === $pb['blockName'] && $parent) {
            $ctx['extra'] = 'E';
            $ctx['test/x'] = 'filtered';
        }
        return $ctx;
    }, 10, 3),
    // render_block_context at the top level sets test/x=top and other=O
    'context-top' => array('render_block_context', static function ($ctx, $pb, $parent) {
        if (!$parent) {
            $ctx['test/x'] = 'top';
            $ctx['other'] = 'O';
        }
        return $ctx;
    }, 10, 3),
    // render_block (priority 5) prefixes [rb:name:inst]
    'output' => array('render_block', static function ($c, $pb, $inst) {
        return '[rb:' . $pb['blockName'] . ':' . (is_a($inst, 'WP_Block') ? 'inst' : '-') . ']' . $c;
    }, 5, 3),
    // render_block_test/dyn (priority 5) appends [rbn]
    'output-dyn' => array('render_block_test/dyn', static function ($c, $pb) {
        return $c . '[rbn]';
    }, 5, 2),
    // render_block_test/dyn shows the raw attrs and the prepared label
    'named' => array('render_block_test/dyn', static function ($c, $pb, $inst) {
        return $c . ' | pb.attrs=' . j($pb['attrs']) . ' inst.attributes.label=' . $inst->attributes['label'];
    }, 10, 3),
);

function qw_add_test_filters(array $names): void
{
    foreach ($names as $name) {
        if (!isset($GLOBALS['QW_TEST_FILTERS'][$name])) {
            throw new InvalidArgumentException("unknown test filter $name");
        }
        list($hook, $fn, $priority, $args) = $GLOBALS['QW_TEST_FILTERS'][$name];
        add_filter($hook, $fn, $priority, $args);
    }
}

function qw_remove_test_filters(array $names): void
{
    foreach ($names as $name) {
        list($hook, $fn, $priority) = $GLOBALS['QW_TEST_FILTERS'][$name];
        remove_filter($hook, $fn, $priority);
    }
}

/*
 * Task 5: the hooked test types of the block-hooks pass (the reader's g-hooks.php test/hooked and test/single, plus
 * the shapes of php probes on this boot), registered by qw_register_hooked_types() for the names a case lists, in
 * that order, and unregistered again by qw_unregister_hooked_types(). TestBlocks.hookedTypes mirrors them in Java.
 */
$GLOBALS['QW_HOOKED_TYPES'] = array(
    'hooked' => array('test/hooked', array('block_hooks' => array('core/paragraph' => 'after', 'core/group' => 'last_child'))),
    'single' => array('test/single', array('supports' => array('multiple' => false), 'block_hooks' => array('core/paragraph' => 'before'))),
    'first' => array('test/first', array('block_hooks' => array('core/post-content' => 'first_child', 'core/block' => 'last_child', 'core/navigation' => 'first_child', 'core/group' => 'first_child'))),
    'before' => array('test/before', array('block_hooks' => array('core/paragraph' => 'before', 'core/heading' => 'after'))),
    'sep' => array('test/separator-hook', array('block_hooks' => array('core/heading' => 'before'))),
    'single2' => array('test/single2', array('supports' => array('multiple' => false), 'block_hooks' => array('core/post-content' => 'first_child', 'core/paragraph' => 'before', 'core/group' => 'last_child'))),
    'pc' => array('test/pc', array('block_hooks' => array('core/post-content' => 'before', 'core/block' => 'after'))),
    'pc2' => array('test/pc2', array('block_hooks' => array('core/post-content' => 'after'))),
    'm0' => array('test/m0', array('supports' => array('multiple' => 0), 'block_hooks' => array('core/heading' => 'before'))),
    'mnull' => array('test/mnull', array('supports' => array('multiple' => null), 'block_hooks' => array('core/heading' => 'before'))),
    'marr' => array('test/marr', array('supports' => array('multiple' => array()), 'block_hooks' => array('core/heading' => 'before'))),
    'mstr' => array('test/mstr', array('supports' => array('multiple' => 'a'), 'block_hooks' => array('core/heading' => 'before'))),
    'coreshort' => array('core/qw-hooked', array('block_hooks' => array('test/static' => 'after'))),
    'badpos' => array('test/badpos', array('block_hooks' => array('test/static' => 'inside'))),
    's3' => array('test/s3', array('supports' => array('multiple' => false), 'block_hooks' => array('core/group' => 'after', 'core/paragraph' => 'before', 'core/post-content' => 'last_child'))),
);

function qw_register_hooked_types(array $names): void
{
    foreach ($names as $name) {
        if (!isset($GLOBALS['QW_HOOKED_TYPES'][$name])) {
            throw new InvalidArgumentException("unknown hooked test type $name");
        }
        list($type, $args) = $GLOBALS['QW_HOOKED_TYPES'][$name];
        register_block_type($type, $args);
    }
}

function qw_unregister_hooked_types(array $names): void
{
    foreach ($names as $name) {
        unregister_block_type($GLOBALS['QW_HOOKED_TYPES'][$name][0]);
    }
}

/*
 * Task 7: a dynamic block whose render callback runs the_content on its content attribute, as a block that renders
 * another post's content does; TestChain mirrors it in Java.
 */
register_block_type('test/nested', array(
    'attributes' => array('content' => array('type' => 'string', 'default' => '')),
    'render_callback' => static function ($attrs) {
        return '<nested>' . apply_filters('the_content', (string) ($attrs['content'] ?? '')) . '</nested>';
    },
));
