package com.cartati.acquirer.merchant;

import com.cartati.acquirer.merchant.config.MerchantMessagingConfig;
import com.cartati.acquirer.merchant.dto.TransactionStatusChangedEvent;
import com.cartati.acquirer.merchant.repository.MerchantTransactionRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionStatusEventRepository;
import com.cartati.acquirer.merchant.repository.ProcessedEventRepository;
import com.cartati.common.status.TransactionStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** CFL-105: the list follows the events, filters work, and ownership comes from X-User-Id. */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "acquirer.outbox.enabled=false",   // this test publishes events itself
        "acquirer.polling.enabled=false",
        "acquirer.merchant.listener.auto-startup=true"
})
@AutoConfigureMockMvc
@Testcontainers
// Close the context (and its RabbitMQ listener) once this test is done: the container is
// stopped afterwards and a cached listener would keep retrying a dead broker port.
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class MerchantTransactionIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection
    static RabbitMQContainer rabbitmq = new RabbitMQContainer("rabbitmq:3.13-management-alpine");

    @Autowired
    MockMvc mockMvc;
    @Autowired
    ObjectMapper objectMapper;
    @Autowired
    RabbitAdmin rabbitAdmin;
    @Autowired
    RabbitTemplate rabbitTemplate;
    @Autowired
    TopicExchange paymentsExchange;
    @Autowired
    Queue merchantTransactionStatusQueue;
    @Autowired
    MerchantTransactionRepository transactionRepository;
    @Autowired
    MerchantTransactionStatusEventRepository statusEventRepository;
    @Autowired
    ProcessedEventRepository processedEventRepository;

    @BeforeEach
    void declareQueueAndBinding() {
        rabbitAdmin.declareExchange(paymentsExchange);
        rabbitAdmin.declareQueue(merchantTransactionStatusQueue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(merchantTransactionStatusQueue)
                .to(paymentsExchange)
                .with(MerchantMessagingConfig.ROUTING_KEY));
    }

    @Test
    void listFollowsEventsAndHonoursFilters() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID merchantId = createMerchant(userId, "RC-LIST-" + userId);
        UUID txId = UUID.randomUUID();
        Instant first = Instant.parse("2026-12-18T10:00:00Z");
        Instant second = Instant.parse("2026-12-18T10:00:05Z");

        publish(UUID.randomUUID(), txId, merchantId.toString(), 0, null, TransactionStatus.EN_ATTENTE, first);
        publish(UUID.randomUUID(), txId, merchantId.toString(), 1, TransactionStatus.EN_ATTENTE,
                TransactionStatus.AUTORISEE, second);
        // RabbitMQ can redeliver an older event: it must not overwrite the newer status.
        publish(UUID.randomUUID(), txId, merchantId.toString(), 0, null, TransactionStatus.EN_ATTENTE, first);

        String expectedRef = "TX-" + txId.toString().replace("-", "").substring(0, 8).toUpperCase();

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                mockMvc.perform(get("/api/merchants/{id}/transactions", merchantId)
                                .header("X-User-Id", userId))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.totalElements", is(1)))
                        .andExpect(jsonPath("$.content[0].transactionId", is(txId.toString())))
                        .andExpect(jsonPath("$.content[0].reference", is(expectedRef)))
                        .andExpect(jsonPath("$.content[0].status", is("AUTORISEE")))
                        .andExpect(jsonPath("$.content[0].maskedPan", is("497010******1234")))
                        .andExpect(jsonPath("$.content[0].channel", is("ECOMMERCE")))
                        .andExpect(jsonPath("$.number", is(0)))
                        .andExpect(jsonPath("$.size", is(12))));

        mockMvc.perform(get("/api/merchants/{id}/transactions", merchantId)
                        .header("X-User-Id", userId)
                        .param("status", "EN_ATTENTE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(0)));

        mockMvc.perform(get("/api/merchants/{id}/transactions", merchantId)
                        .header("X-User-Id", userId)
                        .param("status", "AUTORISEE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)));

        mockMvc.perform(get("/api/merchants/{id}/transactions", merchantId)
                        .header("X-User-Id", userId)
                        .param("q", expectedRef))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)));

        mockMvc.perform(get("/api/merchants/{id}/transactions", merchantId)
                        .header("X-User-Id", userId)
                        .param("q", txId.toString().substring(0, 10)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)));

        mockMvc.perform(get("/api/merchants/{id}/transactions", merchantId)
                        .header("X-User-Id", userId)
                        .param("from", "2026-12-18T10:00:06Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(0)));

        mockMvc.perform(get("/api/merchants/{id}/transactions", merchantId)
                        .header("X-User-Id", userId)
                        .param("to", "2026-12-18T10:00:05Z")
                        .param("minMinor", "3500")
                        .param("maxMinor", "3500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)));

        assertThat(transactionRepository.count()).isEqualTo(1L);
        assertThat(processedEventRepository.count()).isEqualTo(3L);
        // The late event is kept in the merchant timeline (audit), but the projection above stays AUTORISEE.
        assertThat(statusEventRepository.findByTransactionIdOrderBySequenceAsc(txId)).hasSize(3)
                .extracting("status")
                .containsExactly(TransactionStatus.EN_ATTENTE, TransactionStatus.EN_ATTENTE,
                        TransactionStatus.AUTORISEE);
    }

    @Test
    void meAndOwnershipRulesUseXUserId() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        UUID merchantId = createMerchant(userId, "RC-ME-" + userId);
        UUID otherMerchantId = createMerchant(otherUserId, "RC-ME2-" + userId);

        mockMvc.perform(get("/api/merchants/me").header("X-User-Id", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(merchantId.toString())))
                .andExpect(jsonPath("$.ownerUserId", is(userId.toString())));

        mockMvc.perform(get("/api/merchants/me").header("X-User-Id", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NOT_FOUND")));

        mockMvc.perform(get("/api/merchants/{id}/transactions", merchantId)
                        .header("X-User-Id", otherUserId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));

        mockMvc.perform(get("/api/merchants/{id}/transactions", otherMerchantId)
                        .header("X-User-Id", userId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("FORBIDDEN")));

        mockMvc.perform(get("/api/merchants/{id}/transactions", merchantId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("UNAUTHENTICATED")));
    }

    private UUID createMerchant(UUID ownerUserId, String legalId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/merchants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Cafe Test","legalId":"%s","status":"ACTIVE","ownerUserId":"%s"}
                                """.formatted(legalId, ownerUserId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(body.get("id").asText());
    }

    private void publish(UUID eventId, UUID txId, String merchantId, long sequence,
                         TransactionStatus previousStatus, TransactionStatus status, Instant occurredAt) {
        rabbitTemplate.convertAndSend("payments", MerchantMessagingConfig.ROUTING_KEY,
                new TransactionStatusChangedEvent(
                        eventId, MerchantMessagingConfig.ROUTING_KEY, "1.0", occurredAt,
                        txId, sequence, merchantId, "ECOMMERCE", previousStatus, status,
                        null, null, 3500L, 0L, "MAD", "497010******1234"));
    }
}
