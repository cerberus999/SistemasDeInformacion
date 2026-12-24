package com.construmax.repository;

import com.construmax.domain.ProductoProveedor;
import com.construmax.domain.ProductoProveedorId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Condiciones de compra por proveedor y producto (A2 RF-04). */
public interface ProductoProveedorRepository extends JpaRepository<ProductoProveedor, ProductoProveedorId> {

    @Query("SELECT pp FROM ProductoProveedor pp JOIN FETCH pp.proveedor pr WHERE pp.id.idProducto = :sku ORDER BY pr.razonSocial")
    List<ProductoProveedor> deProducto(@Param("sku") String sku);

    @Query("SELECT pp FROM ProductoProveedor pp JOIN FETCH pp.producto p WHERE pp.id.idProveedor = :id ORDER BY pp.id.idProducto")
    List<ProductoProveedor> deProveedor(@Param("id") Integer idProveedor);
}
