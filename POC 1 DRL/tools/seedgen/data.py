import json
PKG='com.example.droolspoc'
L=PKG+'.lookup'
D=L+'.dto'
FLOWS=[
 ('TRANSFER_TRANSACTION', PKG+'.dto.TransactionRequest', 'Transfer Transaction', ['SECURITY','TRANSFER','VELOCITY','COMPLIANCE']),
 ('LOAN_APPLICATION',     PKG+'.dto.LoanRequest',        'Loan Application',     ['SECURITY','LOAN']),
 ('ACCOUNT_CLOSURE',      PKG+'.dto.AccountCloseRequest','Account Closure',      ['SECURITY','CLOSURE','COMPLIANCE']),
]
def P(t,src=None): return (t,src)
# (flow, service, method, params [(PARAM_TYPE, SOURCE_PROPERTY)], providedType, targetName, comment, new_in_420)
LOOKUPS=[
 ('TRANSFER_TRANSACTION', L+'.TransactionLookupService','transaction', [P(PKG+'.model.Transaction')], None,'transaction','request data: Transaction filled from the request (DTO mode), returned as-is',False),
 ('TRANSFER_TRANSACTION', L+'.LimitLookupService','userLimit', [P(D+'.GetUserLimit')], None,'userLimit','DTO with two copied keys (userId, transactionMode)',False),
 ('TRANSFER_TRANSACTION', L+'.ProductLookupService','product', [P(D+'.GetProduct')], None,'product',None,False),
 ('TRANSFER_TRANSACTION', L+'.UserLookupService','user', [P(D+'.GetUser')], None,'user','same service + same DTO as the next row; METHOD_NAME tells them apart',False),
 ('TRANSFER_TRANSACTION', L+'.UserLookupService','userBlock', [P(D+'.GetUser')], None,'userBlock','returns null when the user is not blocked',False),
 ('TRANSFER_TRANSACTION', L+'.RiskLookupService','riskProfile', [P(D+'.GetProduct'),P('java.lang.String','userId'),P('java.lang.String','channel'),P('java.math.BigDecimal','amount')], None,'riskProfile','4.2: four parameters, DTO + single values mixed; request.userId goes into the parameter named customerId',True),
 ('TRANSFER_TRANSACTION', L+'.FxRateLookupService','fxRates', [], None,'fxRates','4.2: no-argument method (no RULE_FLOW_LOOKUP_PARAM rows)',True),
 ('LOAN_APPLICATION', L+'.LoanLookupService','loan', [P(PKG+'.model.Loan')], None,'loan','request data',False),
 ('LOAN_APPLICATION', L+'.CustomerLookupService','customer', [P(D+'.GetCustomer')], None,'customer',None,False),
 ('LOAN_APPLICATION', L+'.UserLookupService','user', [P(D+'.GetUser')], None,'user','the transfer flow\'s user lookup, registered again for this flow',False),
 ('LOAN_APPLICATION', L+'.UserLookupService','userBlock', [P(D+'.GetUser')], None,'userBlock','no active loan rule reads it -> skipped (skip-unused)',False),
 ('LOAN_APPLICATION', L+'.EmiLookupService','emi', [P('java.math.BigDecimal','amount'),P('java.lang.Integer','tenureMonths')], None,'emi','4.2: single values only, no DTO; tenureMonths may be null (Integer)',True),
 ('ACCOUNT_CLOSURE', L+'.AccountLookupService','account', [P(D+'.GetAccount')], None,'account',None,False),
 ('ACCOUNT_CLOSURE', L+'.UserLookupService','user', [P('java.lang.String','userId')], None,'user','4.2: overload user(String) - same method name as user(GetUser), told apart by PARAM_TYPE',False),
 ('ACCOUNT_CLOSURE', None,None,None, PKG+'.model.SettlementQuote','settlement','provided row: ClosureRuleService passes it in execute(request, Map)',False),
]
# (flow or None, key, label, type, drlPath, ops, values, new)   new: True = added in 4.2.0, '4.5.5' = LIKE example
FIELDS=[
 (None,'user.kycVerified','KYC Verified','BOOLEAN','user.kycVerified','==','Yes (true), No (false)',False),
 ('TRANSFER_TRANSACTION','transaction.amount','Transaction Amount','NUMBER','transaction.amount','> < >= <= ==',None,False),
 ('TRANSFER_TRANSACTION','transaction.currency','Currency','ENUM','transaction.currency','== !=','BDT, USD, EUR, GBP',False),
 ('TRANSFER_TRANSACTION','transaction.channel','Channel','ENUM','transaction.channel','== !=','ATM, POS, ONLINE, BRANCH, AGENT',False),
 ('TRANSFER_TRANSACTION','transaction.country','Destination Country','ENUM','transaction.country','== !=','BD, US, UK, AE, SG, OTHER',False),
 ('TRANSFER_TRANSACTION','transaction.dailyTxnCount','Daily Txn Count','NUMBER','transaction.dailyTxnCount','> < >= <= ==',None,False),
 ('TRANSFER_TRANSACTION','product.drRes','Debit Restricted','BOOLEAN','product.drRes','==','Yes (1), No (0)',False),
 ('TRANSFER_TRANSACTION','userLimit.limit','User Limit','NUMBER','userLimit.limit','> < >= <=',None,False),
 ('TRANSFER_TRANSACTION','userBlock.blocked','User Blocked','BOOLEAN','userBlock.blocked','==','Yes (true), No (false)',False),
 ('TRANSFER_TRANSACTION','riskProfile.score','Risk Score','NUMBER','riskProfile.score','> < >= <= ==',None,True),
 ('TRANSFER_TRANSACTION','fxRates.usdCapPerTxn','USD Cap per Transaction','NUMBER','fxRates.usdCapPerTxn','> < >= <=',None,True),
 ('TRANSFER_TRANSACTION','transaction.remarks','Remarks','STRING','transaction.remarks','== != LIKE NOT_LIKE',None,'4.5.5'),
 ('LOAN_APPLICATION','loan.amount','Loan Amount','NUMBER','loan.amount','> < >= <=',None,False),
 ('LOAN_APPLICATION','customer.creditScore','Credit Score','NUMBER','customer.creditScore','> < >= <=',None,False),
 ('LOAN_APPLICATION','emi.monthlyInstallment','Monthly Installment (EMI)','NUMBER','emi.monthlyInstallment','> < >= <=',None,True),
 ('ACCOUNT_CLOSURE','account.balance','Account Balance','NUMBER','account.balance','> < >= <= == !=',None,False),
 ('ACCOUNT_CLOSURE','account.status','Account Status','ENUM','account.status','== !=','ACTIVE, DORMANT, FROZEN, CLOSED',False),
 ('ACCOUNT_CLOSURE','settlement.pendingCharges','Pending Settlement Charges','NUMBER','settlement.pendingCharges','> < >= <= ==',None,False),
]
def C(f,op,v=None,vf=None):
    d={"type":"CONDITION","field":f,"operator":op}
    if vf: d["valueField"]=vf
    else: d["value"]=v
    return d
def G(op,*ch): return {"type":"GROUP","operator":op,"children":list(ch)}
def rule(name,flow,group,sal,tree,msg,new=False):
    return (flow,group,name,{"ruleName":name,"flow":flow,"agendaGroup":group,"salience":sal,"conditionTree":tree,"then":{"decision":"block","message":msg}},new)
T='TRANSFER_TRANSACTION'; LO='LOAN_APPLICATION'; CL='ACCOUNT_CLOSURE'
RULES=[
 rule("Block blocked user",T,"SECURITY",100,G("AND",C("userBlock.blocked","==",True)),"Blocked: user is blocked"),
 rule("Block if KYC not verified",T,"SECURITY",90,G("AND",C("user.kycVerified","==",False)),"Blocked: KYC not verified"),
 rule("Block over-limit debit-restricted BDT transaction",T,"TRANSFER",10,G("AND",C("transaction.currency","==","BDT"),C("product.drRes","==",1),C("transaction.amount",">",vf="userLimit.limit")),"Blocked: amount exceeds limit on a debit-restricted BDT account"),
 rule("High-value or cross-border transfer",T,"TRANSFER",20,G("OR",G("AND",C("transaction.channel","==","AGENT"),C("transaction.amount",">",50000)),G("AND",C("transaction.country","==","OTHER"),C("transaction.currency","!=","BDT"))),"Blocked: high-value agent transfer, or cross-border non-BDT transfer"),
 rule("Block rapid high-value agent transfers",T,"VELOCITY",20,G("AND",C("transaction.channel","==","AGENT"),C("transaction.amount",">",50000),C("transaction.dailyTxnCount",">=",5)),"Blocked: too many high-value agent transfers today"),
 rule("Layered channel & geo screen",T,"VELOCITY",20,G("AND",G("AND",C("transaction.amount",">",10000),G("OR",C("transaction.channel","==","ONLINE"),C("transaction.channel","==","AGENT"))),G("AND",G("OR",C("transaction.country","==","US"),C("transaction.country","==","OTHER")),C("transaction.currency","!=","BDT"))),"Blocked: layered channel & geo screening"),
 rule("Block high-risk transfer",T,"VELOCITY",30,G("AND",C("riskProfile.score",">=",90)),"Blocked: transfer risk score is HIGH",True),
 rule("Block high-value cross-border non-BDT transfer",T,"COMPLIANCE",20,G("AND",C("transaction.currency","!=","BDT"),C("transaction.amount",">=",100000),C("transaction.country","==","OTHER")),"Blocked: cross-border high-value transfer needs manual review"),
 rule("Deep-nested compliance check",T,"COMPLIANCE",20,G("AND",G("OR",G("AND",G("OR",C("transaction.amount",">",5000),C("transaction.currency","==","USD")),C("product.drRes","==",1)),C("transaction.dailyTxnCount",">=",10)),G("OR",C("userLimit.limit",">=",100000),G("AND",C("transaction.amount",">",vf="userLimit.limit"),C("transaction.dailyTxnCount",">=",5)))),"Blocked: deep-nested compliance condition met"),
 rule("Block USD above per-transaction cap",T,"COMPLIANCE",30,G("AND",C("transaction.currency","==","USD"),C("transaction.amount",">",vf="fxRates.usdCapPerTxn")),"Blocked: USD amount above the per-transaction cap",True),
 # 4.5.5: LIKE = remarks contain the text, NOT_LIKE = they do not (case-sensitive, no wildcards, null remarks -> both false)
 rule("Block gift transfer",T,"COMPLIANCE",15,G("AND",C("transaction.remarks","LIKE","gift")),"Blocked: gift transfers need a compliance review",'4.5.5'),
 rule("Agent transfer needs an invoice number",T,"COMPLIANCE",10,G("AND",C("transaction.channel","==","AGENT"),C("transaction.remarks","NOT_LIKE","INV-")),"Blocked: agent transfer remarks must contain an invoice number (INV-...)",'4.5.5'),
 rule("Block if KYC not verified",LO,"SECURITY",90,G("AND",C("user.kycVerified","==",False)),"Blocked: KYC not verified"),
 rule("Block loan below credit-score threshold",LO,"LOAN",10,G("AND",C("customer.creditScore","<",600)),"Blocked: credit score below 600"),
 rule("Block loan above 5,000,000",LO,"LOAN",20,G("AND",C("loan.amount",">",5000000)),"Blocked: loan amount above 5,000,000 needs a branch review"),
 rule("Block EMI above 200,000",LO,"LOAN",30,G("AND",C("emi.monthlyInstallment",">",200000)),"Blocked: monthly installment above 200,000",True),
 rule("Block if KYC not verified",CL,"SECURITY",90,G("AND",C("user.kycVerified","==",False)),"Blocked: KYC not verified"),
 rule("Block closure with outstanding balance",CL,"CLOSURE",10,G("AND",C("account.balance",">",0)),"Blocked: account has an outstanding balance"),
 rule("Block closure with unpaid settlement charges",CL,"CLOSURE",20,G("AND",C("settlement.pendingCharges",">",0)),"Blocked: early-closure charges must be paid first"),
 rule("Closure compliance - dormant review",CL,"COMPLIANCE",20,G("AND",C("account.status","==","DORMANT")),"Blocked: dormant account closure needs compliance review"),
 rule("Closure compliance - frozen block",CL,"COMPLIANCE",20,G("AND",C("account.status","==","FROZEN")),"Blocked: a frozen account cannot be closed"),
]
def js(spec): return json.dumps(spec,separators=(',',':'))
TX='{"userId":"%s","transactionMode":"ONLINE","debitCredit":"D","sourceAccount":"%s","currency":"%s","amount":%s%s}'
def tx(u,acc,cur,amt,extra=''): return TX%(u,acc,cur,amt,extra)
# (id, label, path, body, match, note)   match = VALID | HTTP 422 | the exact block message
TP='/api/transactions/validate'; LP='/api/loans/validate'; CP='/api/account-closures/validate'
SCEN=[
 ("T1","blocked user",TP,tx("USER-002","200001","BDT",100),"Blocked: user is blocked","userBlock lookup (null for everyone else)"),
 ("T2","KYC not verified",TP,tx("USER-003","200001","BDT",100),"Blocked: KYC not verified","user lookup, shared field"),
 ("T3","over limit, debit-restricted",TP,tx("USER-001","100001","BDT",15000),"Blocked: amount exceeds limit on a debit-restricted BDT account","field-to-field: amount > userLimit.limit"),
 ("T4","within limit",TP,tx("USER-001","100001","BDT",5000),"VALID","no rule matches"),
 ("T5","cross-border high value",TP,tx("USER-001","200001","USD",150000,',"country":"OTHER"'),"Blocked: cross-border high-value transfer needs manual review","several groups block; COMPLIANCE writes last"),
 ("T6","rapid agent transfers",TP,tx("USER-001","200001","BDT",60000,',"channel":"AGENT","country":"BD","dailyTxnCount":6'),"Blocked: too many high-value agent transfers today","VELOCITY overrides TRANSFER"),
 ("T7","unknown user -> fail fast",TP,tx("USER-999","200001","BDT",100),"HTTP 422","first failing lookup stops the request; rules never run"),
 ("T8","USD above per-txn cap",TP,tx("USER-001","200001","USD",2000,',"channel":"ONLINE","country":"BD"'),"Blocked: USD amount above the per-transaction cap","4.2 no-arg lookup fxRates()"),
 ("T9","high risk score",TP,tx("USER-001","100001","BDT",120000,',"channel":"AGENT","country":"BD","dailyTxnCount":1'),"Blocked: transfer risk score is HIGH","4.2 riskProfile(GetProduct, userId->customerId, channel, amount)"),
 ("T10","remarks contain 'gift' (LIKE)",TP,tx("USER-001","200001","BDT",500,',"remarks":"Eid gift for Abba"'),"Blocked: gift transfers need a compliance review","4.5.5 LIKE: remarks contain \"gift\""),
 ("T11","'GIFT' - LIKE is case-sensitive",TP,tx("USER-001","200001","BDT",500,',"remarks":"EID GIFT"'),"VALID","4.5.5 LIKE \"gift\" does not match \"GIFT\""),
 ("T12","agent, no invoice (NOT_LIKE)",TP,tx("USER-001","200001","BDT",5000,',"channel":"AGENT","country":"BD","remarks":"cash payment"'),"Blocked: agent transfer remarks must contain an invoice number (INV-...)","4.5.5 NOT_LIKE: remarks do not contain \"INV-\""),
 ("T13","agent with invoice",TP,tx("USER-001","200001","BDT",5000,',"channel":"AGENT","country":"BD","remarks":"INV-2026-0042 shop"'),"VALID","4.5.5 NOT_LIKE false: \"INV-\" is there; T6/T9 send no remarks -> null -> NOT_LIKE false too"),
 ("L1","credit score below 600",LP,'{"userId":"USER-004","amount":50000,"tenureMonths":12,"purpose":"Personal"}',"Blocked: credit score below 600","customer lookup"),
 ("L2","good score",LP,'{"userId":"USER-001","amount":50000,"tenureMonths":12,"purpose":"Personal"}',"VALID","no rule matches"),
 ("L3","loan above 5,000,000",LP,'{"userId":"USER-001","amount":6000000,"tenureMonths":60,"purpose":"Home"}',"Blocked: loan amount above 5,000,000 needs a branch review","loan = request data"),
 ("L4","no customer row -> fail fast",LP,'{"userId":"USER-003","amount":50000,"tenureMonths":12,"purpose":"Personal"}',"HTTP 422","customer lookup throws"),
 ("L5","EMI above 200,000",LP,'{"userId":"USER-001","amount":3000000,"tenureMonths":12,"purpose":"Business"}',"Blocked: monthly installment above 200,000","4.2 emi(amount, tenureMonths): values only"),
 ("L6","no tenure -> null Integer",LP,'{"userId":"USER-001","amount":100000,"purpose":"Personal"}',"VALID","4.2 tenureMonths null is passed as null; emi() uses 12"),
 ("C1","outstanding balance",CP,'{"userId":"USER-001","accountNo":"ACC-901","reason":"Customer request"}',"Blocked: account has an outstanding balance","account lookup"),
 ("C2","zero balance",CP,'{"userId":"USER-001","accountNo":"ACC-900","reason":"Customer request"}',"VALID","no rule matches"),
 ("C3","early closure (provided value)",CP,'{"userId":"USER-001","accountNo":"ACC-900","reason":"Customer request","earlyClosure":true}',"Blocked: early-closure charges must be paid first","settlement passed in execute(request, Map)"),
 ("C4","dormant account",CP,'{"userId":"USER-001","accountNo":"ACC-902","reason":"Customer request"}',"Blocked: dormant account closure needs compliance review","closure COMPLIANCE only (#flow guard)"),
 ("C5","frozen account",CP,'{"userId":"USER-001","accountNo":"ACC-903","reason":"Customer request"}',"Blocked: a frozen account cannot be closed","closure COMPLIANCE"),
 ("C6","KYC not verified",CP,'{"userId":"USER-003","accountNo":"ACC-900","reason":"Customer request"}',"Blocked: KYC not verified","4.2 overload user(String), value mode"),
 ("C7","unknown user -> fail fast",CP,'{"userId":"USER-999","accountNo":"ACC-900","reason":"Customer request"}',"HTTP 422","user(String) throws"),
]
