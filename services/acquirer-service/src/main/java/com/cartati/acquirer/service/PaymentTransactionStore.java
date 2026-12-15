package com.cartati.acquirer.service;

import com.cartati.acquirer.domain.OutboxEvent;
import com.cartati.acquirer.domain.Payment;
import com.cartati.acquirer.domain.PaymentStatusHistory;
import com.cartati.acquirer.dto.CreatePaymentRequest;
import com.cartati.acquirer.exception.PaymentNotFoundException;
import com.cartati.acquirer.repository.OutboxEventRepository;
import com.cartati.acquirer.repository.PaymentRepository;
import com.cartati.acquirer.repository.PaymentStatusHistoryRepository;
import com.cartati.common.card.PanMasking;
import com.cartati.common.money.Money;
import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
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

    private static final String STATUS_CHANGED_EVENT = "transaction.status.changed";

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
    public Payment getById(UUID transactionId) {
        return paymentRepository.findById(transactionId)
                .orElseThrow(() -> new PaymentNotFoundException(transactionId));
    }

    @Transactional
    public Payment createPending(CreatePaymentRequest request, Money amount, Instant now) {
        UUID transactionId = UUID.randomUUID();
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
        paymentRepository.save(payment);

        historyRepository.save(PaymentStatusHistory.record(
                transactionId,
                null,
                TransactionStatus.EN_ATTENTE,
                "Transaction created by acquirer",
                now));

        outboxRepository.save(OutboxEvent.pending(
                transactionId,
                STATUS_CHANGED_EVENT,
                serializeOutboxPayload(payment, amount.currencyCode(), now),
                now));

        return payment;
    }

    @Transactional
    public Payment applyDecision(
            UUID transactionId,
            TransactionStatus targetStatus,
            RefusalCode refusalCode,
            String currency,
            Instant now) {
        Payment payment = paymentRepository.findById(transactionId)
                .orElseThrow(() -> new PaymentNotFoundException(transactionId));

        TransactionStatus previous = payment.getStatus();
        if (previous == targetStatus) {
            return payment;
        }

        payment.applySwitchDecision(targetStatus, refusalCode, now);
        paymentRepository.save(payment);

        String reason = refusalCode != null ? refusalCode.name() : "Switch decision " + targetStatus.name();
        historyRepository.save(PaymentStatusHistory.record(
                transactionId,
                previous,
                targetStatus,
                reason,
                now));

        outboxRepository.save(OutboxEvent.pending(
                transactionId,
                STATUS_CHANGED_EVENT,
                serializeOutboxPayload(payment, currency, now),
                now));

        return payment;
    }

    private String serializeOutboxPayload(Payment payment, String currency, Instant occurredAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", UUID.randomUUID().toString());
        payload.put("transactionId", payment.getTransactionId().toString());
        payload.put("merchantId", payment.getMerchantId().toString());
        payload.put("amountMinor", payment.getAmountCents());
        payload.put("currency", currency);
        payload.put("status", payment.getStatus().name());
        if (payment.getRefusalCode() != null) {
            payload.put("refusalCode", payment.getRefusalCode().name());
        }
        payload.put("panMasked", payment.getPanMasked());
        payload.put("occurredAt", occurredAt.toString());
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize outbox payload", e);
        }
    }
}
