package com.akhana.akhana_admin.service.impl;

import com.akhana.akhana_admin.model.Product;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** INV-17: the ABC of the profit and the daily quota of the cyclic count, without the database. */
class CycleCountClassificationTest {

    private static Product product(String name) {
        return Product.builder().id(UUID.randomUUID()).name(name).build();
    }

    @Test
    @DisplayName("INV-17: A hasta el 80 % de la utilidad, B hasta el 95 %, C el resto y lo que no dejó utilidad")
    void classify() {
        Product a1 = product("Miel"), a2 = product("Té"), b = product("Chía"), c1 = product("Sal"), c2 = product("Agua");
        Product loss = product("Roto");
        Map<UUID, BigDecimal> profit = Map.of(
            a1.getId(), new BigDecimal("700"), a2.getId(), new BigDecimal("150"), b.getId(), new BigDecimal("100"),
            c1.getId(), new BigDecimal("50"), loss.getId(), new BigDecimal("-5"));
        // Total 1000. What comes before each one: Miel 0 and Té 700, under 800 (A); Chía 850, under 950 (B); Sal 950 (C).
        // Agua sold nothing and Roto lost money: C
        Map<UUID, CycleCountServiceImpl.AbcClass> classes =
            CycleCountServiceImpl.classify(List.of(c2, b, loss, a2, c1, a1), profit);
        assertThat(classes.get(a1.getId())).isEqualTo(CycleCountServiceImpl.AbcClass.A);
        assertThat(classes.get(a2.getId())).isEqualTo(CycleCountServiceImpl.AbcClass.A);
        assertThat(classes.get(b.getId())).isEqualTo(CycleCountServiceImpl.AbcClass.B);
        assertThat(classes.get(c1.getId())).isEqualTo(CycleCountServiceImpl.AbcClass.C);
        assertThat(classes.get(c2.getId())).isEqualTo(CycleCountServiceImpl.AbcClass.C);
        assertThat(classes.get(loss.getId())).isEqualTo(CycleCountServiceImpl.AbcClass.C);
    }

    @Test
    @DisplayName("INV-17: sin utilidad en 90 días todos son C")
    void withoutProfitAllAreC() {
        Product a = product("Miel"), b = product("Té");
        assertThat(CycleCountServiceImpl.classify(List.of(a, b), Map.of()).values())
            .containsOnly(CycleCountServiceImpl.AbcClass.C);
    }

    @Test
    @DisplayName("INV-17: el cupo diario es A/14 + B/30 + C/90 hacia arriba (28 A, 60 B y 450 C: 2 + 2 + 5 = 9)")
    void dailyQuota() {
        assertThat(CycleCountServiceImpl.dailyQuota(28, 60, 450)).isEqualTo(9);
        assertThat(CycleCountServiceImpl.dailyQuota(1, 0, 0)).isEqualTo(1);
        assertThat(CycleCountServiceImpl.dailyQuota(0, 0, 0)).isZero();
        // 100 A, 150 B, 630 C: 7.14 + 5 + 7 = 19.14 → 20
        assertThat(CycleCountServiceImpl.dailyQuota(100, 150, 630)).isEqualTo(20);
    }
}
