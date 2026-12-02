# seedgen — one definition for the SQL seed, seed.ps1 and test-requests.http

`data.py` holds the POC's flows, lookups (with their parameters), provided values, catalog fields, builder
rules and test scenarios. Change it there, then regenerate from the POC folder (Python 3):

```bat
python tools\seedgen\gen_sql.py db\sentinel-oracle
python tools\seedgen\gen_ps1.py .
```

`gen_sql.py` writes `05_seed_rules.sql` (full seed) and `08_seed_4_2_0_additions.sql`; `gen_ps1.py` writes
`seed.ps1` and `test-requests.http`.

`gen_ui.py` writes the rule-builder-ui test-console scenarios (each with the rules that block it, checked
against the expected result):

```bat
python tools\seedgen\gen_ui.py ..\rule-builder-ui\src\data\scenarios.ts
```
