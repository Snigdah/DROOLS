// -----------------------------------------------------------------------------
// Typed formulas for decision values (UI only - the saved SOURCE_JSON is unchanged).
// A user writes   application.monthlyIncome * 3 - 500   and gets the value tree the library already knows:
//   OP(-, OP(*, FIELD application.monthlyIncome, LITERAL 3), LITERAL 500)
//
// Grammar (usual precedence, left to right):
//   expr   := term (('+' | '-') term)*
//   term   := factor (('*' | '/' | '×' | '÷') factor)*
//   factor := number | field | '(' expr ')' | '-' factor
// A field is a catalog FIELD_KEY of a NUMBER field (letters, digits, _ and dots). '−' is accepted for '-'.
// -----------------------------------------------------------------------------
import type { ArithOp, FieldCatalogRow, ValueNode } from '../api/ruleEngineApi'
import { fieldByKey } from '../data/catalog'

export interface ParseOk { ok: true; node: ValueNode }
export interface ParseErr { ok: false; error: string; at: number }
export type ParseResult = ParseOk | ParseErr

type Tok =
  | { t: 'num'; v: number; at: number }
  | { t: 'id'; v: string; at: number }
  | { t: 'op'; v: ArithOp; at: number }
  | { t: '('; at: number } | { t: ')'; at: number }

class FormulaError extends Error {
  constructor(message: string, readonly at: number) { super(message) }
}

const OP_CHARS: Record<string, ArithOp> = { '+': '+', '-': '-', '−': '-', '*': '*', '×': '*', 'x': '*', '/': '/', '÷': '/' }

function tokenize(src: string): Tok[] {
  const out: Tok[] = []
  let i = 0
  while (i < src.length) {
    const c = src[i]
    if (/\s/.test(c)) { i++; continue }
    if (/[0-9.]/.test(c)) {
      const m = /^(\d+(\.\d*)?|\.\d+)/.exec(src.slice(i))
      if (!m) throw new FormulaError(`"${c}" is not a number`, i)
      out.push({ t: 'num', v: Number(m[0]), at: i }); i += m[0].length; continue
    }
    if (/[A-Za-z_]/.test(c)) {
      const m = /^[A-Za-z_][\w]*(\.[A-Za-z_][\w]*)*/.exec(src.slice(i))!
      // a lone "x" between two values is a multiplication sign
      if (m[0] === 'x' && out.length > 0 && (out[out.length - 1].t === 'num' || out[out.length - 1].t === ')' || out[out.length - 1].t === 'id')) {
        out.push({ t: 'op', v: '*', at: i }); i++; continue
      }
      out.push({ t: 'id', v: m[0], at: i }); i += m[0].length; continue
    }
    if (c in OP_CHARS && c !== 'x') { out.push({ t: 'op', v: OP_CHARS[c], at: i }); i++; continue }
    if (c === '(' || c === ')') { out.push({ t: c, at: i }); i++; continue }
    throw new FormulaError(`"${c}" can't be used here — use numbers, fields, + − × ÷ and brackets`, i)
  }
  return out
}

/** Parse a formula. `fields` are the catalog fields allowed in it (NUMBER fields of the flow). */
export function parseFormula(src: string, fields: FieldCatalogRow[]): ParseResult {
  try {
    const toks = tokenize(src)
    if (toks.length === 0) return { ok: false, error: 'Enter a number, a field or a formula', at: 0 }
    let p = 0
    const peek = () => toks[p]
    const end = src.length

    const factor = (): ValueNode => {
      const t = peek()
      if (!t) throw new FormulaError('The formula ends too early — a number or field is missing', end)
      if (t.t === 'op' && t.v === '-') {
        p++
        const inner = factor()
        if (inner.type === 'LITERAL' && typeof inner.value === 'number') return { type: 'LITERAL', value: -inner.value }
        return { type: 'OP', op: '-', left: { type: 'LITERAL', value: 0 }, right: inner }
      }
      if (t.t === 'num') { p++; return { type: 'LITERAL', value: t.v } }
      if (t.t === 'id') {
        p++
        const f = fieldByKey(fields, t.v)
        if (!f) {
          const near = fields.find(x => x.fieldKey.toLowerCase() === t.v.toLowerCase())
          throw new FormulaError(near ? `Unknown field "${t.v}" — did you mean ${near.fieldKey}?`
            : `"${t.v}" is not a number field of this flow`, t.at)
        }
        return { type: 'FIELD', field: f.fieldKey }
      }
      if (t.t === '(') {
        p++
        const e = expr()
        if (peek()?.t !== ')') throw new FormulaError('A closing bracket ")" is missing', peek()?.at ?? end)
        p++
        return e
      }
      throw new FormulaError(t.t === ')' ? 'Unexpected ")"' : `Unexpected "${t.v}" — a number or field is missing before it`, t.at)
    }
    const term = (): ValueNode => {
      let left = factor()
      for (let t = peek(); t && t.t === 'op' && (t.v === '*' || t.v === '/'); t = peek()) {
        p++
        left = { type: 'OP', op: t.v, left, right: factor() }
      }
      return left
    }
    const expr = (): ValueNode => {
      let left = term()
      for (let t = peek(); t && t.t === 'op' && (t.v === '+' || t.v === '-'); t = peek()) {
        p++
        left = { type: 'OP', op: t.v, left, right: term() }
      }
      return left
    }
    const node = expr()
    if (p < toks.length) {
      const t = toks[p]
      throw new FormulaError(t.t === ')' ? 'There is a ")" without "("'
        : 'Two values next to each other — put + − × or ÷ between them', t.at)
    }
    return { ok: true, node }
  } catch (e) {
    if (e instanceof FormulaError) return { ok: false, error: e.message, at: e.at }
    throw e
  }
}

const PREC: Record<ArithOp, number> = { '+': 1, '-': 1, '*': 2, '/': 2 }

/** Value tree -> formula text with as few brackets as needed. null for a value a formula can't show. */
export function toFormula(v: ValueNode, sym: 'ascii' | 'pretty' = 'ascii', label?: (key: string) => string): string | null {
  const show = (op: ArithOp) => sym === 'ascii' ? op : ({ '+': '+', '-': '−', '*': '×', '/': '÷' } as const)[op]
  const go = (n: ValueNode, parent: number, rightSide: boolean): string | null => {
    switch (n.type) {
      case 'LITERAL':
        if (typeof n.value !== 'number') return null
        return n.value < 0 && parent > 0 && rightSide ? `(${n.value})` : String(n.value)
      case 'FIELD': return label ? label(n.field) : n.field
      case 'OP': {
        // 0 - x is how "-x" is stored
        if (n.op === '-' && n.left.type === 'LITERAL' && n.left.value === 0 && n.right.type !== 'LITERAL') {
          const r = go(n.right, 3, false); return r === null ? null : `-${r}`
        }
        const pr = PREC[n.op]
        const l = go(n.left, pr, false), r = go(n.right, pr, true)
        if (l === null || r === null) return null
        const s = `${l} ${show(n.op)} ${r}`
        return pr < parent || (rightSide && pr === parent) ? `(${s})` : s
      }
      default: return null
    }
  }
  return go(v, 0, false)
}

/** Is this value something the formula box can edit (number literal, field, arithmetic of those)? */
export function isFormulaValue(v: ValueNode): boolean {
  return toFormula(v) !== null
}

/** The field key being typed at the caret (for autocomplete): [start, text]. */
export function wordAt(src: string, caret: number): [number, string] {
  let a = caret
  while (a > 0 && /[\w.]/.test(src[a - 1])) a--
  const w = src.slice(a, caret)
  return /^[A-Za-z_]/.test(w) ? [a, w] : [caret, '']
}
