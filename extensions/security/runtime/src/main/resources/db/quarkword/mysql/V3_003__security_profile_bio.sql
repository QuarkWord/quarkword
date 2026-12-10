-- The biography of a profile (WordPress's description), now written by imports: longtext, as WordPress's user meta
-- value, so a description longer than text's 65,535 bytes is stored whole.
alter table qw_user_profile modify bio longtext character set utf8mb4 collate utf8mb4_bin;
