package com.cartati.acquirer.merchant;

import com.cartati.acquirer.merchant.domain.MerchantRefund;
import com.cartati.acquirer.merchant.domain.MerchantTransaction;
import com.cartati.acquirer.merchant.domain.MerchantTransactionChannel;
import com.cartati.acquirer.merchant.domain.MerchantTransactionStatusEvent;
import com.cartati.acquirer.merchant.domain.Terminal;
import com.cartati.acquirer.merchant.domain.TerminalStatus;
import com.cartati.acquirer.merchant.domain.TerminalType;
import com.cartati.acquirer.merchant.repository.MerchantRefundRepository;
import com.cartati.acquirer.merchant.repository.MerchantRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionStatusEventRepository;
import com.cartati.acquirer.merchant.repository.TerminalRepository;
import com.cartati.common.status.TransactionStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** MER-03, MER-05 and MER-06: local-day aggregates, ownership and response shapes. */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "acquirer.outbox.enabled=false",
        "acquirer.polling.enabled=false",
        "acquirer.merchant.listener.auto-startup=false"
})
@AutoConfigureMockMvc
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class MerchantReportingIntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired MerchantRepository merchantRepository;
    @Autowired MerchantTransactionRepository transactionRepository;
    @Autowired MerchantTransactionStatusEventRepository statusEventRepository;
    @Autowired MerchantRefundRepository refundRepository;
    @Autowired TerminalRepository terminalRepository;

    @Test
    void detailStatementAndDashboardUseMerchantLocalData() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID otherOwner = UUID.randomUUID();
        UUID merchantId = createMerchant(owner, "RC-REPORT-" + owner);
        UUID otherMerchantId = createMerchant(otherOwner, "RC-REPORT2-" + owner);
        LocalDate today = LocalDate.now(ZONE);
        Instant noon = today.atTime(12, 0).atZone(ZONE).toInstant();

        UUID capturedTx = UUID.randomUUID();
        saveTransaction(capturedTx, merchantId, 10_000L, 10_000L, TransactionStatus.CAPTUREE,
                noon.minusSeconds(30), "AUTH123");
        saveStatusEvent(UUID.randomUUID(), capturedTx, merchantId, 0,
                TransactionStatus.EN_ATTENTE, 0L, noon.minusSeconds(30));
        saveStatusEvent(UUID.randomUUID(), capturedTx, merchantId, 1,
                TransactionStatus.AUTORISEE, 0L, noon.minusSeconds(10));
        saveStatusEvent(UUID.randomUUID(), capturedTx, merchantId, 2,
                TransactionStatus.CAPTUREE, 10_000L, noon);

        UUID refusedTx = UUID.randomUUID();
        saveTransaction(refusedTx, merchantId, 3_500L, 0L, TransactionStatus.REFUSEE,
                noon.plusSeconds(5), null);
        saveStatusEvent(UUID.randomUUID(), refusedTx, merchantId, 0,
                TransactionStatus.EN_ATTENTE, 0L, noon.plusSeconds(5));
        saveStatusEvent(UUID.randomUUID(), refusedTx, merchantId, 1,
                TransactionStatus.REFUSEE, 0L, noon.plusSeconds(6));

        UUID weekAgoTx = UUID.randomUUID();
        Instant weekAgo = today.minusDays(7).atTime(12, 0).atZone(ZONE).toInstant();
        saveTransaction(weekAgoTx, merchantId, 5_000L, 5_000L, TransactionStatus.CAPTUREE, weekAgo, null);
        saveStatusEvent(UUID.randomUUID(), weekAgoTx, merchantId, 0,
                TransactionStatus.CAPTUREE, 5_000L, weekAgo);

        UUID refundId = UUID.randomUUID();
        saveRefund(refundId, capturedTx, merchantId, 2_000L, noon.plusSeconds(20));

        saveTerminal(merchantId, TerminalStatus.ACTIVE);
        saveTerminal(merchantId, TerminalStatus.BLOCKED);

        // MER-03
        mockMvc.perform(get("/api/merchants/{m}/transactions/{t}", merchantId, capturedTx)
                        .header("X-User-Id", owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionId").value(capturedTx.toString()))
                .andExpect(jsonPath("$.authorizationCode").value("AUTH123"))
                .andExpect(jsonPath("$.capturedMinor").value(10_000))
                .andExpect(jsonPath("$.refundedMinor").value(2_000))
                .andExpect(jsonPath("$.timeline.length()").value(4))
                .andExpect(jsonPath("$.timeline[0].status").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.timeline[3].status").value("CAPTUREE"))
                .andExpect(jsonPath("$.timeline[3].detail").value(startsWith("Remboursement partiel RF-")))
                .andExpect(jsonPath("$.refunds.length()").value(1))
                .andExpect(jsonPath("$.refunds[0].refundId").value(refundId.toString()))
                .andExpect(jsonPath("$.refunds[0].status").value("REMBOURSEE"))
                .andExpect(jsonPath("$.refunds[0].type").value("PARTIEL"));

        mockMvc.perform(get("/api/merchants/{m}/transactions/{t}", merchantId, capturedTx)
                        .header("X-User-Id", otherOwner))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/merchants/{m}/transactions/{t}", otherMerchantId, capturedTx)
                        .header("X-User-Id", owner))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/merchants/{m}/transactions/{t}", merchantId, UUID.randomUUID())
                        .header("X-User-Id", owner))
                .andExpect(status().isNotFound());

        // MER-05
        mockMvc.perform(get("/api/merchants/{m}/statements", merchantId)
                        .header("X-User-Id", owner)
                        .param("date", today.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(today.toString()))
                .andExpect(jsonPath("$.capturedMinor").value(10_000))
                .andExpect(jsonPath("$.capturedCount").value(1))
                .andExpect(jsonPath("$.refundedMinor").value(2_000))
                .andExpect(jsonPath("$.refundedCount").value(1))
                .andExpect(jsonPath("$.netMinor").value(8_000))
                .andExpect(jsonPath("$.lines.length()").value(3))
                .andExpect(jsonPath("$.lines[0].at").exists())
                .andExpect(jsonPath("$.lines[0].time").exists());

        mockMvc.perform(get("/api/merchants/{m}/statements", merchantId)
                        .header("X-User-Id", owner)
                        .param("date", "not-a-date"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // MER-06
        mockMvc.perform(get("/api/merchants/{m}/dashboard", merchantId)
                        .header("X-User-Id", owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revenueTodayMinor").value(10_000))
                .andExpect(jsonPath("$.revenueTrendPct").value(100))
                .andExpect(jsonPath("$.transactionsToday").value(2))
                .andExpect(jsonPath("$.pendingToday").value(0))
                .andExpect(jsonPath("$.acceptanceRatePct").value(50.0))
                .andExpect(jsonPath("$.refundsTodayMinor").value(2_000))
                .andExpect(jsonPath("$.refundsTodayCount").value(1))
                .andExpect(jsonPath("$.activeTerminals").value(1))
                .andExpect(jsonPath("$.last7Days.length()").value(7))
                .andExpect(jsonPath("$.last7Days[6].amountMinor").value(10_000))
                .andExpect(jsonPath("$.latest.length()").value(3));

        mockMvc.perform(get("/api/merchants/{m}/dashboard", merchantId))
                .andExpect(status().isUnauthorized());

        assertThat(statusEventRepository.count()).isEqualTo(6L);
    }

    private UUID createMerchant(UUID ownerUserId, String legalId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/merchants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Cafe Report","legalId":"%s","status":"ACTIVE","ownerUserId":"%s"}
                                """.formatted(legalId, ownerUserId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(body.get("id").asText());
    }

    private void saveTransaction(UUID txId, UUID merchantId, long amountMinor, long capturedMinor,
                                 TransactionStatus status, Instant createdAt, String authorizationCode) {
        MerchantTransaction tx = new MerchantTransaction();
        tx.setTransactionId(txId);
        tx.setTransactionIdText(txId.toString());
        tx.setMerchantId(merchantId.toString());
        tx.setTerminalId("ECOMMERCE");
        tx.setReference(reference(txId, "TX"));
        tx.setCreatedAt(createdAt);
        tx.setUpdatedAt(createdAt);
        tx.setStatus(status);
        tx.setAuthorizationCode(authorizationCode);
        tx.setAmountMinor(amountMinor);
        tx.setCapturedAmountMinor(capturedMinor);
        tx.setCurrency("MAD");
        tx.setMaskedPan("497010******1234");
        tx.setChannel(MerchantTransactionChannel.ECOMMERCE);
        tx.setTerminalLabel("ECOMMERCE");
        tx.setSequence(2L);
        transactionRepository.save(tx);
    }

    private void saveStatusEvent(UUID eventId, UUID txId, UUID merchantId, long sequence,
                                 TransactionStatus status, long capturedMinor, Instant occurredAt) {
        MerchantTransactionStatusEvent event = new MerchantTransactionStatusEvent();
        event.setEventId(eventId);
        event.setTransactionId(txId);
        event.setMerchantId(merchantId.toString());
        event.setSequence(sequence);
        event.setStatus(status);
        event.setCapturedAmountMinor(capturedMinor);
        event.setOccurredAt(occurredAt);
        statusEventRepository.save(event);
    }

    private void saveRefund(UUID refundId, UUID txId, UUID merchantId, long amountMinor, Instant createdAt) {
        MerchantRefund refund = new MerchantRefund();
        refund.setRefundId(refundId);
        refund.setTransactionId(txId);
        refund.setMerchantId(merchantId.toString());
        refund.setAmountMinor(amountMinor);
        refund.setCurrency("MAD");
        refund.setStatus("REMBOURSEE");
        refund.setRequestedAt(createdAt);
        refund.setRespondedAt(createdAt);
        refund.setCreatedAt(createdAt);
        refund.setUpdatedAt(createdAt);
        refundRepository.save(refund);
    }

    private void saveTerminal(UUID merchantId, TerminalStatus status) {
        Terminal terminal = new Terminal();
        terminal.setMerchant(merchantRepository.findById(merchantId).orElseThrow());
        terminal.setLabel(status == TerminalStatus.ACTIVE ? "TPE-01" : "TPE-02");
        terminal.setType(TerminalType.CARD);
        terminal.setStatus(status);
        terminalRepository.save(terminal);
    }

    private static String reference(UUID id, String prefix) {
        return prefix + "-" + id.toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
    }
}
