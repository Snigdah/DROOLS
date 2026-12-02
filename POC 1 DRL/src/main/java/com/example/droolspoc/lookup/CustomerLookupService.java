package com.example.droolspoc.lookup;

import com.example.droolspoc.lookup.dto.GetCustomer;
import com.example.droolspoc.model.Customer;
import com.example.droolspoc.repository.CustomerRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Loan flow - the applicant's credit profile. Context key {@code customer}. */
@Service
public class CustomerLookupService {

    private final CustomerRepository customerRepository;

    public CustomerLookupService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    /**
     * @param dto {@code userId}, copied from {@code LoanRequest}
     * @return the customer row; an unknown applicant is rejected with HTTP 422 (fail fast)
     */
    @Transactional(readOnly = true)
    public Customer customer(GetCustomer dto) {
        return customerRepository.findFirstByUserId(dto.getUserId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "No customer for userId=" + dto.getUserId()));
    }
}
