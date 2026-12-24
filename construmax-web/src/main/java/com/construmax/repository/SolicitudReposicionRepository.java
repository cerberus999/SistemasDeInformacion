package com.construmax.repository;

import com.construmax.domain.SolicitudReposicion;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SolicitudReposicionRepository extends JpaRepository<SolicitudReposicion, Long> {

    List<SolicitudReposicion> findBySkuAndAlmacenIdAndEstadoIn(String sku, String almacenId, Collection<String> estados);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SolicitudReposicion s WHERE s.id = :id")
    Optional<SolicitudReposicion> bloquear(@Param("id") Long id);

    @Query("SELECT s FROM SolicitudReposicion s WHERE (:estado IS NULL OR s.estado = :estado) ORDER BY s.id DESC")
    List<SolicitudReposicion> buscar(@Param("estado") String estado, Pageable pagina);

    long countByEstado(String estado);
}
