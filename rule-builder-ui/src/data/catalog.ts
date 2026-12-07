// -----------------------------------------------------------------------------
// Pure helpers over data fetched from the backend. Every list the UI shows comes
// from the API (GET /admin/flows, /admin/groups/{id}/rules, /admin/flows/{code}/fields).
// -----------------------------------------------------------------------------
import type { FieldCatalogRow, FlowView } from '../api/ruleEngineApi'

export interface GroupMeta {
  id: number
  code: string          // group code (COMMON, TRANSFER, …) — the Drools agenda-group
  orderNo: number
  shared: boolean       // flow_id NULL = runs for every flow
  active: boolean
}

export interface FlowMeta {
  id: number
  flowCode: string
  flowName: string          // == flowCode (kept for readability across screens)
  label: string
  requestClass: string | null   // routing key (FQN of the request the service passes to execute)
  requestSimpleName: string     // short class name, for display
  active: boolean
  groups: GroupMeta[]       // shared groups first, then the flow's own, in firing order
}

export function simpleName(fqn: string): string {
  if (!fqn) return ''
  const i = fqn.lastIndexOf('.')
  return i >= 0 ? fqn.slice(i + 1) : fqn
}

/** TRANSFER_TRANSACTION -> "Transfer Transaction" */
export function prettyFlow(name: string): string {
  return name.toLowerCase().split(/[_\s]+/)
    .map(w => w.charAt(0).toUpperCase() + w.slice(1))
    .join(' ')
}

/** Turn GET /admin/flows (FlowView[]) into the FlowMeta list the UI uses. */
export function buildFlowMetas(flows: FlowView[]): FlowMeta[] {
  return flows.map(f => ({
    id: f.id,
    flowCode: f.flowCode,
    flowName: f.flowCode,
    label: f.label && f.label.trim() ? f.label : prettyFlow(f.flowCode),
    requestClass: f.requestClass ?? null,
    requestSimpleName: f.requestClass ? simpleName(f.requestClass) : '—',
    active: f.active,
    groups: (f.groups ?? []).map(g => ({
      id: g.id, code: g.groupCode, orderNo: g.orderNo, shared: g.shared, active: g.active,
    })),
  }))
}

export function fieldByKey(fields: FieldCatalogRow[], key: string): FieldCatalogRow | undefined {
  return fields.find(f => f.fieldKey === key)
}

/** Context key a catalog field reads: first DRL_PATH segment, '!' stripped (userLimit!.limit -> userLimit). */
export function rootOf(f: Pick<FieldCatalogRow, 'drlPath' | 'fieldKey'>): string {
  const path = (f.drlPath || f.fieldKey).replace(/!/g, '').trim()
  const i = path.indexOf('.')
  return i < 0 ? path : path.slice(0, i)
}

export const OPERATOR_LABELS: Record<string, string> = {
  '>': 'is greater than', '<': 'is less than',
  '>=': 'is at least', '<=': 'is at most',
  '==': 'is equal to', '!=': 'is not',
}

// ---- Shared color system (flows, groups) — used across all screens ----------
export const FLOW_ACCENT: Record<string, string> = {
  TRANSFER_TRANSACTION: '#2056d6',
  LOAN_APPLICATION: '#b5790b',
  ACCOUNT_CLOSURE: '#6d49d4',
  // decision engine flows
  CARD_ISSUANCE: '#0f9d6c',
  CASH_WITHDRAWAL: '#c2410c',
  DEPOSIT_OPENING: '#0e7490',
}
export const GROUP_COLOR: Record<string, string> = {
  COMMON: '#6d49d4', SECURITY: '#0e7490', TRANSFER: '#2056d6', VELOCITY: '#c98400',
  COMPLIANCE: '#e03b4b', LOAN: '#0f9d6c', CLOSURE: '#7c5cff',
  // decision engine groups
  OFFER: '#0f9d6c', ELIGIBILITY: '#b5790b', LIMITS: '#c98400', PRODUCT: '#2056d6',
}
export const accentOf = (flowName: string): string => FLOW_ACCENT[flowName] ?? '#2056d6'
export const groupColor = (g: string): string => GROUP_COLOR[g] ?? '#64748b'
