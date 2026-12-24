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

    /** Saldos de un producto en todos los almacenes. */
    @Query("SELECT e FROM Existencia e WHERE e.id.sku = :sku ORDER BY e.id.almacenId")
    java.util.List<Existencia> deProducto(@Param("sku") String sku);

    /** Saldo total por producto: filas [sku, suma de fisico]. */
    @Query("SELECT e.id.sku, SUM(e.fisico) FROM Existencia e GROUP BY e.id.sku")
    java.util.List<Object[]> saldoTotalPorProducto();

    /** Existencias de productos y almacenes activos (opcionalmente de un almacén). */
    @Query("""
            SELECT e FROM Existencia e JOIN FETCH e.producto p LEFT JOIN FETCH p.unidadMedida
            WHERE p.estado = 'ACTIVO' AND EXISTS (SELECT a FROM Almacen a WHERE a.id = e.id.almacenId AND a.estado = 'ACTIVO')
              AND (:almacen IS NULL OR e.id.almacenId = :almacen)
            ORDER BY p.sku, e.id.almacenId
            """)
    java.util.List<Existencia> activas(@Param("almacen") String almacen);

    /** Existencia con bloqueo de fila (SELECT ... FOR UPDATE) para salidas y ajustes concurrentes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Existencia e WHERE e.id.sku = :sku AND e.id.almacenId = :almacenId")
    Optional<Existencia> bloquear(@Param("sku") String sku, @Param("almacenId") String almacenId);

    @Query("SELECT COALESCE(SUM(e.fisico), 0) FROM Existencia e WHERE EXISTS (SELECT a FROM Almacen a WHERE a.id = e.id.almacenId AND a.estado = 'ACTIVO')")
    java.math.BigDecimal unidadesEnAlmacenesActivos();

    @Query("SELECT e FROM Existencia e WHERE e.id.almacenId = :almacen")
    java.util.List<Existencia> delAlmacen(@Param("almacen") String almacen);

    /** Productos activos en almacenes activos con saldo igual o inferior a su punto de pedido (A2 RN-06). */
    @Query("""
            SELECT e FROM Existencia e JOIN FETCH e.producto p LEFT JOIN FETCH p.unidadMedida
            WHERE p.estado = 'ACTIVO' AND p.puntoPedido > 0 AND e.fisico <= p.puntoPedido
              AND EXISTS (SELECT a FROM Almacen a WHERE a.id = e.id.almacenId AND a.estado = 'ACTIVO')
            ORDER BY (e.fisico - p.puntoPedido), p.sku
            """)
    java.util.List<Existencia> bajoPuntoDePedido();

    /** Existencias de productos activos (todos los almacenes). */
    @Query("SELECT e FROM Existencia e JOIN FETCH e.producto p WHERE p.estado = 'ACTIVO'")
    java.util.List<Existencia> deProductosActivos();
}
