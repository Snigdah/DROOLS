# Drools Rule-Engine POC — `com.leads:rule-engine` 5.0.0 (3 rule-engine flows + 3 decision flows)

Spring Boot 3.5.10 + Java 21. A business service that consumes the sibling `RuleEngine_Library`
(**5.0.0**). It shows every way a service gets its rule context: **it doesn't build it** — the
library builds it from the database:

- `META_RULE_FLOW_LOOKUP` + `META_RULE_FLOW_LOOKUP_PARAM` — methods the library calls, with their parameters
- `META_RULE_FLOW_PROVIDED` — values the service passes itself

```java
RuleResult result = ruleEngine.execute(request);                                  // transfer, loan
RuleResult result = ruleEngine.execute(request, Map.of("settlement", quote));     // closure (+ provided value)
```

No context class, no `buildContext()`, no `requiredData()`.

## Quick start (Windows CMD, Oracle `sentinel` profile — the default)

Prerequisite: `JAVA_HOME` points to a JDK 21, Maven is on the `PATH`, rule-engine 5.0.0 is in Nexus.

**Table names.** Every library table starts with `META_` (seeded by the developer: flows, catalog, lookups,
parameters, provided values, decision result keys) or `DEFN_` (made by rule admins: groups, rules), e.g.
`META_RULE_FLOW`, `DEFN_RULE_GROUP`. Oracle 12.2 or later.

**Create the tables and load the data** — run once on the `sentinel` schema:

```bat
cd /d "D:\RULE_ENGINE_UPDATE\POC 1 DRL\db\sentinel-oracle"
run_sql.bat 01_create.sql
run_sql.bat 02_seed.sql
run_sql.bat 05_seed_rules.sql
decision_reset.bat
```

**Then start the app** (first CMD window, keep it open):

```bat
cd /d "D:\RULE_ENGINE_UPDATE\POC 1 DRL"
mvn -U clean spring-boot:run
```

**And run every scenario** (second CMD window, when the log says `Started DroolsTransactionPocApplication`):

```bat
cd /d "D:\RULE_ENGINE_UPDATE\POC 1 DRL"
powershell -ExecutionPolicy Bypass -File .\seed.ps1 -TestOnly
```

The script first lists each flow's context sources (method + parameters, provided values, which lookups
run), then runs the 26 scenarios and prints `PASS`/`FAIL` for each and `26 passed, 0 failed` at the end.
The same requests, one by one, are in `test-requests.http` (IntelliJ HTTP client).

Rule data got messy while testing? Put the original rule set back:

```bat
cd /d "D:\RULE_ENGINE_UPDATE\POC 1 DRL\db\sentinel-oracle"
run_sql.bat 90_clear_rules.sql
run_sql.bat 05_seed_rules.sql
```

then restart the app. Details of every script: `db/sentinel-oracle/README.md`.

## Flows

| Flow | Request | Groups (fire order) | Context keys |
|---|---|---|---|
| TRANSFER_TRANSACTION | `TransactionRequest` | SECURITY → TRANSFER → VELOCITY → COMPLIANCE | `transaction`, `userLimit`, `product`, `user`, `userBlock`, `riskProfile`, `fxRates` |
| LOAN_APPLICATION | `LoanRequest` | SECURITY → LOAN | `loan`, `customer`, `user`, `userBlock` (unused → skipped), `emi` |
| ACCOUNT_CLOSURE | `AccountCloseRequest` | SECURITY → CLOSURE → COMPLIANCE | `account`, `user`, **`settlement` (provided)** |

## Lookup methods (`com.example.droolspoc.lookup`) and their `META_RULE_FLOW_LOOKUP_PARAM` rows

`DTO` = `SOURCE_PROPERTY` empty: the library creates the DTO and copies same-named request properties.
`← x` = `SOURCE_PROPERTY x`: the library passes the request's `x` as it is.

| Key | Method | Parameters (position order) | Flow |
|---|---|---|---|
| `transaction` | `TransactionLookupService.transaction` | `Transaction` DTO (request data, returned as-is) | transfer |
| `userLimit` | `LimitLookupService.userLimit` | `GetUserLimit` DTO (userId, transactionMode) | transfer |
| `product` | `ProductLookupService.product` | `GetProduct` DTO (sourceAccount) | transfer |
| `user` | `UserLookupService.user` | `GetUser` DTO | transfer, loan |
| `userBlock` | `UserLookupService.userBlock` | `GetUser` DTO — same DTO, other method | transfer, loan |
| **`riskProfile`** | `RiskLookupService.riskProfile` | `GetProduct` DTO, `String customerId ← userId`, `String channel ← channel`, `BigDecimal amount ← amount` | transfer |
| **`fxRates`** | `FxRateLookupService.fxRates` | *(none — no parameter rows)* | transfer |
| `loan` | `LoanLookupService.loan` | `Loan` DTO (request data) | loan |
| `customer` | `CustomerLookupService.customer` | `GetCustomer` DTO | loan |
| **`emi`** | `EmiLookupService.emi` | `BigDecimal amount ← amount`, `Integer tenureMonths ← tenureMonths` | loan |
| `account` | `AccountLookupService.account` | `GetAccount` DTO | closure |
| **`user`** | `UserLookupService.user` *(overload)* | `String userId ← userId` | closure |

`settlement` is not looked up: `ClosureRuleService` computes a `SettlementQuote` (`SettlementService`)
and passes it. Its `META_RULE_FLOW_PROVIDED` row only declares the key and type — no method.

## Scenarios covered

| Feature | Where | Scenario |
|---|---|---|
| Several services and methods per flow, called in parallel | all flows | all |
| Request data reaches rules through a lookup that returns its DTO | `transaction`, `loan` | T3, L3 |
| One service, two methods, same DTO → `METHOD_NAME` picks the method | `user` / `userBlock` | T1, T2 |
| A DTO with two copied keys | `GetUserLimit` | T3 |
| A lookup returning `null` (not a failure — conditions on it are false) | `userBlock` | T2–T9 |
| The same lookup registered in several flows | `user` | T2, C6 |
| A lookup no active rule reads is skipped (`rule-engine.lookups.skip-unused`) | loan `userBlock` | seed.ps1 header |
| A provided value: `execute(request, Map)` | closure `settlement` | C3 |
| A failing lookup stops the request (fail fast, original exception → HTTP 422) | `user`, `customer` | T7, L4, C7 |
| Field-to-field compare | `amount > userLimit.limit`, `amount > fxRates.usdCapPerTxn` | T3, T8 |
| Same group code in two flows (COMPLIANCE) never cross-fires (`#flow` guard) | transfer, closure | T5, C4 |
| DTO + single values mixed in one method | `riskProfile` | T9 |
| Parameter name ≠ request property (`customerId ← userId`) | `riskProfile` | T9 |
| Single values only, no DTO | `emi` | L5 |
| A `null` request value passed to an `Integer` parameter | `emi` (`tenureMonths`) | L6 |
| No-argument method | `fxRates` | T8 |
| Overloaded method, chosen by `PARAM_TYPE` | `user(GetUser)` / `user(String)` | C6, C7 |
| `LIKE` = contains (case-sensitive, no wildcards) | "Block gift transfer": `transaction.remarks LIKE "gift"` | T10, T11 |
| `NOT_LIKE` = does not contain; null remarks fire neither | "Agent transfer needs an invoice number": `channel == AGENT AND remarks NOT_LIKE "INV-"` | T12, T13 (T6, T9: no remarks) |

21 builder rules (`db/sentinel-oracle/05_seed_rules.sql`).

## Test personas

| user | kyc | blocked | credit | limit |
|---|---|---|---|---|
| USER-001 | yes | no | 700 | 10,000 |
| USER-002 | yes | **yes** | 700 | 10,000 |
| USER-003 | **no** | no | — (no customer row) | 10,000 |
| USER-004 | yes | no | **550** | 10,000 |

Accounts: `100001` debit-restricted, `200001` not. Closure: `ACC-900` zero, `ACC-901` balance,
`ACC-902` dormant, `ACC-903` frozen. `"earlyClosure": true` adds a 500 BDT settlement charge.
Risk score: AGENT +40, ONLINE +20, debit-restricted +30, amount ≥ 100,000 +30 (HIGH ≥ 90).
EMI: amount × (1 + 10% × years) ÷ months (12 months when `tenureMonths` is empty).
USD cap per transfer: 1,000 (`poc.fx.usd-cap-per-txn` in `application.yml`).

## Run on PostgreSQL (dev)

```bat
set SPRING_PROFILES_ACTIVE=default
mvn -U clean spring-boot:run
```

`application.yml` points at `localhost:5432/ruleengine` with `ddl-auto=update`. After the first start,
load `db/business-data.sql` with psql, then seed and test through the Admin API:

```bat
powershell -ExecutionPolicy Bypass -File .\seed.ps1 -Test
```

## How the pieces fit

```
Controller -> XRuleService -> ruleEngine.execute(request[, provided])
                                  |  library: request class -> flow
                                  |  runs the lookups the active rules read, in parallel
                                  |  (arguments built from META_RULE_FLOW_LOOKUP_PARAM)
                                  |  fires the flow's groups in order
                                  v
                              RuleResult (valid, permissionDenied, message) -> response DTO
```

At startup the library resolves every lookup row (class, exact method signature, bean, how each argument
is built) and every provided row, and regenerates every builder rule; a bad row or a rule reading an
unknown key stops startup with a list of the problems.

## Tests

`mvn test` — `TransactionRuleServiceTest` (services with a mocked engine), `TransactionControllerTest`
(`@WebMvcTest`). Rule behaviour itself: `seed.ps1 -TestOnly` against the running app.

## Decision engine flows (`decisionEngine.execute()`, return-based rules)

Three more flows run on the second engine of the library (`META_DECISION_* / DEFN_DECISION_*` tables, admin API `/admin/decision/...`).
Code: `com.example.droolspoc.decision` (dto, model, lookup, service, controller). Enabled in `application.yml`
with `decision-engine.enabled: true`; maker-checker for decisions is on in the sentinel profile like the rule
engine's (`DECISION_ENGINE_APPROVAL=false` switches it off) (function id 101027, checker path `/decision-engine`).

A decision rule computes the value of ONE result key of its flow (`META_DECISION_FLOW_RESULT`) with
if / else-if / else branches or a direct calculation; there is no block/allow. Each endpoint returns the flow's
result map, e.g. `{"approved":true,"cardTier":"PLATINUM","approvedLimit":500000,...}`; a key no rule gave a value
to is `null`.

| Endpoint (POST) | Flow | Result keys (rule that computes each) | Engine features shown |
|---|---|---|---|
| `/api/decisions/card-issuance` | CARD_ISSUANCE | `cardTier` STRING (if CREDIT then FIELD `cardOffer.tier` else "CLASSIC") · `approvedLimit` NUMBER (if/else-if/else, FIELD values) · `annualFee` NUMBER (3 branches + otherwise) · `approved` BOOLEAN (CONDITION value, nested AND/OR) · `scoreGap` INTEGER (`score - 650`, no otherwise -> null for debit) · `rejectReason` STRING (else-if chain, no otherwise) | null-returning lookup (credit score), two-value lookup `offer(cardType, monthlyIncome)`, field-to-field compare |
| `/api/decisions/cash-withdrawal` | CASH_WITHDRAWAL | `approved` BOOLEAN (blocked -> false, otherwise CONDITION) · `reason` STRING (6 branches) · `maxAmount` NUMBER · `remainingWithdrawals` INTEGER (`5 - countToday`) · `fee` NUMBER (`amount * 0.005` for AGENT) · `balanceAfter` NUMBER (`balance - amount`) · `terminalType` STRING (`terminalId LIKE "ATM"` -> "ATM machine", `LIKE "AGENT"` -> "Agent point", else "Branch counter") | provided value `vault`, lookup returning null (`userBlock`), unused lookup skipped (`customer`) |
| `/api/decisions/deposit-opening` | DEPOSIT_OPENING | `approved` BOOLEAN · `reason` STRING (7 branches) · `interestRate` DOUBLE (`rate - 0.5` / `rate + 0.25` / rate) · `maturityAmount` NUMBER (`amount + amount * rate * tenure / 1200`, nested OP) · `productCode` STRING · `tenureDays` LONG (`tenure * 30`) | overloads in value mode, DTO + value, no-argument lookup, null-safe path `holder.riskBand!.level` |

19 rules, 19 result keys - every key has exactly one rule, every data type is used.

Each decision service reads the result map into a typed object with the library's `DecisionResults`
(`CardDecisionResult`, `CashWithdrawalDecisionResult`, `DepositDecisionResult` in `decision/dto`) and still returns
the map itself:

```java
Map<String, Object> out = decisionEngine.execute(request);
CardDecisionResult result = DecisionResults.fill(out, new CardDecisionResult());   // or DecisionResults.to(out, CardDecisionResult.class)
```

A STRING key also takes a number (a calculation, a numeric field) - written as plain text.
A key may have several rules, but only ONE active (e.g. "Annual fee" and a switched-off "Annual fee v2");
saving a second active rule or switching it on while the other is on gives 409, also on the final approval.

### One-command setup (Windows CMD, Oracle)

```
cd /d "D:\RULE_ENGINE_UPDATE\POC 1 DRL\db\sentinel-oracle" && decision_reset.bat
```

`decision_reset.bat` drops every decision object (`D99`) and runs `decision_setup.bat`, which runs
`D01_decision_create.sql` (8 tables + sequences), `D02_decision_business_data.sql` (accounts ACC-910/911/912,
selector row 101027), `D03_decision_seed_rules.sql` (3 flows, 10 groups, 17 lookups, 1 provided, 26 fields,
19 return-based rules) and `D04_decision_flow_result.sql` (19 result keys), stopping at the first failure.
On an empty schema `decision_setup.bat` alone is enough.
Only rules: `run_sql.bat D90_decision_clear_rules.sql`, then D03 and D04. `RESULT_ID` is filled by the library
from each rule's `resultKey` at startup.

### Run and test

1. Library: rule-engine 5.0.0 installed/deployed (`mvn clean install` in `RuleEngine_Library`).
2. POC: `mvn -U clean spring-boot:run`.
3. `powershell -ExecutionPolicy Bypass -File .\decision-test.ps1` - prints each flow's lookups / provided /
   required data and result keys (with the rule that computes each), then runs 27 scenarios (D1-D8 card,
   W1-W10 withdrawal, F1-F9 deposit) comparing the whole result map; expect 27 passed.
   Single requests: `decision-requests.http`.

Seed SQL (D03, D04), test script and .http file are generated by `tools/seedgen/gen_decision.py` from
`decision_data.py`, which simulates every scenario with the engine's semantics and checks hand-computed values
before writing. The decision seed is Oracle-only.
