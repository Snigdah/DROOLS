package com.example.droolspoc.lookup;

import com.example.droolspoc.lookup.dto.GetAccount;
import com.example.droolspoc.model.Account;
import com.example.droolspoc.repository.AccountRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Closure flow - the account being closed. Context key {@code account}.
 * Also used by {@code ClosureRuleService} itself to compute the settlement it passes as a provided value.
 *
 * <p>Decision flows (rule-engine 4.3.0): CARD_ISSUANCE and CASH_WITHDRAWAL register {@code account(GetAccount)}
 * (DTO, {@code accountNo} copied); DEPOSIT_OPENING registers the overload {@link #account(String)} with
 * SOURCE_PROPERTY {@code sourceAccountNo} - the request property has another name than the account number.</p>
 */
@Service
public class AccountLookupService {

    private final AccountRepository accountRepository;

    public AccountLookupService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    /**
     * @param dto {@code accountNo}, copied from {@code AccountCloseRequest}
     * @return the account row; an unknown account is rejected with HTTP 422 (fail fast)
     */
    @Transactional(readOnly = true)
    public Account account(GetAccount dto) {
        return accountRepository.findFirstByAccountNo(dto.getAccountNo())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "No account for accountNo=" + dto.getAccountNo()));
    }

    /**
     * Overload taking the account number as a single value (value mode). DEPOSIT_OPENING passes the request's
     * {@code sourceAccountNo} here; the engine tells the two {@code account} methods apart by PARAM_TYPE.
     *
     * @param accountNo the account number
     * @return the account row; an unknown account is rejected with HTTP 422 (fail fast)
     */
    @Transactional(readOnly = true)
    public Account account(String accountNo) {
        return accountRepository.findFirstByAccountNo(accountNo)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "No account for accountNo=" + accountNo));
    }
}
