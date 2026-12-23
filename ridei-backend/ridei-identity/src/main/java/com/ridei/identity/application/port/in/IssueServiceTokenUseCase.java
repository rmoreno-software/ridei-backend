package com.ridei.identity.application.port.in;

import com.ridei.identity.application.IssueServiceTokenCommand;
import com.ridei.identity.application.ServiceToken;

/** Token d'accés per a un altre servei de Ridei (rol {@code SERVICE}), C§1.5. */
public interface IssueServiceTokenUseCase {
    ServiceToken issue(IssueServiceTokenCommand command);
}
