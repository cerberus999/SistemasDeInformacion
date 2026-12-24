package com.construmax.service;

import com.construmax.domain.Categoria;
import com.construmax.domain.Producto;
import com.construmax.domain.UnidadMedida;
import com.construmax.dto.CatalogoItemDTO;
import com.construmax.dto.OperacionDTO;
import com.construmax.dto.ProductoDTO;
import com.construmax.dto.ProductoRequestDTO;
import com.construmax.exception.ConflictoException;
import com.construmax.repository.CategoriaRepository;
import com.construmax.repository.ProductoRepository;
import com.construmax.repository.UnidadMedidaRepository;
import jakarta.persistence.EntityNotFoundException;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Maestro de productos (RF-01). Reglas:
 * - El SKU es la clave natural: se normaliza a mayúsculas y no puede repetirse (SKU_DUPLICADO).
 * - El SKU no se modifica después del alta.
 * - Un producto con referencias (movimientos, existencias, órdenes, recepciones, parámetros) no se
 *   borra: se desactiva para conservar el historial (PRODUCTO_CON_REFERENCIAS). Sin referencias, la
 *   baja física está permitida.
 */
@Service
public class ProductoService {

    private final ProductoRepository productoRepo;
    private final CategoriaRepository categoriaRepo;
    private final UnidadMedidaRepository unidadRepo;

    public ProductoService(ProductoRepository productoRepo, CategoriaRepository categoriaRepo,
                           UnidadMedidaRepository unidadRepo) {
        this.productoRepo = productoRepo;
        this.categoriaRepo = categoriaRepo;
        this.unidadRepo = unidadRepo;
    }

    @Transactional(readOnly = true)
    public List<ProductoDTO> listar(boolean incluirInactivos) {
        List<Producto> lista = incluirInactivos ? productoRepo.findTodosConRelaciones() : productoRepo.findActivosConUnidad();
        return lista.stream().map(ProductoService::aDto).toList();
    }

    @Transactional(readOnly = true)
    public ProductoDTO obtener(String sku) {
        return aDto(buscar(sku));
    }

    @Transactional
    public ProductoDTO crear(ProductoRequestDTO req) {
        if (req.getSku() == null || req.getSku().isBlank()) {
            throw new IllegalArgumentException("El SKU es obligatorio en el alta.");
        }
        String sku = normalizar(req.getSku());
        if (productoRepo.existsById(sku)) {
            throw new ConflictoException("SKU_DUPLICADO", "Ya existe un producto con SKU " + sku + ".");
        }
        Producto p = Producto.builder().sku(sku).estado("ACTIVO").build();
        aplicar(p, req);
        return aDto(productoRepo.save(p));
    }

    @Transactional
    public ProductoDTO actualizar(String sku, ProductoRequestDTO req) {
        Producto p = buscar(sku);
        if (req.getSku() != null && !req.getSku().isBlank() && !normalizar(req.getSku()).equals(p.getSku())) {
            throw new IllegalArgumentException("El SKU no se puede modificar (" + p.getSku() + ").");
        }
        aplicar(p, req);
        return aDto(productoRepo.save(p));
    }

    @Transactional
    public ProductoDTO cambiarEstado(String sku, String estado) {
        Producto p = buscar(sku);
        p.setEstado(estado);
        return aDto(productoRepo.save(p));
    }

    @Transactional
    public OperacionDTO eliminar(String sku) {
        Producto p = buscar(sku);
        long refs = productoRepo.contarReferencias(p.getSku());
        if (refs > 0) {
            throw new ConflictoException("PRODUCTO_CON_REFERENCIAS",
                    "El producto " + p.getSku() + " tiene " + refs + " registros asociados (movimientos, existencias, "
                    + "órdenes o parámetros). No se borra para conservar el historial; desactívelo.");
        }
        productoRepo.delete(p);
        return new OperacionDTO("ELIMINADO", "Producto " + p.getSku() + " eliminado (no tenía referencias).");
    }

    @Transactional(readOnly = true)
    public List<CatalogoItemDTO> unidades() {
        return unidadRepo.findAllByOrderByNombreAsc().stream().map(u -> new CatalogoItemDTO(u.getId(), u.getNombre())).toList();
    }

    @Transactional(readOnly = true)
    public List<CatalogoItemDTO> categorias() {
        return categoriaRepo.findAllByOrderByNombreAsc().stream().map(c -> new CatalogoItemDTO(c.getId(), c.getNombre())).toList();
    }

    private void aplicar(Producto p, ProductoRequestDTO req) {
        UnidadMedida u = unidadRepo.findById(req.getIdUnidad())
                .orElseThrow(() -> new IllegalArgumentException("Unidad de medida inexistente: " + req.getIdUnidad()));
        Categoria c = null;
        if (req.getIdCategoria() != null) {
            c = categoriaRepo.findById(req.getIdCategoria())
                    .orElseThrow(() -> new IllegalArgumentException("Categoría inexistente: " + req.getIdCategoria()));
        }
        p.setNombre(req.getNombre().trim());
        p.setUnidadMedida(u);
        p.setCategoria(c);
        p.setPuntoPedido(req.getPuntoPedido());
    }

    private Producto buscar(String sku) {
        String s = normalizar(sku);
        return productoRepo.findBySkuWithRelations(s)
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado: " + s));
    }

    static String normalizar(String sku) {
        return sku.trim().toUpperCase(Locale.ROOT);
    }

    static ProductoDTO aDto(Producto p) {
        return ProductoDTO.builder()
                .sku(p.getSku()).nombre(p.getNombre())
                .idCategoria(p.getCategoria() != null ? p.getCategoria().getId() : null)
                .categoria(p.getCategoria() != null ? p.getCategoria().getNombre() : null)
                .idUnidad(p.getUnidadMedida() != null ? p.getUnidadMedida().getId() : null)
                .unidad(p.getUnidadMedida() != null ? p.getUnidadMedida().getNombre() : null)
                .puntoPedido(p.getPuntoPedido()).estado(p.getEstado())
                .build();
    }
}
