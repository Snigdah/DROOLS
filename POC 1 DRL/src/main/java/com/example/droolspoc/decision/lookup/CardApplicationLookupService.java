package com.example.droolspoc.decision.lookup;

import com.example.droolspoc.decision.model.CardApplication;
import org.springframework.stereotype.Service;

/** CARD_ISSUANCE - request data as a lookup (context key {@code application}); one DTO parameter. */
@Service
public class CardApplicationLookupService {

    /** @param dto filled by the engine from {@code CardApplicationRequest} (same property names) */
    public CardApplication application(CardApplication dto) {
        return dto;
    }
}
