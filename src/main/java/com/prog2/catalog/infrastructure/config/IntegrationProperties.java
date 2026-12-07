package com.prog2.catalog.infrastructure.config;

import java.net.URI;

import org.springframework.beans.factory.BeanCreationException;
import org.springframework.core.env.Environment;

/**
 * Configuración local de conexión a cátedra, compartida fuera de los slices.
 * Incluye las credenciales de la cuenta técnica registrada manualmente.
 * Spring los obtiene del entorno del proceso; Compose se encarga de suministrar los valores de .env.
 * La representación de texto oculta los valores para evitar divulgar credenciales.
 *
 * @param baseUrl URL base HTTP/HTTPS de cátedra
 * @param username usuario de la cuenta técnica
 * @param password contraseña secreta de la cuenta técnica
 * @param groupId identificador esperado en las respuestas de cátedra
 */
public record IntegrationProperties(URI baseUrl, String username, String password, String groupId) {

    /**
     * Lee las cuatro variables {@code CATEDRA_*} obligatorias.
     * Los diagnósticos identifican la variable faltante sin incorporar su valor.
     *
     * @param environment fuentes de configuración del proceso administradas por Spring
     * @return propiedades leídas
     * @throws BeanCreationException si falta un valor obligatorio
     */
    public static IntegrationProperties from(Environment environment) {
        return new IntegrationProperties(URI.create(required(environment, "CATEDRA_BASE_URL")),
                required(environment, "CATEDRA_USERNAME"), required(environment, "CATEDRA_PASSWORD"),
                required(environment, "CATEDRA_GROUP_ID"));
    }

    private static String required(Environment environment, String name) {
        String value = environment.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new BeanCreationException("integrationConfiguration",
                    "Required integration setting is missing or blank: " + name);
        }
        return value;
    }

    @Override
    public String toString() {
        return "IntegrationProperties[redacted]";
    }
}
