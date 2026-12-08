// -----------------------------------------------------------------------------
// The POC's test scenarios - the same 26 as seed.ps1 / test-requests.http in "POC 1 DRL"
// (generated from POC 1 DRL/tools/seedgen/data.py and the seed business data).
//
// blockers = every seeded rule whose conditions match the scenario, in firing order
// (group order of the flow, then higher salience first). Each one writes its message; the LAST
// active one decides the final message. Switch ALL of them off and the request passes.
// A 422 scenario fails in a lookup before any rule runs - switching rules off does not change it.
// -----------------------------------------------------------------------------

export type FlowKey = 'transfer' | 'loan' | 'closure'

export interface Blocker {
  group: string
  rule: string
  salience: number
  message: string
}

export interface Scenario {
  id: string
  label: string
  flow: FlowKey
  flowCode: string
  /** VALID, HTTP 422, or the exact block message with every seeded rule active */
  expect: string
  /** what the scenario demonstrates */
  note: string
  body: Record<string, unknown>
  blockers: Blocker[]
}

export const SCENARIOS: Scenario[] = [
  { id: "T1", label: "blocked user", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "Blocked: user is blocked",
    note: "userBlock lookup (null for everyone else)",
    body: {"userId": "USER-002", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "200001", "currency": "BDT", "amount": 100},
    blockers: [
      { group: "SECURITY", rule: "Block blocked user", salience: 100, message: "Blocked: user is blocked" },
    ] },
  { id: "T2", label: "KYC not verified", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "Blocked: KYC not verified",
    note: "user lookup, shared field",
    body: {"userId": "USER-003", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "200001", "currency": "BDT", "amount": 100},
    blockers: [
      { group: "SECURITY", rule: "Block if KYC not verified", salience: 90, message: "Blocked: KYC not verified" },
    ] },
  { id: "T3", label: "over limit, debit-restricted", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "Blocked: amount exceeds limit on a debit-restricted BDT account",
    note: "field-to-field: amount > userLimit.limit",
    body: {"userId": "USER-001", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "100001", "currency": "BDT", "amount": 15000},
    blockers: [
      { group: "TRANSFER", rule: "Block over-limit debit-restricted BDT transaction", salience: 10, message: "Blocked: amount exceeds limit on a debit-restricted BDT account" },
    ] },
  { id: "T4", label: "within limit", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "VALID",
    note: "no rule matches",
    body: {"userId": "USER-001", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "100001", "currency": "BDT", "amount": 5000},
    blockers: [] },
  { id: "T5", label: "cross-border high value", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "Blocked: cross-border high-value transfer needs manual review",
    note: "several groups block; COMPLIANCE writes last",
    body: {"userId": "USER-001", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "200001", "currency": "USD", "amount": 150000, "country": "OTHER"},
    blockers: [
      { group: "TRANSFER", rule: "High-value or cross-border transfer", salience: 20, message: "Blocked: high-value agent transfer, or cross-border non-BDT transfer" },
      { group: "COMPLIANCE", rule: "Block USD above per-transaction cap", salience: 30, message: "Blocked: USD amount above the per-transaction cap" },
      { group: "COMPLIANCE", rule: "Block high-value cross-border non-BDT transfer", salience: 20, message: "Blocked: cross-border high-value transfer needs manual review" },
    ] },
  { id: "T6", label: "rapid agent transfers", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "Blocked: too many high-value agent transfers today",
    note: "VELOCITY overrides TRANSFER",
    body: {"userId": "USER-001", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "200001", "currency": "BDT", "amount": 60000, "channel": "AGENT", "country": "BD", "dailyTxnCount": 6},
    blockers: [
      { group: "TRANSFER", rule: "High-value or cross-border transfer", salience: 20, message: "Blocked: high-value agent transfer, or cross-border non-BDT transfer" },
      { group: "VELOCITY", rule: "Block rapid high-value agent transfers", salience: 20, message: "Blocked: too many high-value agent transfers today" },
    ] },
  { id: "T7", label: "unknown user -> fail fast", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "HTTP 422",
    note: "first failing lookup stops the request; rules never run",
    body: {"userId": "USER-999", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "200001", "currency": "BDT", "amount": 100},
    blockers: [] },
  { id: "T8", label: "USD above per-txn cap", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "Blocked: USD amount above the per-transaction cap",
    note: "4.2 no-arg lookup fxRates()",
    body: {"userId": "USER-001", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "200001", "currency": "USD", "amount": 2000, "channel": "ONLINE", "country": "BD"},
    blockers: [
      { group: "COMPLIANCE", rule: "Block USD above per-transaction cap", salience: 30, message: "Blocked: USD amount above the per-transaction cap" },
    ] },
  { id: "T9", label: "high risk score", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "Blocked: transfer risk score is HIGH",
    note: "4.2 riskProfile(GetProduct, userId->customerId, channel, amount)",
    body: {"userId": "USER-001", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "100001", "currency": "BDT", "amount": 120000, "channel": "AGENT", "country": "BD", "dailyTxnCount": 1},
    blockers: [
      { group: "TRANSFER", rule: "High-value or cross-border transfer", salience: 20, message: "Blocked: high-value agent transfer, or cross-border non-BDT transfer" },
      { group: "TRANSFER", rule: "Block over-limit debit-restricted BDT transaction", salience: 10, message: "Blocked: amount exceeds limit on a debit-restricted BDT account" },
      { group: "VELOCITY", rule: "Block high-risk transfer", salience: 30, message: "Blocked: transfer risk score is HIGH" },
    ] },
  { id: "T10", label: "remarks contain 'gift' (LIKE)", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "Blocked: gift transfers need a compliance review",
    note: "4.5.5 LIKE: remarks contain \"gift\"",
    body: {"userId": "USER-001", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "200001", "currency": "BDT", "amount": 500, "remarks": "Eid gift for Abba"},
    blockers: [
      { group: "COMPLIANCE", rule: "Block gift transfer", salience: 15, message: "Blocked: gift transfers need a compliance review" },
    ] },
  { id: "T11", label: "'GIFT' - LIKE is case-sensitive", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "VALID",
    note: "4.5.5 LIKE \"gift\" does not match \"GIFT\"",
    body: {"userId": "USER-001", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "200001", "currency": "BDT", "amount": 500, "remarks": "EID GIFT"},
    blockers: [] },
  { id: "T12", label: "agent, no invoice (NOT_LIKE)", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "Blocked: agent transfer remarks must contain an invoice number (INV-...)",
    note: "4.5.5 NOT_LIKE: remarks do not contain \"INV-\"",
    body: {"userId": "USER-001", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "200001", "currency": "BDT", "amount": 5000, "channel": "AGENT", "country": "BD", "remarks": "cash payment"},
    blockers: [
      { group: "COMPLIANCE", rule: "Agent transfer needs an invoice number", salience: 10, message: "Blocked: agent transfer remarks must contain an invoice number (INV-...)" },
    ] },
  { id: "T13", label: "agent with invoice", flow: "transfer", flowCode: "TRANSFER_TRANSACTION", expect: "VALID",
    note: "4.5.5 NOT_LIKE false: \"INV-\" is there; T6/T9 send no remarks -> null -> NOT_LIKE false too",
    body: {"userId": "USER-001", "transactionMode": "ONLINE", "debitCredit": "D", "sourceAccount": "200001", "currency": "BDT", "amount": 5000, "channel": "AGENT", "country": "BD", "remarks": "INV-2026-0042 shop"},
    blockers: [] },
  { id: "L1", label: "credit score below 600", flow: "loan", flowCode: "LOAN_APPLICATION", expect: "Blocked: credit score below 600",
    note: "customer lookup",
    body: {"userId": "USER-004", "amount": 50000, "tenureMonths": 12, "purpose": "Personal"},
    blockers: [
      { group: "LOAN", rule: "Block loan below credit-score threshold", salience: 10, message: "Blocked: credit score below 600" },
    ] },
  { id: "L2", label: "good score", flow: "loan", flowCode: "LOAN_APPLICATION", expect: "VALID",
    note: "no rule matches",
    body: {"userId": "USER-001", "amount": 50000, "tenureMonths": 12, "purpose": "Personal"},
    blockers: [] },
  { id: "L3", label: "loan above 5,000,000", flow: "loan", flowCode: "LOAN_APPLICATION", expect: "Blocked: loan amount above 5,000,000 needs a branch review",
    note: "loan = request data",
    body: {"userId": "USER-001", "amount": 6000000, "tenureMonths": 60, "purpose": "Home"},
    blockers: [
      { group: "LOAN", rule: "Block loan above 5,000,000", salience: 20, message: "Blocked: loan amount above 5,000,000 needs a branch review" },
    ] },
  { id: "L4", label: "no customer row -> fail fast", flow: "loan", flowCode: "LOAN_APPLICATION", expect: "HTTP 422",
    note: "customer lookup throws",
    body: {"userId": "USER-003", "amount": 50000, "tenureMonths": 12, "purpose": "Personal"},
    blockers: [] },
  { id: "L5", label: "EMI above 200,000", flow: "loan", flowCode: "LOAN_APPLICATION", expect: "Blocked: monthly installment above 200,000",
    note: "4.2 emi(amount, tenureMonths): values only",
    body: {"userId": "USER-001", "amount": 3000000, "tenureMonths": 12, "purpose": "Business"},
    blockers: [
      { group: "LOAN", rule: "Block EMI above 200,000", salience: 30, message: "Blocked: monthly installment above 200,000" },
    ] },
  { id: "L6", label: "no tenure -> null Integer", flow: "loan", flowCode: "LOAN_APPLICATION", expect: "VALID",
    note: "4.2 tenureMonths null is passed as null; emi() uses 12",
    body: {"userId": "USER-001", "amount": 100000, "purpose": "Personal"},
    blockers: [] },
  { id: "C1", label: "outstanding balance", flow: "closure", flowCode: "ACCOUNT_CLOSURE", expect: "Blocked: account has an outstanding balance",
    note: "account lookup",
    body: {"userId": "USER-001", "accountNo": "ACC-901", "reason": "Customer request"},
    blockers: [
      { group: "CLOSURE", rule: "Block closure with outstanding balance", salience: 10, message: "Blocked: account has an outstanding balance" },
    ] },
  { id: "C2", label: "zero balance", flow: "closure", flowCode: "ACCOUNT_CLOSURE", expect: "VALID",
    note: "no rule matches",
    body: {"userId": "USER-001", "accountNo": "ACC-900", "reason": "Customer request"},
    blockers: [] },
  { id: "C3", label: "early closure (provided value)", flow: "closure", flowCode: "ACCOUNT_CLOSURE", expect: "Blocked: early-closure charges must be paid first",
    note: "settlement passed in execute(request, Map)",
    body: {"userId": "USER-001", "accountNo": "ACC-900", "reason": "Customer request", "earlyClosure": true},
    blockers: [
      { group: "CLOSURE", rule: "Block closure with unpaid settlement charges", salience: 20, message: "Blocked: early-closure charges must be paid first" },
    ] },
  { id: "C4", label: "dormant account", flow: "closure", flowCode: "ACCOUNT_CLOSURE", expect: "Blocked: dormant account closure needs compliance review",
    note: "closure COMPLIANCE only (#flow guard)",
    body: {"userId": "USER-001", "accountNo": "ACC-902", "reason": "Customer request"},
    blockers: [
      { group: "COMPLIANCE", rule: "Closure compliance - dormant review", salience: 20, message: "Blocked: dormant account closure needs compliance review" },
    ] },
  { id: "C5", label: "frozen account", flow: "closure", flowCode: "ACCOUNT_CLOSURE", expect: "Blocked: a frozen account cannot be closed",
    note: "closure COMPLIANCE",
    body: {"userId": "USER-001", "accountNo": "ACC-903", "reason": "Customer request"},
    blockers: [
      { group: "COMPLIANCE", rule: "Closure compliance - frozen block", salience: 20, message: "Blocked: a frozen account cannot be closed" },
    ] },
  { id: "C6", label: "KYC not verified", flow: "closure", flowCode: "ACCOUNT_CLOSURE", expect: "Blocked: KYC not verified",
    note: "4.2 overload user(String), value mode",
    body: {"userId": "USER-003", "accountNo": "ACC-900", "reason": "Customer request"},
    blockers: [
      { group: "SECURITY", rule: "Block if KYC not verified", salience: 90, message: "Blocked: KYC not verified" },
    ] },
  { id: "C7", label: "unknown user -> fail fast", flow: "closure", flowCode: "ACCOUNT_CLOSURE", expect: "HTTP 422",
    note: "user(String) throws",
    body: {"userId": "USER-999", "accountNo": "ACC-900", "reason": "Customer request"},
    blockers: [] },
]
