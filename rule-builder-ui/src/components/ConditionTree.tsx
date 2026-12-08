// -----------------------------------------------------------------------------
// Recursive condition-tree editor. The tree is fully controlled: the parent owns
// the ConditionNode and passes onChange; every edit goes through immutable
// helpers in lib/tree. Groups nest to MAX_GROUP_DEPTH; each group picks AND/OR.
// -----------------------------------------------------------------------------
import type {
  ConditionNode, ConditionGroup, ConditionLeaf, GroupOp, FieldCatalogRow,
} from '../api/ruleEngineApi'
import { isGroup } from '../api/ruleEngineApi'
import { fieldByKey, isLikeOp, canCompare } from '../data/catalog'
import {
  replaceAt, removeAt, addChild, getAt, pruneEmpty, blankLeaf, blankGroup,
  MAX_GROUP_DEPTH, depthOf,
} from '../lib/tree'
import { IconPlus, IconClose, IconLayers } from './icons'

type BoolOpt = { label: string; value: boolean | number }
function booleanOptions(f: FieldCatalogRow): BoolOpt[] {
  return (f.allowedValues ?? 'Yes (true),No (false)').split(',').map(part => {
    const label = part.split('(')[0].trim()
    const raw = (part.match(/\(([^)]+)\)/)?.[1] ?? 'true').trim()
    const value = raw === 'true' ? true : raw === 'false' ? false : Number(raw)
    return { label, value }
  })
}
function enumOptions(f: FieldCatalogRow): string[] {
  return (f.allowedValues ?? '').split(',').map(s => s.trim()).filter(Boolean)
}

interface Handlers {
  patchLeaf: (path: number[], patch: Partial<ConditionLeaf>) => void
  changeField: (path: number[], key: string) => void
  setOp: (path: number[], op: GroupOp) => void
  remove: (path: number[]) => void
  addCondition: (path: number[]) => void
  addGroup: (path: number[]) => void
}

// ---- one leaf (field / operator / value) ------------------------------------
function LeafRow({
  leaf, path, fields, h, canRemove,
}: {
  leaf: ConditionLeaf; path: number[]; fields: FieldCatalogRow[]; h: Handlers; canRemove: boolean
}) {
  const f = fieldByKey(fields, leaf.field)
  const compareMode = !!leaf.valueField
  // LIKE / NOT_LIKE (4.5.5): a free text to search for, whatever the field type - or (4.5.6) another field
  const likeMode = isLikeOp(leaf.operator)
  // 4.5.6: the fields that may stand on the right side (same kind; see canCompare / the library's type rules)
  const compareFields = fields.filter(o => canCompare(f, o, leaf.operator))
  return (
    <div className="cond-row">
      <select className="select" value={leaf.field} onChange={e => h.changeField(path, e.target.value)}>
        {fields.map(opt => (
          <option key={opt.fieldKey} value={opt.fieldKey}>
            {opt.label}{opt.flow === null ? ' · shared' : ''}
          </option>
        ))}
      </select>
      <select className="select" value={leaf.operator} onChange={e => {
        const op = e.target.value
        // switching to or from LIKE changes the kind of value: start with an empty one
        if (isLikeOp(op) !== likeMode) h.patchLeaf(path, { operator: op, valueField: undefined, value: '' })
        else h.patchLeaf(path, { operator: op })
      }}>
        {(f?.allowedOps.split(/[,\s]+/).filter(Boolean) ?? ['==']).map(op =>
          <option key={op} value={op}>{op}{isLikeOp(op) ? (op === 'LIKE' ? ' (contains)' : ' (does not contain)') : ''}</option>)}
      </select>
      <div>
        {compareMode ? (
          <select className="select" value={leaf.valueField} onChange={e => h.patchLeaf(path, { valueField: e.target.value })}>
            {compareFields.map(nf => <option key={nf.fieldKey} value={nf.fieldKey}>{nf.label}</option>)}
          </select>
        ) : likeMode ? (
          <input className="input" type="text" placeholder="text to search, e.g. gift"
            title="Case-sensitive. % and _ are ordinary characters. A number field is searched as plain digits (150000.00 -> 150000)."
            value={leaf.value === undefined || leaf.value === null ? '' : String(leaf.value)}
            onChange={e => h.patchLeaf(path, { value: e.target.value })} />
        ) : f?.dataType === 'BOOLEAN' ? (
          <select className="select" value={String(leaf.value)} onChange={e => {
            const opt = booleanOptions(f).find(o => String(o.value) === e.target.value)
            h.patchLeaf(path, { value: opt?.value })
          }}>
            <option value="">Select…</option>
            {booleanOptions(f).map(o => <option key={o.label} value={String(o.value)}>{o.label}</option>)}
          </select>
        ) : f?.dataType === 'ENUM' ? (
          <select className="select" value={String(leaf.value ?? '')} onChange={e => h.patchLeaf(path, { value: e.target.value })}>
            <option value="">Select…</option>
            {enumOptions(f).map(v => <option key={v} value={v}>{v}</option>)}
          </select>
        ) : (
          <input className="input" type={f?.dataType === 'NUMBER' ? 'number' : 'text'}
            placeholder={f?.dataType === 'NUMBER' ? '0' : 'value'}
            value={leaf.value === undefined ? '' : String(leaf.value)}
            onChange={e => h.patchLeaf(path, {
              value: f?.dataType === 'NUMBER' ? (e.target.value === '' ? '' : Number(e.target.value)) : e.target.value,
            })} />
        )}
        {(compareMode || compareFields.length > 0) && (
          <label className="val-mode" title="Only fields of the same kind are listed: number with number, text with text, true/false with true/false (LIKE: any text, enum or number field)">
            <input type="checkbox" checked={compareMode}
              onChange={e => h.patchLeaf(path, e.target.checked
                ? { valueField: compareFields[0]?.fieldKey, value: undefined }
                : { valueField: undefined, value: '' })} />
            compare to another field
          </label>
        )}
      </div>
      <button className="cond-remove" onClick={() => h.remove(path)} disabled={!canRemove} title="Remove condition">
        <IconClose width={16} height={16} />
      </button>
    </div>
  )
}

// ---- one group (AND/OR over children) ---------------------------------------
function GroupBlock({
  group, path, depth, fields, h,
}: {
  group: ConditionGroup; path: number[]; depth: number
  fields: FieldCatalogRow[]; h: Handlers
}) {
  const isRoot = path.length === 0
  const canAddGroup = depth < MAX_GROUP_DEPTH
  return (
    <div className={'cgroup' + (isRoot ? ' cgroup-root' : '') + (group.operator === 'OR' ? ' is-or' : ' is-and')}>
      <div className="cgroup-head">
        <div className="seg cgroup-op">
          <button className={group.operator === 'AND' ? 'on' : ''} onClick={() => h.setOp(path, 'AND')}>AND</button>
          <button className={group.operator === 'OR' ? 'on' : ''} onClick={() => h.setOp(path, 'OR')}>OR</button>
        </div>
        <span className="cgroup-tag">
          <IconLayers width={13} height={13} />
          {isRoot ? 'Match group' : 'Nested group'}
        </span>
        <span className="cgroup-hint">{group.operator === 'AND' ? 'all must be true' : 'any can be true'}</span>
        {!isRoot && (
          <button className="cgroup-remove" onClick={() => h.remove(path)} title="Remove this group">
            <IconClose width={15} height={15} />
          </button>
        )}
      </div>

      <div className="cgroup-body">
        {group.children.map((child, i) => {
          const childPath = [...path, i]
          return (
            <div className="cnode" key={i}>
              {i > 0 && <span className={'cnode-connector ' + (group.operator === 'OR' ? 'or' : 'and')}>{group.operator}</span>}
              {isGroup(child) ? (
                <GroupBlock group={child} path={childPath} depth={depth + 1}
                  fields={fields} h={h} />
              ) : (
                <LeafRow leaf={child} path={childPath} fields={fields} h={h}
                  canRemove={!(isRoot && group.children.length === 1)} />
              )}
            </div>
          )
        })}
      </div>

      <div className="cgroup-foot">
        <button className="add-node" onClick={() => h.addCondition(path)}>
          <IconPlus width={14} height={14} /> Condition
        </button>
        <button className="add-node ghost" onClick={() => h.addGroup(path)} disabled={!canAddGroup}
          title={canAddGroup ? 'Add a nested AND/OR group' : 'Maximum nesting reached'}>
          <IconLayers width={14} height={14} /> Group
        </button>
      </div>
    </div>
  )
}

// ---- top-level controlled editor --------------------------------------------
export default function ConditionTree({
  tree, fields, onChange,
}: {
  tree: ConditionNode; fields: FieldCatalogRow[]; onChange: (next: ConditionNode) => void
}) {
  // root is always a group; wrap a stray leaf just in case
  const root: ConditionGroup = isGroup(tree) ? tree : { type: 'GROUP', operator: 'AND', children: [tree] }

  const h: Handlers = {
    patchLeaf: (path, patch) => {
      const cur = getAt(root, path)
      if (!cur || isGroup(cur)) return
      onChange(replaceAt(root, path, { ...cur, ...patch }))
    },
    changeField: (path, key) => {
      const f = fieldByKey(fields, key)
      onChange(replaceAt(root, path, {
        type: 'CONDITION', field: key,
        operator: f?.allowedOps.split(/[,\s]+/).filter(Boolean)[0] ?? '==', value: '',
      }))
    },
    setOp: (path, op) => {
      const g = getAt(root, path)
      if (!g || !isGroup(g)) return
      onChange(replaceAt(root, path, { ...g, operator: op }))
    },
    remove: (path) => onChange(pruneEmpty(removeAt(root, path))),
    addCondition: (path) => onChange(addChild(root, path, blankLeaf(fields))),
    // a new nested group defaults to the opposite operator of its parent, the common case
    addGroup: (path) => {
      const parent = getAt(root, path)
      const op: GroupOp = parent && isGroup(parent) && parent.operator === 'AND' ? 'OR' : 'AND'
      onChange(addChild(root, path, blankGroup(op, fields)))
    },
  }

  return (
    <GroupBlock group={root} path={[]} depth={0} fields={fields} h={h} />
  )
}

// re-export so callers can show a depth badge if they want
export { depthOf }
