// -----------------------------------------------------------------------------
// Decision Builder (rule-engine 4.5.0): a decision rule RETURNS a value. It computes exactly one result key of
// its flow (DECISION_FLOW_RESULT); a key is computed by one rule at most, so keys already mapped to another rule
// can't be picked. Three steps:
//   1  Rule      - name, flow, group
//   2  Returns   - the result key (cards). rule-engine 4.5.2: a key may have several rules but ONE active rule -
//                  a key with another active rule can't be picked for an active rule; inactive rules are listed
//                  on the card, and an inactive rule (saving keeps it off) may use any key
//   3  Value     - either a DIRECT value (one formula / value, no conditions)
//                  or IF / ELSE IF / ELSE (the first branch that holds gives the value; no ELSE -> null)
// Number values are typed as formulas (income * 3 - 500); BOOLEAN keys may take a condition as their value.
// The right column has a "Try it" calculator (sample values -> which branch fires -> the result), the plain-English
// reading, the SOURCE_JSON and the DRL the engine generates. The saved SOURCE_JSON format is unchanged.
// -----------------------------------------------------------------------------
import { useEffect, useMemo, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import type {
  ConditionNode, DecisionBranch, DecisionRuleSpec, FieldCatalogRow, RulePreviewResponse, ResultView, RuleView, ValueNode,
} from '../api/ruleEngineApi'
import { ApiError, isApprovalSubmission } from '../api/ruleEngineApi'
import { useEngine } from '../engine'
import type { FlowMeta } from '../data/catalog'
import { fieldByKey, rootOf } from '../data/catalog'
import { blankGroup } from '../lib/tree'
import type { ValueKind } from '../lib/decisionSpec'
import {
  blankValue, cleanDecisionSpec, kindOfType, parseDecisionSpec, validateDecision, valueText,
} from '../lib/decisionSpec'
import type { Sample, Samples, TryResult } from '../lib/decisionEval'
import { defaultSample, fieldsUsed, fmtSample, tryRule } from '../lib/decisionEval'
import ConditionTree from './ConditionTree'
import ValueEditor from './ValueEditor'
import { PlainNode, highlightDrl } from './PreviewPanel'
import { IconClose, IconCheck, IconBack, IconPlus } from './icons'

const TYPE_HINT: Record<string, string> = {
  NUMBER: 'number', INTEGER: 'whole number', LONG: 'whole number', DOUBLE: 'decimal number', STRING: 'text', BOOLEAN: 'true / false',
}
const typeClass = (t: string) => 'ktype t-' + String(t).toLowerCase()

// ---- right column: try it / plain English / JSON / DRL -----------------------------------------------------
function PlainValue({ v, fields }: { v: ValueNode; fields: FieldCatalogRow[] }): ReactNode {
  if (v.type === 'CONDITION') {
    return <div style={{ marginTop: 4 }}><span className="faint">true when </span><PlainNode node={v.condition} fields={fields} top /></div>
  }
  return <span className="val">{valueText(v, fields)}</span>
}

function SampleInput({ f, value, onChange }: { f: FieldCatalogRow | undefined; value: Sample; onChange: (v: Sample) => void }) {
  if (!f) return <input className="input" value={value === null ? '' : String(value)} onChange={e => onChange(e.target.value || null)} />
  if (f.dataType === 'NUMBER') {
    return <input className="input" type="number" placeholder="null" value={typeof value === 'number' ? value : ''}
      onChange={e => onChange(e.target.value === '' ? null : Number(e.target.value))} />
  }
  if (f.dataType === 'BOOLEAN') {
    return (
      <select className="select" value={value === null ? '' : String(value)} onChange={e => onChange(e.target.value === '' ? null : e.target.value === 'true')}>
        <option value="true">true</option><option value="false">false</option><option value="">null (missing)</option>
      </select>
    )
  }
  if (f.dataType === 'ENUM') {
    const opts = (f.allowedValues ?? '').split(',').map(x => x.trim()).filter(Boolean)
    return (
      <select className="select" value={value === null ? '' : String(value)} onChange={e => onChange(e.target.value === '' ? null : e.target.value)}>
        {opts.map(o => <option key={o} value={o}>{o}</option>)}<option value="">null (missing)</option>
      </select>
    )
  }
  return <input className="input" placeholder="null" value={value === null ? '' : String(value)} onChange={e => onChange(e.target.value === '' ? null : e.target.value)} />
}

function TryIt({ spec, fields, used, samples, setSample, result, dataType, calcOk }: {
  spec: DecisionRuleSpec; fields: FieldCatalogRow[]; used: string[]; samples: Samples
  setSample: (k: string, v: Sample) => void; result: TryResult | null; dataType: string; calcOk: boolean
}) {
  const valid = calcOk
  const k = spec.resultKey || 'key'
  return (
    <div className="tryit">
      <div className="try-result">
        <div className="try-lbl">Result with these values</div>
        {!valid || !result ? <div className="try-val muted">complete the rule to calculate</div> : (
          <>
            <div className="try-val"><span className="mono try-key">{k}</span> = <b className={result.value === null ? 'nul' : ''}>{fmtSample(result.value)}</b></div>
            <div className="try-from">
              {result.taken === null ? 'no branch holds and there is no ELSE → null'
                : result.taken === -1 ? (spec.branches.length ? 'from ELSE (no branch holds)' : 'direct value')
                : `from ${result.taken === 0 ? 'IF' : `ELSE IF ${result.taken + 1}`}`}
              {dataType && ['INTEGER', 'LONG'].includes(dataType.toUpperCase()) && result.value !== null ? ' · rounded HALF_UP' : ''}
            </div>
          </>
        )}
      </div>
      {spec.branches.length > 0 && result && valid && (
        <div className="try-branches">
          {spec.branches.map((_, i) => {
            const h = result.branchHolds[i]
            return <span key={i} className={'try-b ' + (result.taken === i ? 'win' : h === false ? 'no' : 'skip')}>
              {i === 0 ? 'IF' : `ELSE IF ${i + 1}`} {result.taken === i ? '✓' : h === false ? '✗' : '–'}
            </span>
          })}
          {spec.otherwise && <span className={'try-b ' + (result.taken === -1 ? 'win' : 'skip')}>ELSE {result.taken === -1 ? '✓' : '–'}</span>}
        </div>
      )}
      <div className="try-inputs">
        <div className="try-lbl">Sample values <span className="faint">— the fields this rule reads</span></div>
        {used.length === 0 ? <div className="faint" style={{ fontSize: 12.5 }}>The rule reads no field yet.</div> : used.map(key => {
          const f = fieldByKey(fields, key)
          return (
            <label key={key} className="try-row">
              <span className="try-f"><span>{f?.label ?? key}</span><span className="mono faint">{key}</span></span>
              <SampleInput f={f} value={samples[key] ?? null} onChange={v => setSample(key, v)} />
            </label>
          )
        })}
        <div className="faint" style={{ fontSize: 11.5, marginTop: 8 }}>Calculated in the browser for checking. The engine computes with exact decimals (BigDecimal).</div>
      </div>
    </div>
  )
}

function SidePanel({ spec, fields, check, tryProps }: {
  spec: DecisionRuleSpec; fields: FieldCatalogRow[]; check: { valid: boolean; error: string | null }
  tryProps: Omit<Parameters<typeof TryIt>[0], 'spec' | 'fields'>
}) {
  const { api } = useEngine()
  const [tab, setTab] = useState<'try' | 'plain' | 'json' | 'drl'>('try')
  const [server, setServer] = useState<RulePreviewResponse | null>(null)
  const [offline, setOffline] = useState(false)
  const [checking, setChecking] = useState(false)
  const clean = cleanDecisionSpec(spec)
  const key = JSON.stringify(clean)
  const reqId = useRef(0)

  useEffect(() => {
    if (!check.valid) { setServer(null); setChecking(false); return }
    setChecking(true)
    const id = ++reqId.current
    const h = setTimeout(() => {
      api.previewDecisionRule(clean)
        .then(r => { if (id === reqId.current) { setServer(r); setOffline(false); setChecking(false) } })
        .catch(() => { if (id === reqId.current) { setServer(null); setOffline(true); setChecking(false) } })
    }, 450)
    return () => clearTimeout(h)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, check.valid])

  let ok = check.valid
  let msg = check.error ?? ''
  if (check.valid) {
    if (checking) msg = 'Checking with engine…'
    else if (server) { ok = server.valid; msg = server.valid ? 'Compiles — ready to save' : (server.error ?? 'Does not compile') }
    else if (offline) { ok = true; msg = 'Backend offline — the engine checks the rule when you save' }
  }
  const k = spec.resultKey || '?'

  return (
    <div className="preview">
      <div className="preview-tabs">
        <button className={tab === 'try' ? 'on' : ''} onClick={() => setTab('try')}>Try it</button>
        <button className={tab === 'plain' ? 'on' : ''} onClick={() => setTab('plain')}>Plain English</button>
        <button className={tab === 'json' ? 'on' : ''} onClick={() => setTab('json')}>JSON</button>
        <button className={tab === 'drl' ? 'on' : ''} onClick={() => setTab('drl')}>DRL{server ? ' · live' : ''}</button>
      </div>
      <div className="preview-body">
        {tab === 'try' && <TryIt spec={spec} fields={fields} {...tryProps} />}
        {tab === 'plain' && (
          <div className="preview-plain">
            {spec.branches.map((b, i) => (
              <div key={i} style={{ marginBottom: 12 }}>
                <span className="kw">{i === 0 ? 'IF' : 'ELSE IF'}</span>{' '}
                <PlainNode node={b.when} fields={fields} top />
                <div style={{ marginTop: 4 }}><span className="kw">THEN</span> <b className="mono">{k}</b> = <PlainValue v={b.value} fields={fields} /></div>
              </div>
            ))}
            {spec.otherwise ? (
              <div><span className="kw">{spec.branches.length ? 'ELSE' : 'ALWAYS'}</span> <b className="mono">{k}</b> = <PlainValue v={spec.otherwise} fields={fields} /></div>
            ) : spec.branches.length > 0 ? (
              <div><span className="kw">ELSE</span> <b className="mono">{k}</b> = <span className="val">null</span></div>
            ) : <span className="pl-empty">no value yet…</span>}
          </div>
        )}
        {tab === 'json' && <pre>{JSON.stringify(clean, null, 2)}</pre>}
        {tab === 'drl' && (server?.drl
          ? <pre>{highlightDrl(server.drl)}</pre>
          : <div className="pl-empty" style={{ padding: 4 }}>
              {check.valid ? (offline ? 'The engine generates the DRL — start the backend to see it.' : 'Generating…') : 'Complete the rule to see its DRL.'}
            </div>)}
      </div>
      <div className={'preview-status ' + (ok ? 'ok' : 'err')}>
        {checking ? <span className="spinner sm" /> : ok ? <IconCheck width={15} height={15} /> : <IconClose width={15} height={15} />}
        {msg}
      </div>
    </div>
  )
}

// ---- the builder ------------------------------------------------------------------------------------------
export default function DecisionRuleBuilder({
  flows, editing, presetFlow, presetGroup, onBack, onCancel, onSaved,
}: {
  flows: FlowMeta[]; editing?: RuleView | null; presetFlow?: string; presetGroup?: string
  onBack: () => void; onCancel: () => void; onSaved: (message: string) => void
}) {
  const { api } = useEngine()
  const initial = editing ? parseDecisionSpec(editing.sourceJson) : null
  const legacy = !!editing && editing.sourceType === 'BUILDER' && !initial
  const handWritten = !!editing && editing.sourceType === 'DRL'
  const flowExists = (code: string) => flows.some(f => f.flowCode === code)
  const ownGroups = (code: string) => (flows.find(f => f.flowCode === code)?.groups ?? []).filter(g => !g.shared).map(g => g.code)

  const startFlow = presetFlow && flowExists(presetFlow) ? presetFlow
    : editing?.flowCode && flowExists(editing.flowCode) ? editing.flowCode
    : initial && flowExists(initial.flow) ? initial.flow : (flows[0]?.flowCode ?? '')
  const locked = !!editing || (!!presetFlow && !!presetGroup)

  const [ruleName, setRuleName] = useState(initial?.ruleName ?? editing?.ruleName ?? '')
  const [flow, setFlow] = useState(startFlow)
  const [agendaGroup, setGroup] = useState(presetGroup ?? editing?.groupCode ?? initial?.agendaGroup ?? ownGroups(startFlow)[0] ?? '')
  const [resultKey, setResultKey] = useState(initial?.resultKey ?? '')
  const [branches, setBranches] = useState<DecisionBranch[]>(initial?.branches ?? [])
  const [elseOn, setElseOn] = useState(initial ? !!initial.otherwise : true)
  const [otherwise, setOtherwise] = useState<ValueNode | null>(initial?.otherwise ?? null)
  const [samples, setSamples] = useState<Samples>({})
  const stash = useRef<DecisionBranch[] | null>(null)

  const [fields, setFields] = useState<FieldCatalogRow[]>([])
  const [results, setResults] = useState<ResultView[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [knownRoots, setKnownRoots] = useState<string[]>([])
  const [saving, setSaving] = useState(false)
  const [saveError, setSaveError] = useState<string | null>(null)
  const fresh = useRef(!initial)

  const flowMeta = flows.find(f => f.flowCode === flow) ?? flows[0]
  const ruleId = editing?.id ?? null
  const key = results.find(r => r.resultKey === resultKey)
  const kind: ValueKind = kindOfType(key?.dataType)
  // 4.5.2: a new rule starts active, an edited rule keeps its on/off state
  const willBeActive = !editing || editing.active
  const takenBy = (r: ResultView) => willBeActive && r.ruleId != null && r.ruleId !== ruleId
  const offRules = (r: ResultView) => (r.inactiveRules ?? []).filter(x => x.id !== ruleId)
  const direct = branches.length === 0

  function loadResults(code: string, pickFree: boolean) {
    return api.results(code).then(rs => {
      setResults(rs)
      if (pickFree) {
        const mine = editing?.resultId != null ? rs.find(r => r.id === editing.resultId) : undefined
        const free = rs.find(r => r.ruleId == null)
        setResultKey(k => (k && rs.some(r => r.resultKey === k)) ? k : (mine ?? free)?.resultKey ?? '')
      }
      return rs
    })
  }

  useEffect(() => {
    let alive = true
    setLoading(true); setLoadError(null)
    Promise.all([api.fields(flow), loadResults(flow, true), api.lookups(flow), api.provided(flow)])
      .then(([f, rs, l, p]) => {
        if (!alive) return
        setFields(f)
        const roots = [...l.map(x => x.targetName), ...p.map(x => x.targetName)]
        setKnownRoots(roots)
        const fu = roots.length ? f.filter(x => roots.includes(rootOf(x))) : f
        if (fresh.current) {
          // a new rule starts with one IF branch and an ELSE value, typed for the first free key
          const k = rs.find(r => r.ruleId == null) ?? rs[0]
          const kd = kindOfType(k?.dataType)
          setBranches([{ when: blankGroup('AND', fu), value: blankValue(kd) }])
          setOtherwise(blankValue(kd)); setElseOn(true)
          fresh.current = false
        }
        setLoading(false)
      })
      .catch((err: unknown) => {
        if (!alive) return
        setFields([]); setResults([]); setLoading(false)
        setLoadError(err instanceof Error ? err.message : String(err))
      })
    return () => { alive = false }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [flow])

  const spec: DecisionRuleSpec = {
    ruleName, flow, agendaGroup, resultKey, branches,
    ...((direct || elseOn) && otherwise ? { otherwise } : {}),
  }
  const check = validateDecision(spec, fields, key, ruleId, willBeActive)
  const activeOther = key && key.ruleId != null && key.ruleId !== ruleId ? key.ruleName : null
  const freeCount = results.filter(r => !takenBy(r)).length
  // fields whose context key has no lookup / provided row in this flow (e.g. a shared field the flow can't fill)
  // can't be used here: the pickers hide them; the banner only appears when the rule already uses one
  const usable = knownRoots.length === 0 ? fields : fields.filter(f => knownRoots.includes(rootOf(f)))
  const usedRoots = new Set(fieldsUsed(spec).map(k => rootOf(fieldByKey(fields, k) ?? { drlPath: k, fieldKey: k })))
  const missingRoots = knownRoots.length === 0 ? [] : [...usedRoots].filter(r => !knownRoots.includes(r))

  // ---- try it: sample values for the fields the rule reads
  const used = useMemo(() => fieldsUsed(spec).filter(k => fieldByKey(fields, k)),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [JSON.stringify(spec.branches), JSON.stringify(spec.otherwise), fields])
  const effSamples: Samples = useMemo(() => {
    const s: Samples = {}
    used.forEach(k => { s[k] = k in samples ? samples[k] : defaultSample(fieldByKey(fields, k)) })
    return s
  }, [used, samples, fields])
  // the calculator only needs a complete value: a missing name or group does not stop it
  const calcOk = validateDecision({ ...spec, ruleName: 'x', agendaGroup: spec.agendaGroup || 'x' }, fields, key, ruleId, false).valid
  const tryRes = calcOk ? tryRule(spec, String(key?.dataType ?? ''), effSamples) : null

  function changeFlow(next: string) {
    fresh.current = true
    setResultKey('')
    setFlow(next)
    setGroup(ownGroups(next)[0] ?? '')
  }

  /** A key of another kind (e.g. NUMBER -> STRING) resets the values, which would no longer fit. */
  function changeKey(next: string) {
    const nk = kindOfType(results.find(r => r.resultKey === next)?.dataType)
    if (nk !== kind) {
      setBranches(bs => bs.map(b => ({ ...b, value: blankValue(nk) })))
      setOtherwise(blankValue(nk))
      stash.current = null
    }
    setResultKey(next)
  }

  function setMode(toDirect: boolean) {
    if (toDirect === direct) return
    if (toDirect) {
      stash.current = branches
      setBranches([])
      if (!otherwise) setOtherwise(blankValue(kind))
    } else {
      setBranches(stash.current && stash.current.length ? stash.current : [{ when: blankGroup('AND', usable), value: blankValue(kind) }])
      setElseOn(true)
    }
  }

  const patchBranch = (i: number, patch: Partial<DecisionBranch>) =>
    setBranches(bs => bs.map((b, j) => (j === i ? { ...b, ...patch } : b)))
  const addBranch = () => setBranches(bs => [...bs, { when: blankGroup('AND', usable), value: blankValue(kind) }])
  const removeBranch = (i: number) => setBranches(bs => bs.filter((_, j) => j !== i))
  const moveBranch = (i: number, d: -1 | 1) => setBranches(bs => {
    const j = i + d
    if (j < 0 || j >= bs.length) return bs
    const next = [...bs]; [next[i], next[j]] = [next[j], next[i]]
    return next
  })
  function toggleElse(on: boolean) {
    setElseOn(on)
    if (on && !otherwise) setOtherwise(blankValue(kind))
  }

  async function handleSave() {
    if (!check.valid) { setSaveError(check.error); return }
    const name = ruleName.trim() || 'Untitled rule'
    const body = { ruleName: name, sourceType: 'BUILDER' as const, sourceJson: JSON.stringify(cleanDecisionSpec(spec)), createdBy: 'farhat' }
    setSaving(true); setSaveError(null)
    try {
      let res: unknown
      if (editing) {
        res = await api.updateRule(editing.id, body)
      } else {
        const grp = flowMeta?.groups.find(g => g.code === agendaGroup && !g.shared)
        if (!grp) { setSaveError('Pick a group of this flow for the rule.'); setSaving(false); return }
        res = await api.saveRuleInGroup(grp.id, body)
      }
      onSaved(isApprovalSubmission(res)
        ? `"${name}" sent for approval (set #${res.setId}) — it goes live after a checker approves`
        : `"${name}" saved — computes ${resultKey}`)
    } catch (err: unknown) {
      const m = err instanceof Error ? err.message : String(err)
      if (err instanceof ApiError && err.status === 409) {
        setSaveError(`Result key in use: ${m}`)
        void loadResults(flow, false).catch(() => undefined)     // someone else took it - refresh the owners
      } else {
        setSaveError(m)
      }
      setSaving(false)
    }
  }

  if (handWritten) {
    return (
      <>
        <div className="backbar"><button className="back-btn" onClick={onBack}><IconBack width={16} height={16} /> Back</button>
          <span className="ctx">Rules / {editing?.ruleName}</span></div>
        <div className="card"><div className="card-body">
          <div className="banner banner-err"><IconClose width={16} height={16} />
            <div>This is a hand-written DRL rule — the Decision Builder edits builder rules only. Its DRL:</div></div>
          <pre className="drl-view">{editing?.drlText}</pre>
        </div></div>
      </>
    )
  }

  const kLabel = resultKey || 'key'
  const fires = (i: number) => tryRes && tryRes.taken === i

  return (
    <>
    <div className="backbar">
      <button className="back-btn" onClick={onBack}><IconBack width={16} height={16} /> Back</button>
      <span className="ctx">{editing ? `Rules / ${editing.ruleName}` : presetFlow ? `Flows / ${flowMeta?.label} / ${presetGroup} / New decision rule` : 'Rules / New decision rule'}</span>
    </div>
    <div className="builder-grid">
      <div>
        {legacy && (
          <div className="banner banner-err" style={{ marginBottom: 16 }}><IconClose width={16} height={16} />
            <div><b>Old block/allow rule.</b> Since rule-engine 4.5.0 a decision rule returns a value for one result key.
              Pick the key and build its value below — saving replaces the old definition.</div>
          </div>
        )}

        {editing && !editing.active && (
          <div className="banner banner-info" style={{ marginBottom: 16 }}>
            <div><b>This rule is switched off.</b> Saving keeps it off.
              {activeOther
                ? <> <b>{activeOther}</b> is the active rule of <span className="mono">{resultKey}</span> — only one rule per key can be on, so switch that one off before switching this one on.</>
                : <> No other rule of <span className="mono">{resultKey || 'its key'}</span> is on, so you can switch it on from the rules list.</>}
            </div>
          </div>
        )}

        {/* ---------- 1 rule ---------- */}
        <div className="card dstep" style={{ marginBottom: 18 }}>
          <div className="card-head"><h3><span className="stepno">1</span> Rule</h3><span className="hint">Name it, and where it lives</span></div>
          <div className="card-body">
            <div className="field">
              <label>Rule name</label>
              <input className="input" placeholder="e.g. Approved limit" value={ruleName} onChange={e => setRuleName(e.target.value)} />
            </div>
            <div className="field-grid" style={{ marginBottom: 0 }}>
              <div className="field" style={{ marginBottom: 0 }}>
                <label>Flow {locked && <span className="sub">— fixed</span>}</label>
                {locked ? <div className="input locked">{flowMeta?.label} · {flow}</div> : (
                  <select className="select" value={flow} onChange={e => changeFlow(e.target.value)}>
                    {flows.map(f => <option key={f.flowCode} value={f.flowCode}>{f.label} · {f.flowCode}</option>)}
                  </select>
                )}
              </div>
              <div className="field" style={{ marginBottom: 0 }}>
                <label>Group {locked && <span className="sub">— fixed</span>}</label>
                {locked ? <div className="input locked">{agendaGroup}</div> : (
                  <select className="select" value={agendaGroup} onChange={e => setGroup(e.target.value)}>
                    {ownGroups(flow).map(g => <option key={g} value={g}>{g}</option>)}
                  </select>
                )}
              </div>
            </div>
          </div>
        </div>

        {/* ---------- 2 returns ---------- */}
        <div className="card dstep" style={{ marginBottom: 18 }}>
          <div className="card-head">
            <h3><span className="stepno">2</span> Returns</h3>
            <span className="hint">{loading ? 'loading keys…' : `${freeCount} of ${results.length} keys free · one active rule per key`}</span>
          </div>
          <div className="card-body">
            {loading ? <div className="fields-skeleton" style={{ height: 64 }} /> : results.length === 0 ? (
              <div className="sub-note">This flow has no result keys. Add rows to <span className="mono">DECISION_FLOW_RESULT</span> (seed script) and reload.</div>
            ) : (
              <div className="kgrid" role="radiogroup" aria-label="Result key">
                {results.map(r => {
                  const taken = takenBy(r), on = r.resultKey === resultKey
                  return (
                    <button key={r.id} type="button" role="radio" aria-checked={on} disabled={taken}
                      className={'kcard' + (on ? ' on' : '') + (taken ? ' taken' : '')}
                      title={(taken ? `Active rule: "${r.ruleName}" — switch it off first, or edit that rule`
                        : `${r.resultKey}: ${TYPE_HINT[String(r.dataType).toUpperCase()] ?? r.dataType}`)
                        + (offRules(r).length ? `\nSwitched off: ${offRules(r).map(x => `"${x.name}"`).join(', ')}` : '')}
                      onClick={() => changeKey(r.resultKey)}>
                      <span className="kname">{r.resultKey}</span>
                      <span className={typeClass(String(r.dataType))}>{r.dataType}</span>
                      <span className="kown">
                        {r.ruleId == null ? 'free' : r.ruleId === ruleId ? 'this rule' : <>active: {r.ruleName}</>}
                        {offRules(r).length > 0 && <span className="koff"> · {offRules(r).length} off</span>}
                      </span>
                    </button>
                  )
                })}
              </div>
            )}
          </div>
        </div>

        {loadError && <div className="banner banner-err" style={{ marginBottom: 16 }}><IconClose width={16} height={16} /><div><b>Couldn't load the flow.</b> {loadError}</div></div>}
        {missingRoots.length > 0 && (
          <div className="banner banner-err" style={{ marginBottom: 16 }}><IconClose width={16} height={16} />
            <div>This rule reads <b>{missingRoots.join(', ')}</b>, which has no lookup or provided row in this flow — the engine rejects it. Pick another field.</div>
          </div>
        )}

        {/* ---------- 3 value ---------- */}
        <div className="card dstep">
          <div className="card-head">
            <h3><span className="stepno">3</span> Value of <span className="mono kfocus">{kLabel}</span></h3>
            {key && <span className={typeClass(String(key.dataType))}>{key.dataType}</span>}
          </div>
          <div className="card-body">
            {loading ? (<><div className="fields-skeleton" style={{ marginBottom: 10 }} /><div className="fields-skeleton" /></>) : (
              <>
                <div className="modepick" role="radiogroup">
                  <button type="button" role="radio" aria-checked={direct} className={direct ? 'on' : ''} onClick={() => setMode(true)}>
                    <span className="mp-ico">=</span>
                    <span><b>Direct value</b><small>One value or formula, always — e.g. balance − amount</small></span>
                  </button>
                  <button type="button" role="radio" aria-checked={!direct} className={!direct ? 'on' : ''} onClick={() => setMode(false)}>
                    <span className="mp-ico">?</span>
                    <span><b>IF / ELSE IF / ELSE</b><small>Different values for different cases</small></span>
                  </button>
                </div>

                {direct ? (
                  <div className="dbranch final">
                    <div className="dbranch-then">
                      <span className="mono dkey">{kLabel} =</span>
                      <div className="dvalue"><ValueEditor value={otherwise ?? blankValue(kind)} kind={kind} fields={usable} onChange={setOtherwise} /></div>
                    </div>
                  </div>
                ) : (
                  <>
                    {branches.map((b, i) => (
                      <div key={i} className={'dbranch' + (fires(i) ? ' fires' : '')}>
                        <div className="dbranch-head">
                          <span className="dbranch-tag">{i === 0 ? 'IF' : 'ELSE IF'}</span>
                          {fires(i) && <span className="fires-tag">fires with the sample values</span>}
                          <span className="spacer" />
                          <button className="icon-btn" title="Move up" disabled={i === 0} onClick={() => moveBranch(i, -1)}>↑</button>
                          <button className="icon-btn" title="Move down" disabled={i === branches.length - 1} onClick={() => moveBranch(i, 1)}>↓</button>
                          <button className="icon-btn danger" title="Remove this branch" onClick={() => removeBranch(i)}><IconClose width={14} height={14} /></button>
                        </div>
                        <ConditionTree tree={b.when} fields={usable} onChange={(when: ConditionNode) => patchBranch(i, { when })} />
                        <div className="dbranch-then">
                          <span className="dbranch-tag then">THEN</span>
                          <span className="mono dkey">{kLabel} =</span>
                          <div className="dvalue"><ValueEditor value={b.value} kind={kind} fields={usable} onChange={value => patchBranch(i, { value })} /></div>
                        </div>
                      </div>
                    ))}
                    <button className="add-node add-branch" onClick={addBranch} disabled={fields.length === 0}>
                      <IconPlus width={14} height={14} /> ELSE IF branch
                    </button>

                    <div className={'dbranch final' + (tryRes?.taken === -1 ? ' fires' : '') + (elseOn ? '' : ' off')}>
                      <div className="dbranch-head">
                        <span className="dbranch-tag else">ELSE</span>
                        <span className="faint" style={{ fontSize: 12.5 }}>{elseOn ? 'when no branch holds' : `no ELSE — ${kLabel} is null when no branch holds`}</span>
                        {tryRes?.taken === -1 && <span className="fires-tag">fires with the sample values</span>}
                        <span className="spacer" />
                        <label className="switch" title={elseOn ? 'Remove the ELSE value' : 'Add an ELSE value'}>
                          <input type="checkbox" checked={elseOn} onChange={e => toggleElse(e.target.checked)} />
                          <span className="track" />
                        </label>
                      </div>
                      {elseOn && otherwise && (
                        <div className="dbranch-then">
                          <span className="mono dkey">{kLabel} =</span>
                          <div className="dvalue"><ValueEditor value={otherwise} kind={kind} fields={usable} onChange={setOtherwise} /></div>
                        </div>
                      )}
                    </div>
                  </>
                )}
              </>
            )}
          </div>
        </div>

        {saveError && <div className="banner banner-err" style={{ marginTop: 18 }}><IconClose width={16} height={16} /><div><b>Save rejected by engine.</b> {saveError}</div></div>}

        <div className="savebar">
          <span className={'savebar-msg ' + (check.valid ? 'ok' : 'err')}>
            {check.valid ? <><IconCheck width={14} height={14} /> Ready to save</> : check.error}
          </span>
          <button className="btn btn-ghost" onClick={onCancel} disabled={saving}>Cancel</button>
          <button className="btn btn-primary" onClick={() => void handleSave()} disabled={saving || loading || !check.valid}>
            {saving ? <><span className="spinner sm" /> Saving…</> : editing ? 'Update rule' : 'Save rule'}
          </button>
        </div>
      </div>

      <div className="preview-col">
        <SidePanel spec={spec} fields={fields} check={check}
          tryProps={{ calcOk, used, samples: effSamples, setSample: (k, v) => setSamples(s => ({ ...s, [k]: v })), result: tryRes, dataType: String(key?.dataType ?? '') }} />
        <p style={{ fontSize: 11.5, color: 'var(--text-3)', marginTop: 12, lineHeight: 1.5, textAlign: 'center' }}>
          Compile check · <span className="mono">POST /admin/decision/rules/preview</span>
        </p>
      </div>
    </div>
    </>
  )
}
