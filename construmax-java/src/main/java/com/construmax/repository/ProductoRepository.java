package com.construmax.repository;

import com.construmax.domain.Producto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** Repositorio de {@link Producto}. */
@Repository
public interface ProductoRepository extends JpaRepository<Producto, String> {

    /** Carga el producto con categoria y unidadMedida en una sola consulta, evitando N+1. */
    @Query("""
            SELECT p FROM Producto p
            LEFT JOIN FETCH p.categoria
            LEFT JOIN FETCH p.unidadMedida
            WHERE p.sku = :sku
            """)
    Optional<Producto> findBySkuWithRelations(@Param("sku") String sku);

    /** Productos activos con su unidad de medida, ordenados por SKU. */
    @Query("""
            SELECT p FROM Producto p
            LEFT JOIN FETCH p.unidadMedida
            WHERE p.estado = 'ACTIVO'
            ORDER BY p.sku
            """)
    java.util.List<Producto> findActivosConUnidad();
}
