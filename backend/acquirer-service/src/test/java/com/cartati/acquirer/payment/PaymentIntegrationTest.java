package com.cartati.acquirer.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.cartati.acquirer.payment.domain.Payment;
import com.cartati.acquirer.payment.repository.OutboxEventRepository;
import com.cartati.acquirer.payment.repository.PaymentRepository;
import com.cartati.acquirer.payment.repository.PaymentStatusHistoryRepository;
import com.cartati.acquirer.payment.service.PaymentService;
import com.cartati.common.logging.TransactionMdc;
import com.cartati.common.status.TransactionStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "switch.base-url=http://localhost:19999",
        "acquirer.outbox.enabled=false",
        "acquirer.polling.enabled=false"
})
@AutoConfigureMockMvc
@Testcontainers
class PaymentIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    PaymentRepository paymentRepository;

    @Autowired
    PaymentStatusHistoryRepository historyRepository;

    @Autowired
    OutboxEventRepository outboxRepository;

    @Test
    void createsTransactionWithUuidMdcMoneyAndInitialStatusEnAttente() throws Exception {
        Logger serviceLogger = (Logger) LoggerFactory.getLogger(PaymentService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        serviceLogger.addAppender(appender);

        try {
            String idemKey = "idem-" + UUID.randomUUID();
            String body = """
                    {
                      "idempotencyKey": "%s",
                      "merchantId": "11111111-1111-1111-1111-111111111111",
                      "amountMinor": 1250,
                      "currency": "MAD",
                      "pan": "4970101234561234",
                      "expiry": "09/28",
                      "cvv": "123",
                      "channel": "ECOMMERCE"
                    }
                    """.formatted(idemKey);

            MvcResult result = mockMvc.perform(post("/api/acquirer/payments")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.transactionId").isNotEmpty())
                    .andExpect(jsonPath("$.status").value("EN_ATTENTE"))
                    .andExpect(jsonPath("$.amountMinor").value(1250))
                    .andExpect(jsonPath("$.maskedPan").value("497010******1234"))
                    .andReturn();

            JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
            UUID transactionId = UUID.fromString(json.get("transactionId").asText());

            // Verify DB state and Money (cents <-> BigDecimal)
            Payment saved = paymentRepository.findById(transactionId).orElseThrow();
            assertThat(saved.getStatus()).isEqualTo(TransactionStatus.EN_ATTENTE);
            assertThat(saved.getAmountCents()).isEqualTo(1250L);
            assertThat(saved.amountAsBigDecimal("MAD")).isEqualByComparingTo(new BigDecimal("12.50"));
            assertThat(saved.getCardBin()).isEqualTo("497010");
            assertThat(saved.getPanMasked()).isEqualTo("497010******1234");

            assertThat(historyRepository.findByTransactionIdOrderByCreatedAtAsc(transactionId))
                    .hasSize(1)
                    .allSatisfy(h -> assertThat(h.getToStatus()).isEqualTo(TransactionStatus.EN_ATTENTE));

            assertThat(outboxRepository.findAll())
                    .anySatisfy(e -> {
                        assertThat(e.getAggregateId()).isEqualTo(transactionId);
                        assertThat(e.getEventType()).isEqualTo("transaction.status.changed");
                        assertThat(e.getPayload()).doesNotContain("4970101234561234");
                    });

            // Verify MDC contains transactionId on every service log and no sensitive data leaked
            assertThat(appender.list).isNotEmpty();
            assertThat(appender.list).allSatisfy(event -> {
                assertThat(event.getMDCPropertyMap().get(TransactionMdc.KEY))
                        .isEqualTo(transactionId.toString());
                assertThat(event.getFormattedMessage()).doesNotContain("4970101234561234");
            });

            // MDC cleaned up by TransactionIdMdcFilter after HTTP request
            assertThat(TransactionMdc.current()).isNull();

            // Verify idempotency: same idempotencyKey returns same transactionId
            mockMvc.perform(post("/api/acquirer/payments")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.transactionId").value(transactionId.toString()));

            // Verify GET by transactionId
            mockMvc.perform(get("/api/acquirer/payments/" + transactionId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.transactionId").value(transactionId.toString()))
                    .andExpect(jsonPath("$.status").value("EN_ATTENTE"));
        } finally {
            serviceLogger.detachAppender(appender);
        }
    }

    @Test
    void rejectsInvalidTeamCVirtualCardValidityWith400() throws Exception {
        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 1250,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "30/02 03:45",
                  "cvv": "123",
                  "channel": "ECOMMERCE"
                }
                """.formatted(UUID.randomUUID());

        mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.detail").value("Expiry is not a valid date"));
    }

    @Test
    void returns404ProblemWhenTransactionUnknown() throws Exception {
        mockMvc.perform(get("/api/acquirer/payments/" + UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}
