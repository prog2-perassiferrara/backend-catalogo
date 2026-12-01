package com.prog2.catalog.synchronization;

import com.prog2.catalog.synchronization.domain.model.CatalogData;
import com.prog2.catalog.synchronization.domain.model.Professional;
import com.prog2.catalog.synchronization.domain.model.ProfessionalCategory;
import com.prog2.catalog.synchronization.domain.model.WeeklySchedule;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

/** Datos ficticios compartidos por las pruebas de sincronización. */
public final class SnapshotFixtures {
    public static final Instant TIME = Instant.parse("2026-09-10T13:44:59.123456Z");

    private SnapshotFixtures() {}

    static CatalogData data(long version) {
        return new CatalogData(version,
                List.of(new ProfessionalCategory(1, "Fictional category", null, false, TIME, TIME)),
                List.of(new Professional(101, 1, "Version " + version, "Professional", false, TIME, TIME)),
                List.of(new WeeklySchedule(201, 101, DayOfWeek.MONDAY,
                        LocalTime.of(9, 0), LocalTime.of(12, 0), 30, true, TIME, TIME)));
    }

    static String category() {
        return """
            {"id":1,"name":"Fictional category","description":null,"enabled":false,"additionalField":true,
             "createdAt":"2026-09-10T13:44:59.123456Z","updatedAt":"2026-09-10T13:44:59.123456Z"}""";
    }

    static String professional(long categoryId, String firstName) {
        return """
            {"id":101,"categoryId":%d,"firstName":"%s","lastName":"Professional","enabled":false,
             "createdAt":"2026-09-10T13:44:59.123456Z","updatedAt":"2026-09-10T13:44:59.123456Z"}"""
                .formatted(categoryId, firstName);
    }

    static String schedule() {
        return """
            {"id":201,"professionalId":101,"dayOfWeek":"MONDAY","startTime":"09:00","endTime":"12:00:00",
             "slotDurationMinutes":30,"enabled":true,
             "createdAt":"2026-09-10T13:44:59.123456Z","updatedAt":"2026-09-10T13:44:59.123456Z"}""";
    }

    public static String json(long version) {
        return """
            {"snapshotVersion":%d,"generatedAt":"2026-09-10T13:44:59Z","additionalField":true,
             "professionalCategories":[%s],"professionals":[%s],"weeklySchedules":[%s]}"""
                .formatted(version, category(), professional(1, "Snapshot " + version), schedule());
    }

    static String emptyJson(long version) {
        return """
            {"snapshotVersion":%d,"professionalCategories":[],"professionals":[],"weeklySchedules":[]}"""
                .formatted(version);
    }
}
