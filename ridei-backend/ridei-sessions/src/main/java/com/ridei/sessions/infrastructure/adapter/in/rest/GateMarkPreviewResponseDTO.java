package com.ridei.sessions.infrastructure.adapter.in.rest;

import java.util.List;

import com.ridei.sessions.application.port.in.GateMarkUseCase;

/**
 * @param crossingCount     creuaments del pilot per la línia en totes les seves sessions de la pista (R88)
 * @param directionRequired el pilot ha de triar el sentit amb la fletxa
 * @param line              {@code [esquerra, dreta]}: pel sentit majoritari o, si no n'hi ha, pel d'aquesta sessió
 */
public record GateMarkPreviewResponseDTO(int crossingCount, boolean directionRequired, List<PointDTO> line) {

    static GateMarkPreviewResponseDTO from(GateMarkUseCase.Preview preview) {
        return new GateMarkPreviewResponseDTO(preview.crossingCount(), preview.directionRequired(), GateLineDTO.fromGate(preview.line()));
    }
}
