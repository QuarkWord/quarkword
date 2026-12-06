-- Import jobs and the map of what each import created or matched.
-- A job belongs to a site and is deleted with it; its user is set to null when the profile is deleted (the job then
-- stops as forbidden). active_site_id is the site while the job is queued or running and null otherwise: its unique
-- key lets a site have one such job at a time, whoever starts it. version counts the claims of the job by a worker;
-- a worker writes the job only while the version is the one it claimed.
-- options, counts, authors and problems are longtext checked with json_valid, not json: the json type reorders object
-- keys. None of them holds a password hash: the users CSV stays in its spooled file (csv_file) until the authors
-- phase ends.
create table qw_import_job (
    id bigint not null auto_increment primary key,
    site_id bigint not null,
    user_id bigint,
    state varchar(12) not null,
    phase varchar(12) not null,
    position bigint not null default 0,
    total bigint not null default 0,
    source_name varchar(255) not null,
    base_site_url varchar(2048) not null default '',
    spool_file varchar(1024),
    csv_file varchar(1024),
    options longtext not null,
    counts longtext not null,
    authors longtext not null default ('[]'),
    problems longtext not null,
    cancel_requested boolean not null default false,
    pending_storage_key varchar(1024),
    active_site_id bigint,
    heartbeat_at datetime(6),
    created_at datetime(6) not null,
    finished_at datetime(6),
    version int not null default 0,
    constraint qw_import_job_site_fk foreign key (site_id) references qw_site (id) on delete cascade,
    constraint qw_import_job_user_fk foreign key (user_id) references qw_user_profile (id) on delete set null,
    index qw_import_job_state_idx (state, heartbeat_at),
    index qw_import_job_site_idx (site_id, created_at),
    unique key qw_import_job_active_uq (active_site_id),
    constraint qw_import_job_options_json check (json_valid(options)),
    constraint qw_import_job_counts_json check (json_valid(counts)),
    constraint qw_import_job_authors_json check (json_valid(authors)),
    constraint qw_import_job_problems_json check (json_valid(problems))
) engine=InnoDB default charset=utf8mb4 collate=utf8mb4_bin;

-- One row per object an import of a source created or matched: kind author (old_key the login), term
-- (<taxonomy>:<old term id>, or <taxonomy>:slug:<slug> without an id) or post (the old post id). A re-run of the same
-- source skips mapped objects. source is the export's base site URL; source_hash is its SHA-256 in lower-case hex,
-- which the unique key uses because a 2048-character text does not fit an index. data holds facts later steps need
-- (an attachment's old URLs), pending holds fix-ups still to do (a parent that came later in the file).
create table qw_import_map (
    id bigint not null auto_increment primary key,
    site_id bigint not null,
    source varchar(2048) not null,
    source_hash char(64) not null,
    kind varchar(10) not null,
    old_key varchar(255) not null,
    new_id bigint not null,
    job_id bigint,
    created boolean not null,
    data longtext,
    pending longtext,
    constraint qw_import_map_site_fk foreign key (site_id) references qw_site (id) on delete cascade,
    constraint qw_import_map_job_fk foreign key (job_id) references qw_import_job (id) on delete set null,
    unique key qw_import_map_uq (site_id, source_hash, kind, old_key),
    index qw_import_map_job_idx (job_id),
    constraint qw_import_map_data_json check (data is null or json_valid(data)),
    constraint qw_import_map_pending_json check (pending is null or json_valid(pending))
) engine=InnoDB default charset=utf8mb4 collate=utf8mb4_bin;
