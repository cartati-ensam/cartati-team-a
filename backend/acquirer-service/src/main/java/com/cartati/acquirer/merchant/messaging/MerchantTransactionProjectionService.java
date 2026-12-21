package com.cartati.acquirer.merchant.messaging;

import com.cartati.acquirer.merchant.domain.MerchantTransaction;
import com.cartati.acquirer.merchant.domain.MerchantTransactionChannel;
import com.cartati.acquirer.merchant.domain.MerchantTransactionStatusEvent;
import com.cartati.acquirer.merchant.domain.Terminal;
import com.cartati.acquirer.merchant.dto.TransactionStatusChangedEvent;
import com.cartati.acquirer.merchant.repository.MerchantTransactionRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionStatusEventRepository;
import com.cartati.acquirer.merchant.repository.ProcessedEventRepository;
import com.cartati.acquirer.merchant.repository.TerminalRepository;
import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Applies merchant projections in one transaction: the idempotency claim, the local status timeline
 * and the list projection must all commit together. A plain {@code @Transactional @RabbitListener}
 * method is invoked on the target bean by Spring AMQP, so it cannot be relied on for this boundary.
 */
@Service
public class MerchantTransactionProjectionService {

    private static final Logger log = LoggerFactory.getLogger(MerchantTransactionProjectionService.class);

    private final MerchantTransactionRepository transactions;
    private final MerchantTransactionStatusEventRepository statusEvents;
    private final ProcessedEventRepository processedEvents;
    private final TerminalRepository terminals;

    public MerchantTransactionProjectionService(MerchantTransactionRepository transactions,
                                                MerchantTransactionStatusEventRepository statusEvents,
                                                ProcessedEventRepository processedEvents,
                                                TerminalRepository terminals) {
        this.transactions = transactions;
        this.statusEvents = statusEvents;
        this.processedEvents = processedEvents;
        this.terminals = terminals;
    }

    @Transactional
    public void project(TransactionStatusChangedEvent event) {
        int claimed = processedEvents.claim(event.eventId(), event.eventType());
        if (claimed == 0) {
            log.debug("Duplicate event ignored eventId={} txn={}", event.eventId(), event.transactionId());
            return;
        }

        Instant occurredAt = event.occurredAt() != null ? event.occurredAt() : Instant.now();

        // The merchant-local timeline is the source of truth: keep every accepted event, even when
        // it arrives after a newer one. The projection always reflects the highest sequence seen.
        List<MerchantTransactionStatusEvent> stored =
                statusEvents.findByTransactionIdOrderBySequenceAsc(event.transactionId());
        MerchantTransactionStatusEvent latestStored = stored.isEmpty() ? null : stored.get(stored.size() - 1);
        boolean incomingIsLatest = latestStored == null || event.sequence() > latestStored.getSequence();
        if (!incomingIsLatest) {
            log.debug("Late event kept in timeline but not applied txn={} received={} latest={}",
                    event.transactionId(), event.sequence(), latestStored.getSequence());
        }
        saveStatusEvent(event, occurredAt);

        Optional<MerchantTransaction> existing = transactions.findByIdForUpdate(event.transactionId());
        MerchantTransaction transaction = existing.orElseGet(MerchantTransaction::new);
        boolean created = existing.isEmpty();

        transaction.setTransactionId(event.transactionId());
        transaction.setTransactionIdText(event.transactionId().toString());
        transaction.setMerchantId(event.merchantId());
        transaction.setTerminalId(event.terminalId());
        transaction.setReference(reference(event.transactionId()));
        if (created) {
            transaction.setCreatedAt(occurredAt);
        }
        transaction.setAmountMinor(event.amountMinor());
        transaction.setCurrency(event.currency());
        transaction.setMaskedPan(event.maskedPan());
        MerchantTransactionChannel channel = channelOf(event.terminalId());
        transaction.setChannel(channel);
        transaction.setTerminalLabel(terminalLabel(event.terminalId(), event.merchantId(), channel));

        if (incomingIsLatest) {
            applyDecision(transaction, event.status(),
                    event.previousStatus() != null ? event.previousStatus().name() : null,
                    event.refusalCode(), event.authorizationCode(), event.capturedAmountMinor(),
                    event.sequence(), occurredAt);
        } else {
            applyDecision(transaction, latestStored.getStatus(), latestStored.getPreviousStatus(),
                    latestStored.getRefusalCode(), latestStored.getAuthorizationCode(),
                    latestStored.getCapturedAmountMinor(), latestStored.getSequence(),
                    latestStored.getOccurredAt());
        }

        transactions.save(transaction);
        log.info("Projected transaction txn={} merchant={} status={} sequence={}",
                event.transactionId(), event.merchantId(), transaction.getStatus(), transaction.getSequence());
    }

    private static void applyDecision(MerchantTransaction transaction, TransactionStatus status,
                                      String previousStatus, RefusalCode refusalCode, String authorizationCode,
                                      long capturedAmountMinor, long sequence, Instant occurredAt) {
        transaction.setStatus(status);
        transaction.setPreviousStatus(previousStatus);
        transaction.setRefusalCode(refusalCode);
        transaction.setAuthorizationCode(authorizationCode);
        transaction.setCapturedAmountMinor(capturedAmountMinor);
        transaction.setSequence(sequence);
        transaction.setUpdatedAt(occurredAt);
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
