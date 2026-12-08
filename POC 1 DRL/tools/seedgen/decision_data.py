# Decision engine (rule-engine 4.5.0, return-based rules) - one definition of the POC's three decision flows: DECISION_* rows, rules and
# test scenarios. gen_decision.py turns it into the SQL seed, decision-test.ps1 and decision-requests.http, and
# simulates every scenario against the seed data to check its expected result.
PKG = 'com.example.droolspoc'
DEC = PKG + '.decision'
L = PKG + '.lookup'                 # existing lookup services (reused)
DL = DEC + '.lookup'                # decision lookup services
CA = 'CARD_ISSUANCE'; WD = 'CASH_WITHDRAWAL'; DP = 'DEPOSIT_OPENING'

FLOWS = [
    (CA, DEC + '.dto.CardApplicationRequest', 'Card Issuance', ['OFFER', 'SECURITY', 'ELIGIBILITY', 'COMPLIANCE']),
    (WD, DEC + '.dto.CashWithdrawalRequest', 'Cash Withdrawal', ['SECURITY', 'LIMITS', 'COMPLIANCE']),
    (DP, DEC + '.dto.DepositOpeningRequest', 'Deposit Opening', ['SECURITY', 'PRODUCT', 'COMPLIANCE']),
]

def P(t, src=None): return (t, src)
# (flow, service, method, params [(PARAM_TYPE, SOURCE_PROPERTY)], targetName, comment)
LOOKUPS = [
    (CA, DL + '.CardApplicationLookupService', 'application', [P(DEC + '.model.CardApplication')], 'application', 'request data (DTO filled from the request, returned as-is)'),
    (CA, L + '.UserLookupService', 'user', [P(L + '.dto.GetUser')], 'user', 'existing lookup reused: KYC state'),
    (CA, DL + '.CreditBureauLookupService', 'score', [P('java.lang.String', 'userId')], 'creditScore', 'value mode; returns null when the bureau has no record (no 422)'),
    (CA, DL + '.CardOfferLookupService', 'offer', [P('java.lang.String', 'cardType'), P('java.math.BigDecimal', 'monthlyIncome')], 'cardOffer', 'two single values, no DTO'),
    (CA, L + '.AccountLookupService', 'account', [P(L + '.dto.GetAccount')], 'account', 'existing account(GetAccount): DTO, accountNo copied'),
    (WD, DL + '.CashWithdrawalLookupService', 'withdrawal', [P(DEC + '.model.CashWithdrawal')], 'withdrawal', 'request data'),
    (WD, L + '.UserLookupService', 'userBlock', [P(L + '.dto.GetUser')], 'userBlock', 'returns null when the user is not blocked'),
    (WD, L + '.AccountLookupService', 'account', [P(L + '.dto.GetAccount')], 'account', 'same lookup as CARD_ISSUANCE, one row per flow'),
    (WD, DL + '.ChannelLimitLookupService', 'limit', [P('java.lang.String', 'channel')], 'channelLimit', 'one single value; unknown channel -> 422'),
    (WD, DL + '.WithdrawalUsageLookupService', 'usage', [P(DEC + '.lookup.dto.GetWithdrawalUsage')], 'usage', 'DTO with two copied keys'),
    (WD, L + '.CustomerLookupService', 'customer', [P(L + '.dto.GetCustomer')], 'customer', 'read by NO rule -> skipped (skip-unused); it would throw 422 for USER-003'),
    (DP, DL + '.DepositLookupService', 'deposit', [P(DEC + '.model.Deposit')], 'deposit', 'request data'),
    (DP, L + '.UserLookupService', 'user', [P('java.lang.String', 'userId')], 'user', 'overload user(String), value mode'),
    (DP, L + '.AccountLookupService', 'account', [P('java.lang.String', 'sourceAccountNo')], 'sourceAccount', 'overload account(String) fed by request property sourceAccountNo'),
    (DP, DL + '.DepositQuoteLookupService', 'quote', [P(DEC + '.lookup.dto.GetDepositQuote'), P('java.lang.Integer', 'tenureMonths')], 'depositQuote', 'DTO + single value mixed'),
    (DP, DL + '.DepositPolicyLookupService', 'policy', [], 'depositPolicy', 'no-argument method (no parameter rows)'),
    (DP, DL + '.DepositHolderLookupService', 'holder', [P(L + '.dto.GetUser')], 'holder', 'nested riskBand, may be null'),
]
# (flow, targetName, providedType, comment)
PROVIDED = [
    (WD, 'vault', DEC + '.model.VaultPosition', 'CashWithdrawalDecisionService passes it: execute(request, Map.of("vault", position))'),
]
# (flow or None, fieldKey, label, type, drlPath, ops, values)
FIELDS = [
    (None, 'user.kycVerified', 'KYC Verified', 'BOOLEAN', 'user.kycVerified', '==', 'Yes (true), No (false)'),
    (CA, 'application.cardType', 'Card Type', 'ENUM', 'application.cardType', '== !=', 'DEBIT, CREDIT'),
    (CA, 'application.requestedLimit', 'Requested Limit', 'NUMBER', 'application.requestedLimit', '> < >= <= ==', None),
    (CA, 'application.monthlyIncome', 'Monthly Income', 'NUMBER', 'application.monthlyIncome', '> < >= <=', None),
    (CA, 'cardOffer.tier', 'Offer Tier', 'ENUM', 'cardOffer.tier', '== !=', 'CLASSIC, GOLD, PLATINUM'),
    (CA, 'cardOffer.maxLimit', 'Offer Max Limit', 'NUMBER', 'cardOffer.maxLimit', '> < >= <=', None),
    (CA, 'creditScore.score', 'Credit Score', 'NUMBER', 'creditScore.score', '> < >= <=', None),
    (CA, 'account.status', 'Linked Account Status', 'ENUM', 'account.status', '== !=', 'ACTIVE, DORMANT, FROZEN, CLOSED'),
    (WD, 'withdrawal.amount', 'Withdrawal Amount', 'NUMBER', 'withdrawal.amount', '> < >= <= ==', None),
    (WD, 'withdrawal.channel', 'Channel', 'ENUM', 'withdrawal.channel', '== !=', 'ATM, AGENT, BRANCH'),
    (WD, 'channelLimit.perTxnLimit', 'Channel Per-Txn Limit', 'NUMBER', 'channelLimit.perTxnLimit', '> < >= <=', None),
    (WD, 'account.balance', 'Account Balance', 'NUMBER', 'account.balance', '> < >= <=', None),
    (WD, 'usage.countToday', 'Withdrawals Today', 'NUMBER', 'usage.countToday', '> < >= <= ==', None),
    (WD, 'vault.available', 'Terminal Cash Available', 'NUMBER', 'vault.available', '> < >= <=', None),
    (WD, 'userBlock.blocked', 'User Blocked', 'BOOLEAN', 'userBlock.blocked', '==', 'Yes (true), No (false)'),
    (WD, 'withdrawal.terminalId', 'Terminal ID', 'STRING', 'withdrawal.terminalId', '== != LIKE NOT_LIKE', None),
    (DP, 'deposit.amount', 'Deposit Amount', 'NUMBER', 'deposit.amount', '> < >= <=', None),
    (DP, 'deposit.tenureMonths', 'Tenure (months)', 'NUMBER', 'deposit.tenureMonths', '> < >= <=', None),
    (DP, 'deposit.depositType', 'Deposit Type', 'STRING', 'deposit.depositType', '== !=', None),
    (DP, 'depositQuote.minAmount', 'Product Minimum Amount', 'NUMBER', 'depositQuote.minAmount', '> < >= <=', None),
    (DP, 'depositQuote.ratePercent', 'Product Rate (%)', 'NUMBER', 'depositQuote.ratePercent', '> < >= <=', None),
    (DP, 'depositPolicy.maxTenureMonths', 'Max Tenure (months)', 'NUMBER', 'depositPolicy.maxTenureMonths', '> < >= <=', None),
    (DP, 'depositPolicy.dpsMinTenureMonths', 'DPS Min Tenure (months)', 'NUMBER', 'depositPolicy.dpsMinTenureMonths', '> < >= <=', None),
    (DP, 'sourceAccount.balance', 'Source Account Balance', 'NUMBER', 'sourceAccount.balance', '> < >= <=', None),
    (DP, 'sourceAccount.status', 'Source Account Status', 'ENUM', 'sourceAccount.status', '== !=', 'ACTIVE, DORMANT, FROZEN, CLOSED'),
    (DP, 'holder.riskBand.level', 'Holder Risk Band', 'ENUM', 'holder.riskBand!.level', '== !=', 'LOW, HIGH'),
]

# ---- 4.5.0 return-based decision rules ------------------------------------------------------------------
# Every rule computes ONE result key (DECISION_FLOW_RESULT) of its flow: if / else-if branches, then otherwise.
def C(f, op, v=None, vf=None):
    d = {"type": "CONDITION", "field": f, "operator": op}
    if vf: d["valueField"] = vf
    else: d["value"] = v
    return d
def G(op, *ch): return {"type": "GROUP", "operator": op, "children": list(ch)}
def LIT(v): return {"type": "LITERAL", "value": v}
def FLD(f): return {"type": "FIELD", "field": f}
def OP(op, l, r): return {"type": "OP", "op": op, "left": l, "right": r}
def COND(c): return {"type": "CONDITION", "condition": c}
def B(when, value): return {"when": when, "value": value}
def rule(name, flow, group, key, branches=(), otherwise=None):
    spec = {"ruleName": name, "flow": flow, "agendaGroup": group, "resultKey": key, "branches": list(branches)}
    if otherwise is not None:
        spec["otherwise"] = otherwise
    return (flow, group, name, spec)

# (flow, resultKey, dataType, what it means)
RESULTS = [
    (CA, 'approved', 'BOOLEAN', 'the card can be issued'),
    (CA, 'cardTier', 'STRING', 'CLASSIC / GOLD / PLATINUM'),
    (CA, 'approvedLimit', 'NUMBER', 'credit limit granted (0 for debit)'),
    (CA, 'annualFee', 'NUMBER', 'yearly card fee'),
    (CA, 'scoreGap', 'INTEGER', 'credit score above (+) or below (-) 650, credit cards only'),
    (CA, 'rejectReason', 'STRING', 'why it is not approved (null when approved)'),
    (WD, 'approved', 'BOOLEAN', 'the withdrawal can be paid out'),
    (WD, 'reason', 'STRING', 'why it is declined (null when approved)'),
    (WD, 'maxAmount', 'NUMBER', 'the most this channel and account allow'),
    (WD, 'remainingWithdrawals', 'INTEGER', 'withdrawals left today (5 a day)'),
    (WD, 'fee', 'NUMBER', 'withdrawal fee'),
    (WD, 'balanceAfter', 'NUMBER', 'account balance after the withdrawal'),
    (WD, 'terminalType', 'STRING', 'ATM machine / Agent point / Branch counter, from the terminal id (4.5.5 LIKE)'),
    (DP, 'approved', 'BOOLEAN', 'the deposit can be opened'),
    (DP, 'reason', 'STRING', 'why it is declined (null when approved)'),
    (DP, 'interestRate', 'DOUBLE', 'rate offered, percent'),
    (DP, 'maturityAmount', 'NUMBER', 'amount at maturity (simple interest)'),
    (DP, 'productCode', 'STRING', 'DPS-STD / FD-STD / FD-PREMIUM'),
    (DP, 'tenureDays', 'LONG', 'tenure in days (30 a month)'),
]

RULES = [
    # ---- CARD_ISSUANCE ----
    rule("Card tier", CA, "OFFER", "cardTier",
         [B(C("application.cardType", "==", "CREDIT"), FLD("cardOffer.tier"))],
         LIT("CLASSIC")),
    rule("Approved limit", CA, "OFFER", "approvedLimit",
         [B(C("application.cardType", "==", "DEBIT"), LIT(0)),
          B(C("application.requestedLimit", "<=", vf="cardOffer.maxLimit"), FLD("application.requestedLimit"))],
         FLD("cardOffer.maxLimit")),
    rule("Annual fee", CA, "OFFER", "annualFee",
         [B(C("cardOffer.tier", "==", "PLATINUM"), LIT(5000)),
          B(C("cardOffer.tier", "==", "GOLD"), LIT(2500)),
          B(C("application.cardType", "==", "DEBIT"), LIT(300))],
         LIT(1000)),
    rule("Card approved", CA, "ELIGIBILITY", "approved", [],
         COND(G("AND", C("user.kycVerified", "==", True), C("account.status", "==", "ACTIVE"),
                G("OR", C("application.cardType", "==", "DEBIT"), C("creditScore.score", ">=", 650)),
                G("OR", C("application.cardType", "==", "DEBIT"),
                  C("application.requestedLimit", "<=", vf="cardOffer.maxLimit"))))),
    rule("Score gap", CA, "ELIGIBILITY", "scoreGap",
         [B(C("application.cardType", "==", "CREDIT"), OP("-", FLD("creditScore.score"), LIT(650)))]),
    rule("Reject reason", CA, "COMPLIANCE", "rejectReason",
         [B(C("user.kycVerified", "==", False), LIT("KYC not verified")),
          B(C("account.status", "!=", "ACTIVE"), LIT("Linked account is not active")),
          B(G("AND", C("application.cardType", "==", "CREDIT"), C("creditScore.score", "<", 650)),
            LIT("Credit score below 650")),
          B(G("AND", C("application.cardType", "==", "CREDIT"),
              C("application.requestedLimit", ">", vf="cardOffer.maxLimit")),
            LIT("Requested limit is above the offer"))]),
    # ---- CASH_WITHDRAWAL ----
    rule("Withdrawal approved", WD, "SECURITY", "approved",
         [B(C("userBlock.blocked", "==", True), LIT(False))],
         COND(G("AND", C("withdrawal.amount", "<=", vf="channelLimit.perTxnLimit"),
                C("withdrawal.amount", "<=", vf="account.balance"),
                C("withdrawal.amount", "<=", vf="vault.available"),
                C("usage.countToday", "<", 5),
                G("OR", C("withdrawal.channel", "==", "BRANCH"), C("withdrawal.amount", "<", 1000000))))),
    rule("Decline reason", WD, "SECURITY", "reason",
         [B(C("userBlock.blocked", "==", True), LIT("User is blocked")),
          B(C("withdrawal.amount", ">", vf="channelLimit.perTxnLimit"), LIT("Amount is above the channel limit")),
          B(C("withdrawal.amount", ">", vf="account.balance"), LIT("Insufficient balance")),
          B(C("withdrawal.amount", ">", vf="vault.available"), LIT("Terminal does not have enough cash")),
          B(C("usage.countToday", ">=", 5), LIT("Daily withdrawal count reached")),
          B(G("AND", C("withdrawal.amount", ">=", 1000000),
              G("OR", C("withdrawal.channel", "==", "ATM"), C("withdrawal.channel", "==", "AGENT"))),
            LIT("Large cash must be withdrawn at a branch"))]),
    rule("Max amount", WD, "LIMITS", "maxAmount",
         [B(C("channelLimit.perTxnLimit", "<=", vf="account.balance"), FLD("channelLimit.perTxnLimit"))],
         FLD("account.balance")),
    rule("Remaining withdrawals", WD, "LIMITS", "remainingWithdrawals", [],
         OP("-", LIT(5), FLD("usage.countToday"))),
    rule("Withdrawal fee", WD, "COMPLIANCE", "fee",
         [B(G("AND", C("withdrawal.channel", "==", "ATM"), C("usage.countToday", ">=", 3)), LIT(15)),
          B(C("withdrawal.channel", "==", "AGENT"), OP("*", FLD("withdrawal.amount"), LIT(0.005)))],
         LIT(0)),
    rule("Balance after", WD, "COMPLIANCE", "balanceAfter", [],
         OP("-", FLD("account.balance"), FLD("withdrawal.amount"))),
    # 4.5.5: LIKE = the terminal id contains the text (ATM-02 -> "ATM machine", AGENT-01 -> "Agent point")
    rule("Terminal type", WD, "LIMITS", "terminalType",
         [B(C("withdrawal.terminalId", "LIKE", "ATM"), LIT("ATM machine")),
          B(C("withdrawal.terminalId", "LIKE", "AGENT"), LIT("Agent point"))],
         LIT("Branch counter")),
    # ---- DEPOSIT_OPENING ----
    rule("Deposit approved", DP, "SECURITY", "approved", [],
         COND(G("AND", C("user.kycVerified", "==", True),
                C("deposit.amount", ">=", vf="depositQuote.minAmount"),
                C("deposit.amount", "<=", vf="sourceAccount.balance"),
                C("sourceAccount.status", "==", "ACTIVE"),
                C("deposit.tenureMonths", "<=", vf="depositPolicy.maxTenureMonths"),
                G("OR", C("deposit.depositType", "==", "FIXED"),
                  C("deposit.tenureMonths", ">=", vf="depositPolicy.dpsMinTenureMonths")),
                G("OR", C("holder.riskBand.level", "==", "LOW"), C("deposit.amount", "<", 1000000))))),
    rule("Decline reason", DP, "SECURITY", "reason",
         [B(C("user.kycVerified", "==", False), LIT("KYC not verified")),
          B(C("deposit.amount", "<", vf="depositQuote.minAmount"), LIT("Amount is below the product minimum")),
          B(G("AND", C("deposit.depositType", "==", "DPS"),
              C("deposit.tenureMonths", "<", vf="depositPolicy.dpsMinTenureMonths")), LIT("DPS needs a longer tenure")),
          B(C("deposit.tenureMonths", ">", vf="depositPolicy.maxTenureMonths"), LIT("Tenure is above the maximum")),
          B(C("deposit.amount", ">", vf="sourceAccount.balance"), LIT("Source account balance is too low")),
          B(C("sourceAccount.status", "==", "DORMANT"), LIT("Source account is dormant")),
          B(G("AND", C("holder.riskBand.level", "==", "HIGH"), C("deposit.amount", ">=", 1000000)),
            LIT("Source of funds review needed"))]),
    rule("Interest rate", DP, "PRODUCT", "interestRate",
         [B(C("holder.riskBand.level", "==", "HIGH"), OP("-", FLD("depositQuote.ratePercent"), LIT(0.5))),
          B(C("deposit.tenureMonths", ">=", 36), OP("+", FLD("depositQuote.ratePercent"), LIT(0.25)))],
         FLD("depositQuote.ratePercent")),
    rule("Maturity amount", DP, "PRODUCT", "maturityAmount", [],
         OP("+", FLD("deposit.amount"),
            OP("/", OP("*", OP("*", FLD("deposit.amount"), FLD("depositQuote.ratePercent")), FLD("deposit.tenureMonths")),
               LIT(1200)))),
    rule("Product code", DP, "PRODUCT", "productCode",
         [B(C("deposit.depositType", "==", "DPS"), LIT("DPS-STD")),
          B(C("deposit.amount", ">=", 1000000), LIT("FD-PREMIUM"))],
         LIT("FD-STD")),
    rule("Tenure days", DP, "COMPLIANCE", "tenureDays", [],
         OP("*", FLD("deposit.tenureMonths"), LIT(30))),
]

# rows added by D06_decision_like_4_5_5.sql to a database that already has the decision seed (4.5.5 LIKE example)
NEW_455 = dict(fields=['withdrawal.terminalId'], results=[(WD, 'terminalType')], rules=[(WD, 'Terminal type')])

# ---- business data the scenarios run on (02_seed.sql + D02_decision_business_data.sql) ----
USERS = {'USER-001': dict(kyc=True, blocked=None, credit=700, name='Ayesha Rahman'),
         'USER-002': dict(kyc=True, blocked=True, credit=700, name='Blocked Bob'),
         'USER-003': dict(kyc=False, blocked=None, credit=None, name='Unverified Uma'),
         'USER-004': dict(kyc=True, blocked=None, credit=550, name='Low-score Lee')}
ACCOUNTS_EXISTING = {'ACC-900': (0, 'ACTIVE'), 'ACC-901': (1500, 'ACTIVE'), 'ACC-902': (0, 'DORMANT'), 'ACC-903': (0, 'FROZEN')}
ACCOUNTS_NEW = {'ACC-910': (250000, 'ACTIVE'), 'ACC-911': (5000000, 'ACTIVE'), 'ACC-912': (500000, 'DORMANT')}
ACCOUNTS = {**ACCOUNTS_EXISTING, **ACCOUNTS_NEW}
CHANNEL_LIMIT = {'ATM': 20000, 'AGENT': 50000, 'BRANCH': 2000000}
VAULT = {'ATM-01': 10000, 'ATM-02': 200000, 'AGENT-01': 3000000, 'BRANCH-01': 5000000}
USAGE_COUNT = {'USER-004': 5}
DEPOSIT_PRODUCT = {'FIXED': 50000, 'DPS': 1000}
DEPOSIT_RATE = {'FIXED': 9, 'DPS': 8}
POLICY = dict(maxTenureMonths=120, dpsMinTenureMonths=12)

def card(u, acc, ctype, income, limit, extra=None):
    b = {"userId": u, "accountNo": acc, "cardType": ctype, "requestedLimit": limit, "monthlyIncome": income, "deliveryChannel": "BRANCH"}
    if extra: b.update(extra)
    return b
def wd(u, acc, amount, channel, terminal):
    return {"userId": u, "accountNo": acc, "amount": amount, "channel": channel, "terminalId": terminal}
def dep(u, acc, amount, tenure, dtype):
    return {"userId": u, "sourceAccountNo": acc, "amount": amount, "tenureMonths": tenure, "depositType": dtype, "nomineeName": "Rahim"}

CP = '/api/decisions/card-issuance'; WP = '/api/decisions/cash-withdrawal'; DPP = '/api/decisions/deposit-opening'
# (id, label, path, body, note)  - the expected result map of each scenario is simulated by gen_decision.py
# (HTTP 422 when a lookup fails) and spot-checked there against hand-computed values.
SCEN = [
    ("D1", "platinum credit card", CP, card("USER-001", "ACC-900", "CREDIT", 250000, 500000), "tier from cardOffer (FIELD); limit = requested (within offer); fee 5000"),
    ("D2", "debit card", CP, card("USER-001", "ACC-900", "DEBIT", 30000, 0), "otherwise CLASSIC; first branch: limit 0; scoreGap null (no branch for debit)"),
    ("D3", "KYC not verified", CP, card("USER-003", "ACC-900", "DEBIT", 30000, 0), "creditScore lookup returns null; approved false (CONDITION value); reason from the first branch"),
    ("D4", "low score credit card", CP, card("USER-004", "ACC-900", "CREDIT", 60000, 100000), "scoreGap = score - 650 = -100 (INTEGER); GOLD fee 2500"),
    ("D5", "limit above offer", CP, card("USER-001", "ACC-900", "CREDIT", 50000, 300000), "requested > offer: approvedLimit = cardOffer.maxLimit (otherwise)"),
    ("D6", "low score and limit above offer", CP, card("USER-004", "ACC-900", "CREDIT", 50000, 300000), "else-if order: the score reason comes before the limit reason"),
    ("D7", "linked account dormant", CP, card("USER-001", "ACC-902", "DEBIT", 30000, 0), "account.status != ACTIVE"),
    ("D8", "unknown account -> fail fast", CP, card("USER-001", "ACC-999", "DEBIT", 30000, 0), "account(GetAccount) throws; no rule runs"),
    ("W1", "normal ATM withdrawal", WP, wd("USER-001", "ACC-910", 5000, "ATM", "ATM-02"), "every key set; balanceAfter = balance - amount (OP)"),
    ("W2", "blocked user", WP, wd("USER-002", "ACC-910", 5000, "ATM", "ATM-02"), "first branch: approved false; userBlock lookup (null for everyone else)"),
    ("W3", "above ATM limit", WP, wd("USER-001", "ACC-910", 25000, "ATM", "ATM-02"), "value-mode lookup limit(channel); maxAmount = channel limit"),
    ("W4", "insufficient balance", WP, wd("USER-001", "ACC-901", 5000, "BRANCH", "BRANCH-01"), "maxAmount = balance (otherwise); balanceAfter negative"),
    ("W5", "daily count reached", WP, wd("USER-004", "ACC-910", 1000, "ATM", "ATM-02"), "remainingWithdrawals = 5 - 5 = 0 (INTEGER); ATM fee 15"),
    ("W6", "terminal short of cash", WP, wd("USER-001", "ACC-910", 15000, "ATM", "ATM-01"), "PROVIDED value vault (execute(request, Map))"),
    ("W7", "large cash at agent", WP, wd("USER-001", "ACC-911", 1200000, "AGENT", "AGENT-01"), "agent fee = amount * 0.005 (OP with a decimal literal)"),
    ("W8", "no credit record, still answered", WP, wd("USER-003", "ACC-910", 1000, "ATM", "ATM-02"), "customer lookup is skipped (no rule reads it), so its 422 never happens"),
    ("W9", "unknown channel -> fail fast", WP, wd("USER-001", "ACC-910", 1000, "POS", "ATM-02"), "limit(channel) throws inside the engine"),
    ("W10", "unknown terminal -> 422", WP, wd("USER-001", "ACC-910", 1000, "ATM", "ATM-99"), "VaultService throws before the engine is called"),
    ("F1", "valid fixed deposit", DPP, dep("USER-001", "ACC-910", 200000, 12, "FIXED"), "maturity = amount + amount*rate*tenure/1200 (nested OP)"),
    ("F2", "below product minimum", DPP, dep("USER-001", "ACC-910", 20000, 12, "FIXED"), "quote(GetDepositQuote, Integer): DTO + value"),
    ("F3", "DPS too short", DPP, dep("USER-001", "ACC-910", 5000, 6, "DPS"), "STRING field + no-argument policy() lookup; product DPS-STD"),
    ("F4", "tenure above maximum", DPP, dep("USER-001", "ACC-910", 100000, 150, "FIXED"), "tenure >= 36: rate + 0.25 (DOUBLE); tenureDays 4500 (LONG)"),
    ("F5", "source balance too low", DPP, dep("USER-001", "ACC-901", 100000, 12, "FIXED"), "overload account(String) <- sourceAccountNo"),
    ("F6", "dormant source account", DPP, dep("USER-001", "ACC-912", 100000, 12, "FIXED"), "sourceAccount.status == DORMANT"),
    ("F7", "high-risk large deposit", DPP, dep("USER-004", "ACC-911", 2000000, 24, "FIXED"), "nested path holder.riskBand!.level: HIGH, rate - 0.5; FD-PREMIUM"),
    ("F8", "no risk band (null-safe)", DPP, dep("USER-003", "ACC-911", 2000000, 24, "FIXED"), "riskBand is null: the HIGH branch is skipped, the rate is the product rate"),
    ("F9", "unknown source -> fail fast", DPP, dep("USER-001", "ACC-999", 100000, 12, "FIXED"), "account(String) throws"),
]
