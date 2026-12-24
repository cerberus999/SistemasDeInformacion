package com.construmax.controller;

import com.construmax.dto.OrdenDTO;
import com.construmax.dto.OrdenResumenDTO;
import com.construmax.service.OrdenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import java.util.List;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Consulta de órdenes de compra (solo lectura). */
@RestController
@RequestMapping("/api/ordenes")
@Validated
@Tag(name = "Órdenes", description = "Consulta de órdenes y pendientes por línea")
public class OrdenController {

    private final OrdenService ordenService;

    public OrdenController(OrdenService ordenService) {
        this.ordenService = ordenService;
    }

    @GetMapping
    @Operation(summary = "Listar órdenes de compra",
               description = "Más recientes primero. Parámetro opcional: estado (ej. APROBADA).")
    public List<OrdenResumenDTO> listar(
            @RequestParam(required = false)
            @Pattern(regexp = "[A-Za-z]{0,20}", message = "Estado inválido")
            String estado) {
        return ordenService.listar(estado);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar orden con líneas y pendientes")
    public OrdenDTO consultar(
            @PathVariable
            @Size(max = 40)
            @Pattern(regexp = "[A-Za-z0-9._-]+", message = "Formato de orden inválido")
            String id) {
        return ordenService.consultar(id);
    }
}
