package com.construmax.repository;

import com.construmax.domain.Proveedor;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Proveedores (A2 RF-03). */
public interface ProveedorRepository extends JpaRepository<Proveedor, Integer> {

    @Query("""
            SELECT p FROM Proveedor p
            WHERE (:texto IS NULL OR lower(p.razonSocial) LIKE :texto OR lower(p.documentoFiscal) LIKE :texto)
              AND (:estado IS NULL OR p.estado = :estado)
            ORDER BY p.razonSocial
            """)
    List<Proveedor> buscar(@Param("texto") String texto, @Param("estado") String estado);

    boolean existsByRazonSocialIgnoreCase(String razonSocial);
    boolean existsByRazonSocialIgnoreCaseAndIdNot(String razonSocial, Integer id);
    boolean existsByDocumentoFiscalIgnoreCase(String documentoFiscal);
    boolean existsByDocumentoFiscalIgnoreCaseAndIdNot(String documentoFiscal, Integer id);
}
