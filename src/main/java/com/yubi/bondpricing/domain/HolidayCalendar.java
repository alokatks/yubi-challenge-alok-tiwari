package com.yubi.bondpricing.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Immutable, data-driven business-day calendar defined by weekend days and an explicit holiday set.
 */
public final class HolidayCalendar {

    private static final HolidayCalendar WEEKENDS_ONLY = new HolidayCalendar(
            EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
            Collections.emptySet());

    private final Set<DayOfWeek> weekendDays;
    private final Set<LocalDate> holidays;

    private HolidayCalendar(Set<DayOfWeek> weekendDays, Set<LocalDate> holidays) {
        this.weekendDays = weekendDays.isEmpty()
                ? Collections.emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(weekendDays));
        this.holidays = Collections.unmodifiableSet(new TreeSet<>(holidays));
    }

    public static HolidayCalendar weekendsOnly() {
        return WEEKENDS_ONLY;
    }

    public static HolidayCalendar of(Collection<LocalDate> holidays) {
        if (holidays == null) {
            throw new InvalidTermSheetException("Holiday collection must not be null");
        }
        return of(EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), holidays);
    }

    public static HolidayCalendar of(Set<DayOfWeek> weekendDays, Collection<LocalDate> holidays) {
        if (weekendDays == null || holidays == null) {
            throw new InvalidTermSheetException("Weekend days and holidays must not be null");
        }
        for (LocalDate d : holidays) {
            if (d == null) {
                throw new InvalidTermSheetException("Holiday calendar must not contain null dates");
            }
        }
        return new HolidayCalendar(weekendDays, new TreeSet<>(holidays));
    }

    public boolean isBusinessDay(LocalDate date) {
        Objects.requireNonNull(date, "date must not be null");
        return !weekendDays.contains(date.getDayOfWeek()) && !holidays.contains(date);
    }

    public LocalDate adjust(LocalDate date, BusinessDayConvention convention) {
        Objects.requireNonNull(date, "date must not be null");
        Objects.requireNonNull(convention, "convention must not be null");
        if (convention == BusinessDayConvention.NONE || isBusinessDay(date)) {
            return date;
        }
        return switch (convention) {
            case FOLLOWING -> nextBusinessDay(date);
            case PRECEDING -> previousBusinessDay(date);
            case MODIFIED_FOLLOWING -> {
                LocalDate adjusted = nextBusinessDay(date);
                yield adjusted.getMonth() == date.getMonth() ? adjusted : previousBusinessDay(date);
            }
            case NONE -> date;
        };
    }

    public LocalDate addBusinessDays(LocalDate startDate, int businessDays) {
        Objects.requireNonNull(startDate, "startDate must not be null");
        if (businessDays < 0) {
            throw new InvalidTermSheetException("Business days lag cannot be negative: " + businessDays);
        }
        if (businessDays == 0) {
            return isBusinessDay(startDate) ? startDate : nextBusinessDay(startDate);
        }
        LocalDate current = startDate;
        int remaining = businessDays;
        while (remaining > 0) {
            current = current.plusDays(1);
            if (isBusinessDay(current)) {
                remaining--;
            }
        }
        return current;
    }

    public Set<DayOfWeek> getWeekendDays() {
        return weekendDays;
    }

    public Set<LocalDate> getHolidays() {
        return holidays;
    }

    private LocalDate nextBusinessDay(LocalDate date) {
        LocalDate current = date.plusDays(1);
        while (!isBusinessDay(current)) {
            current = current.plusDays(1);
        }
        return current;
    }

    private LocalDate previousBusinessDay(LocalDate date) {
        LocalDate current = date.minusDays(1);
        while (!isBusinessDay(current)) {
            current = current.minusDays(1);
        }
        return current;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof HolidayCalendar that)) return false;
        return weekendDays.equals(that.weekendDays) && holidays.equals(that.holidays);
    }

    @Override
    public int hashCode() {
        return Objects.hash(weekendDays, holidays);
    }
}
