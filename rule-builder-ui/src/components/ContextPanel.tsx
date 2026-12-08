// -----------------------------------------------------------------------------
// How a flow's rule context is built:
//   META_RULE_FLOW_LOOKUP       - methods the library calls
//   META_RULE_FLOW_LOOKUP_PARAM - their parameters, in order: a DTO filled from the request by property name
//                            (no source property) or one request property passed as it is (source property)
//   META_RULE_FLOW_PROVIDED     - values the business service passes in execute(request, Map.of(key, value))
// plus the field catalog the Rule Builder offers (each field's first DRL_PATH segment is a key).
// Everything here is live data from the admin API; nothing is hard-coded per flow.
// -----------------------------------------------------------------------------
import { useCallback, useEffect, useState } from 'react'
import type { FieldCatalogRow, LookupParamRequest, LookupParamView, LookupView, ProvidedView, RequiredDataView } from '../api/ruleEngineApi'
import { useEngine } from '../engine'
import { rootOf, simpleName } from '../data/catalog'
import { IconPlus, IconTrash, IconClose, IconLayers } from './icons'

const IDENT = /^[A-Za-z_][A-Za-z0-9_]*$/

/**
 * Types the engine treats as single values (Spring BeanUtils.isSimpleValueType, the common ones):
 * they cannot be created as a DTO, so they need a source property. Enums and dates are not
 * recognisable from the name alone - the engine reports those when the lookup is added.
 */
const SIMPLE = new Set(['int', 'long', 'short', 'byte', 'double', 'float', 'boolean', 'char',
  'java.lang.String', 'java.lang.Integer', 'java.lang.Long', 'java.lang.Short', 'java.lang.Byte', 'java.lang.Double',
  'java.lang.Float', 'java.lang.Boolean', 'java.lang.Character', 'java.math.BigDecimal', 'java.math.BigInteger',
  'java.time.LocalDate', 'java.time.LocalDateTime', 'java.time.Instant', 'java.util.Date', 'java.util.UUID'])
const PRIMITIVE = new Set(['int', 'long', 'short', 'byte', 'double', 'float', 'boolean', 'char'])

/** One parameter, as shown: "GetProduct" (DTO) or "String ← userId" (value). */
function paramText(p: { paramType: string; sourceProperty?: string | null }): string {
  const t = simpleName(p.paramType.trim() || '?')
  return p.sourceProperty && p.sourceProperty.trim() ? `${t} ← ${p.sourceProperty.trim()}` : t
}

/** "Service.method(A, B ← x)" for a lookup row or the add form. */
function signature(serviceClass: string, methodName: string, params: { paramType: string; sourceProperty?: string | null }[]): string {
  return `${simpleName(serviceClass || '?')}.${methodName || '?'}(${params.map(paramText).join(', ')})`
}

/** How the engine fills one argument, for the lookups table. */
function ParamLine({ p }: { p: LookupParamView }) {
  return (
    <div className="ctx-arg">
      <span className="ctx-arg-pos">{p.position}</span>
      <span className="mono">{simpleName(p.paramType)}</span>
      {p.mode === 'VALUE'
        ? <span className="ctx-chip val" title="Value mode: this request property is passed as it is">← {p.sourceProperty}</span>
        : <span className="ctx-chip dto" title="DTO mode: a new object, same-named request properties copied">DTO</span>}
      {p.mode === 'DTO' && (p.readProperties.length
        ? <span className="faint"> {p.readProperties.join(', ')}</span>
        : <span className="faint"> nothing copied</span>)}
    </div>
  )
}

const EMPTY_PARAM: LookupParamRequest = { paramType: '', sourceProperty: '' }

function errText(e: unknown): string { return e instanceof Error ? e.message : String(e) }

/** "used" chip: is the key read by an active rule (i.e. will the lookup run)? */
function UsedChip({ k, req }: { k: string; req: RequiredDataView | null }) {
  const prop = useEngine().kind === 'decision' ? 'decision-engine' : 'rule-engine'
  if (!req) return null
  if (!req.complete) return <span className="ctx-chip run" title="Some rule could not be analysed - every lookup runs">runs</span>
  return req.roots.includes(k)
    ? <span className="ctx-chip run" title="Read by an active rule">used</span>
    : <span className="ctx-chip skip" title={`No active rule reads it - the lookup is skipped (${prop}.lookups.skip-unused)`}>unused · skipped</span>
}

export default function ContextPanel({ flowCode, flash }: { flowCode: string; flash: (m: string) => void }) {
  const engine = useEngine()
  const api = engine.api
  const T = 'META_' + engine.tablePrefix          // 5.0.0: lookups and provided values live in META_ tables
  const [lookups, setLookups] = useState<LookupView[]>([])
  const [provided, setProvided] = useState<ProvidedView[]>([])
  const [fields, setFields] = useState<FieldCatalogRow[]>([])
  const [req, setReq] = useState<RequiredDataView | null>(null)
  const [loading, setLoading] = useState(true)
  const [err, setErr] = useState<string | null>(null)

  // add forms
  const [lk, setLk] = useState({ targetName: '', serviceClass: '', methodName: '' })
  const [lkParams, setLkParams] = useState<LookupParamRequest[]>([{ ...EMPTY_PARAM }])
  const [pv, setPv] = useState({ targetName: '', providedType: '' })
  const [fd, setFd] = useState({ fieldKey: '', label: '', dataType: 'NUMBER' as FieldCatalogRow['dataType'], drlPath: '', allowedOps: '> < >= <= ==', allowedValues: '' })
  const [open, setOpen] = useState<'lookup' | 'provided' | 'field' | null>(null)
  const [busy, setBusy] = useState(false)
  const [formErr, setFormErr] = useState<string | null>(null)

  const load = useCallback(async () => {
    setErr(null)
    try {
      const [l, p, f, r] = await Promise.all([
        api.lookups(flowCode), api.provided(flowCode), api.fields(flowCode), api.requiredData(flowCode).catch(() => null),
      ])
      setLookups(l); setProvided(p); setFields(f); setReq(r)
    } catch (e) { setErr(errText(e)) } finally { setLoading(false) }
  }, [flowCode, api])

  useEffect(() => { setLoading(true); void load() }, [load])

  const keys = new Set([...lookups.map(l => l.targetName), ...provided.map(p => p.targetName)])
  const ownFields = fields.filter(f => f.flow !== null)
  const sharedFields = fields.filter(f => f.flow === null)

  async function run(action: () => Promise<unknown>, ok: string) {
    setBusy(true); setFormErr(null)
    try { await action(); flash(ok); setOpen(null); await load() }
    catch (e) { setFormErr(errText(e)) }
    finally { setBusy(false) }
  }

  async function remove(action: () => Promise<unknown>, ok: string, what: string) {
    if (!window.confirm(`Delete ${what}? The engine refuses (409) while an active rule still reads this key.`)) return
    setErr(null)
    try { await action(); flash(ok); await load() } catch (e) { setErr(errText(e)) }
  }

  // a parameter row: type required; a simple type needs a source property; a source property is one identifier
  const paramIssue = (p: LookupParamRequest): string | null => {
    const t = p.paramType.trim(); const s = (p.sourceProperty ?? '').trim()
    if (!t) return 'type is required'
    if (s && !IDENT.test(s)) return 'source property must be one request property name (no dots)'
    if (!s && SIMPLE.has(t)) return `${simpleName(t)} is a single value - set the request property that supplies it`
    return null
  }
  const lkParamIssues = lkParams.map(paramIssue)
  const lkValid = IDENT.test(lk.targetName) && !keys.has(lk.targetName) && !!lk.serviceClass.trim() && !!lk.methodName.trim()
    && lkParamIssues.every(x => x === null)
  const setParam = (i: number, patch: Partial<LookupParamRequest>) =>
    setLkParams(ps => ps.map((p, j) => j === i ? { ...p, ...patch } : p))
  const moveParam = (i: number, d: -1 | 1) => setLkParams(ps => {
    const j = i + d; if (j < 0 || j >= ps.length) return ps
    const c = [...ps]; [c[i], c[j]] = [c[j], c[i]]; return c
  })
  const lkBody = () => ({
    ...lk,
    params: lkParams.map(p => ({ paramType: p.paramType.trim(), sourceProperty: (p.sourceProperty ?? '').trim() || null })),
  })
  const pvValid = IDENT.test(pv.targetName) && !keys.has(pv.targetName) && !!pv.providedType.trim()
  const fdRoot = fd.drlPath ? rootOf({ drlPath: fd.drlPath, fieldKey: fd.fieldKey }) : ''
  const fdValid = !!fd.fieldKey.trim() && !!fd.label.trim() && !!fd.drlPath.trim() && !!fd.allowedOps.trim()

  const providedKeys = provided.map(p => p.targetName)
  const callLine = providedKeys.length === 0
    ? `${engine.resultType} result = ${engine.callVar}.execute(request);`
    : `${engine.resultType} result = ${engine.callVar}.execute(request, Map.of(${providedKeys.map(k => `"${k}", ${k}`).join(', ')}));`

  if (loading) return <div className="card" style={{ marginTop: 18 }}><div className="card-body"><span className="inline-load"><span className="spinner sm" /> loading context sources…</span></div></div>

  return (
    <>
      {/* ---------------- context sources ---------------- */}
      <div className="card" style={{ marginTop: 18 }}>
        <div className="card-head">
          <div>
            <h3>Context sources</h3>
            <div className="hint">How the engine builds this flow's rule context — no context class in the service</div>
          </div>
          <div className="flex" style={{ gap: 8 }}>
            <button className="btn btn-ghost sm" onClick={() => { setOpen(open === 'lookup' ? null : 'lookup'); setFormErr(null) }}><IconPlus width={14} height={14} /> Lookup</button>
            <button className="btn btn-ghost sm" onClick={() => { setOpen(open === 'provided' ? null : 'provided'); setFormErr(null) }}><IconPlus width={14} height={14} /> Provided value</button>
          </div>
        </div>
        <div className="card-body">
          {err && <div className="banner banner-err" style={{ marginBottom: 14 }}><IconClose width={16} height={16} /><div>{err}</div></div>}

          <div className="ctx-call mono">{callLine}</div>

          {open === 'lookup' && (
            <div className="ctx-form">
              <div className="ctx-form-title">New lookup <span className="faint">— {T}_FLOW_LOOKUP + {T}_FLOW_LOOKUP_PARAM · the engine calls this method and builds each argument from the request</span></div>
              <div className="ctx-form-grid">
                <input className="input" placeholder="Key (TARGET_NAME), e.g. riskProfile" value={lk.targetName} onChange={e => setLk({ ...lk, targetName: e.target.value.trim() })} />
                <input className="input mono" placeholder="Service class FQN, e.g. com.example.droolspoc.lookup.RiskLookupService" value={lk.serviceClass} onChange={e => setLk({ ...lk, serviceClass: e.target.value })} />
                <input className="input" placeholder="Method, e.g. riskProfile" value={lk.methodName} onChange={e => setLk({ ...lk, methodName: e.target.value.trim() })} />
              </div>

              <div className="ctx-params">
                <div className="ctx-params-head">
                  <span>Parameters <span className="faint">— in the method's order · leave the source property empty for a DTO (filled by property name) · set it to pass one request property as it is · no rows = no-argument method</span></span>
                  <button className="btn btn-ghost sm" onClick={() => setLkParams(ps => [...ps, { ...EMPTY_PARAM }])}><IconPlus width={13} height={13} /> Parameter</button>
                </div>
                {lkParams.length === 0 && <div className="faint" style={{ padding: '6px 0' }}>No parameters — the engine calls <span className="mono">{lk.methodName || 'method'}()</span>.</div>}
                {lkParams.map((p, i) => (
                  <div key={i}>
                    <div className="ctx-param-row">
                      <span className="ctx-arg-pos">{i + 1}</span>
                      <input className="input mono" placeholder="Type FQN, e.g. java.lang.String or com.example.droolspoc.lookup.dto.GetProduct"
                        value={p.paramType} onChange={e => setParam(i, { paramType: e.target.value })} />
                      <input className="input mono" placeholder="Source property (empty = DTO)"
                        value={p.sourceProperty ?? ''} onChange={e => setParam(i, { sourceProperty: e.target.value.trim() })} />
                      <button className="icon-btn" title="Move up" disabled={i === 0} onClick={() => moveParam(i, -1)}>↑</button>
                      <button className="icon-btn" title="Move down" disabled={i === lkParams.length - 1} onClick={() => moveParam(i, 1)}>↓</button>
                      <button className="icon-btn danger" title="Remove parameter" onClick={() => setLkParams(ps => ps.filter((_, j) => j !== i))}><IconTrash width={14} height={14} /></button>
                    </div>
                    {p.paramType.trim() && lkParamIssues[i] && <div className="addgrp-err" style={{ marginLeft: 30 }}>{lkParamIssues[i]}</div>}
                    {!lkParamIssues[i] && PRIMITIVE.has(p.paramType.trim()) && (
                      <div className="ctx-warn" style={{ marginLeft: 30 }}>{p.paramType.trim()} cannot take null: a request without {p.sourceProperty} fails. Prefer the wrapper type.</div>
                    )}
                  </div>
                ))}
                <div className="ctx-sig mono">{signature(lk.serviceClass, lk.methodName, lkParams)}</div>
              </div>
              {lk.targetName && keys.has(lk.targetName) && <div className="addgrp-err">Key <b>{lk.targetName}</b> is already used in this flow (lookups and provided values share one key space).</div>}
              {lk.targetName && !IDENT.test(lk.targetName) && <div className="addgrp-err">The key must be a Java identifier (letters, digits, _).</div>}
              {formErr && <div className="banner banner-err" style={{ marginTop: 10 }}><IconClose width={16} height={16} /><div>{formErr}</div></div>}
              <div className="flex" style={{ justifyContent: 'flex-end', gap: 8, marginTop: 10 }}>
                <button className="btn btn-ghost sm" onClick={() => setOpen(null)} disabled={busy}>Cancel</button>
                <button className="btn btn-primary sm" disabled={!lkValid || busy}
                  onClick={() => void run(() => api.addLookup(flowCode, lkBody()), `Lookup "${lk.targetName}" added`)}>
                  {busy ? <span className="spinner sm" /> : 'Validate & add'}</button>
              </div>
            </div>
          )}

          {open === 'provided' && (
            <div className="ctx-form">
              <div className="ctx-form-title">New provided value <span className="faint">— {T}_FLOW_PROVIDED · no method: the service passes it in execute(request, Map)</span></div>
              <div className="ctx-form-grid two">
                <input className="input" placeholder="Key (TARGET_NAME), e.g. settlement" value={pv.targetName} onChange={e => setPv({ ...pv, targetName: e.target.value.trim() })} />
                <input className="input mono" placeholder="Class FQN, e.g. com.example.droolspoc.model.SettlementQuote" value={pv.providedType} onChange={e => setPv({ ...pv, providedType: e.target.value })} />
              </div>
              {pv.targetName && keys.has(pv.targetName) && <div className="addgrp-err">Key <b>{pv.targetName}</b> is already used in this flow.</div>}
              {pv.targetName && !IDENT.test(pv.targetName) && <div className="addgrp-err">The key must be a Java identifier (letters, digits, _).</div>}
              {formErr && <div className="banner banner-err" style={{ marginTop: 10 }}><IconClose width={16} height={16} /><div>{formErr}</div></div>}
              <div className="flex" style={{ justifyContent: 'flex-end', gap: 8, marginTop: 10 }}>
                <button className="btn btn-ghost sm" onClick={() => setOpen(null)} disabled={busy}>Cancel</button>
                <button className="btn btn-primary sm" disabled={!pvValid || busy}
                  onClick={() => void run(() => api.addProvided(flowCode, pv), `Provided value "${pv.targetName}" added`)}>
                  {busy ? <span className="spinner sm" /> : 'Validate & add'}</button>
              </div>
            </div>
          )}

          <div className="ctx-sub">Lookups <span className="faint">· {T}_FLOW_LOOKUP · run in parallel per request</span></div>
          {lookups.length === 0 ? <div className="fl-empty-grp">No lookups for this flow.</div> : (
            <table className="table ctx-table">
              <thead><tr><th>Key</th><th>Method</th><th>Returns</th><th>Arguments (built from the request)</th><th>Rules</th><th></th></tr></thead>
              <tbody>
                {lookups.map(l => (
                  <tr key={l.id}>
                    <td><span className="ctx-key">{l.targetName}</span></td>
                    <td className="mono" title={`${l.serviceClass}.${l.methodName}(${l.params.map(p => p.paramType).join(', ')})`}>
                      {simpleName(l.serviceClass)}.<b>{l.methodName}</b>({l.params.map(p => simpleName(p.paramType)).join(', ')})
                    </td>
                    <td className="mono" title={l.valueType ?? ''}>{l.valueType ? simpleName(l.valueType) : <span className="ctx-chip err">unresolved</span>}</td>
                    <td className="ctx-props">
                      {l.params.length ? l.params.map(p => <ParamLine key={p.position} p={p} />) : <span className="faint">no parameters</span>}
                      {l.warnings.map(w => <div key={w} className="ctx-warn">{w}</div>)}
                    </td>
                    <td><UsedChip k={l.targetName} req={req} /></td>
                    <td className="cell-actions">
                      <button className="icon-btn danger" title="Delete lookup"
                        onClick={() => void remove(() => api.deleteLookup(l.id), `Lookup "${l.targetName}" deleted`, `lookup "${l.targetName}"`)}>
                        <IconTrash width={15} height={15} /></button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}

          <div className="ctx-sub" style={{ marginTop: 18 }}>Provided values <span className="faint">· {T}_FLOW_PROVIDED · passed by the service, never looked up</span></div>
          {provided.length === 0 ? <div className="fl-empty-grp">None — this flow is called with <span className="mono">execute(request)</span> only.</div> : (
            <table className="table ctx-table">
              <thead><tr><th>Key</th><th>Type the caller passes</th><th>Status</th><th>Rules</th><th></th></tr></thead>
              <tbody>
                {provided.map(p => (
                  <tr key={p.id}>
                    <td><span className="ctx-key prov">{p.targetName}</span></td>
                    <td className="mono" title={p.providedType}>{simpleName(p.providedType)}</td>
                    <td>{p.resolved ? <span className="ctx-chip run">class found</span> : <span className="ctx-chip err">unresolved</span>}</td>
                    <td><UsedChip k={p.targetName} req={req} /></td>
                    <td className="cell-actions">
                      <button className="icon-btn danger" title="Delete provided value"
                        onClick={() => void remove(() => api.deleteProvided(p.id), `Provided value "${p.targetName}" deleted`, `provided value "${p.targetName}"`)}>
                        <IconTrash width={15} height={15} /></button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      </div>

      {/* ---------------- field catalog ---------------- */}
      <div className="card" style={{ marginTop: 18 }}>
        <div className="card-head">
          <div>
            <h3>Field catalog</h3>
            <div className="hint">What the Rule Builder offers · the first part of each DRL path must be a context key</div>
          </div>
          <button className="btn btn-ghost sm" onClick={() => { setOpen(open === 'field' ? null : 'field'); setFormErr(null) }}><IconPlus width={14} height={14} /> Field</button>
        </div>
        <div className="card-body">
          {open === 'field' && (
            <div className="ctx-form">
              <div className="ctx-form-title">New field <span className="faint">— scoped to this flow</span></div>
              <div className="ctx-form-grid">
                <input className="input" placeholder="Field key, e.g. userLimit.limit" value={fd.fieldKey}
                  onChange={e => setFd({ ...fd, fieldKey: e.target.value.trim(), drlPath: fd.drlPath || '' })} />
                <input className="input" placeholder="Label, e.g. User Limit" value={fd.label} onChange={e => setFd({ ...fd, label: e.target.value })} />
                <input className="input mono" placeholder="DRL path, e.g. userLimit!.limit" value={fd.drlPath} onChange={e => setFd({ ...fd, drlPath: e.target.value.trim() })} />
                <select className="select" value={fd.dataType} onChange={e => setFd({ ...fd, dataType: e.target.value as FieldCatalogRow['dataType'] })}>
                  {['NUMBER', 'ENUM', 'BOOLEAN', 'STRING'].map(t => <option key={t} value={t}>{t}</option>)}
                </select>
                <input className="input mono" placeholder="Operators, e.g. > < >= <= ==" value={fd.allowedOps} onChange={e => setFd({ ...fd, allowedOps: e.target.value })} />
                <input className="input" placeholder="Allowed values (ENUM: A, B · BOOLEAN: Yes (true), No (false))" value={fd.allowedValues} onChange={e => setFd({ ...fd, allowedValues: e.target.value })} />
              </div>
              {fdRoot && !keys.has(fdRoot) && <div className="addgrp-err">Key <b>{fdRoot}</b> has no lookup or provided row in this flow — rules using this field will be rejected until you add one.</div>}
              {formErr && <div className="banner banner-err" style={{ marginTop: 10 }}><IconClose width={16} height={16} /><div>{formErr}</div></div>}
              <div className="flex" style={{ justifyContent: 'flex-end', gap: 8, marginTop: 10 }}>
                <button className="btn btn-ghost sm" onClick={() => setOpen(null)} disabled={busy}>Cancel</button>
                <button className="btn btn-primary sm" disabled={!fdValid || busy}
                  onClick={() => void run(() => api.addField({ ...fd, flowCode, allowedValues: fd.allowedValues || null }), `Field "${fd.fieldKey}" added`)}>
                  {busy ? <span className="spinner sm" /> : 'Add field'}</button>
              </div>
            </div>
          )}

          <table className="table ctx-table">
            <thead><tr><th>Field</th><th>Label</th><th>Type</th><th>DRL path</th><th>Context key</th><th></th></tr></thead>
            <tbody>
              {[...ownFields, ...sharedFields].map(f => {
                const root = rootOf(f)
                return (
                  <tr key={f.id}>
                    <td className="mono">{f.fieldKey}{f.flow === null && <span className="gtag"> shared</span>}</td>
                    <td>{f.label}</td>
                    <td><span className="badge badge-group">{f.dataType}</span></td>
                    <td className="mono">{f.drlPath}</td>
                    <td>{keys.has(root) ? <span className="ctx-key">{root}</span> : <span className="ctx-chip err" title={`No ${T}_FLOW_LOOKUP / ${T}_FLOW_PROVIDED row for this key`}>{root} · missing</span>}</td>
                    <td className="cell-actions">
                      {f.flow !== null && (
                        <button className="icon-btn danger" title="Delete field"
                          onClick={() => void remove(() => api.deleteField(f.id), `Field "${f.fieldKey}" deleted`, `field "${f.fieldKey}"`)}>
                          <IconTrash width={15} height={15} /></button>
                      )}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
          <p className="grp-note"><IconLayers width={13} height={13} /> Shared fields show in every flow; they are managed from the database / admin API.</p>
        </div>
      </div>
    </>
  )
}
