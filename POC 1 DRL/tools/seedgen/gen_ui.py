# Generates rule-builder-ui/src/data/scenarios.ts: each scenario with the rules that block it.
# A rule blocks a scenario when its conditions match the request together with the seed business data
# below (02_seed.sql / business-data.sql) and the values the POC lookups compute. Also checks that the
# final message equals the scenario's expected result.
#   python tools\seedgen\gen_ui.py ..\rule-builder-ui\src\data\scenarios.ts
import sys, json, os; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__))); from data import *
from decimal import Decimal as D
USERS={'USER-001':dict(kyc=True,blocked=None,credit=700),'USER-002':dict(kyc=True,blocked=True,credit=700),
       'USER-003':dict(kyc=False,blocked=None,credit=None),'USER-004':dict(kyc=True,blocked=None,credit=550)}
DRRES={'100001':1,'200001':0}
ACC={'ACC-900':(0,'ACTIVE'),'ACC-901':(1500,'ACTIVE'),'ACC-902':(0,'DORMANT'),'ACC-903':(0,'FROZEN')}
def ctx(path,b):
    u=b.get('userId'); usr=USERS.get(u)
    if path.endswith('transactions/validate'):
        if not usr: return None
        amt=D(str(b['amount'])); ch=b.get('channel')
        score=(40 if ch=='AGENT' else 20 if ch=='ONLINE' else 0)+(30 if DRRES.get(b['sourceAccount'])==1 else 0)+(30 if amt>=100000 else 0)
        return {'transaction.amount':amt,'transaction.currency':b['currency'],'transaction.channel':ch,'transaction.country':b.get('country'),
                'transaction.dailyTxnCount':b.get('dailyTxnCount'),'product.drRes':DRRES[b['sourceAccount']],'userLimit.limit':D(10000),
                'user.kycVerified':usr['kyc'],'userBlock.blocked':usr['blocked'],'riskProfile.score':score,'fxRates.usdCapPerTxn':D(1000),
                'transaction.remarks':b.get('remarks')}
    if path.endswith('loans/validate'):
        if not usr or usr['credit'] is None: return None
        amt=D(str(b['amount'])); m=b.get('tenureMonths') or 12
        emi=(amt*(1+D('0.10')*D(m)/12)/m)
        return {'loan.amount':amt,'customer.creditScore':usr['credit'],'user.kycVerified':usr['kyc'],'emi.monthlyInstallment':emi}
    if not usr: return None
    bal,st=ACC[b['accountNo']]
    return {'account.balance':D(bal),'account.status':st,'settlement.pendingCharges':D(500) if b.get('earlyClosure') else D(0),'user.kycVerified':usr['kyc']}
def leaf(c,cx):
    l=cx.get(c['field'])
    r=cx.get(c['valueField']) if 'valueField' in c else c['value']
    if l is None or r is None: return False
    if c['operator'] in ('LIKE','NOT_LIKE'):          # 4.5.5: contains / does not contain, case-sensitive
        t=str(l) if not isinstance(l,D) else format(l.normalize(),'f')
        return (str(r) in t) == (c['operator']=='LIKE')
    if isinstance(l,D) or isinstance(l,int) and not isinstance(l,bool): l=D(str(l)); r=D(str(r)) if not isinstance(r,str) else r
    op=c['operator']
    return {'==':l==r,'!=':l!=r,'>':l>r,'<':l<r,'>=':l>=r,'<=':l<=r}[op]
def node(n,cx):
    if n['type']=='CONDITION': return leaf(n,cx)
    vals=[node(ch,cx) for ch in n['children']]
    return all(vals) if n['operator']=='AND' else any(vals)
GO={f[0]:f[3] for f in FLOWS}
FLOWOF={'transactions':'TRANSFER_TRANSACTION','loans':'LOAN_APPLICATION','account-closures':'ACCOUNT_CLOSURE'}
out=[]
for i,l,p,b,m,n in SCEN:
    body=json.loads(b); flow=FLOWOF[p.split('/')[2]]; cx=ctx(p,body)
    blockers=[]
    if cx is not None:
        for (fl,g,name,spec,new) in RULES:
            if fl==flow and node(spec['conditionTree'],cx):
                blockers.append((GO[flow].index(g),-spec['salience'],g,name,spec['then']['message'],spec['salience']))
        blockers.sort()
    final = 'HTTP 422' if cx is None else (blockers[-1][4] if blockers else 'VALID')
    ok = final==m
    print(('OK ' if ok else 'MISMATCH ')+i, final, [x[3] for x in blockers])
    out.append(dict(id=i,label=l,flow=flow,body=body,expect=m,note=n,blockers=[dict(group=x[2],rule=x[3],salience=x[5],message=x[4]) for x in blockers]))

F={'TRANSFER_TRANSACTION':'transfer','LOAN_APPLICATION':'loan','ACCOUNT_CLOSURE':'closure'}
def ts(o): return json.dumps(o, ensure_ascii=False)
HEAD='// -----------------------------------------------------------------------------\n// The POC\'s test scenarios - the same %d as seed.ps1 / test-requests.http in "POC 1 DRL"\n// (generated from POC 1 DRL/tools/seedgen/data.py and the seed business data).\n//\n// blockers = every seeded rule whose conditions match the scenario, in firing order\n// (group order of the flow, then higher salience first). Each one writes its message; the LAST\n// active one decides the final message. Switch ALL of them off and the request passes.\n// A 422 scenario fails in a lookup before any rule runs - switching rules off does not change it.\n// -----------------------------------------------------------------------------\n\nexport type FlowKey = \'transfer\' | \'loan\' | \'closure\'\n\nexport interface Blocker {\n  group: string\n  rule: string\n  salience: number\n  message: string\n}\n\nexport interface Scenario {\n  id: string\n  label: string\n  flow: FlowKey\n  flowCode: string\n  /** VALID, HTTP 422, or the exact block message with every seeded rule active */\n  expect: string\n  /** what the scenario demonstrates */\n  note: string\n  body: Record<string, unknown>\n  blockers: Blocker[]\n}\n\nexport const SCENARIOS: Scenario[] = ['
lines=[HEAD.replace('%d', str(len(out)))]
for s in out:
    bl=''.join('\n      { group: %s, rule: %s, salience: %d, message: %s },' % (ts(b['group']),ts(b['rule']),b['salience'],ts(b['message'])) for b in s['blockers'])
    lines.append('  { id: %s, label: %s, flow: %s, flowCode: %s, expect: %s,\n    note: %s,\n    body: %s,\n    blockers: [%s] },' % (
        ts(s['id']),ts(s['label']),ts(F[s['flow']]),ts(s['flow']),ts(s['expect']),ts(s['note']),ts(s['body']), bl + ('\n    ' if s['blockers'] else '')))
lines.append(']\n')
open(sys.argv[1],'w').write('\n'.join(lines))
print('written', sys.argv[1])
