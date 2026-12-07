// -----------------------------------------------------------------------------
// Client-side preview helpers for the recursive condition tree.
//  - toJson()      : instant Source JSON (what gets saved as SOURCE_JSON)
//  - generateDrl() : OFFLINE fallback only (map form, #flow guard); the live DRL + compile result come
//                    from POST /admin/rules/preview (server-authoritative)
//  - validate()    : light client gate before we bother the engine
//  - cleanSpec()   : normalise the spec before sending / storing
//  - label helpers : used by the Plain-English preview
// -----------------------------------------------------------------------------
import type {
  BuilderRuleSpec, ConditionNode, ConditionLeaf, FieldCatalogRow,
} from '../api/ruleEngineApi'
import { isGroup } from '../api/ruleEngineApi'
import { fieldByKey, OPERATOR_LABELS } from '../data/catalog'
import type { FlowMeta } from '../data/catalog'

const NEG: Record<string, string> = {
  '>': '<=', '<': '>=', '>=': '<', '<=': '>', '==': '!=', '!=': '==',
}

// ---- normalise ---------------------------------------------------------------
export function cleanNode(node: ConditionNode): ConditionNode {
  if (isGroup(node)) {
    return { type: 'GROUP', operator: node.operator, children: node.children.map(cleanNode) }
  }
  const o: ConditionLeaf = { type: 'CONDITION', field: node.field, operator: node.operator }
  if (node.valueField) o.valueField = node.valueField
  else o.value = node.value
  return o
}

export function cleanSpec(spec: BuilderRuleSpec): BuilderRuleSpec {
  return {
    ruleName: spec.ruleName?.trim() || undefined,
    flow: spec.flow,
    agendaGroup: spec.agendaGroup,
    salience: spec.salience ?? 0,
    conditionTree: cleanNode(spec.conditionTree),
    then: { decision: spec.then.decision, message: spec.then.message },
    ...(spec.otherwise ? { otherwise: { decision: spec.otherwise.decision, message: spec.otherwise.message } } : {}),
  }
}

export function toJson(spec: BuilderRuleSpec): string {
  return JSON.stringify(cleanSpec(spec), null, 2)
}

// ---- offline DRL fallback (mirrors RuleDrlGenerator, library 4.2) ----------
// The rule session's only fact is the context map. Each catalog path becomes a typed read of one
// key, guarded by a null check:  (this["userLimit"] != null && ((x.UserLimit) this["userLimit"]).limit > 5)
// and every rule first checks the flow it belongs to:  this["#flow"] == "<flowId>".

/** key -> Java type FQN (lookup return type or PROVIDED_TYPE); unknown keys are read untyped. */
export type KeyTypes = Record<string, string>

const FLOW_KEY = '#flow'

function access(path: string, types: KeyTypes, guards: Set<string>): string {
  const p = path.trim()
  const dot = p.indexOf('.')
  const root = (dot < 0 ? p : p.slice(0, dot)).replace(/!/g, '').trim()
  const rest = dot < 0 ? '' : p.slice(dot + 1)
  guards.add(root)
  const read = types[root] ? `((${types[root]}) this["${root}"])` : `this["${root}"]`
  return rest ? `${read}.${rest}` : read
}

function literal(leaf: ConditionLeaf, fields: FieldCatalogRow[]): string {
  const f = fieldByKey(fields, leaf.field)
  const v = leaf.value
  if (v === undefined || v === '') return '""'
  if (typeof v === 'boolean') return String(v)
  if (f && (f.dataType === 'NUMBER' || f.dataType === 'BOOLEAN')) return String(v)
  if (typeof v === 'number') return String(v)
  return `"${String(v).replace(/"/g, '\\"')}"`
}

function genNode(node: ConditionNode, fields: FieldCatalogRow[], types: KeyTypes, negate: boolean): string {
  if (isGroup(node)) {
    const effective = negate ? (node.operator === 'AND' ? 'OR' : 'AND') : node.operator
    const joiner = effective === 'AND' ? ' && ' : ' || '
    return '(' + node.children.map(c => genNode(c, fields, types, negate)).join(joiner) + ')'
  }
  const guards = new Set<string>()
  const left = access(fieldByKey(fields, node.field)?.drlPath ?? node.field, types, guards)
  const right = node.valueField
    ? access(fieldByKey(fields, node.valueField)?.drlPath ?? node.valueField, types, guards)
    : literal(node, fields)
  const op = negate ? (NEG[node.operator] ?? node.operator) : node.operator
  // the guard is never negated: missing data makes the condition false in both branches
  const guard = [...guards].map(r => `this["${r}"] != null && `).join('')
  return `(${guard}${left} ${op} ${right})`
}

function thenBlock(decision: string, message?: string): string {
  // the decision goes to the library-owned RuleResult global
  const msg = message ? `"${message.replace(/"/g, '\\"')}"` : 'null'
  return `        result.${decision === 'block' ? 'block' : 'allow'}(${msg});`
}

function renderRule(name: string, group: string, salience: number, flowId: number,
                    predicate: string, decision: string, message?: string): string {
  return [
    `rule "${name}"`,
    `    agenda-group "${group}"`,
    `    salience ${salience}`,
    `    when`,
    `        $ctx : java.util.Map(`,
    `            this["${FLOW_KEY}"] == "${flowId}",`,
    `            ${predicate}`,
    `        )`,
    `    then`,
    thenBlock(decision, message),
    `end`,
  ].join('\n')
}

/** Where the generated DRL lives: the rule engine's defaults, or the decision engine's own package and result class. */
export interface DrlTarget { drlPackage: string; resultClass: string }
const RULE_ENGINE_TARGET: DrlTarget = { drlPackage: 'leads.ruleengine.generated', resultClass: 'leads.ruleengine.core.context.RuleResult' }

export function generateDrl(spec: BuilderRuleSpec, flow: FlowMeta, fields: FieldCatalogRow[], types: KeyTypes = {},
                            target: DrlTarget = RULE_ENGINE_TARGET): string {
  const name = `${flow.flowCode}.${spec.agendaGroup}::${spec.ruleName?.trim() || 'Untitled rule'}`
  const salience = spec.salience ?? 0
  const header = `package ${target.drlPackage};\n\nglobal ${target.resultClass} result;\n\n`
  const rules = [
    renderRule(name, spec.agendaGroup, salience, flow.id,
      genNode(spec.conditionTree, fields, types, false), spec.then.decision, spec.then.message),
  ]
  if (spec.otherwise) {
    rules.push(renderRule(`${name} - otherwise`, spec.agendaGroup, salience, flow.id,
      genNode(spec.conditionTree, fields, types, true), spec.otherwise.decision, spec.otherwise.message))
  }
  return header + rules.join('\n\n') + '\n'
}

// ---- Plain-English label helpers (used by PreviewPanel) ----------------------
export function fieldLabel(leaf: ConditionLeaf, fields: FieldCatalogRow[]): string {
  return fieldByKey(fields, leaf.field)?.label ?? leaf.field
}

export function opLabel(op: string): string {
  return OPERATOR_LABELS[op] ?? op
}

export function valueLabel(leaf: ConditionLeaf, fields: FieldCatalogRow[]): string {
  if (leaf.valueField) return `the ${fieldByKey(fields, leaf.valueField)?.label ?? leaf.valueField}`
  const f = fieldByKey(fields, leaf.field)
  const v = leaf.value
  if (typeof v === 'boolean') return v ? 'Yes' : 'No'
  if (f?.dataType === 'BOOLEAN') return v === 1 || v === '1' || v === 'true' ? 'Yes' : 'No'
  if (f?.dataType === 'NUMBER') return typeof v === 'number' ? v.toLocaleString() : String(v ?? '')
  return `"${v ?? ''}"`
}

// ---- client-side validation (server does the real compile check) ------------
export function validateNode(node: ConditionNode, fields: FieldCatalogRow[]): string | null {
  if (isGroup(node)) {
    if (node.children.length === 0) return 'Every group needs at least one condition.'
    for (const c of node.children) {
      const e = validateNode(c, fields)
      if (e) return e
    }
    return null
  }
  if (!node.field) return 'Every condition needs a field.'
  if (!node.valueField && (node.value === undefined || node.value === '')) {
    return `Set a value for "${fieldByKey(fields, node.field)?.label ?? node.field}".`
  }
  return null
}

export function validate(spec: BuilderRuleSpec, fields: FieldCatalogRow[]): { valid: boolean; error: string | null } {
  if (!spec.ruleName?.trim()) return { valid: false, error: 'Rule name is required.' }
  const treeErr = validateNode(spec.conditionTree, fields)
  if (treeErr) return { valid: false, error: treeErr }
  if (!spec.then.message?.trim()) return { valid: false, error: 'The THEN outcome needs a message.' }
  return { valid: true, error: null }
}
