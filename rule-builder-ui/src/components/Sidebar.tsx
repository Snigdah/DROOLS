import { NavLink } from 'react-router-dom'
import { IconRules, IconBuilder, IconFlows, IconShield, IconBolt, IconPanel } from './icons'
import { ENGINES } from '../engine'
import type { EngineConfig } from '../engine'

// The same four screens for each engine; the decision engine's live under /decision.
const NAV = (e: EngineConfig): { to: string; label: string; Icon: typeof IconRules }[] => [
  { to: e.routeBase + '/rules',     label: 'Rules',           Icon: IconRules },
  { to: e.routeBase + '/rules/new', label: e.kind === 'decision' ? 'Decision Builder' : 'Rule Builder', Icon: IconBuilder },
  { to: e.routeBase + '/flows',     label: 'Flows & Routing', Icon: IconFlows },
  { to: e.routeBase + '/test',      label: 'Test Console',    Icon: IconBolt },
]

export default function Sidebar({ collapsed, onToggle }: { collapsed: boolean; onToggle: () => void }) {
  return (
    <aside className="sidebar" aria-label="Navigation">
      <div className="brand">
        <div className="brand-mark"><IconShield width={20} height={20} /></div>
        <div className="brand-text">
          <div className="brand-name">Rule Engine</div>
          <div className="brand-sub">LEADS Corporation</div>
        </div>
        <button type="button" className="side-toggle" onClick={onToggle}
          title={collapsed ? 'Show the sidebar' : 'Hide the sidebar'} aria-label={collapsed ? 'Show the sidebar' : 'Hide the sidebar'}
          aria-expanded={!collapsed}>
          <IconPanel width={17} height={17} />
        </button>
      </div>

      {[ENGINES.rule, ENGINES.decision].map((e, i) => (
        <div key={e.kind} style={{ display: 'contents' }}>
          <div className="nav-label" style={i > 0 ? { marginTop: 10 } : undefined} title={e.name}><span>{e.name}</span></div>
          {NAV(e).map(({ to, label, Icon }) => (
            <NavLink
              key={to}
              to={to}
              end={to === e.routeBase + '/rules'}
              className={({ isActive }) => 'nav-item' + (isActive ? ' active' : '')}
              title={collapsed ? `${e.name} · ${label}` : undefined}
            >
              <Icon /><span className="nav-text">{label}</span>
            </NavLink>
          ))}
        </div>
      ))}

      <div className="sidebar-foot">
        <div><b>POC 1 · DRL</b></div>
        <div>com.example.droolspoc</div>
        <div style={{ marginTop: 6 }}>rule-engine 5.0.0 · Drools 10.2</div>
      </div>
    </aside>
  )
}
