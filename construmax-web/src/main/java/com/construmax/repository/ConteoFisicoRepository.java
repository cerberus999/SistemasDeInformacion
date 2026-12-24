package com.construmax.repository;

import com.construmax.domain.ConteoFisico;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Conteos físicos (A2 RF-10, RF-11). */
public interface ConteoFisicoRepository extends JpaRepository<ConteoFisico, Long> {

    boolean existsBySkuAndAlmacenIdAndEstado(String sku, String almacenId, String estado);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ConteoFisico c WHERE c.id = :id")
    Optional<ConteoFisico> bloquear(@Param("id") Long id);

    @Query("""
            SELECT c FROM ConteoFisico c
            WHERE (:estado IS NULL OR c.estado = :estado) AND (:sku IS NULL OR c.sku = :sku)
            ORDER BY c.id DESC
            """)
    List<ConteoFisico> buscar(@Param("estado") String estado, @Param("sku") String sku, Pageable pagina);

    List<ConteoFisico> findByAlmacenIdOrderByIdDesc(String almacenId);

    long countByEstado(String estado);
}
