package com.ridei.circuits.infrastructure.adapter.in.rest;

import static com.ridei.circuits.domain.model.CatalogFixtures.NOW;
import static com.ridei.circuits.domain.model.CatalogFixtures.gate;
import static com.ridei.circuits.domain.model.CatalogFixtures.moia;
import static com.ridei.circuits.domain.model.CatalogFixtures.moiaVenue;
import static com.ridei.circuits.domain.model.CatalogFixtures.onlyTrack;
import static com.ridei.circuits.domain.model.CatalogFixtures.rect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.ridei.circuits.application.CatalogChanges;
import com.ridei.circuits.application.CreateRiderGateCommand;
import com.ridei.circuits.application.port.in.CreateRiderGateUseCase;
import com.ridei.circuits.application.port.in.ListCatalogChangesUseCase;
import com.ridei.circuits.domain.exception.GateAlreadyExistsException;
import com.ridei.circuits.domain.exception.GateProposalsDisabledException;
import com.ridei.circuits.domain.model.CatalogChange;
import com.ridei.circuits.domain.model.CatalogChangeEntry;
import com.ridei.circuits.domain.model.CatalogChangeType;
import com.ridei.circuits.domain.model.LayoutId;
import com.ridei.circuits.domain.model.Track;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.model.VenueId;
import com.ridei.circuits.infrastructure.adapter.out.identity.TokenValidationStatus;
import com.ridei.circuits.infrastructure.adapter.out.identity.TokenValidator;
import com.ridei.circuits.infrastructure.config.SecurityConfig;

/** Endpoints interns per a sessions (C§1.4, C§1.6): només token de servei. */
@WebMvcTest(controllers = InternalCatalogController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class InternalCatalogApiTest {

    private static final String CHANGES = "/api/v1/circuits/internal/catalog-changes";

    @DynamicPropertySource
    static void jwtKey(DynamicPropertyRegistry registry) {
        registry.add("jwt.public-key", TestTokens::publicKeyBase64);
    }

    @Autowired MockMvc mvc;

    @MockBean ListCatalogChangesUseCase listChanges;
    @MockBean CreateRiderGateUseCase createRiderGate;
    @MockBean TokenValidator tokenValidator;

    private Venue venue;
    private Track corriols;

    @BeforeEach
    void setUp() {
        when(tokenValidator.validate(any())).thenReturn(TokenValidationStatus.VALID);
        venue = moiaVenue();
        corriols = onlyTrack(venue);
    }

    @Test
    @DisplayName("C§1.4 — un pilot o un administrador reben 403 sense cos; sense token, 401")
    void onlyServiceTokens() throws Exception {
        mvc.perform(get(CHANGES).header(HttpHeaders.AUTHORIZATION, TestTokens.rider()))
            .andExpect(status().isForbidden()).andExpect(content().string(""));
        mvc.perform(get(CHANGES).header(HttpHeaders.AUTHORIZATION, TestTokens.admin()))
            .andExpect(status().isForbidden());
        mvc.perform(get(CHANGES)).andExpect(status().isUnauthorized());
        verifyNoInteractions(listChanges);
    }

    @Test
    @DisplayName("C§1.4 — el registre torna seq, type, ids, target només a *_MERGED i lastSeq; after i limit per defecte 0 i 500")
    void listsChanges() throws Exception {
        VenueId v = VenueId.newId();
        TrackId t = TrackId.newId();
        LayoutId source = LayoutId.newId();
        LayoutId target = LayoutId.newId();
        when(listChanges.list(0, 500)).thenReturn(new CatalogChanges(List.of(
            new CatalogChangeEntry(1042, new CatalogChange(CatalogChangeType.GATE_MOVED, v, t, null, null, null, null, NOW)),
            new CatalogChangeEntry(1043, new CatalogChange(CatalogChangeType.LAYOUT_MERGED, v, t, source, v, t, target, NOW))),
            1043));

        mvc.perform(get(CHANGES).header(HttpHeaders.AUTHORIZATION, TestTokens.service()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.changes[0].seq").value(1042))
            .andExpect(jsonPath("$.changes[0].type").value("GATE_MOVED"))
            .andExpect(jsonPath("$.changes[0].venueId").value(v.value().toString()))
            .andExpect(jsonPath("$.changes[0].layoutId").isEmpty())
            .andExpect(jsonPath("$.changes[0].target").isEmpty())
            .andExpect(jsonPath("$.changes[1].layoutId").value(source.value().toString()))
            .andExpect(jsonPath("$.changes[1].target.layoutId").value(target.value().toString()))
            .andExpect(jsonPath("$.changes[1].occurredAt").value(NOW.toString()))
            .andExpect(jsonPath("$.lastSeq").value(1043));
        verifyNoInteractions(tokenValidator);
    }

    @Test
    @DisplayName("C§1.4 — after negatiu o limit fora de rang: 400")
    void invalidParameters() throws Exception {
        when(listChanges.list(-1, 500)).thenThrow(new IllegalArgumentException("after must be zero or positive"));

        mvc.perform(get(CHANGES).param("after", "-1").header(HttpHeaders.AUTHORIZATION, TestTokens.service()))
            .andExpect(status().isBadRequest());
        mvc.perform(get(CHANGES).param("limit", "x").header(HttpHeaders.AUTHORIZATION, TestTokens.service()))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("END-11 — sessions crea la porta d'un pilot: 201 amb el recinte; la segona vegada, 409 GATE_ALREADY_EXISTS")
    void createsRiderGate() throws Exception {
        venue.createRiderGate(corriols.getId(), gate(0, 12, 0), NOW);
        when(createRiderGate.createRiderGate(any())).thenReturn(venue).thenThrow(new GateAlreadyExistsException());
        String url = "/api/v1/circuits/internal/venues/" + venue.getId() + "/tracks/" + corriols.getId() + "/gate";
        String body = "{\"line\":[{\"latitude\":" + moia(0, 0).latitude() + ",\"longitude\":" + moia(0, 0).longitude()
            + "},{\"latitude\":" + moia(12, 0).latitude() + ",\"longitude\":" + moia(12, 0).longitude() + "}]}";

        mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, TestTokens.service())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.tracks[0].gate.status").value("PENDING_REVIEW"));
        ArgumentCaptor<CreateRiderGateCommand> command = ArgumentCaptor.forClass(CreateRiderGateCommand.class);
        verify(createRiderGate).createRiderGate(command.capture());
        assertThat(command.getValue().line()).isEqualTo(gate(0, 12, 0));

        mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, TestTokens.service())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("GATE_ALREADY_EXISTS"));
    }

    @Test
    @DisplayName("END-87 a — propostes desactivades: 422 GATE_PROPOSALS_DISABLED; un pilot no pot cridar l'endpoint intern")
    void proposalsDisabled() throws Exception {
        when(createRiderGate.createRiderGate(any())).thenThrow(new GateProposalsDisabledException());
        String url = "/api/v1/circuits/internal/venues/" + venue.getId() + "/tracks/" + corriols.getId() + "/gate";
        String body = "{\"line\":[{\"latitude\":41.81,\"longitude\":2.10},{\"latitude\":41.81,\"longitude\":2.1001}]}";

        mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, TestTokens.service())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("GATE_PROPOSALS_DISABLED"));
        mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, TestTokens.rider())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
        assertThat(rect(0, 0, 1, 1)).isNotNull();
        verify(createRiderGate).createRiderGate(eq(new CreateRiderGateCommand(venue.getId(), corriols.getId(),
            com.ridei.circuits.domain.model.GateLine.of(com.ridei.circuits.domain.model.GeoPoint.of(41.81, 2.10),
                com.ridei.circuits.domain.model.GeoPoint.of(41.81, 2.1001)))));
    }
}
