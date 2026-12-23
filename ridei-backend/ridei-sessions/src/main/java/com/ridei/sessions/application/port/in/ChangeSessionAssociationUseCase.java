package com.ridei.sessions.application.port.in;

import com.ridei.sessions.application.ChangeAssociationCommand;
import com.ridei.sessions.domain.model.Session;

/** C§1.10: associar, triar o corregir el recinte, la pista o el traçat (R13, R62, R86, R87, R89). */
public interface ChangeSessionAssociationUseCase {

    Session change(ChangeAssociationCommand command);
}
