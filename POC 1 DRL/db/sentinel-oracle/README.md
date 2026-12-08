# Rule engine POC — Sentinel DB scripts (rule-engine 5.0.0)

Dummy objects for the POC in the **Sentinel** Oracle schema (`sentinel@192.168.20.77:1521/microcubepdb`).
Nothing here alters an existing Sentinel or `TREG_*` table — only new objects and rows (the clean-up
scripts delete approval rows of the POC's own functions only: 101022 rule engine, 101027 decision engine).

Table names follow the library: `META_` = tables the developer fills with a seed script (flows, field catalog,
lookups, lookup parameters, provided values, decision result keys); `DEFN_` = tables rule admins fill through the
Rule Builder and approval (groups, rules). Some names are longer than 30 characters: **Oracle 12.2 or later**.

## How to run a script

From CMD, in this folder. No SQL tool needed: `run_sql.bat` runs the script with `RunSql.java` and the
ojdbc11 jar from `%USERPROFILE%\.m2`, stops at the first error (rolling back), and writes `<script>.log`.

```bat
cd /d "D:\RULE_ENGINE_UPDATE\POC 1 DRL\db\sentinel-oracle"
run_sql.bat <script>.sql
```

Needs `JAVA_HOME` set to a JDK (11 or newer). Another DB: `set DB_URL=...`, `set DB_USERNAME=...`,
`set DB_PASSWORD=...` before `run_sql.bat`. Every script can also be pasted into a PL/SQL Developer
SQL window (or `@script.sql` in SQL*Plus) as `sentinel`.

## Which scripts, in which order

**Rule engine — new / empty schema** (run once):

```bat
run_sql.bat 01_create.sql
run_sql.bat 02_seed.sql
run_sql.bat 05_seed_rules.sql
```

**Decision engine — one command** (drops the decision objects if they exist, then creates and seeds them):

```bat
decision_reset.bat
```

On an empty schema `decision_setup.bat` alone is enough (it runs D01 → D04 and stops at the first failure).

**Back to the original rule set** (after testing in the UI / approvals):

```bat
run_sql.bat 90_clear_rules.sql
run_sql.bat 05_seed_rules.sql
```

Decision rules only: `run_sql.bat D90_decision_clear_rules.sql`, then `D03` and `D04`.

Restart the app after any script (or call `POST /admin/flows/reload`), then run from the POC folder
`powershell -ExecutionPolicy Bypass -File .\seed.ps1 -TestOnly` (expect `26 passed, 0 failed`) and
`powershell -ExecutionPolicy Bypass -File .\decision-test.ps1` (expect `27 passed`).

## Scripts

| Script | What it does |
|---|---|
| `01_create.sql` | Creates the 7 rule-engine tables (same as the library's `schema-oracle.sql`), the `RE_*` business tables and their sequences. Aborts if any name already exists. |
| `02_seed.sql` | Business rows for the `RE_*` tables (users, limits, products, customers, accounts) + one `META_FUNCTION_SELECTOR_MAP` row (101022). |
| `05_seed_rules.sql` | The full rule set on empty rule tables: 3 flows, 9 groups, 14 lookups with their parameter rows, 1 provided value, 18 catalog fields, 21 builder rules (incl. the LIKE / NOT_LIKE examples). Generated. |
| `90_clear_rules.sql` | Deletes all `META_RULE_* / DEFN_RULE_*` rows (and rule-engine approval rows, function 101022). Tables and `RE_*` data stay. |
| `99_drop.sql` | Removes everything the rule-engine part of the POC created (tables, sequences, approval rows of function 101022). |
| `D01_decision_create.sql` | Creates the 8 decision-engine tables and sequences (same as the library's `decision-schema-oracle.sql`). |
| `D02_decision_business_data.sql` | Accounts ACC-910/911/912 and the selector row of function 101027. |
| `D03_decision_seed_rules.sql` | 3 decision flows, 10 groups, 17 lookups, 1 provided value, 26 fields, 19 return-based rules. Generated. |
| `D04_decision_flow_result.sql` | The 19 result keys (`META_DECISION_FLOW_RESULT`). Generated. Safe to re-run. |
| `D90_decision_clear_rules.sql` | Deletes the decision rows (and approval rows of function 101027). Tables stay. |
| `D99_decision_drop.sql` | Removes everything the decision setup created. |
| `decision_setup.bat` / `decision_reset.bat` | Run D01 → D04 / D99 then D01 → D04. |
| `run_sql.bat` + `RunSql.java` | Runs one script from CMD. |

"Generated" = written by `tools/seedgen` (change the data there, not the SQL).

## Objects created (all removed by `99_drop.sql` / `D99_decision_drop.sql`)

**Rule engine tables:** `META_RULE_FLOW`, `DEFN_RULE_GROUP`, `DEFN_RULE_DEFINITION`, `META_RULE_FIELD_CATALOG`,
`META_RULE_FLOW_LOOKUP`, `META_RULE_FLOW_LOOKUP_PARAM`, `META_RULE_FLOW_PROVIDED`.

**Decision engine tables:** `META_DECISION_FLOW`, `DEFN_DECISION_GROUP`, `DEFN_DECISION_DEFINITION`,
`META_DECISION_FIELD_CATALOG`, `META_DECISION_FLOW_LOOKUP`, `META_DECISION_FLOW_LOOKUP_PARAM`,
`META_DECISION_FLOW_PROVIDED`, `META_DECISION_FLOW_RESULT`.

**Business tables:** `RE_USER`, `RE_USER_LIMIT`, `RE_PRODUCT`, `RE_USER_BLOCK`, `RE_CUSTOMER`, `RE_ACCOUNT`.

**Sequences:** one `<TABLE>_SEQ` per table above.

**Rows in existing tables:**
- `META_FUNCTION_SELECTOR_MAP`: `FUNCTION_ID = 101022` (selector `rule-engine`) and `101027` (decision engine).
- Written by changeboard while testing approvals, with `FUNCTION_ID` 101022 / 101027: `TREG_APPROVAL`,
  `TREG_APPROVAL_QUEUE`, `TREG_APPROVAL_TABLES`, `TREG_APPROVAL_TABLES_VAL`, `TREG_APPROVAL_TABLES_CLOB`;
  and `TREG_APPROVAL_DELETE_LOG` rows for the `DEFN_*` tables.

## Outside this DB schema (product owner removes these in Centrino)

| Item | Id |
|---|---|
| Workflow `ruleEngine` (1 level, role-based) | 40 |
| Workflow level detail | 54 |
| Role map (`rule-engine` role) | 73 |
| Function map (function 101022 -> workflow 40) | 541 |

Approver for approval tests: **saikat1** (role `rule-engine`). Maker: **afrida1**.
Rules inserted by these SQL scripts do not go through approval. To seed through the Admin API instead
(`seed.ps1` without `-TestOnly`), start the app with `set RULE_ENGINE_APPROVAL=false` first.
