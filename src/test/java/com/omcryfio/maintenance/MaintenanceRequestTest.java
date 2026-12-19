package com.omcryfio.maintenance;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MaintenanceRequestTest {

    @Test
    void refusesControlCharactersAndLongMessages() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();

            assertThat(validator.validate(request("Back at noon"))).isEmpty();
            assertThat(validator.validate(request(null))).isEmpty();
            assertThat(validator.validate(request("a" + (char) 0 + "b"))).hasSize(1);
            assertThat(validator.validate(request("x".repeat(501)))).hasSize(1);
        }
    }

    private static AdminMaintenanceController.MaintenanceRequest request(String message) {
        return new AdminMaintenanceController.MaintenanceRequest(message);
    }
}
