package com.cartati.acquirer.service;

import com.cartati.acquirer.domain.OutboxEvent;
import com.cartati.acquirer.domain.Payment;
import com.cartati.acquirer.domain.PaymentStatusHistory;
import com.cartati.acquirer.dto.CreatePaymentRequest;
import com.cartati.acquirer.dto.PaymentResponse;
import com.cartati.acquirer.exception.PaymentNotFoundException;
import com.cartati.acquirer.repository.OutboxEventRepository;
import com.cartati.acquirer.repository.PaymentRepository;
import com.cartati.acquirer.repository.PaymentStatusHistoryRepository;
import com.cartati.common.card.PanMasking;
import com.cartati.common.logging.TransactionMdc;
import com.cartati.common.money.Money;
import com.cartati.common.status.TransactionStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private static final String STATUS_CHANGED_EVENT = "transaction.status.changed";

    private final PaymentRepository paymentRepository;
    private final PaymentStatusHistoryRepository historyRepository;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public PaymentService(
            PaymentRepository paymentRepository,
            PaymentStatusHistoryRepository historyRepository,
            OutboxEventRepository outboxRepository,
            ObjectMapper objectMapper) {
        this.paymentRepository = paymentRepository;
        this.historyRepository = historyRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public PaymentResponse createTransaction(CreatePaymentRequest request) {
        Money amount = Money.ofMinor(request.amountMinor(), request.currency());

        Optional<Payment> existing = paymentRepository.findByIdempotencyKey(request.idempotencyKey());
        if (existing.isPresent()) {
            Payment payment = existing.get();
            TransactionMdc.set(payment.getTransactionId());
            log.info("Idempotent replay for payment status={} amount={} {}",
                    payment.getStatus(), payment.amountAsBigDecimal(request.currency()), request.currency());
            return PaymentResponse.from(payment, request.currency());
        }

        UUID transactionId = UUID.randomUUID();
        TransactionMdc.set(transactionId);

        String maskedPan = PanMasking.mask(request.pan());
        String cardBin = maskedPan.substring(0, 6);
        Instant now = Instant.now();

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
                serializeOutboxPayload(payment, request.currency(), now),
                now));

        log.info("Created acquirer transaction status={} amount={} {} pan={}",
                payment.getStatus(), amount.toBigDecimal(), amount.currencyCode(), maskedPan);

        return PaymentResponse.from(payment, request.currency());
    }

    @Transactional(readOnly = true)
    public PaymentResponse getTransaction(UUID transactionId) {
        TransactionMdc.set(transactionId);
        Payment payment = paymentRepository.findById(transactionId)
                .orElseThrow(() -> new PaymentNotFoundException(transactionId));
        log.info("Fetched acquirer transaction status={}", payment.getStatus());
        return PaymentResponse.from(payment, Money.MAD);
    }

    private String serializeOutboxPayload(Payment payment, String currency, Instant occurredAt) {
        Map<String, Object> payload = Map.of(
                "eventId", UUID.randomUUID().toString(),
                "transactionId", payment.getTransactionId().toString(),
                "merchantId", payment.getMerchantId().toString(),
                "amountMinor", payment.getAmountCents(),
                "currency", currency,
                "status", payment.getStatus().name(),
                "panMasked", payment.getPanMasked(),
                "occurredAt", occurredAt.toString());
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize outbox payload", e);
        }
    }
}
