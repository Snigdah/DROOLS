package com.example.droolspoc.lookup;

import com.example.droolspoc.lookup.dto.GetUserLimit;
import com.example.droolspoc.model.UserLimit;
import com.example.droolspoc.repository.UserLimitRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Transfer flow - the user's transfer limit. Context key {@code userLimit}. */
@Service
public class LimitLookupService {

    private final UserLimitRepository userLimitRepository;

    public LimitLookupService(UserLimitRepository userLimitRepository) {
        this.userLimitRepository = userLimitRepository;
    }

    /**
     * @param dto {@code userId} and {@code transactionMode}, both copied from {@code TransactionRequest}
     * @return the limit row; a user without a limit is rejected with HTTP 422 (fail fast)
     */
    @Transactional(readOnly = true)
    public UserLimit userLimit(GetUserLimit dto) {
        return userLimitRepository.findFirstByUserId(dto.getUserId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "No user limit for userId=" + dto.getUserId()));
    }
}
