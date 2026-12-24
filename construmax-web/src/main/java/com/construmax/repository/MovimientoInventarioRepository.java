package com.construmax.repository;

import com.construmax.domain.MovimientoInventario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Optional;

/** Repositorio de {@link MovimientoInventario}. */
@Repository
public interface MovimientoInventarioRepository extends JpaRepository<MovimientoInventario, Long> {

    /**
     * Busca un movimiento por clave de idempotencia, para detectar reenvíos ya procesados (A2 RN-04).
     */
    Optional<MovimientoInventario> findByIdempotencyKey(String key);

    /** Movimientos ENTRADA generados por una recepción, en el orden de sus líneas (Fig. 14: 1 - 0..1). */
    @Query("SELECT m.id FROM MovimientoInventario m WHERE m.idRecepcion = :idRecepcion ORDER BY m.nroDet")
    java.util.List<Long> idsPorRecepcion(@Param("idRecepcion") String idRecepcion);

    @Query("SELECT DISTINCT m.almacenId FROM MovimientoInventario m WHERE m.idRecepcion = :idRecepcion")
    java.util.List<String> almacenesPorRecepcion(@Param("idRecepcion") String idRecepcion);

    /**
     * Reconstruye el saldo físico sumando los movimientos con el signo de su tipo.
     * SALIDA resta; en AJUSTE el signo ya viene en la cantidad. Sin movimientos devuelve vacío.
     */
    @Query("""
            SELECT SUM(
                CASE m.tipo
                    WHEN 'APERTURA' THEN  m.cantidad
                    WHEN 'ENTRADA'  THEN  m.cantidad
                    WHEN 'SALIDA'   THEN -m.cantidad
                    WHEN 'AJUSTE'   THEN  m.cantidad
                    ELSE 0
                END
            )
            FROM MovimientoInventario m
            WHERE m.producto.sku = :sku
              AND m.almacenId    = :almacenId
            """)
    Optional<BigDecimal> sumarSaldoPorSkuYAlmacen(
            @Param("sku")       String sku,
            @Param("almacenId") String almacenId);

    /** Historial filtrable, del más reciente al más antiguo. */
    @Query("""
            SELECT m FROM MovimientoInventario m JOIN FETCH m.producto p
            WHERE (:sku IS NULL OR p.sku = :sku) AND (:almacen IS NULL OR m.almacenId = :almacen) AND (:tipo IS NULL OR m.tipo = :tipo)
            ORDER BY m.fecha DESC, m.id DESC
            """)
    java.util.List<MovimientoInventario> historial(@Param("sku") String sku, @Param("almacen") String almacen,
                                                   @Param("tipo") String tipo, org.springframework.data.domain.Pageable pagina);

    @Query("SELECT COUNT(m) FROM MovimientoInventario m WHERE m.fecha >= :desde")
    long contarDesde(@Param("desde") java.time.OffsetDateTime desde);

    long countByTipo(String tipo);
}
