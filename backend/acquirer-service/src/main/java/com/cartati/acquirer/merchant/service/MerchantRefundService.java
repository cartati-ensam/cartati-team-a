package com.cartati.acquirer.merchant.service;

import com.cartati.acquirer.merchant.domain.Merchant;
import com.cartati.acquirer.merchant.domain.MerchantRefund;
import com.cartati.acquirer.merchant.domain.MerchantTransaction;
import com.cartati.acquirer.merchant.dto.MerchantRefundRequest;
import com.cartati.acquirer.merchant.dto.MerchantRefundResponse;
import com.cartati.acquirer.merchant.exception.BusinessException;
import com.cartati.acquirer.merchant.exception.ConflictException;
import com.cartati.acquirer.merchant.exception.ForbiddenException;
import com.cartati.acquirer.merchant.exception.NotFoundException;
import com.cartati.acquirer.merchant.repository.MerchantRefundRepository;
import com.cartati.acquirer.merchant.repository.MerchantRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionRepository;
import com.cartati.acquirer.payment.service.PaymentRefundService;
import com.cartati.acquirer.payment.service.SwitchRefundCommand;
import com.cartati.acquirer.payment.service.SwitchRefundResult;
import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import com.cartati.common.time.DateTimes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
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
    private final TransactionTemplate transaction;

    public MerchantRefundService(MerchantRefundRepository refunds,
                                 MerchantTransactionRepository transactions,
                                 MerchantRepository merchants,
                                 PaymentRefundService paymentRefundService,
                                 TransactionTemplate transaction) {
        this.refunds = refunds;
        this.transactions = transactions;
        this.merchants = merchants;
        this.paymentRefundService = paymentRefundService;
        this.transaction = transaction;
    }

    /**
     * Two transactions (CFL-170): PENDING is committed before the switch call, so a timeout cannot erase it.
     * The refund then stays PENDING and only the same refundId can be sent again: never a second credit.
     */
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

        transaction.executeWithoutResult(status -> reserve(userId, transactionId, request));
        SendResult result = transaction.execute(status -> send(transactionId, request.refundId()));
        if (result.rejection() != null) {
            throw result.rejection();
        }
        return result.response();
    }

    /** First transaction: checks the request and saves the refund as PENDING. */
    private void reserve(UUID userId, UUID transactionId, MerchantRefundRequest request) {
        Merchant caller = merchants.findByOwnerUserId(userId)
                .orElseThrow(() -> new ForbiddenException("No merchant linked to user " + userId));

        MerchantTransaction tx = transactions.findByIdForUpdate(transactionId)
                .orElseThrow(() -> new NotFoundException("Transaction not found: " + transactionId));
        if (!caller.getId().toString().equals(tx.getMerchantId())) {
            throw new ForbiddenException("Transaction " + transactionId + " does not belong to merchant " + caller.getId());
        }
        // A known refundId is a retry: it gets its answer again, even once the payment is REMBOURSEE.
        if (tx.getStatus() != TransactionStatus.CAPTUREE && !refunds.existsById(request.refundId())) {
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
            // Already answered, or PENDING: send() replays the answer or retries with the same refundId.
        } else {
            if (!refunds.findByTransactionIdAndStatusInOrderByCreatedAtAsc(
                    transactionId, List.of(STATUS_PENDING)).isEmpty()) {
                throw new BusinessException(HttpStatus.CONFLICT, "REFUND_PENDING",
                        "Another refund of this transaction is still pending");
            }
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
            refunds.saveAndFlush(refund);
        }
    }

    /**
     * Second transaction: the payment stays locked during the call, so two identical requests run one after
     * the other. Unknown result (timeout, 5xx, bank unavailable): exception, the refund stays PENDING.
     */
    private SendResult send(UUID transactionId, UUID refundId) {
        MerchantTransaction tx = transactions.findByIdForUpdate(transactionId).orElseThrow();
        MerchantRefund refund = refunds.findById(refundId)
                .orElseThrow(() -> new ConflictException("REFUND_CONFLICT", "Refund was rejected by the switch"));
        if (!STATUS_PENDING.equals(refund.getStatus())) {
            return new SendResult(response(refund, tx, refundedTotal(transactionId)), null);
        }

        SwitchRefundResult switchResponse;
        try {
            switchResponse = callSwitch(refund);
        } catch (RestClientResponseException ex) {
            BusinessException rejection = mapSwitchError(ex);
            if (!ex.getStatusCode().is4xxClientError()) {
                throw rejection;
            }
            // Certain refusal: nothing was credited, the PENDING row must not block the next refund.
            refunds.delete(refund);
            return new SendResult(null, rejection);
        }
        if (switchResponse.refusalCode() == RefusalCode.BANQUE_INDISPONIBLE) {
            throw new BusinessException(HttpStatus.GATEWAY_TIMEOUT, "UPSTREAM_TIMEOUT",
                    "Bank did not confirm the refund, retry with the same refundId");
        }
        refund.setStatus(switchResponse.status().name());
        refund.setRefusalCode(switchResponse.refusalCode() != null ? switchResponse.refusalCode().name() : null);
        refund.setRespondedAt(switchResponse.respondedAt());
        refund.setUpdatedAt(Instant.now());
        refunds.save(refund);

        long refundedTotal = refundedTotal(transactionId);
        if (refundedTotal == tx.getCapturedAmountMinor()) {
            tx.setPreviousStatus(tx.getStatus().name());
            tx.setStatus(tx.getStatus().transitionTo(TransactionStatus.REMBOURSEE));
            tx.setUpdatedAt(Instant.now());
        }
        log.info("Refund processed refundId={} txn={} status={} amountMinor={} refundedMinor={} capturedMinor={}",
                refund.getRefundId(), transactionId, refund.getStatus(), refund.getAmountMinor(), refundedTotal, tx.getCapturedAmountMinor());
        return new SendResult(response(refund, tx, refundedTotal), null);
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
            throw ex; // HTTP answer from the switch: send() decides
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

    /** The answer to give, or the certain refusal to throw once the deletion is committed. */
    private record SendResult(MerchantRefundResponse response, BusinessException rejection) {
    }
}
