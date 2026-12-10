package com.akhana.akhana_admin.service;

import com.akhana.akhana_admin.service.impl.StoreFormat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.YearMonth;

class StoreFormatTest {

    @Test
    @DisplayName("CAJ-12: el día en un mensaje va sin cero a la izquierda y el mes con dos dígitos")
    void dayMonth() {
        assertThat(StoreFormat.dayMonth(LocalDate.of(2026, 11, 2))).isEqualTo("2/11");
        assertThat(StoreFormat.dayMonth(LocalDate.of(2026, 10, 30))).isEqualTo("30/10");
        assertThat(StoreFormat.dayMonth(LocalDate.of(2026, 3, 9))).isEqualTo("9/03");
    }

    @Test
    @DisplayName("Los montos de los mensajes se leen como en la pantalla: Bs 1,234.50, 2 decimales HALF_UP")
    void money() {
        assertThat(StoreFormat.money(new BigDecimal("1234.5"))).isEqualTo("Bs 1,234.50");
        assertThat(StoreFormat.money(new BigDecimal("0"))).isEqualTo("Bs 0.00");
        assertThat(StoreFormat.money(new BigDecimal("999999.995"))).isEqualTo("Bs 1,000,000.00");
        assertThat(StoreFormat.money(new BigDecimal("-50"))).isEqualTo("Bs -50.00");
        assertThat(StoreFormat.money(new BigDecimal("0.005"))).isEqualTo("Bs 0.01");
    }

    @Test
    @DisplayName("Los kilos llevan punto decimal y la escala pedida")
    void number() {
        assertThat(StoreFormat.number(new BigDecimal("0.454"), 3)).isEqualTo("0.454");
        assertThat(StoreFormat.number(new BigDecimal("1500"), 3)).isEqualTo("1,500.000");
    }

    @Test
    @DisplayName("INV-19: sin decimales es un número entero, sin punto al final («2 Caja ×12», no «2. Caja ×12»)")
    void wholeNumber() {
        assertThat(StoreFormat.number(new BigDecimal("2.000"), 0)).isEqualTo("2");
        assertThat(StoreFormat.number(new BigDecimal("1500"), 0)).isEqualTo("1,500");
    }

    @Test
    @DisplayName("CAJ-11: el día de tienda de un instante es el de La Paz (UTC-4)")
    void storeDay() {
        // 09:10 of 31-10 in La Paz
        assertThat(StoreFormat.storeDay(Instant.parse("2026-10-31T13:10:00Z"))).isEqualTo(LocalDate.of(2026, 10, 31));
        // 23:59 of 31-10 in La Paz is already 01-11 in UTC
        assertThat(StoreFormat.storeDay(Instant.parse("2026-11-01T03:59:00Z"))).isEqualTo(LocalDate.of(2026, 10, 31));
        // 00:20 of 01-11 in La Paz
        assertThat(StoreFormat.storeDay(Instant.parse("2026-11-01T04:20:00Z"))).isEqualTo(LocalDate.of(2026, 11, 1));
    }

    @ParameterizedTest(name = "{0} es el día {1} en la tienda")
    @CsvSource({
        "2026-11-21T03:59:59Z, 2026-11-20",
        "2026-11-21T04:00:00Z, 2026-11-21",
        "2026-12-01T03:59:59Z, 2026-11-30",
        "2026-12-01T04:00:00Z, 2026-12-01",
        "2027-01-01T03:59:59Z, 2026-12-31",
        "2027-01-01T04:00:00Z, 2027-01-01"
    })
    @DisplayName("Hoy es el día de La Paz: 23:59 sigue siendo ayer y 00:00 (04:00Z) ya es el día nuevo")
    void todayFollowsTheStoreMidnight(String instant, String day) {
        assertThat(StoreFormat.today(StoreClocks.at(instant))).isEqualTo(LocalDate.parse(day));
    }

    @ParameterizedTest(name = "{0} es el mes {1} en la tienda")
    @CsvSource({
        "2026-12-01T03:59:59Z, 2026-11",
        "2026-12-01T04:00:00Z, 2026-12",
        "2027-01-01T03:59:59Z, 2026-12",
        "2027-01-01T04:00:00Z, 2027-01"
    })
    @DisplayName("El mes actual cambia a la medianoche de La Paz del primer día, también con el año")
    void currentMonthFollowsTheStoreMidnight(String instant, String month) {
        assertThat(StoreFormat.currentMonth(StoreClocks.at(instant))).isEqualTo(YearMonth.parse(month));
    }
}
