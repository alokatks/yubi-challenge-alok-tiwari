package com.yubi.bondpricing.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BondPricingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private static final String VALID_TERM_SHEET = """
            {
              "id": "API-UST-5Y",
              "faceValue": 1000,
              "couponRate": 0.06,
              "couponFrequency": "SEMI_ANNUAL",
              "issueDate": "2024-01-15",
              "maturityDate": "2029-01-15",
              "dayCountConvention": "ACT_ACT_ICMA",
              "businessDayConvention": "MODIFIED_FOLLOWING",
              "endOfMonth": false,
              "settlementLagDays": 2,
              "currency": "USD"
            }
            """;

    @Test
    void healthAndStaticUiWork() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk());
    }

    @Test
    void priceYieldRiskBatchAndElasticityEndpointsWork() throws Exception {
        mockMvc.perform(post("/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "termSheet": %s,
                                  "settlementDate": "2025-07-15",
                                  "yield": 0.06
                                }
                                """.formatted(VALID_TERM_SHEET)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cleanPrice").value(1000.0))
                .andExpect(jsonPath("$.schedule.length()").value(10));

        mockMvc.perform(post("/yield")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "termSheet": %s,
                                  "settlementDate": "2025-07-15",
                                  "targetPrice": 1000.0,
                                  "cleanPrice": true
                                }
                                """.formatted(VALID_TERM_SHEET)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.yield").value(0.06));

        mockMvc.perform(post("/risk")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "termSheet": %s,
                                  "settlementDate": "2025-07-15",
                                  "yield": 0.06
                                }
                                """.formatted(VALID_TERM_SHEET)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.metrics.macaulayDuration").isNumber())
                .andExpect(jsonPath("$.metrics.yieldElasticityDefined").value(true));

        mockMvc.perform(post("/elasticity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "termSheet": %s,
                                  "settlementDate": "2025-07-15",
                                  "yield": 0.06,
                                  "demandCurve": [
                                    {"price": 64, "quantity": 3375},
                                    {"price": 100, "quantity": 1728},
                                    {"price": 144, "quantity": 1000}
                                  ]
                                }
                                """.formatted(VALID_TERM_SHEET)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demandElasticity.classification").value("ELASTIC"))
                .andExpect(jsonPath("$.yieldElasticity.yieldElasticityDefined").value(true));

        mockMvc.perform(post("/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "termSheets": [%s],
                                  "settlementDate": "2025-07-15",
                                  "yields": [0.05, 0.06, 0.07],
                                  "mode": "FAST_DOUBLE",
                                  "threads": 2
                                }
                                """.formatted(VALID_TERM_SHEET)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bondCount").value(1))
                .andExpect(jsonPath("$.results[0].scenarios.length()").value(3));
    }

    @Test
    void invalidPayloadsReturnConsistentErrorJson() throws Exception {
        // Bean validation failure (faceValue <= 0)
        mockMvc.perform(post("/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "termSheet": {
                                    "faceValue": -100,
                                    "couponRate": 0.05,
                                    "couponFrequency": "SEMI_ANNUAL",
                                    "issueDate": "2024-01-15",
                                    "maturityDate": "2029-01-15",
                                    "dayCountConvention": "ACT_ACT_ICMA",
                                    "businessDayConvention": "MODIFIED_FOLLOWING",
                                    "currency": "USD"
                                  },
                                  "settlementDate": "2025-07-15",
                                  "yield": 0.05
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors").isMap());

        // Non-monotone demand curve -> typed domain error
        mockMvc.perform(post("/elasticity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "demandCurve": [
                                    {"price": 98, "quantity": 500},
                                    {"price": 100, "quantity": 600}
                                  ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_DEMAND_CURVE"));
    }
}
