package com.construmax.repository;

import com.construmax.domain.Proveedor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ProveedorRepository extends JpaRepository<Proveedor, Integer> {

    java.util.List<Proveedor> findAllByOrderByIdAsc();

    /** Razón social repetida sin distinguir mayúsculas ni espacios extremos (regla de unicidad del maestro). */
    @Query("SELECT COUNT(p) > 0 FROM Proveedor p WHERE LOWER(TRIM(p.razonSocial)) = LOWER(TRIM(:razon)) AND (:excluir IS NULL OR p.id <> :excluir)")
    boolean existeRazonSocial(@Param("razon") String razon, @Param("excluir") Integer excluirId);

    /** Órdenes de compra que referencian al proveedor (FK ON DELETE RESTRICT). */
    @Query(value = "SELECT COUNT(*) FROM orden_compra WHERE id_proveedor = :id", nativeQuery = true)
    long contarOrdenes(@Param("id") Integer id);
}
