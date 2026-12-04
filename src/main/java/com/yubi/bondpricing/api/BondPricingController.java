package com.yubi.bondpricing.api;

import com.yubi.bondpricing.calendar.HolidayCalendar;
import com.yubi.bondpricing.domain.*;
import com.yubi.bondpricing.elasticity.DemandElasticityEngine;
import com.yubi.bondpricing.persistence.BondPricingRepository;
import com.yubi.bondpricing.pricing.ConcurrentBatchPricingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * REST controller exposing single-bond valuation, concurrent batch pricing, demand elasticity, and SQL audits.
 */
@RestController
@RequestMapping("/api/v1/bonds")
public class BondPricingController {

    public record CurvePointDto(double tenorYears, @NotNull BigDecimal zeroRate) {
    }

    public record MarketDataDto(
            @NotNull LocalDate valuationDate,
            String curveId,
            List<CurvePointDto> curvePoints,
            BigDecimal creditSpreadBps,
            BigDecimal liquiditySpreadBps,
            BigDecimal quotedYield
    ) {
        public MarketDataSnapshot toDomain() {
            YieldCurve curve = null;
            if (curvePoints != null && !curvePoints.isEmpty()) {
                String id = (curveId == null || curveId.isBlank()) ? "INLINE_CURVE" : curveId;
                curve = new YieldCurve(
                        id,
                        curvePoints.stream()
                                .map(p -> new YieldCurve.TenorPoint(p.tenorYears(), p.zeroRate()))
                                .toList()
                );
            }
            return new MarketDataSnapshot(valuationDate, curve, creditSpreadBps, liquiditySpreadBps, quotedYield);
        }
    }

    public record PriceBondRequest(
            @NotNull BondTermSheet termSheet,
            @NotNull @Valid MarketDataDto marketData,
            boolean persistAudit
    ) {
    }

    public record BatchPriceRequest(
            @NotEmpty List<@Valid PriceBondRequest> items,
            String calendarCode
    ) {
    }

    public record ElasticityRequest(
            @NotNull BondTermSheet termSheet,
            @NotNull LocalDate valuationDate,
            @NotNull @Positive BigDecimal targetSupply,
            @NotNull @Positive BigDecimal referencePrice,
            @NotNull @Positive BigDecimal shockedPrice,
            @NotEmpty List<DemandBid> bids
    ) {
    }

    private final ConcurrentBatchPricingService batchService;
    private final DemandElasticityEngine elasticityEngine;
    private final BondPricingRepository repository;

    public BondPricingController(
            ConcurrentBatchPricingService batchService,
            DemandElasticityEngine elasticityEngine,
            BondPricingRepository repository
    ) {
        this.batchService = batchService;
        this.elasticityEngine = elasticityEngine;
        this.repository = repository;
    }

    @PostMapping("/price")
    public PricingResult priceBond(@Valid @RequestBody PriceBondRequest request) {
        HolidayCalendar calendar = repository.loadCalendar(request.termSheet().calendarCode());
        PricingResult result = batchService.priceSingle(
                request.termSheet(), request.marketData().toDomain(), calendar);
        if (request.persistAudit()) {
            repository.saveTermSheet(request.termSheet());
            repository.recordAudit(result);
        }
        return result;
    }

    @PostMapping("/batch-price")
    public ConcurrentBatchPricingService.BatchPricingResponse priceBatch(
            @Valid @RequestBody BatchPriceRequest request
    ) {
        String calCode = (request.calendarCode() == null || request.calendarCode().isBlank())
                ? "IN_NSE" : request.calendarCode();
        HolidayCalendar calendar = repository.loadCalendar(calCode);
        List<ConcurrentBatchPricingService.BatchPricingRequest> batchItems = request.items().stream()
                .map(i -> new ConcurrentBatchPricingService.BatchPricingRequest(
                        i.termSheet(), i.marketData().toDomain()))
                .toList();
        return batchService.priceBatch(batchItems, calendar);
    }

    @PostMapping("/elasticity")
    public ElasticityResult analyzeElasticity(@Valid @RequestBody ElasticityRequest request) {
        HolidayCalendar calendar = repository.loadCalendar(request.termSheet().calendarCode());
        return elasticityEngine.analyzeAndClear(
                request.termSheet(),
                request.valuationDate(),
                calendar,
                request.targetSupply(),
                request.referencePrice(),
                request.shockedPrice(),
                request.bids()
        );
    }

    @GetMapping("/{bondId}/audits")
    public List<BondPricingRepository.AuditLogEntry> getAudits(@PathVariable String bondId) {
        return repository.findAuditsByBondId(bondId);
    }
}
