<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * A classic theme without theme.json. It declares the HTML5 markup kinds of the core blocks module's test
 * application (quarkword.blocks-render.theme.html5's default), and nothing else: unlike QuarkWord's default
 * synthetic theme, it declares neither responsive-embeds nor align-wide. The comparison's application takes its theme
 * supports from this theme (as WordPress reports them), not from that default.
 */
add_action(
    'after_setup_theme',
    static function () {
        add_theme_support('html5', array('comment-form', 'comment-list', 'search-form', 'gallery', 'caption', 'style', 'script'));
    }
);
