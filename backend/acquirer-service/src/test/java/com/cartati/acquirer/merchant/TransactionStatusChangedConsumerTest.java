package com.cartati.acquirer.merchant;

import com.cartati.acquirer.merchant.domain.MerchantTransaction;
import com.cartati.acquirer.merchant.domain.MerchantTransactionChannel;
import com.cartati.acquirer.merchant.domain.MerchantTransactionStatusEvent;
import com.cartati.acquirer.merchant.dto.TransactionStatusChangedEvent;
import com.cartati.acquirer.merchant.messaging.MerchantTransactionProjectionService;
import com.cartati.acquirer.merchant.repository.MerchantTransactionRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionStatusEventRepository;
import com.cartati.acquirer.merchant.repository.ProcessedEventRepository;
import com.cartati.acquirer.merchant.repository.TerminalRepository;
import com.cartati.common.status.TransactionStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransactionStatusChangedConsumerTest {

    @Mock
    private MerchantTransactionRepository transactions;
    @Mock
    private MerchantTransactionStatusEventRepository statusEvents;
    @Mock
    private ProcessedEventRepository processedEvents;
    @Mock
    private TerminalRepository terminals;
    @InjectMocks
    private MerchantTransactionProjectionService projectionService;

    @Test
    void createsProjectionFromFirstEvent() {
        UUID txId = UUID.fromString("7d9f1c2a-4b3e-4c5d-9e8f-0a1b2c3d4e5f");
        Instant at = Instant.parse("2026-12-18T10:00:00Z");
        when(processedEvents.claim(any(), any())).thenReturn(1);
        when(statusEvents.findByTransactionIdOrderBySequenceAsc(txId)).thenReturn(List.of());
        when(transactions.findByIdForUpdate(txId)).thenReturn(Optional.empty());

        projectionService.project(event(txId, 0, null, TransactionStatus.EN_ATTENTE, at));

        ArgumentCaptor<MerchantTransaction> saved = ArgumentCaptor.forClass(MerchantTransaction.class);
        verify(transactions).save(saved.capture());
        MerchantTransaction projection = saved.getValue();
        assertThat(projection.getTransactionId()).isEqualTo(txId);
        assertThat(projection.getTransactionIdText()).isEqualTo(txId.toString());
        assertThat(projection.getReference()).isEqualTo("TX-7D9F1C2A");
        assertThat(projection.getMerchantId()).isEqualTo("M-001");
        assertThat(projection.getStatus()).isEqualTo(TransactionStatus.EN_ATTENTE);
        assertThat(projection.getCreatedAt()).isEqualTo(at);
        assertThat(projection.getSequence()).isZero();
        assertThat(projection.getChannel()).isEqualTo(MerchantTransactionChannel.ECOMMERCE);
        assertThat(projection.getMaskedPan()).isEqualTo("497010******1234");

        ArgumentCaptor<MerchantTransactionStatusEvent> savedEvent =
                ArgumentCaptor.forClass(MerchantTransactionStatusEvent.class);
        verify(statusEvents).save(savedEvent.capture());
        assertThat(savedEvent.getValue().getTransactionId()).isEqualTo(txId);
        assertThat(savedEvent.getValue().getMerchantId()).isEqualTo("M-001");
        assertThat(savedEvent.getValue().getStatus()).isEqualTo(TransactionStatus.EN_ATTENTE);
        assertThat(savedEvent.getValue().getOccurredAt()).isEqualTo(at);
    }

    @Test
    void ignoresRedeliveredEvent() {
        UUID txId = UUID.randomUUID();
        when(processedEvents.claim(any(), any())).thenReturn(0);

        projectionService.project(event(txId, 0, null, TransactionStatus.EN_ATTENTE, Instant.now()));

        verify(transactions, never()).findByIdForUpdate(any());
        verify(transactions, never()).save(any());
        verify(statusEvents, never()).save(any());
    }

    @Test
    void keepsLatestDecisionWhenAnOlderEventArrivesLate() {
        UUID txId = UUID.randomUUID();
        Instant at = Instant.parse("2026-12-18T10:00:10Z");
        MerchantTransactionStatusEvent stored =
                statusEvent(txId, 5, at.minusSeconds(1), TransactionStatus.AUTORISEE);
        MerchantTransaction projection = new MerchantTransaction();
        projection.setSequence(5);
        when(processedEvents.claim(any(), any())).thenReturn(1);
        when(statusEvents.findByTransactionIdOrderBySequenceAsc(txId)).thenReturn(List.of(stored));
        when(transactions.findByIdForUpdate(txId)).thenReturn(Optional.of(projection));

        projectionService.project(event(txId, 3, TransactionStatus.EN_ATTENTE,
                TransactionStatus.REFUSEE, at));

        // Late events are still kept in the timeline, but never overwrite a newer decision.
        ArgumentCaptor<MerchantTransactionStatusEvent> savedEvent =
                ArgumentCaptor.forClass(MerchantTransactionStatusEvent.class);
        verify(statusEvents).save(savedEvent.capture());
        assertThat(savedEvent.getValue().getSequence()).isEqualTo(3);

        ArgumentCaptor<MerchantTransaction> saved = ArgumentCaptor.forClass(MerchantTransaction.class);
        verify(transactions).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(TransactionStatus.AUTORISEE);
        assertThat(saved.getValue().getSequence()).isEqualTo(5);
        assertThat(saved.getValue().getUpdatedAt()).isEqualTo(stored.getOccurredAt());
    }

    private static MerchantTransactionStatusEvent statusEvent(UUID txId, long sequence, Instant at,
                                                              TransactionStatus status) {
        MerchantTransactionStatusEvent stored = new MerchantTransactionStatusEvent();
        stored.setEventId(UUID.randomUUID());
        stored.setTransactionId(txId);
        stored.setMerchantId("M-001");
        stored.setSequence(sequence);
        stored.setStatus(status);
        stored.setOccurredAt(at);
        return stored;
    }

    private static TransactionStatusChangedEvent event(UUID txId, long sequence,
                                                       TransactionStatus previous,
                                                       TransactionStatus status, Instant at) {
        return new TransactionStatusChangedEvent(
                UUID.randomUUID(), "transaction.status.changed", "1.0", at,
                txId, sequence, "M-001", "ECOMMERCE", previous, status,
                null, null, 3500L, 0L, "MAD", "497010******1234");
    }
}
