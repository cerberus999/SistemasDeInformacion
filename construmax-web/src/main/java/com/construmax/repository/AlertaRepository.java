package com.construmax.repository;

import com.construmax.domain.Alerta;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Alertas de punto de pedido (A2 RF-12, RF-13; A4 Fig. 7). */
public interface AlertaRepository extends JpaRepository<Alerta, Long> {

    /** Alerta activa (cualquier estado distinto de CERRADA) del producto y almacén, bloqueada. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Alerta a WHERE a.sku = :sku AND a.almacenId = :almacen AND a.estado <> 'CERRADA'")
    List<Alerta> activasBloqueadas(@Param("sku") String sku, @Param("almacen") String almacen);

    @Query("SELECT a FROM Alerta a WHERE a.sku = :sku AND a.almacenId = :almacen AND a.estado <> 'CERRADA'")
    List<Alerta> activas(@Param("sku") String sku, @Param("almacen") String almacen);

    Optional<Alerta> findFirstBySkuAndAlmacenIdAndEstadoOrderByIdDesc(String sku, String almacenId, String estado);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Alerta a WHERE a.id = :id")
    Optional<Alerta> bloquear(@Param("id") Long id);

    @Query("""
            SELECT a FROM Alerta a
            WHERE (:estado IS NULL OR a.estado = :estado) AND (:destinatario IS NULL OR a.destinatario = :destinatario)
            ORDER BY CASE a.estado WHEN 'PENDIENTE' THEN 0 WHEN 'REABIERTA' THEN 1 WHEN 'ASIGNADA' THEN 2
                     WHEN 'EN_ATENCION' THEN 3 WHEN 'ATENDIDA' THEN 4 ELSE 5 END, a.fecha DESC, a.id DESC
            """)
    List<Alerta> buscar(@Param("estado") String estado, @Param("destinatario") String destinatario);

    long countByEstadoIn(java.util.Collection<String> estados);
    long countByEstadoNot(String estado);

    long countByEstado(String estado);
}
