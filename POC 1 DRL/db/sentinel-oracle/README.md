# Rule engine POC — Sentinel DB scripts (rule-engine 4.2.0)

Dummy objects for the POC in the **Sentinel** Oracle schema (`sentinel@192.168.20.77:1521/microcubepdb`).
Nothing here alters an existing Sentinel or `TREG_*` table — only new objects and rows (the clean-up
scripts delete approval rows of function 101022 only).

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

**This DB today (4.1 POC already installed)** — run once, then start the app on 4.2.0:

```bat
run_sql.bat 07_upgrade_to_4_2_0.sql
run_sql.bat 08_seed_4_2_0_additions.sql
```

**Fresh install (no POC objects yet)**:

```bat
run_sql.bat 01_create.sql
run_sql.bat 02_seed.sql
run_sql.bat 05_seed_rules.sql
```

**Back to the original rule set** (after testing in the UI / approvals):

```bat
run_sql.bat 90_clear_rules.sql
run_sql.bat 05_seed_rules.sql
```

Restart the app after any script (or call `POST /admin/flows/reload`), then run
`powershell -ExecutionPolicy Bypass -File ..\..\seed.ps1 -TestOnly` — it should end with `26 passed, 0 failed`.

## Scripts

| Script | What it does |
|---|---|
| `01_create.sql` | Fresh install: creates the 7 rule tables (incl. `RULE_FLOW_LOOKUP_PARAM`), the `RE_*` business tables and their sequences. Aborts if any name already exists. |
| `02_seed.sql` | Business rows for the `RE_*` tables (users, limits, products, customers, accounts) + one `META_FUNCTION_SELECTOR_MAP` row (101022). |
| `05_seed_rules.sql` | The full rule set on empty rule tables: 3 flows, 9 groups, 14 lookups with their parameter rows, 1 provided value, 18 catalog fields, 21 builder rules (incl. the 4.5.5 LIKE example). |
| `07_upgrade_to_4_2_0.sql` | 4.1 → 4.2 schema: creates `RULE_FLOW_LOOKUP_PARAM`, turns every lookup's `PARAM_DTO` into one parameter row, drops `PARAM_DTO`. Existing lookups behave as before. |
| `08_seed_4_2_0_additions.sql` | Adds the 4.2 scenarios to an existing 4.1 rule set: `riskProfile`, `fxRates`, `emi` lookups, closure `user` switched to `user(String)`, 3 fields, 3 rules. |
| `09_seed_4_5_5_like.sql` | 4.5.5 LIKE / NOT_LIKE example on an existing seed: field `transaction.remarks` (`== != LIKE NOT_LIKE`) and rules "Block gift transfer", "Agent transfer needs an invoice number". Only adds what is missing (safe to re-run). Needs the POC on rule-engine 4.5.5. |
| `D06_decision_like_4_5_5.sql` | 4.5.5 LIKE example on an existing decision seed: field `withdrawal.terminalId`, result key `terminalType`, rule "Terminal type". Safe to re-run. |
| `90_clear_rules.sql` | Deletes all `RULE_*` rows (and rule-engine approval rows, function 101022). Tables and `RE_*` data stay. |
| `99_drop.sql` | Removes everything the POC created (tables, sequences, backups, approval rows of function 101022). |
| `run_sql.bat` + `RunSql.java` | Runs one script from CMD. |
| `archive/` | Older upgrade path (3.0.2 → 4.0 → 4.1) and its logs. Not needed for a 4.2 install. |

## Objects created (all removed by `99_drop.sql`)

**Tables:** `RULE_FLOW`, `RULE_GROUP`, `RULE_DEFINITION`, `RULE_FIELD_CATALOG`, `RULE_FLOW_LOOKUP`,
`RULE_FLOW_LOOKUP_PARAM`, `RULE_FLOW_PROVIDED`, `RULE_*_BAK302` (only if the archived 04 script ran),
`RE_USER`, `RE_USER_LIMIT`, `RE_PRODUCT`, `RE_USER_BLOCK`, `RE_CUSTOMER`, `RE_ACCOUNT`.

**Sequences:** `RULE_FLOW_SEQ`, `RULE_GROUP_SEQ`, `RULE_DEFINITION_SEQ`, `RULE_FIELD_CATALOG_SEQ`,
`RULE_FLOW_LOOKUP_SEQ`, `RULE_FLOW_LOOKUP_PARAM_SEQ`, `RULE_FLOW_PROVIDED_SEQ`, `RE_USER_SEQ`,
`RE_USER_LIMIT_SEQ`, `RE_PRODUCT_SEQ`, `RE_USER_BLOCK_SEQ`, `RE_CUSTOMER_SEQ`, `RE_ACCOUNT_SEQ`.

**Rows in existing tables:**
- `META_FUNCTION_SELECTOR_MAP`: `FUNCTION_ID = 101022` (selector `rule-engine`).
- Written by changeboard while testing approvals, all with `FUNCTION_ID = 101022`: `TREG_APPROVAL`,
  `TREG_APPROVAL_QUEUE`, `TREG_APPROVAL_TABLES`, `TREG_APPROVAL_TABLES_VAL`, `TREG_APPROVAL_TABLES_CLOB`;
  and `TREG_APPROVAL_DELETE_LOG` rows for `RULE_GROUP` / `RULE_DEFINITION`.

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
