package com.example.droolspoc.decision.lookup;

import com.example.droolspoc.decision.model.DepositHolder;
import com.example.droolspoc.decision.model.RiskBand;
import com.example.droolspoc.lookup.dto.GetUser;
import com.example.droolspoc.model.User;
import com.example.droolspoc.repository.CustomerRepository;
import com.example.droolspoc.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * DEPOSIT_OPENING - context key {@code holder}. Reuses the existing parameter DTO {@link GetUser}.
 *
 * <p>Scenario: <b>a nested object that may be null</b>. {@code riskBand} is HIGH for a credit score below 650,
 * LOW otherwise, and null when the customer has no credit record. The catalog path {@code holder.riskBand!.level}
 * reads it null-safely, so a missing risk band makes the condition false instead of failing.</p>
 */
@Service
public class DepositHolderLookupService {

    static final int LOW_RISK_SCORE = 650;

    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;

    public DepositHolderLookupService(UserRepository userRepository, CustomerRepository customerRepository) {
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
    }

    @Transactional(readOnly = true)
    public DepositHolder holder(GetUser dto) {
        User user = userRepository.findFirstByUserId(dto.getUserId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "No user for userId=" + dto.getUserId()));
        RiskBand band = customerRepository.findFirstByUserId(dto.getUserId())
                .map(c -> new RiskBand(c.getCreditScore() >= LOW_RISK_SCORE ? "LOW" : "HIGH", c.getCreditScore()))
                .orElse(null);
        return new DepositHolder(user.getUserId(), user.getFullName(), band);
    }
}
