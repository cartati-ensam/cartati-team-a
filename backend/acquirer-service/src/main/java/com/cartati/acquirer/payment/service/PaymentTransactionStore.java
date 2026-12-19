package com.cartati.acquirer.payment.service;

import com.cartati.acquirer.payment.config.RabbitMqConfig;
import com.cartati.acquirer.payment.domain.OutboxEvent;
import com.cartati.acquirer.payment.domain.Payment;
import com.cartati.acquirer.payment.domain.PaymentStatusHistory;
import com.cartati.acquirer.payment.dto.CreatePaymentRequest;
import com.cartati.acquirer.payment.exception.InvalidStatusTransitionException;
import com.cartati.acquirer.payment.exception.PaymentNotFoundException;
import com.cartati.acquirer.payment.repository.OutboxEventRepository;
import com.cartati.acquirer.payment.repository.PaymentRepository;
import com.cartati.acquirer.payment.repository.PaymentStatusHistoryRepository;
import com.cartati.common.card.PanMasking;
import com.cartati.common.money.Money;
import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import com.cartati.common.time.DateTimes;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Isolates local DB transactions so no connection is held during the HTTP call to the switch.
 */
@Component
public class PaymentTransactionStore {

    private static final String SCHEMA_VERSION = "1.0";
    private static final String DEFAULT_TERMINAL_ID = "ECOMMERCE";

    private final PaymentRepository paymentRepository;
    private final PaymentStatusHistoryRepository historyRepository;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public PaymentTransactionStore(
            PaymentRepository paymentRepository,
            PaymentStatusHistoryRepository historyRepository,
            OutboxEventRepository outboxRepository,
            ObjectMapper objectMapper) {
        this.paymentRepository = paymentRepository;
        this.historyRepository = historyRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public Optional<Payment> findByIdempotencyKey(String idempotencyKey) {
        return paymentRepository.findByIdempotencyKey(idempotencyKey);
    }

    @Transactional(readOnly = true)
    public Optional<Payment> findById(UUID transactionId) {
        return paymentRepository.findById(transactionId);
    }

    @Transactional(readOnly = true)
    public java.util.List<Payment> findPendingTransactions() {
        return paymentRepository.findTop20ByStatusOrderByCreatedAtAsc(TransactionStatus.EN_ATTENTE);
    }

    @Transactional(readOnly = true)
    public Payment getById(UUID transactionId) {
        return paymentRepository.findById(transactionId)
                .orElseThrow(() -> new PaymentNotFoundException(transactionId));
    }

    @Transactional
    public Payment createPending(CreatePaymentRequest request, Money amount, Instant now) {
        UUID transactionId = request.transactionId() != null
                ? request.transactionId()
                : UUID.randomUUID();
        String maskedPan = PanMasking.mask(request.pan());
        String cardBin = maskedPan.substring(0, 6);

        Payment payment = Payment.createPending(
                transactionId,
                request.idempotencyKey(),
                request.merchantId(),
                request.terminalId(),
                amount,
                cardBin,
                maskedPan,
                now);
        payment = paymentRepository.saveAndFlush(payment);

        historyRepository.save(PaymentStatusHistory.record(
                transactionId,
                null,
                TransactionStatus.EN_ATTENTE,
                "Transaction created by acquirer",
                now));

        outboxRepository.save(OutboxEvent.pending(
                transactionId,
                RabbitMqConfig.TRANSACTION_STATUS_CHANGED_ROUTING_KEY,
                serializeOutboxPayload(payment, null, null, amount.currencyCode(), now),
                now));

        return payment;
    }

    @Transactional
    public Payment applyDecision(
            UUID transactionId,
            TransactionStatus targetStatus,
            RefusalCode refusalCode,
            String authorizationCode,
            String currency,
            Instant now) {
        Payment payment = paymentRepository.findById(transactionId)
                .orElseThrow(() -> new PaymentNotFoundException(transactionId));

        TransactionStatus previous = payment.getStatus();
        if (previous == targetStatus) {
            return payment;
        }

        payment.applySwitchDecision(targetStatus, refusalCode, authorizationCode, now);
        payment = paymentRepository.saveAndFlush(payment);

        String reason = refusalCode != null ? refusalCode.name() : "Switch decision " + targetStatus.name();
        historyRepository.save(PaymentStatusHistory.record(
                transactionId,
                previous,
                targetStatus,
                reason,
                now));

        if (targetStatus != TransactionStatus.REMBOURSEE) {
            outboxRepository.save(OutboxEvent.pending(
                    transactionId,
                    RabbitMqConfig.TRANSACTION_STATUS_CHANGED_ROUTING_KEY,
                    serializeOutboxPayload(payment, previous, authorizationCode, currency, now),
                    now));
        }

        return payment;
    }

    @Transactional
    public Payment capture(UUID transactionId, Instant now) {
        Payment payment = paymentRepository.findById(transactionId)
                .orElseThrow(() -> new PaymentNotFoundException(transactionId));

        TransactionStatus previous = payment.getStatus();
        if (previous == TransactionStatus.CAPTUREE) {
            return payment;
        }
        if (previous != TransactionStatus.AUTORISEE) {
            throw new InvalidStatusTransitionException(
                    "Cannot capture payment " + transactionId + " from status " + previous);
        }

        payment.capture(now);
        payment = paymentRepository.saveAndFlush(payment);

        historyRepository.save(PaymentStatusHistory.record(
                transactionId,
                previous,
                TransactionStatus.CAPTUREE,
                "Payment captured",
                now));

        outboxRepository.save(OutboxEvent.pending(
                transactionId,
                RabbitMqConfig.TRANSACTION_STATUS_CHANGED_ROUTING_KEY,
                serializeOutboxPayload(payment, previous, payment.getAuthorizationCode(), Money.MAD, now),
                now));

        return payment;
    }

    @Transactional
    public Payment cancel(UUID transactionId, Instant now) {
        Payment payment = paymentRepository.findById(transactionId)
                .orElseThrow(() -> new PaymentNotFoundException(transactionId));

        TransactionStatus previous = payment.getStatus();
        if (previous == TransactionStatus.ANNULEE) {
            return payment;
        }
        if (previous != TransactionStatus.AUTORISEE
                && previous != TransactionStatus.OTP_REQUIRED
                && previous != TransactionStatus.EN_ATTENTE) {
            throw new InvalidStatusTransitionException(
                    "Cannot cancel payment " + transactionId + " from status " + previous);
        }

        payment.cancel(now);
        payment = paymentRepository.saveAndFlush(payment);

        historyRepository.save(PaymentStatusHistory.record(
                transactionId,
                previous,
                TransactionStatus.ANNULEE,
                "Payment cancelled before capture",
                now));

        outboxRepository.save(OutboxEvent.pending(
                transactionId,
                RabbitMqConfig.TRANSACTION_STATUS_CHANGED_ROUTING_KEY,
                serializeOutboxPayload(payment, previous, null, Money.MAD, now),
                now));

        return payment;
    }

    private String serializeOutboxPayload(
            Payment payment,
            TransactionStatus previousStatus,
            String authorizationCode,
            String currency,
            Instant occurredAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", UUID.randomUUID().toString());
        payload.put("eventType", RabbitMqConfig.TRANSACTION_STATUS_CHANGED_ROUTING_KEY);
        payload.put("schemaVersion", SCHEMA_VERSION);
        payload.put("occurredAt", DateTimes.format(occurredAt));
        payload.put("transactionId", payment.getTransactionId().toString());
        payload.put("sequence", payment.getVersion());
        payload.put("merchantId", payment.getMerchantId().toString());
        payload.put("terminalId", payment.getTerminalId() != null
                ? payment.getTerminalId().toString()
                : DEFAULT_TERMINAL_ID);
        payload.put("previousStatus", previousStatus != null ? previousStatus.name() : null);
        payload.put("status", payment.getStatus().name());
        if (payment.getStatus() == TransactionStatus.REFUSEE && payment.getRefusalCode() != null) {
            payload.put("refusalCode", payment.getRefusalCode().name());
        }
        if (payment.getStatus() == TransactionStatus.AUTORISEE && authorizationCode != null) {
            payload.put("authorizationCode", authorizationCode);
        }
        payload.put("amountMinor", payment.getAmountCents());
        payload.put("capturedAmountMinor", payment.getCapturedAmountCents());
        payload.put("currency", currency);
        payload.put("maskedPan", payment.getPanMasked());
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize outbox payload", e);
        }
    }
}
