// -----------------------------------------------------------------------------
// Helpers for decision rules (rule-engine 4.5.0, return-based): the builder's spec, value nodes, kinds,
// normalising and the client-side check. The server (POST /admin/decision/rules/preview) does the real
// compile check; this only stops obviously incomplete rules before we bother it.
//
// Kinds mirror DecisionDrlGenerator: a value is a NUMBER, STRING or BOOLEAN (or null, which fits every key).
//   NUMBER, INTEGER, LONG, DOUBLE keys take numbers (INTEGER / LONG are rounded HALF_UP by the engine)
//   STRING keys take text - and since rule-engine 4.5.1 also a number or true/false, written as plain text
//   BOOLEAN keys take true/false or a condition.
// -----------------------------------------------------------------------------
import type {
  ArithOp, ConditionNode, DecisionBranch, DecisionRuleSpec, FieldCatalogRow, ResultView, ValueNode,
} from '../api/ruleEngineApi'
import { fieldByKey } from '../data/catalog'
import { cleanNode, validateNode } from './drlPreview'
import { toFormula } from './formula'

/** A formula the user is still typing that does not parse yet: kept as a marked literal so the check can say why. */
const INVALID = '\u0000formula:'
export const invalidValue = (message: string): ValueNode => ({ type: 'LITERAL', value: INVALID + message })
export const invalidMessage = (v: ValueNode): string | null =>
  v.type === 'LITERAL' && typeof v.value === 'string' && v.value.startsWith(INVALID) ? v.value.slice(INVALID.length) : null

export type ValueKind = 'NUMBER' | 'STRING' | 'BOOLEAN'

export const RESULT_TYPES = ['NUMBER', 'INTEGER', 'LONG', 'DOUBLE', 'STRING', 'BOOLEAN'] as const

export const ARITH_OPS: { op: ArithOp; label: string }[] = [
  { op: '+', label: '+' }, { op: '-', label: '−' }, { op: '*', label: '×' }, { op: '/', label: '÷' },
]
export const arithLabel = (op: string) => ARITH_OPS.find(o => o.op === op)?.label ?? op

/** The kind of values a result key holds. */
export function kindOfType(dataType: string | undefined | null): ValueKind {
  const t = (dataType ?? '').toUpperCase()
  if (t === 'STRING') return 'STRING'
  if (t === 'BOOLEAN') return 'BOOLEAN'
  return 'NUMBER'
}

/** The kind of a catalog field (ENUM fields hold text). */
export function kindOfField(f: FieldCatalogRow | undefined): ValueKind | null {
  if (!f) return null
  if (f.dataType === 'NUMBER') return 'NUMBER'
  if (f.dataType === 'BOOLEAN') return 'BOOLEAN'
  return 'STRING'
}

export const fieldsOfKind = (fields: FieldCatalogRow[], kind: ValueKind) => fields.filter(f => kindOfField(f) === kind)

/** A fresh value for a key of this kind: 0, empty text or false. */
export function blankValue(kind: ValueKind): ValueNode {
  return { type: 'LITERAL', value: kind === 'NUMBER' ? 0 : kind === 'BOOLEAN' ? false : '' }
}

/** A fresh value of the given editor type. */
export function newValueOfType(type: ValueNode['type'] | 'NULL', kind: ValueKind, fields: FieldCatalogRow[],
                               blankCondition: () => ConditionNode): ValueNode {
  switch (type) {
    case 'NULL': return { type: 'LITERAL', value: null }
    case 'FIELD': return { type: 'FIELD', field: fieldsOfKind(fields, kind)[0]?.fieldKey ?? '' }
    case 'OP': return { type: 'OP', op: '+', left: blankValue('NUMBER'), right: blankValue('NUMBER') }
    case 'CONDITION': return { type: 'CONDITION', condition: blankCondition() }
    default: return blankValue(kind)
  }
}

/** The editor type of a value: LITERAL null shows as its own "no value" choice. */
export const editorTypeOf = (v: ValueNode): ValueNode['type'] | 'NULL' =>
  v.type === 'LITERAL' && v.value === null ? 'NULL' : v.type

/** What a value evaluates to, or null for a null literal; undefined when unknown (missing field). */
export function kindOfValue(v: ValueNode, fields: FieldCatalogRow[]): ValueKind | null | undefined {
  switch (v.type) {
    case 'LITERAL':
      return v.value === null ? null : typeof v.value === 'number' ? 'NUMBER' : typeof v.value === 'boolean' ? 'BOOLEAN' : 'STRING'
    case 'FIELD': return kindOfField(fieldByKey(fields, v.field)) ?? undefined
    case 'OP': return 'NUMBER'
    case 'CONDITION': return 'BOOLEAN'
  }
}

// ---- normalise -----------------------------------------------------------------------------------------
export function cleanValue(v: ValueNode): ValueNode {
  switch (v.type) {
    case 'LITERAL': return { type: 'LITERAL', value: v.value }
    case 'FIELD': return { type: 'FIELD', field: v.field }
    case 'OP': return { type: 'OP', op: v.op, left: cleanValue(v.left), right: cleanValue(v.right) }
    case 'CONDITION': return { type: 'CONDITION', condition: cleanNode(v.condition) }
  }
}

export function cleanDecisionSpec(spec: DecisionRuleSpec): DecisionRuleSpec {
  return {
    ruleName: spec.ruleName?.trim() || undefined,
    flow: spec.flow,
    agendaGroup: spec.agendaGroup,
    resultKey: spec.resultKey,
    branches: spec.branches.map((b: DecisionBranch) => ({ when: cleanNode(b.when), value: cleanValue(b.value) })),
    ...(spec.otherwise ? { otherwise: cleanValue(spec.otherwise) } : {}),
  }
}

// ---- client-side check ---------------------------------------------------------------------------------
function checkValue(v: ValueNode, want: ValueKind, where: string, fields: FieldCatalogRow[], depth = 0): string | null {
  if (depth > 10) return `${where}: the calculation is nested too deep.`
  switch (v.type) {
    case 'LITERAL':
      if (v.value === null) return null
      if (invalidMessage(v)) return `${where}: ${invalidMessage(v)}.`
      if (want === 'NUMBER' && (typeof v.value !== 'number' || !isFinite(v.value))) return `${where}: enter a number.`
      if (want === 'BOOLEAN' && typeof v.value !== 'boolean') return `${where}: pick true or false.`
      // 4.5.1: a text key also takes a number or true/false (written as plain text)
      if (want === 'STRING' && !['string', 'number', 'boolean'].includes(typeof v.value)) return `${where}: enter a text.`
      if (want === 'STRING' && typeof v.value === 'number' && !isFinite(v.value)) return `${where}: enter a number.`
      return null
    case 'FIELD': {
      if (!v.field) return `${where}: pick a field.`
      const f = fieldByKey(fields, v.field)
      if (!f) return `${where}: field "${v.field}" is not in this flow's catalog.`
      const k = kindOfField(f)
      if (k !== want && want !== 'STRING') return `${where}: "${f.label}" is ${k}, but a ${want} value is needed here.`
      return null
    }
    case 'OP':
      if (want === 'BOOLEAN') return `${where}: a calculation gives a number, but a true/false value is needed here.`
      return checkValue(v.left, 'NUMBER', where, fields, depth + 1) ?? checkValue(v.right, 'NUMBER', where, fields, depth + 1)
    case 'CONDITION':
      if (want === 'NUMBER') return `${where}: a condition gives true/false, but a number is needed here.`
      return validateNode(v.condition, fields)
  }
}

export function validateDecision(spec: DecisionRuleSpec, fields: FieldCatalogRow[], key: ResultView | undefined,
                                 ruleId: number | null, willBeActive = true): { valid: boolean; error: string | null } {
  const bad = (error: string) => ({ valid: false, error })
  if (!spec.ruleName?.trim()) return bad('Rule name is required.')
  if (!spec.agendaGroup) return bad('Pick a group.')
  if (!spec.resultKey || !key) return bad('Pick the result key this rule computes.')
  // rule-engine 4.5.2: a key may have several rules but one ACTIVE rule - an inactive rule can be saved for any key
  if (willBeActive && key.ruleId != null && key.ruleId !== ruleId) {
    return bad(`"${key.resultKey}" already has the active rule "${key.ruleName}" — switch it off first (or save this rule switched off).`)
  }
  if (spec.branches.length === 0 && !spec.otherwise) return bad('Add a branch (IF … THEN value) or an ELSE value.')
  const want = kindOfType(key.dataType)
  for (let i = 0; i < spec.branches.length; i++) {
    const where = i === 0 ? 'IF' : `ELSE IF #${i}`
    const c = validateNode(spec.branches[i].when, fields)
    if (c) return bad(`${where}: ${c}`)
    const v = checkValue(spec.branches[i].value, want, `${where} value`, fields)
    if (v) return bad(v)
  }
  if (spec.otherwise) {
    const v = checkValue(spec.otherwise, want, spec.branches.length ? 'ELSE value' : 'Value', fields)
    if (v) return bad(v)
  }
  return { valid: true, error: null }
}

/** One-line text of a value, e.g. (Monthly Income × 3). */
export function valueText(v: ValueNode, fields: FieldCatalogRow[], top = true): string {
  switch (v.type) {
    case 'LITERAL':
      if (invalidMessage(v)) return '…'
      return v.value === null ? 'null' : typeof v.value === 'string' ? `"${v.value}"` : String(v.value)
    case 'FIELD': return fieldByKey(fields, v.field)?.label ?? (v.field || '?')
    case 'OP': {
      const f = toFormula(v, 'pretty', k => fieldByKey(fields, k)?.label ?? k)
      if (f !== null) return f
      const s = `${valueText(v.left, fields, false)} ${arithLabel(v.op)} ${valueText(v.right, fields, false)}`
      return top ? s : `(${s})`
    }
    case 'CONDITION': return 'the condition below'
  }
}

/** Parse a stored SOURCE_JSON; old block/allow specs (4.4 and earlier) give null. */
export function parseDecisionSpec(json: string | null | undefined): DecisionRuleSpec | null {
  if (!json) return null
  try {
    const o = JSON.parse(json) as Partial<DecisionRuleSpec> & Record<string, unknown>
    if (!o || typeof o !== 'object' || !('resultKey' in o)) return null
    return {
      ruleName: o.ruleName, flow: String(o.flow ?? ''), agendaGroup: String(o.agendaGroup ?? ''),
      resultKey: String(o.resultKey ?? ''), branches: Array.isArray(o.branches) ? o.branches : [],
      ...(o.otherwise ? { otherwise: o.otherwise } : {}),
    }
  } catch { return null }
}

/** The result key a stored decision rule computes (from SOURCE_JSON), or null. */
export const resultKeyOf = (json: string | null | undefined) => parseDecisionSpec(json)?.resultKey || null
