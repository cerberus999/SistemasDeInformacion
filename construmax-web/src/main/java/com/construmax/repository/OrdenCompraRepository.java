package com.construmax.repository;

import com.construmax.domain.OrdenCompra;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** Repositorio de {@link OrdenCompra}. */
@Repository
public interface OrdenCompraRepository extends JpaRepository<OrdenCompra, String> {

    /** Carga la orden con su proveedor en un solo JOIN FETCH. */
    @Query("""
            SELECT o FROM OrdenCompra o
            JOIN FETCH o.proveedor
            WHERE o.id = :id
            """)
    Optional<OrdenCompra> findByIdWithProveedor(@Param("id") String id);

    /** Todas las órdenes con su proveedor, las más recientes primero. */
    @Query("""
            SELECT o FROM OrdenCompra o
            JOIN FETCH o.proveedor
            ORDER BY o.fecha DESC, o.id
            """)
    java.util.List<OrdenCompra> findAllWithProveedor();

    /** Pasa la orden APROBADA a RECIBIDA cuando todas sus líneas están completas. Devuelve 1 si cambió. */
    @org.springframework.data.jpa.repository.Modifying
    @Query("""
            UPDATE OrdenCompra o SET o.estado = 'RECIBIDA'
            WHERE o.id = :id AND o.estado = 'APROBADA'
              AND NOT EXISTS (SELECT l FROM LineaOrden l WHERE l.orden.id = :id AND l.recibidaAcum < l.cantidadPedida)
            """)
    int marcarRecibidaSiCompleta(@Param("id") String id);

    long countByEstado(String estado);
}
