package com.ridei.sessions.domain.model;

/**
 * Valors ⚙ del processament (pla §0, funcional §11). {@code BeanConfig} els omple des de
 * {@code sessions.processing.*}; els tests fan servir {@link #defaults()}.
 *
 * @param stopMinMillis           durada mínima d'una parada off-road (60 s)
 * @param stopMedianKmh           mediana mòbil per sota de la qual s'està quiet (2 km/h)
 * @param stopRadiusMeters        radi màxim al voltant del centroide de la parada (15 m)
 * @param medianWindowMillis      finestra de la mediana mòbil de velocitat (10 s)
 * @param gapStillRadiusMeters    un forat amb les posicions a aquesta distància o menys és aturat (15 m)
 * @param barometerWindowMillis   finestra de la mitjana del baròmetre (10 s)
 * @param barometerHysteresisMeters histèresi del baròmetre (1 m)
 * @param gpsAltitudeWindowMillis finestra de la mitjana de l'altitud GPS (30 s)
 * @param gpsAltitudeHysteresisMeters histèresi de l'altitud GPS (3 m)
 * @param crossingDebounceMeters  recorregut mínim entre dos creuaments de la mateixa línia (50 m)
 * @param paddockTripMaxFromGateMeters una anada al paddock no s'allunya més d'això de la porta (300 m)
 * @param paddockTripLapRatio     fracció de la volta més curta per sota de la qual és anada al paddock (20 %)
 * @param defaultShortestLapMeters volta més curta si la pista no en té cap (1 km)
 * @param paddockVisitMinMillis   durada mínima d'una visita al paddock (30 s)
 * @param paddockVisitInsetMeters distància mínima a la vora, cap a dins (10 m)
 * @param paddockVisitToleratedSamples mostres seguides que poden no complir-ho (2)
 * @param gateProposalLineMeters  llargada de la línia proposada (12 m)
 * @param gateDiscardRadiusMeters radi d'exclusió al voltant d'una porta descartada (50 m)
 * @param gateDiscardDays         dies que dura el descart d'un pilot (30)
 * @param gateDiscardRiders       pilots diferents que l'han descartada com a "no és la sortida" perquè no es proposi a ningú (2)
 * @param venueMinShare           fracció mínima del temps en moviment dins del perímetre (50 %)
 * @param venuePinRadiusMeters    radi al voltant del pin dels recintes sense perímetre (2 km)
 * @param outsideVenueShare       fracció fora del perímetre a partir de la qual (estricte) la sessió és fora (30 %)
 * @param nearbyMaxRadiusKm       radi màxim de la cerca de recintes propers (50 km)
 * @param continuationMillis      límit de cada sessió de continuació (6 h)
 * @param retryMaxMillis          espera màxima entre reintents d'una feina de la cua (5 min, pla §0.10)
 * @param gateFlipShare           fracció de pilots en sentit contrari per avisar de girar la porta (70 %)
 * @param gateFlipMinRiders       pilots mínims (sense comptar els empats) per a l'avís (3)
 * @param gateFlipMinCrossings    creuaments mínims a la finestra per a l'avís (10)
 * @param gateFlipWindowDays      finestra dels creuaments que compten (90 dies)
 */
public record ProcessingSettings(
    long stopMinMillis,
    double stopMedianKmh,
    double stopRadiusMeters,
    long medianWindowMillis,
    double gapStillRadiusMeters,
    long barometerWindowMillis,
    double barometerHysteresisMeters,
    long gpsAltitudeWindowMillis,
    double gpsAltitudeHysteresisMeters,
    double crossingDebounceMeters,
    double paddockTripMaxFromGateMeters,
    double paddockTripLapRatio,
    double defaultShortestLapMeters,
    long paddockVisitMinMillis,
    double paddockVisitInsetMeters,
    int paddockVisitToleratedSamples,
    double gateProposalLineMeters,
    double gateDiscardRadiusMeters,
    int gateDiscardDays,
    int gateDiscardRiders,
    double venueMinShare,
    double venuePinRadiusMeters,
    double outsideVenueShare,
    double nearbyMaxRadiusKm,
    long continuationMillis,
    long retryMaxMillis,
    double gateFlipShare,
    int gateFlipMinRiders,
    int gateFlipMinCrossings,
    int gateFlipWindowDays
) {

    public static ProcessingSettings defaults() {
        return new ProcessingSettings(
            60_000, 2, 15, 10_000, 15,
            10_000, 1, 30_000, 3,
            50, 300, 0.2, 1_000, 30_000, 10, 2,
            12, 50, 30, 2,
            0.5, 2_000, 0.3, 50,
            6 * 3_600_000L, 300_000,
            0.7, 3, 10, 90);
    }
}
