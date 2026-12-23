package com.ridei.circuits.application;

import static com.ridei.circuits.domain.model.CatalogFixtures.NOW;
import static com.ridei.circuits.domain.model.CatalogFixtures.gate;
import static com.ridei.circuits.domain.model.CatalogFixtures.moiaVenue;
import static com.ridei.circuits.domain.model.CatalogFixtures.onlyTrack;
import static com.ridei.circuits.domain.model.CatalogFixtures.rect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.circuits.domain.model.CatalogFixtures;
import com.ridei.circuits.domain.model.Discipline;
import com.ridei.circuits.domain.model.PageRequest;
import com.ridei.circuits.domain.model.PageResult;
import com.ridei.circuits.domain.model.ReviewItem;
import com.ridei.circuits.domain.model.ReviewItem.Kind;
import com.ridei.circuits.domain.model.Track;
import com.ridei.circuits.domain.model.Venue;

/** Cua de revisió del catàleg (C§1.3). */
class ReviewQueueServiceTest {

    private final InMemoryVenueRepository repository = new InMemoryVenueRepository();
    private final ReviewQueueService service = new ReviewQueueService(repository);

    private Venue moia;
    private Venue montmelo;
    private Track corriols;

    @BeforeEach
    void setUp() {
        montmelo = repository.given(CatalogFixtures.montmelo());
        moia = repository.given(moiaVenue());
        corriols = onlyTrack(moia);
        moia.createRiderGate(corriols.getId(), gate(0, 12, 0), NOW.plusSeconds(30));
    }

    @Test
    @DisplayName("END-13 — perímetres primer (el necessari abans que l'opcional) i després les portes pendents, amb la porta")
    void queueOrder() {
        PageResult<ReviewItem> page = service.reviewQueue(new ReviewQueueQuery(null, true, PageRequest.of(0, 50)));

        assertThat(page.content()).extracting(ReviewItem::kind, ReviewItem::venueId, ReviewItem::required).containsExactly(
            org.assertj.core.groups.Tuple.tuple(Kind.PERIMETER_PENDING, moia.getId(), true),
            org.assertj.core.groups.Tuple.tuple(Kind.PERIMETER_PENDING, montmelo.getId(), false),
            org.assertj.core.groups.Tuple.tuple(Kind.GATE_PENDING, moia.getId(), null));
        ReviewItem gateItem = page.content().get(2);
        assertThat(gateItem.trackId()).isEqualTo(corriols.getId());
        assertThat(gateItem.trackName()).isEqualTo(corriols.getName());
        assertThat(gateItem.gate()).isNotNull();
        assertThat(page.totalElements()).isEqualTo(3);
    }

    @Test
    @DisplayName("END-90 — includeOptional=false amaga els perímetres opcionals; venueId filtra un sol recinte")
    void filters() {
        assertThat(service.reviewQueue(new ReviewQueueQuery(null, false, PageRequest.of(0, 50))).content())
            .extracting(ReviewItem::venueId).containsOnly(moia.getId());
        assertThat(service.reviewQueue(new ReviewQueueQuery(montmelo.getId(), true, PageRequest.of(0, 50))).content())
            .extracting(ReviewItem::kind).containsExactly(Kind.PERIMETER_PENDING);
    }

    @Test
    @DisplayName("END-13 — una porta validada o un recinte amb perímetre surten de la cua")
    void resolvedItemsLeave() {
        moia.verifyGate(corriols.getId(), NOW.plusSeconds(60));
        moia.setPerimeter(rect(-2000, -2000, 2000, 2000), false, List.of(), NOW.plusSeconds(60));

        assertThat(service.reviewQueue(new ReviewQueueQuery(null, true, PageRequest.of(0, 50))).content())
            .extracting(ReviewItem::venueId).containsExactly(montmelo.getId());
    }

    @Test
    @DisplayName("C§1.3 — paginació: page i size com a GET /venues")
    void paging() {
        repository.given(CatalogFixtures.venue("Altre enduro", CatalogFixtures.MOIA, CatalogFixtures.track(Discipline.ENDURO, "Zona")));

        PageResult<ReviewItem> second = service.reviewQueue(new ReviewQueueQuery(null, true, PageRequest.of(1, 2)));

        assertThat(second.content()).hasSize(2);
        assertThat(second.totalElements()).isEqualTo(4);
        assertThat(second.totalPages()).isEqualTo(2);
    }
}
