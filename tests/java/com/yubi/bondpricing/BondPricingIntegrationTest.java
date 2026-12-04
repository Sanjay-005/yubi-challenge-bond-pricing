package com.yubi.bondpricing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yubi.bondpricing.api.BondPricingController;
import com.yubi.bondpricing.domain.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class BondPricingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void priceEndpointPersistsSqlAuditAndReturnsMetrics() throws Exception {
        BondTermSheet ts = BondTermSheet.bullet(
                "IT-BOND-01",
                "IntegrationIssuer",
                new BigDecimal("1000.00"),
                new BigDecimal("0.085"),
                LocalDate.of(2025, 6, 15),
                LocalDate.of(2029, 6, 15),
                CouponFrequency.SEMI_ANNUAL,
                DayCountConvention.ACT_365F
        );
        var md = new BondPricingController.MarketDataDto(
                LocalDate.of(2026, 6, 15),
                "IT_CURVE",
                List.of(
                        new BondPricingController.CurvePointDto(1.0, new BigDecimal("0.070")),
                        new BondPricingController.CurvePointDto(5.0, new BigDecimal("0.075"))
                ),
                new BigDecimal("100"),
                BigDecimal.ZERO,
                null
        );
        var req = new BondPricingController.PriceBondRequest(ts, md, true);

        mockMvc.perform(post("/api/v1/bonds/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bondId").value("IT-BOND-01"))
                .andExpect(jsonPath("$.dirtyPrice").isNumber())
                .andExpect(jsonPath("$.cleanPrice").isNumber())
                .andExpect(jsonPath("$.inputChecksumSha256").isNotEmpty());

        mockMvc.perform(get("/api/v1/bonds/IT-BOND-01/audits"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].bondId").value("IT-BOND-01"));
    }

    @Test
    void elasticityEndpointClearsOrderBookOverHttp() throws Exception {
        BondTermSheet ts = BondTermSheet.bullet(
                "IT-ELAST-01",
                "IntegrationIssuer",
                new BigDecimal("1000.00"),
                new BigDecimal("0.08"),
                LocalDate.of(2025, 6, 15),
                LocalDate.of(2028, 6, 15),
                CouponFrequency.SEMI_ANNUAL,
                DayCountConvention.ACT_365F
        );
        var req = new BondPricingController.ElasticityRequest(
                ts,
                LocalDate.of(2026, 6, 15),
                new BigDecimal("500"),
                new BigDecimal("1000"),
                new BigDecimal("995"),
                List.of(
                        new DemandBid("B1", new BigDecimal("1005"), new BigDecimal("300")),
                        new DemandBid("B2", new BigDecimal("1000"), new BigDecimal("400"))
                )
        );

        mockMvc.perform(post("/api/v1/bonds/elasticity")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clearingPrice").value(1000.0))
                .andExpect(jsonPath("$.totalAllocatedQuantity").value(500.0));
    }

    @Test
    void invalidTermSheetReturns400ProblemDetail() throws Exception {
        String badJson = """
                {
                  "termSheet": {
                    "bondId": "BAD-01",
                    "issuer": "Bad",
                    "faceValue": -100,
                    "annualCouponRate": 0.08,
                    "issueDate": "2025-06-15",
                    "maturityDate": "2028-06-15",
                    "frequency": "SEMI_ANNUAL",
                    "dayCountConvention": "ACT_365F"
                  },
                  "marketData": {
                    "valuationDate": "2026-06-15",
                    "quotedYield": 0.08
                  },
                  "persistAudit": false
                }
                """;

        mockMvc.perform(post("/api/v1/bonds/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badJson))
                .andExpect(status().isBadRequest());
    }
}
