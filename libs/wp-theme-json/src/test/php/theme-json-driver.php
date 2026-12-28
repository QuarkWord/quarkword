<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Php side of the lib-wp-theme-json parity tests. It runs as
 *   php -d memory_limit=2G theme-json-driver.php <wordpress-dir> <session.json>
 * and boots WordPress without a database (wp-content/db.php: options from $GLOBALS['QW_OPTIONS'], no other rows) on
 * the session's theme: a theme of this directory's wp-content/themes, or of the release tree's wp-content/themes
 * (registered with register_theme_directory). The session is one JSON object:
 *   theme          the stylesheet;
 *   template       the template (default: the theme);
 *   supports       {name: value} declared with add_theme_support (wp-content/mu-plugins/qwtj-harness.php);
 *   userContent    the stored content of the user's global styles post, or null for no post;
 *   customizerCss  what wp_get_custom_css returns, or null;
 *   blockTypes     own block types registered at init, or null;
 *   blockStyles    {block: [names]} added to the block style registry at init, or null;
 *   cases          [{id, fn, ...}], run in order in this one process.
 * It prints one JSON object {"results": {id: value}, "notices": {id: [text]}, "errors": {id: [text]}, "boot": seconds}.
 * A case whose function throws answers {"__throwable": "<class>: <message>"}; a value json_encode cannot write answers
 * {"__unencodable": "<json error>"}. Functions (fn):
 *   blocks             every registered block type in registration order {name, selectors, supports, styles: [names]}
 *                      and the block style registry {block: [names]}, after WP_Theme_JSON_Resolver::get_merged_data();
 *   migrate            {data, origin?}: WP_Theme_JSON_Schema::migrate;
 *   construct          {data?, origin?}: (new WP_Theme_JSON(...))->get_raw_data() (no data: the default argument);
 *   meta               {block}: the block's entry of WP_Theme_JSON's block metadata;
 *   protected          {name, args}: a protected or private static method of WP_Theme_JSON;
 *   sanitize_title     {text};
 *   php_string         {value}: {"string": (string) value, "json": json_encode(value)};
 *   php_round          {value, places}: round(value, places) as a typed value;
 *   json_encode        {value | typed, flags}: {json: json_encode(value, flags) (false where it fails), error:
 *                      json_last_error_msg()}; flags lists UNESCAPED_SLASHES, HEX_TAG and HEX_AMP; typed gives the
 *                      value in the typed tree form below, for the floats JSON cannot write (NaN, an infinity);
 *   decode             {text}: json_decode(text, true) as a typed tree and json_last_error_msg();
 *   stylesheet-global  wp_get_global_stylesheet(): {sha256, bytes, seconds, css}.
 * Construction functions:
 *   spacing            {scale}: WP_Theme_JSON's private compute_spacing_sizes(scale); or {base, incoming}: its private
 *                      merge_spacing_sizes(base, incoming);
 *   viewport_queries   {viewport}: WP_Theme_JSON::get_viewport_media_queries(viewport, ['include_desktop' => true]);
 *   decode_file        {text}: the text as a theme's theme.json file (written under target/theme-json-files/), read as
 *                      the resolver reads it and constructed for the theme origin: {data: get_raw_data(), warnings:
 *                      [the case's notices with the file path written as <path>]}.
 * Merge functions:
 *   merge              {docs: [{data, origin?}...]}: new WP_Theme_JSON() merged with each document constructed for its
 *                      origin, in order; after every step {raw: get_raw_data(), settings: get_settings(),
 *                      data: get_data()}.
 * Origin functions (each starts from WP_Theme_JSON_Resolver::clean_cached_data()):
 *   blocks_origin      WP_Theme_JSON_Resolver::get_block_data()->get_raw_data();
 *   core_origin        WP_Theme_JSON_Resolver::get_core_data()->get_raw_data();
 *   theme_origin       {supports?: bool (default true), styleData?: {block: {name: data}}}: the block styles given with
 *                      their style_data registered first, then get_theme_data([], ['with_supports' => supports])
 *                      ->get_raw_data();
 *   supports_settings  {support: {name: get_theme_support(name)} for the theme supports WordPress reads there,
 *                      editor: get_classic_theme_supports_block_editor_settings(), hasThemeJson:
 *                      wp_theme_has_theme_json()};
 *   merged             {origin}: get_merged_data(origin)->get_raw_data();
 *   variations         {scope}: get_style_variations(scope);
 *   registry           the block style registry {block: {name: (string) label}} after get_theme_data(), with the
 *                      registry's notices of the case;
 *   theme_uris         resolve_theme_file_uris(get_merged_data())->get_raw_data();
 *   user_content       {data: get_user_data()->get_raw_data(), warnings: the case's notices} (the session's userContent
 *                      is the post's content).
 Style functions ({merged: true} reads get_merged_data(); else {data, origin?} is constructed):
 *   nodes              {merged | data, includeVariations?, excludeBlockNodes?}: {style: get_style_nodes, setting:
 *                      get_setting_nodes}, each node as {path, selector, media_query, name, selectors, variations};
 *                      excludeBlockNodes adds core's wp_filter_out_block_nodes for the call;
 *   fluid              {preset, settings?}: wp_get_typography_font_size_value; {raw, options?}:
 *                      wp_get_typography_value_and_unit; {args}: wp_get_computed_fluid_typography_value; each as
 *                      {value, warnings: the case's notice messages};
 *   stylesheet         {merged | data, types, origins?, options?}: {css: get_stylesheet(types, origins, options),
 *                      warnings};
 *   kebab              {text}: _wp_to_kebab_case;
 *   global_settings    wp_get_global_settings();
 *   properties         {args}: WP_Theme_JSON's compute_style_properties(...args) as {value, warnings}.
 Layout, block rules and whole stylesheet functions:
 *   layout_definitions wp_get_layout_definitions();
 *   sheet              {merged | data, types, origins?, options?, excludeBlockNodes?, disableLayoutStyles?}: {css:
 *                      get_stylesheet(types, origins, options), warnings}, with core's wp_filter_out_block_nodes and
 *                      the disable-layout-styles theme support added for the call when asked;
 *   global_stylesheet  {types?}: {css: wp_get_global_stylesheet(types), warnings: the case's notices except the
 *                      resolver's} after wp_clean_theme_json_cache();
 *   custom_css         {css, selector}: WP_Theme_JSON's protected process_blocks_custom_css(css, selector).
 Caller functions (each after wp_clean_theme_json_cache(); the front-end ones change the request's state for good, so
 a session runs one of them as its only case):
 *   page               {onDemand, queue?}: should_load_block_assets_on_demand answered with onDemand, the queue's
 *                      handles enqueued, wp_enqueue_global_styles(): {parts: the global-styles inline items, onDemand,
 *                      blockTheme, hasThemeJson, queue: the style queue, warnings: the case's notices except the
 *                      resolver's};
 *   duotone_page       {onDemand, queue?, blocks}: page, then each markup of blocks through do_blocks and
 *                      WP_Duotone::output_global_styles(): as page;
 *   editor_styles      the styles entries of get_block_editor_settings() for the site editor whose isGlobalStyles is
 *                      true: {entries, warnings};
 *   resolve_vars       wp_get_global_styles() with the resolve-variables transform.
 User data safety functions (editCss grants edit_css through a user_has_cap filter for the call only):
 *   insecure           {data, origin?, editCss}: {value: WP_Theme_JSON::remove_insecure_properties(data, origin),
 *                      editCss: current_user_can('edit_css') during the call};
 *   kses_filter        {content, editCss}: {value: wp_filter_global_styles_post of the slashed content, unslashed
 *                      (false where the filter answers false), editCss};
 *   safe_decl          {property, value}: WP_Theme_JSON's protected is_safe_css_declaration(property, value).
 Font face functions (the printing ones and fonts_from_theme_json after wp_clean_theme_json_cache()):
 *   font_faces         {fonts?}: {css: what wp_print_font_faces(fonts) prints (no fonts: the call without arguments),
 *                      warnings: the case's notices except the resolver's};
 *   variation_font_faces  {css: what wp_print_font_faces_from_style_variations() prints, warnings};
 *   fonts_from_theme_json  WP_Font_Face_Resolver::get_fonts_from_theme_json();
 *   fonts_from_variations  WP_Font_Face_Resolver::get_fonts_from_style_variations();
 *   fonts_from_settings    {settings}: WP_Font_Face_Resolver's private parse_settings(settings).
 Block style variation instance function (the instances share the request's unique id counter):
 *   variation_instance {block, className}: wp_render_block_style_variation_support_styles on a block of that name
 *                      whose className attribute is className, with no inner blocks: {className: the block's
 *                      className after the call, css: the inline style the call added to
 *                      block-style-variation-styles ("" for none), variations: the merged data's variations of the
 *                      block, warnings: the case's notices except the resolver's and wp_add_inline_style's,
 *                      inlineStyleNotices: wp_add_inline_style's notices}.
 * The typed tree writes an array as ["a", [[key, value]...]] with keys ["i", "<int>"] or ["s", "<string>"], an int as
 * ["i", "<digits>"], a float as ["f", "<16 hex digits of its IEEE 754 bits, big-endian>"], a string as ["s", text], a
 * boolean as ["b", value] and null as ["n"].
 */
error_reporting(E_ALL & ~E_DEPRECATED);
$qwStart = microtime(true);
if ($argc !== 3) {
    fwrite(STDERR, "usage: php theme-json-driver.php <wordpress-dir> <session.json>\n");
    exit(2);
}
$qwAbspath = rtrim($argv[1], '/') . '/';
$GLOBALS['QWTJ_SESSION'] = json_decode(file_get_contents($argv[2]), true, 100000, JSON_THROW_ON_ERROR);
$qwTheme = $GLOBALS['QWTJ_SESSION']['theme'];
$qwTemplate = $GLOBALS['QWTJ_SESSION']['template'] ?? $qwTheme;
$qwContent = __DIR__ . '/wp-content';
$qwReleaseThemes = $qwAbspath . 'wp-content/themes';
$qwExternal = !is_dir($qwContent . '/themes/' . $qwTheme);
$_SERVER['HTTP_HOST'] = 'example.org';
$_SERVER['SERVER_NAME'] = 'example.org';
$_SERVER['REQUEST_URI'] = '/';
$_SERVER['REQUEST_METHOD'] = 'GET';
$_SERVER['SERVER_PROTOCOL'] = 'HTTP/1.1';
$_SERVER['SERVER_PORT'] = 80;
$GLOBALS['QW_OPTIONS'] = array(
    'siteurl' => 'http://example.org', 'home' => 'http://example.org', 'blogname' => 'Test', 'blogdescription' => '',
    'blog_charset' => 'UTF-8', 'template' => $qwTemplate, 'stylesheet' => $qwTheme, 'active_plugins' => array(),
    'permalink_structure' => '', 'WPLANG' => '', 'db_version' => '61833', 'gmt_offset' => '0',
    'timezone_string' => '', 'fresh_site' => '0', 'wp_user_roles' => array(), 'cron' => array('version' => 2),
);
if ($qwExternal) {
    // a theme outside the default root: WordPress stores that root in these two options
    $GLOBALS['QW_OPTIONS']['template_root'] = $qwReleaseThemes;
    $GLOBALS['QW_OPTIONS']['stylesheet_root'] = $qwReleaseThemes;
    // registered before plugin.php loads, as a hook set up ahead of WordPress
    $GLOBALS['wp_filter']['setup_theme'][1][] = array(
        'function' => static function () use ($qwReleaseThemes): void {
            register_theme_directory($qwReleaseThemes);
        },
        'accepted_args' => 1,
    );
}
define('ABSPATH', $qwAbspath);
define('WP_CONTENT_DIR', $qwContent);
define('WP_CONTENT_URL', 'http://example.org/wp-content');
define('DB_NAME', 'fake');
define('DB_USER', '');
define('DB_PASSWORD', '');
define('DB_HOST', '');
define('DISABLE_WP_CRON', true);
define('WP_HTTP_BLOCK_EXTERNAL', true);
define('WP_DEBUG', false);
define('AUTOMATIC_UPDATER_DISABLED', true);
define('WP_USE_THEMES', true);
$table_prefix = 'wp_';
foreach (['AUTH', 'SECURE_AUTH', 'LOGGED_IN', 'NONCE'] as $k) {
    define($k . '_KEY', 'k');
    define($k . '_SALT', 's');
}
require ABSPATH . 'wp-settings.php';

if (get_stylesheet() !== $qwTheme || get_template() !== $qwTemplate) {
    fwrite(STDERR, "the theme $qwTheme (template $qwTemplate) is not active\n");
    exit(3);
}
$qwBoot = microtime(true) - $qwStart;

/** Reads WP_Theme_JSON's protected statics. */
class QWTJ_Theme_JSON extends WP_Theme_JSON {
    public static function call($name, array $args) {
        return (new ReflectionMethod(WP_Theme_JSON::class, $name))->invoke(null, ...$args);
    }

    public static function meta($name) {
        return static::get_blocks_metadata()[$name] ?? null;
    }
}

function qwtj_typed($v) {
    if (is_array($v)) {
        $out = array();
        foreach ($v as $k => $x) {
            $out[] = array(is_int($k) ? array('i', (string) $k) : array('s', $k), qwtj_typed($x));
        }
        return array('a', $out);
    }
    if (is_int($v)) {
        return array('i', (string) $v);
    }
    if (is_float($v)) {
        return array('f', bin2hex(pack('E', $v)));
    }
    if (is_string($v)) {
        return array('s', $v);
    }
    if (is_bool($v)) {
        return array('b', $v);
    }
    return array('n');
}

/** The value of a typed tree (the inverse of qwtj_typed). */
function qwtj_untyped(array $t) {
    switch ($t[0]) {
        case 'a':
            $out = array();
            foreach ($t[1] as $entry) {
                $key = 'i' === $entry[0][0] ? (int) $entry[0][1] : $entry[0][1];
                $out[$key] = qwtj_untyped($entry[1]);
            }
            return $out;
        case 'i':
            return (int) $t[1];
        case 'f':
            return unpack('E', hex2bin($t[1]))[1];
        case 's':
            return $t[1];
        case 'b':
            return (bool) $t[1];
    }
    return null;
}

function qwtj_blocks() {
    WP_Theme_JSON_Resolver::get_merged_data();
    $types = array();
    foreach (WP_Block_Type_Registry::get_instance()->get_all_registered() as $name => $type) {
        $styles = array();
        foreach (is_array($type->styles) ? $type->styles : array() as $style) {
            $styles[] = is_array($style) ? ($style['name'] ?? null) : null;
        }
        $types[] = array(
            'name' => $name,
            'selectors' => $type->selectors,
            'supports' => $type->supports,
            'styles' => $styles,
        );
    }
    $registry = array();
    foreach (WP_Block_Styles_Registry::get_instance()->get_all_registered() as $block => $styles) {
        $registry[$block] = array_map('strval', array_keys($styles));
    }
    return array('types' => $types, 'registry' => (object) $registry);
}

function qwtj_fn(array $c) {
    switch ($c['fn']) {
        case 'blocks':
            return qwtj_blocks();
        case 'migrate':
            return array_key_exists('origin', $c)
                ? WP_Theme_JSON_Schema::migrate($c['data'], $c['origin'])
                : WP_Theme_JSON_Schema::migrate($c['data']);
        case 'construct':
            if (!array_key_exists('data', $c)) {
                return (new WP_Theme_JSON())->get_raw_data();
            }
            return array_key_exists('origin', $c)
                ? (new WP_Theme_JSON($c['data'], $c['origin']))->get_raw_data()
                : (new WP_Theme_JSON($c['data']))->get_raw_data();
        case 'meta':
            return QWTJ_Theme_JSON::meta($c['block']);
        case 'protected':
            return QWTJ_Theme_JSON::call($c['name'], $c['args']);
        case 'sanitize_title':
            return sanitize_title($c['text']);
        case 'php_string':
            return array('string' => (string) $c['value'], 'json' => json_encode($c['value']));
        case 'php_round':
            return qwtj_typed(round($c['value'], $c['places']));
        case 'json_encode':
            $flags = 0;
            foreach ($c['flags'] as $flag) {
                $flags |= constant('JSON_' . $flag);
            }
            $text = json_encode(array_key_exists('typed', $c) ? qwtj_untyped($c['typed']) : $c['value'], $flags);
            return array('json' => $text, 'error' => json_last_error_msg());
        case 'decode':
            $v = json_decode($c['text'], true);
            $ok = JSON_ERROR_NONE === json_last_error();
            return array('value' => $ok ? qwtj_typed($v) : null, 'error' => json_last_error_msg());
        case 'stylesheet-global':
            $t = microtime(true);
            $css = wp_get_global_stylesheet();
            return array(
                'sha256' => hash('sha256', $css),
                'bytes' => strlen($css),
                'seconds' => microtime(true) - $t,
                'css' => $css,
            );
    }
    return qwtj_fn_construction($c);
}

// construction

/** Reads WP_Theme_JSON_Resolver's protected statics. */
class QWTJ_Resolver extends WP_Theme_JSON_Resolver {
    public static function read($path) {
        return (new ReflectionMethod(WP_Theme_JSON_Resolver::class, 'read_json_file'))->invoke(null, $path);
    }
}

function qwtj_fn_construction(array $c) {
    switch ($c['fn']) {
        case 'spacing':
            return array_key_exists('scale', $c)
                ? QWTJ_Theme_JSON::call('compute_spacing_sizes', array($c['scale']))
                : QWTJ_Theme_JSON::call('merge_spacing_sizes', array($c['base'], $c['incoming']));
        case 'viewport_queries':
            return WP_Theme_JSON::get_viewport_media_queries($c['viewport'], array('include_desktop' => true));
        case 'decode_file':
            $dir = dirname(__DIR__, 3) . '/target/theme-json-files';
            if (!is_dir($dir)) {
                mkdir($dir, 0777, true);
            }
            $path = $dir . '/' . hash('sha256', $c['id']) . '.json';
            file_put_contents($path, $c['text']);
            $data = QWTJ_Resolver::read($path) ?: array();
            $raw = (new WP_Theme_JSON($data, 'theme'))->get_raw_data();
            $warnings = array();
            foreach ($GLOBALS['qwtj_notices'][$c['id']] ?? array() as $notice) {
                $warnings[] = str_replace($path, '<path>', $notice);
            }
            return array('data' => $raw, 'warnings' => $warnings);
    }
    return qwtj_fn_merge($c);
}

// merge

function qwtj_fn_merge(array $c) {
    switch ($c['fn']) {
        case 'merge':
            $result = new WP_Theme_JSON();
            $steps = array();
            foreach ($c['docs'] as $doc) {
                $incoming = array_key_exists('origin', $doc)
                    ? new WP_Theme_JSON($doc['data'], $doc['origin'])
                    : new WP_Theme_JSON($doc['data']);
                $result->merge($incoming);
                $steps[] = array(
                    'raw' => $result->get_raw_data(),
                    'settings' => $result->get_settings(),
                    'data' => $result->get_data(),
                );
            }
            return $steps;
    }
    return qwtj_fn_origins($c);
}

// origins

/** The theme supports get_classic_theme_supports_block_editor_settings() and the resolver's classic object read. */
const QWTJ_SUPPORT_NAMES = array(
    'disable-custom-colors', 'disable-custom-font-sizes', 'disable-custom-gradients', 'disable-layout-styles',
    'custom-line-height', 'custom-spacing', 'custom-units', 'editor-color-palette', 'editor-font-sizes',
    'editor-gradient-presets', 'editor-spacing-sizes', 'default-color-palette', 'default-gradient-presets',
    'default-font-sizes', 'default-spacing-sizes', 'link-color', 'border', 'appearance-tools',
);

function qwtj_fn_origins(array $c) {
    WP_Theme_JSON_Resolver::clean_cached_data();
    switch ($c['fn']) {
        case 'blocks_origin':
            return WP_Theme_JSON_Resolver::get_block_data()->get_raw_data();
        case 'core_origin':
            return WP_Theme_JSON_Resolver::get_core_data()->get_raw_data();
        case 'theme_origin':
            foreach ($c['styleData'] ?? array() as $block => $styles) {
                foreach ($styles as $name => $data) {
                    register_block_style($block, array('name' => $name, 'label' => $name, 'style_data' => $data));
                }
            }
            return WP_Theme_JSON_Resolver::get_theme_data(array(), array('with_supports' => $c['supports'] ?? true))
                ->get_raw_data();
        case 'supports_settings':
            $support = array();
            foreach (QWTJ_SUPPORT_NAMES as $name) {
                $support[$name] = get_theme_support($name);
            }
            return array(
                'support' => $support,
                'editor' => get_classic_theme_supports_block_editor_settings(),
                'hasThemeJson' => wp_theme_has_theme_json(),
            );
        case 'merged':
            return WP_Theme_JSON_Resolver::get_merged_data($c['origin'])->get_raw_data();
        case 'variations':
            return WP_Theme_JSON_Resolver::get_style_variations($c['scope']);
        case 'registry':
            WP_Theme_JSON_Resolver::get_theme_data();
            $registry = array();
            foreach (WP_Block_Styles_Registry::get_instance()->get_all_registered() as $block => $styles) {
                foreach ($styles as $name => $style) {
                    $registry[$block][(string) $name] = (string) ($style['label'] ?? '');
                }
            }
            $notices = array();
            foreach ($GLOBALS['qwtj_notices'][$c['id']] ?? array() as $notice) {
                if (str_starts_with($notice, '_doing_it_wrong(WP_Block_Styles_Registry::register)')) {
                    $notices[] = $notice;
                }
            }
            return array('registry' => (object) $registry, 'notices' => $notices);
        case 'theme_uris':
            return WP_Theme_JSON_Resolver::resolve_theme_file_uris(WP_Theme_JSON_Resolver::get_merged_data())
                ->get_raw_data();
        case 'user_content':
            $data = WP_Theme_JSON_Resolver::get_user_data()->get_raw_data();
            return array('data' => $data, 'warnings' => $GLOBALS['qwtj_notices'][$c['id']] ?? array());
    }
    return qwtj_fn_styles($c);
}

// nodes, declarations, fluid sizes, preset variables and classes

/** A style or setting node as the parity tests compare it: the parts the library's StyleNode holds. */
function qwtj_node(array $n) {
    $variations = array();
    foreach ($n['variations'] ?? array() as $v) {
        $variations[] = array('path' => $v['path'], 'selector' => $v['selector'], 'name' => $v['name']);
    }
    return array(
        'path' => $n['path'],
        'selector' => $n['selector'] ?? null,
        'media_query' => $n['media_query'] ?? null,
        'name' => $n['name'] ?? null,
        'selectors' => $n['selectors'] ?? null,
        'variations' => $variations,
    );
}

/** The tree a case names: the merged data, or its data constructed for its origin (theme by default). */
function qwtj_document(array $c) {
    if (!empty($c['merged'])) {
        return WP_Theme_JSON_Resolver::get_merged_data();
    }
    return new WP_Theme_JSON($c['data'], $c['origin'] ?? 'theme');
}

/**
 * The case's notices with the "<function>(<name>): " prefix removed, without the theme files' decode notices (they
 * belong to reading the data, which the resolver does, whenever the site's settings are read again).
 */
function qwtj_messages(array $c) {
    $out = array();
    foreach ($GLOBALS['qwtj_notices'][$c['id']] ?? array() as $notice) {
        if (!str_starts_with($notice, 'wp_trigger_error(wp_json_file_decode)')) {
            $out[] = substr($notice, strpos($notice, '): ') + 3);
        }
    }
    return $out;
}

function qwtj_fn_styles(array $c) {
    switch ($c['fn']) {
        case 'nodes':
            $tree = qwtj_document($c)->get_raw_data();
            $metadata = QWTJ_Theme_JSON::call('get_blocks_metadata', array());
            if (!empty($c['excludeBlockNodes'])) {
                add_filter('wp_theme_json_get_style_nodes', 'wp_filter_out_block_nodes');
            }
            $options = array('include_block_style_variations' => !empty($c['includeVariations']));
            $style = QWTJ_Theme_JSON::call('get_style_nodes', array($tree, $metadata, $options));
            remove_filter('wp_theme_json_get_style_nodes', 'wp_filter_out_block_nodes');
            $setting = QWTJ_Theme_JSON::call('get_setting_nodes', array($tree, $metadata));
            return array('style' => array_map('qwtj_node', $style), 'setting' => array_map('qwtj_node', $setting));
        case 'fluid':
            if (array_key_exists('args', $c)) {
                $value = wp_get_computed_fluid_typography_value($c['args']);
            } elseif (array_key_exists('raw', $c)) {
                $value = wp_get_typography_value_and_unit($c['raw'], $c['options'] ?? array());
            } else {
                $value = array_key_exists('settings', $c)
                    ? wp_get_typography_font_size_value($c['preset'], $c['settings'])
                    : wp_get_typography_font_size_value($c['preset']);
            }
            return array('value' => $value, 'warnings' => qwtj_messages($c));
        case 'stylesheet':
            $css = qwtj_document($c)->get_stylesheet($c['types'], $c['origins'] ?? null, $c['options'] ?? array());
            return array('css' => $css, 'warnings' => qwtj_messages($c));
        case 'kebab':
            return _wp_to_kebab_case($c['text']);
        case 'global_settings':
            return wp_get_global_settings();
        case 'properties':
            $value = QWTJ_Theme_JSON::call('compute_style_properties', $c['args']);
            return array('value' => $value, 'warnings' => qwtj_messages($c));
    }
    return qwtj_fn_sheets($c);
}

// layout, block and element rules, custom CSS and whole stylesheets

/** Calls WP_Theme_JSON's protected instance methods. */
class QWTJ_Theme_JSON_Instance extends WP_Theme_JSON {
    public static function call(WP_Theme_JSON $tree, $name, array $args) {
        return (new ReflectionMethod(WP_Theme_JSON::class, $name))->invoke($tree, ...$args);
    }
}

function qwtj_fn_sheets(array $c) {
    switch ($c['fn']) {
        case 'layout_definitions':
            return wp_get_layout_definitions();
        case 'sheet':
            $tree = qwtj_document($c);
            if (!empty($c['excludeBlockNodes'])) {
                add_filter('wp_theme_json_get_style_nodes', 'wp_filter_out_block_nodes');
            }
            if (!empty($c['disableLayoutStyles'])) {
                add_theme_support('disable-layout-styles');
            }
            try {
                $css = $tree->get_stylesheet($c['types'], $c['origins'] ?? null, $c['options'] ?? array());
            } finally {
                remove_filter('wp_theme_json_get_style_nodes', 'wp_filter_out_block_nodes');
                if (!empty($c['disableLayoutStyles'])) {
                    remove_theme_support('disable-layout-styles');
                }
            }
            return array('css' => $css, 'warnings' => qwtj_messages($c));
        case 'global_stylesheet':
            wp_clean_theme_json_cache();
            $css = array_key_exists('types', $c) ? wp_get_global_stylesheet($c['types']) : wp_get_global_stylesheet();
            return array('css' => $css, 'warnings' => qwtj_caller_messages($c));
        case 'custom_css':
            return QWTJ_Theme_JSON_Instance::call(new WP_Theme_JSON(), 'process_blocks_custom_css',
                array($c['css'], $c['selector']));
    }
    return qwtj_fn_callers($c);
}

// the callers: global stylesheet, front-end parts, editor entries, duotone root, resolved variables

/** The case's notices without those of the resolver reading the theme files and the user post. */
function qwtj_caller_messages(array $c) {
    $out = array();
    foreach ($GLOBALS['qwtj_notices'][$c['id']] ?? array() as $notice) {
        if (!str_starts_with($notice, 'wp_trigger_error(wp_json_file_decode)')
            && !str_starts_with($notice, 'wp_trigger_error(WP_Theme_JSON_Resolver::')) {
            $out[] = substr($notice, strpos($notice, '): ') + 3);
        }
    }
    return $out;
}

function qwtj_fn_callers(array $c) {
    switch ($c['fn']) {
        case 'page':
        case 'duotone_page':
            wp_clean_theme_json_cache();
            $onDemand = empty($c['onDemand']) ? '__return_false' : '__return_true';
            add_filter('should_load_block_assets_on_demand', $onDemand);
            foreach ($c['queue'] ?? array() as $handle) {
                wp_enqueue_style($handle);
            }
            wp_enqueue_global_styles();
            if ('duotone_page' === $c['fn']) {
                foreach ($c['blocks'] as $markup) {
                    do_blocks($markup);
                }
                WP_Duotone::output_global_styles();
            }
            $after = wp_styles()->get_data('global-styles', 'after');
            return array(
                'parts' => is_array($after) ? $after : array(),
                'onDemand' => wp_should_load_block_assets_on_demand(),
                'blockTheme' => wp_is_block_theme(),
                'hasThemeJson' => wp_theme_has_theme_json(),
                'queue' => wp_styles()->queue,
                'warnings' => qwtj_caller_messages($c),
            );
        case 'editor_styles':
            wp_clean_theme_json_cache();
            wp_scripts();
            $context = new WP_Block_Editor_Context(array('name' => 'core/edit-site'));
            $settings = get_block_editor_settings(array(), $context);
            $entries = array();
            foreach ($settings['styles'] as $style) {
                if (true === ($style['isGlobalStyles'] ?? null)) {
                    $entries[] = $style;
                }
            }
            return array('entries' => $entries, 'warnings' => qwtj_caller_messages($c));
        case 'resolve_vars':
            wp_clean_theme_json_cache();
            return wp_get_global_styles(array(), array('transforms' => array('resolve-variables')));
    }
    return qwtj_fn_user_data($c);
}

// user data safety: remove_insecure_properties, the global styles kses filter, is_safe_css_declaration

/** Grants edit_css (and the unfiltered_html it maps to) to whoever is asked, while installed. */
function qwtj_grant_edit_css(array $caps) {
    $caps['edit_css'] = true;
    $caps['unfiltered_html'] = true;
    return $caps;
}

function qwtj_fn_user_data(array $c) {
    switch ($c['fn']) {
        case 'insecure':
        case 'kses_filter':
            if (!empty($c['editCss'])) {
                add_filter('user_has_cap', 'qwtj_grant_edit_css');
            }
            try {
                if ('insecure' === $c['fn']) {
                    $value = array_key_exists('origin', $c)
                        ? WP_Theme_JSON::remove_insecure_properties($c['data'], $c['origin'])
                        : WP_Theme_JSON::remove_insecure_properties($c['data']);
                } else {
                    $value = wp_unslash(wp_filter_global_styles_post(wp_slash($c['content'])));
                }
                return array('value' => $value, 'editCss' => current_user_can('edit_css'));
            } finally {
                remove_filter('user_has_cap', 'qwtj_grant_edit_css');
            }
        case 'safe_decl':
            return QWTJ_Theme_JSON::call('is_safe_css_declaration', array($c['property'], $c['value']));
    }
    return qwtj_fn_fonts($c);
}

// font faces: wp-fonts-local

function qwtj_fn_fonts(array $c) {
    switch ($c['fn']) {
        case 'font_faces':
        case 'variation_font_faces':
            wp_clean_theme_json_cache();
            ob_start();
            try {
                if ('variation_font_faces' === $c['fn']) {
                    wp_print_font_faces_from_style_variations();
                } elseif (array_key_exists('fonts', $c)) {
                    wp_print_font_faces($c['fonts']);
                } else {
                    wp_print_font_faces();
                }
            } finally {
                $css = ob_get_clean();
            }
            return array('css' => $css, 'warnings' => qwtj_caller_messages($c));
        case 'fonts_from_theme_json':
            wp_clean_theme_json_cache();
            return WP_Font_Face_Resolver::get_fonts_from_theme_json();
        case 'fonts_from_variations':
            return WP_Font_Face_Resolver::get_fonts_from_style_variations();
        case 'fonts_from_settings':
            return (new ReflectionMethod(WP_Font_Face_Resolver::class, 'parse_settings'))
                ->invoke(null, $c['settings']);
    }
    return qwtj_fn_variations($c);
}

// block style variation instances: block-style-variation-styles

/** The case's notices raised by wp_add_inline_style (the caller's, not the stylesheet's), without the prefix. */
function qwtj_inline_style_messages(array $c) {
    $out = array();
    foreach ($GLOBALS['qwtj_notices'][$c['id']] ?? array() as $notice) {
        if (str_starts_with($notice, '_doing_it_wrong(wp_add_inline_style)')) {
            $out[] = substr($notice, strpos($notice, '): ') + 3);
        }
    }
    return $out;
}

function qwtj_fn_variations(array $c) {
    switch ($c['fn']) {
        case 'variation_instance':
            $before = wp_styles()->get_data('block-style-variation-styles', 'after');
            $before = is_array($before) ? count($before) : 0;
            $block = array(
                'blockName' => $c['block'],
                'attrs' => array('className' => $c['className']),
                'innerBlocks' => array(),
                'innerHTML' => '',
                'innerContent' => array(),
            );
            $rendered = wp_render_block_style_variation_support_styles($block);
            $after = wp_styles()->get_data('block-style-variation-styles', 'after');
            $added = is_array($after) ? array_slice($after, $before) : array();
            $merged = WP_Theme_JSON_Resolver::get_merged_data()->get_raw_data();
            return array(
                'className' => $rendered['attrs']['className'] ?? null,
                'css' => implode("\n", $added),
                'variations' => $merged['styles']['blocks'][$c['block']]['variations'] ?? null,
                'warnings' => array_values(array_diff(qwtj_caller_messages($c), qwtj_inline_style_messages($c))),
                'inlineStyleNotices' => qwtj_inline_style_messages($c),
            );
    }
    throw new InvalidArgumentException('no driver function ' . $c['fn']);
}

WP_Theme_JSON_Resolver::clean_cached_data();
wp_clean_theme_json_cache();
$qwFlags = JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_PRESERVE_ZERO_FRACTION;
$qwErrors = array();
set_error_handler(static function ($no, $text, $file, $line) use (&$qwErrors) {
    $qwErrors[$GLOBALS['qwtj_case'] ?? 'boot'][] = "E$no: $text (" . basename($file) . ":$line)";
    return true;
});
$qwResults = array();
foreach ($GLOBALS['QWTJ_SESSION']['cases'] as $qwCase) {
    $GLOBALS['qwtj_case'] = $qwCase['id'];
    try {
        $qwValue = qwtj_fn($qwCase);
    } catch (Throwable $e) {
        $qwValue = array('__throwable' => get_class($e) . ': ' . $e->getMessage());
    }
    $qwText = json_encode($qwValue, $qwFlags, 100000);
    if (false === $qwText) {
        $qwText = json_encode(array('__unencodable' => json_last_error_msg()));
    }
    $qwResults[] = json_encode((string) $qwCase['id'], $qwFlags) . ':' . $qwText;
}
restore_error_handler();
echo '{"results":{', implode(',', $qwResults), '},"notices":',
    json_encode((object) $GLOBALS['qwtj_notices'], $qwFlags | JSON_INVALID_UTF8_SUBSTITUTE), ',"errors":',
    json_encode((object) $qwErrors, $qwFlags | JSON_INVALID_UTF8_SUBSTITUTE), ',"boot":', json_encode($qwBoot), "}\n";
