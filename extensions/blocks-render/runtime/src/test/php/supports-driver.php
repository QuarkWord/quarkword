<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * The block-supports functions of the oracle driver (render-driver.php requires this file and hands it every fn it
 * does not know itself). They reproduce how the two block-supports recordings ran: supports-cases/bs-<theme>.jsonl
 * (one process per theme, a fresh block-supports store per case) and supports-cases/bt.jsonl (one process per case). The probe
 * block types of supports-blocks.php are registered on first use in the forked child (qw_supports_activate()).
 *
 *   supports_render  in {"markup": "...", "extra": {<get_block_wrapper_attributes extras>, optional},
 *                    "themeJson": {<theme.json data merged into the theme's>, optional},
 *                    "blockStyles": {"<block>": [{"name": ..., "label": ...}], optional},
 *                    "defaultClassnameFilter": true (the bt.jsonl recording's block_default_classname filter, optional),
 *                    "duotoneProbes": true (the duotone probe types, optional; a "qwDuotoneSettings" key
 *                    is read by the Java side only),
 *                    "after": "head_styles" | "page_styles" | "presets_placement" | "support_styles" (optional)}
 *                    → {"html": do_blocks(markup) on a fresh store, "css": the block-supports store's CSS,
 *                    "inline": {"<handle>": "<the inline CSS of block-style-variation-styles and wp-block-custom-css,
 *                    only the handles that have some>"}, "duotone": {"css": ..., "presets": ..., "svg": ...} (only the
 *                    parts WP_Duotone collected), "after": <the named probe's text, or null>, "notes": [<_doing_it_wrong
 *                    and PHP warnings>]}
 *   supports_call    in {"fn": "<function or Class::method>", "args": [...]} → {"result": <the return value, or
 *                    "FATAL <class>: <message>">, "echo": <what it printed>, "css": <the store's CSS>}; an argument
 *                    {"$block_type": "<name>"} is the registered WP_Block_Type (null when unregistered),
 *                    {"$block_type_args": {...}} a WP_Block_Type built from the arguments without registering it,
 *                    {"$parse_block": "<markup>"} the first block of parse_blocks(markup)
 *   dump_theme       in {} → the theme fixture ThemeFixture.load reads: {"about", "theme", "hasThemeJson",
 *                    "blockTheme", "stylesheet", "contentWidth", "themeSupports": {<feature>: <the raw
 *                    $_wp_theme_features value>}, "blockStyles": {"<block>": ["<style>", ...]}, "settings", "styles"}
 */

require_once __DIR__ . '/supports-blocks.php';

/** The driver's entry: the block-supports functions by name. */
function qw_supports_case(string $fn, array $in): mixed
{
    switch ($fn) {
        case 'supports_render':
            qw_supports_activate();
            return qw_supports_render($in);
        case 'supports_call':
            qw_supports_activate();
            return qw_supports_call($in);
        case 'dump_theme':
            qw_supports_activate();
            return qw_supports_dump_theme();
        default:
            throw new InvalidArgumentException("unknown fn $fn");
    }
}

/** The bt.jsonl recording's qw_add_theme_json: merges data into the theme's theme.json for the rest of the process. */
function qw_supports_theme_json(array $data): void
{
    add_filter('wp_theme_json_data_theme', function ($tj) use ($data) {
        return $tj->update_with($data);
    });
    WP_Theme_JSON_Resolver::clean_cached_data();
    wp_clean_theme_json_cache();
}

/** The bt.jsonl recording's qw_head_styles: the inner text of every bare <style> tag wp_head prints, joined with newlines. */
function qw_supports_head_styles(): string
{
    ob_start();
    do_action('wp_head');
    $h = ob_get_clean();
    preg_match_all('#<style>(.*?)</style>#s', $h, $m);
    return implode("\n", $m[1]);
}

/** The bt.jsonl recording's page printer: where the render-time CSS and SVG filters land in wp_head and wp_footer. */
function qw_supports_page_styles(): string
{
    ob_start();
    do_action('wp_head');
    $h = ob_get_clean();
    ob_start();
    do_action('wp_footer');
    $f = ob_get_clean();
    $o = array();
    foreach (array('head' => $h, 'footer' => $f) as $where => $html) {
        preg_match_all('#<style id=[\'"](core-block-supports[^\'"]*|wp-block-custom-css[^\'"]*|block-style-variation-styles[^\'"]*|global-styles-inline-css)[\'"][^>]*>(.*?)</style>#s', $html, $m, PREG_SET_ORDER);
        foreach ($m as $mm) {
            $css = $mm[2];
            if ('global-styles-inline-css' === $mm[1]) {
                preg_match_all('/:root\{--wp--preset--duotone[^}]*\}/', $css, $d);
                $css = '…' . implode('', $d[0]);
            }
            $o[] = "$where #{$mm[1]}: " . trim($css);
        }
        preg_match_all('#<svg[^>]*>.*?</svg>#s', $html, $s);
        foreach ($s[0] as $svg) {
            if (preg_match('/filter id="([^"]+)"/', $svg, $id)) {
                $o[] = "$where SVG filter #" . $id[1];
            }
        }
    }
    return implode("\n", $o);
}

/** The bt.jsonl recording's classic-theme probe: whether the block-level preset CSS reached wp_head or wp_footer. */
function qw_supports_presets_placement(): string
{
    ob_start();
    do_action('wp_head');
    $h = ob_get_clean();
    ob_start();
    do_action('wp_footer');
    $f = ob_get_clean();
    return 'head has it: ' . (int) str_contains($h, '--wp--preset--color--brand') . '; footer has it: ' . (int) str_contains($f, '--wp--preset--color--brand');
}

/**
 * The inner text of every bare <style> tag wp_head and wp_footer print (wp_enqueue_block_support_styles),
 * each after "head " or "footer ", joined with newlines.
 */
function qw_supports_support_styles(): string
{
    $o = array();
    foreach (array('head' => 'wp_head', 'footer' => 'wp_footer') as $where => $hook) {
        ob_start();
        do_action($hook);
        $html = ob_get_clean();
        // a scan, not a regular expression: PCRE's backtrack limit gives up on megabytes of CSS
        $at = 0;
        while (false !== ($start = strpos($html, '<style>', $at))) {
            $end = strpos($html, '</style>', $start);
            if (false === $end) {
                break;
            }
            $o[] = "$where " . substr($html, $start + 7, $end - $start - 7);
            $at = $end + 8;
        }
    }
    return implode("\n", $o);
}

/** The named "after" probe of a bt.jsonl case. */
function qw_supports_after(string $name): string
{
    switch ($name) {
        case 'head_styles':
            return qw_supports_head_styles();
        case 'page_styles':
            return qw_supports_page_styles();
        case 'presets_placement':
            return qw_supports_presets_placement();
        case 'support_styles':
            return qw_supports_support_styles();
        default:
            throw new InvalidArgumentException("unknown after probe $name");
    }
}

/** Collects _doing_it_wrong notices and PHP warnings while $work runs, as the bt.jsonl recording did. */
function qw_supports_with_notes(callable $work, array &$notes): mixed
{
    $notes = array();
    $wrong = function ($f, $m) use (&$notes) {
        $notes[] = "_doing_it_wrong($f): $m";
    };
    add_action('doing_it_wrong_run', $wrong, 10, 2);
    set_error_handler(function ($no, $str) use (&$notes) {
        if ($no & (E_DEPRECATED | E_USER_DEPRECATED)) {
            return true;
        }
        $notes[] = "PHP warning: $str";
        return true;
    });
    try {
        return $work();
    } finally {
        restore_error_handler();
        remove_action('doing_it_wrong_run', $wrong, 10);
    }
}

/** What WP_Duotone collected while rendering: the block rules, the global preset variables and the SVG filters. */
function qw_supports_duotone(): array
{
    $rc = new ReflectionClass('WP_Duotone');
    $bcd = $rc->getProperty('block_css_declarations')->getValue();
    $svg = $rc->getProperty('used_svg_filter_data')->getValue();
    $gp = $rc->getProperty('used_global_styles_presets')->getValue();
    $out = array();
    if ($bcd) {
        $out['css'] = wp_style_engine_get_stylesheet_from_css_rules($bcd, array('prettify' => false));
    }
    if ($gp) {
        $out['presets'] = $rc->getMethod('get_global_styles_presets')->invoke(null, $gp);
    }
    if ($svg) {
        $out['svg'] = $rc->getMethod('get_svg_definitions')->invoke(null, $svg);
    }
    return $out;
}

/** The inline CSS ("after" data) of the two handles the render-time supports write to, for the handles that have some. */
function qw_supports_inline_styles(): array
{
    $out = array();
    foreach (array('block-style-variation-styles', 'wp-block-custom-css') as $h) {
        $after = wp_styles()->get_data($h, 'after');
        if ($after) {
            $out[$h] = implode("\n", $after);
        }
    }
    return $out;
}

/** The case's setup, as the recordings' closures did it. */
function qw_supports_setup(array $in): void
{
    if (array_key_exists('extra', $in)) {
        $GLOBALS['qw_extra'] = (array) $in['extra'];
    } else {
        unset($GLOBALS['qw_extra']);
    }
    // the duotone probe types, registered before the theme.json merge so its metadata sees them
    if (!empty($in['duotoneProbes'])) {
        qw_supports_register_duotone_probes();
    }
    if (isset($in['themeJson'])) {
        qw_supports_theme_json((array) $in['themeJson']);
    }
    foreach ((array) ($in['blockStyles'] ?? array()) as $block => $styles) {
        foreach ((array) $styles as $style) {
            register_block_style((string) $block, (array) $style);
        }
    }
    if (!empty($in['defaultClassnameFilter'])) {
        add_filter('block_default_classname', function ($c, $n) {
            return 'qw/dyn' === $n ? 'custom-' . $c : '';
        }, 10, 2);
    }
}

/** One supports_render case (see the header). */
function qw_supports_render(array $in): array
{
    WP_Style_Engine_CSS_Rules_Store::remove_all_stores();
    qw_supports_setup($in);
    $notes = array();
    $markup = (string) ($in['markup'] ?? '');
    // the notes cover the whole case, as the bt.jsonl recording did: the duotone SVG step raises its own
    $out = qw_supports_with_notes(function () use ($in, $markup) {
        $html = do_blocks($markup);
        $css = (string) wp_style_engine_get_stylesheet_from_context('block-supports', array('prettify' => false));
        $inline = (object) qw_supports_inline_styles();
        $duotone = (object) qw_supports_duotone();
        $after = isset($in['after']) ? qw_supports_after((string) $in['after']) : null;
        return array('html' => $html, 'css' => $css, 'inline' => $inline, 'duotone' => $duotone, 'after' => $after);
    }, $notes);
    $out['notes'] = $notes;
    return $out;
}

/** Resolves the argument markers of supports_call. */
function qw_supports_argument(mixed $arg): mixed
{
    if (!is_array($arg) || 1 !== count($arg)) {
        return $arg;
    }
    if (array_key_exists('$block_type', $arg)) {
        return WP_Block_Type_Registry::get_instance()->get_registered((string) $arg['$block_type']);
    }
    if (array_key_exists('$block_type_args', $arg)) {
        return new WP_Block_Type('qw/unregistered', (array) $arg['$block_type_args']);
    }
    if (array_key_exists('$parse_block', $arg)) {
        return parse_blocks((string) $arg['$parse_block'])[0];
    }
    return $arg;
}

/** One supports_call case (see the header): a named function called as the bs-<theme>.jsonl recording called it. */
function qw_supports_call(array $in): array
{
    WP_Style_Engine_CSS_Rules_Store::remove_all_stores();
    $fn = (string) ($in['fn'] ?? '');
    if ('' === $fn || !is_callable($fn)) {
        throw new InvalidArgumentException("supports_call: '$fn' is not callable");
    }
    $args = array_map('qw_supports_argument', (array) ($in['args'] ?? array()));
    ob_start();
    try {
        $r = call_user_func_array($fn, $args);
    } catch (Throwable $e) {
        $r = 'FATAL ' . get_class($e) . ': ' . $e->getMessage();
    }
    $echo = ob_get_clean();
    $css = (string) wp_style_engine_get_stylesheet_from_context('block-supports', array('prettify' => false));
    return array('result' => $r, 'echo' => $echo, 'css' => $css);
}

/** The theme fixture of the booted theme (see the header). */
function qw_supports_dump_theme(): array
{
    $styles = array();
    foreach (WP_Block_Styles_Registry::get_instance()->get_all_registered() as $block => $registered) {
        $styles[$block] = array_keys($registered);
    }
    $supports = $GLOBALS['_wp_theme_features'] ?? array();
    $names = array_keys($supports);
    sort($names);
    return array(
        'about' => array(
            'WordPress 7.1.3 wp_get_global_settings(), wp_get_global_styles(), the theme supports, the registered block'
                . ' styles and wp_theme_has_theme_json() for the theme "' . get_stylesheet() . '" with the probe block'
                . ' types of supports-blocks.php registered, as the block-supports recordings ran it'
                . ($names ? ' (theme supports: ' . implode(', ', $names) . ')' : '')
                . '; written by the dump_theme function of extensions/blocks-render/runtime/src/test/php/supports-driver.php.'
                . ' Do not edit by hand.',
            'The values originate in WordPress, wp-includes/theme.json, the theme\'s theme.json and the block.json files of'
                . ' wp-includes/blocks, licensed under the GNU General Public License version 2 or later'
                . ' (https://wordpress.org/about/license/). They are configuration data copied for fidelity, as the'
                . ' module README\'s "Source policy" says.',
        ),
        'theme' => get_stylesheet(),
        'hasThemeJson' => wp_theme_has_theme_json(),
        'blockTheme' => wp_is_block_theme(),
        'stylesheet' => get_stylesheet(),
        'contentWidth' => $GLOBALS['content_width'] ?? null,
        'themeSupports' => (object) $supports,
        'blockStyles' => (object) $styles,
        'settings' => wp_get_global_settings(),
        'styles' => wp_get_global_styles(),
    );
}

/**
 * wp_resolve_block_style_variation_ref_values(variation, theme_json) through supports_call: the function
 * changes its first argument by reference, which call_user_func_array cannot hand back, so this returns it.
 */
function qw_supports_resolve_refs(array $variation, array $theme_json): array
{
    wp_resolve_block_style_variation_ref_values($variation, $theme_json);
    return $variation;
}

/**
 * WP_Duotone::get_filter_svg(id, colors) through supports_call (the method is private, so it is reached
 * by reflection); the PHP warnings and _doing_it_wrong notices of unparseable colours are dropped.
 */
function qw_supports_duotone_svg(string $id, array $colors): string
{
    $method = new ReflectionMethod('WP_Duotone', 'get_filter_svg');
    set_error_handler(function () {
        return true;
    });
    try {
        return $method->invoke(null, $id, $colors);
    } finally {
        restore_error_handler();
    }
}

/**
 * The duotone probe types (harness rule, not WordPress behaviour) for the selector forms of the duotone
 * support: the root fallback, the legacy color.__experimentalDuotone selector (text and true), a legacy flag without
 * filter.duotone, __experimentalSelector, an odd root list, a feature-level selector, the support switched off, a
 * static block and a selector of 100,000 commas. Registered once per process when a supports_render case asks for
 * them ("duotoneProbes": true); the Java side's SupportTestBlocks declares the same types.
 */
function qw_supports_register_duotone_probes(): void
{
    static $done = false;
    if ($done) {
        return;
    }
    $done = true;
    $defs = array(
        'qw/duo-bare' => array(array('filter' => array('duotone' => true)), null, true),
        'qw/duo-legacy' => array(array('filter' => array('duotone' => true), 'color' => array('__experimentalDuotone' => 'img, .x , figure')), null, true),
        'qw/duo-legtrue' => array(array('filter' => array('duotone' => true), 'color' => array('__experimentalDuotone' => true)), array('root' => '.duo-root, .r2'), true),
        'qw/duo-legonly' => array(array('color' => array('__experimentalDuotone' => 'img')), null, true),
        'qw/duo-exp' => array(array('filter' => array('duotone' => true), '__experimentalSelector' => 'figure.duo-exp,img'), null, true),
        'qw/duo-root' => array(array('filter' => array('duotone' => true)), array('root' => ' .a ,b, ,', 'filter' => array('duotone' => '')), true),
        'qw/duo-feature' => array(array('filter' => array('duotone' => array())), array('filter' => '.feat > img'), true),
        'qw/duo-off' => array(array('filter' => array('duotone' => false)), array('filter' => array('duotone' => '.x')), true),
        'qw/duo-static' => array(array('filter' => array('duotone' => true)), null, false),
        'qw/duo-commas' => array(array('filter' => array('duotone' => true)), array('filter' => array('duotone' => str_repeat(',', 100000))), true),
    );
    foreach ($defs as $name => $def) {
        $args = array('supports' => $def[0], 'api_version' => 3);
        if (null !== $def[1]) {
            $args['selectors'] = $def[1];
        }
        if ($def[2]) {
            $args['render_callback'] = 'qw_probe_wrapper';
        }
        register_block_type($name, $args);
    }
    WP_Block_Supports::init();
    WP_Theme_JSON_Resolver::clean_cached_data();
    wp_clean_theme_json_cache();
}
