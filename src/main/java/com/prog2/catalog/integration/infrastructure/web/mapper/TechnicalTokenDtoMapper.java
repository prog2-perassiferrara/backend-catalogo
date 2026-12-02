package com.prog2.catalog.integration.infrastructure.web.mapper;

import com.prog2.catalog.integration.infrastructure.web.dto.TechnicalTokenResponse;
import org.springframework.stereotype.Component;

/** Arma la respuesta interna con el JWT técnico. */
@Component
public class TechnicalTokenDtoMapper {
    public TechnicalTokenResponse toResponse(String token) {
        return new TechnicalTokenResponse(token);
    }
}
