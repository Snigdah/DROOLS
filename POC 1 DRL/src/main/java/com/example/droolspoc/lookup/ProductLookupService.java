package com.example.droolspoc.lookup;

import com.example.droolspoc.lookup.dto.GetProduct;
import com.example.droolspoc.model.Product;
import com.example.droolspoc.repository.ProductRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Transfer flow - product flags of the debit account. Context key {@code product}. */
@Service
public class ProductLookupService {

    private final ProductRepository productRepository;

    public ProductLookupService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    /**
     * @param dto {@code sourceAccount}, copied from {@code TransactionRequest}
     * @return the product row; an unknown account is rejected with HTTP 422 (fail fast)
     */
    @Transactional(readOnly = true)
    public Product product(GetProduct dto) {
        return productRepository.findBySourceAccount(dto.getSourceAccount())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "No product for sourceAccount=" + dto.getSourceAccount()));
    }
}
