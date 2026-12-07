import { useCallback, useEffect, useState } from 'react'
import { BrowserRouter, Routes, Route, Navigate, useNavigate, useParams, useLocation } from 'react-router-dom'
import type { RuleView } from './api/ruleEngineApi'
import { isApprovalSubmission } from './api/ruleEngineApi'
import { EngineProvider, engineOfPath, useEngine } from './engine'
import type { EngineKind } from './engine'
import { buildFlowMetas, prettyFlow } from './data/catalog'
import type { FlowMeta, GroupMeta } from './data/catalog'
import Sidebar from './components/Sidebar'
import RulesList from './components/RulesList'
import RuleBuilder from './components/RuleBuilder'
import DecisionRuleBuilder from './components/DecisionRuleBuilder'
import FlowsList from './components/FlowsList'
import FlowDetail from './components/FlowDetail'
import GroupDetail from './components/GroupDetail'
import TestConsole from './components/TestConsole'
import DecisionTestConsole from './components/DecisionTestConsole'
import { IconCheck, IconClose } from './components/icons'

interface Data {
  flows: FlowMeta[]
  rules: RuleView[]
  loading: boolean
  error: string | null
  reload: () => Promise<void>
  flash: (m: string, error?: boolean) => void
}

/** Approval on (sentinel profile): the backend answers 202 + ApprovalSubmission and changes nothing yet. */
const outcome = (res: unknown, done: string): string =>
  isApprovalSubmission(res) ? `Sent for approval (set #${res.setId}) — ${done.toLowerCase()} after a checker approves` : done

/** The server's message of a failed call (e.g. 409 "Only one rule per key may be active ..."). */
const errText = (e: unknown) => (e instanceof Error ? e.message : String(e))

const findFlow = (flows: FlowMeta[], code?: string) =>
  code ? flows.find(f => f.flowCode === decodeURIComponent(code)) : undefined
const findGroup = (flow: FlowMeta | undefined, groupId?: string): GroupMeta | undefined =>
  flow && groupId ? flow.groups.find(g => String(g.id) === groupId) : undefined

/** Prefixes a rule-engine path with the current engine's route base ('' or '/decision'). */
function useRoute(): (path: string) => string {
  const { routeBase } = useEngine()
  return (path: string) => routeBase + path
}

// ---- builder route wrappers ----
function BuilderPage({ d }: { d: Data }) {
  const { ruleId } = useParams()
  const navigate = useNavigate()
  const location = useLocation()
  const R = useRoute()
  const backTo = (location.state as { from?: string } | null)?.from ?? R('/rules')
  const { kind } = useEngine()
  const editing = ruleId ? d.rules.find(r => String(r.id) === ruleId) ?? null : null
  if (ruleId && !editing) return <Navigate to={R('/rules')} replace />
  // the decision engine's rules return a value (4.5.0): their own builder
  const Builder = kind === 'decision' ? DecisionRuleBuilder : RuleBuilder
  return (
    <Builder
      flows={d.flows} editing={editing}
      onBack={() => navigate(backTo)} onCancel={() => navigate(backTo)}
      onSaved={async (msg) => { await d.reload(); d.flash(msg); navigate(backTo) }}
    />
  )
}

function FlowDetailPage({ d }: { d: Data }) {
  const { flowCode } = useParams()
  const navigate = useNavigate()
  const { api } = useEngine()
  const R = useRoute()
  const flow = findFlow(d.flows, flowCode)
  if (!flow) return <Navigate to={R('/flows')} replace />
  return (
    <FlowDetail
      flow={flow} rules={d.rules} flash={d.flash}
      onBack={() => navigate(R('/flows'))}
      onOpenGroup={(g) => navigate(R(`/flows/${encodeURIComponent(flow.flowCode)}/g/${g.id}`))}
      onAddGroup={async (code, shared) => {
        const res = shared ? await api.addSharedGroup(code) : await api.addGroup(flow.flowCode, code)
        await d.reload(); d.flash(outcome(res, `Group "${code}" added`))
      }}
      onDeleteGroup={async (g) => { const res = await api.deleteGroup(g.id, true); await d.reload(); d.flash(outcome(res, `Group "${g.code}" deleted`)) }}
      onToggleGroup={async (g) => {
        try { const res = await api.setGroupActive(g.id, !g.active); await d.reload(); d.flash(outcome(res, `Group "${g.code}" ${g.active ? 'disabled' : 'enabled'}`)) }
        catch (e) { d.flash(`Group "${g.code}" not ${g.active ? 'disabled' : 'enabled'}: ${errText(e)}`, true) }
      }}
      onToggleFlow={async () => { await api.setFlowActive(flow.flowCode, !flow.active); await d.reload(); d.flash(`Flow ${flow.active ? 'disabled' : 'enabled'}`) }}
      onDeleteFlow={async () => { await api.deleteFlow(flow.flowCode, true); await d.reload(); d.flash(`Flow "${flow.flowCode}" deleted`); navigate(R('/flows')) }}
    />
  )
}

function GroupDetailPage({ d }: { d: Data }) {
  const { flowCode, groupId } = useParams()
  const navigate = useNavigate()
  const { api } = useEngine()
  const R = useRoute()
  const flow = findFlow(d.flows, flowCode)
  const group = findGroup(flow, groupId)
  if (!flow || !group) return <Navigate to={R('/flows')} replace />
  const base = R(`/flows/${encodeURIComponent(flow.flowCode)}/g/${group.id}`)
  return (
    <GroupDetail
      flow={flow} group={group} rules={d.rules}
      onBack={() => navigate(R(`/flows/${encodeURIComponent(flow.flowCode)}`))}
      onEditRule={(r) => navigate(R(`/rules/${r.id}/edit`), { state: { from: base } })}
      onAddRule={() => navigate(`${base}/new`)}
      onDeleteRule={async (r) => {
        try { const res = await api.deleteRule(r.id); await d.reload(); d.flash(outcome(res, `"${r.ruleName}" deleted`)) }
        catch (e) { d.flash(`"${r.ruleName}" not deleted: ${errText(e)}`, true) }
      }}
      onToggleRule={async (r) => {
        try { const res = await api.setRuleActive(r.id, !r.active); await d.reload(); d.flash(outcome(res, `"${r.ruleName}" ${r.active ? 'disabled' : 'enabled'}`)) }
        catch (e) { d.flash(`"${r.ruleName}" not ${r.active ? 'disabled' : 'enabled'}: ${errText(e)}`, true) }
      }}
    />
  )
}

function NewRuleInGroupPage({ d }: { d: Data }) {
  const { flowCode, groupId } = useParams()
  const navigate = useNavigate()
  const { kind } = useEngine()
  const R = useRoute()
  const flow = findFlow(d.flows, flowCode)
  const group = findGroup(flow, groupId)
  if (!flow || !group) return <Navigate to={R('/flows')} replace />
  const back = R(`/flows/${encodeURIComponent(flow.flowCode)}/g/${group.id}`)
  const Builder = kind === 'decision' ? DecisionRuleBuilder : RuleBuilder
  return (
    <Builder
      flows={d.flows} editing={null} presetFlow={flow.flowCode} presetGroup={group.code}
      onBack={() => navigate(back)} onCancel={() => navigate(back)}
      onSaved={async (msg) => { await d.reload(); d.flash(msg); navigate(back) }}
    />
  )
}

function pageTitle(fullPath: string, routeBase: string, rules: RuleView[], flows: FlowMeta[], kind: EngineKind): string {
  // the rule engine's own paths; the decision engine's are the same under /decision
  const path = routeBase && fullPath.startsWith(routeBase) ? (fullPath.slice(routeBase.length) || '/') : fullPath
  if (path === '/rules') return 'Rules'
  if (path === '/rules/new') return kind === 'decision' ? 'Decision Builder' : 'Visual Rule Builder'
  if (path.startsWith('/rules/') && path.endsWith('/edit')) {
    const id = path.slice('/rules/'.length, -'/edit'.length)
    const r = rules.find(x => String(x.id) === id)
    return r ? `Edit · ${r.ruleName}` : 'Edit rule'
  }
  if (path === '/flows') return 'Flows'
  if (path.startsWith('/flows/')) {
    const seg = path.split('/').filter(Boolean)   // flows, {code}, g, {id}, new?
    const flow = flows.find(f => f.flowCode === decodeURIComponent(seg[1] ?? ''))
    if (seg[4] === 'new') return kind === 'decision' ? 'New decision rule' : 'New rule'
    if (seg[2] === 'g' && seg[3] && flow) {
      const g = flow.groups.find(x => String(x.id) === seg[3])
      if (g) return g.code
    }
    if (flow) return flow.label
    if (seg[1]) return prettyFlow(decodeURIComponent(seg[1]))
  }
  if (path === '/test') return 'Test Console'
  return 'Rules'
}

function Shell({ d }: { d: Data }) {
  const location = useLocation()
  const navigate = useNavigate()
  const engine = useEngine()
  const { api } = engine
  const R = useRoute()
  const connected = !d.loading && !d.error
  const onRulesHome = location.pathname === R('/rules')

  return (
    <div className="main">
      <header className="topbar">
        <div>
          <div className="crumb">{engine.name}</div>
          <h1>{pageTitle(location.pathname, engine.routeBase, d.rules, d.flows, engine.kind)}</h1>
        </div>
        <div className="flex">
          <span className={'conn ' + (connected ? 'live' : 'down')}>
            <span className="dot" /> {connected ? `${engine.name} connected` : `${engine.name} offline`}
          </span>
          {onRulesHome && connected && (
            <button className="btn btn-primary" onClick={() => navigate(R('/rules/new'))}>+ New Rule</button>
          )}
        </div>
      </header>

      <div className="content">
        {d.loading ? (
          <div className="center-state">
            <div><div className="spinner" /><div className="state-title">Connecting to the {engine.name.toLowerCase()}…</div>
            <div className="state-sub">Loading flows and rules from the backend.</div></div>
          </div>
        ) : d.error ? (
          <div className="center-state">
            <div>
              <div className="state-ico-err"><IconClose width={26} height={26} /></div>
              <div className="state-title">Can't reach the {engine.name.toLowerCase()}</div>
              <div className="state-sub">
                The API at <span className="code-inline">localhost:8080{engine.adminBase}</span> didn't respond.{' '}
                {engine.backendHint}
                <br /><span style={{ color: 'var(--text-3)' }}>{d.error}</span>
              </div>
              <button className="btn btn-primary" onClick={() => void d.reload()} style={{ margin: '0 auto' }}>Retry</button>
            </div>
          </div>
        ) : (
          <Routes>
            <Route path={engine.routeBase || '/'} element={<Navigate to={R('/rules')} replace />} />
            <Route path={R('/rules')} element={
              <RulesList
                rules={d.rules} flows={d.flows}
                onNew={() => navigate(R('/rules/new'))}
                onEdit={(r) => navigate(R(`/rules/${r.id}/edit`))}
                onDelete={async (r) => { const res = await api.deleteRule(r.id); await d.reload(); d.flash(outcome(res, `"${r.ruleName}" deleted`)) }}
                onToggle={async (r) => {
                  try { const res = await api.setRuleActive(r.id, !r.active); await d.reload(); d.flash(outcome(res, `"${r.ruleName}" ${r.active ? 'disabled' : 'enabled'}`)) }
                  catch (e) { d.flash(`"${r.ruleName}" not ${r.active ? 'disabled' : 'enabled'}: ${errText(e)}`, true) }
                }}
              />
            } />
            <Route path={R('/rules/new')} element={<BuilderPage d={d} />} />
            <Route path={R('/rules/:ruleId/edit')} element={<BuilderPage d={d} />} />
            <Route path={R('/flows')} element={<FlowsList flows={d.flows} rules={d.rules} onOpen={(fc) => navigate(R(`/flows/${encodeURIComponent(fc)}`))} />} />
            <Route path={R('/flows/:flowCode')} element={<FlowDetailPage d={d} />} />
            <Route path={R('/flows/:flowCode/g/:groupId')} element={<GroupDetailPage d={d} />} />
            <Route path={R('/flows/:flowCode/g/:groupId/new')} element={<NewRuleInGroupPage d={d} />} />
            <Route path={R('/test')} element={engine.kind === 'decision' ? <DecisionTestConsole rules={d.rules} flows={d.flows} /> : <TestConsole rules={d.rules} />} />
            <Route path="*" element={<Navigate to={R('/rules')} replace />} />
          </Routes>
        )}
      </div>
    </div>
  )
}

/** One engine's data (flows + rules) and screens. Remounted (key) when the user switches engine. */
function Workspace() {
  const { api } = useEngine()
  const [flows, setFlows] = useState<FlowMeta[]>([])
  const [rules, setRules] = useState<RuleView[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [toast, setToast] = useState<{ msg: string; error: boolean } | null>(null)
  const [first, setFirst] = useState(true)

  const load = useCallback(async () => {
    if (first) setLoading(true)
    setError(null)
    try {
      const metas = buildFlowMetas(await api.listFlows())
      const groupIds = [...new Set(metas.flatMap(f => f.groups.map(g => g.id)))]
      const arrays = await Promise.all(groupIds.map(id => api.rulesInGroup(id)))
      setFlows(metas)
      setRules(arrays.flat())
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : String(err))
    } finally { setLoading(false); setFirst(false) }
  }, [first, api])

  useEffect(() => { void load() }, [load])

  const flash = useCallback((msg: string, error = false) => {
    setToast({ msg, error })
    setTimeout(() => setToast(t => (t && t.msg === msg ? null : t)), error ? 8000 : msg.startsWith('Sent for approval') ? 5200 : 2600)
  }, [])

  const d: Data = { flows, rules, loading, error, reload: load, flash }

  return (
    <>
      <Shell d={d} />
      {toast && (
        <div style={{
          position: 'fixed', bottom: 24, left: '50%', transform: 'translateX(-50%)',
          background: toast.error ? '#b4232f' : '#11182a', color: '#fff', padding: '11px 18px', borderRadius: 10,
          display: 'flex', alignItems: 'center', gap: 9, fontWeight: 600, fontSize: 13.5, maxWidth: 'min(760px, 90vw)',
          boxShadow: '0 12px 32px rgba(17,24,42,.28)', zIndex: 50,
        }} role={toast.error ? 'alert' : 'status'} onClick={() => setToast(null)}>
          {toast.error ? <IconClose width={16} height={16} style={{ flex: 'none' }} /> : <IconCheck width={16} height={16} style={{ flex: 'none' }} />} {toast.msg}
        </div>
      )}
    </>
  )
}

/** The URL decides the engine: /decision/... = decision engine, everything else = rule engine. */
const SIDEBAR_KEY = 'rule-builder-ui.sidebar-collapsed'

/** The sidebar can be folded to an icon rail; the choice is remembered in this browser. */
function useSidebarCollapsed(): [boolean, () => void] {
  const [collapsed, setCollapsed] = useState<boolean>(() => {
    try {
      const v = localStorage.getItem(SIDEBAR_KEY)
      if (v !== null) return v === '1'
    } catch { /* storage unavailable */ }
    return window.innerWidth < 1280            // small screens start folded
  })
  const toggle = useCallback(() => setCollapsed(c => {
    try { localStorage.setItem(SIDEBAR_KEY, c ? '0' : '1') } catch { /* storage unavailable */ }
    return !c
  }), [])
  return [collapsed, toggle]
}

function Layout() {
  const kind: EngineKind = engineOfPath(useLocation().pathname)
  const [collapsed, toggle] = useSidebarCollapsed()
  return (
    <div className={'app' + (collapsed ? ' collapsed' : '')}>
      <Sidebar collapsed={collapsed} onToggle={toggle} />
      <EngineProvider kind={kind}>
        <Workspace key={kind} />
      </EngineProvider>
    </div>
  )
}

export default function App() {
  return (
    <BrowserRouter>
      <Layout />
    </BrowserRouter>
  )
}
