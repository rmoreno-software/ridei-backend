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

import com.ridei.circuits.application.DeleteGateCommand;
import com.ridei.circuits.application.PlaceGateCommand;
import com.ridei.circuits.application.SetPerimeterCommand;
import com.ridei.circuits.application.port.in.DeleteGateUseCase;
import com.ridei.circuits.application.port.in.FlipGateUseCase;
import com.ridei.circuits.application.port.in.PlaceGateUseCase;
import com.ridei.circuits.application.port.in.PreviewPerimeterUseCase;
import com.ridei.circuits.application.port.in.RemovePaddockUseCase;
import com.ridei.circuits.application.port.in.RemoveTrackAreaUseCase;
import com.ridei.circuits.application.port.in.SetGateProposalsUseCase;
import com.ridei.circuits.application.port.in.SetPaddockUseCase;
import com.ridei.circuits.application.port.in.SetPerimeterUseCase;
import com.ridei.circuits.application.port.in.SetTrackAreaUseCase;
import com.ridei.circuits.application.port.in.VerifyGateUseCase;
import com.ridei.circuits.domain.exception.GateAlreadyExistsException;
import com.ridei.circuits.domain.exception.GateNotFoundException;
import com.ridei.circuits.domain.exception.NotATrailNetworkException;
import com.ridei.circuits.domain.exception.NotRestorableException;
import com.ridei.circuits.domain.exception.OutsidePerimeterException;
import com.ridei.circuits.domain.exception.PaddockArchiveNotConfirmedException;
import com.ridei.circuits.domain.exception.PerimeterRequiredException;
import com.ridei.circuits.domain.model.GeoPolygon;
import com.ridei.circuits.domain.model.PerimeterImpact;
import com.ridei.circuits.domain.model.SiteElementId;
import com.ridei.circuits.domain.model.Track;
import com.ridei.circuits.domain.model.TrackId;
import com.ridei.circuits.domain.model.Venue;
import com.ridei.circuits.domain.model.VenueId;
import com.ridei.circuits.infrastructure.adapter.out.identity.TokenValidationStatus;
import com.ridei.circuits.infrastructure.adapter.out.identity.TokenValidator;
import com.ridei.circuits.infrastructure.config.SecurityConfig;

/** Administració del perímetre, el paddock, les àrees i la porta (C§1.2). */
@WebMvcTest(controllers = AdminSiteController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class AdminSiteApiTest {

    private static final GeoPolygon PERIMETER = rect(-2000, -2000, 2000, 2000);

    @DynamicPropertySource
    static void jwtKey(DynamicPropertyRegistry registry) {
        registry.add("jwt.public-key", TestTokens::publicKeyBase64);
    }

    @Autowired MockMvc mvc;

    @MockBean PreviewPerimeterUseCase previewPerimeter;
    @MockBean SetPerimeterUseCase setPerimeter;
    @MockBean SetPaddockUseCase setPaddock;
    @MockBean RemovePaddockUseCase removePaddock;
    @MockBean SetTrackAreaUseCase setTrackArea;
    @MockBean RemoveTrackAreaUseCase removeTrackArea;
    @MockBean PlaceGateUseCase placeGate;
    @MockBean VerifyGateUseCase verifyGate;
    @MockBean FlipGateUseCase flipGate;
    @MockBean DeleteGateUseCase deleteGate;
    @MockBean SetGateProposalsUseCase setGateProposals;
    @MockBean TokenValidator tokenValidator;

    private Venue venue;
    private Track corriols;
    private String base;

    @BeforeEach
    void setUp() {
        when(tokenValidator.validate(any())).thenReturn(TokenValidationStatus.VALID);
        venue = moiaVenue();
        corriols = onlyTrack(venue);
        venue.setPerimeter(PERIMETER, false, List.of(), NOW);
        venue.setPaddock(rect(-60, -60, -10, -10), NOW);
        venue.createRiderGate(corriols.getId(), gate(0, 12, 0), NOW);
        base = "/api/v1/circuits/admin/venues/" + venue.getId();
    }

    private static String polygonJson(GeoPolygon polygon) {
        return polygon.points().stream()
            .map(point -> "{\"latitude\":" + point.latitude() + ",\"longitude\":" + point.longitude() + "}")
            .collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    @Test
    @DisplayName("END-14 — un pilot rep 403 a l'administració del perímetre; el token de servei també")
    void ridersCannotAdministerSites() throws Exception {
        String body = "{\"polygon\":" + polygonJson(PERIMETER) + "}";
        mvc.perform(put(base + "/perimeter").header(HttpHeaders.AUTHORIZATION, TestTokens.rider())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden())
            .andExpect(content().string(""));
        mvc.perform(put(base + "/paddock").header(HttpHeaders.AUTHORIZATION, TestTokens.service())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
        verifyNoInteractions(setPerimeter, setPaddock);
    }

    @Test
    @DisplayName("END-14 — l'administrador desa el perímetre; la resposta porta perimeter, perimeterRequired, paddock i la porta de la pista")
    void adminSetsThePerimeter() throws Exception {
        when(setPerimeter.setPerimeter(any())).thenReturn(venue);

        mvc.perform(put(base + "/perimeter").header(HttpHeaders.AUTHORIZATION, TestTokens.admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"polygon\":" + polygonJson(PERIMETER) + ",\"confirmPaddockArchive\":true,"
                    + "\"restore\":[{\"kind\":\"TRACK_AREA\",\"id\":\"" + SiteElementId.newId() + "\"}]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.perimeter.length()").value(4))
            .andExpect(jsonPath("$.perimeterRequired").value(true))
            .andExpect(jsonPath("$.paddock.id").value(venue.paddock().orElseThrow().getId().value().toString()))
            .andExpect(jsonPath("$.paddock.polygon.length()").value(4))
            .andExpect(jsonPath("$.tracks[0].type").value("TRAIL_NETWORK"))
            .andExpect(jsonPath("$.tracks[0].area").doesNotExist())
            .andExpect(jsonPath("$.tracks[0].gate.status").value("PENDING_REVIEW"))
            .andExpect(jsonPath("$.tracks[0].gate.line.length()").value(2))
            .andExpect(jsonPath("$.tracks[0].gateProposalsDisabled").value(false))
            .andExpect(jsonPath("$.tracks[0].layouts.length()").value(0));

        ArgumentCaptor<SetPerimeterCommand> command = ArgumentCaptor.forClass(SetPerimeterCommand.class);
        verify(setPerimeter).setPerimeter(command.capture());
        assertThat(command.getValue().polygon()).isEqualTo(PERIMETER);
        assertThat(command.getValue().confirmPaddockArchive()).isTrue();
        assertThat(command.getValue().restore()).singleElement()
            .satisfies(ref -> assertThat(ref.kind()).isEqualTo(PerimeterImpact.Kind.TRACK_AREA));
    }

    @Test
    @DisplayName("END-89 — vista prèvia: affected, restorable i paddockArchiveNeedsConfirmation")
    void previewImpact() throws Exception {
        SiteElementId paddock = SiteElementId.newId();
        SiteElementId area = SiteElementId.newId();
        when(previewPerimeter.preview(eq(venue.getId()), any())).thenReturn(new PerimeterImpact(
            List.of(new PerimeterImpact.Affected(PerimeterImpact.Kind.PADDOCK, paddock, null, PerimeterImpact.Effect.ARCHIVED)),
            List.of(new PerimeterImpact.Restorable(PerimeterImpact.Kind.TRACK_AREA, area, corriols.getId(), false)),
            true));

        mvc.perform(post(base + "/perimeter/preview").header(HttpHeaders.AUTHORIZATION, TestTokens.admin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"polygon\":" + polygonJson(PERIMETER) + "}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.affected[0].kind").value("PADDOCK"))
            .andExpect(jsonPath("$.affected[0].id").value(paddock.value().toString()))
            .andExpect(jsonPath("$.affected[0].trackId").isEmpty())
            .andExpect(jsonPath("$.affected[0].effect").value("ARCHIVED"))
            .andExpect(jsonPath("$.restorable[0].trackId").value(corriols.getId().value().toString()))
            .andExpect(jsonPath("$.restorable[0].selectedByDefault").value(false))
            .andExpect(jsonPath("$.paddockArchiveNeedsConfirmation").value(true));
    }

    @Test
    @DisplayName("END-89 — PADDOCK_ARCHIVE_NOT_CONFIRMED i GATE_ALREADY_EXISTS: 409; NOT_RESTORABLE: 422, amb code")
    void perimeterErrors() throws Exception {
        String body = "{\"polygon\":" + polygonJson(PERIMETER) + "}";
        when(setPerimeter.setPerimeter(any()))
            .thenThrow(new PaddockArchiveNotConfirmedException())
            .thenThrow(new GateAlreadyExistsException())
            .thenThrow(new NotRestorableException("not restorable"));

        for (String[] expected : new String[][] {{"409", "PADDOCK_ARCHIVE_NOT_CONFIRMED"}, {"409", "GATE_ALREADY_EXISTS"}, {"422", "NOT_RESTORABLE"}}) {
            mvc.perform(put(base + "/perimeter").header(HttpHeaders.AUTHORIZATION, TestTokens.admin())
                    .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(Integer.parseInt(expected[0])))
                .andExpect(jsonPath("$.code").value(expected[1]))
                .andExpect(jsonPath("$.timestamp").exists());
        }
    }

    @Test
    @DisplayName("END-14 — paddock fora del perímetre: 400 OUTSIDE_PERIMETER; sense perímetre: 422 PERIMETER_REQUIRED; polígon no vàlid: 400")
    void paddockErrors() throws Exception {
        String body = "{\"polygon\":" + polygonJson(rect(0, 0, 10, 10)) + "}";
        when(setPaddock.setPaddock(any()))
            .thenThrow(new OutsidePerimeterException("outside"))
            .thenThrow(new PerimeterRequiredException());

        mvc.perform(put(base + "/paddock").header(HttpHeaders.AUTHORIZATION, TestTokens.admin())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("OUTSIDE_PERIMETER"));
        mvc.perform(put(base + "/paddock").header(HttpHeaders.AUTHORIZATION, TestTokens.admin())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("PERIMETER_REQUIRED"));

        String twoPoints = "{\"polygon\":[{\"latitude\":41.81,\"longitude\":2.10},{\"latitude\":41.82,\"longitude\":2.10}]}";
        mvc.perform(put(base + "/paddock").header(HttpHeaders.AUTHORIZATION, TestTokens.admin())
                .contentType(MediaType.APPLICATION_JSON).content(twoPoints))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").doesNotExist());
        String selfIntersecting = "{\"polygon\":[" + point(0, 0) + "," + point(100, 100) + "," + point(100, 0) + "," + point(0, 100) + "]}";
        mvc.perform(put(base + "/tracks/" + corriols.getId() + "/area").header(HttpHeaders.AUTHORIZATION, TestTokens.admin())
                .contentType(MediaType.APPLICATION_JSON).content(selfIntersecting))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(setTrackArea);
    }

    private static String point(double x, double y) {
        return "{\"latitude\":" + moia(x, y).latitude() + ",\"longitude\":" + moia(x, y).longitude() + "}";
    }

    @Test
    @DisplayName("END-12 — PUT de la porta passa [esquerra, dreta] en ordre; verify i flip; NOT_A_TRAIL_NETWORK: 422")
    void gateActions() throws Exception {
        when(placeGate.placeGate(any())).thenReturn(venue);
        when(verifyGate.verifyGate(venue.getId(), corriols.getId())).thenReturn(venue);
        when(flipGate.flipGate(venue.getId(), corriols.getId())).thenThrow(new NotATrailNetworkException());
        String gateBase = base + "/tracks/" + corriols.getId() + "/gate";

        mvc.perform(put(gateBase).header(HttpHeaders.AUTHORIZATION, TestTokens.admin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"line\":[" + point(0, 0) + "," + point(12, 0) + "]}"))
            .andExpect(status().isOk());
        ArgumentCaptor<PlaceGateCommand> command = ArgumentCaptor.forClass(PlaceGateCommand.class);
        verify(placeGate).placeGate(command.capture());
        assertThat(command.getValue().line()).isEqualTo(gate(0, 12, 0));
        assertThat(command.getValue().trackId()).isEqualTo(corriols.getId());

        mvc.perform(post(gateBase + "/verify").header(HttpHeaders.AUTHORIZATION, TestTokens.admin()))
            .andExpect(status().isOk());
        mvc.perform(post(gateBase + "/flip").header(HttpHeaders.AUTHORIZATION, TestTokens.admin()))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("NOT_A_TRAIL_NETWORK"));

        mvc.perform(put(gateBase).header(HttpHeaders.AUTHORIZATION, TestTokens.admin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"line\":[" + point(0, 0) + "]}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("END-53 / END-87 — DELETE de la porta amb disableProposals; sense porta: 404 GATE_NOT_FOUND")
    void deleteGate() throws Exception {
        String gateBase = base + "/tracks/" + corriols.getId() + "/gate";
        when(deleteGate.deleteGate(any())).thenReturn(venue).thenThrow(new GateNotFoundException());

        mvc.perform(delete(gateBase).param("disableProposals", "true").header(HttpHeaders.AUTHORIZATION, TestTokens.admin()))
            .andExpect(status().isOk());
        verify(deleteGate).deleteGate(new DeleteGateCommand(venue.getId(), corriols.getId(), true));

        mvc.perform(delete(gateBase).header(HttpHeaders.AUTHORIZATION, TestTokens.admin()))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("GATE_NOT_FOUND"));
    }

    @Test
    @DisplayName("END-87 — PUT gate-proposals amb disabled; sense el camp: 400")
    void gateProposals() throws Exception {
        String url = base + "/tracks/" + corriols.getId() + "/gate-proposals";
        when(setGateProposals.setGateProposals(any())).thenReturn(venue);

        mvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, TestTokens.admin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"disabled\":true}"))
            .andExpect(status().isOk());
        mvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, TestTokens.admin())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("C§1.2 — DELETE del paddock i de l'àrea tornen el recinte")
    void removals() throws Exception {
        when(removePaddock.removePaddock(venue.getId())).thenReturn(venue);
        when(removeTrackArea.removeTrackArea(venue.getId(), corriols.getId())).thenReturn(venue);

        mvc.perform(delete(base + "/paddock").header(HttpHeaders.AUTHORIZATION, TestTokens.admin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(venue.getId().value().toString()));
        mvc.perform(delete(base + "/tracks/" + corriols.getId() + "/area").header(HttpHeaders.AUTHORIZATION, TestTokens.admin()))
            .andExpect(status().isOk());
        assertThat(List.of(TrackId.newId(), VenueId.newId())).hasSize(2);
    }
}
