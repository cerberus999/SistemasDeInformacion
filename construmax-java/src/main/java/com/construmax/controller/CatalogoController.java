package com.construmax.controller;

import com.construmax.dto.CatalogoItemDTO;
import com.construmax.service.ProductoService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Catálogos auxiliares para los selectores del formulario de producto. */
@RestController
@RequestMapping("/api")
@Tag(name = "Catálogos", description = "Unidades de medida y categorías")
public class CatalogoController {
    private final ProductoService productoService;

    public CatalogoController(ProductoService productoService) {
        this.productoService = productoService;
    }

    @GetMapping("/unidades")
    public List<CatalogoItemDTO> unidades() { return productoService.unidades(); }

    @GetMapping("/categorias")
    public List<CatalogoItemDTO> categorias() { return productoService.categorias(); }
}
