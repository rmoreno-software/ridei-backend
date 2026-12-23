package com.ridei.identity.application;

/** {@code clientAssertion}: JWT ES256 signat amb la clau pròpia del servei que demana el token. */
public record IssueServiceTokenCommand(String clientAssertion) {
}
