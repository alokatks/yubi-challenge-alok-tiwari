package com.yubi.bondpricing.pricing;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.yubi.bondpricing.demand.DemandPoint;
import com.yubi.bondpricing.domain.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Loads yield curves, holiday calendars, sample portfolios, and demand ladders from CSV or JSON.
 */
public final class MarketDataLoader {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private MarketDataLoader() {
    }

    public static YieldCurve loadYieldCurveCsv(Path path) {
        List<String> lines = readLines(path);
        List<CurvePoint> points = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (i == 0 && line.toLowerCase().startsWith("tenor")) {
                continue;
            }
            String[] parts = line.split(",");
            if (parts.length < 2) {
                throw new PricingException("Invalid yield curve CSV row: " + line);
            }
            points.add(CurvePoint.of(parts[0], parts[1]));
        }
        return new YieldCurve(points);
    }

    public static YieldCurve loadYieldCurveJson(Path path) {
        try {
            JsonNode root = MAPPER.readTree(path.toFile());
            JsonNode array = root.isArray() ? root : root.get("points");
            if (array == null || !array.isArray()) {
                throw new PricingException("Expected JSON array or 'points' array in " + path);
            }
            List<CurvePoint> points = new ArrayList<>();
            for (JsonNode node : array) {
                String tenor = node.path("tenorYears").asText(node.path("tenor").asText(""));
                String rate = node.path("rate").asText("");
                points.add(CurvePoint.of(tenor, rate));
            }
            return new YieldCurve(points);
        } catch (IOException ex) {
            throw new PricingException("Failed to read yield curve JSON from " + path, ex);
        }
    }

    public static HolidayCalendar loadHolidayCalendarCsv(Path path) {
        List<String> lines = readLines(path);
        Set<LocalDate> holidays = new TreeSet<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (i == 0 && line.toLowerCase().startsWith("date")) {
                continue;
            }
            String dateCol = line.split(",")[0].trim();
            holidays.add(LocalDate.parse(dateCol));
        }
        return HolidayCalendar.of(holidays);
    }

    public static List<TermSheet> loadTermSheetsJson(Path path, HolidayCalendar defaultCalendar) {
        try {
            List<TermSheetRecord> raw = MAPPER.readValue(path.toFile(), new TypeReference<>() {});
            List<TermSheet> out = new ArrayList<>(raw.size());
            for (TermSheetRecord r : raw) {
                TermSheet.Builder b = TermSheet.builder()
                        .id(r.id())
                        .faceValue(r.faceValue())
                        .couponRate(r.couponRate())
                        .couponFrequency(CouponFrequency.valueOf(r.couponFrequency()))
                        .issueDate(LocalDate.parse(r.issueDate()))
                        .maturityDate(LocalDate.parse(r.maturityDate()))
                        .dayCountConvention(DayCountType.valueOf(r.dayCountConvention()))
                        .businessDayConvention(BusinessDayConvention.valueOf(r.businessDayConvention()))
                        .holidayCalendar(defaultCalendar != null ? defaultCalendar : HolidayCalendar.weekendsOnly())
                        .endOfMonth(r.endOfMonth())
                        .settlementLagDays(r.settlementLagDays())
                        .currency(r.currency());
                if (r.firstCouponDate() != null && !r.firstCouponDate().isBlank()) {
                    b.firstCouponDate(LocalDate.parse(r.firstCouponDate()));
                }
                if (r.redemptionValue() != null) {
                    b.redemptionValue(r.redemptionValue());
                }
                out.add(b.build());
            }
            return List.copyOf(out);
        } catch (IOException ex) {
            throw new InvalidTermSheetException("Failed to read term sheets JSON from " + path + ": " + ex.getMessage());
        }
    }

    public static List<DemandPoint> loadDemandLadderJson(Path path) {
        try {
            JsonNode array = MAPPER.readTree(path.toFile());
            if (!array.isArray()) {
                throw new InvalidDemandCurveException("Expected JSON array of demand points in " + path);
            }
            List<DemandPoint> pts = new ArrayList<>();
            for (JsonNode n : array) {
                pts.add(DemandPoint.of(n.path("price").asText(), n.path("quantity").asText()));
            }
            return List.copyOf(pts);
        } catch (IOException ex) {
            throw new InvalidDemandCurveException("Failed to read demand ladder JSON from " + path + ": " + ex.getMessage());
        }
    }

    private static List<String> readLines(Path path) {
        try {
            return Files.readAllLines(path, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new PricingException("Failed to read file " + path, ex);
        }
    }

    private record TermSheetRecord(
            String id,
            BigDecimal faceValue,
            BigDecimal couponRate,
            String couponFrequency,
            String issueDate,
            String firstCouponDate,
            String maturityDate,
            String dayCountConvention,
            String businessDayConvention,
            boolean endOfMonth,
            BigDecimal redemptionValue,
            int settlementLagDays,
            String currency
    ) {
    }
}
