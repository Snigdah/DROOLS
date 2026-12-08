import sys; from data import *
OUT=sys.argv[1]
def q(v):
    if v is None: return 'NULL'
    v=str(v).replace("'","''")
    parts=v.split('&')
    return " || CHR(38) || ".join("'"+p+"'" for p in parts) if len(parts)>1 else "'"+v+"'"
FID=lambda f: f"(SELECT ID FROM META_RULE_FLOW WHERE FLOW_CODE = {q(f)})"
LID=lambda f,t: f"(SELECT l.ID FROM META_RULE_FLOW_LOOKUP l JOIN META_RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = {q(f)} AND l.TARGET_NAME = {q(t)})"
def sig(m,params): return f"{m}({', '.join(t.split('.')[-1] for t,s in params)})"
def lookup_sql(o,flow,svc,m,params,t,c):
    o.append(f"-- {flow} / {t} = {sig(m,params)}" + (f"  -- {c}" if c else ''))
    o.append(f"INSERT INTO META_RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (META_RULE_FLOW_LOOKUP_SEQ.NEXTVAL, {FID(flow)}, {q(svc)}, {q(m)}, {q(t)});")
    for i,(ty,src) in enumerate(params,1):
        o.append(f"INSERT INTO META_RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (META_RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, {LID(flow,t)}, {i}, {q(ty)}, {q(src)});")
def field_sql(o,flow,k,lab,ty,path,ops,vals):
    fid='NULL' if flow is None else FID(flow)
    o.append(f"INSERT INTO META_RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (META_RULE_FIELD_CATALOG_SEQ.NEXTVAL, {fid}, {q(k)}, {q(lab)}, {q(ty)}, {q(path)}, {q(ops)}, {q(vals)});")
def rule_sql(o,flow,g,name,spec):
    grp=f"(SELECT g.ID FROM DEFN_RULE_GROUP g JOIN META_RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = {q(flow)} AND g.GROUP_CODE = {q(g)})"
    o.append(f"-- {flow}.{g}: {name}")
    o.append(f"INSERT INTO DEFN_RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)\nVALUES (DEFN_RULE_DEFINITION_SEQ.NEXTVAL, {grp}, {q(name)},\n  TO_CLOB({q(js(spec))}),\n  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);")
CHECK='''
-- ---- check -----------------------------------------------------------------------
SELECT f.FLOW_CODE, g.GROUP_CODE, g.ORDER_NO, COUNT(d.ID) AS RULES
  FROM META_RULE_FLOW f JOIN DEFN_RULE_GROUP g ON g.FLOW_ID = f.ID LEFT JOIN DEFN_RULE_DEFINITION d ON d.GROUP_ID = g.ID
 GROUP BY f.FLOW_CODE, g.GROUP_CODE, g.ORDER_NO ORDER BY f.FLOW_CODE, g.ORDER_NO;
SELECT f.FLOW_CODE, l.TARGET_NAME, l.METHOD_NAME, p.PARAM_POSITION, p.PARAM_TYPE, NVL(p.SOURCE_PROPERTY, '(DTO)') AS SOURCE_PROPERTY
  FROM META_RULE_FLOW_LOOKUP l JOIN META_RULE_FLOW f ON f.ID = l.FLOW_ID
  LEFT JOIN META_RULE_FLOW_LOOKUP_PARAM p ON p.LOOKUP_ID = l.ID
 ORDER BY f.FLOW_CODE, l.TARGET_NAME, p.PARAM_POSITION;
SELECT f.FLOW_CODE, p.TARGET_NAME, p.PROVIDED_TYPE
  FROM META_RULE_FLOW_PROVIDED p JOIN META_RULE_FLOW f ON f.ID = p.FLOW_ID;
'''
SCEN_HDR='''--  Scenarios covered
--    TRANSFER  request data as a lookup (transaction); two methods of one service with the same DTO
--              (user, userBlock); a lookup that may return null (userBlock); a DTO with two copied keys
--              (userLimit); field-to-field compare (amount > userLimit.limit)
--              riskProfile(GetProduct, String customerId<-userId, String channel, BigDecimal amount)
--                   = DTO + single values mixed, and a parameter whose name differs from the request property;
--                   fxRates() = a no-argument method
--    LOAN      a lookup reused from another flow (user); a lookup no active rule reads (userBlock -> skipped)
--              emi(BigDecimal amount, Integer tenureMonths) = single values only (null tenure allowed)
--    CLOSURE   a PROVIDED value (settlement, passed by ClosureRuleService)
--              user(String userId) = an overload of user(GetUser), chosen by PARAM_TYPE
--    all       COMPLIANCE exists in TRANSFER and CLOSURE - the #flow guard keeps them apart
--    LIKE      LIKE / NOT_LIKE on transaction.remarks (contains / does not contain, case-sensitive)
'''
# ---------- 05 full seed ----------
o=[f'''-- =============================================================================
--  Rule Engine POC - full rule seed for rule-engine 5.0.0 (Oracle, SENTINEL schema)
-- =============================================================================
--  Run on EMPTY rule tables: after 01_create.sql + 02_seed.sql (fresh install), or after
--  90_clear_rules.sql (start the rule data again from scratch).
--  Inserts: 3 flows, their groups, {sum(1 for x in LOOKUPS if not x[4])} META_RULE_FLOW_LOOKUP rows with their META_RULE_FLOW_LOOKUP_PARAM rows,
--  {sum(1 for x in LOOKUPS if x[4])} META_RULE_FLOW_PROVIDED row, {len(FIELDS)} catalog fields and {len(RULES)} builder rules.
--  Generated from the same definition as seed.ps1 and test-requests.http - keep them in sync.
--
--  META_RULE_FLOW_LOOKUP_PARAM: one row per method parameter, PARAM_POSITION 1..n in declaration order.
--    SOURCE_PROPERTY NULL  -> DTO mode   (new PARAM_TYPE, same-named request properties copied)
--    SOURCE_PROPERTY set   -> value mode (that request property is passed as it is)
--
--  DRL_TEXT is a placeholder: the library regenerates every builder rule from SOURCE_JSON at startup.
--
{SCEN_HDR}--
--  Plain SQL - '&' is written as CHR(38) so no tool asks for substitution variables.
-- =============================================================================
''','-- ---- META_RULE_FLOW ---------------------------------------------------------------']
for code,req,label,groups in FLOWS:
    o.append(f"INSERT INTO META_RULE_FLOW (ID, FLOW_CODE, REQUEST_CLASS, LABEL, ACTIVE) VALUES (META_RULE_FLOW_SEQ.NEXTVAL, {q(code)}, {q(req)}, {q(label)}, 1);")
o.append('\n-- ---- DEFN_RULE_GROUP (fired in ORDER_NO order) -------------------------------------')
for code,req,label,groups in FLOWS:
    for i,g in enumerate(groups,1):
        o.append(f"INSERT INTO DEFN_RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (DEFN_RULE_GROUP_SEQ.NEXTVAL, {FID(code)}, {q(g)}, {i}, 1, SYSTIMESTAMP);")
o.append('\n-- ---- META_RULE_FLOW_LOOKUP + META_RULE_FLOW_LOOKUP_PARAM (methods the library calls) -------')
for flow,svc,m,params,prov,t,c,new in LOOKUPS:
    if prov: continue
    lookup_sql(o,flow,svc,m,params,t,c)
o.append('\n-- ---- META_RULE_FLOW_PROVIDED (values the caller passes, no method) -------------------')
for flow,svc,m,params,prov,t,c,new in LOOKUPS:
    if not prov: continue
    o.append(f"-- {flow} / {t}: {c}")
    o.append(f"INSERT INTO META_RULE_FLOW_PROVIDED (ID, FLOW_ID, TARGET_NAME, PROVIDED_TYPE) VALUES (META_RULE_FLOW_PROVIDED_SEQ.NEXTVAL, {FID(flow)}, {q(t)}, {q(prov)});")
o.append('\n-- ---- META_RULE_FIELD_CATALOG (first DRL_PATH segment = a TARGET_NAME) ----------------')
for flow,k,lab,ty,path,ops,vals,new in FIELDS: field_sql(o,flow,k,lab,ty,path,ops,vals)
o.append('\n-- ---- DEFN_RULE_DEFINITION (builder rules; DRL_TEXT regenerated at startup) ----------')
for flow,g,name,spec,new in RULES: rule_sql(o,flow,g,name,spec)
o.append('\nCOMMIT;\n'+CHECK)
open(OUT+'/05_seed_rules.sql','w').write("\n".join(o)+"\n")

print('sql ok')
