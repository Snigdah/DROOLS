# Archive — not part of a fresh setup

Kept only for databases created before rule-engine 5.0.0 (the developer's own sentinel test DB).
A new team starts from `db/sentinel-oracle` and never needs anything here.

- `sentinel-oracle/` — old POC upgrade and add-on scripts (07, 08, 09, 10, D05, D06, `archive/`) and their logs.
  `10_upgrade_to_5_0_0.sql` renames an old schema to the `META_` / `DEFN_` names and drops `SOURCE_TYPE` / `FACT_TYPE`.
  Run from `db\sentinel-oracle`: `run_sql.bat ..\_archive\sentinel-oracle\10_upgrade_to_5_0_0.sql`
- `library-migrations/` — the library's old `V4_*` / `V5_0_0` migration scripts.
- `postgres/` — old PostgreSQL DDL (old table names); the PostgreSQL dev profile lets Hibernate create the tables.
