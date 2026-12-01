package com.prog2.catalog.synchronization.domain.model;

/**
 * Versiones publicadas por cátedra.
 *
 * @param current última versión
 * @param oldestAvailable versión local mínima desde la que se puede continuar con incrementos
 */
public record CatalogVersions(long current, long oldestAvailable) {
    /** @return si desde esa versión local se puede llegar a la actual solo con incrementos */
    public boolean canContinueFrom(long localVersion) {
        return localVersion >= oldestAvailable && localVersion <= current;
    }
}
