package com.example.droolspoc.decision.lookup;

import com.example.droolspoc.decision.model.CreditScore;
import com.example.droolspoc.repository.CustomerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CARD_ISSUANCE - context key {@code creditScore}.
 *
 * <p>Scenario: <b>a lookup that returns null instead of failing</b>. The loan flow's {@code customer} lookup throws
 * 422 for an applicant without a credit record; this one returns null, so the request still runs and every rule on
 * {@code creditScore.*} is simply false. One value parameter: SOURCE_PROPERTY {@code userId}.</p>
 */
@Service
public class CreditBureauLookupService {

    private final CustomerRepository customerRepository;

    public CreditBureauLookupService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    @Transactional(readOnly = true)
    public CreditScore score(String userId) {
        return customerRepository.findFirstByUserId(userId)
                .map(c -> new CreditScore(userId, c.getCreditScore()))
                .orElse(null);
    }
}
