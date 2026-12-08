# Generates the decision engine's seed and tests from decision_data.py (run from the POC folder, Python 3):
#     python tools\seedgen\gen_decision.py
# Writes db/sentinel-oracle/D03_decision_seed_rules.sql, D04_decision_flow_result.sql, decision-test.ps1 and
# decision-requests.http, after simulating every scenario against the seed data (rule-engine 4.5.0 semantics:
# return-based rules) and checking hand-computed spot values (stops if one differs).
import json, os, sys
from decimal import Decimal as D, Context, ROUND_HALF_UP, ROUND_HALF_EVEN
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from decision_data import *

POC = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..'))

# ---------------------------------------------------------------- simulation (mirrors DecisionValues / generated DRL)
class Fail(Exception):
    pass

def ctx_for(path, b):
    """The values the decision engine's context holds, flattened to catalog field keys, or Fail (HTTP 422)."""
    u = USERS.get(b['userId'])
    if path == CP:
        if u is None: raise Fail()                                   # user(GetUser) throws
        if b['accountNo'] not in ACCOUNTS: raise Fail()              # account(GetAccount) throws
        income = D(str(b['monthlyIncome']))
        if b['cardType'] == 'DEBIT':
            tier, maxl = 'CLASSIC', D(0)
        elif b['cardType'] == 'CREDIT':
            tier = 'PLATINUM' if income >= 200000 else 'GOLD' if income >= 50000 else 'CLASSIC'
            maxl = income * 3
        else:
            raise Fail()
        bal, st = ACCOUNTS[b['accountNo']]
        return {'application.cardType': b['cardType'], 'application.requestedLimit': D(str(b['requestedLimit'])),
                'application.monthlyIncome': income, 'cardOffer.tier': tier, 'cardOffer.maxLimit': maxl,
                'creditScore.score': u['credit'], 'account.status': st, 'user.kycVerified': u['kyc']}
    if path == WP:
        if b['terminalId'] not in VAULT: raise Fail()                # VaultService, before the engine
        if b['accountNo'] not in ACCOUNTS: raise Fail()
        if b['channel'] not in CHANNEL_LIMIT: raise Fail()
        bal, st = ACCOUNTS[b['accountNo']]
        return {'withdrawal.amount': D(str(b['amount'])), 'withdrawal.channel': b['channel'],
                'channelLimit.perTxnLimit': D(CHANNEL_LIMIT[b['channel']]), 'account.balance': D(bal),
                'usage.countToday': USAGE_COUNT.get(b['userId'], 0), 'vault.available': D(VAULT[b['terminalId']]),
                'withdrawal.terminalId': b['terminalId'],
                'userBlock.blocked': u['blocked'] if u else None}
    if path == DPP:
        if u is None: raise Fail()
        if b['sourceAccountNo'] not in ACCOUNTS: raise Fail()
        if b['depositType'] not in DEPOSIT_PRODUCT: raise Fail()
        bal, st = ACCOUNTS[b['sourceAccountNo']]
        band = None if u['credit'] is None else ('LOW' if u['credit'] >= 650 else 'HIGH')
        return {'deposit.amount': D(str(b['amount'])), 'deposit.tenureMonths': b['tenureMonths'],
                'deposit.depositType': b['depositType'], 'depositQuote.minAmount': D(DEPOSIT_PRODUCT[b['depositType']]),
                'depositQuote.ratePercent': D(DEPOSIT_RATE[b['depositType']]),
                'depositPolicy.maxTenureMonths': POLICY['maxTenureMonths'],
                'depositPolicy.dpsMinTenureMonths': POLICY['dpsMinTenureMonths'],
                'sourceAccount.balance': D(bal), 'sourceAccount.status': st, 'user.kycVerified': u['kyc'],
                'holder.riskBand.level': band}
    raise ValueError(path)

def num(v):
    return D(str(v)) if isinstance(v, (int, float, D)) and not isinstance(v, bool) else v

def leaf(c, cx):
    l = cx.get(c['field']); r = cx.get(c['valueField']) if 'valueField' in c else c['value']
    if l is None or r is None:
        return False                                                 # null guard: missing data -> false
    if c['operator'] in ('LIKE', 'NOT_LIKE'):                    # 4.5.5: contains / does not contain, case-sensitive
        t = format(l.normalize(), 'f') if isinstance(l, D) else str(l)
        return (str(r) in t) == (c['operator'] == 'LIKE')
    l, r = num(l), num(r)
    return {'==': l == r, '!=': l != r, '>': l > r, '<': l < r, '>=': l >= r, '<=': l <= r}[c['operator']]

def cond(n, cx):
    if n['type'] == 'CONDITION':
        return leaf(n, cx)
    vals = [cond(c, cx) for c in n['children']]
    return all(vals) if n['operator'] == 'AND' else any(vals)

DIV = Context(prec=34, rounding=ROUND_HALF_EVEN)                     # MathContext.DECIMAL128

def value(v, cx):
    t = v['type']
    if t == 'LITERAL':
        x = v['value']
        return D(str(x)) if isinstance(x, (int, float)) and not isinstance(x, bool) else x
    if t == 'FIELD':
        return num(cx.get(v['field']))
    if t == 'CONDITION':
        return cond(v['condition'], cx)
    if t == 'OP':
        a, b = value(v['left'], cx), value(v['right'], cx)
        if a is None or b is None: return None
        if v['op'] == '+': return a + b
        if v['op'] == '-': return a - b
        if v['op'] == '*': return a * b
        if v['op'] == '/': return None if b == 0 else DIV.divide(a, b)
    raise ValueError(t)

def convert(x, dt):
    if x is None: return None
    if dt == 'NUMBER': return D(x)
    if dt in ('INTEGER', 'LONG'): return int(D(x).quantize(D(1), rounding=ROUND_HALF_UP))
    if dt == 'DOUBLE': return float(D(x))
    if dt == 'STRING': return str(x)
    if dt == 'BOOLEAN': return bool(x)
    raise ValueError(dt)

TYPES = {(f, k): t for f, k, t, _ in RESULTS}
FLOW_OF = {CP: CA, WP: WD, DPP: DP}

def run_rule(spec, cx):
    for b in spec['branches']:
        if cond(b['when'], cx):
            return value(b['value'], cx)
    if 'otherwise' in spec:
        return value(spec['otherwise'], cx)
    return None

def simulate(path, body):
    """The result map the decision engine returns, or the string 'HTTP 422'."""
    try:
        cx = ctx_for(path, body)
    except Fail:
        return 'HTTP 422'
    flow = FLOW_OF[path]
    out = {k: None for f, k, t, _ in RESULTS if f == flow}
    for fl, g, name, spec in RULES:
        if fl == flow:
            out[spec['resultKey']] = convert(run_rule(spec, cx), TYPES[(flow, spec['resultKey'])])
    return out

# ---------------------------------------------------------------- static checks of the rule set
keys_used = {}
for fl, g, name, spec in RULES:
    k = (fl, spec['resultKey'])
    assert k in TYPES, 'rule %s: unknown result key %s' % (name, k)
    assert k not in keys_used, 'result key %s computed by two rules: %s and %s' % (k, keys_used[k], name)
    keys_used[k] = name
    assert g in dict((f[0], f[3]) for f in FLOWS)[fl], 'rule %s: no group %s' % (name, g)
unused = [k for k in TYPES if k not in keys_used]
assert not unused, 'result keys without a rule: %s' % unused
assert set(t for _, _, t, _ in RESULTS) == {'NUMBER', 'INTEGER', 'LONG', 'DOUBLE', 'STRING', 'BOOLEAN'}

def jsonable(m):
    if not isinstance(m, dict): return m
    out = {}
    for k, v in m.items():
        if isinstance(v, D):
            v = int(v) if v == v.to_integral_value() else float(v)
        out[k] = v
    return out

RESULTS_BY_ID = {}
for sid, label, path, body, note in SCEN:
    RESULTS_BY_ID[sid] = jsonable(simulate(path, body))

# hand-computed spot checks (independent of the simulator's own arithmetic)
SPOT = {
    'D1': dict(approved=True, cardTier='PLATINUM', approvedLimit=500000, annualFee=5000, scoreGap=50, rejectReason=None),
    'D2': dict(approved=True, cardTier='CLASSIC', approvedLimit=0, annualFee=300, scoreGap=None, rejectReason=None),
    'D4': dict(approved=False, cardTier='GOLD', approvedLimit=100000, annualFee=2500, scoreGap=-100, rejectReason='Credit score below 650'),
    'D5': dict(approved=False, approvedLimit=150000, rejectReason='Requested limit is above the offer'),
    'W1': dict(approved=True, reason=None, maxAmount=20000, remainingWithdrawals=5, fee=0, balanceAfter=245000,
               terminalType='ATM machine'),
    'W4': dict(terminalType='Branch counter'),
    'W2': dict(approved=False, reason='User is blocked'),
    'W5': dict(approved=False, reason='Daily withdrawal count reached', remainingWithdrawals=0, fee=15),
    'W7': dict(approved=False, reason='Amount is above the channel limit', maxAmount=50000, fee=6000, balanceAfter=3800000,
               terminalType='Agent point'),
    'F1': dict(approved=True, reason=None, interestRate=9.0, maturityAmount=218000, productCode='FD-STD', tenureDays=360),
    'F4': dict(interestRate=9.25, tenureDays=4500, reason='Tenure is above the maximum'),
    'F7': dict(approved=False, reason='Source of funds review needed', interestRate=8.5, maturityAmount=2360000,
               productCode='FD-PREMIUM', tenureDays=720),
    'F8': dict(approved=False, reason='KYC not verified', interestRate=9.0),
    'D8': 'HTTP 422', 'W9': 'HTTP 422', 'W10': 'HTTP 422', 'F9': 'HTTP 422',
}
bad = 0
for sid, want in SPOT.items():
    got = RESULTS_BY_ID[sid]
    if isinstance(want, str):
        ok = got == want
    else:
        ok = isinstance(got, dict) and all(got.get(k) == v for k, v in want.items())
    bad += 0 if ok else 1
    if not ok:
        print('SPOT MISMATCH', sid, 'got', got, 'want', want)
for sid, label, path, body, note in SCEN:
    print(sid.ljust(4), json.dumps(RESULTS_BY_ID[sid]))
if bad:
    sys.exit('\n%d spot check(s) failed - nothing written.' % bad)

# ---------------------------------------------------------------- SQL seed (D03)
def q(v): return "NULL" if v is None else "'" + str(v).replace("'", "''").replace('&', "' || CHR(38) || '") + "'"
def flow_id(f): return "(SELECT ID FROM DECISION_FLOW WHERE FLOW_CODE = '%s')" % f
def sig(m, params): return f"{m}({', '.join(t.split('.')[-1] + (' <- ' + s if s else '') for t, s in params)})"

o = []
o.append("""-- =============================================================================
--  Rule Engine POC - decision engine rule seed (rule-engine 4.5.0, Oracle, SENTINEL schema)
-- =============================================================================
--  GENERATED by tools/seedgen/gen_decision.py from decision_data.py - change the data there and regenerate.
--  Run on EMPTY DECISION_* tables, after D01_decision_create.sql and D02_decision_business_data.sql
--  (decision_setup.bat runs D01 to D05).
--
--  Three decision flows, %d groups, %d lookups with their parameter rows, %d provided value(s), %d catalog
--  fields and %d return-based rules (4.5.0): every rule computes ONE result key of its flow
--  (DECISION_FLOW_RESULT, seeded by D04). RESULT_ID is left empty here: the library fills it from each rule's
--  resultKey at startup.
--
--  DRL_TEXT is a placeholder: the library regenerates every builder rule from SOURCE_JSON at startup.
--  '&' is written as CHR(38) so no SQL tool asks for substitution variables.
-- =============================================================================
""" % (sum(len(f[3]) for f in FLOWS), len(LOOKUPS), len(PROVIDED), len(FIELDS), len(RULES)))
o.append('-- ---- DECISION_FLOW -----------------------------------------------------------')
for code, req, label, groups in FLOWS:
    o.append(f"INSERT INTO DECISION_FLOW (ID, FLOW_CODE, REQUEST_CLASS, FACT_TYPE, LABEL, ACTIVE) VALUES (DECISION_FLOW_SEQ.NEXTVAL, {q(code)}, {q(req)}, NULL, {q(label)}, 1);")
o.append('\n-- ---- DECISION_GROUP (fired in ORDER_NO order) ----------------------------------')
for code, req, label, groups in FLOWS:
    for i, g in enumerate(groups, 1):
        o.append(f"INSERT INTO DECISION_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (DECISION_GROUP_SEQ.NEXTVAL, {flow_id(code)}, {q(g)}, {i}, 1, SYSTIMESTAMP);")
o.append('\n-- ---- DECISION_FLOW_LOOKUP + DECISION_FLOW_LOOKUP_PARAM (methods the engine calls) ----')
for flow, svc, m, params, target, comment in LOOKUPS:
    o.append(f"-- {flow} / {target} = {sig(m, params)}  -- {comment}")
    o.append(f"INSERT INTO DECISION_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (DECISION_FLOW_LOOKUP_SEQ.NEXTVAL, {flow_id(flow)}, {q(svc)}, {q(m)}, {q(target)});")
    for i, (t, s) in enumerate(params, 1):
        o.append(f"INSERT INTO DECISION_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (DECISION_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, (SELECT l.ID FROM DECISION_FLOW_LOOKUP l JOIN DECISION_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = {q(flow)} AND l.TARGET_NAME = {q(target)}), {i}, {q(t)}, {q(s)});")
o.append('\n-- ---- DECISION_FLOW_PROVIDED (values the caller passes, no method) --------------')
for flow, target, ptype, comment in PROVIDED:
    o.append(f"-- {flow} / {target}: {comment}")
    o.append(f"INSERT INTO DECISION_FLOW_PROVIDED (ID, FLOW_ID, TARGET_NAME, PROVIDED_TYPE) VALUES (DECISION_FLOW_PROVIDED_SEQ.NEXTVAL, {flow_id(flow)}, {q(target)}, {q(ptype)});")
o.append('\n-- ---- DECISION_FIELD_CATALOG (first DRL_PATH segment = a TARGET_NAME) ----------')
for flow, key, label, ty, path, ops, vals in FIELDS:
    fid = 'NULL' if flow is None else flow_id(flow)
    o.append(f"INSERT INTO DECISION_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (DECISION_FIELD_CATALOG_SEQ.NEXTVAL, {fid}, {q(key)}, {q(label)}, {q(ty)}, {q(path)}, {q(ops)}, {q(vals)});")
o.append('\n-- ---- DECISION_DEFINITION (return-based builder rules; DRL_TEXT and RESULT_ID set at startup) ----')
for flow, g, name, spec in RULES:
    js = json.dumps(spec, separators=(',', ':'))
    assert len(js) < 3900, name
    o.append(f"-- {flow}.{g}: {name} -> {spec['resultKey']}")
    o.append(f"INSERT INTO DECISION_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)")
    o.append(f"VALUES (DECISION_DEFINITION_SEQ.NEXTVAL, (SELECT g.ID FROM DECISION_GROUP g JOIN DECISION_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = {q(flow)} AND g.GROUP_CODE = {q(g)}), {q(name)}, 'BUILDER',")
    o.append(f"  TO_CLOB({q(js)}),")
    o.append("  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);")
o.append('\nCOMMIT;\n')
o.append("""-- ---- check -----------------------------------------------------------------------
SELECT f.FLOW_CODE, g.GROUP_CODE, g.ORDER_NO, COUNT(d.ID) AS RULES
  FROM DECISION_FLOW f JOIN DECISION_GROUP g ON g.FLOW_ID = f.ID LEFT JOIN DECISION_DEFINITION d ON d.GROUP_ID = g.ID
 GROUP BY f.FLOW_CODE, g.GROUP_CODE, g.ORDER_NO ORDER BY f.FLOW_CODE, g.ORDER_NO;
SELECT f.FLOW_CODE, l.TARGET_NAME, l.METHOD_NAME, p.PARAM_POSITION, p.PARAM_TYPE, NVL(p.SOURCE_PROPERTY, '(DTO)') AS SOURCE_PROPERTY
  FROM DECISION_FLOW_LOOKUP l JOIN DECISION_FLOW f ON f.ID = l.FLOW_ID
  LEFT JOIN DECISION_FLOW_LOOKUP_PARAM p ON p.LOOKUP_ID = l.ID
 ORDER BY f.FLOW_CODE, l.TARGET_NAME, p.PARAM_POSITION;
SELECT f.FLOW_CODE, p.TARGET_NAME, p.PROVIDED_TYPE
  FROM DECISION_FLOW_PROVIDED p JOIN DECISION_FLOW f ON f.ID = p.FLOW_ID;
""")
sql_path = os.path.join(POC, 'db', 'sentinel-oracle', 'D03_decision_seed_rules.sql')
open(sql_path, 'w', newline='\n').write('\n'.join(o))

# ---------------------------------------------------------------- result keys (D04)
r = []
r.append("""-- =============================================================================
--  Rule Engine POC - DECISION_FLOW_RESULT (rule-engine 4.5.0) - Oracle, SENTINEL schema
-- =============================================================================
--  GENERATED by tools/seedgen/gen_decision.py from decision_data.py (RESULTS).
--  Creates the decision engine's result-key table (if it is not there yet) and seeds the result keys of
--  the three decision flows - %d keys, every data type used. Each key is computed by exactly one rule of D03.
--  Run it from CMD:
--      cd /d "D:\\RULE_ENGINE_UPDATE\\POC 1 DRL\\db\\sentinel-oracle" && run_sql.bat D04_decision_flow_result.sql
--  decision_setup.bat runs it too (after D03). Needs the DECISION_FLOW rows of D03.
--
--  Safe to re-run: the table and sequence are created only when missing, and a result key is inserted
--  only when its flow does not have it yet (keys of an older seed are not removed - use decision_reset.bat).
--
--  DATA_TYPE -> Java type of the value in decisionEngine.execute(..)'s Map:  NUMBER BigDecimal,
--  INTEGER Integer, LONG Long, DOUBLE Double, STRING String, BOOLEAN Boolean.
-- =============================================================================

DECLARE
    v_count NUMBER;
BEGIN
    SELECT COUNT(*) INTO v_count FROM user_tables WHERE table_name = 'DECISION_FLOW';
    IF v_count = 0 THEN
        RAISE_APPLICATION_ERROR(-20012, 'DECISION_FLOW does not exist. Run decision_setup.bat first.');
    END IF;

    SELECT COUNT(*) INTO v_count FROM user_tables WHERE table_name = 'DECISION_FLOW_RESULT';
    IF v_count = 0 THEN
        EXECUTE IMMEDIATE q'[
CREATE TABLE DECISION_FLOW_RESULT (
    ID         NUMBER(19)    NOT NULL,
    FLOW_ID    NUMBER(19)    NOT NULL,
    RESULT_KEY VARCHAR2(100) NOT NULL,
    DATA_TYPE  VARCHAR2(20)  NOT NULL,
    CONSTRAINT PK_DEC_FLOW_RESULT PRIMARY KEY (ID),
    CONSTRAINT FK_DEC_FLOW_RESULT_FLOW FOREIGN KEY (FLOW_ID) REFERENCES DECISION_FLOW (ID),
    CONSTRAINT UK_DEC_FLOW_RESULT_KEY UNIQUE (FLOW_ID, RESULT_KEY),
    CONSTRAINT CK_DEC_FLOW_RESULT_TYPE CHECK (DATA_TYPE IN ('NUMBER', 'INTEGER', 'LONG', 'DOUBLE', 'STRING', 'BOOLEAN'))
)]';
    END IF;

    SELECT COUNT(*) INTO v_count FROM user_sequences WHERE sequence_name = 'DECISION_FLOW_RESULT_SEQ';
    IF v_count = 0 THEN
        EXECUTE IMMEDIATE 'CREATE SEQUENCE DECISION_FLOW_RESULT_SEQ START WITH 1 INCREMENT BY 1 NOCACHE';
    END IF;
END;
/
""" % len(RESULTS))
last = None
for flow, key, dt, meaning in RESULTS:
    if flow != last:
        r.append(f"-- {flow}"); last = flow
    r.append(f"""-- {key} ({dt}): {meaning} - computed by rule '{keys_used[(flow, key)]}'
INSERT INTO DECISION_FLOW_RESULT (ID, FLOW_ID, RESULT_KEY, DATA_TYPE)
SELECT DECISION_FLOW_RESULT_SEQ.NEXTVAL, f.ID, {q(key)}, {q(dt)} FROM DECISION_FLOW f
 WHERE f.FLOW_CODE = {q(flow)}
   AND NOT EXISTS (SELECT 1 FROM DECISION_FLOW_RESULT r WHERE r.FLOW_ID = f.ID AND r.RESULT_KEY = {q(key)});""")
r.append("\nCOMMIT;\n")
r.append("""SELECT f.FLOW_CODE, r.ID, r.RESULT_KEY, r.DATA_TYPE
  FROM DECISION_FLOW_RESULT r JOIN DECISION_FLOW f ON f.ID = r.FLOW_ID
 ORDER BY f.ID, r.ID;
""")
open(os.path.join(POC, 'db', 'sentinel-oracle', 'D04_decision_flow_result.sql'), 'w', newline='\n').write('\n'.join(r))

# ---------------------------------------------------------------- LIKE example on an existing seed (D06, 4.5.5)
F6 = [f for f in FIELDS if f[1] in NEW_455['fields']]
K6 = [x for x in RESULTS if (x[0], x[1]) in NEW_455['results']]
R6 = [x for x in RULES if (x[0], x[2]) in NEW_455['rules']]
def dgrp(flow, g): return f"(SELECT g.ID FROM DECISION_GROUP g JOIN DECISION_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = {q(flow)} AND g.GROUP_CODE = {q(g)})"
d6 = []
d6.append(f"""-- =============================================================================
--  Rule Engine POC - decision engine LIKE example (rule-engine 4.5.5) - Oracle, SENTINEL schema
-- =============================================================================
--  GENERATED by tools/seedgen/gen_decision.py from decision_data.py (NEW_455) - change the data there.
--  Run ONCE on the database that already holds the decision seed (decision_setup.bat), with the POC on
--  rule-engine 4.5.5:
--      cd /d "D:\\RULE_ENGINE_UPDATE\\POC 1 DRL\\db\\sentinel-oracle" && run_sql.bat D06_decision_like_4_5_5.sql
--  decision_setup.bat / decision_reset.bat already include these rows (D03 + D04): no need to run it after them.
--
--  Adds (only what is missing - safe to re-run):
--    catalog field : {', '.join(f[1] + ' (' + f[5] + ')' for f in F6)}
--    result key    : {', '.join(x[0] + '.' + x[1] + ' ' + x[2] for x in K6)}
--    rule          : {', '.join(x[0] + '.' + x[1] + ' ' + repr(x[2]) for x in R6)}
--  RESULT_ID of the new rule is filled by the library at startup (as for D03). Nothing else is changed.
-- =============================================================================
""")
d6.append('-- ---- catalog field -------------------------------------------------------------')
for flow, key, label, ty, path, ops, vals in F6:
    fid = 'NULL' if flow is None else flow_id(flow)
    d6.append(f"INSERT INTO DECISION_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES)\nSELECT DECISION_FIELD_CATALOG_SEQ.NEXTVAL, {fid}, {q(key)}, {q(label)}, {q(ty)}, {q(path)}, {q(ops)}, {q(vals)} FROM DUAL\n WHERE NOT EXISTS (SELECT 1 FROM DECISION_FIELD_CATALOG c WHERE c.FIELD_KEY = {q(key)} AND NVL(c.FLOW_ID, -1) = NVL({fid}, -1));")
d6.append('\n-- ---- result key ----------------------------------------------------------------')
for flow, key, dt, meaning in K6:
    d6.append(f"""-- {key} ({dt}): {meaning}
INSERT INTO DECISION_FLOW_RESULT (ID, FLOW_ID, RESULT_KEY, DATA_TYPE)
SELECT DECISION_FLOW_RESULT_SEQ.NEXTVAL, f.ID, {q(key)}, {q(dt)} FROM DECISION_FLOW f
 WHERE f.FLOW_CODE = {q(flow)}
   AND NOT EXISTS (SELECT 1 FROM DECISION_FLOW_RESULT r WHERE r.FLOW_ID = f.ID AND r.RESULT_KEY = {q(key)});""")
d6.append('\n-- ---- rule (DRL_TEXT and RESULT_ID set at startup) --------------------------------')
for flow, g, name, spec in R6:
    js = json.dumps(spec, separators=(',', ':'))
    d6.append(f"-- {flow}.{g}: {name} -> {spec['resultKey']}")
    d6.append(f"INSERT INTO DECISION_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)")
    d6.append(f"SELECT DECISION_DEFINITION_SEQ.NEXTVAL, {dgrp(flow, g)}, {q(name)}, 'BUILDER',")
    d6.append(f"  TO_CLOB({q(js)}),")
    d6.append(f"  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP FROM DUAL")
    d6.append(f" WHERE NOT EXISTS (SELECT 1 FROM DECISION_DEFINITION d WHERE d.GROUP_ID = {dgrp(flow, g)} AND d.RULE_NAME = {q(name)});")
d6.append('\nCOMMIT;\n')
d6.append("""-- ---- check -----------------------------------------------------------------------
SELECT FIELD_KEY, DATA_TYPE, ALLOWED_OPS FROM DECISION_FIELD_CATALOG WHERE ALLOWED_OPS LIKE '%LIKE%';
SELECT f.FLOW_CODE, r.ID, r.RESULT_KEY, r.DATA_TYPE
  FROM DECISION_FLOW_RESULT r JOIN DECISION_FLOW f ON f.ID = r.FLOW_ID WHERE f.FLOW_CODE = 'CASH_WITHDRAWAL' ORDER BY r.ID;
SELECT g.GROUP_CODE, d.ID, d.RULE_NAME, d.ACTIVE
  FROM DECISION_DEFINITION d JOIN DECISION_GROUP g ON g.ID = d.GROUP_ID
 WHERE DBMS_LOB.INSTR(d.SOURCE_JSON, '"LIKE"') > 0 OR DBMS_LOB.INSTR(d.SOURCE_JSON, '"NOT_LIKE"') > 0;
""")
open(os.path.join(POC, 'db', 'sentinel-oracle', 'D06_decision_like_4_5_5.sql'), 'w', newline='\n').write('\n'.join(d6))

# ---------------------------------------------------------------- PowerShell test runner
def ps(s): return s.replace("'", "''")
p = []
p.append("""<#
  Rule Engine POC - decision engine (rule-engine 4.5.0, return-based rules): run the %d decision scenarios
  against the running app. GENERATED by tools/seedgen/gen_decision.py from decision_data.py.

    powershell -ExecutionPolicy Bypass -File .\\decision-test.ps1          # app on http://localhost:8080
    powershell -ExecutionPolicy Bypass -File .\\decision-test.ps1 -Base http://host:port

  Prereq: db\\sentinel-oracle\\decision_setup.bat (or decision_reset.bat) ran, and the app started with
  decision-engine.enabled: true. Each decision endpoint returns the flow's result map; it must equal the
  expected map key by key (numbers compared by value, 4 decimals). An expected "HTTP 422" means a lookup fails.
#>
param([string]$Base="http://localhost:8080")
$ErrorActionPreference="Stop"
function GetJ($p){ Invoke-RestMethod -Method Get -Uri "$Base$p" }

Write-Host "`nDecision flows - context sources and result keys" -ForegroundColor Cyan
foreach($f in @("CARD_ISSUANCE","CASH_WITHDRAWAL","DEPOSIT_OPENING")){
  Write-Host "  $f" -ForegroundColor Yellow
  foreach($l in (GetJ "/admin/decision/flows/$f/lookups")){
    $args2 = @($l.params | ForEach-Object { $t = ($_.paramType -split '\\.')[-1]; if($_.sourceProperty){ "$t<-$($_.sourceProperty)" } else { "$t(DTO)" } }) -join ", "
    $svc = ($l.serviceClass -split '\\.')[-1]
    Write-Host ("    {0,-14} = {1}.{2}({3})" -f $l.targetName, $svc, $l.methodName, $args2)
    foreach($w in @($l.warnings)){ if($w){ Write-Host "                   warning: $w" -ForegroundColor DarkYellow } }
  }
  foreach($pv in (GetJ "/admin/decision/flows/$f/provided")){ Write-Host ("    {0,-14} = provided {1}" -f $pv.targetName, $pv.providedType) }
  $rd = GetJ "/admin/decision/flows/$f/required-data"
  Write-Host ("    lookups that run (required-data roots): {0}" -f (($rd.roots) -join ", ")) -ForegroundColor DarkGray
  foreach($k in (GetJ "/admin/decision/flows/$f/results")){
    $by = if($k.ruleName){ "rule '" + $k.ruleName + "'" } else { "NO RULE" }
    Write-Host ("    result {0,-21} {1,-8} <- {2}" -f $k.resultKey, $k.dataType, $by) -ForegroundColor DarkCyan
  }
}

function Same($a,$b){
  if($null -eq $a -or $null -eq $b){ return ($null -eq $a -and $null -eq $b) }
  if($a -is [bool] -or $b -is [bool]){ return ($a -is [bool]) -and ($b -is [bool]) -and ($a -eq $b) }
  if($a -is [string] -or $b -is [string]){ return ($a -is [string]) -and ($b -is [string]) -and ($a -ceq $b) }
  return [math]::Round([decimal]$a - [decimal]$b, 4) -eq 0
}
function Show($m){ if($m -is [string]){ return $m }; return ($m | ConvertTo-Json -Compress) }

Write-Host "`nDecision scenarios" -ForegroundColor Cyan
$script:pass=0; $script:fail=0
function V($id,$label,$path,$body,$expectJson,$note){
  $expect = $expectJson | ConvertFrom-Json
  try {
    $got = Invoke-RestMethod -Method Post -Uri "$Base$path" -ContentType "application/json" -Body $body
  } catch {
    $got = "HTTP " + $_.Exception.Response.StatusCode.value__
  }
  $diff = @()
  if($expect -is [string] -or $got -is [string]){
    if("$expect" -ne "$got"){ $diff += "expected $expect, got $(Show $got)" }
  } else {
    $names = @($expect.PSObject.Properties.Name) + @($got.PSObject.Properties.Name) | Select-Object -Unique
    foreach($n in $names){
      $e = $expect.$n; $g = $got.$n
      if(-not ($got.PSObject.Properties.Name -contains $n)){ $diff += "$n missing"; continue }
      if(-not ($expect.PSObject.Properties.Name -contains $n)){ $diff += "$n not expected"; continue }
      if(-not (Same $e $g)){ $diff += "$n expected $(Show $e) got $(Show $g)" }
    }
  }
  if($diff.Count -eq 0){ $script:pass++; $mark="PASS"; $color="Green" } else { $script:fail++; $mark="FAIL"; $color="Red" }
  Write-Host ("  {0} {1,-4} {2,-32} {3}" -f $mark,$id,$label,(Show $got)) -ForegroundColor $color
  foreach($d in $diff){ Write-Host ("            {0}" -f $d) -ForegroundColor Red }
  Write-Host ("            {0}" -f $note) -ForegroundColor DarkGray
}""" % len(SCEN))
for sid, label, path, body, note in SCEN:
    p.append(f"V '{ps(sid)}' '{ps(label)}' '{path}' '{ps(json.dumps(body, separators=(',', ':')))}' '{ps(json.dumps(RESULTS_BY_ID[sid], separators=(',', ':')))}' '{ps(note)}'")
p.append("""$color = if($script:fail -eq 0){"Green"}else{"Red"}
Write-Host ("`n{0} passed, {1} failed (of {2})" -f $script:pass,$script:fail,($script:pass+$script:fail)) -ForegroundColor $color
""")
open(os.path.join(POC, 'decision-test.ps1'), 'w', newline='\r\n').write('\n'.join(p))

# ---------------------------------------------------------------- IntelliJ HTTP file
h = ["### Rule-engine POC - decision engine (rule-engine 4.5.0): 3 decision flows, return-based rules",
     "### GENERATED by tools/seedgen/gen_decision.py. The same scenarios with PASS/FAIL: powershell -ExecutionPolicy Bypass -File .\\decision-test.ps1",
     "### Result keys of a flow and the rule that computes each: GET http://localhost:8080/admin/decision/flows/{flowCode}/results",
     ""]
titles = {CP: 'CARD_ISSUANCE  (CardDecisionService -> decisionEngine.execute(request))',
          WP: 'CASH_WITHDRAWAL  (CashWithdrawalDecisionService -> decisionEngine.execute(request, Map.of("vault", position)))',
          DPP: 'DEPOSIT_OPENING  (DepositDecisionService -> decisionEngine.execute(request))'}
last = None
for sid, label, path, body, note in SCEN:
    if path != last:
        h.append(f"################## {titles[path]} ##################\n"); last = path
    h.append(f"### {sid} {label} -> {json.dumps(RESULTS_BY_ID[sid], separators=(',', ':'))}")
    h.append(f"### {note}")
    h.append(f"POST http://localhost:8080{path}")
    h.append("Content-Type: application/json\n")
    h.append(json.dumps(body, separators=(',', ':')) + "\n")
open(os.path.join(POC, 'decision-requests.http'), 'w', newline='\n').write('\n'.join(h))
print('\nwritten:', sql_path, 'D04_decision_flow_result.sql', 'D06_decision_like_4_5_5.sql', 'decision-test.ps1', 'decision-requests.http')
