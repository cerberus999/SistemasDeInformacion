package com.construmax.repository;

import com.construmax.domain.Existencia;
import com.construmax.domain.ExistenciaId;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** Repositorio de {@link Existencia}. */
@Repository
public interface ExistenciaRepository extends JpaRepository<Existencia, ExistenciaId> {

    /** Saldo de un producto en un almacén, sin bloqueo (solo lectura). */
    @Query("""
            SELECT e FROM Existencia e
            JOIN FETCH e.producto
            WHERE e.id.sku       = :sku
              AND e.id.almacenId = :almacenId
            """)
    Optional<Existencia> findBySkuAndAlmacen(
            @Param("sku")       String sku,
            @Param("almacenId") String almacenId);

    /**
     * Saldo con bloqueo pesimista de escritura. Requiere transacción activa; el bloqueo
     * se libera al terminar. RecepcionService lo usa para que dos recepciones
     * simultáneas del mismo SKU no pierdan actualizaciones de fisico.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT e FROM Existencia e
            WHERE e.id.sku       = :sku
              AND e.id.almacenId = :almacenId
            """)
    Optional<Existencia> findBySkuAndAlmacenWithLock(
            @Param("sku")       String sku,
            @Param("almacenId") String almacenId);
}
