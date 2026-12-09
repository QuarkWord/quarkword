<?php
/*
 * Copyright 2026 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * Oracle driver for lib-wp-kses's e-mail functions.
 *   {"text": t} → {"sanitized": sanitize_email(t), "valid": is_email(sanitize_email(t)) !== false}
 */

declare(strict_types=1);

require getenv('QW_ORACLE_HOME') . '/bootstrap.php';
qw_load_functions(QW_WP . 'formatting.php', ['sanitize_email', 'is_email']);

qw_run(function (array $in): array {
    $sanitized = sanitize_email($in['text']);
    return ['sanitized' => $sanitized, 'valid' => false !== is_email($sanitized)];
});
