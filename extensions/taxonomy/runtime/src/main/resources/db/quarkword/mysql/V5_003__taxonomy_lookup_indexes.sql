-- Indexes for the lookups of a term by text, which an import makes once or twice for every term it brings.
-- qw_term_lower_name_idx answers "which terms hold this name, ignoring case": with the taxonomy for term_exists and
-- the duplicate-name check of a new term, without it for the unique-slug rule, which looks in every taxonomy of the
-- site; that is why the name comes before the taxonomy. Its second part is a functional key part: the queries compare
-- lower(name), exactly as written here. qw_term_site_slug_idx answers "does any taxonomy of the site hold this slug",
-- which the unique-slug rule asks.
create index qw_term_lower_name_idx on qw_term (site_id, (lower(name)), taxonomy);
create index qw_term_site_slug_idx on qw_term (site_id, slug);
