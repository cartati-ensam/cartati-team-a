package com.cartati.acquirer.merchant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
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

import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "acquirer.outbox.enabled=false"   // same app as the payment module now: no RabbitMQ in this test
})
@AutoConfigureMockMvc
@Testcontainers
class MerchantTerminalApiTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void merchantNameGivesTheNameOnly() throws Exception {
        UUID merchantId = createMerchant("Librairie Atlas", "RC-900", "ACTIVE");

        mockMvc.perform(get("/api/acquirer/merchants/{id}/name", merchantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(merchantId.toString())))
                .andExpect(jsonPath("$.name", is("Librairie Atlas")))
                .andExpect(jsonPath("$.legalId").doesNotExist())
                .andExpect(jsonPath("$.ownerUserId").doesNotExist());

        mockMvc.perform(get("/api/acquirer/merchants/{id}/name", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    void merchantCrudAndTerminalAttachmentFlow() throws Exception {
        UUID merchantId = createMerchant("Cafe Atlas", "RC-100", "ACTIVE");
        UUID otherMerchantId = createMerchant("Cafe Medina", "RC-200", "ACTIVE");

        mockMvc.perform(get("/api/merchants/{id}", merchantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name", is("Cafe Atlas")))
                .andExpect(jsonPath("$.legalId", is("RC-100")))
                .andExpect(jsonPath("$.status", is("ACTIVE")));

        mockMvc.perform(put("/api/merchants/{id}", merchantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Cafe Atlas Plus","legalId":"RC-100","status":"SUSPENDED","ownerUserId":null}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name", is("Cafe Atlas Plus")))
                .andExpect(jsonPath("$.status", is("SUSPENDED")));

        MvcResult terminalResult = mockMvc.perform(post("/api/merchants/{merchantId}/terminals", merchantId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"label":"Front Desk","type":"CARD","status":"ACTIVE"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.merchantId", is(merchantId.toString())))
                .andExpect(jsonPath("$.type", is("CARD")))
                .andReturn();

        UUID terminalId = UUID.fromString(read(terminalResult).get("id").asText());

        mockMvc.perform(get("/api/merchants/{merchantId}/terminals", merchantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id", is(terminalId.toString())));

        mockMvc.perform(put("/api/terminals/{terminalId}", terminalId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"label":"Front Desk QR","type":"QR","status":"ACTIVE"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label", is("Front Desk QR")))
                .andExpect(jsonPath("$.type", is("QR")));

        mockMvc.perform(put("/api/terminals/{terminalId}/merchant", terminalId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"merchantId\":\"" + otherMerchantId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantId", is(otherMerchantId.toString())));

        mockMvc.perform(get("/api/merchants/{merchantId}/terminals", merchantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/merchants/{merchantId}/terminals", otherMerchantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id", is(terminalId.toString())));

        mockMvc.perform(delete("/api/terminals/{terminalId}", terminalId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/terminals/{terminalId}", terminalId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code", is("NOT_FOUND")));

        mockMvc.perform(delete("/api/merchants/{merchantId}", otherMerchantId))
                .andExpect(status().isNoContent());
    }

    @Test
    void duplicateLegalIdReturnsConflict() throws Exception {
        createMerchant("Shop One", "RC-DUP", "ACTIVE");

        mockMvc.perform(post("/api/merchants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Shop Two","legalId":"RC-DUP","status":"ACTIVE"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("MERCHANT_LEGAL_ID_CONFLICT")));
    }

    private UUID createMerchant(String name, String legalId, String status) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/merchants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","legalId":"%s","status":"%s"}
                                """.formatted(name, legalId, status)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(read(result).get("id").asText());
    }

    private JsonNode read(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
