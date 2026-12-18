package com.construmax.repository;

import com.construmax.domain.Recepcion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** Repositorio de {@link Recepcion}. */
@Repository
public interface RecepcionRepository extends JpaRepository<Recepcion, String> {

    /**
     * Busca por referencia externa (remito) cargando las líneas, para comparar el contenido
     * en la verificación de idempotencia (RN-01, RN-03).
     */
    @Query("""
            SELECT r FROM Recepcion r
            LEFT JOIN FETCH r.lineas
            WHERE r.referenciaExterna = :ref
            """)
    Optional<Recepcion> findByReferenciaExternaWithLineas(@Param("ref") String referenciaExterna);
}
