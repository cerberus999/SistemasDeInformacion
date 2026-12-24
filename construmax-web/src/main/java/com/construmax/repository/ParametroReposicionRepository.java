package com.construmax.repository;

import com.construmax.domain.ParametroReposicion;
import com.construmax.domain.ParametroReposicionId;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ParametroReposicionRepository extends JpaRepository<ParametroReposicion, ParametroReposicionId> {

    /** Parámetros vigentes al corte para el producto y el almacén (A4 §5.3: parametrosVigentes(sku, almacen, corte)). */
    @Query("""
            SELECT p FROM ParametroReposicion p
            WHERE p.producto.sku = :sku AND p.almacenId = :almacen AND p.vigenteDe <= :fecha
            ORDER BY p.vigenteDe DESC LIMIT 1
            """)
    Optional<ParametroReposicion> vigente(@Param("sku") String sku, @Param("almacen") String almacen, @Param("fecha") LocalDate fecha);
}
