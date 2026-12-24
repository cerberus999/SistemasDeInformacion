package com.construmax.repository;

import com.construmax.domain.LineaOrden;
import com.construmax.domain.LineaOrdenId;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface LineaOrdenRepository extends JpaRepository<LineaOrden, LineaOrdenId> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT l FROM LineaOrden l
            WHERE l.id.idOrden  = :idOrden
              AND l.id.nroLinea = :nroLinea
            """)
    Optional<LineaOrden> findByIdWithLock(
            @Param("idOrden")  String idOrden,
            @Param("nroLinea") Integer nroLinea);

    /**
     * Entradas elegibles (A4 §5.2): pendiente (pedida - recibida) de órdenes APROBADAS del SKU con destino
     * al almacén y entrega prevista dentro del horizonte (fecha_entrega_prevista <= corte + L).
     */
    @Query("""
            SELECT COALESCE(SUM(l.cantidadPedida - l.recibidaAcum), 0)
            FROM LineaOrden l JOIN l.orden o
            WHERE l.producto.sku = :sku AND o.almacenId = :almacen AND o.estado = 'APROBADA'
              AND l.cantidadPedida > l.recibidaAcum
              AND o.fechaEntregaPrevista IS NOT NULL AND o.fechaEntregaPrevista <= :horizonte
            """)
    BigDecimal sumEntradasElegibles(@Param("sku") String sku, @Param("almacen") String almacen,
                                    @Param("horizonte") java.time.LocalDate horizonte);

    /** Pendiente de órdenes APROBADAS sin fecha de entrega prevista: no se cuenta como elegible y se informa aparte. */
    @Query("""
            SELECT COALESCE(SUM(l.cantidadPedida - l.recibidaAcum), 0)
            FROM LineaOrden l JOIN l.orden o
            WHERE l.producto.sku = :sku AND o.almacenId = :almacen AND o.estado = 'APROBADA'
              AND l.cantidadPedida > l.recibidaAcum AND o.fechaEntregaPrevista IS NULL
            """)
    BigDecimal sumPendienteSinFecha(@Param("sku") String sku, @Param("almacen") String almacen);
}
