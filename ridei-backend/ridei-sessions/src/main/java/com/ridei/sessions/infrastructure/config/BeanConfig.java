package com.ridei.sessions.infrastructure.config;

import com.ridei.sessions.application.port.in.BackfillEngineHoursUseCase;
import com.ridei.sessions.application.port.in.BackfillTrackRefsUseCase;
import com.ridei.sessions.application.BackfillEngineHoursService;
import com.ridei.sessions.application.BackfillTrackRefsService;
import com.ridei.sessions.domain.port.out.GateFlipDismissalRepositoryPort;
import com.ridei.sessions.application.port.in.SessionsAdminUseCase;
import com.ridei.sessions.application.SessionsAdminService;
import com.ridei.sessions.application.port.in.NoticesUseCase;
import com.ridei.sessions.application.port.in.GetEngineHoursUseCase;
import com.ridei.sessions.application.NoticesService;
import com.ridei.sessions.application.EngineHoursService;
import com.ridei.sessions.application.port.in.ChangeSessionAssociationUseCase;
import com.ridei.sessions.application.ChangeAssociationService;
import com.ridei.sessions.infrastructure.adapter.out.circuits.CircuitsGateWriterAdapter;
import com.ridei.sessions.domain.port.out.GateWriterPort;
import com.ridei.sessions.application.port.in.GateMarkUseCase;
import com.ridei.sessions.application.port.in.GateProposalUseCase;
import com.ridei.sessions.application.GateMarkService;
import com.ridei.sessions.application.GateProposalService;
import com.ridei.sessions.infrastructure.adapter.out.circuits.CatalogChangesAdapter;
import com.ridei.sessions.domain.port.out.CatalogChangeCursorPort;
import com.ridei.sessions.domain.port.out.CatalogChangesPort;
import com.ridei.sessions.application.port.in.ConsumeCatalogChangesUseCase;
import com.ridei.sessions.application.CatalogChangesConsumer;
import org.springframework.beans.factory.annotation.Qualifier;
import com.ridei.sessions.application.port.in.ProcessQueuedSessionUseCase;
import com.ridei.sessions.application.SessionProcessingService;
import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.ridei.sessions.application.BackfillLapSpeedsService;
import com.ridei.sessions.application.LapAnalysisService;
import com.ridei.sessions.application.ListSessionsService;
import com.ridei.sessions.application.ManageSessionService;
import com.ridei.sessions.application.ManualLapTimesService;
import com.ridei.sessions.application.PersonalRecordsService;
import com.ridei.sessions.application.PreviewManualTimesImportService;
import com.ridei.sessions.application.RecordManualLapTimesService;
import com.ridei.sessions.application.RecordSessionService;
import com.ridei.sessions.application.TrackReprocessor;
import com.ridei.sessions.application.port.in.BackfillLapSpeedsUseCase;
import com.ridei.sessions.application.port.in.GetPersonalRecordsUseCase;
import com.ridei.sessions.application.port.in.PreviewManualTimesImportUseCase;
import com.ridei.sessions.application.port.in.RecordSessionUseCase;
import com.ridei.sessions.domain.model.ProcessingSettings;
import com.ridei.sessions.domain.port.out.GaragePort;
import com.ridei.sessions.domain.port.out.CatalogMergePort;
import com.ridei.sessions.domain.port.out.EngineHoursRepositoryPort;
import com.ridei.sessions.domain.port.out.GateCrossingRepositoryPort;
import com.ridei.sessions.domain.port.out.GateDiscardRepositoryPort;
import com.ridei.sessions.domain.port.out.NoticeRepositoryPort;
import com.ridei.sessions.domain.port.out.ProcessingQueuePort;
import com.ridei.sessions.domain.port.out.SiteCatalogPort;
import com.ridei.sessions.domain.port.out.ManualLapTimeRepositoryPort;
import com.ridei.sessions.domain.port.out.SessionRepositoryPort;
import com.ridei.sessions.domain.port.out.TelemetryRepositoryPort;
import com.ridei.sessions.domain.port.out.VenueCatalogPort;
import com.ridei.sessions.infrastructure.adapter.out.circuits.CircuitsCatalogAdapter;
import com.ridei.sessions.infrastructure.adapter.out.garage.GarageAdapter;
import com.ridei.sessions.infrastructure.adapter.out.http.AuthorizationSupplier;
import com.ridei.sessions.infrastructure.adapter.out.identity.ServiceTokenClient;

/**
 * Cableado manual de los casos de uso. Algunos servicios implementan varios casos de uso
 * relacionados (consultas de la misma sesión); se exponen como un bean cada uno y el controlador
 * depende solo de las interfaces {@code *UseCase}.
 */
@Configuration
public class BeanConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Catàleg amb el token del pilot (peticions seves). {@code SiteCatalogPort} (amb geometria,
     * per processar) + {@code VenueCatalogPort} (sense, temps manuals).
     */
    @Bean
    @Primary
    public CircuitsCatalogAdapter riderCatalog(ClientsProperties properties) {
        return new CircuitsCatalogAdapter(restClient(properties.circuitsBaseUrl(), properties), AuthorizationSupplier.rider());
    }

    /** Catàleg amb el token de servei (segon pla: cua, registre de canvis, tasques d'arrencada; pla §0bis). */
    @Bean
    public CircuitsCatalogAdapter serviceCatalog(ClientsProperties properties, ServiceTokenClient serviceTokenClient) {
        return new CircuitsCatalogAdapter(restClient(properties.circuitsBaseUrl(), properties), serviceTokenClient::authorizationHeader);
    }

    /** Registre de canvis del catàleg (C§1.4), amb el token de servei. */
    @Bean
    public CatalogChangesPort catalogChangesPort(ClientsProperties properties, ServiceTokenClient serviceTokenClient) {
        return new CatalogChangesAdapter(restClient(properties.circuitsBaseUrl(), properties), serviceTokenClient::authorizationHeader);
    }

    @Bean
    public ConsumeCatalogChangesUseCase consumeCatalogChangesUseCase(
        CatalogChangesPort changes, CatalogChangeCursorPort cursor, SessionRepositoryPort sessionRepository,
        TelemetryRepositoryPort telemetryRepository, @Qualifier("serviceCatalog") SiteCatalogPort serviceCatalog, CatalogMergePort merges,
        NoticeRepositoryPort notices, TrackReprocessor reprocessor, ProcessingSettings settings, Clock clock
    ) {
        return new CatalogChangesConsumer(changes, cursor, sessionRepository, telemetryRepository, serviceCatalog, merges, notices,
            reprocessor, settings, clock);
    }

    /** Porta creada per un pilot (C§1.6), amb el token de servei: el pilot no hi té accés directe. */
    @Bean
    public GateWriterPort gateWriterPort(ClientsProperties properties, ServiceTokenClient serviceTokenClient) {
        return new CircuitsGateWriterAdapter(restClient(properties.circuitsBaseUrl(), properties), serviceTokenClient::authorizationHeader);
    }

    @Bean
    public GateProposalUseCase gateProposalUseCase(
        SessionRepositoryPort sessionRepository, GateDiscardRepositoryPort gateDiscards, GateWriterPort gateWriter,
        TrackReprocessor reprocessor, Clock clock
    ) {
        return new GateProposalService(sessionRepository, gateDiscards, gateWriter, reprocessor, clock);
    }

    @Bean
    public GateMarkUseCase gateMarkUseCase(
        SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository, GateWriterPort gateWriter,
        TrackReprocessor reprocessor, ProcessingSettings settings
    ) {
        return new GateMarkService(sessionRepository, telemetryRepository, gateWriter, reprocessor, settings);
    }

    /** C§1.10: valida contra el catàleg amb el token del pilot. */
    @Bean
    public ChangeSessionAssociationUseCase changeSessionAssociationUseCase(
        SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository, SiteCatalogPort riderCatalog,
        TrackReprocessor reprocessor, Clock clock
    ) {
        return new ChangeAssociationService(sessionRepository, telemetryRepository, riderCatalog, reprocessor, clock);
    }

    @Bean
    public GetEngineHoursUseCase getEngineHoursUseCase(EngineHoursRepositoryPort engineHours) {
        return new EngineHoursService(engineHours);
    }

    @Bean
    public NoticesUseCase noticesUseCase(NoticeRepositoryPort notices, Clock clock) {
        return new NoticesService(notices, clock);
    }

    /** C§1.13 (rol ADMIN). La línia de {@code GATE_TO_FLIP} es llegeix de circuits amb el token de servei. */
    @Bean
    public SessionsAdminUseCase sessionsAdminUseCase(
        SessionRepositoryPort sessionRepository, GateDiscardRepositoryPort gateDiscards, GateCrossingRepositoryPort gateCrossings,
        GateFlipDismissalRepositoryPort dismissals, @Qualifier("serviceCatalog") SiteCatalogPort serviceCatalog, ProcessingSettings settings,
        Clock clock
    ) {
        return new SessionsAdminService(sessionRepository, gateDiscards, gateCrossings, dismissals, serviceCatalog, settings, clock);
    }

    /** D10, amb el token de servei. */
    @Bean
    public BackfillTrackRefsUseCase backfillTrackRefsUseCase(
        SessionRepositoryPort sessionRepository, @Qualifier("serviceCatalog") SiteCatalogPort serviceCatalog
    ) {
        return new BackfillTrackRefsService(sessionRepository, serviceCatalog);
    }

    /** R81. */
    @Bean
    public BackfillEngineHoursUseCase backfillEngineHoursUseCase(
        SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository, EngineHoursRepositoryPort engineHours,
        ProcessingSettings settings
    ) {
        return new BackfillEngineHoursService(sessionRepository, telemetryRepository, engineHours, settings);
    }

    /** Token de servei de sessions (C§1.5, pla D1). */
    @Bean
    public ServiceTokenClient serviceTokenClient(ClientsProperties properties, ServiceAuthProperties serviceAuth, Clock clock) {
        return new ServiceTokenClient(restClient(properties.identityBaseUrl(), properties), serviceAuth.clientId(),
            serviceAuth.privateKey(), clock);
    }

    @Bean
    public GaragePort garagePort(ClientsProperties properties) {
        return new GarageAdapter(restClient(properties.garageBaseUrl(), properties));
    }

    /** Valors ⚙ del processament (pla §0): {@code sessions.processing.*}, amb els de {@link ProcessingSettings#defaults()}. */
    @Bean
    public ProcessingSettings processingSettings(Environment environment) {
        return ProcessingSettingsBinder.bind(environment);
    }

    /** Únic camí cap al processament (pla §0.10). */
    @Bean
    public TrackReprocessor trackReprocessor(
        SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository, ProcessingQueuePort queue,
        EngineHoursRepositoryPort engineHours, GateDiscardRepositoryPort gateDiscards, GateCrossingRepositoryPort gateCrossings,
        ProcessingSettings settings, Clock clock
    ) {
        return new TrackReprocessor(sessionRepository, telemetryRepository, queue, engineHours, gateDiscards, gateCrossings, settings, clock);
    }

    /** Feines de la cua (pla §0.10), sempre amb el token de servei. */
    @Bean
    public ProcessQueuedSessionUseCase processQueuedSessionUseCase(
        ProcessingQueuePort queue, SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository,
        @Qualifier("serviceCatalog") SiteCatalogPort serviceCatalog, TrackReprocessor reprocessor, ProcessingSettings settings, Clock clock
    ) {
        return new SessionProcessingService(queue, sessionRepository, telemetryRepository, serviceCatalog, reprocessor, settings, clock);
    }

    @Bean
    public RecordSessionUseCase recordSessionUseCase(
        SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository, SiteCatalogPort riderCatalog,
        CatalogMergePort merges, GaragePort garage, NoticeRepositoryPort notices, TrackReprocessor reprocessor,
        ProcessingSettings settings, Clock clock
    ) {
        return new RecordSessionService(sessionRepository, telemetryRepository, riderCatalog, merges, garage, notices, reprocessor,
            settings, clock);
    }

    /** {@code ListSessionsUseCase} + {@code GetSessionUseCase}. */
    @Bean
    public ListSessionsService listSessionsService(
        SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository, GateDiscardRepositoryPort gateDiscards
    ) {
        return new ListSessionsService(sessionRepository, telemetryRepository, gateDiscards);
    }

    /** {@code GetLapTraceUseCase} + {@code GetCornerAnalysisUseCase} + {@code GetReferenceLapUseCase}. */
    @Bean
    public LapAnalysisService lapAnalysisService(SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository) {
        return new LapAnalysisService(sessionRepository, telemetryRepository);
    }

    @Bean
    public GetPersonalRecordsUseCase getPersonalRecordsUseCase(
        SessionRepositoryPort sessionRepository,
        ManualLapTimeRepositoryPort manualLapTimeRepository
    ) {
        return new PersonalRecordsService(sessionRepository, manualLapTimeRepository);
    }

    /** {@code RecordManualLapTimeUseCase} + {@code ImportManualLapTimesUseCase}. */
    @Bean
    public RecordManualLapTimesService recordManualLapTimesService(
        ManualLapTimeRepositoryPort manualLapTimeRepository,
        VenueCatalogPort venueCatalog,
        GaragePort garage,
        Clock clock
    ) {
        return new RecordManualLapTimesService(manualLapTimeRepository, venueCatalog, garage, clock);
    }

    @Bean
    public PreviewManualTimesImportUseCase previewManualTimesImportUseCase(VenueCatalogPort venueCatalog, Clock clock) {
        return new PreviewManualTimesImportService(venueCatalog, clock);
    }

    /** {@code ListManualLapTimesUseCase} + {@code GetManualLapTimeUseCase} + {@code DeleteManualLapTimeUseCase}. */
    @Bean
    public ManualLapTimesService manualLapTimesService(ManualLapTimeRepositoryPort manualLapTimeRepository) {
        return new ManualLapTimesService(manualLapTimeRepository);
    }

    /** Velocidad de las vueltas guardadas antes de calcularla ({@code LapSpeedBackfillRunner}). */
    @Bean
    public BackfillLapSpeedsUseCase backfillLapSpeedsUseCase(SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository) {
        return new BackfillLapSpeedsService(sessionRepository, telemetryRepository);
    }

    /** {@code EditSessionUseCase} + {@code RecalculateSessionUseCase} + {@code DeleteSessionUseCase}. */
    @Bean
    public ManageSessionService manageSessionService(
        SessionRepositoryPort sessionRepository, TelemetryRepositoryPort telemetryRepository, SiteCatalogPort riderCatalog,
        CatalogMergePort merges, NoticeRepositoryPort notices, TrackReprocessor reprocessor, EngineHoursRepositoryPort engineHours,
        ProcessingSettings settings, Clock clock
    ) {
        return new ManageSessionService(sessionRepository, telemetryRepository, riderCatalog, merges, notices, reprocessor, engineHours,
            settings, clock);
    }

    private static RestClient restClient(String baseUrl, ClientsProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        return RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }
}
