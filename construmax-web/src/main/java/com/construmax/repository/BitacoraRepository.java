package com.construmax.repository;

import com.construmax.domain.Bitacora;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BitacoraRepository extends JpaRepository<Bitacora, Long> {

    @Query("""
            SELECT b FROM Bitacora b
            WHERE (:usuario IS NULL OR b.usuario = :usuario) AND (:accion IS NULL OR b.accion = :accion)
              AND (:entidad IS NULL OR b.entidad = :entidad) AND (:entidadId IS NULL OR b.entidadId = :entidadId)
            ORDER BY b.id DESC
            """)
    List<Bitacora> buscar(@Param("usuario") String usuario, @Param("accion") String accion,
                          @Param("entidad") String entidad, @Param("entidadId") String entidadId, Pageable pagina);
}
