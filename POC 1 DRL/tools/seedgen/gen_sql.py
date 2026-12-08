import sys; from data import *
OUT=sys.argv[1]
def q(v):
    if v is None: return 'NULL'
    v=str(v).replace("'","''")
    parts=v.split('&')
    return " || CHR(38) || ".join("'"+p+"'" for p in parts) if len(parts)>1 else "'"+v+"'"
FID=lambda f: f"(SELECT ID FROM RULE_FLOW WHERE FLOW_CODE = {q(f)})"
LID=lambda f,t: f"(SELECT l.ID FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID WHERE f.FLOW_CODE = {q(f)} AND l.TARGET_NAME = {q(t)})"
def sig(m,params): return f"{m}({', '.join(t.split('.')[-1] for t,s in params)})"
def lookup_sql(o,flow,svc,m,params,t,c):
    o.append(f"-- {flow} / {t} = {sig(m,params)}" + (f"  -- {c}" if c else ''))
    o.append(f"INSERT INTO RULE_FLOW_LOOKUP (ID, FLOW_ID, SERVICE_CLASS, METHOD_NAME, TARGET_NAME) VALUES (RULE_FLOW_LOOKUP_SEQ.NEXTVAL, {FID(flow)}, {q(svc)}, {q(m)}, {q(t)});")
    for i,(ty,src) in enumerate(params,1):
        o.append(f"INSERT INTO RULE_FLOW_LOOKUP_PARAM (ID, LOOKUP_ID, PARAM_POSITION, PARAM_TYPE, SOURCE_PROPERTY) VALUES (RULE_FLOW_LOOKUP_PARAM_SEQ.NEXTVAL, {LID(flow,t)}, {i}, {q(ty)}, {q(src)});")
def field_sql(o,flow,k,lab,ty,path,ops,vals):
    fid='NULL' if flow is None else FID(flow)
    o.append(f"INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES) VALUES (RULE_FIELD_CATALOG_SEQ.NEXTVAL, {fid}, {q(k)}, {q(lab)}, {q(ty)}, {q(path)}, {q(ops)}, {q(vals)});")
def rule_sql(o,flow,g,name,spec):
    grp=f"(SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = {q(flow)} AND g.GROUP_CODE = {q(g)})"
    o.append(f"-- {flow}.{g}: {name}")
    o.append(f"INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)\nVALUES (RULE_DEFINITION_SEQ.NEXTVAL, {grp}, {q(name)}, 'BUILDER',\n  TO_CLOB({q(js(spec))}),\n  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP);")
CHECK='''
-- ---- check -----------------------------------------------------------------------
SELECT f.FLOW_CODE, g.GROUP_CODE, g.ORDER_NO, COUNT(d.ID) AS RULES
  FROM RULE_FLOW f JOIN RULE_GROUP g ON g.FLOW_ID = f.ID LEFT JOIN RULE_DEFINITION d ON d.GROUP_ID = g.ID
 GROUP BY f.FLOW_CODE, g.GROUP_CODE, g.ORDER_NO ORDER BY f.FLOW_CODE, g.ORDER_NO;
SELECT f.FLOW_CODE, l.TARGET_NAME, l.METHOD_NAME, p.PARAM_POSITION, p.PARAM_TYPE, NVL(p.SOURCE_PROPERTY, '(DTO)') AS SOURCE_PROPERTY
  FROM RULE_FLOW_LOOKUP l JOIN RULE_FLOW f ON f.ID = l.FLOW_ID
  LEFT JOIN RULE_FLOW_LOOKUP_PARAM p ON p.LOOKUP_ID = l.ID
 ORDER BY f.FLOW_CODE, l.TARGET_NAME, p.PARAM_POSITION;
SELECT f.FLOW_CODE, p.TARGET_NAME, p.PROVIDED_TYPE
  FROM RULE_FLOW_PROVIDED p JOIN RULE_FLOW f ON f.ID = p.FLOW_ID;
'''
SCEN_HDR='''--  Scenarios covered
--    TRANSFER  request data as a lookup (transaction); two methods of one service with the same DTO
--              (user, userBlock); a lookup that may return null (userBlock); a DTO with two copied keys
--              (userLimit); field-to-field compare (amount > userLimit.limit)
--              4.2: riskProfile(GetProduct, String customerId<-userId, String channel, BigDecimal amount)
--                   = DTO + single values mixed, and a parameter whose name differs from the request property;
--                   fxRates() = a no-argument method
--    LOAN      a lookup reused from another flow (user); a lookup no active rule reads (userBlock -> skipped)
--              4.2: emi(BigDecimal amount, Integer tenureMonths) = single values only (null tenure allowed)
--    CLOSURE   a PROVIDED value (settlement, passed by ClosureRuleService)
--              4.2: user(String userId) = an overload of user(GetUser), chosen by PARAM_TYPE
--    all       COMPLIANCE exists in TRANSFER and CLOSURE - the #flow guard keeps them apart
--    4.5.5     LIKE / NOT_LIKE on transaction.remarks (contains / does not contain, case-sensitive)
'''
# ---------- 05 full seed ----------
o=[f'''-- =============================================================================
--  Rule Engine POC - full rule seed for rule-engine 4.2.0 (Oracle, SENTINEL schema)
-- =============================================================================
--  Run on EMPTY rule tables: after 01_create.sql + 02_seed.sql (fresh install), or after
--  90_clear_rules.sql (start the rule data again from scratch).
--  Inserts: 3 flows, their groups, {sum(1 for x in LOOKUPS if not x[4])} RULE_FLOW_LOOKUP rows with their RULE_FLOW_LOOKUP_PARAM rows,
--  {sum(1 for x in LOOKUPS if x[4])} RULE_FLOW_PROVIDED row, {len(FIELDS)} catalog fields and {len(RULES)} builder rules.
--  Generated from the same definition as seed.ps1 and test-requests.http - keep them in sync.
--
--  RULE_FLOW_LOOKUP_PARAM: one row per method parameter, PARAM_POSITION 1..n in declaration order.
--    SOURCE_PROPERTY NULL  -> DTO mode   (new PARAM_TYPE, same-named request properties copied)
--    SOURCE_PROPERTY set   -> value mode (that request property is passed as it is)
--
--  DRL_TEXT is a placeholder: the library regenerates every builder rule from SOURCE_JSON at startup.
--
{SCEN_HDR}--
--  Plain SQL - '&' is written as CHR(38) so no tool asks for substitution variables.
-- =============================================================================
''','-- ---- RULE_FLOW ---------------------------------------------------------------']
for code,req,label,groups in FLOWS:
    o.append(f"INSERT INTO RULE_FLOW (ID, FLOW_CODE, REQUEST_CLASS, FACT_TYPE, LABEL, ACTIVE) VALUES (RULE_FLOW_SEQ.NEXTVAL, {q(code)}, {q(req)}, NULL, {q(label)}, 1);")
o.append('\n-- ---- RULE_GROUP (fired in ORDER_NO order) -------------------------------------')
for code,req,label,groups in FLOWS:
    for i,g in enumerate(groups,1):
        o.append(f"INSERT INTO RULE_GROUP (ID, FLOW_ID, GROUP_CODE, ORDER_NO, ACTIVE, RECORD_DT) VALUES (RULE_GROUP_SEQ.NEXTVAL, {FID(code)}, {q(g)}, {i}, 1, SYSTIMESTAMP);")
o.append('\n-- ---- RULE_FLOW_LOOKUP + RULE_FLOW_LOOKUP_PARAM (methods the library calls) -------')
for flow,svc,m,params,prov,t,c,new in LOOKUPS:
    if prov: continue
    lookup_sql(o,flow,svc,m,params,t,c)
o.append('\n-- ---- RULE_FLOW_PROVIDED (values the caller passes, no method) -------------------')
for flow,svc,m,params,prov,t,c,new in LOOKUPS:
    if not prov: continue
    o.append(f"-- {flow} / {t}: {c}")
    o.append(f"INSERT INTO RULE_FLOW_PROVIDED (ID, FLOW_ID, TARGET_NAME, PROVIDED_TYPE) VALUES (RULE_FLOW_PROVIDED_SEQ.NEXTVAL, {FID(flow)}, {q(t)}, {q(prov)});")
o.append('\n-- ---- RULE_FIELD_CATALOG (first DRL_PATH segment = a TARGET_NAME) ----------------')
for flow,k,lab,ty,path,ops,vals,new in FIELDS: field_sql(o,flow,k,lab,ty,path,ops,vals)
o.append('\n-- ---- RULE_DEFINITION (builder rules; DRL_TEXT regenerated at startup) ----------')
for flow,g,name,spec,new in RULES: rule_sql(o,flow,g,name,spec)
o.append('\nCOMMIT;\n'+CHECK)
open(OUT+'/05_seed_rules.sql','w').write("\n".join(o)+"\n")

# ---------- 08 additions on top of the 4.1 seed ----------
newL=[x for x in LOOKUPS if x[7] is True]; newF=[x for x in FIELDS if x[7] is True]; newR=[x for x in RULES if x[4] is True]
o=[f'''-- =============================================================================
--  Rule Engine POC - 4.2.0 scenario rows, added to an EXISTING 4.1 rule seed (Oracle, SENTINEL)
-- =============================================================================
--  Run ONCE, after 07_upgrade_to_4_2_0.sql, on the database that already holds the 4.1 rule seed
--  (05_seed_4_0_0.sql + 06_upgrade_to_4_1_0.sql). A fresh install runs 05_seed_rules.sql instead,
--  which already contains everything below.
--
--  What it adds / changes:
--    1. ACCOUNT_CLOSURE / user  : switch to the overload user(String userId)   (value mode)
--    2. {len(newL)} new lookups            : {', '.join(sig(x[2],x[3]) for x in newL)}
--    3. {len(newF)} new catalog fields     : {', '.join(x[1] for x in newF)}
--    4. {len(newR)} new builder rules      : {'; '.join(x[2] for x in newR)}
--  Existing rules, fields and business (RE_*) data are not touched.
--
--  Approval: rows inserted by SQL do not go through maker-checker (same as 05).
-- =============================================================================

-- 1. ACCOUNT_CLOSURE / user: user(GetUser) -> user(String userId)
UPDATE RULE_FLOW_LOOKUP_PARAM
   SET PARAM_TYPE = 'java.lang.String', SOURCE_PROPERTY = 'userId'
 WHERE LOOKUP_ID = {LID('ACCOUNT_CLOSURE','user')}
   AND PARAM_POSITION = 1;

-- 2. new lookups with their parameters''']
for flow,svc,m,params,prov,t,c,new in newL: lookup_sql(o,flow,svc,m,params,t,c)
o.append('\n-- 3. new catalog fields')
for flow,k,lab,ty,path,ops,vals,new in newF: field_sql(o,flow,k,lab,ty,path,ops,vals)
o.append('\n-- 4. new builder rules')
for flow,g,name,spec,new in newR: rule_sql(o,flow,g,name,spec)
o.append('\nCOMMIT;\n'+CHECK)
open(OUT+'/08_seed_4_2_0_additions.sql','w').write("\n".join(o)+"\n")

# ---------- 09 LIKE example (rule-engine 4.5.5) on top of an existing seed ----------
F455=[x for x in FIELDS if x[7]=='4.5.5']; R455=[x for x in RULES if x[4]=='4.5.5']
def grp(flow,g): return f"(SELECT g.ID FROM RULE_GROUP g JOIN RULE_FLOW f ON f.ID = g.FLOW_ID WHERE f.FLOW_CODE = {q(flow)} AND g.GROUP_CODE = {q(g)})"
o=[f'''-- =============================================================================
--  Rule Engine POC - LIKE / NOT_LIKE example (rule-engine 4.5.5), Oracle, SENTINEL schema
-- =============================================================================
--  GENERATED by tools/seedgen/gen_sql.py from data.py - change the data there and regenerate.
--  Run ONCE on the database that already holds the rule seed (05_seed_rules.sql, or 05 + 08 of 4.2),
--  with the POC on rule-engine 4.5.5:
--      cd /d "D:\\RULE_ENGINE_UPDATE\\POC 1 DRL\\db\\sentinel-oracle" && run_sql.bat 09_seed_4_5_5_like.sql
--  A fresh install does not need it: 05_seed_rules.sql already contains these rows.
--
--  Adds (only what is missing - safe to re-run):
--    {len(F455)} catalog field   : {', '.join(x[1]+' ('+x[5]+')' for x in F455)}
--    {len(R455)} builder rules   : {'; '.join(x[2] for x in R455)}
--  Nothing else is changed: existing rules, fields and RE_* data stay as they are.
--  LIKE = contains, NOT_LIKE = does not contain; case-sensitive, no wildcards; null remarks -> both false,
--  so the existing scenarios (no remarks) are not affected.
--  Approval: rows inserted by SQL do not go through maker-checker (same as 05).
-- =============================================================================
''','-- ---- catalog field -------------------------------------------------------------']
for flow,k,lab,ty,path,ops,vals,new in F455:
    fid='NULL' if flow is None else FID(flow)
    o.append(f"INSERT INTO RULE_FIELD_CATALOG (ID, FLOW_ID, FIELD_KEY, LABEL, DATA_TYPE, DRL_PATH, ALLOWED_OPS, ALLOWED_VALUES)\nSELECT RULE_FIELD_CATALOG_SEQ.NEXTVAL, {fid}, {q(k)}, {q(lab)}, {q(ty)}, {q(path)}, {q(ops)}, {q(vals)} FROM DUAL\n WHERE NOT EXISTS (SELECT 1 FROM RULE_FIELD_CATALOG c WHERE c.FIELD_KEY = {q(k)} AND NVL(c.FLOW_ID, -1) = NVL({fid}, -1));")
o.append('\n-- ---- builder rules (DRL_TEXT regenerated from SOURCE_JSON at startup) -----------')
for flow,g,name,spec,new in R455:
    o.append(f"-- {flow}.{g}: {name}")
    o.append(f"INSERT INTO RULE_DEFINITION (ID, GROUP_ID, RULE_NAME, SOURCE_TYPE, SOURCE_JSON, DRL_TEXT, VERSION_NO, STATUS, ACTIVE, CREATED_BY, UPDATED_AT, RECORD_DT)\nSELECT RULE_DEFINITION_SEQ.NEXTVAL, {grp(flow,g)}, {q(name)}, 'BUILDER',\n  TO_CLOB({q(js(spec))}),\n  TO_CLOB('// regenerated from SOURCE_JSON at startup'), 1, 'ACTIVE', 1, 'seed', SYSTIMESTAMP, SYSTIMESTAMP FROM DUAL\n WHERE NOT EXISTS (SELECT 1 FROM RULE_DEFINITION d WHERE d.GROUP_ID = {grp(flow,g)} AND d.RULE_NAME = {q(name)});")
o.append('\nCOMMIT;\n')
o.append("""-- ---- check -----------------------------------------------------------------------
SELECT FIELD_KEY, DATA_TYPE, ALLOWED_OPS FROM RULE_FIELD_CATALOG WHERE ALLOWED_OPS LIKE '%LIKE%';
SELECT f.FLOW_CODE, g.GROUP_CODE, d.ID, d.RULE_NAME, d.ACTIVE
  FROM RULE_DEFINITION d JOIN RULE_GROUP g ON g.ID = d.GROUP_ID JOIN RULE_FLOW f ON f.ID = g.FLOW_ID
 WHERE DBMS_LOB.INSTR(d.SOURCE_JSON, '"LIKE"') > 0 OR DBMS_LOB.INSTR(d.SOURCE_JSON, '"NOT_LIKE"') > 0;
""")
open(OUT+'/09_seed_4_5_5_like.sql','w').write("\n".join(o)+"\n")
print('sql ok')
