package com.ridei.sessions.infrastructure.adapter.out.circuits;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.ridei.sessions.domain.exception.ExternalServiceUnavailableException;
import com.ridei.sessions.domain.exception.GateAlreadyExistsException;
import com.ridei.sessions.domain.exception.GateProposalsDisabledException;
import com.ridei.sessions.domain.exception.NoGateProposalException;
import com.ridei.sessions.domain.exception.NotATrailNetworkException;
import com.ridei.sessions.domain.model.Gate;
import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.TrackId;
import com.ridei.sessions.domain.model.VenueId;
import com.ridei.sessions.domain.port.out.GateWriterPort;
import com.ridei.sessions.infrastructure.adapter.out.http.AuthorizationSupplier;
import com.ridei.sessions.infrastructure.adapter.out.http.UpstreamUnauthorizedException;

/** {@code POST /api/v1/circuits/internal/venues/{venueId}/tracks/{trackId}/gate} (C§1.6), amb el token de servei. */
public class CircuitsGateWriterAdapter implements GateWriterPort {

    private final RestClient circuits;
    private final AuthorizationSupplier authorization;

    public CircuitsGateWriterAdapter(RestClient circuits, AuthorizationSupplier authorization) {
        this.circuits = circuits;
        this.authorization = authorization;
    }

    @Override
    public void createRiderGate(VenueId venueId, TrackId trackId, Gate line) {
        Map<String, Object> body = Map.of("line", List.of(point(line.left()), point(line.right())));
        try {
            circuits.post()
                .uri("/api/v1/circuits/internal/venues/{venueId}/tracks/{trackId}/gate", venueId.value(), trackId.value())
                .header(HttpHeaders.AUTHORIZATION, authorization.authorizationHeader())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity();
        } catch (HttpClientErrorException e) {
            String response = e.getResponseBodyAsString();
            if (e.getStatusCode() == HttpStatus.CONFLICT) throw new GateAlreadyExistsException();
            if (e.getStatusCode() == HttpStatus.UNPROCESSABLE_ENTITY) {
                if (response.contains("GATE_PROPOSALS_DISABLED")) throw new GateProposalsDisabledException();
                throw new NotATrailNetworkException();
            }
            if (e.getStatusCode() == HttpStatus.BAD_REQUEST) throw new IllegalArgumentException("The gate line was rejected by the catalog");
            // La pista o el recinte ja no hi són: la proposta ja no es pot fer servir.
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) throw new NoGateProposalException();
            if (e.getStatusCode() == HttpStatus.UNAUTHORIZED && authorization.forwardsRiderToken()) throw new UpstreamUnauthorizedException();
            throw new ExternalServiceUnavailableException("The circuits catalog", e);
        } catch (RestClientException e) {
            throw new ExternalServiceUnavailableException("The circuits catalog", e);
        }
    }

    private static Map<String, Double> point(GeoPoint p) {
        return Map.of("latitude", p.latitude(), "longitude", p.longitude());
    }
}
