package com.prog2.catalog.infrastructure.security.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.BeanCreationException;
import org.springframework.core.env.Environment;
import org.springframework.security.converter.RsaKeyConverters;

/**
 * Confianza local de Catálogo: pública RSA de Turnos y orígenes web explícitos.
 * No descarga claves ni acepta material de firma desde una petición. Los errores de
 * configuración omiten valores y causas originales para no volcar archivos sensibles.
 *
 * @param publicKey pública X.509 de Turnos
 * @param allowedOrigins orígenes CORS, vacíos por defecto
 */
public record JwtSecurityProperties(RSAPublicKey publicKey, List<String> allowedOrigins) {

    private static final String PUBLIC_KEY_SETTING = "JWT_PUBLIC_KEY_PATH";
    private static final String CORS_ORIGINS_SETTING = "CORS_ALLOWED_ORIGINS";

    /**
     * Lee la configuración externa obligatoria antes de habilitar autenticación.
     *
     * @param environment configuración del proceso; no se carga {@code .env} automáticamente
     * @return pública y lista de orígenes, vacía por defecto
     * @throws BeanCreationException si falta la pública o no se puede leer
     */
    public static JwtSecurityProperties from(Environment environment) {
        return new JwtSecurityProperties(readPublicKey(environment.getProperty(PUBLIC_KEY_SETTING)),
                readOrigins(environment.getProperty(CORS_ORIGINS_SETTING, "")));
    }

    private static RSAPublicKey readPublicKey(String location) {
        if (location == null || location.isBlank()) {
            throw invalid(PUBLIC_KEY_SETTING);
        }
        try (var input = Files.newInputStream(Path.of(location))) {
            return RsaKeyConverters.x509().convert(input);
        } catch (IOException | RuntimeException _) {
            // No adjuntar la causa: podría incluir ruta, contenido PEM o valores locales.
            throw invalid(PUBLIC_KEY_SETTING);
        }
    }

    private static List<String> readOrigins(String configured) {
        return configured.isBlank() ? List.of()
                : Arrays.stream(configured.split(",")).map(String::trim).toList();
    }

    private static BeanCreationException invalid(String setting) {
        return new BeanCreationException("Invalid or missing security setting: " + setting);
    }

    @Override
    public String toString() {
        return "JwtSecurityProperties[publicKey=RSA, allowedOriginCount=" + allowedOrigins.size() + "]";
    }
}
