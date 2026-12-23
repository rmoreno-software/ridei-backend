package com.ridei.sessions.domain.port.out;

import java.util.Optional;

import com.ridei.sessions.domain.model.CatalogMerge;
import com.ridei.sessions.domain.model.LayoutId;
import com.ridei.sessions.domain.model.TrackId;

/** Fusions de pistes i traçats apreses del registre de canvis (C§1.4), per seguir-les (C§1.7, pas 0). */
public interface CatalogMergePort {

    /** Desa una fusió. Idempotent. */
    void saveTrackMerge(TrackId source, CatalogMerge target);

    void saveLayoutMerge(LayoutId source, CatalogMerge target);

    /** L'element que es queda al final de la cadena de fusions; buit si la pista no s'ha fusionat. */
    Optional<CatalogMerge> trackTarget(TrackId trackId);

    Optional<CatalogMerge> layoutTarget(LayoutId layoutId);
}
