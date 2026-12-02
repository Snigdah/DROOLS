# rule-builder-ui

Standalone React prototype of the Visual Rule Builder for `com.leads:rule-engine` **4.2.0**
(the POC 1 DRL backend on `http://localhost:8080`).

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
| Test Console | The POC's 22 scenarios (same as `seed.ps1`, from `src/data/scenarios.ts`). For the picked scenario it lists **which rules block it** — switch all of them off and it passes — with each rule's live on/off state and the result expected with those states. **Run all 22 scenarios** sends every one and marks PASS/FAIL against that expectation | `/api/*/validate` |

With maker-checker approval on (sentinel profile), rule and group changes answer `202` — the UI says
"Sent for approval" instead of "saved".

`src/data/scenarios.ts` is generated from `POC 1 DRL/tools/seedgen/data.py` (the scenarios and the seeded
rules): a blocker is a rule whose conditions match the scenario's request with the seed business data.
