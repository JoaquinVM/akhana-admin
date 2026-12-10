package com.akhana.akhana_admin.service.impl;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;

/**
 * Store-wide conventions: the store's time zone (store days, America/La_Paz) and how amounts read in messages,
 * the store style ("Bs 1,234.50": point for decimals, comma for thousands), the same as the screens.
 */
public final class StoreFormat {

    public static final ZoneId STORE_ZONE = ZoneId.of("America/La_Paz");

    private StoreFormat() {
    }

    /** The store day (America/La_Paz) of an instant: the day of operation of what is not tied to a session (CAJ-11). */
    public static LocalDate storeDay(Instant instant) {
        return instant.atZone(STORE_ZONE).toLocalDate();
    }

    /** Today in the store, by the given clock: always the America/La_Paz day, whatever zone the clock carries. */
    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(STORE_ZONE));
    }

    /** The current month in the store, by the given clock (America/La_Paz). */
    public static YearMonth currentMonth(Clock clock) {
        return YearMonth.now(clock.withZone(STORE_ZONE));
    }

    /** A store day for a message: "2/11", "30/10". */
    public static String dayMonth(LocalDate day) {
        return day.getDayOfMonth() + "/" + String.format("%02d", day.getMonthValue());
    }

    /** An amount for a message: "Bs 1,234.50", 2 decimals HALF_UP. */
    public static String money(BigDecimal amount) {
        return "Bs " + number(amount, 2);
    }

    /** A quantity or weight for a message: "0.454", the given decimals; with none, a whole number without a point. */
    public static String number(BigDecimal value, int decimals) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols();
        symbols.setDecimalSeparator('.');
        symbols.setGroupingSeparator(',');
        symbols.setMinusSign('-');
        // DecimalFormat is not thread-safe, so each call builds its own
        DecimalFormat format = new DecimalFormat(decimals > 0 ? "#,##0." + "0".repeat(decimals) : "#,##0", symbols);
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format.format(value.setScale(decimals, RoundingMode.HALF_UP));
    }
}
