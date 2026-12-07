// -----------------------------------------------------------------------------
// The VALUE a decision rule returns into its key (rule-engine 4.5.0), one simple control per key type:
//   number keys (NUMBER / INTEGER / LONG / DOUBLE) - a formula box: 5000, a field, or  income * 3 - 500
//   text keys (STRING)                             - a text, or a text field
//   true/false keys (BOOLEAN)                      - true, false, a field, or a condition (true when it holds)
//   any key                                        - "No value": the key stays null
// It edits the same value tree as before (LITERAL / FIELD / OP / CONDITION); the saved JSON is unchanged.
// -----------------------------------------------------------------------------
import type { FieldCatalogRow, ValueNode } from '../api/ruleEngineApi'
import { blankGroup } from '../lib/tree'
import type { ValueKind } from '../lib/decisionSpec'
import { blankValue, fieldsOfKind, invalidMessage, kindOfField } from '../lib/decisionSpec'
import { fieldByKey } from '../data/catalog'
import { isFormulaValue } from '../lib/formula'
import ConditionTree from './ConditionTree'
import FormulaInput from './FormulaInput'

type Mode = 'FORMULA' | 'TEXT' | 'FIELD' | 'TRUE' | 'FALSE' | 'CONDITION' | 'NULL'

function modeOf(v: ValueNode, kind: ValueKind, fields: FieldCatalogRow[]): Mode {
  if (v.type === 'LITERAL' && v.value === null) return 'NULL'
  if (kind === 'NUMBER') return 'FORMULA'
  if (kind === 'STRING') {
    // a text key with a calculation, a number or a number field: the formula box (rule-engine 4.5.1)
    if (v.type === 'OP' || invalidMessage(v) !== null || (v.type === 'LITERAL' && typeof v.value === 'number')) return 'FORMULA'
    if (v.type === 'FIELD' && kindOfField(fieldByKey(fields, v.field)) === 'NUMBER') return 'FORMULA'
  }
  if (v.type === 'FIELD') return 'FIELD'
  if (v.type === 'CONDITION') return 'CONDITION'
  if (kind === 'BOOLEAN') return v.type === 'LITERAL' && v.value === false ? 'FALSE' : 'TRUE'
  return 'TEXT'
}

const MODES: Record<ValueKind, { m: Mode; label: string; hint: string }[]> = {
  NUMBER: [
    { m: 'FORMULA', label: 'Calculation / number', hint: 'type a number, a field or an equation, e.g. withdrawal.amount * 0.005' },
    { m: 'NULL', label: 'No value', hint: 'the key stays null' },
  ],
  STRING: [
    { m: 'TEXT', label: 'Text', hint: 'a fixed text' },
    { m: 'FORMULA', label: 'Calculation', hint: 'a number or an equation, e.g. a * b / 3 — the result is written as text (rule-engine 4.5.1)' },
    { m: 'FIELD', label: 'From a field', hint: 'copy a text field' },
    { m: 'NULL', label: 'No value', hint: 'the key stays null' },
  ],
  BOOLEAN: [
    { m: 'TRUE', label: 'true', hint: 'always true' },
    { m: 'FALSE', label: 'false', hint: 'always false' },
    { m: 'CONDITION', label: 'Condition', hint: 'true when the condition holds, else false' },
    { m: 'FIELD', label: 'From a field', hint: 'copy a yes/no field' },
    { m: 'NULL', label: 'No value', hint: 'the key stays null' },
  ],
}

export default function ValueEditor({
  value, kind, fields, onChange, compact = false,
}: {
  value: ValueNode; kind: ValueKind; fields: FieldCatalogRow[]; onChange: (v: ValueNode) => void; compact?: boolean
}) {
  const mode = modeOf(value, kind, fields)
  const kindFields = fieldsOfKind(fields, kind)
  const numberFields = fieldsOfKind(fields, 'NUMBER')

  function setMode(m: Mode) {
    if (m === mode) return
    switch (m) {
      case 'NULL': onChange({ type: 'LITERAL', value: null }); break
      case 'FORMULA': onChange(blankValue('NUMBER')); break
      case 'TEXT': onChange({ type: 'LITERAL', value: '' }); break
      case 'TRUE': onChange({ type: 'LITERAL', value: true }); break
      case 'FALSE': onChange({ type: 'LITERAL', value: false }); break
      case 'FIELD': onChange({ type: 'FIELD', field: kindFields[0]?.fieldKey ?? '' }); break
      case 'CONDITION': onChange({ type: 'CONDITION', condition: blankGroup('AND', fields) }); break
    }
  }

  const modes = MODES[kind].filter(x => x.m !== 'FIELD' || kindFields.length > 0 || mode === 'FIELD')

  return (
    <div className={'vedit' + (compact ? ' compact' : '')}>
      <div className="vchips" role="radiogroup">
        {modes.map(x => (
          <button key={x.m} type="button" role="radio" aria-checked={mode === x.m} title={x.hint}
            className={(mode === x.m ? 'on ' : '') + (x.m === 'TRUE' ? 't-true' : x.m === 'FALSE' ? 't-false' : x.m === 'NULL' ? 't-null' : '')}
            onClick={() => setMode(x.m)}>{x.label}</button>
        ))}
      </div>

      {mode === 'FORMULA' && (
        <>
          {isFormulaValue(value) || value.type === 'LITERAL'
            ? <FormulaInput value={value} fields={numberFields} onChange={onChange} />
            : <FormulaInput value={blankValue('NUMBER')} fields={numberFields} onChange={onChange} />}
          {kind === 'STRING' && <div className="vnote">The result is written as text, e.g. <span className="mono">1500</span> or <span className="mono">7.5</span>.</div>}
        </>
      )}
      {mode === 'TEXT' && (
        <input className="input" placeholder="text, e.g. Credit score below 650"
          value={value.type === 'LITERAL' && typeof value.value === 'string' ? value.value : ''}
          onChange={e => onChange({ type: 'LITERAL', value: e.target.value })} />
      )}
      {mode === 'FIELD' && value.type === 'FIELD' && (
        <select className="select" value={value.field} onChange={e => onChange({ type: 'FIELD', field: e.target.value })}>
          {!kindFields.some(f => f.fieldKey === value.field) && <option value={value.field}>{value.field || 'Select…'}</option>}
          {kindFields.map(f => <option key={f.fieldKey} value={f.fieldKey}>{f.label}{f.flow === null ? ' · shared' : ''}</option>)}
        </select>
      )}
      {mode === 'CONDITION' && value.type === 'CONDITION' && (
        <div className="vcond">
          <div className="vnote"><b>true</b> when this holds, otherwise <b>false</b></div>
          <ConditionTree tree={value.condition} fields={fields} onChange={condition => onChange({ type: 'CONDITION', condition })} />
        </div>
      )}
      {mode === 'NULL' && <div className="vnote">The key stays <span className="mono">null</span>.</div>}
    </div>
  )
}
