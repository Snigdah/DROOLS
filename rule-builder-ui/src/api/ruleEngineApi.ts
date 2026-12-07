// Thin typed API client for the rule-engine backend (com.leads:rule-engine 4.5.0).
// Two engines, same admin endpoints: createAdminApi('/admin') = rule engine (RULE_* tables),
// createAdminApi('/admin/decision') = decision engine (DECISION_* tables).
// The library builds each flow's rule context itself from RULE_FLOW_LOOKUP (methods it calls)
// and RULE_FLOW_PROVIDED (values the business service passes in execute(request, Map)).
// Dev calls go through the Vite proxy (vite.config.ts) to http://localhost:8080,
// so relative paths work with no CORS setup.

// ---- recursive condition tree (matches leads.ruleengine.core.dto) ----
export type Decision = 'block' | 'allow'
export type GroupOp = 'AND' | 'OR'

/** A single field comparison, e.g. transaction.amount > 5000. */
export interface ConditionLeaf {
  type: 'CONDITION'
  field: string
  operator: string
  value?: string | number | boolean
  valueField?: string
}

/** An AND/OR over child nodes (leaves and/or nested groups). */
export interface ConditionGroup {
  type: 'GROUP'
  operator: GroupOp
  children: ConditionNode[]
}

export type ConditionNode = ConditionGroup | ConditionLeaf

export const isGroup = (n: ConditionNode): n is ConditionGroup => n.type === 'GROUP'
export const isLeaf = (n: ConditionNode): n is ConditionLeaf => n.type === 'CONDITION'

export interface Outcome {
  decision: Decision
  message?: string
}

/** The shape the builder saves as SOURCE_JSON and sends to /admin/rules/preview. */
export interface BuilderRuleSpec {
  ruleName?: string
  flow: string           // flowCode (routing / fact-type resolution for preview)
  agendaGroup: string    // group code
  salience?: number
  conditionTree: ConditionNode
  then: Outcome
  otherwise?: Outcome
}

// ---- decision rules (rule-engine 4.5.0, /admin/decision): return-based --------------------------------
// A decision rule computes the value of ONE result key of its flow (DECISION_FLOW_RESULT). The value comes from
// an if / else-if / else chain: the first branch whose `when` holds gives it; otherwise `otherwise`; else null.

/** DECISION_FLOW_RESULT.DATA_TYPE */
export type ResultDataType = 'NUMBER' | 'INTEGER' | 'LONG' | 'DOUBLE' | 'STRING' | 'BOOLEAN'

/** A fixed number, text, true/false - or null. */
export interface LiteralValue { type: 'LITERAL'; value: string | number | boolean | null }
/** A catalog field read from the rule context. */
export interface FieldValue { type: 'FIELD'; field: string }
/** left (+ - * /) right; nesting is the brackets. Null operand or division by zero -> null. */
export interface OperationValue { type: 'OP'; op: ArithOp; left: ValueNode; right: ValueNode }
/** true when the condition holds, else false (BOOLEAN keys only). */
export interface ConditionValue { type: 'CONDITION'; condition: ConditionNode }
export type ArithOp = '+' | '-' | '*' | '/'
export type ValueNode = LiteralValue | FieldValue | OperationValue | ConditionValue

export interface DecisionBranch { when: ConditionNode; value: ValueNode }

/** SOURCE_JSON of a decision rule (leads.ruleengine.decision.dto.BuilderRuleSpec, 4.5.0). */
export interface DecisionRuleSpec {
  ruleName?: string
  flow: string
  agendaGroup: string
  resultKey: string
  branches: DecisionBranch[]
  otherwise?: ValueNode
}

/** GET /admin/decision/flows/{flowCode}/results item: one result key, and the rule that computes it. */
export interface ResultView {
  id: number
  flowCode: string
  resultKey: string
  dataType: ResultDataType | string
  javaType: string | null
  ruleId: number | null      // the ACTIVE rule of this key; null = no active rule (free for a new rule)
  ruleName: string | null
  inactiveRules?: { id: number; name: string }[]   // 4.5.2: switched-off rules of this key (any number)
}

/** What a decision flow returns: every result key of the flow, null when no value was computed. */
export type DecisionMap = Record<string, unknown>

// ---- backend view models ----

/** GET /admin/flows/{flowCode}/groups item, and FlowView.groups item. */
export interface GroupView {
  id: number
  groupCode: string
  orderNo: number
  shared: boolean      // flow_id NULL (COMMON) = runs for every flow
  active: boolean
}

/** GET /admin/flows item. */
export interface FlowView {
  id: number
  flowCode: string
  requestClass: string | null   // routing key: execute(request) looks up request.getClass().getName()
  factType: string | null       // not read since 4.0 (kept nullable for old rows)
  label: string | null
  active: boolean
  groups: GroupView[]  // shared groups first, then the flow's own, in order
}

/** GET /admin/groups/{groupId}/rules item, and the body returned on save. */
export interface RuleView {
  id: number
  groupId: number
  groupCode: string
  flowCode: string | null   // null for a rule in the shared COMMON group
  ruleName: string
  sourceType: 'BUILDER' | 'DRL'
  active: boolean
  version: number
  sourceJson: string | null
  drlText: string
  resultId?: number | null  // decision engine 4.5.0: the DECISION_FLOW_RESULT row the rule computes
}

/** POST /admin/groups/{groupId}/rules  ·  PUT /admin/rules/{id} */
export interface RuleDefinitionRequest {
  ruleName: string
  sourceType: 'BUILDER' | 'DRL'
  sourceJson?: string
  drl?: string
  createdBy?: string
}

export interface RulePreviewResponse {
  drl: string | null
  valid: boolean
  error: string | null
}

/** GET /admin/flows/{flowCode}/fields item (RuleFieldCatalog). */
export interface FieldCatalogRow {
  id: number
  flow: { flowCode: string } | null   // null = shared field (every flow)
  fieldKey: string
  label: string
  dataType: 'NUMBER' | 'ENUM' | 'BOOLEAN' | 'STRING'
  drlPath: string        // first segment = a context key (TARGET_NAME), e.g. userLimit!.limit
  allowedOps: string
  allowedValues: string | null
}

/** POST /admin/fields */
export interface FieldRequest {
  flowCode?: string | null   // empty = shared field
  fieldKey: string
  label: string
  dataType: FieldCatalogRow['dataType']
  drlPath: string
  allowedOps: string
  allowedValues?: string | null
}

/**
 * One parameter of a lookup method (RULE_FLOW_LOOKUP_PARAM, rule-engine 4.2).
 *   mode DTO   - sourceProperty null: the engine creates paramType and copies same-named request properties
 *   mode VALUE - sourceProperty set:  the engine passes that request property as it is
 */
export interface LookupParamView {
  position: number                // 1..n, declaration order
  paramType: string               // FQN or primitive name, exactly as declared
  sourceProperty: string | null
  mode: 'DTO' | 'VALUE'
  readProperties: string[]        // request properties this argument reads (empty when unresolved)
}

/** GET /admin/flows/{flowCode}/lookups item (RULE_FLOW_LOOKUP + its parameters + what the registry resolved). */
export interface LookupView {
  id: number
  flowCode: string
  serviceClass: string
  methodName: string
  targetName: string
  params: LookupParamView[]       // empty = no-argument method
  valueType: string | null        // the method's return type; null = row not resolved
  copiedProperties: string[]      // every request property the call reads, over all parameters
  warnings: string[]
}

/** One parameter of POST /admin/flows/{flowCode}/lookups - its position is its index in the list. */
export interface LookupParamRequest {
  paramType: string
  sourceProperty?: string | null  // set = value mode; omitted/empty = DTO mode
}

/** POST /admin/flows/{flowCode}/lookups */
export interface LookupRequest {
  serviceClass: string
  methodName: string
  targetName: string
  params: LookupParamRequest[]    // method parameters in order; [] = no-argument method
}

/** GET /admin/flows/{flowCode}/provided item (RULE_FLOW_PROVIDED). */
export interface ProvidedView {
  id: number
  flowCode: string
  targetName: string
  providedType: string
  resolved: boolean
}

/** POST /admin/flows/{flowCode}/provided */
export interface ProvidedRequest {
  targetName: string
  providedType: string
}

/** GET /admin/flows/{flowCode}/required-data — which context keys the active rules read. */
export interface RequiredDataView {
  flowCode: string
  roots: string[]        // keys read by active rules (meaningful when complete)
  fields: string[]
  knownRoots: string[]   // every key of the flow (lookups + provided)
  complete: boolean      // false = some rule could not be analysed -> every lookup runs
}

/** 202 body when maker-checker approval is on: the change waits for a checker. */
export interface ApprovalSubmission {
  setId: number
  status: string
  action: string
  target: string
  targetId: number | null
  message: string
}

export const isApprovalSubmission = (x: unknown): x is ApprovalSubmission =>
  !!x && typeof x === 'object' && 'setId' in x && 'status' in x

// ----- business "test" endpoints (POC services) -----
export interface ValidateResult {
  valid: boolean
  permissionDenied: boolean
  message: string | null
}
export interface TransactionTest {
  userId: string
  transactionMode: string
  debitCredit: string
  sourceAccount: string
  currency: string
  amount: number
  channel?: string
  country?: string
  dailyTxnCount?: number
  destinationAccount?: string
  remarks?: string
}
export interface LoanTest {
  userId: string
  amount: number
  tenureMonths?: number
  purpose?: string
}
export interface ClosureTest {
  userId: string
  accountNo: string
  reason?: string
  earlyClosure?: boolean   // the closure service turns this into the provided `settlement` value
}

// ----- decision engine "test" endpoints (POC 1 DRL, /api/decisions/*) -----
export interface CardIssuanceTest {
  userId: string
  accountNo: string
  cardType: string          // DEBIT | CREDIT
  requestedLimit: number
  monthlyIncome: number
  deliveryChannel?: string
}
export interface CashWithdrawalTest {
  userId: string
  accountNo: string
  amount: number
  channel: string           // ATM | AGENT | BRANCH
  terminalId: string        // the service turns it into the provided `vault` value
}
export interface DepositOpeningTest {
  userId: string
  sourceAccountNo: string
  amount: number
  tenureMonths?: number
  depositType: string       // FIXED | DPS
  nomineeName?: string
}

const JSON_HEADERS = { 'Content-Type': 'application/json' }

/** A non-2xx response: the server's message plus the HTTP status (e.g. 422 from a failing lookup). */
export class ApiError extends Error {
  readonly status: number
  constructor(message: string, status: number) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

async function handle<T>(res: Response): Promise<T> {
  if (!res.ok) {
    const text = await res.text().catch(() => '')
    let msg = text
    try { const j = JSON.parse(text); msg = (j.message || j.error || text) as string } catch { /* plain text */ }
    throw new ApiError(msg || `${res.status} ${res.statusText}`, res.status)
  }
  if (res.status === 204) return undefined as T
  const ct = res.headers.get('content-type') || ''
  return (ct.includes('application/json') ? res.json() : res.text()) as Promise<T>
}

const enc = encodeURIComponent

/**
 * Admin API of one engine. Both engines of the library expose the same endpoints:
 *   rule engine     -> /admin/...           (RULE_* tables)
 *   decision engine -> /admin/decision/...  (DECISION_* tables; return-based rules since 4.5.0)
 */
export function createAdminApi(admin: string) {
  return {
    // --- flows ---
    listFlows: () => fetch(`${admin}/flows`).then(r => handle<FlowView[]>(r)),
    upsertFlow: (body: { flowCode: string; requestClass?: string | null; label?: string | null; groups?: string[] }) =>
      fetch(`${admin}/flows`, { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(body) })
        .then(r => handle<FlowView>(r)),
    setFlowActive: (flowCode: string, active: boolean) =>
      fetch(`${admin}/flows/${enc(flowCode)}/active`, { method: 'PUT', headers: JSON_HEADERS, body: JSON.stringify({ active }) })
        .then(r => handle<FlowView>(r)),
    deleteFlow: (flowCode: string, force = false) =>
      fetch(`${admin}/flows/${enc(flowCode)}${force ? '?force=true' : ''}`, { method: 'DELETE' }).then(r => handle<void>(r)),
    /** Full refresh after direct DB edits: lookups -> regenerate builder DRL -> required data -> routing -> rule base. */
    reloadAll: () => fetch(`${admin}/flows/reload`, { method: 'POST' }).then(r => handle<void>(r)),
    requiredData: (flowCode: string) =>
      fetch(`${admin}/flows/${enc(flowCode)}/required-data`).then(r => handle<RequiredDataView>(r)),

    // --- context sources: RULE_FLOW_LOOKUP / RULE_FLOW_PROVIDED ---
    lookups: (flowCode: string) =>
      fetch(`${admin}/flows/${enc(flowCode)}/lookups`).then(r => handle<LookupView[]>(r)),
    addLookup: (flowCode: string, body: LookupRequest) =>
      fetch(`${admin}/flows/${enc(flowCode)}/lookups`, { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(body) })
        .then(r => handle<LookupView>(r)),
    deleteLookup: (id: number) =>
      fetch(`${admin}/lookups/${id}`, { method: 'DELETE' }).then(r => handle<void>(r)),
    provided: (flowCode: string) =>
      fetch(`${admin}/flows/${enc(flowCode)}/provided`).then(r => handle<ProvidedView[]>(r)),
    addProvided: (flowCode: string, body: ProvidedRequest) =>
      fetch(`${admin}/flows/${enc(flowCode)}/provided`, { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(body) })
        .then(r => handle<ProvidedView>(r)),
    deleteProvided: (id: number) =>
      fetch(`${admin}/provided/${id}`, { method: 'DELETE' }).then(r => handle<void>(r)),

    // --- groups ---
    groupsOfFlow: (flowCode: string) =>
      fetch(`${admin}/flows/${enc(flowCode)}/groups`).then(r => handle<GroupView[]>(r)),
    addGroup: (flowCode: string, groupCode: string, orderNo?: number) =>
      fetch(`${admin}/flows/${enc(flowCode)}/groups`, { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ groupCode, orderNo }) })
        .then(r => handle<GroupView | ApprovalSubmission>(r)),
    addSharedGroup: (groupCode: string, orderNo?: number) =>
      fetch(`${admin}/groups/shared`, { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify({ groupCode, orderNo }) })
        .then(r => handle<GroupView>(r)),
    reorderGroups: (flowCode: string, groupIds: number[]) =>
      fetch(`${admin}/flows/${enc(flowCode)}/groups/order`, { method: 'PUT', headers: JSON_HEADERS, body: JSON.stringify({ groupIds }) })
        .then(r => handle<void>(r)),
    setGroupActive: (groupId: number, active: boolean) =>
      fetch(`${admin}/groups/${groupId}/active`, { method: 'PUT', headers: JSON_HEADERS, body: JSON.stringify({ active }) })
        .then(r => handle<GroupView | ApprovalSubmission>(r)),
    deleteGroup: (groupId: number, force = false) =>
      fetch(`${admin}/groups/${groupId}${force ? '?force=true' : ''}`, { method: 'DELETE' }).then(r => handle<void | ApprovalSubmission>(r)),

    // --- rules ---
    rulesInGroup: (groupId: number) =>
      fetch(`${admin}/groups/${groupId}/rules`).then(r => handle<RuleView[]>(r)),
    saveRuleInGroup: (groupId: number, body: RuleDefinitionRequest) =>
      fetch(`${admin}/groups/${groupId}/rules`, { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(body) })
        .then(r => handle<RuleView | ApprovalSubmission>(r)),
    updateRule: (id: number, body: RuleDefinitionRequest) =>
      fetch(`${admin}/rules/${id}`, { method: 'PUT', headers: JSON_HEADERS, body: JSON.stringify(body) })
        .then(r => handle<RuleView | ApprovalSubmission>(r)),
    setRuleActive: (id: number, active: boolean) =>
      fetch(`${admin}/rules/${id}/active`, { method: 'PUT', headers: JSON_HEADERS, body: JSON.stringify({ active }) })
        .then(r => handle<RuleView | ApprovalSubmission>(r)),
    deleteRule: (id: number) =>
      fetch(`${admin}/rules/${id}`, { method: 'DELETE' }).then(r => handle<void | ApprovalSubmission>(r)),
    /** Decision engine only (4.5.0): the flow's result keys, each with the rule that computes it. */
    results: (flowCode: string) =>
      fetch(`${admin}/flows/${enc(flowCode)}/results`).then(r => handle<ResultView[]>(r)),
    /** Decision engine only (4.5.0): generate + compile-check a return-based rule without saving it. */
    previewDecisionRule: (spec: DecisionRuleSpec) =>
      fetch(`${admin}/rules/preview`, { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(spec) })
        .then(r => handle<RulePreviewResponse>(r)),
    previewRule: (spec: BuilderRuleSpec) =>
      fetch(`${admin}/rules/preview`, { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(spec) })
        .then(r => handle<RulePreviewResponse>(r)),

    // --- fields ---
    fields: (flowCode: string) =>
      fetch(`${admin}/flows/${enc(flowCode)}/fields`).then(r => handle<FieldCatalogRow[]>(r)),
    addField: (body: FieldRequest) =>
      fetch(`${admin}/fields`, { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(body) })
        .then(r => handle<FieldCatalogRow>(r)),
    deleteField: (id: number) =>
      fetch(`${admin}/fields/${id}`, { method: 'DELETE' }).then(r => handle<void>(r)),
  }
}

export type AdminApi = ReturnType<typeof createAdminApi>

/** Rule engine admin API (/admin). */
export const ruleAdminApi: AdminApi = createAdminApi('/admin')
/** Decision engine admin API (/admin/decision). */
export const decisionAdminApi: AdminApi = createAdminApi('/admin/decision')

export const api = {
  ...ruleAdminApi,

  // --- business flows (run a request through the engine) ---
  testTransaction: (body: TransactionTest) =>
    fetch('/api/transactions/validate', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(body) })
      .then(r => handle<ValidateResult>(r)),
  testLoan: (body: LoanTest) =>
    fetch('/api/loans/validate', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(body) })
      .then(r => handle<ValidateResult>(r)),
  testClosure: (body: ClosureTest) =>
    fetch('/api/account-closures/validate', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(body) })
      .then(r => handle<ValidateResult>(r)),

  // --- decision engine business flows (decisionEngine.execute returns Map<String, Object> since 4.5.0) ---
  testCardIssuance: (body: CardIssuanceTest) =>
    fetch('/api/decisions/card-issuance', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(body) })
      .then(r => handle<DecisionMap>(r)),
  testCashWithdrawal: (body: CashWithdrawalTest) =>
    fetch('/api/decisions/cash-withdrawal', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(body) })
      .then(r => handle<DecisionMap>(r)),
  testDepositOpening: (body: DepositOpeningTest) =>
    fetch('/api/decisions/deposit-opening', { method: 'POST', headers: JSON_HEADERS, body: JSON.stringify(body) })
      .then(r => handle<DecisionMap>(r)),
}
