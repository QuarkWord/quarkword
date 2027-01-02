<?php
/*
 * Copyright 2027 The QuarkWord Authors
 * SPDX-License-Identifier: Apache-2.0
 *
 * An in-memory stand-in for wpdb (harness rule, not WordPress behaviour) for the lib-wp-interactivity parity driver:
 * the options come from $GLOBALS['QW_OPTIONS'], every other query returns no rows and every write changes nothing.
 */
class QW_Fake_DB extends wpdb {
    public function __construct() {
        $this->dbuser = '';
        $this->dbname = 'fake';
        $this->dbhost = '';
        $this->db_connect();
    }
    public function db_connect($allow_bail = true) {
        $this->ready = true;
        $this->has_connected = true;
        $this->charset = 'utf8mb4';
        $this->collate = 'utf8mb4_unicode_ci';
        return true;
    }
    public function check_connection($allow_bail = true) { return true; }
    public function set_charset($dbh, $charset = null, $collate = null) {}
    public function set_sql_mode($modes = array()) {}
    public function select($db, $dbh = null) {}
    public function init_charset() {
        $this->charset = 'utf8mb4';
        $this->collate = 'utf8mb4_unicode_ci';
    }
    public function db_version() { return '8.0.30'; }
    public function db_server_info() { return '8.0.30'; }
    public function _real_escape($data) {
        return is_scalar($data) ? $this->add_placeholder_escape(addslashes((string) $data)) : '';
    }
    public function get_col_charset($table, $column) { return 'utf8mb4'; }
    public function query($query) {
        $this->flush();
        $this->last_query = $query;
        $rows = array();
        $options = $GLOBALS['QW_OPTIONS'];
        if (preg_match('/SELECT option_name, option_value FROM \S*options WHERE autoload/i', $query)) {
            foreach ($options as $name => $value) {
                $rows[] = (object) array(
                    'option_name' => $name,
                    'option_value' => is_scalar($value) ? (string) $value : serialize($value),
                );
            }
        } elseif (preg_match("/SELECT option_value FROM \S*options WHERE option_name = '([^']+)'/i", $query, $m)) {
            if (array_key_exists($m[1], $options)) {
                $value = $options[$m[1]];
                $rows[] = (object) array('option_value' => is_scalar($value) ? (string) $value : serialize($value));
            }
        } elseif (preg_match('/^\s*(INSERT|UPDATE|DELETE|REPLACE)/i', $query)) {
            $this->rows_affected = 0;
            return 0;
        }
        $this->last_result = $rows;
        $this->num_rows = count($rows);
        return $this->num_rows;
    }
}
$GLOBALS['wpdb'] = new QW_Fake_DB();
