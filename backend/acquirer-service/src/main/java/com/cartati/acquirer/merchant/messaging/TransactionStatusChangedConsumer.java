package com.cartati.acquirer.merchant.messaging;

import com.cartati.acquirer.merchant.config.MerchantMessagingConfig;
import com.cartati.acquirer.merchant.domain.MerchantTransaction;
import com.cartati.acquirer.merchant.domain.MerchantTransactionChannel;
import com.cartati.acquirer.merchant.domain.MerchantTransactionStatusEvent;
import com.cartati.acquirer.merchant.domain.Terminal;
import com.cartati.acquirer.merchant.dto.TransactionStatusChangedEvent;
import com.cartati.acquirer.merchant.repository.MerchantTransactionRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionStatusEventRepository;
import com.cartati.acquirer.merchant.repository.ProcessedEventRepository;
import com.cartati.acquirer.merchant.repository.TerminalRepository;
import com.cartati.common.status.TransactionStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Feeds the merchant transaction list from transaction.status.changed (CFL-105). */
@Component
public class TransactionStatusChangedConsumer {

    private static final Logger log = LoggerFactory.getLogger(TransactionStatusChangedConsumer.class);

    private final MerchantTransactionRepository transactions;
    private final MerchantTransactionStatusEventRepository statusEvents;
    private final ProcessedEventRepository processedEvents;
    private final TerminalRepository terminals;

    public TransactionStatusChangedConsumer(MerchantTransactionRepository transactions,
                                            MerchantTransactionStatusEventRepository statusEvents,
                                            ProcessedEventRepository processedEvents,
                                            TerminalRepository terminals) {
        this.transactions = transactions;
        this.statusEvents = statusEvents;
        this.processedEvents = processedEvents;
        this.terminals = terminals;
    }

    @RabbitListener(queues = MerchantMessagingConfig.QUEUE)
    @Transactional
    public void onMessage(TransactionStatusChangedEvent event) {
        if (event == null || event.eventId() == null || event.transactionId() == null) {
            throw new AmqpRejectAndDontRequeueException("Missing eventId or transactionId; no projection possible");
        }
        if (!MerchantMessagingConfig.ROUTING_KEY.equals(event.eventType())) {
            throw new AmqpRejectAndDontRequeueException("Unexpected eventType on the merchant queue: " + event.eventType());
        }

        int claimed = processedEvents.claim(event.eventId(), event.eventType());
        if (claimed == 0) {
            log.debug("Duplicate event ignored eventId={} txn={}", event.eventId(), event.transactionId());
            return;
        }

        Optional<MerchantTransaction> existing = transactions.findById(event.transactionId());
        if (existing.isPresent() && event.sequence() <= existing.get().getSequence()) {
            log.debug("Out-of-order event ignored txn={} received={} stored={}",
                    event.transactionId(), event.sequence(), existing.get().getSequence());
            return;
        }

        MerchantTransaction transaction = existing.orElseGet(MerchantTransaction::new);
        boolean created = existing.isEmpty();
        Instant occurredAt = event.occurredAt() != null ? event.occurredAt() : Instant.now();

        transaction.setTransactionId(event.transactionId());
        transaction.setTransactionIdText(event.transactionId().toString());
        transaction.setMerchantId(event.merchantId());
        transaction.setTerminalId(event.terminalId());
        transaction.setReference(reference(event.transactionId()));
        if (created) {
            transaction.setCreatedAt(occurredAt);
        }
        transaction.setUpdatedAt(occurredAt);
        transaction.setStatus(event.status());
        transaction.setPreviousStatus(event.previousStatus() != null ? event.previousStatus().name() : null);
        transaction.setRefusalCode(event.refusalCode());
        // The code comes only with AUTORISEE (event contract): the capture must not erase it.
        if (event.authorizationCode() != null || event.status() != TransactionStatus.CAPTUREE) {
            transaction.setAuthorizationCode(event.authorizationCode());
        }
        transaction.setAmountMinor(event.amountMinor());
        transaction.setCapturedAmountMinor(event.capturedAmountMinor());
        transaction.setCurrency(event.currency());
        transaction.setMaskedPan(event.maskedPan());
        MerchantTransactionChannel channel = channelOf(event.terminalId());
        transaction.setChannel(channel);
        transaction.setTerminalLabel(terminalLabel(event.terminalId(), event.merchantId(), channel));
        transaction.setSequence(event.sequence());

        transactions.save(transaction);
        saveStatusEvent(event, occurredAt);
        log.info("Projected transaction txn={} merchant={} status={} sequence={}",
                event.transactionId(), event.merchantId(), event.status(), event.sequence());
    }

    private void saveStatusEvent(TransactionStatusChangedEvent event, Instant occurredAt) {
        MerchantTransactionStatusEvent history = new MerchantTransactionStatusEvent();
        history.setEventId(event.eventId());
        history.setTransactionId(event.transactionId());
        history.setMerchantId(event.merchantId());
        history.setSequence(event.sequence());
        history.setStatus(event.status());
        history.setPreviousStatus(event.previousStatus() != null ? event.previousStatus().name() : null);
        history.setRefusalCode(event.refusalCode());
        history.setAuthorizationCode(event.authorizationCode());
        history.setCapturedAmountMinor(event.capturedAmountMinor());
        history.setOccurredAt(occurredAt);
        statusEvents.save(history);
    }

    private static String reference(UUID transactionId) {
        return "TX-" + transactionId.toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private static MerchantTransactionChannel channelOf(String terminalId) {
        if (terminalId == null || terminalId.isBlank()) {
            return MerchantTransactionChannel.ECOMMERCE;
        }
        return switch (terminalId) {
            case "ECOMMERCE" -> MerchantTransactionChannel.ECOMMERCE;
            case "WALLET_QR" -> MerchantTransactionChannel.WALLET_QR;
            default -> MerchantTransactionChannel.TERMINAL;
        };
    }

    private String terminalLabel(String terminalId, String merchantId, MerchantTransactionChannel channel) {
        if (terminalId == null || terminalId.isBlank() || channel != MerchantTransactionChannel.TERMINAL) {
            return terminalId;
        }
        try {
            UUID id = UUID.fromString(terminalId);
            return terminals.findById(id)
                    .filter(terminal -> ownedBy(terminal, merchantId))
                    .map(Terminal::getLabel)
                    .orElse(terminalId);
        } catch (IllegalArgumentException e) {
            return terminalId;
        }
    }

    private static boolean ownedBy(Terminal terminal, String merchantId) {
        return merchantId != null && terminal.getMerchant() != null
                && merchantId.equals(terminal.getMerchant().getId().toString());
    }
}
