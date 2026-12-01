package com.prog2.catalog.synchronization;

import static org.assertj.core.api.Assertions.assertThat;

import com.prog2.catalog.synchronization.domain.enums.CatalogAvailability;
import com.prog2.catalog.synchronization.domain.model.CatalogState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CatalogStateTests {
    @ParameterizedTest
    @CsvSource({
        "7,7,0,,CURRENT",
        "7,7,60,,CURRENT",
        "7,7,61,,STALE",
        "7,7,-1,,STALE",
        "7,8,0,,STALE",
        "7,,0,,STALE",
        "7,7,0,REDIS_UNAVAILABLE,FAILED",
        ",,0,SNAPSHOT_HTTP_503,NO_COPY"
    })
    void availabilityDependsOnVersionAgeAndLastError(
            Long applied, Long observed, long age, String error, CatalogAvailability expected) {
        var state = new CatalogState(applied, observed, SnapshotFixtures.TIME, error);
        var status = state.status(SnapshotFixtures.TIME.plusSeconds(age));
        assertThat(status.state()).isEqualTo(expected);
        assertThat(status.copyAvailable()).isEqualTo(applied != null);
    }

    @Test
    void aCopyThatWasNeverCheckedIsNotCurrent() {
        assertThat(new CatalogState(7L, 7L, null, null).status(SnapshotFixtures.TIME).state())
                .isEqualTo(CatalogAvailability.STALE);
    }
}
