package com.cartati.acquirer.payment;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cartati.acquirer.payment.config.RabbitMqConfig;
import com.cartati.acquirer.payment.messaging.OutboxPublisher;
import com.cartati.acquirer.payment.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "acquirer.outbox.poll-delay-ms=60000",
        "acquirer.polling.enabled=false"
})
@AutoConfigureMockMvc
@Testcontainers
class OutboxRabbitIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection
    static RabbitMQContainer rabbitmq = new RabbitMQContainer("rabbitmq:3.13-management-alpine");

    static final WireMockServer switchStub = new WireMockServer(wireMockConfig().dynamicPort());

    static {
        switchStub.start();
    }

    @AfterAll
    static void stopWireMock() {
        switchStub.stop();
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("switch.base-url", switchStub::baseUrl);
    }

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
    OutboxPublisher outboxPublisher;

    @Autowired
    OutboxEventRepository outboxRepository;

    @Test
    void publishesSchemaCompliantEventsOnEveryTransitionWithoutSensitiveData() throws Exception {
        Queue testQueue = new Queue("test.merchant-service.transaction.status.changed", false, false, false);
        rabbitAdmin.declareExchange(paymentsExchange);
        rabbitAdmin.declareQueue(testQueue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(testQueue)
                .to(paymentsExchange)
                .with(RabbitMqConfig.TRANSACTION_STATUS_CHANGED_ROUTING_KEY));

        switchStub.stubFor(WireMock.post(urlEqualTo("/api/switch/authorizations"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withTransformers("response-template")
                        .withBody("""
                                {
                                  "transactionId": "{{jsonPath request.body '$.transactionId'}}",
                                  "status": "AUTORISEE",
                                  "authorizationCode": "AUTH79",
                                  "maskedPan": "497010******1234",
                                  "respondedAt": "2026-12-15T13:15:00Z"
                                }
                                """)));

        String body = """
                {
                  "idempotencyKey": "idem-%s",
                  "merchantId": "11111111-1111-1111-1111-111111111111",
                  "amountMinor": 3500,
                  "currency": "MAD",
                  "pan": "4970101234561234",
                  "expiry": "09/28",
                  "cvv": "987",
                  "channel": "ECOMMERCE"
                }
                """.formatted(UUID.randomUUID());

        MvcResult res = mockMvc.perform(post("/api/acquirer/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        UUID txId = UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString())
                .get("transactionId").asText());

        outboxPublisher.publishPending();

        Message msg1 = rabbitTemplate.receive(testQueue.getName(), 5000);
        Message msg2 = rabbitTemplate.receive(testQueue.getName(), 5000);
        assertThat(msg1).isNotNull();
        assertThat(msg2).isNotNull();

        String raw1 = new String(msg1.getBody(), StandardCharsets.UTF_8);
        String raw2 = new String(msg2.getBody(), StandardCharsets.UTF_8);
        assertThat(raw1).doesNotContain("4970101234561234");
        assertThat(raw2).doesNotContain("4970101234561234");

        assertThat(msg1.getMessageProperties().getHeaders().get("x-correlation-id"))
                .isEqualTo(txId.toString());

        JsonNode ev1 = objectMapper.readTree(raw1);
        assertThat(ev1.get("eventType").asText()).isEqualTo("transaction.status.changed");
        assertThat(ev1.get("schemaVersion").asText()).isEqualTo("1.0");
        assertThat(ev1.get("occurredAt").asText()).endsWith("Z");
        assertThat(ev1.get("transactionId").asText()).isEqualTo(txId.toString());
        assertThat(ev1.get("sequence").asLong()).isEqualTo(0L);
        assertThat(ev1.get("terminalId").asText()).isEqualTo("ECOMMERCE");
        assertThat(ev1.get("previousStatus").isNull()).isTrue();
        assertThat(ev1.get("status").asText()).isEqualTo("EN_ATTENTE");
        assertThat(ev1.get("amountMinor").asLong()).isEqualTo(3500L);
        assertThat(ev1.get("capturedAmountMinor").asLong()).isEqualTo(0L);
        assertThat(ev1.get("currency").asText()).isEqualTo("MAD");
        assertThat(ev1.get("maskedPan").asText()).isEqualTo("497010******1234");

        JsonNode ev2 = objectMapper.readTree(raw2);
        assertThat(ev2.get("sequence").asLong()).isEqualTo(1L);
        assertThat(ev2.get("previousStatus").asText()).isEqualTo("EN_ATTENTE");
        assertThat(ev2.get("status").asText()).isEqualTo("AUTORISEE");
        assertThat(ev2.get("authorizationCode").asText()).isEqualTo("AUTH79");

        assertThat(outboxRepository.findTop50ByPublishedAtIsNullOrderByCreatedAtAsc()).isEmpty();
    }
}
