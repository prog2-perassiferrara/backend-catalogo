package com.prog2.catalog.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.mock.env.MockEnvironment;

import com.prog2.catalog.infrastructure.config.IntegrationProperties;

import static org.assertj.core.api.Assertions.*;

class IntegrationPropertiesTests {

    private MockEnvironment validEnvironment() {
        return new MockEnvironment().withProperty("CATEDRA_BASE_URL", "https://central.test")
                .withProperty("CATEDRA_USERNAME", "test-user")
                .withProperty("CATEDRA_PASSWORD", TechnicalIntegrationTestServer.PASSWORD)
                .withProperty("CATEDRA_GROUP_ID", "test-group");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CATEDRA_BASE_URL", "CATEDRA_USERNAME", "CATEDRA_PASSWORD", "CATEDRA_GROUP_ID"})
    void rejectsMissingAndBlankConfigurationWithoutDisclosingValues(String variable) {
        var environment = validEnvironment();
        environment.setProperty(variable, " ");
        assertThatThrownBy(() -> IntegrationProperties.from(environment))
                .isInstanceOf(BeanCreationException.class).hasMessageContaining(variable)
                .hasMessageNotContaining(TechnicalIntegrationTestServer.PASSWORD);
        var missing = validEnvironment();
        ((java.util.Map<?, ?>) missing.getPropertySources().get("mockProperties").getSource())
                .remove(variable);
        assertThatThrownBy(() -> IntegrationProperties.from(missing))
                .isInstanceOf(BeanCreationException.class)
                .hasMessageContaining(variable)
                .hasMessageNotContaining(TechnicalIntegrationTestServer.PASSWORD);
    }

    @Test
    void readsTheFourSettingsAndRedactsThem() {
        var properties = IntegrationProperties.from(validEnvironment());
        assertThat(properties.groupId()).isEqualTo("test-group");
        assertThat(properties.toString()).doesNotContain(TechnicalIntegrationTestServer.PASSWORD);
    }
}
