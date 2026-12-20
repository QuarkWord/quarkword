<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * A classic theme without theme.json. It declares the HTML5 markup kinds the core blocks module's test applications
 * declare (quarkword.theme.synthetic.html5), and nothing else. The comparison's application takes its theme supports
 * from this theme (as WordPress reports them).
 */
add_action(
    'after_setup_theme',
    static function () {
        add_theme_support('html5', array('comment-form', 'comment-list', 'search-form', 'gallery', 'caption', 'style', 'script'));
    }
);
