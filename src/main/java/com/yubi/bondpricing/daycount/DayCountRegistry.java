package com.yubi.bondpricing.daycount;

import com.yubi.bondpricing.domain.DayCountType;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Stateless registry mapping {@link DayCountType} to its {@link DayCountConvention} strategy.
 */
public final class DayCountRegistry {

    private static final Map<DayCountType, DayCountConvention> CONVENTIONS = new EnumMap<>(DayCountType.class);

    static {
        register(new Thirty360UsConvention());
        register(new ThirtyE360Convention());
        register(new ThirtyE360IsdaConvention());
        register(new Actual360Convention());
        register(new Actual365FixedConvention());
        register(new ActualActualIsdaConvention());
        register(new ActualActualIcmaConvention());
    }

    private DayCountRegistry() {
    }

    private static void register(DayCountConvention convention) {
        CONVENTIONS.put(convention.type(), convention);
    }

    public static DayCountConvention of(DayCountType type) {
        Objects.requireNonNull(type, "DayCountType must not be null");
        return CONVENTIONS.get(type);
    }
}
