// -----------------------------------------------------------------------------
// The two engines of com.leads:rule-engine 5.0.0, side by side in one UI.
//   Rule Engine     - ruleEngine.execute(...)      admin API /admin/...          tables META_RULE_* / DEFN_RULE_*      UI routes /rules, /flows, /test
//   Decision Engine - decisionEngine.execute(...)  admin API /admin/decision/... tables META_DECISION_* / DEFN_DECISION_*  UI routes /decision/rules, ...
// Every screen (rules, builder, flows, groups, context sources) is shared; it reads the engine from this context,
// so the same screen talks to the right admin API and shows the right table / class names.
// -----------------------------------------------------------------------------
import { createContext, useContext } from 'react'
import type { ReactNode } from 'react'
import type { AdminApi } from './api/ruleEngineApi'
import { ruleAdminApi, decisionAdminApi } from './api/ruleEngineApi'

export type EngineKind = 'rule' | 'decision'

export interface EngineConfig {
  kind: EngineKind
  name: string            // shown in the sidebar and the top bar
  routeBase: string       // '' or '/decision' - prefix of every UI route of this engine
  adminBase: string       // admin API prefix (vite proxies /admin to the backend)
  tablePrefix: string     // RULE / DECISION  -> (5.0.0) META_RULE_FLOW_LOOKUP / DEFN_RULE_GROUP, META_DECISION_FLOW_LOOKUP, ...
  callVar: string         // ruleEngine / decisionEngine
  resultType: string      // RuleResult / Map<String, Object> (decision engine)
  resultClass: string     // the DRL global's class
  drlPackage: string      // package of the generated DRL
  backendHint: string     // what must be running for this engine
  api: AdminApi
}

export const ENGINES: Record<EngineKind, EngineConfig> = {
  rule: {
    kind: 'rule',
    name: 'Rule Engine',
    routeBase: '',
    adminBase: '/admin',
    tablePrefix: 'RULE',
    callVar: 'ruleEngine',
    resultType: 'RuleResult',
    resultClass: 'leads.ruleengine.core.context.RuleResult',
    drlPackage: 'leads.ruleengine.generated',
    backendHint: 'Start the POC 1 DRL backend (rule-engine.enabled: true), then retry.',
    api: ruleAdminApi,
  },
  decision: {
    kind: 'decision',
    name: 'Decision Engine',
    routeBase: '/decision',
    adminBase: '/admin/decision',
    tablePrefix: 'DECISION',
    callVar: 'decisionEngine',
    resultType: 'Map<String, Object>',
    resultClass: 'leads.ruleengine.decision.context.DecisionOutput',
    drlPackage: 'leads.ruleengine.decision.generated',
    backendHint: 'Start the POC 1 DRL backend (rule-engine 5.0.0) with decision-engine.enabled: true and the META_DECISION_* / DEFN_DECISION_* '
      + 'tables (db/sentinel-oracle/decision_setup.bat, D01-D05), then retry.',
    api: decisionAdminApi,
  },
}

/** /decision and /decision/... belong to the decision engine; every other path to the rule engine. */
export function engineOfPath(pathname: string): EngineKind {
  return pathname === '/decision' || pathname.startsWith('/decision/') ? 'decision' : 'rule'
}

const EngineContext = createContext<EngineConfig>(ENGINES.rule)

export function EngineProvider({ kind, children }: { kind: EngineKind; children: ReactNode }) {
  return <EngineContext.Provider value={ENGINES[kind]}>{children}</EngineContext.Provider>
}

/** The engine of the screen being rendered (rule engine outside any provider). */
export function useEngine(): EngineConfig {
  return useContext(EngineContext)
}
