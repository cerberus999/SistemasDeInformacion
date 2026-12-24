package com.construmax.controller;

import com.construmax.dto.EstadoRequestDTO;
import com.construmax.dto.OperacionDTO;
import com.construmax.dto.ProductoDTO;
import com.construmax.dto.ProductoRequestDTO;
import com.construmax.service.ProductoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** ABM del catálogo de productos (RF-01). La lógica y las reglas están en {@link ProductoService}. */
@RestController
@RequestMapping("/api/productos")
@Tag(name = "Productos", description = "Alta, consulta, modificación, desactivación y baja de productos")
public class ProductoController {

    private final ProductoService productoService;

    public ProductoController(ProductoService productoService) {
        this.productoService = productoService;
    }

    @GetMapping
    @Operation(summary = "Listar productos (activos por defecto; todos con incluirInactivos=true)")
    public List<ProductoDTO> listar(@RequestParam(defaultValue = "false") boolean incluirInactivos) {
        return productoService.listar(incluirInactivos);
    }

    @GetMapping("/{sku}")
    @Operation(summary = "Consultar un producto")
    public ProductoDTO obtener(@PathVariable String sku) {
        return productoService.obtener(sku);
    }

    @PostMapping
    @Operation(summary = "Alta de producto. 409 SKU_DUPLICADO si el SKU ya existe")
    public ResponseEntity<ProductoDTO> crear(@Valid @RequestBody ProductoRequestDTO req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(productoService.crear(req));
    }

    @PutMapping("/{sku}")
    @Operation(summary = "Modificar nombre, categoría, unidad y punto de pedido (el SKU no cambia)")
    public ProductoDTO actualizar(@PathVariable String sku, @Valid @RequestBody ProductoRequestDTO req) {
        return productoService.actualizar(sku, req);
    }

    @PatchMapping("/{sku}/estado")
    @Operation(summary = "Activar o desactivar (baja lógica)")
    public ProductoDTO cambiarEstado(@PathVariable String sku, @Valid @RequestBody EstadoRequestDTO req) {
        return productoService.cambiarEstado(sku, req.getEstado());
    }

    @DeleteMapping("/{sku}")
    @Operation(summary = "Baja física solo sin referencias. 409 PRODUCTO_CON_REFERENCIAS en otro caso")
    public OperacionDTO eliminar(@PathVariable String sku) {
        return productoService.eliminar(sku);
    }
}
