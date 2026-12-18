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
     * Suma del pendiente (pedida - recibida) de líneas de órdenes APROBADAS del SKU.
     * El modelo no guarda fecha prevista por línea, por eso se filtra por estado.
     */
    @Query("""
            SELECT COALESCE(SUM(l.cantidadPedida - l.recibidaAcum), 0)
            FROM LineaOrden l
            JOIN l.orden o
            WHERE l.producto.sku = :sku
              AND o.estado = 'APROBADA'
              AND l.cantidadPedida > l.recibidaAcum
            """)
    BigDecimal sumEntradasElegibles(@Param("sku") String sku);
}
