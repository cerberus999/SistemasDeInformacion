package com.construmax.repository;

import com.construmax.domain.Sesion;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SesionRepository extends JpaRepository<Sesion, String> {

    /** Sesión vigente de un usuario activo. */
    @Query("SELECT s FROM Sesion s JOIN FETCH s.usuario u WHERE s.tokenHash = :hash AND s.expira > :ahora AND u.activo = true")
    Optional<Sesion> vigente(@Param("hash") String tokenHash, @Param("ahora") OffsetDateTime ahora);

    @Modifying
    @Query("DELETE FROM Sesion s WHERE s.expira < :ahora")
    int borrarVencidas(@Param("ahora") OffsetDateTime ahora);

    @Modifying
    @Query("DELETE FROM Sesion s WHERE s.usuario.id = :idUsuario")
    int borrarDeUsuario(@Param("idUsuario") Integer idUsuario);
}
