package com.ridei.circuits.domain.model;

import static com.ridei.circuits.domain.model.CatalogFixtures.moia;
import static com.ridei.circuits.domain.model.CatalogFixtures.rect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Convencions del contracte per als polígons i retall de R85 (pla D4). */
class GeoPolygonTest {

    @Test
    @DisplayName("END-14 — un polígon necessita de 3 a 500 punts")
    void pointCountLimits() {
        assertThatThrownBy(() -> GeoPolygon.of(List.of(moia(0, 0), moia(10, 0)))).isInstanceOf(IllegalArgumentException.class);
        List<GeoPoint> tooMany = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            double angle = 2 * Math.PI * i / 501;
            tooMany.add(moia(1000 * Math.cos(angle), 1000 * Math.sin(angle)));
        }
        assertThatThrownBy(() -> GeoPolygon.of(tooMany)).isInstanceOf(IllegalArgumentException.class);
        assertThat(GeoPolygon.of(tooMany.subList(0, 500)).points()).hasSize(500);
    }

    @Test
    @DisplayName("END-14 — l'anell no repeteix el primer punt i no es talla a si mateix")
    void ringRules() {
        assertThatThrownBy(() -> GeoPolygon.of(List.of(moia(0, 0), moia(10, 0), moia(10, 10), moia(0, 0))))
            .isInstanceOf(IllegalArgumentException.class);
        // Corbatí: autointersecció
        assertThatThrownBy(() -> GeoPolygon.of(List.of(moia(0, 0), moia(10, 10), moia(10, 0), moia(0, 10))))
            .isInstanceOf(IllegalArgumentException.class);
        // Punts alineats: sense àrea
        assertThatThrownBy(() -> GeoPolygon.of(List.of(moia(0, 0), moia(10, 0), moia(20, 0))))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("END-89 — retall per la vora: dins, en part (es queda la part de dins) i tot fora")
    void clipping() {
        GeoPolygon perimeter = rect(-100, -100, 100, 100);

        assertThat(rect(-10, -10, 10, 10).clipTo(perimeter).kind()).isEqualTo(GeoPolygon.ClipResult.Kind.INSIDE);
        assertThat(rect(200, 200, 300, 300).clipTo(perimeter).kind()).isEqualTo(GeoPolygon.ClipResult.Kind.OUTSIDE);
        GeoPolygon.ClipResult clipped = rect(50, -10, 150, 10).clipTo(perimeter);
        assertThat(clipped.kind()).isEqualTo(GeoPolygon.ClipResult.Kind.CLIPPED);
        assertThat(perimeter.contains(clipped.polygon())).isTrue();
        assertThat(clipped.polygon().contains(moia(75, 0))).isTrue();
        assertThat(clipped.polygon().contains(moia(125, 0))).isFalse();
    }

    @Test
    @DisplayName("END-89 — un perímetre còncau que parteix un polígon en dos: es queda la part més gran (D4)")
    void concaveClipKeepsTheLargestPart() {
        // Perímetre en U: dues potes (x -100..-20 i 40..100) unides per baix (y -100..-50).
        GeoPolygon u = GeoPolygon.of(List.of(moia(-100, -100), moia(100, -100), moia(100, 100), moia(40, 100),
            moia(40, -50), moia(-20, -50), moia(-20, 100), moia(-100, 100)));
        GeoPolygon band = rect(-90, 0, 90, 20); // talla totes dues potes; la de la dreta és més estreta

        GeoPolygon.ClipResult clipped = band.clipTo(u);

        assertThat(clipped.kind()).isEqualTo(GeoPolygon.ClipResult.Kind.CLIPPED);
        assertThat(clipped.polygon().contains(moia(-50, 10))).isTrue();
        assertThat(clipped.polygon().contains(moia(70, 10))).isFalse();
    }
}
