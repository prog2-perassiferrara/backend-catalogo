package com.prog2.catalog.synchronization.domain.enums;

/** Estado de la copia local que se informa a Turnos y a Android. */
public enum CatalogAvailability {
    /** Todavía no hay una copia confirmada. */
    NO_COPY,
    /** Coincide con la versión publicada según una comprobación reciente. */
    CURRENT,
    /** Hay copia, pero su vigencia no está comprobada. */
    STALE,
    /** Hay copia y falló el último intento de sincronizar. */
    FAILED
}
