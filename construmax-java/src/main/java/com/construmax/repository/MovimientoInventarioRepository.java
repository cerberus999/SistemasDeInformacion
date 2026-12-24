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
     * Busca un movimiento por clave de idempotencia, para detectar reenvíos ya procesados (RN-01).
     */
    Optional<MovimientoInventario> findByIdempotencyKey(String key);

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

    /** Historial de un producto en un almacén, del más reciente al más antiguo. */
    @Query("""
            SELECT m FROM MovimientoInventario m
            WHERE m.producto.sku = :sku
              AND m.almacenId    = :almacenId
            ORDER BY m.fecha DESC, m.id DESC
            """)
    java.util.List<MovimientoInventario> historial(
            @Param("sku")       String sku,
            @Param("almacenId") String almacenId,
            org.springframework.data.domain.Pageable pagina);

    long countByProductoSkuAndAlmacenId(String sku, String almacenId);
}
