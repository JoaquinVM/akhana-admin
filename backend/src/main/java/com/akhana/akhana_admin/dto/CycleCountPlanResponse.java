package com.akhana.akhana_admin.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * INV-17: what to count today. The products that control their stock are A, B or C by their profit of the last 90 days
 * (80 %, the next 15 % and the rest) and are counted every 14, 30 and 90 days. The list of the day takes the most
 * overdue ones up to the daily quota and does not change during the day: a product counted today stays, marked.
 * openCountId is the cyclic count still open, if any. The accuracy is that of the counts confirmed in the last 90 days.
 */
public record CycleCountPlanResponse(
    LocalDate date,
    int dailyQuota,
    int productsA,
    int productsB,
    int productsC,
    int due,
    int pending,
    UUID openCountId,
    Long openCountNumber,
    List<Item> items,
    Accuracy accuracy
) {
    /** A product to count today: its class, profit of 90 days, last count (or initial load) and days overdue. */
    public record Item(
        UUID productId,
        String code,
        String name,
        String categoryName,
        String abcClass,
        BigDecimal profit,
        Instant lastCountedAt,
        LocalDate dueDate,
        long overdueDays,
        boolean countedToday
    ) {
    }

    /** Products counted, those without difference, their share (null without counts) and the Bs of the differences. */
    public record Accuracy(int days, int countedProducts, int exactProducts, BigDecimal exactPercent,
                           BigDecimal differenceValue) {
    }
}
