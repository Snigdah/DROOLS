// -----------------------------------------------------------------------------
// Decision engine test console (rule-engine 4.5.0): send a request to one of the POC's decision endpoints
// (/api/decisions/*, decisionEngine.execute) and see the RESULT MAP it returns - every result key of the flow
// (DECISION_FLOW_RESULT), null when no value was computed. The quick scenarios are the 27 of decision-test.ps1
// (data/decisionScenarios.ts, generated). For each key the console shows the rule that computes it with its live
// on/off state, which branch gave the value, and the value expected right now: a key whose rule (or group) is
// off comes back null. "Run all" sends every scenario and compares each map with that expectation
// (numbers to 4 decimals, like decision-test.ps1).
// -----------------------------------------------------------------------------
import { useMemo, useState } from 'react'
import type { ReactNode, CSSProperties } from 'react'
import type { CardIssuanceTest, CashWithdrawalTest, DepositOpeningTest, DecisionMap, RuleView } from '../api/ruleEngineApi'
import { api, ApiError } from '../api/ruleEngineApi'
import type { FlowMeta } from '../data/catalog'
import { DECISION_RESULT_KEYS, DECISION_SCENARIOS } from '../data/decisionScenarios'
import type { DecisionFlowKey, DecisionScenario, ResultKeyInfo } from '../data/decisionScenarios'
import { IconBolt, IconCheck, IconClose, IconShield, IconFlows } from './icons'

type RuleState = 'on' | 'off' | 'group-off' | 'unknown' | 'replaced'
type Expected = DecisionMap | 'HTTP 422'
type Got = DecisionMap | string            // the map, or 'HTTP <status>' / 'ERROR <message>'
interface BatchRow { s: DecisionScenario; want: Expected; got: Got; diff: string[]; pass: boolean }

const FLOW_CARDS: { key: DecisionFlowKey; label: string; flow: string; acc: string }[] = [
  { key: 'card',       label: 'Card',       flow: 'CARD_ISSUANCE',   acc: '#0f9d6c' },
  { key: 'withdrawal', label: 'Withdrawal', flow: 'CASH_WITHDRAWAL', acc: '#c2410c' },
  { key: 'deposit',    label: 'Deposit',    flow: 'DEPOSIT_OPENING', acc: '#0e7490' },
]

const FLOW_META: Record<DecisionFlowKey, { label: string; endpoint: string }> = {
  card:       { label: 'Card Issuance',   endpoint: 'POST /api/decisions/card-issuance' },
  withdrawal: { label: 'Cash Withdrawal', endpoint: 'POST /api/decisions/cash-withdrawal' },
  deposit:    { label: 'Deposit Opening', endpoint: 'POST /api/decisions/deposit-opening' },
}

// seed accounts (02_seed.sql + D02_decision_business_data.sql)
const ACCOUNTS: [string, string][] = [
  ['ACC-900', 'balance 0'], ['ACC-901', 'balance 1,500'], ['ACC-902', 'balance 0 · DORMANT'], ['ACC-903', 'balance 0 · FROZEN'],
  ['ACC-910', 'balance 250,000'], ['ACC-911', 'balance 5,000,000'], ['ACC-912', 'balance 500,000 · DORMANT'],
  ['ACC-999', 'unknown → 422'],
]
const TERMINALS: [string, string][] = [
  ['ATM-01', 'cash 10,000'], ['ATM-02', 'cash 200,000'], ['AGENT-01', 'cash 3,000,000'], ['BRANCH-01', 'cash 5,000,000'],
  ['ATM-99', 'unknown → 422'],
]

function Field({ label, children }: { label: string; children: ReactNode }) {
  return <div className="field" style={{ marginBottom: 14 }}><label>{label}</label>{children}</div>
}

function AccountSelect({ value, onChange }: { value: string; onChange: (v: string) => void }) {
  return (
    <select className="select" value={value} onChange={e => onChange(e.target.value)}>
      {ACCOUNTS.map(([no, d]) => <option key={no} value={no}>{no} · {d}</option>)}
    </select>
  )
}

const groupOn = (flows: FlowMeta[], flowCode: string, code: string) =>
  flows.find(f => f.flowCode === flowCode)?.groups.find(x => x.code === code)?.active !== false

/**
 * rule-engine 4.5.2: another ACTIVE rule (in an active group) that computes the same key as the seeded rule -
 * a key may have several rules, one of them on.
 */
function replacementOf(rules: RuleView[], flows: FlowMeta[], flowCode: string, k: ResultKeyInfo): RuleView | undefined {
  const seeded = rules.find(x => x.flowCode === flowCode && x.groupCode === k.group && x.ruleName === k.rule)
  if (!seeded || seeded.resultId == null) return undefined
  return rules.find(x => x.id !== seeded.id && x.resultId === seeded.resultId && x.active && groupOn(flows, flowCode, x.groupCode))
}

/**
 * Live state of the seeded rule that computes a key: found by flow + group + name in the loaded decision rules.
 * 'replaced': the seeded rule is off but another active rule now computes its key - its value is not predicted.
 */
function stateOf(rules: RuleView[], flows: FlowMeta[], flowCode: string, k: ResultKeyInfo): RuleState {
  const r = rules.find(x => x.flowCode === flowCode && x.groupCode === k.group && x.ruleName === k.rule)
  const gOn = groupOn(flows, flowCode, k.group)
  if (r && r.active && gOn) return 'on'
  if (replacementOf(rules, flows, flowCode, k)) return 'replaced'
  if (!gOn) return 'group-off'
  return !r ? 'unknown' : 'off'
}

/**
 * The map the scenario should return now: the seeded map, with null for every key whose rule or group is off, and
 * undefined (= not compared) for a key another active rule now computes.
 */
function expectedNow(s: DecisionScenario, rules: RuleView[], flows: FlowMeta[]): Expected {
  if (s.expect === 'HTTP 422') return 'HTTP 422'
  const out: DecisionMap = {}
  for (const k of DECISION_RESULT_KEYS[s.flowCode] ?? []) {
    const st = stateOf(rules, flows, s.flowCode, k)
    out[k.key] = st === 'replaced' ? undefined : st === 'off' || st === 'group-off' ? null : (s.expect[k.key] ?? null)
  }
  return out
}

const asNum = (v: unknown): number | null =>
  typeof v === 'number' ? v : typeof v === 'string' && v.trim() !== '' && !isNaN(Number(v)) ? Number(v) : null

/** Same value? null == undefined; numbers compared to 4 decimals (BigDecimal 218000.00 == 218000). */
export function sameValue(a: unknown, b: unknown): boolean {
  if (a == null || b == null) return a == null && b == null
  if (typeof a === 'number' || typeof b === 'number') {
    const x = asNum(a), y = asNum(b)
    return x !== null && y !== null && Math.round(x * 1e4) === Math.round(y * 1e4)
  }
  return a === b
}

/** Keys whose value differs (over the keys of both maps), or ['response'] when the shapes differ. */
function diffOf(want: Expected, got: Got): string[] {
  if (want === 'HTTP 422' || typeof got === 'string') return want === got ? [] : ['response']
  const keys = [...new Set([...Object.keys(want), ...Object.keys(got)])]
  // a key present in `want` as undefined is computed by a replacing rule: not compared
  return keys.filter(k => !(k in want && want[k] === undefined) && !sameValue(want[k], got[k]))
}

const fmt = (v: unknown): string => v === undefined ? '?' : v === null ? 'null' : typeof v === 'string' ? `"${v}"` : String(v)
const fmtMap = (m: Expected | Got): string => typeof m === 'string' ? m
  : Object.entries(m).map(([k, v]) => `${k}=${fmt(v)}`).join(', ')

async function send(flow: DecisionFlowKey, body: object): Promise<DecisionMap> {
  return flow === 'card'       ? api.testCardIssuance(body as CardIssuanceTest)
       : flow === 'withdrawal' ? api.testCashWithdrawal(body as CashWithdrawalTest)
       :                         api.testDepositOpening(body as DepositOpeningTest)
}

async function outcome(flow: DecisionFlowKey, body: object): Promise<Got> {
  try { return await send(flow, body) }
  catch (e) { return e instanceof ApiError ? `HTTP ${e.status}` : `ERROR ${e instanceof Error ? e.message : String(e)}` }
}

const STATE_TEXT: Record<RuleState, string> = {
  on: 'on', off: 'off → null', 'group-off': 'group off → null', unknown: 'not found', replaced: 'off · another rule is on',
}

const byId = (id: string) => DECISION_SCENARIOS.find(s => s.id === id)!

export default function DecisionTestConsole({ rules, flows }: { rules: RuleView[]; flows: FlowMeta[] }) {
  const [flow, setFlow] = useState<DecisionFlowKey>('card')
  const [picked, setPicked] = useState<Record<DecisionFlowKey, string>>({ card: 'D1', withdrawal: 'W1', deposit: 'F1' })
  const [edited, setEdited] = useState(false)
  const [card, setCard] = useState<CardIssuanceTest>(byId('D1').body as unknown as CardIssuanceTest)
  const [wd, setWd]     = useState<CashWithdrawalTest>(byId('W1').body as unknown as CashWithdrawalTest)
  const [dep, setDep]   = useState<DepositOpeningTest>(byId('F1').body as unknown as DepositOpeningTest)

  const [res, setRes] = useState<DecisionMap | null>(null)
  const [sent, setSent] = useState<object | null>(null)
  const [error, setError] = useState<{ status: number | null; message: string } | null>(null)
  const [running, setRunning] = useState(false)
  const [batch, setBatch] = useState<BatchRow[] | null>(null)
  const [batchRunning, setBatchRunning] = useState(false)

  const scenarios = DECISION_SCENARIOS.filter(s => s.flow === flow)
  const current = DECISION_SCENARIOS.find(s => s.id === picked[flow]) ?? scenarios[0]
  const want = useMemo(() => expectedNow(current, rules, flows), [current, rules, flows])
  const keys = DECISION_RESULT_KEYS[current.flowCode] ?? []

  function pickFlow(f: DecisionFlowKey) { setFlow(f); setRes(null); setError(null); setSent(null) }
  function applyScenario(s: DecisionScenario) {
    const body = { ...s.body }
    if (s.flow === 'card') setCard(body as unknown as CardIssuanceTest)
    else if (s.flow === 'withdrawal') setWd(body as unknown as CashWithdrawalTest)
    else setDep(body as unknown as DepositOpeningTest)
    setPicked(p => ({ ...p, [s.flow]: s.id })); setEdited(false)
    setRes(null); setError(null); setSent(null)
  }
  const editCard = (v: CardIssuanceTest) => { setCard(v); setEdited(true) }
  const editWd = (v: CashWithdrawalTest) => { setWd(v); setEdited(true) }
  const editDep = (v: DepositOpeningTest) => { setDep(v); setEdited(true) }

  async function run() {
    setRunning(true); setError(null); setRes(null)
    const payload = flow === 'card' ? card : flow === 'withdrawal' ? wd : dep
    setSent(payload)
    try { setRes(await send(flow, payload)) }
    catch (err: unknown) {
      setError({ status: err instanceof ApiError ? err.status : null, message: err instanceof Error ? err.message : String(err) })
    } finally { setRunning(false) }
  }

  async function runAll() {
    setBatchRunning(true); setBatch(null)
    const rows: BatchRow[] = []
    for (const s of DECISION_SCENARIOS) {
      const w = expectedNow(s, rules, flows)
      const got = await outcome(s.flow, s.body)
      const diff = diffOf(w, got)
      rows.push({ s, want: w, got, diff, pass: diff.length === 0 })
    }
    setBatch(rows); setBatchRunning(false)
  }

  const optNum = (v: string) => v === '' ? undefined : Number(v)
  const total = DECISION_SCENARIOS.length

  return (
    <div className="content-narrow">
      <div className="test-grid">
        {/* -------- left: build the request -------- */}
        <div>
          <div className="card" style={{ marginBottom: 20 }}>
            <div className="card-head"><h3>Run a request</h3><span className="hint mono">{FLOW_META[flow].endpoint}</span></div>
            <div className="card-body">
              <div className="field" style={{ marginBottom: 16 }}>
                <label>Flow</label>
                <div className="tc-pick">
                  {FLOW_CARDS.map(c => (
                    <button key={c.key} className={'fl-card mini' + (flow === c.key ? ' on' : '')}
                      style={{ '--acc': c.acc } as CSSProperties} onClick={() => pickFlow(c.key)}>
                      <div className="fl-ico"><IconFlows width={17} height={17} /></div>
                      <div>
                        <div className="mini-label">{c.label}</div>
                        <div className="mini-sub">{c.flow}</div>
                      </div>
                    </button>
                  ))}
                </div>
              </div>

              <div className="field" style={{ marginBottom: 16 }}>
                <label>Quick scenarios <span className="sub">— the decision engine's test scenarios (same as decision-test.ps1)</span></label>
                <div className="preset-row">
                  {scenarios.map(s => {
                    const kind = s.expect === 'HTTP 422' ? 'error' : s.expect.approved === false ? 'block' : 'allow'
                    return (
                      <button key={s.id} className={'chip' + (s.id === current.id ? ' on' : '')} title={s.note} onClick={() => applyScenario(s)}>
                        <span className={'tag ' + kind} /> <span className="pid">{s.id}</span> {s.label}
                      </button>
                    )
                  })}
                </div>
                <div className="sub-note" style={{ marginTop: 6 }}>{current.id}: {current.note}</div>
                {edited && <div className="tc-edited">You changed the form — the expected values on the right describe {current.id} as seeded, not your edited request.</div>}
              </div>

              <div className="section-split" style={{ margin: '4px 0 18px' }} />

              {flow === 'card' && (
                <>
                  <div className="field-grid">
                    <Field label="User ID"><input className="input" value={card.userId} onChange={e => editCard({ ...card, userId: e.target.value })} /></Field>
                    <Field label="Linked account"><AccountSelect value={card.accountNo} onChange={v => editCard({ ...card, accountNo: v })} /></Field>
                  </div>
                  <div className="field-grid">
                    <Field label="Card type">
                      <select className="select" value={card.cardType} onChange={e => editCard({ ...card, cardType: e.target.value })}>
                        {['DEBIT', 'CREDIT', 'PREPAID'].map(c => <option key={c} value={c}>{c}{c === 'PREPAID' ? ' · unknown → 422' : ''}</option>)}
                      </select>
                    </Field>
                    <Field label="Delivery channel">
                      <select className="select" value={card.deliveryChannel ?? ''} onChange={e => editCard({ ...card, deliveryChannel: e.target.value || undefined })}>
                        <option value="">(not sent)</option>
                        {['BRANCH', 'COURIER'].map(c => <option key={c} value={c}>{c}</option>)}
                      </select>
                    </Field>
                  </div>
                  <div className="field-grid">
                    <Field label="Monthly income"><input className="input" type="number" value={card.monthlyIncome} onChange={e => editCard({ ...card, monthlyIncome: Number(e.target.value) })} /></Field>
                    <Field label="Requested limit"><input className="input" type="number" value={card.requestedLimit} onChange={e => editCard({ ...card, requestedLimit: Number(e.target.value) })} /></Field>
                  </div>
                  <div className="sub-note">Offer: DEBIT → CLASSIC; CREDIT → max limit = 3 × income, PLATINUM from 200,000, GOLD from 50,000.</div>
                </>
              )}

              {flow === 'withdrawal' && (
                <>
                  <div className="field-grid">
                    <Field label="User ID"><input className="input" value={wd.userId} onChange={e => editWd({ ...wd, userId: e.target.value })} /></Field>
                    <Field label="Account no"><AccountSelect value={wd.accountNo} onChange={v => editWd({ ...wd, accountNo: v })} /></Field>
                  </div>
                  <div className="field-grid">
                    <Field label="Amount"><input className="input" type="number" value={wd.amount} onChange={e => editWd({ ...wd, amount: Number(e.target.value) })} /></Field>
                    <Field label="Channel">
                      <select className="select" value={wd.channel} onChange={e => editWd({ ...wd, channel: e.target.value })}>
                        {[['ATM', 'limit 20,000'], ['AGENT', 'limit 50,000'], ['BRANCH', 'limit 2,000,000'], ['POS', 'unknown → 422']].map(([c, d]) =>
                          <option key={c} value={c}>{c} · {d}</option>)}
                      </select>
                    </Field>
                  </div>
                  <Field label="Terminal">
                    <select className="select" value={wd.terminalId} onChange={e => editWd({ ...wd, terminalId: e.target.value })}>
                      {TERMINALS.map(([t, d]) => <option key={t} value={t}>{t} · {d}</option>)}
                    </select>
                  </Field>
                  <div className="sub-note">
                    The withdrawal service reads the terminal's <span className="mono">VaultPosition</span> and passes it as the provided
                    value: <span className="mono">decisionEngine.execute(request, Map.of("vault", position))</span>.
                  </div>
                </>
              )}

              {flow === 'deposit' && (
                <>
                  <div className="field-grid">
                    <Field label="User ID"><input className="input" value={dep.userId} onChange={e => editDep({ ...dep, userId: e.target.value })} /></Field>
                    <Field label="Source account"><AccountSelect value={dep.sourceAccountNo} onChange={v => editDep({ ...dep, sourceAccountNo: v })} /></Field>
                  </div>
                  <div className="field-grid">
                    <Field label="Deposit type">
                      <select className="select" value={dep.depositType} onChange={e => editDep({ ...dep, depositType: e.target.value })}>
                        {[['FIXED', 'min 50,000'], ['DPS', 'min 1,000 · tenure ≥ 12'], ['GOLD', 'unknown → 422']].map(([c, d]) =>
                          <option key={c} value={c}>{c} · {d}</option>)}
                      </select>
                    </Field>
                    <Field label="Amount"><input className="input" type="number" value={dep.amount} onChange={e => editDep({ ...dep, amount: Number(e.target.value) })} /></Field>
                  </div>
                  <div className="field-grid">
                    <Field label="Tenure (months)"><input className="input" type="number" placeholder="(required)" value={dep.tenureMonths ?? ''} onChange={e => editDep({ ...dep, tenureMonths: optNum(e.target.value) })} /></Field>
                    <Field label="Nominee"><input className="input" value={dep.nomineeName ?? ''} onChange={e => editDep({ ...dep, nomineeName: e.target.value })} /></Field>
                  </div>
                  <div className="sub-note">Policy: tenure at most 120 months. Holder risk band HIGH when credit score &lt; 650 (none without a credit record).</div>
                </>
              )}

              <div className="flex" style={{ marginTop: 10, justifyContent: 'flex-end', gap: 8 }}>
                <button className="btn btn-ghost" onClick={runAll} disabled={batchRunning || running}
                  title={`Send all ${total} scenarios and compare each result map with the expected one for the current rule states`}>
                  {batchRunning ? <><span className="spinner sm" /> Running all…</> : `Run all ${total} scenarios`}
                </button>
                <button className="btn btn-primary" onClick={run} disabled={running}>
                  {running ? <><span className="spinner sm" /> Running…</> : <><IconBolt width={16} height={16} /> Run test</>}
                </button>
              </div>
            </div>
          </div>

          {batch && (
            <div className="card">
              <div className="card-head">
                <h3>All scenarios</h3>
                <span className={'badge ' + (batch.every(r => r.pass) ? 'badge-allow' : 'badge-block')}>
                  {batch.filter(r => r.pass).length} passed · {batch.filter(r => !r.pass).length} failed
                </span>
              </div>
              <div className="card-body" style={{ padding: 0 }}>
                <table className="table ctx-table">
                  <thead><tr><th></th><th>Scenario</th><th>Expected now (differing keys)</th><th>Got</th></tr></thead>
                  <tbody>
                    {batch.map(r => (
                      <tr key={r.s.id}>
                        <td>{r.pass ? <IconCheck width={15} height={15} style={{ color: 'var(--green)' }} /> : <IconClose width={15} height={15} style={{ color: 'var(--red)' }} />}</td>
                        <td><span className="mono">{r.s.id}</span> {r.s.label}</td>
                        <td style={{ fontSize: 12 }}>{r.pass ? fmtMap(r.want) : r.diff.includes('response') ? fmtMap(r.want)
                          : r.diff.map(k => `${k}=${fmt((r.want as DecisionMap)[k])}`).join(', ')}</td>
                        <td style={{ fontSize: 12, color: r.pass ? undefined : 'var(--red)' }}>{r.pass ? 'same' : r.diff.includes('response') ? fmtMap(r.got)
                          : r.diff.map(k => `${k}=${fmt((r.got as DecisionMap)[k])}`).join(', ')}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}
        </div>

        {/* -------- right: the result keys, the rule behind each, expected vs got -------- */}
        <div className="result-col">
          <div className="card blk-card" style={{ marginTop: 0, marginBottom: 14 }}>
            <div className="card-head">
              <div>
                <h3>{current.id} · result map</h3>
                <div className="hint">One rule per key — a key whose rule is off comes back null</div>
              </div>
            </div>
            <div className="card-body" style={{ padding: 0 }}>
              {current.expect === 'HTTP 422' ? (
                <div className="sub-note" style={{ padding: '6px 16px 14px' }}>No rule decides this one: a lookup (or the service, before the
                  engine) fails first → HTTP 422 and the rules never run. Switching rules off does not change it — fix the data instead.</div>
              ) : (
                <table className="table ctx-table dmap">
                  <thead><tr><th>Key</th><th>Rule</th><th>Expected now</th>{res && <th>Got</th>}</tr></thead>
                  <tbody>
                    {keys.map(k => {
                      const st = stateOf(rules, flows, current.flowCode, k)
                      const exp = (want as DecisionMap)[k.key]
                      const br = current.branch[k.key]
                      const ok = res ? (exp === undefined || sameValue(exp, res[k.key])) : true
                      const repl = st === 'replaced' ? replacementOf(rules, flows, current.flowCode, k) : undefined
                      return (
                        <tr key={k.key}>
                          <td><span className="mono">{k.key}</span><div className="faint" style={{ fontSize: 11 }}>{k.dataType}</div></td>
                          <td>
                            <span className="blk-grp">{k.group}</span>{k.rule}
                            <div style={{ fontSize: 11 }}>
                              <span className={'dstate ' + (st === 'group-off' ? 'off' : st === 'replaced' ? 'unknown' : st)}>{STATE_TEXT[st]}</span>
                              {repl && <span className="faint"> · now: {repl.ruleName}</span>}
                              {st === 'on' && br && <span className="faint"> · {br === 'none' ? 'no branch held' : br === 'VALUE' ? 'direct value' : br}</span>}
                            </div>
                          </td>
                          <td className="mono" style={{ fontSize: 12 }}>{fmt(exp)}</td>
                          {res && <td className="mono" style={{ fontSize: 12, color: exp === undefined ? undefined : ok ? 'var(--green)' : 'var(--red)' }}>
                            {fmt(res[k.key])} {exp === undefined ? '' : ok ? '✓' : '✗'}
                          </td>}
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              )}
              <div className="sub-note" style={{ padding: '8px 16px 12px', margin: 0 }}>
                Switch rules or groups on/off in <b>Flows</b> (or the Rules list) — only the keys of those rules change.
              </div>
            </div>
          </div>

          {error ? (
            <div className={'verdict ' + (want === 'HTTP 422' && error.status === 422 ? 'allow' : 'block')}>
              <div className="verdict-ico"><IconClose width={28} height={28} /></div>
              <div className="verdict-word" style={{ fontSize: 16 }}>{error.status ? `HTTP ${error.status}` : 'Request error'}</div>
              <div className="verdict-msg">{error.message}{want === 'HTTP 422' && error.status === 422 ? ' — as expected for this scenario.' : ''}</div>
            </div>
          ) : !res ? (
            <div className="verdict idle">
              <div className="verdict-ico"><IconShield width={26} height={26} /></div>
              <div className="verdict-word">Awaiting a run</div>
              <div className="verdict-msg">Pick a scenario and hit <b>Run test</b> to see the result map the decision engine returns.</div>
            </div>
          ) : (() => {
            const diff = edited ? [] : diffOf(want, res)
            const approved = res.approved
            return (
              <div className={'verdict ' + (approved === false ? 'block' : 'allow')}>
                <div className="verdict-ico">{approved === false ? <IconClose width={28} height={28} /> : <IconCheck width={28} height={28} />}</div>
                <div className="verdict-word">{approved === true ? 'APPROVED' : approved === false ? 'NOT APPROVED' : 'RESULT'}</div>
                <div className="verdict-msg">
                  {typeof res.rejectReason === 'string' ? res.rejectReason : typeof res.reason === 'string' ? res.reason
                    : `${Object.keys(res).length} keys returned`}
                </div>
                <div className="verdict-flags">
                  {edited ? <span className="badge badge-group">edited request — not compared</span>
                    : <span className={'badge ' + (diff.length === 0 ? 'badge-allow' : 'badge-block')}>
                        {diff.length === 0 ? 'matches the expected map' : `${diff.length} key${diff.length === 1 ? '' : 's'} differ: ${diff.join(', ')}`}
                      </span>}
                </div>
              </div>
            )
          })()}

          {sent && (
            <div className="card" style={{ marginTop: 14 }}>
              <div className="card-body" style={{ padding: 16 }}>
                <div className="hint" style={{ fontSize: 11.5, marginBottom: 8, color: 'var(--text-3)' }}>REQUEST SENT</div>
                <table className="kv"><tbody>
                  {Object.entries(sent).filter(([, v]) => v !== undefined).map(([k, v]) => (
                    <tr key={k}><td className="k">{k}</td><td className="v">{String(v)}</td></tr>
                  ))}
                </tbody></table>
              </div>
            </div>
          )}

          {res && (
            <div className="result-json">
              <div className="lbl">Response</div>
              <pre>{JSON.stringify(res, null, 2)}</pre>
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
