// -----------------------------------------------------------------------------
// Formula box for number values: type  application.monthlyIncome * 3 - 500  like in a spreadsheet.
//   - field names autocomplete (by key or label) - ↑ ↓ to choose, Enter / Tab to insert
//   - the palette inserts + − × ÷ ( ) and fields at the caret
//   - under the box the formula reads back in words (labels, × ÷), or the error and where it is
// It edits the same value tree as before (LITERAL / FIELD / OP); nothing new is saved.
// -----------------------------------------------------------------------------
import { useEffect, useMemo, useRef, useState } from 'react'
import type { FieldCatalogRow, ValueNode } from '../api/ruleEngineApi'
import { fieldByKey } from '../data/catalog'
import { parseFormula, toFormula, wordAt } from '../lib/formula'
import { invalidMessage, invalidValue } from '../lib/decisionSpec'

const OPS: { ins: string; label: string; title: string }[] = [
  { ins: ' + ', label: '+', title: 'plus' }, { ins: ' - ', label: '−', title: 'minus' },
  { ins: ' * ', label: '×', title: 'times' }, { ins: ' / ', label: '÷', title: 'divided by' },
  { ins: '(', label: '(', title: 'open bracket' }, { ins: ')', label: ')', title: 'close bracket' },
]

export default function FormulaInput({
  value, fields, onChange, placeholder = 'e.g. 5000   or   application.monthlyIncome * 3',
}: {
  value: ValueNode; fields: FieldCatalogRow[]; onChange: (v: ValueNode) => void; placeholder?: string
}) {
  const initial = invalidMessage(value) !== null ? '' : (toFormula(value) ?? '')
  const [text, setText] = useState(initial)
  const [focus, setFocus] = useState(false)
  const [caret, setCaret] = useState(initial.length)
  const [pick, setPick] = useState(0)
  const ref = useRef<HTMLInputElement>(null)
  const sent = useRef(JSON.stringify(value))

  // the value changed from outside (another key type, a reset): show it
  useEffect(() => {
    const now = JSON.stringify(value)
    if (now !== sent.current) {
      sent.current = now
      if (invalidMessage(value) === null) setText(toFormula(value) ?? '')
    }
  }, [value])

  const parsed = useMemo(() => parseFormula(text, fields), [text, fields])
  const label = (k: string) => fieldByKey(fields, k)?.label ?? k
  const reads = parsed.ok ? toFormula(parsed.node, 'pretty', label) : null

  function commit(next: string) {
    setText(next)
    const r = parseFormula(next, fields)
    const node = r.ok ? r.node : invalidValue(r.error)
    sent.current = JSON.stringify(node)
    onChange(node)
  }

  // autocomplete on the word at the caret
  const [wStart, word] = wordAt(text, caret)
  const suggestions = useMemo(() => {
    if (!word || !focus) return []
    const w = word.toLowerCase()
    if (fields.some(f => f.fieldKey === word)) return []
    return fields.filter(f => f.fieldKey.toLowerCase().includes(w) || f.label.toLowerCase().includes(w)).slice(0, 8)
  }, [word, focus, fields])
  useEffect(() => setPick(0), [word])

  function insert(ins: string, replaceFrom = caret) {
    const el = ref.current
    const a = replaceFrom, b = el ? (el.selectionEnd ?? caret) : caret
    const next = text.slice(0, a) + ins + text.slice(b)
    commit(next)
    const pos = a + ins.length
    setCaret(pos)
    requestAnimationFrame(() => { el?.focus(); el?.setSelectionRange(pos, pos) })
  }

  function onKey(e: React.KeyboardEvent<HTMLInputElement>) {
    if (suggestions.length === 0) return
    if (e.key === 'ArrowDown') { e.preventDefault(); setPick(p => (p + 1) % suggestions.length) }
    else if (e.key === 'ArrowUp') { e.preventDefault(); setPick(p => (p - 1 + suggestions.length) % suggestions.length) }
    else if (e.key === 'Enter' || e.key === 'Tab') { e.preventDefault(); insert(suggestions[pick].fieldKey, wStart) }
    else if (e.key === 'Escape') { setFocus(false) }
  }

  const err = !parsed.ok && text.trim() !== '' ? parsed : null
  const showPalette = focus || text.trim() === ''

  return (
    <div className="fx">
      <div className={'fx-box' + (err ? ' err' : parsed.ok ? ' ok' : '')}>
        <span className="fx-eq">=</span>
        <input ref={ref} className="fx-input" spellCheck={false} autoComplete="off" placeholder={placeholder}
          value={text}
          onChange={e => { setCaret(e.target.selectionStart ?? e.target.value.length); commit(e.target.value) }}
          onSelect={e => setCaret((e.target as HTMLInputElement).selectionStart ?? 0)}
          onKeyDown={onKey}
          onFocus={() => setFocus(true)}
          onBlur={() => setTimeout(() => setFocus(false), 150)} />
        {suggestions.length > 0 && (
          <div className="fx-suggest" role="listbox">
            {suggestions.map((f, i) => (
              <button key={f.fieldKey} type="button" role="option" aria-selected={i === pick} className={i === pick ? 'on' : ''}
                onMouseDown={e => { e.preventDefault(); insert(f.fieldKey, wStart) }}>
                <span className="fx-s-label">{f.label}</span><span className="fx-s-key">{f.fieldKey}</span>
              </button>
            ))}
          </div>
        )}
      </div>
      {err ? (
        <div className="fx-msg err">{err.error}{text.length > 0 && <span className="fx-at"> · at “{text.slice(err.at, err.at + 12) || 'the end'}”</span>}</div>
      ) : reads && text.trim() !== '' && reads !== text.trim() ? (
        <div className="fx-msg">reads: <b>{reads}</b></div>
      ) : null}
      {!showPalette && !err && (
        <button type="button" className="fx-hint" onClick={() => { ref.current?.focus(); const n = text.length; requestAnimationFrame(() => ref.current?.setSelectionRange(n, n)) }}>
          ƒx click to write an equation — fields, + − × ÷ ( )
        </button>
      )}
      {showPalette && (
        <div className="fx-pal" onMouseDown={e => e.preventDefault()}>
          <div className="fx-ops">
            {OPS.map(o => <button key={o.label} type="button" title={o.title} onClick={() => insert(o.ins)}>{o.label}</button>)}
          </div>
          <div className="fx-fields">
            {fields.length === 0 ? <span className="faint">No number fields in this flow</span>
              : fields.map(f => (
                <button key={f.fieldKey} type="button" title={f.fieldKey} onClick={() => insert(f.fieldKey)}>{f.label}</button>
              ))}
          </div>
        </div>
      )}
    </div>
  )
}
