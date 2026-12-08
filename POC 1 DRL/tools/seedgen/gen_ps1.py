import sys; from data import *
OUT=sys.argv[1]
def ps(v):
    if v is None: return '$null'
    return "'"+str(v).replace("'","''")+"'"
def params_ps(params):
    items=[]
    for t,s in params:
        items.append(f"@{{ paramType={ps(t)} }}" if s is None else f"@{{ paramType={ps(t)}; sourceProperty={ps(s)} }}")
    return "@(" + ", ".join(items) + ")"
o=[f'''<#
  Rule Engine POC (rule-engine 5.0.0) - run the test scenarios, and/or seed the rule set through the Admin API.
  Windows PowerShell 5+. Same rule set as db/sentinel-oracle/05_seed_rules.sql (generated together).

  HOW TO RUN (from the POC folder, while the app is running on http://localhost:8080):
    powershell -ExecutionPolicy Bypass -File .\\seed.ps1 -TestOnly     # Oracle: the rules came from the SQL scripts
    powershell -ExecutionPolicy Bypass -File .\\seed.ps1 -Test         # empty DB (e.g. PostgreSQL dev): seed via API, then test

  Switches:
    (none)      seed flows, groups, lookups (with their parameters), provided values, fields and rules via the Admin API
    -Test       seed, then run the scenarios
    -TestOnly   only run the scenarios (nothing is written)
    -Base URL   another host (default http://localhost:8080)

  Every scenario prints PASS or FAIL against its expected result; the last line counts them.
  Seeding needs approval OFF (rule changes would wait for a checker otherwise):
    set RULE_ENGINE_APPROVAL=false   in the CMD window before starting the app with the sentinel profile.
  Prereq for seeding: EMPTY rule tables and the RE_* business rows (02_seed.sql / db/business-data.sql).
#>
param([string]$Base="http://localhost:8080",[switch]$Test,[switch]$TestOnly)
$ErrorActionPreference="Stop"
function PostJ($p,$o){{ Invoke-RestMethod -Method Post -Uri "$Base$p" -ContentType "application/json" -Body ($o|ConvertTo-Json -Depth 30) }}
function GetJ($p){{ Invoke-RestMethod -Method Get -Uri "$Base$p" }}

if(-not $TestOnly){{
Write-Host "1/5 Flows + groups..." -ForegroundColor Cyan''']
for code,req,label,groups in FLOWS:
    g=", ".join(f'"{x}"' for x in groups)
    o.append(f'PostJ "/admin/flows" @{{ flowCode="{code}"; requestClass="{req}"; label="{label}"; groups=@({g}) }} | Out-Null')
o.append('\nWrite-Host "2/5 Lookups (META_RULE_FLOW_LOOKUP + META_RULE_FLOW_LOOKUP_PARAM)..." -ForegroundColor Cyan')
o.append('# params: list order = PARAM_POSITION; sourceProperty set = value mode, left out = DTO mode; @() = no-argument method')
for flow,svc,m,params,prov,t,c,new in LOOKUPS:
    if prov: continue
    if c: o.append(f'# {t}: {c}')
    o.append(f'PostJ "/admin/flows/{flow}/lookups" @{{ serviceClass={ps(svc)}; methodName={ps(m)}; targetName={ps(t)}; params={params_ps(params)} }} | Out-Null')
o.append('\nWrite-Host "3/5 Provided values (META_RULE_FLOW_PROVIDED)..." -ForegroundColor Cyan')
for flow,svc,m,params,prov,t,c,new in LOOKUPS:
    if not prov: continue
    o.append(f'# {t}: {c}')
    o.append(f'PostJ "/admin/flows/{flow}/provided" @{{ targetName={ps(t)}; providedType={ps(prov)} }} | Out-Null')
o.append('\nWrite-Host "4/5 Fields..." -ForegroundColor Cyan')
for flow,k,lab,ty,path,ops,vals,new in FIELDS:
    fc='' if flow is None else f'flowCode="{flow}"; '
    o.append(f'PostJ "/admin/fields" @{{ {fc}fieldKey="{k}"; label="{lab}"; dataType="{ty}"; drlPath="{path}"; allowedOps="{ops}"; allowedValues={ps(vals)} }} | Out-Null')
o.append('\nWrite-Host "5/5 Rules..." -ForegroundColor Cyan')
o.append('function GroupId($flow,$code){ ((GetJ "/admin/flows/$flow/groups") | Where-Object { $_.groupCode -eq $code -and -not $_.shared }).id }')
for flow,g,name,spec,new in RULES:
    o.append(f'PostJ "/admin/groups/$(GroupId "{flow}" "{g}")/rules" @{{ ruleName={ps(name)}; createdBy="seed"; sourceJson={ps(js(spec))} }} | Out-Null')
o.append('Write-Host "Seed complete." -ForegroundColor Green\n}')
o.append('''
if($Test -or $TestOnly){
  Write-Host "`nContext sources registered per flow (GET /admin/flows/{flow}/lookups and /provided)" -ForegroundColor Cyan
  foreach($f in @("TRANSFER_TRANSACTION","LOAN_APPLICATION","ACCOUNT_CLOSURE")){
    Write-Host "  $f" -ForegroundColor Yellow
    foreach($l in (GetJ "/admin/flows/$f/lookups")){
      $args2 = @($l.params | ForEach-Object { $t = ($_.paramType -split '\\.')[-1]; if($_.sourceProperty){ "$t<-$($_.sourceProperty)" } else { "$t(DTO)" } }) -join ", "
      $svc = ($l.serviceClass -split '\\.')[-1]
      Write-Host ("    {0,-12} = {1}.{2}({3})" -f $l.targetName, $svc, $l.methodName, $args2)
      foreach($w in @($l.warnings)){ if($w){ Write-Host "                 warning: $w" -ForegroundColor DarkYellow } }
    }
    foreach($p in (GetJ "/admin/flows/$f/provided")){ Write-Host ("    {0,-12} = provided {1}" -f $p.targetName, $p.providedType) }
    $rd = GetJ "/admin/flows/$f/required-data"
    Write-Host ("    lookups that run (required-data roots): {0}" -f (($rd.roots) -join ", ")) -ForegroundColor DarkGray
  }

  Write-Host "`nScenarios" -ForegroundColor Cyan
  $script:pass=0; $script:fail=0
  function V($id,$label,$path,$body,$expect,$note){
    try {
      $r=Invoke-RestMethod -Method Post -Uri "$Base$path" -ContentType "application/json" -Body $body
      $got= if($r.valid){"VALID"}else{$r.message}
    } catch {
      $code=$_.Exception.Response.StatusCode.value__
      $got="HTTP $code"
    }
    if($got -eq $expect){ $script:pass++; $mark="PASS"; $color="Green" } else { $script:fail++; $mark="FAIL"; $color="Red" }
    Write-Host ("  {0} {1,-3} {2,-30} {3}" -f $mark,$id,$label,$got) -ForegroundColor $color
    if($got -ne $expect){ Write-Host ("           expected: {0}" -f $expect) -ForegroundColor Red }
    Write-Host ("           {0}" -f $note) -ForegroundColor DarkGray
  }''')
for i,l,p,b,m,n in SCEN:
    o.append(f"  V {ps(i)} {ps(l)} {ps(p)} {ps(b)} {ps(m)} {ps(n)}")
o.append('''  $color = if($script:fail -eq 0){"Green"}else{"Red"}
  Write-Host ("`n{0} passed, {1} failed (of {2})" -f $script:pass,$script:fail,($script:pass+$script:fail)) -ForegroundColor $color
}''')
open(OUT+'/seed.ps1','w',newline='\r\n').write("\n".join(o)+"\n")

# test-requests.http
o=['''### Rule-engine POC (rule-engine 5.0.0) - 3 flows, every context built by the library
### Data: db/sentinel-oracle/ scripts (Oracle) or seed.ps1 (API). Base: http://localhost:8080
### The same scenarios run in one go, with PASS/FAIL:  powershell -ExecutionPolicy Bypass -File .\\seed.ps1 -TestOnly
''']
cur=None
for i,l,p,b,m,n in SCEN:
    sec={'T':'TRANSFER  (TransactionRuleService -> execute(request))','L':'LOAN  (LoanRuleService -> execute(request))','C':'ACCOUNT CLOSURE  (ClosureRuleService -> execute(request, Map.of("settlement", quote)))'}[i[0]]
    if sec!=cur:
        o.append(f"################## {sec} ##################\n"); cur=sec
    exp = m if m in ('VALID','HTTP 422') else 'BLOCKED  '+m
    o.append(f"### {i} {l} -> {exp}\n### {n}\nPOST http://localhost:8080{p}\nContent-Type: application/json\n\n{b}\n")
o.append('''################## Library admin ##################

### lookups of a flow: method, parameters (mode DTO/VALUE, source property), value type, warnings
GET http://localhost:8080/admin/flows/TRANSFER_TRANSACTION/lookups

###
GET http://localhost:8080/admin/flows/LOAN_APPLICATION/lookups

###
GET http://localhost:8080/admin/flows/ACCOUNT_CLOSURE/lookups

### provided values of the closure flow
GET http://localhost:8080/admin/flows/ACCOUNT_CLOSURE/provided

### which lookups the active rules need (loan: userBlock is not needed -> skipped)
GET http://localhost:8080/admin/flows/LOAN_APPLICATION/required-data

### builder palette of a flow
GET http://localhost:8080/admin/flows/TRANSFER_TRANSACTION/fields

### flows with their groups
GET http://localhost:8080/admin/flows

### preview the generated DRL of a rule without saving it (fxRates comes from the no-argument lookup)
POST http://localhost:8080/admin/rules/preview
Content-Type: application/json

{"ruleName":"Preview","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":10,
 "conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.amount","operator":">","valueField":"fxRates.usdCapPerTxn"}]},
 "then":{"decision":"block","message":"preview"}}

### add a lookup with several parameters (list order = position; sourceProperty = value mode, omitted = DTO mode)
### (example only - it fails with 400 "already used" because riskProfile is registered by the seed)
POST http://localhost:8080/admin/flows/TRANSFER_TRANSACTION/lookups
Content-Type: application/json

{"serviceClass":"com.example.droolspoc.lookup.RiskLookupService","methodName":"riskProfile","targetName":"riskProfile",
 "params":[{"paramType":"com.example.droolspoc.lookup.dto.GetProduct"},
           {"paramType":"java.lang.String","sourceProperty":"userId"},
           {"paramType":"java.lang.String","sourceProperty":"channel"},
           {"paramType":"java.math.BigDecimal","sourceProperty":"amount"}]}

### reload after editing META_RULE_* / DEFN_RULE_* / META_RULE_FLOW_LOOKUP* rows directly in the DB
POST http://localhost:8080/admin/flows/reload
''')
open(OUT+'/test-requests.http','w').write("\n".join(o))
print('ps1/http ok')
