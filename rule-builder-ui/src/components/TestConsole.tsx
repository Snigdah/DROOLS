// -----------------------------------------------------------------------------
// Test console: send a request to one of the POC's business endpoints and see the engine's decision.
// The quick scenarios are the POC's test scenarios (data/scenarios.ts, same as seed.ps1). For each
// one the console shows WHICH RULES BLOCK IT - switch all of them off and the request passes - with
// each rule's live on/off state, and what the result should be right now with those states.
// "Run all" sends every scenario and compares the response with that expectation.
// -----------------------------------------------------------------------------
import { useMemo, useState } from 'react'
import type { ReactNode, CSSProperties } from 'react'
import type { TransactionTest, LoanTest, ClosureTest, ValidateResult, RuleView } from '../api/ruleEngineApi'
import { api, ApiError } from '../api/ruleEngineApi'
import { SCENARIOS } from '../data/scenarios'
import type { Blocker, FlowKey, Scenario } from '../data/scenarios'
import { IconBolt, IconCheck, IconClose, IconShield, IconFlows } from './icons'

type RuleState = 'on' | 'off' | 'unknown'
interface Expected { kind: 'allow' | 'block' | 'error'; text: string }
interface BatchRow { s: Scenario; want: Expected; got: string; pass: boolean }

const FLOW_CARDS: { key: FlowKey; label: string; flow: string; acc: string }[] = [
  { key: 'transfer', label: 'Transfer', flow: 'TRANSFER_TRANSACTION', acc: '#2056d6' },
  { key: 'loan',     label: 'Loan',     flow: 'LOAN_APPLICATION',     acc: '#b5790b' },
  { key: 'closure',  label: 'Closure',  flow: 'ACCOUNT_CLOSURE',      acc: '#6d49d4' },
]

const FLOW_META: Record<FlowKey, { label: string; endpoint: string }> = {
  transfer: { label: 'Fund Transfer', endpoint: 'POST /api/transactions/validate' },
  loan:     { label: 'Loan Application', endpoint: 'POST /api/loans/validate' },
  closure:  { label: 'Account Closure', endpoint: 'POST /api/account-closures/validate' },
}

function Field({ label, children }: { label: string; children: ReactNode }) {
  return <div className="field" style={{ marginBottom: 14 }}><label>{label}</label>{children}</div>
}

/** Live on/off state of a seeded rule, found by flow + group + name in the rules the app loaded. */
function stateOf(rules: RuleView[], flowCode: string, b: Blocker): RuleState {
  const r = rules.find(x => x.flowCode === flowCode && x.groupCode === b.group && x.ruleName === b.rule)
  return !r ? 'unknown' : r.active ? 'on' : 'off'
}

/**
 * What the scenario should return with the rules as they are now: the message of the LAST active blocker
 * (blockers are in firing order), or VALID when every blocker is off. A rule the app cannot find counts as on.
 */
function expectedNow(s: Scenario, rules: RuleView[]): Expected {
  if (s.expect === 'HTTP 422') return { kind: 'error', text: 'HTTP 422' }
  const active = s.blockers.filter(b => stateOf(rules, s.flowCode, b) !== 'off')
  return active.length === 0 ? { kind: 'allow', text: 'VALID' } : { kind: 'block', text: active[active.length - 1].message }
}

async function send(flow: FlowKey, body: object): Promise<ValidateResult> {
  return flow === 'transfer' ? api.testTransaction(body as TransactionTest)
       : flow === 'loan'     ? api.testLoan(body as LoanTest)
       :                       api.testClosure(body as ClosureTest)
}

/** One comparable string for a response: VALID, the block message, or HTTP <status>. */
async function outcome(flow: FlowKey, body: object): Promise<string> {
  try {
    const r = await send(flow, body)
    return r.valid ? 'VALID' : (r.message ?? 'BLOCKED')
  } catch (e) {
    return e instanceof ApiError ? `HTTP ${e.status}` : `ERROR ${e instanceof Error ? e.message : String(e)}`
  }
}

const first = (f: FlowKey) => SCENARIOS.find(s => s.flow === f)!

export default function TestConsole({ rules }: { rules: RuleView[] }) {
  const [flow, setFlow] = useState<FlowKey>('transfer')
  const [picked, setPicked] = useState<Record<FlowKey, string>>({ transfer: 'T3', loan: 'L1', closure: 'C1' })
  const [edited, setEdited] = useState(false)
  const [tx, setTx]     = useState<TransactionTest>(SCENARIOS.find(s => s.id === 'T3')!.body as unknown as TransactionTest)
  const [loan, setLoan] = useState<LoanTest>(first('loan').body as unknown as LoanTest)
  const [clo, setClo]   = useState<ClosureTest>(first('closure').body as unknown as ClosureTest)

  const [res, setRes] = useState<ValidateResult | null>(null)
  const [sent, setSent] = useState<object | null>(null)
  const [error, setError] = useState<{ status: number | null; message: string } | null>(null)
  const [running, setRunning] = useState(false)
  const [batch, setBatch] = useState<BatchRow[] | null>(null)
  const [batchRunning, setBatchRunning] = useState(false)

  const scenarios = SCENARIOS.filter(s => s.flow === flow)
  const current = SCENARIOS.find(s => s.id === picked[flow]) ?? scenarios[0]
  const want = useMemo(() => expectedNow(current, rules), [current, rules])

  function pickFlow(f: FlowKey) { setFlow(f); setRes(null); setError(null); setSent(null) }
  function applyScenario(s: Scenario) {
    const body = { ...s.body }
    if (s.flow === 'transfer') setTx(body as unknown as TransactionTest)
    else if (s.flow === 'loan') setLoan(body as unknown as LoanTest)
    else setClo(body as unknown as ClosureTest)
    setPicked(p => ({ ...p, [s.flow]: s.id })); setEdited(false)
    setRes(null); setError(null); setSent(null)
  }
  // any form change means the blocker list no longer describes this request exactly
  const editTx = (v: TransactionTest) => { setTx(v); setEdited(true) }
  const editLoan = (v: LoanTest) => { setLoan(v); setEdited(true) }
  const editClo = (v: ClosureTest) => { setClo(v); setEdited(true) }

  async function run() {
    setRunning(true); setError(null); setRes(null)
    const payload = flow === 'transfer' ? tx : flow === 'loan' ? loan : clo
    setSent(payload)
    try { setRes(await send(flow, payload)) }
    catch (err: unknown) {
      setError({ status: err instanceof ApiError ? err.status : null, message: err instanceof Error ? err.message : String(err) })
    } finally { setRunning(false) }
  }

  async function runAll() {
    setBatchRunning(true); setBatch(null)
    const rows: BatchRow[] = []
    for (const s of SCENARIOS) {
      const w = expectedNow(s, rules)
      const got = await outcome(s.flow, s.body)
      rows.push({ s, want: w, got, pass: got === w.text })
    }
    setBatch(rows); setBatchRunning(false)
  }

  const optNum = (v: string) => v === '' ? undefined : Number(v)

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
                <label>Quick scenarios <span className="sub">— the POC's test scenarios (same as seed.ps1)</span></label>
                <div className="preset-row">
                  {scenarios.map(s => {
                    const kind = s.expect === 'HTTP 422' ? 'error' : s.expect === 'VALID' ? 'allow' : 'block'
                    return (
                      <button key={s.id} className={'chip' + (s.id === current.id ? ' on' : '')} title={s.note} onClick={() => applyScenario(s)}>
                        <span className={'tag ' + kind} /> <span className="pid">{s.id}</span> {s.label}
                      </button>
                    )
                  })}
                </div>
                <div className="sub-note" style={{ marginTop: 6 }}>{current.id}: {current.note}</div>
                {edited && <div className="tc-edited">You changed the form — the rule list on the right describes {current.id} as seeded, not your edited request.</div>}
              </div>

              <div className="section-split" style={{ margin: '4px 0 18px' }} />

              {flow === 'transfer' && (
                <>
                  <div className="field-grid">
                    <Field label="User ID"><input className="input" value={tx.userId} onChange={e => editTx({ ...tx, userId: e.target.value })} /></Field>
                    <Field label="Source account">
                      <select className="select" value={tx.sourceAccount} onChange={e => editTx({ ...tx, sourceAccount: e.target.value })}>
                        <option value="100001">100001 · debit-restricted</option>
                        <option value="200001">200001 · normal</option>
                      </select>
                    </Field>
                  </div>
                  <div className="field-grid">
                    <Field label="Currency">
                      <select className="select" value={tx.currency} onChange={e => editTx({ ...tx, currency: e.target.value })}>
                        {['BDT', 'USD', 'EUR', 'GBP'].map(c => <option key={c} value={c}>{c}</option>)}
                      </select>
                    </Field>
                    <Field label="Amount"><input className="input" type="number" value={tx.amount} onChange={e => editTx({ ...tx, amount: Number(e.target.value) })} /></Field>
                  </div>
                  <div className="field-grid">
                    <Field label="Transaction mode">
                      <select className="select" value={tx.transactionMode} onChange={e => editTx({ ...tx, transactionMode: e.target.value })}>
                        {['ONLINE', 'BRANCH', 'ATM'].map(m => <option key={m} value={m}>{m}</option>)}
                      </select>
                    </Field>
                    <Field label="Debit / Credit">
                      <select className="select" value={tx.debitCredit} onChange={e => editTx({ ...tx, debitCredit: e.target.value })}>
                        <option value="D">D — Debit</option>
                        <option value="C">C — Credit</option>
                      </select>
                    </Field>
                  </div>
                  <div className="field-grid">
                    <Field label="Channel">
                      <select className="select" value={tx.channel ?? ''} onChange={e => editTx({ ...tx, channel: e.target.value || undefined })}>
                        <option value="">(not sent)</option>
                        {['ATM', 'POS', 'ONLINE', 'BRANCH', 'AGENT'].map(c => <option key={c} value={c}>{c}</option>)}
                      </select>
                    </Field>
                    <Field label="Destination country">
                      <select className="select" value={tx.country ?? ''} onChange={e => editTx({ ...tx, country: e.target.value || undefined })}>
                        <option value="">(not sent)</option>
                        {['BD', 'US', 'UK', 'AE', 'SG', 'OTHER'].map(c => <option key={c} value={c}>{c}</option>)}
                      </select>
                    </Field>
                  </div>
                  <div className="field-grid">
                    <Field label="Daily txn count"><input className="input" type="number" placeholder="(not sent)" value={tx.dailyTxnCount ?? ''} onChange={e => editTx({ ...tx, dailyTxnCount: optNum(e.target.value) })} /></Field>
                    {/* 4.5.5: transaction.remarks is searched by LIKE / NOT_LIKE rules (T10-T13) */}
                    <Field label="Remarks (LIKE / NOT_LIKE)"><input className="input" type="text" placeholder="(not sent)" value={tx.remarks ?? ''} onChange={e => editTx({ ...tx, remarks: e.target.value === '' ? undefined : e.target.value })} /></Field>
                  </div>
                </>
              )}

              {flow === 'loan' && (
                <>
                  <div className="field-grid">
                    <Field label="User ID"><input className="input" value={loan.userId} onChange={e => editLoan({ ...loan, userId: e.target.value })} /></Field>
                    <Field label="Amount"><input className="input" type="number" value={loan.amount} onChange={e => editLoan({ ...loan, amount: Number(e.target.value) })} /></Field>
                  </div>
                  <div className="field-grid">
                    <Field label="Tenure (months)"><input className="input" type="number" placeholder="(not sent → EMI uses 12)" value={loan.tenureMonths ?? ''} onChange={e => editLoan({ ...loan, tenureMonths: optNum(e.target.value) })} /></Field>
                    <Field label="Purpose"><input className="input" value={loan.purpose ?? ''} onChange={e => editLoan({ ...loan, purpose: e.target.value })} /></Field>
                  </div>
                </>
              )}

              {flow === 'closure' && (
                <>
                  <div className="field-grid">
                    <Field label="User ID"><input className="input" value={clo.userId} onChange={e => editClo({ ...clo, userId: e.target.value })} /></Field>
                    <Field label="Account no">
                      <select className="select" value={clo.accountNo} onChange={e => editClo({ ...clo, accountNo: e.target.value })}>
                        <option value="ACC-900">ACC-900 · balance 0</option>
                        <option value="ACC-901">ACC-901 · balance 1,500</option>
                        <option value="ACC-902">ACC-902 · balance 0 · DORMANT</option>
                        <option value="ACC-903">ACC-903 · balance 0 · FROZEN</option>
                      </select>
                    </Field>
                  </div>
                  <Field label="Reason"><input className="input" value={clo.reason ?? ''} onChange={e => editClo({ ...clo, reason: e.target.value })} /></Field>
                  <div className="else-toggle" style={{ marginBottom: 6 }}>
                    <label className="switch">
                      <input type="checkbox" checked={!!clo.earlyClosure} onChange={e => editClo({ ...clo, earlyClosure: e.target.checked })} />
                      <span className="track" />
                    </label>
                    <div>
                      <div className="sub-head" style={{ marginBottom: 2 }}>Early closure</div>
                      <div className="sub-note" style={{ marginBottom: 0 }}>
                        The closure service computes a <span className="mono">SettlementQuote</span> (500 BDT fee) and passes it as the
                        provided value: <span className="mono">execute(request, Map.of("settlement", quote))</span>.
                      </div>
                    </div>
                  </div>
                </>
              )}

              <div className="flex" style={{ marginTop: 10, justifyContent: 'flex-end', gap: 8 }}>
                <button className="btn btn-ghost" onClick={runAll} disabled={batchRunning || running}
                  title={`Send all ${SCENARIOS.length} scenarios and compare each response with the expected result for the current rule states`}>
                  {batchRunning ? <><span className="spinner sm" /> Running all…</> : `Run all ${SCENARIOS.length} scenarios`}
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
                  <thead><tr><th></th><th>Scenario</th><th>Expected now</th><th>Got</th></tr></thead>
                  <tbody>
                    {batch.map(r => (
                      <tr key={r.s.id}>
                        <td>{r.pass ? <IconCheck width={15} height={15} style={{ color: 'var(--green)' }} /> : <IconClose width={15} height={15} style={{ color: 'var(--red)' }} />}</td>
                        <td><span className="mono">{r.s.id}</span> {r.s.label}</td>
                        <td style={{ fontSize: 12 }}>{r.want.text}</td>
                        <td style={{ fontSize: 12, color: r.pass ? undefined : 'var(--red)' }}>{r.got}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}
        </div>

        {/* -------- right: what blocks it, and the engine's verdict -------- */}
        <div className="result-col">
          <div className="card blk-card" style={{ marginTop: 0, marginBottom: 14 }}>
            <div className="card-head">
              <div>
                <h3>{current.id} · which rules block it</h3>
                <div className="hint">Switch <b>all</b> of these off and the request passes</div>
              </div>
            </div>
            <div className="card-body" style={{ paddingTop: 6 }}>
              {current.expect === 'HTTP 422' ? (
                <div className="sub-note">No rule decides this one: a lookup fails first (unknown user / no customer row → HTTP 422)
                  and the rules never run. Switching rules off does not change it — fix the data instead.</div>
              ) : current.blockers.length === 0 ? (
                <div className="sub-note">No seeded rule matches this request — it passes with every rule on.</div>
              ) : (
                <>
                  {current.blockers.map((b, i) => {
                    const st = stateOf(rules, current.flowCode, b)
                    return (
                      <div key={b.group + b.rule} className="blk-row">
                        <span className="ctx-arg-pos">{i + 1}</span>
                        <div className="blk-main">
                          <div><span className="blk-grp">{b.group}</span>{b.rule} <span className="faint">· salience {b.salience}</span></div>
                          <div className="blk-msg">{b.message}</div>
                        </div>
                        <span className={'blk-state ' + st}>{st === 'on' ? 'on · blocks' : st === 'off' ? 'off' : 'not found'}</span>
                      </div>
                    )
                  })}
                  <div className="sub-note" style={{ marginTop: 8 }}>
                    Listed in firing order: groups in the flow's order, higher salience first. Every matching rule writes its
                    message, so the <b>last active</b> one is what the response shows. Switch rules on/off in <b>Flows</b> (or the
                    Rules list) — with maker-checker approval on, the change waits for the checker.
                  </div>
                </>
              )}
              <div className={'blk-now ' + want.kind}>
                Expected now (current rule states): <b>{want.text}</b>
              </div>
            </div>
          </div>

          {error ? (
            <div className="verdict block">
              <div className="verdict-ico"><IconClose width={28} height={28} /></div>
              <div className="verdict-word" style={{ fontSize: 16 }}>{error.status ? `HTTP ${error.status}` : 'Request error'}</div>
              <div className="verdict-msg">{error.message}</div>
            </div>
          ) : !res ? (
            <div className="verdict idle">
              <div className="verdict-ico"><IconShield width={26} height={26} /></div>
              <div className="verdict-word">Awaiting a run</div>
              <div className="verdict-msg">Pick a scenario and hit <b>Run test</b> to see the engine's decision.</div>
            </div>
          ) : (
            <div className={'verdict ' + (res.valid ? 'allow' : 'block')}>
              <div className="verdict-ico">{res.valid ? <IconCheck width={28} height={28} /> : <IconClose width={28} height={28} />}</div>
              <div className="verdict-word">{res.valid ? 'ALLOWED' : 'BLOCKED'}</div>
              <div className="verdict-msg">{res.message || (res.valid ? 'Passed all rules — nothing blocked it.' : 'Blocked by a rule.')}</div>
              {!res.valid && (
                <div className="verdict-flags">
                  <span className={'badge ' + (res.permissionDenied ? 'badge-block' : 'badge-group')}>
                    permissionDenied: {String(res.permissionDenied)}
                  </span>
                </div>
              )}
            </div>
          )}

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
