package com.ridei.sessions.domain.service;

import com.ridei.sessions.domain.model.ProcessingProfile;
import com.ridei.sessions.domain.model.TimingModel;
import com.ridei.sessions.domain.model.TrackRef;
import com.ridei.sessions.domain.model.TrackType;

/**
 * Model de cronometratge i perfil de processament d'una sessió (R54, pla §0.1). És l'únic lloc on
 * es decideix.
 */
public final class ProcessingPolicy {

    private static final String TRIAL = "TRIAL";
    private static final String ENDURO = "ENDURO";
    private static final String ASPHALT = "ASPHALT";

    private ProcessingPolicy() {}

    public record Decision(TimingModel timingModel, ProcessingProfile profile) {}

    /**
     * @param track                  pista associada; {@code null} sense recinte, en empat o pendent
     *                               de triar pista
     * @param hasLayout              la sessió té un traçat associat (només compta en circuit tancat)
     * @param motorbikeCategoryGroup {@code ASPHALT}, {@code OFF_ROAD}, {@code MIXED} o {@code null}
     */
    public static Decision decide(TrackRef track, boolean hasLayout, String motorbikeCategoryGroup) {
        if (track == null) {
            return new Decision(TimingModel.NONE,
                ASPHALT.equals(motorbikeCategoryGroup) ? ProcessingProfile.CIRCUIT : ProcessingProfile.OFF_ROAD);
        }
        if (track.type() == TrackType.TRAIL_NETWORK) {
            return new Decision(TimingModel.NETWORK, ProcessingProfile.OFF_ROAD);
        }
        if (TRIAL.equals(track.discipline())) {
            return new Decision(TimingModel.NONE, ProcessingProfile.OFF_ROAD);
        }
        ProcessingProfile profile = ENDURO.equals(track.discipline()) ? ProcessingProfile.OFF_ROAD : ProcessingProfile.CIRCUIT;
        // Pendent de triar traçat, o de traçat: sense model i amb el perfil de la pista (C§1.8).
        return new Decision(hasLayout ? TimingModel.LAYOUT : TimingModel.NONE, profile);
    }
}
