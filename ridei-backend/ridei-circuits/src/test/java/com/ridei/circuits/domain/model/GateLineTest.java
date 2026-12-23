package com.ridei.circuits.domain.model;

import static com.ridei.circuits.domain.model.CatalogFixtures.gate;
import static com.ridei.circuits.domain.model.CatalogFixtures.moia;
import static com.ridei.circuits.domain.model.CatalogFixtures.rect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Línia de porta (convencions del contracte): de 2 a 100 m, [esquerra, dreta]. */
class GateLineTest {

    @Test
    @DisplayName("C§ convencions, línia de porta — de 2 a 100 m; girar-la intercanvia esquerra i dreta")
    void widthAndFlip() {
        assertThatThrownBy(() -> gate(0, 1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> gate(0, 101, 0)).isInstanceOf(IllegalArgumentException.class);
        GateLine line = gate(-6, 6, 0);

        assertThat(line.flipped().left()).isEqualTo(line.right());
        assertThat(line.flipped().flipped()).isEqualTo(line);
    }

    @Test
    @DisplayName("C§1.2 OUTSIDE_PERIMETER — una porta és dins del perímetre si hi és sencera")
    void insidePerimeter() {
        assertThat(gate(-6, 6, 0).isInside(rect(-100, -100, 100, 100))).isTrue();
        assertThat(GateLine.of(moia(95, 0), moia(105, 0)).isInside(rect(-100, -100, 100, 100))).isFalse();
    }
}
