package com.cartati.acquirer.merchant.service;

import com.cartati.acquirer.merchant.domain.Merchant;
import com.cartati.acquirer.merchant.domain.MerchantTransaction;
import com.cartati.acquirer.merchant.dto.MerchantTransactionPage;
import com.cartati.acquirer.merchant.dto.MerchantTransactionResponse;
import com.cartati.acquirer.merchant.dto.TransactionQuery;
import com.cartati.acquirer.merchant.exception.BusinessException;
import com.cartati.acquirer.merchant.exception.ForbiddenException;
import com.cartati.acquirer.merchant.repository.MerchantRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Read side of the merchant transaction list (CFL-105 / MER-02). */
@Service
public class MerchantTransactionService {

    private final MerchantTransactionRepository transactions;
    private final MerchantRepository merchants;

    public MerchantTransactionService(MerchantTransactionRepository transactions, MerchantRepository merchants) {
        this.transactions = transactions;
        this.merchants = merchants;
    }

    @Transactional(readOnly = true)
    public MerchantTransactionPage list(UUID userId, UUID merchantId, TransactionQuery query) {
        if (userId == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "X-User-Id is required");
        }
        if (query.page() < 0 || query.size() < 1 || query.size() > 100
                || (query.minMinor() != null && query.minMinor() < 0)
                || (query.maxMinor() != null && query.maxMinor() < 0)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Invalid paging or amount filter");
        }

        Merchant caller = merchants.findByOwnerUserId(userId)
                .orElseThrow(() -> new ForbiddenException("No merchant linked to user " + userId));
        if (!caller.getId().equals(merchantId)) {
            throw new ForbiddenException("Merchant " + merchantId + " does not belong to user " + userId);
        }

        Specification<MerchantTransaction> spec = (root, ignored, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("merchantId"), merchantId.toString()));
            if (query.status() != null) {
                predicates.add(cb.equal(root.get("status"), query.status()));
            }
            if (query.q() != null && !query.q().isBlank()) {
                String needle = query.q().trim().toUpperCase(Locale.ROOT);
                if (needle.startsWith("TX-")) {
                    needle = needle.substring(3);
                }
                String like = "%" + needle + "%";
                predicates.add(cb.or(
                        cb.like(cb.upper(root.get("reference")), like),
                        cb.like(cb.upper(root.get("transactionIdText")), like)));
            }
            if (query.from() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), query.from()));
            }
            if (query.to() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), query.to()));
            }
            if (query.minMinor() != null) {
                predicates.add(cb.ge(root.get("amountMinor"), query.minMinor()));
            }
            if (query.maxMinor() != null) {
                predicates.add(cb.le(root.get("amountMinor"), query.maxMinor()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<MerchantTransaction> page = transactions.findAll(spec,
                PageRequest.of(query.page(), query.size(), Sort.by(Sort.Direction.DESC, "createdAt")));

        return new MerchantTransactionPage(
                page.getContent().stream().map(MerchantTransactionService::toResponse).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    private static MerchantTransactionResponse toResponse(MerchantTransaction transaction) {
        return new MerchantTransactionResponse(
                transaction.getTransactionId(),
                transaction.getReference(),
                transaction.getCreatedAt(),
                transaction.getMaskedPan(),
                transaction.getTerminalId(),
                transaction.getTerminalLabel(),
                transaction.getChannel(),
                transaction.getStatus(),
                transaction.getRefusalCode(),
                transaction.getAmountMinor(),
                transaction.getCurrency(),
                null   // cardholderName is not carried by transaction.status.changed
        );
    }
}
