# rule-builder-ui

Standalone React prototype of the Visual Rule Builder for `com.leads:rule-engine` **4.5.6**
(the POC 1 DRL backend on `http://localhost:8080`). It manages **both engines** of the library:

| Engine | UI routes | Admin API | Tables | Business call |
|---|---|---|---|---|
| Rule Engine | `/rules`, `/flows`, `/test` | `/admin/...` | `RULE_*` | `ruleEngine.execute(...)` |
| Decision Engine | `/decision/rules`, `/decision/flows`, `/decision/test` | `/admin/decision/...` | `DECISION_*` | `Map<String, Object> result = decisionEngine.execute(...)` |

The sidebar has one section per engine. Every screen below exists for both; the URL decides the engine
(`src/engine.tsx`: route prefix, admin API, table names, result type). The one screen that differs is the
builder: the rule engine's rules block/allow, the decision engine's rules **return a value** (4.5.0, see below).
The decision engine needs `decision-engine.enabled: true` and the `DECISION_*` tables
(`POC 1 DRL/db/sentinel-oracle/decision_setup.bat`, D01-D05); otherwise its screens show "Decision Engine offline".

```bash
npm install      # once
npm run dev      # http://localhost:5173  (Vite proxies /admin and /api to :8080)
```

## Screens

| Screen | What it does | Backend |
|---|---|---|
| Rules | All rules, toggle / delete, open in the builder | `/admin/groups/{id}/rules`, `/admin/rules/{id}` |
| Rule Builder | Nested AND/OR condition tree, THEN / ELSE, live DRL preview (map form with the `#flow` guard) | `/admin/flows/{code}/fields`, `/admin/rules/preview` |
| Flows → flow | Groups (order, on/off, add/delete) | `/admin/flows`, `/admin/flows/{code}/groups` |
| Flows → flow → **Context sources** | `RULE_FLOW_LOOKUP` + `RULE_FLOW_LOOKUP_PARAM` (methods the engine calls and their parameters: each a DTO filled from the request by name, or one request property passed as it is — or none) and `RULE_FLOW_PROVIDED` (values the service passes in `execute(request, Map)`): list with every argument, add a lookup with an ordered parameter list (validated by the engine before saving), delete (409 while an active rule reads the key); shows whether each key is used or skipped | `/admin/flows/{code}/lookups`, `/admin/flows/{code}/provided`, `/admin/flows/{code}/required-data` |
| Flows → flow → **Field catalog** | Builder fields of the flow; flags a field whose context key has no lookup / provided row | `/admin/flows/{code}/fields`, `/admin/fields` |
| Test Console (rule engine) | The POC's 26 scenarios (same as `seed.ps1`, from `src/data/scenarios.ts`). For the picked scenario it lists **which rules block it** — switch all of them off and it passes — with each rule's live on/off state and the result expected with those states. **Run all 26 scenarios** sends every one and marks PASS/FAIL against that expectation | `/api/*/validate` |
| Decision Builder | Three steps. **1 Rule** (name, flow, group). **2 Returns**: the result keys as cards with their type; since 4.5.2 a key may have several rules but one **active** rule - a key with another active rule is greyed out for a new rule, and the card counts the switched-off rules. Editing a switched-off rule keeps it off (a banner says which rule is on). **3 Value**: *Direct value* (one value or formula, no conditions) or *IF / ELSE IF / ELSE* (branch cards: condition tree + value; ↑ ↓ ✕; ELSE switch, off = null). Values by key type: numbers as a **formula** (`application.monthlyIncome * 3 - 500`, field autocomplete, + − × ÷ ( ) and field buttons, read back in words, errors pointed out), text, a text field or (4.5.1) a **calculation** whose number is written as text, true / false / a field / a **condition** (BOOLEAN), or *No value* (null). Right side: **Try it** (sample values for the fields the rule reads → which branch fires → the result, highlighted on the branch), Plain English, JSON, the engine's DRL. A 409 (key taken meanwhile) or 400 (type mismatch, unknown field) is shown as is | `/admin/decision/flows/{code}/results`, `/admin/decision/flows/{code}/fields`, `/admin/decision/rules/preview` |
| Test Console (decision engine) | The 27 decision scenarios (same as `decision-test.ps1`, from `src/data/decisionScenarios.ts`): card issuance, cash withdrawal, deposit opening. Shows the **result map**: every key with the rule that computes it, its live on/off state (rule and group), which branch gave the value, the value expected now (null when the rule or its group is off) and, after a run, the value returned. **Run all 27 scenarios** compares every map (numbers to 4 decimals) | `/api/decisions/*` |

With maker-checker approval on (sentinel profile), rule and group changes answer `202` — the UI says
"Sent for approval" instead of "saved".

**Compare to another field (rule-engine 4.5.6).** The "compare to another field" box is offered on every field type,
listing only fields of the same kind: number with number, text/enum with text/enum, true/false with true/false (a 1/0
flag - `ALLOWED_VALUES` like `Yes (1), No (0)` - only with another 1/0 flag), and for LIKE / NOT_LIKE any text, enum or
number field. `> < >= <=` on a non-number field is flagged before saving. The library re-checks the real Java types on
save and answers 400 with a clear message (shown as is) if they still do not fit - see the library README §8.2.

**LIKE / NOT_LIKE (rule-engine 4.5.5).** A field whose `ALLOWED_OPS` lists `LIKE NOT_LIKE` offers them in the
operator list ("contains" / "does not contain"); the value is then always a free text (case-sensitive, no wildcards,
or, since 4.5.6, another field). The offline DRL preview, the Plain-English preview and the decision **Try it**
calculator follow the engine (a null field matches neither; a number is searched as plain digits). Examples:
Test Console T10-T13 (`transaction.remarks`: "Block gift transfer", "Agent transfer needs an invoice number") and the
decision key `terminalType` of CASH_WITHDRAWAL ("Terminal type": `terminalId LIKE "ATM"` / `LIKE "AGENT"`). The Test
Console's transfer form has a **Remarks** box.

`src/data/scenarios.ts` is generated from `POC 1 DRL/tools/seedgen/data.py` (the scenarios and the seeded
rules): a blocker is a rule whose conditions match the scenario's request with the seed business data.

`src/data/decisionScenarios.ts` is generated from `POC 1 DRL/tools/seedgen/decision_data.py`:
`python tools\seedgen\gen_decision_ui.py ..\rule-builder-ui\src\data\decisionScenarios.ts` (run in `POC 1 DRL`).

## Decision Builder (rule-engine 4.5.0)

A decision rule returns a value into one key of its flow (`DECISION_FLOW_RESULT`); each key is computed by one rule
at most (`DECISION_DEFINITION.RESULT_ID`, unique). The builder saves this `SOURCE_JSON`:

```json
{ "ruleName": "Approved limit", "flow": "CARD_ISSUANCE", "agendaGroup": "OFFER", "resultKey": "approvedLimit",
  "branches": [
    { "when":  { "type": "CONDITION", "field": "application.cardType", "operator": "==", "value": "DEBIT" },
      "value": { "type": "LITERAL", "value": 0 } },
    { "when":  { "type": "CONDITION", "field": "application.requestedLimit", "operator": "<=", "valueField": "cardOffer.maxLimit" },
      "value": { "type": "FIELD", "field": "application.requestedLimit" } } ],
  "otherwise": { "type": "OP", "op": "*", "left": { "type": "FIELD", "field": "cardOffer.maxLimit" },
                 "right": { "type": "LITERAL", "value": 0.5 } } }
```

- The first branch whose `when` holds gives the value; none holds → `otherwise`; no `otherwise` → `null`.
  No branches and only `otherwise` = a direct calculation.
- Values must fit the key's type: numbers for NUMBER / INTEGER / LONG / DOUBLE (INTEGER and LONG are rounded
  HALF_UP), text for STRING, true/false or a condition for BOOLEAN. `null` fits every key.
- A null operand, a missing field or a division by zero gives `null`, never an error.
- Old block/allow decision rules (4.4 and earlier) open with a banner: pick the key, build the branches, save.

Formulas are UI only: the formula box turns `a * 3 - 500` into the same `OP` / `FIELD` / `LITERAL` tree, so the saved
JSON and the library are unchanged. Usual precedence (× ÷ before + −), brackets, unary minus; `×`, `÷`, `−` and a lone
`x` between values are accepted too. The Try-it calculator mirrors the engine's rules (null guard, first branch wins,
null on a null operand or division by zero, INTEGER/LONG rounded HALF_UP) with JavaScript numbers.

Files: `components/DecisionRuleBuilder.tsx` (builder, Try it, preview), `components/ValueEditor.tsx` (value per key
type), `components/FormulaInput.tsx` (formula box), `lib/formula.ts` (parse / print formulas), `lib/decisionEval.ts`
(the calculator), `lib/decisionSpec.ts` (kinds, normalising, the client check).

Since rule-engine 4.5.2 a toggle that the engine refuses (e.g. switching on a second rule of one result key → 409) shows
the server's message in a red toast. The decision Test Console marks a key whose seeded rule is off while another
active rule computes it ("off · another rule is on") and does not compare that key.
