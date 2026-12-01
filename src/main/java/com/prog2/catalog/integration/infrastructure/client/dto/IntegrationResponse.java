package com.prog2.catalog.integration.infrastructure.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Datos de la integración que Catálogo comprueba. El resto se ignora, incluidas las credenciales Redis. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record IntegrationResponse(String groupId, String provisioningStatus) {}
