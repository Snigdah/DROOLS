// -----------------------------------------------------------------------------
// The "Try it" calculator: runs a decision rule on sample values in the browser, with the semantics of the
// generated DRL (rule-engine 4.5.0) - for checking a rule while you build it. The engine itself computes with
// BigDecimal (DECIMAL128); here numbers are JavaScript numbers, so a long division may differ in the last digits.
//   - a condition on a missing (null) value is false (the null guard)
//   - the first branch whose condition holds gives the value, else `otherwise`, else null
//   - null operand or division by zero -> null; INTEGER / LONG are rounded HALF_UP
//   - 4.5.5 LIKE / NOT_LIKE: case-sensitive contains / does not contain; a number is searched as plain digits
// -----------------------------------------------------------------------------
import type { ConditionNode, DecisionRuleSpec, FieldCatalogRow, ValueNode } from '../api/ruleEngineApi'
import { isGroup } from '../api/ruleEngineApi'

export type Sample = number | string | boolean | null
export type Samples = Record<string, Sample>

/** Every field a rule reads, in order of first use. */
export function fieldsUsed(spec: DecisionRuleSpec): string[] {
  const seen: string[] = []
  const add = (k?: string) => { if (k && !seen.includes(k)) seen.push(k) }
  const cond = (n: ConditionNode) => { if (isGroup(n)) n.children.forEach(cond); else { add(n.field); add(n.valueField) } }
  const val = (v: ValueNode | undefined) => {
    if (!v) return
    if (v.type === 'FIELD') add(v.field)
    else if (v.type === 'OP') { val(v.left); val(v.right) }
    else if (v.type === 'CONDITION') cond(v.condition)
  }
  spec.branches.forEach(b => { cond(b.when); val(b.value) })
  val(spec.otherwise)
  return seen
}

const asNum = (x: Sample): number | null =>
  typeof x === 'number' ? x : typeof x === 'string' && x.trim() !== '' && !isNaN(Number(x)) ? Number(x) : null

/** A value as the engine's LIKE sees it: a number as plain digits without trailing zeros (150000.00 -> "150000"). */
const likeText = (x: Sample): string =>
  typeof x === 'number' ? (Number.isInteger(x) ? String(x) : String(Number(x.toPrecision(15)))) : String(x)

function leafHolds(left: Sample, right: Sample | undefined, op: string): boolean {
  if (left === null || left === undefined || right === null || right === undefined || right === '') return false
  if (op === 'LIKE' || op === 'NOT_LIKE') {
    const found = likeText(left).includes(String(right))
    return op === 'LIKE' ? found : !found
  }
  let l: Sample = left, r: Sample = right
  if (typeof l === 'boolean' && typeof r === 'number') r = r !== 0
  if (typeof l === 'number' || typeof r === 'number') {
    const a = asNum(l), b = asNum(r)
    if (a === null || b === null) return false
    l = a; r = b
  }
  switch (op) {
    case '==': return l === r
    case '!=': return l !== r
    case '>': return (l as number) > (r as number)
    case '<': return (l as number) < (r as number)
    case '>=': return (l as number) >= (r as number)
    case '<=': return (l as number) <= (r as number)
    default: return false
  }
}

export function holds(n: ConditionNode, s: Samples): boolean {
  if (isGroup(n)) {
    if (n.children.length === 0) return false
    return n.operator === 'AND' ? n.children.every(c => holds(c, s)) : n.children.some(c => holds(c, s))
  }
  const left = s[n.field] ?? null
  const right = n.valueField ? (s[n.valueField] ?? null) : (n.value as Sample | undefined)
  return leafHolds(left, right, n.operator)
}

export function valueOf(v: ValueNode, s: Samples): Sample {
  switch (v.type) {
    case 'LITERAL': return v.value
    case 'FIELD': return s[v.field] ?? null
    case 'CONDITION': return holds(v.condition, s)
    case 'OP': {
      const a = asNum(valueOf(v.left, s)), b = asNum(valueOf(v.right, s))
      if (a === null || b === null) return null
      switch (v.op) {
        case '+': return a + b
        case '-': return a - b
        case '*': return a * b
        case '/': return b === 0 ? null : a / b
      }
    }
  }
  return null
}

/** The value converted to the key's data type, as DecisionValues.as does. */
export function convert(x: Sample, dataType: string): Sample {
  if (x === null) return null
  switch (dataType.toUpperCase()) {
    case 'INTEGER': case 'LONG': { const n = asNum(x); return n === null ? null : Math.sign(n) * Math.round(Math.abs(n)) }
    case 'NUMBER': case 'DOUBLE': return asNum(x)
    case 'STRING': {
      // 4.5.1: numbers as plain text without trailing zeros (the engine: BigDecimal.stripTrailingZeros().toPlainString())
      if (typeof x === 'number') return Number.isInteger(x) ? String(x) : String(Number(x.toPrecision(15)))
      return String(x)
    }
    case 'BOOLEAN': return typeof x === 'boolean' ? x : null
    default: return x
  }
}

export interface TryResult {
  /** index of the branch that gave the value; -1 = the otherwise value; null = nothing (key stays null) */
  taken: number | null
  /** per branch: did its condition hold (later branches are not looked at once one holds) */
  branchHolds: (boolean | null)[]
  value: Sample
}

export function tryRule(spec: DecisionRuleSpec, dataType: string, s: Samples): TryResult {
  const branchHolds: (boolean | null)[] = spec.branches.map(() => null)
  for (let i = 0; i < spec.branches.length; i++) {
    const h = holds(spec.branches[i].when, s)
    branchHolds[i] = h
    if (h) return { taken: i, branchHolds, value: convert(valueOf(spec.branches[i].value, s), dataType) }
  }
  if (spec.otherwise) return { taken: -1, branchHolds, value: convert(valueOf(spec.otherwise, s), dataType) }
  return { taken: null, branchHolds, value: null }
}

/** A readable number: no 0.30000000000000004. */
export function fmtSample(x: Sample): string {
  if (x === null) return 'null'
  if (typeof x === 'number') return Number.isInteger(x) ? x.toLocaleString('en-US') : String(Number(x.toPrecision(12)))
  if (typeof x === 'string') return `"${x}"`
  return String(x)
}

/** A starting sample for a field: something plausible so the calculator shows a result at once. */
export function defaultSample(f: FieldCatalogRow | undefined): Sample {
  if (!f) return null
  if (f.dataType === 'NUMBER') return 1000
  if (f.dataType === 'BOOLEAN') return true
  if (f.dataType === 'ENUM') return (f.allowedValues ?? '').split(',').map(x => x.trim()).filter(Boolean)[0] ?? null
  return ''
}
