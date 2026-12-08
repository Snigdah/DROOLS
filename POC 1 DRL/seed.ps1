<#
  Rule Engine POC (rule-engine 4.2.0) - run the test scenarios, and/or seed the rule set through the Admin API.
  Windows PowerShell 5+. Same rule set as db/sentinel-oracle/05_seed_rules.sql (generated together).

  HOW TO RUN (from the POC folder, while the app is running on http://localhost:8080):
    powershell -ExecutionPolicy Bypass -File .\seed.ps1 -TestOnly     # Oracle: the rules came from the SQL scripts
    powershell -ExecutionPolicy Bypass -File .\seed.ps1 -Test         # empty DB (e.g. PostgreSQL dev): seed via API, then test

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
function PostJ($p,$o){ Invoke-RestMethod -Method Post -Uri "$Base$p" -ContentType "application/json" -Body ($o|ConvertTo-Json -Depth 30) }
function GetJ($p){ Invoke-RestMethod -Method Get -Uri "$Base$p" }

if(-not $TestOnly){
Write-Host "1/5 Flows + groups..." -ForegroundColor Cyan
PostJ "/admin/flows" @{ flowCode="TRANSFER_TRANSACTION"; requestClass="com.example.droolspoc.dto.TransactionRequest"; label="Transfer Transaction"; groups=@("SECURITY", "TRANSFER", "VELOCITY", "COMPLIANCE") } | Out-Null
PostJ "/admin/flows" @{ flowCode="LOAN_APPLICATION"; requestClass="com.example.droolspoc.dto.LoanRequest"; label="Loan Application"; groups=@("SECURITY", "LOAN") } | Out-Null
PostJ "/admin/flows" @{ flowCode="ACCOUNT_CLOSURE"; requestClass="com.example.droolspoc.dto.AccountCloseRequest"; label="Account Closure"; groups=@("SECURITY", "CLOSURE", "COMPLIANCE") } | Out-Null

Write-Host "2/5 Lookups (RULE_FLOW_LOOKUP + RULE_FLOW_LOOKUP_PARAM)..." -ForegroundColor Cyan
# params: list order = PARAM_POSITION; sourceProperty set = value mode, left out = DTO mode; @() = no-argument method
# transaction: request data: Transaction filled from the request (DTO mode), returned as-is
PostJ "/admin/flows/TRANSFER_TRANSACTION/lookups" @{ serviceClass='com.example.droolspoc.lookup.TransactionLookupService'; methodName='transaction'; targetName='transaction'; params=@(@{ paramType='com.example.droolspoc.model.Transaction' }) } | Out-Null
# userLimit: DTO with two copied keys (userId, transactionMode)
PostJ "/admin/flows/TRANSFER_TRANSACTION/lookups" @{ serviceClass='com.example.droolspoc.lookup.LimitLookupService'; methodName='userLimit'; targetName='userLimit'; params=@(@{ paramType='com.example.droolspoc.lookup.dto.GetUserLimit' }) } | Out-Null
PostJ "/admin/flows/TRANSFER_TRANSACTION/lookups" @{ serviceClass='com.example.droolspoc.lookup.ProductLookupService'; methodName='product'; targetName='product'; params=@(@{ paramType='com.example.droolspoc.lookup.dto.GetProduct' }) } | Out-Null
# user: same service + same DTO as the next row; METHOD_NAME tells them apart
PostJ "/admin/flows/TRANSFER_TRANSACTION/lookups" @{ serviceClass='com.example.droolspoc.lookup.UserLookupService'; methodName='user'; targetName='user'; params=@(@{ paramType='com.example.droolspoc.lookup.dto.GetUser' }) } | Out-Null
# userBlock: returns null when the user is not blocked
PostJ "/admin/flows/TRANSFER_TRANSACTION/lookups" @{ serviceClass='com.example.droolspoc.lookup.UserLookupService'; methodName='userBlock'; targetName='userBlock'; params=@(@{ paramType='com.example.droolspoc.lookup.dto.GetUser' }) } | Out-Null
# riskProfile: 4.2: four parameters, DTO + single values mixed; request.userId goes into the parameter named customerId
PostJ "/admin/flows/TRANSFER_TRANSACTION/lookups" @{ serviceClass='com.example.droolspoc.lookup.RiskLookupService'; methodName='riskProfile'; targetName='riskProfile'; params=@(@{ paramType='com.example.droolspoc.lookup.dto.GetProduct' }, @{ paramType='java.lang.String'; sourceProperty='userId' }, @{ paramType='java.lang.String'; sourceProperty='channel' }, @{ paramType='java.math.BigDecimal'; sourceProperty='amount' }) } | Out-Null
# fxRates: 4.2: no-argument method (no RULE_FLOW_LOOKUP_PARAM rows)
PostJ "/admin/flows/TRANSFER_TRANSACTION/lookups" @{ serviceClass='com.example.droolspoc.lookup.FxRateLookupService'; methodName='fxRates'; targetName='fxRates'; params=@() } | Out-Null
# loan: request data
PostJ "/admin/flows/LOAN_APPLICATION/lookups" @{ serviceClass='com.example.droolspoc.lookup.LoanLookupService'; methodName='loan'; targetName='loan'; params=@(@{ paramType='com.example.droolspoc.model.Loan' }) } | Out-Null
PostJ "/admin/flows/LOAN_APPLICATION/lookups" @{ serviceClass='com.example.droolspoc.lookup.CustomerLookupService'; methodName='customer'; targetName='customer'; params=@(@{ paramType='com.example.droolspoc.lookup.dto.GetCustomer' }) } | Out-Null
# user: the transfer flow's user lookup, registered again for this flow
PostJ "/admin/flows/LOAN_APPLICATION/lookups" @{ serviceClass='com.example.droolspoc.lookup.UserLookupService'; methodName='user'; targetName='user'; params=@(@{ paramType='com.example.droolspoc.lookup.dto.GetUser' }) } | Out-Null
# userBlock: no active loan rule reads it -> skipped (skip-unused)
PostJ "/admin/flows/LOAN_APPLICATION/lookups" @{ serviceClass='com.example.droolspoc.lookup.UserLookupService'; methodName='userBlock'; targetName='userBlock'; params=@(@{ paramType='com.example.droolspoc.lookup.dto.GetUser' }) } | Out-Null
# emi: 4.2: single values only, no DTO; tenureMonths may be null (Integer)
PostJ "/admin/flows/LOAN_APPLICATION/lookups" @{ serviceClass='com.example.droolspoc.lookup.EmiLookupService'; methodName='emi'; targetName='emi'; params=@(@{ paramType='java.math.BigDecimal'; sourceProperty='amount' }, @{ paramType='java.lang.Integer'; sourceProperty='tenureMonths' }) } | Out-Null
PostJ "/admin/flows/ACCOUNT_CLOSURE/lookups" @{ serviceClass='com.example.droolspoc.lookup.AccountLookupService'; methodName='account'; targetName='account'; params=@(@{ paramType='com.example.droolspoc.lookup.dto.GetAccount' }) } | Out-Null
# user: 4.2: overload user(String) - same method name as user(GetUser), told apart by PARAM_TYPE
PostJ "/admin/flows/ACCOUNT_CLOSURE/lookups" @{ serviceClass='com.example.droolspoc.lookup.UserLookupService'; methodName='user'; targetName='user'; params=@(@{ paramType='java.lang.String'; sourceProperty='userId' }) } | Out-Null

Write-Host "3/5 Provided values (RULE_FLOW_PROVIDED)..." -ForegroundColor Cyan
# settlement: provided row: ClosureRuleService passes it in execute(request, Map)
PostJ "/admin/flows/ACCOUNT_CLOSURE/provided" @{ targetName='settlement'; providedType='com.example.droolspoc.model.SettlementQuote' } | Out-Null

Write-Host "4/5 Fields..." -ForegroundColor Cyan
PostJ "/admin/fields" @{ fieldKey="user.kycVerified"; label="KYC Verified"; dataType="BOOLEAN"; drlPath="user.kycVerified"; allowedOps="=="; allowedValues='Yes (true), No (false)' } | Out-Null
PostJ "/admin/fields" @{ flowCode="TRANSFER_TRANSACTION"; fieldKey="transaction.amount"; label="Transaction Amount"; dataType="NUMBER"; drlPath="transaction.amount"; allowedOps="> < >= <= =="; allowedValues=$null } | Out-Null
PostJ "/admin/fields" @{ flowCode="TRANSFER_TRANSACTION"; fieldKey="transaction.currency"; label="Currency"; dataType="ENUM"; drlPath="transaction.currency"; allowedOps="== !="; allowedValues='BDT, USD, EUR, GBP' } | Out-Null
PostJ "/admin/fields" @{ flowCode="TRANSFER_TRANSACTION"; fieldKey="transaction.channel"; label="Channel"; dataType="ENUM"; drlPath="transaction.channel"; allowedOps="== !="; allowedValues='ATM, POS, ONLINE, BRANCH, AGENT' } | Out-Null
PostJ "/admin/fields" @{ flowCode="TRANSFER_TRANSACTION"; fieldKey="transaction.country"; label="Destination Country"; dataType="ENUM"; drlPath="transaction.country"; allowedOps="== !="; allowedValues='BD, US, UK, AE, SG, OTHER' } | Out-Null
PostJ "/admin/fields" @{ flowCode="TRANSFER_TRANSACTION"; fieldKey="transaction.dailyTxnCount"; label="Daily Txn Count"; dataType="NUMBER"; drlPath="transaction.dailyTxnCount"; allowedOps="> < >= <= =="; allowedValues=$null } | Out-Null
PostJ "/admin/fields" @{ flowCode="TRANSFER_TRANSACTION"; fieldKey="product.drRes"; label="Debit Restricted"; dataType="BOOLEAN"; drlPath="product.drRes"; allowedOps="=="; allowedValues='Yes (1), No (0)' } | Out-Null
PostJ "/admin/fields" @{ flowCode="TRANSFER_TRANSACTION"; fieldKey="userLimit.limit"; label="User Limit"; dataType="NUMBER"; drlPath="userLimit.limit"; allowedOps="> < >= <="; allowedValues=$null } | Out-Null
PostJ "/admin/fields" @{ flowCode="TRANSFER_TRANSACTION"; fieldKey="userBlock.blocked"; label="User Blocked"; dataType="BOOLEAN"; drlPath="userBlock.blocked"; allowedOps="=="; allowedValues='Yes (true), No (false)' } | Out-Null
PostJ "/admin/fields" @{ flowCode="TRANSFER_TRANSACTION"; fieldKey="riskProfile.score"; label="Risk Score"; dataType="NUMBER"; drlPath="riskProfile.score"; allowedOps="> < >= <= =="; allowedValues=$null } | Out-Null
PostJ "/admin/fields" @{ flowCode="TRANSFER_TRANSACTION"; fieldKey="fxRates.usdCapPerTxn"; label="USD Cap per Transaction"; dataType="NUMBER"; drlPath="fxRates.usdCapPerTxn"; allowedOps="> < >= <="; allowedValues=$null } | Out-Null
PostJ "/admin/fields" @{ flowCode="TRANSFER_TRANSACTION"; fieldKey="transaction.remarks"; label="Remarks"; dataType="STRING"; drlPath="transaction.remarks"; allowedOps="== != LIKE NOT_LIKE"; allowedValues=$null } | Out-Null
PostJ "/admin/fields" @{ flowCode="LOAN_APPLICATION"; fieldKey="loan.amount"; label="Loan Amount"; dataType="NUMBER"; drlPath="loan.amount"; allowedOps="> < >= <="; allowedValues=$null } | Out-Null
PostJ "/admin/fields" @{ flowCode="LOAN_APPLICATION"; fieldKey="customer.creditScore"; label="Credit Score"; dataType="NUMBER"; drlPath="customer.creditScore"; allowedOps="> < >= <="; allowedValues=$null } | Out-Null
PostJ "/admin/fields" @{ flowCode="LOAN_APPLICATION"; fieldKey="emi.monthlyInstallment"; label="Monthly Installment (EMI)"; dataType="NUMBER"; drlPath="emi.monthlyInstallment"; allowedOps="> < >= <="; allowedValues=$null } | Out-Null
PostJ "/admin/fields" @{ flowCode="ACCOUNT_CLOSURE"; fieldKey="account.balance"; label="Account Balance"; dataType="NUMBER"; drlPath="account.balance"; allowedOps="> < >= <= == !="; allowedValues=$null } | Out-Null
PostJ "/admin/fields" @{ flowCode="ACCOUNT_CLOSURE"; fieldKey="account.status"; label="Account Status"; dataType="ENUM"; drlPath="account.status"; allowedOps="== !="; allowedValues='ACTIVE, DORMANT, FROZEN, CLOSED' } | Out-Null
PostJ "/admin/fields" @{ flowCode="ACCOUNT_CLOSURE"; fieldKey="settlement.pendingCharges"; label="Pending Settlement Charges"; dataType="NUMBER"; drlPath="settlement.pendingCharges"; allowedOps="> < >= <= =="; allowedValues=$null } | Out-Null

Write-Host "5/5 Rules..." -ForegroundColor Cyan
function GroupId($flow,$code){ ((GetJ "/admin/flows/$flow/groups") | Where-Object { $_.groupCode -eq $code -and -not $_.shared }).id }
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "SECURITY")/rules" @{ ruleName='Block blocked user'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block blocked user","flow":"TRANSFER_TRANSACTION","agendaGroup":"SECURITY","salience":100,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"userBlock.blocked","operator":"==","value":true}]},"then":{"decision":"block","message":"Blocked: user is blocked"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "SECURITY")/rules" @{ ruleName='Block if KYC not verified'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block if KYC not verified","flow":"TRANSFER_TRANSACTION","agendaGroup":"SECURITY","salience":90,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"user.kycVerified","operator":"==","value":false}]},"then":{"decision":"block","message":"Blocked: KYC not verified"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "TRANSFER")/rules" @{ ruleName='Block over-limit debit-restricted BDT transaction'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block over-limit debit-restricted BDT transaction","flow":"TRANSFER_TRANSACTION","agendaGroup":"TRANSFER","salience":10,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.currency","operator":"==","value":"BDT"},{"type":"CONDITION","field":"product.drRes","operator":"==","value":1},{"type":"CONDITION","field":"transaction.amount","operator":">","valueField":"userLimit.limit"}]},"then":{"decision":"block","message":"Blocked: amount exceeds limit on a debit-restricted BDT account"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "TRANSFER")/rules" @{ ruleName='High-value or cross-border transfer'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"High-value or cross-border transfer","flow":"TRANSFER_TRANSACTION","agendaGroup":"TRANSFER","salience":20,"conditionTree":{"type":"GROUP","operator":"OR","children":[{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.channel","operator":"==","value":"AGENT"},{"type":"CONDITION","field":"transaction.amount","operator":">","value":50000}]},{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.country","operator":"==","value":"OTHER"},{"type":"CONDITION","field":"transaction.currency","operator":"!=","value":"BDT"}]}]},"then":{"decision":"block","message":"Blocked: high-value agent transfer, or cross-border non-BDT transfer"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "VELOCITY")/rules" @{ ruleName='Block rapid high-value agent transfers'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block rapid high-value agent transfers","flow":"TRANSFER_TRANSACTION","agendaGroup":"VELOCITY","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.channel","operator":"==","value":"AGENT"},{"type":"CONDITION","field":"transaction.amount","operator":">","value":50000},{"type":"CONDITION","field":"transaction.dailyTxnCount","operator":">=","value":5}]},"then":{"decision":"block","message":"Blocked: too many high-value agent transfers today"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "VELOCITY")/rules" @{ ruleName='Layered channel & geo screen'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Layered channel & geo screen","flow":"TRANSFER_TRANSACTION","agendaGroup":"VELOCITY","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.amount","operator":">","value":10000},{"type":"GROUP","operator":"OR","children":[{"type":"CONDITION","field":"transaction.channel","operator":"==","value":"ONLINE"},{"type":"CONDITION","field":"transaction.channel","operator":"==","value":"AGENT"}]}]},{"type":"GROUP","operator":"AND","children":[{"type":"GROUP","operator":"OR","children":[{"type":"CONDITION","field":"transaction.country","operator":"==","value":"US"},{"type":"CONDITION","field":"transaction.country","operator":"==","value":"OTHER"}]},{"type":"CONDITION","field":"transaction.currency","operator":"!=","value":"BDT"}]}]},"then":{"decision":"block","message":"Blocked: layered channel & geo screening"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "VELOCITY")/rules" @{ ruleName='Block high-risk transfer'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block high-risk transfer","flow":"TRANSFER_TRANSACTION","agendaGroup":"VELOCITY","salience":30,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"riskProfile.score","operator":">=","value":90}]},"then":{"decision":"block","message":"Blocked: transfer risk score is HIGH"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "COMPLIANCE")/rules" @{ ruleName='Block high-value cross-border non-BDT transfer'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block high-value cross-border non-BDT transfer","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.currency","operator":"!=","value":"BDT"},{"type":"CONDITION","field":"transaction.amount","operator":">=","value":100000},{"type":"CONDITION","field":"transaction.country","operator":"==","value":"OTHER"}]},"then":{"decision":"block","message":"Blocked: cross-border high-value transfer needs manual review"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "COMPLIANCE")/rules" @{ ruleName='Deep-nested compliance check'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Deep-nested compliance check","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"GROUP","operator":"OR","children":[{"type":"GROUP","operator":"AND","children":[{"type":"GROUP","operator":"OR","children":[{"type":"CONDITION","field":"transaction.amount","operator":">","value":5000},{"type":"CONDITION","field":"transaction.currency","operator":"==","value":"USD"}]},{"type":"CONDITION","field":"product.drRes","operator":"==","value":1}]},{"type":"CONDITION","field":"transaction.dailyTxnCount","operator":">=","value":10}]},{"type":"GROUP","operator":"OR","children":[{"type":"CONDITION","field":"userLimit.limit","operator":">=","value":100000},{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.amount","operator":">","valueField":"userLimit.limit"},{"type":"CONDITION","field":"transaction.dailyTxnCount","operator":">=","value":5}]}]}]},"then":{"decision":"block","message":"Blocked: deep-nested compliance condition met"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "COMPLIANCE")/rules" @{ ruleName='Block USD above per-transaction cap'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block USD above per-transaction cap","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":30,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.currency","operator":"==","value":"USD"},{"type":"CONDITION","field":"transaction.amount","operator":">","valueField":"fxRates.usdCapPerTxn"}]},"then":{"decision":"block","message":"Blocked: USD amount above the per-transaction cap"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "COMPLIANCE")/rules" @{ ruleName='Block gift transfer'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block gift transfer","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":15,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.remarks","operator":"LIKE","value":"gift"}]},"then":{"decision":"block","message":"Blocked: gift transfers need a compliance review"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "TRANSFER_TRANSACTION" "COMPLIANCE")/rules" @{ ruleName='Agent transfer needs an invoice number'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Agent transfer needs an invoice number","flow":"TRANSFER_TRANSACTION","agendaGroup":"COMPLIANCE","salience":10,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"transaction.channel","operator":"==","value":"AGENT"},{"type":"CONDITION","field":"transaction.remarks","operator":"NOT_LIKE","value":"INV-"}]},"then":{"decision":"block","message":"Blocked: agent transfer remarks must contain an invoice number (INV-...)"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "LOAN_APPLICATION" "SECURITY")/rules" @{ ruleName='Block if KYC not verified'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block if KYC not verified","flow":"LOAN_APPLICATION","agendaGroup":"SECURITY","salience":90,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"user.kycVerified","operator":"==","value":false}]},"then":{"decision":"block","message":"Blocked: KYC not verified"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "LOAN_APPLICATION" "LOAN")/rules" @{ ruleName='Block loan below credit-score threshold'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block loan below credit-score threshold","flow":"LOAN_APPLICATION","agendaGroup":"LOAN","salience":10,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"customer.creditScore","operator":"<","value":600}]},"then":{"decision":"block","message":"Blocked: credit score below 600"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "LOAN_APPLICATION" "LOAN")/rules" @{ ruleName='Block loan above 5,000,000'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block loan above 5,000,000","flow":"LOAN_APPLICATION","agendaGroup":"LOAN","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"loan.amount","operator":">","value":5000000}]},"then":{"decision":"block","message":"Blocked: loan amount above 5,000,000 needs a branch review"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "LOAN_APPLICATION" "LOAN")/rules" @{ ruleName='Block EMI above 200,000'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block EMI above 200,000","flow":"LOAN_APPLICATION","agendaGroup":"LOAN","salience":30,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"emi.monthlyInstallment","operator":">","value":200000}]},"then":{"decision":"block","message":"Blocked: monthly installment above 200,000"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "ACCOUNT_CLOSURE" "SECURITY")/rules" @{ ruleName='Block if KYC not verified'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block if KYC not verified","flow":"ACCOUNT_CLOSURE","agendaGroup":"SECURITY","salience":90,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"user.kycVerified","operator":"==","value":false}]},"then":{"decision":"block","message":"Blocked: KYC not verified"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "ACCOUNT_CLOSURE" "CLOSURE")/rules" @{ ruleName='Block closure with outstanding balance'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block closure with outstanding balance","flow":"ACCOUNT_CLOSURE","agendaGroup":"CLOSURE","salience":10,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"account.balance","operator":">","value":0}]},"then":{"decision":"block","message":"Blocked: account has an outstanding balance"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "ACCOUNT_CLOSURE" "CLOSURE")/rules" @{ ruleName='Block closure with unpaid settlement charges'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Block closure with unpaid settlement charges","flow":"ACCOUNT_CLOSURE","agendaGroup":"CLOSURE","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"settlement.pendingCharges","operator":">","value":0}]},"then":{"decision":"block","message":"Blocked: early-closure charges must be paid first"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "ACCOUNT_CLOSURE" "COMPLIANCE")/rules" @{ ruleName='Closure compliance - dormant review'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Closure compliance - dormant review","flow":"ACCOUNT_CLOSURE","agendaGroup":"COMPLIANCE","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"account.status","operator":"==","value":"DORMANT"}]},"then":{"decision":"block","message":"Blocked: dormant account closure needs compliance review"}}' } | Out-Null
PostJ "/admin/groups/$(GroupId "ACCOUNT_CLOSURE" "COMPLIANCE")/rules" @{ ruleName='Closure compliance - frozen block'; sourceType="BUILDER"; createdBy="seed"; sourceJson='{"ruleName":"Closure compliance - frozen block","flow":"ACCOUNT_CLOSURE","agendaGroup":"COMPLIANCE","salience":20,"conditionTree":{"type":"GROUP","operator":"AND","children":[{"type":"CONDITION","field":"account.status","operator":"==","value":"FROZEN"}]},"then":{"decision":"block","message":"Blocked: a frozen account cannot be closed"}}' } | Out-Null
Write-Host "Seed complete." -ForegroundColor Green
}

if($Test -or $TestOnly){
  Write-Host "`nContext sources registered per flow (GET /admin/flows/{flow}/lookups and /provided)" -ForegroundColor Cyan
  foreach($f in @("TRANSFER_TRANSACTION","LOAN_APPLICATION","ACCOUNT_CLOSURE")){
    Write-Host "  $f" -ForegroundColor Yellow
    foreach($l in (GetJ "/admin/flows/$f/lookups")){
      $args2 = @($l.params | ForEach-Object { $t = ($_.paramType -split '\.')[-1]; if($_.sourceProperty){ "$t<-$($_.sourceProperty)" } else { "$t(DTO)" } }) -join ", "
      $svc = ($l.serviceClass -split '\.')[-1]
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
  }
  V 'T1' 'blocked user' '/api/transactions/validate' '{"userId":"USER-002","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"200001","currency":"BDT","amount":100}' 'Blocked: user is blocked' 'userBlock lookup (null for everyone else)'
  V 'T2' 'KYC not verified' '/api/transactions/validate' '{"userId":"USER-003","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"200001","currency":"BDT","amount":100}' 'Blocked: KYC not verified' 'user lookup, shared field'
  V 'T3' 'over limit, debit-restricted' '/api/transactions/validate' '{"userId":"USER-001","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"100001","currency":"BDT","amount":15000}' 'Blocked: amount exceeds limit on a debit-restricted BDT account' 'field-to-field: amount > userLimit.limit'
  V 'T4' 'within limit' '/api/transactions/validate' '{"userId":"USER-001","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"100001","currency":"BDT","amount":5000}' 'VALID' 'no rule matches'
  V 'T5' 'cross-border high value' '/api/transactions/validate' '{"userId":"USER-001","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"200001","currency":"USD","amount":150000,"country":"OTHER"}' 'Blocked: cross-border high-value transfer needs manual review' 'several groups block; COMPLIANCE writes last'
  V 'T6' 'rapid agent transfers' '/api/transactions/validate' '{"userId":"USER-001","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"200001","currency":"BDT","amount":60000,"channel":"AGENT","country":"BD","dailyTxnCount":6}' 'Blocked: too many high-value agent transfers today' 'VELOCITY overrides TRANSFER'
  V 'T7' 'unknown user -> fail fast' '/api/transactions/validate' '{"userId":"USER-999","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"200001","currency":"BDT","amount":100}' 'HTTP 422' 'first failing lookup stops the request; rules never run'
  V 'T8' 'USD above per-txn cap' '/api/transactions/validate' '{"userId":"USER-001","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"200001","currency":"USD","amount":2000,"channel":"ONLINE","country":"BD"}' 'Blocked: USD amount above the per-transaction cap' '4.2 no-arg lookup fxRates()'
  V 'T9' 'high risk score' '/api/transactions/validate' '{"userId":"USER-001","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"100001","currency":"BDT","amount":120000,"channel":"AGENT","country":"BD","dailyTxnCount":1}' 'Blocked: transfer risk score is HIGH' '4.2 riskProfile(GetProduct, userId->customerId, channel, amount)'
  V 'T10' 'remarks contain ''gift'' (LIKE)' '/api/transactions/validate' '{"userId":"USER-001","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"200001","currency":"BDT","amount":500,"remarks":"Eid gift for Abba"}' 'Blocked: gift transfers need a compliance review' '4.5.5 LIKE: remarks contain "gift"'
  V 'T11' '''GIFT'' - LIKE is case-sensitive' '/api/transactions/validate' '{"userId":"USER-001","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"200001","currency":"BDT","amount":500,"remarks":"EID GIFT"}' 'VALID' '4.5.5 LIKE "gift" does not match "GIFT"'
  V 'T12' 'agent, no invoice (NOT_LIKE)' '/api/transactions/validate' '{"userId":"USER-001","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"200001","currency":"BDT","amount":5000,"channel":"AGENT","country":"BD","remarks":"cash payment"}' 'Blocked: agent transfer remarks must contain an invoice number (INV-...)' '4.5.5 NOT_LIKE: remarks do not contain "INV-"'
  V 'T13' 'agent with invoice' '/api/transactions/validate' '{"userId":"USER-001","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"200001","currency":"BDT","amount":5000,"channel":"AGENT","country":"BD","remarks":"INV-2026-0042 shop"}' 'VALID' '4.5.5 NOT_LIKE false: "INV-" is there; T6/T9 send no remarks -> null -> NOT_LIKE false too'
  V 'L1' 'credit score below 600' '/api/loans/validate' '{"userId":"USER-004","amount":50000,"tenureMonths":12,"purpose":"Personal"}' 'Blocked: credit score below 600' 'customer lookup'
  V 'L2' 'good score' '/api/loans/validate' '{"userId":"USER-001","amount":50000,"tenureMonths":12,"purpose":"Personal"}' 'VALID' 'no rule matches'
  V 'L3' 'loan above 5,000,000' '/api/loans/validate' '{"userId":"USER-001","amount":6000000,"tenureMonths":60,"purpose":"Home"}' 'Blocked: loan amount above 5,000,000 needs a branch review' 'loan = request data'
  V 'L4' 'no customer row -> fail fast' '/api/loans/validate' '{"userId":"USER-003","amount":50000,"tenureMonths":12,"purpose":"Personal"}' 'HTTP 422' 'customer lookup throws'
  V 'L5' 'EMI above 200,000' '/api/loans/validate' '{"userId":"USER-001","amount":3000000,"tenureMonths":12,"purpose":"Business"}' 'Blocked: monthly installment above 200,000' '4.2 emi(amount, tenureMonths): values only'
  V 'L6' 'no tenure -> null Integer' '/api/loans/validate' '{"userId":"USER-001","amount":100000,"purpose":"Personal"}' 'VALID' '4.2 tenureMonths null is passed as null; emi() uses 12'
  V 'C1' 'outstanding balance' '/api/account-closures/validate' '{"userId":"USER-001","accountNo":"ACC-901","reason":"Customer request"}' 'Blocked: account has an outstanding balance' 'account lookup'
  V 'C2' 'zero balance' '/api/account-closures/validate' '{"userId":"USER-001","accountNo":"ACC-900","reason":"Customer request"}' 'VALID' 'no rule matches'
  V 'C3' 'early closure (provided value)' '/api/account-closures/validate' '{"userId":"USER-001","accountNo":"ACC-900","reason":"Customer request","earlyClosure":true}' 'Blocked: early-closure charges must be paid first' 'settlement passed in execute(request, Map)'
  V 'C4' 'dormant account' '/api/account-closures/validate' '{"userId":"USER-001","accountNo":"ACC-902","reason":"Customer request"}' 'Blocked: dormant account closure needs compliance review' 'closure COMPLIANCE only (#flow guard)'
  V 'C5' 'frozen account' '/api/account-closures/validate' '{"userId":"USER-001","accountNo":"ACC-903","reason":"Customer request"}' 'Blocked: a frozen account cannot be closed' 'closure COMPLIANCE'
  V 'C6' 'KYC not verified' '/api/account-closures/validate' '{"userId":"USER-003","accountNo":"ACC-900","reason":"Customer request"}' 'Blocked: KYC not verified' '4.2 overload user(String), value mode'
  V 'C7' 'unknown user -> fail fast' '/api/account-closures/validate' '{"userId":"USER-999","accountNo":"ACC-900","reason":"Customer request"}' 'HTTP 422' 'user(String) throws'
  $color = if($script:fail -eq 0){"Green"}else{"Red"}
  Write-Host ("`n{0} passed, {1} failed (of {2})" -f $script:pass,$script:fail,($script:pass+$script:fail)) -ForegroundColor $color
}
