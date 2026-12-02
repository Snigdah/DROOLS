package com.example.droolspoc.lookup;

import com.example.droolspoc.model.Transaction;
import org.springframework.stereotype.Service;

/**
 * Transfer flow - puts the request data itself into the context.
 *
 * <p>Scenario covered: <b>request data as a lookup</b>. The library never puts the raw request into the
 * context map. Rules that read request fields ({@code transaction.amount}, {@code transaction.channel}...)
 * get them through a normal lookup method whose parameter DTO is filled from the request by property
 * name and which returns that DTO.</p>
 */
@Service
public class TransactionLookupService {

    /**
     * Context key {@code transaction}.
     *
     * @param dto a {@link Transaction} the library already filled from {@code TransactionRequest}
     *            (every property with the same name is copied)
     * @return the same object; {@code dailyTxnCount} defaults to 0 so numeric rules never compare null
     */
    public Transaction transaction(Transaction dto) {
        // Step 1: the copy is done by the library - nothing to look up.
        // Step 2: a lookup may still normalise data; here a missing counter means "no transfers today".
        if (dto.getDailyTxnCount() == null) {
            dto.setDailyTxnCount(0);
        }
        return dto;
    }
}
