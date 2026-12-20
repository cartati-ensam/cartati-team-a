package com.cartati.acquirer.merchant.service;

import com.cartati.acquirer.merchant.domain.Merchant;
import com.cartati.acquirer.merchant.domain.MerchantRefund;
import com.cartati.acquirer.merchant.domain.MerchantTransaction;
import com.cartati.acquirer.merchant.dto.MerchantRefundRequest;
import com.cartati.acquirer.merchant.dto.MerchantRefundResponse;
import com.cartati.acquirer.merchant.exception.BusinessException;
import com.cartati.acquirer.merchant.exception.ForbiddenException;
import com.cartati.acquirer.merchant.exception.NotFoundException;
import com.cartati.acquirer.merchant.repository.MerchantRefundRepository;
import com.cartati.acquirer.merchant.repository.MerchantRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionRepository;
import com.cartati.acquirer.payment.service.PaymentRefundService;
import com.cartati.acquirer.payment.service.SwitchRefundCommand;
import com.cartati.acquirer.payment.service.SwitchRefundResult;
import com.cartati.common.status.TransactionStatus;
import com.cartati.common.time.DateTimes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class MerchantRefundService {

    private static final Logger log = LoggerFactory.getLogger(MerchantRefundService.class);
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_REFUNDED = "REMBOURSEE";

    private final MerchantRefundRepository refunds;
    private final MerchantTransactionRepository transactions;
    private final MerchantRepository merchants;
    private final PaymentRefundService paymentRefundService;

    public MerchantRefundService(MerchantRefundRepository refunds,
                                 MerchantTransactionRepository transactions,
                                 MerchantRepository merchants,
                                 PaymentRefundService paymentRefundService) {
        this.refunds = refunds;
        this.transactions = transactions;
        this.merchants = merchants;
        this.paymentRefundService = paymentRefundService;
    }

    @Transactional
    public MerchantRefundResponse refund(UUID userId, UUID transactionId, MerchantRefundRequest request) {
        if (userId == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "X-User-Id is required");
        }
        if (request == null || request.refundId() == null || request.transactionId() == null
                || request.amountMinor() == null || request.currency() == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Invalid refund request");
        }
        if (!transactionId.equals(request.transactionId())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "transactionId in path does not match request body");
        }

        Merchant caller = merchants.findByOwnerUserId(userId)
                .orElseThrow(() -> new ForbiddenException("No merchant linked to user " + userId));

        MerchantTransaction tx = transactions.findByIdForUpdate(transactionId)
                .orElseThrow(() -> new NotFoundException("Transaction not found: " + transactionId));
        if (!caller.getId().toString().equals(tx.getMerchantId())) {
            throw new ForbiddenException("Transaction " + transactionId + " does not belong to merchant " + caller.getId());
        }
        if (tx.getStatus() != TransactionStatus.CAPTUREE) {
            throw new BusinessException(HttpStatus.CONFLICT, "INVALID_STATUS_TRANSITION",
                    "Refund is allowed only for CAPTUREE transactions");
        }
        if (!tx.getCurrency().equals(request.currency())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Currency does not match the captured transaction");
        }
        if (request.amountMinor() < 1) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "amountMinor must be >= 1");
        }

        MerchantRefund refund = refunds.findById(request.refundId()).orElse(null);
        if (refund != null) {
            assertSameRequest(refund, tx, request);
            if (!STATUS_PENDING.equals(refund.getStatus())) {
                return response(refund, tx, refundedTotal(tx.getTransactionId()));
            }
            // Existing PENDING refund: reuse same refundId and retry the switch call.
        } else {
            long reserved = refunds.sumAmountByTransactionIdAndStatusIn(transactionId, List.of(STATUS_PENDING, STATUS_REFUNDED));
            if (reserved + request.amountMinor() > tx.getCapturedAmountMinor()) {
                throw new BusinessException(HttpStatus.CONFLICT, "REFUND_AMOUNT_EXCEEDS_CAPTURED",
                        "Refund amount exceeds captured amount");
            }
            Instant now = Instant.now();
            refund = new MerchantRefund();
            refund.setRefundId(request.refundId());
            refund.setTransactionId(transactionId);
            refund.setMerchantId(tx.getMerchantId());
            refund.setAmountMinor(request.amountMinor());
            refund.setCurrency(request.currency());
            refund.setReason(normalizeReason(request.reason()));
            refund.setStatus(STATUS_PENDING);
            refund.setRequestedAt(now);
            refund.setCreatedAt(now);
            refund.setUpdatedAt(now);
            refund = refunds.saveAndFlush(refund);
        }

        SwitchRefundResult switchResponse = callSwitch(refund);
        refund.setStatus(switchResponse.status() != null ? switchResponse.status().name() : STATUS_PENDING);
        refund.setRefusalCode(switchResponse.refusalCode() != null ? switchResponse.refusalCode().name() : null);
        refund.setRespondedAt(switchResponse.respondedAt());
        refund.setUpdatedAt(Instant.now());
        refunds.save(refund);

        long refundedTotal = refundedTotal(transactionId);
        log.info("Refund processed refundId={} txn={} status={} amountMinor={} refundedMinor={} capturedMinor={}",
                refund.getRefundId(), transactionId, refund.getStatus(), refund.getAmountMinor(), refundedTotal, tx.getCapturedAmountMinor());
        return response(refund, tx, refundedTotal);
    }

    private SwitchRefundResult callSwitch(MerchantRefund refund) {
        SwitchRefundCommand command = new SwitchRefundCommand(
                refund.getRefundId(),
                refund.getTransactionId(),
                refund.getAmountMinor(),
                refund.getCurrency(),
                refund.getReason(),
                DateTimes.format(refund.getRequestedAt()));
        try {
            SwitchRefundResult response = paymentRefundService.refund(command);
            if (response == null || response.status() == null) {
                throw new BusinessException(HttpStatus.BAD_GATEWAY, "SWITCH_ERROR", "Switch returned an empty refund response");
            }
            return response;
        } catch (RestClientResponseException ex) {
            throw mapSwitchError(ex);
        } catch (RestClientException ex) {
            log.warn("Switch refund call failed refundId={} txn={}: {}", refund.getRefundId(), refund.getTransactionId(), ex.getMessage());
            throw new BusinessException(HttpStatus.GATEWAY_TIMEOUT, "UPSTREAM_TIMEOUT", "Switch refund call timed out");
        }
    }

    private BusinessException mapSwitchError(RestClientResponseException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == HttpStatus.CONFLICT) {
            return new BusinessException(HttpStatus.CONFLICT, "REFUND_CONFLICT",
                    "Switch rejected refund: " + ex.getStatusCode().value());
        }
        if (status == HttpStatus.NOT_FOUND) {
            return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Transaction not found in switch");
        }
        if (status == HttpStatus.BAD_REQUEST) {
            return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Switch rejected refund request");
        }
        return new BusinessException(HttpStatus.BAD_GATEWAY, "SWITCH_ERROR", "Switch refund call failed");
    }

    private void assertSameRequest(MerchantRefund existing, MerchantTransaction tx, MerchantRefundRequest request) {
        boolean same = existing.getTransactionId().equals(request.transactionId())
                && existing.getMerchantId().equals(tx.getMerchantId())
                && existing.getAmountMinor() == request.amountMinor()
                && Objects.equals(existing.getCurrency(), request.currency())
                && Objects.equals(existing.getReason(), normalizeReason(request.reason()));
        if (!same) {
            throw new BusinessException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                    "refundId already exists with a different payload");
        }
    }

    private long refundedTotal(UUID transactionId) {
        return refunds.sumAmountByTransactionIdAndStatusIn(transactionId, List.of(STATUS_REFUNDED));
    }

    private static String normalizeReason(String reason) {
        if (reason == null) {
            return null;
        }
        String trimmed = reason.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private MerchantRefundResponse response(MerchantRefund refund, MerchantTransaction tx, long refundedMinor) {
        return new MerchantRefundResponse(
                refund.getRefundId(),
                refund.getTransactionId(),
                refund.getStatus(),
                refund.getRefusalCode(),
                refund.getAmountMinor(),
                refund.getCurrency(),
                tx.getCapturedAmountMinor(),
                refundedMinor,
                refund.getRespondedAt());
    }
}
