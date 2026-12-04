package com.yubi.bondpricing.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yubi.bondpricing.calendar.SetHolidayCalendar;
import com.yubi.bondpricing.domain.BondTermSheet;
import com.yubi.bondpricing.domain.PricingResult;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Relational SQL repository for holiday calendars, bond term sheets, and deterministic pricing audits.
 */
@Repository
public class BondPricingRepository {

    public record AuditLogEntry(
            long auditId,
            String bondId,
            LocalDate valuationDate,
            BigDecimal dirtyPrice,
            BigDecimal cleanPrice,
            BigDecimal accruedInterest,
            BigDecimal ytm,
            BigDecimal dv01,
            String inputSha256
    ) {
    }

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public BondPricingRepository(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public void upsertHoliday(String calendarCode, LocalDate holidayDate, String description) {
        jdbc.update("""
                MERGE INTO market_holidays (calendar_code, holiday_date, description)
                KEY (calendar_code, holiday_date)
                VALUES (?, ?, ?)
                """, calendarCode, Date.valueOf(holidayDate), description);
    }

    public SetHolidayCalendar loadCalendar(String calendarCode) {
        List<LocalDate> dates = jdbc.query(
                "SELECT holiday_date FROM market_holidays WHERE calendar_code = ?",
                (rs, rowNum) -> rs.getDate("holiday_date").toLocalDate(),
                calendarCode
        );
        Set<LocalDate> set = new HashSet<>(dates);
        return new SetHolidayCalendar(calendarCode, set);
    }

    public void saveTermSheet(BondTermSheet termSheet) {
        String json;
        try {
            json = objectMapper.writeValueAsString(termSheet);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize BondTermSheet", e);
        }
        jdbc.update("""
                MERGE INTO bond_term_sheets (
                    bond_id, issuer, face_value, annual_coupon_rate,
                    issue_date, maturity_date, frequency, day_count,
                    business_day_convention, stub_convention, calendar_code, payload_json
                ) KEY (bond_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                termSheet.bondId(),
                termSheet.issuer(),
                termSheet.faceValue(),
                termSheet.annualCouponRate(),
                Date.valueOf(termSheet.issueDate()),
                Date.valueOf(termSheet.maturityDate()),
                termSheet.frequency().name(),
                termSheet.dayCountConvention().name(),
                termSheet.businessDayConvention().name(),
                termSheet.stubConvention().name(),
                termSheet.calendarCode(),
                json
        );
    }

    public Optional<BondTermSheet> findTermSheet(String bondId) {
        List<String> rows = jdbc.query(
                "SELECT payload_json FROM bond_term_sheets WHERE bond_id = ?",
                (rs, rowNum) -> rs.getString("payload_json"),
                bondId
        );
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(rows.get(0), BondTermSheet.class));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize BondTermSheet for " + bondId, e);
        }
    }

    public void recordAudit(PricingResult result) {
        jdbc.update("""
                INSERT INTO pricing_audit_log (
                    bond_id, valuation_date, dirty_price, clean_price,
                    accrued_interest, ytm, dv01, input_sha256
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                result.bondId(),
                Date.valueOf(result.valuationDate()),
                result.dirtyPrice(),
                result.cleanPrice(),
                result.accruedInterest(),
                result.yieldToMaturity(),
                result.dv01(),
                result.inputChecksumSha256()
        );
    }

    public List<AuditLogEntry> findAuditsByBondId(String bondId) {
        return jdbc.query("""
                SELECT audit_id, bond_id, valuation_date, dirty_price, clean_price,
                       accrued_interest, ytm, dv01, input_sha256
                FROM pricing_audit_log
                WHERE bond_id = ?
                ORDER BY audit_id DESC
                """,
                (rs, rowNum) -> new AuditLogEntry(
                        rs.getLong("audit_id"),
                        rs.getString("bond_id"),
                        rs.getDate("valuation_date").toLocalDate(),
                        rs.getBigDecimal("dirty_price"),
                        rs.getBigDecimal("clean_price"),
                        rs.getBigDecimal("accrued_interest"),
                        rs.getBigDecimal("ytm"),
                        rs.getBigDecimal("dv01"),
                        rs.getString("input_sha256")
                ),
                bondId
        );
    }
}
