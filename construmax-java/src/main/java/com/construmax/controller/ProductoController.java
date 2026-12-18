package com.construmax.controller;

import com.construmax.dto.ProductoResumenDTO;
import com.construmax.service.ProductoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Listado de productos activos para selectores (RF-01). */
@RestController
@RequestMapping("/api/productos")
@Tag(name = "Productos", description = "Catálogo de productos activos")
public class ProductoController {

    private final ProductoService productoService;

    public ProductoController(ProductoService productoService) {
        this.productoService = productoService;
    }

    @GetMapping
    @Operation(summary = "Listar productos activos")
    public List<ProductoResumenDTO> listar() {
        return productoService.listarActivos();
    }
}
