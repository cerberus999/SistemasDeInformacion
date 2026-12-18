package com.construmax.controller;

import com.construmax.dto.AlmacenDTO;
import com.construmax.service.AlmacenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Listado de almacenes (solo lectura). */
@RestController
@RequestMapping("/api/almacenes")
@Validated
@Tag(name = "Almacenes", description = "Catálogo de almacenes")
public class AlmacenController {

    private final AlmacenService almacenService;

    public AlmacenController(AlmacenService almacenService) {
        this.almacenService = almacenService;
    }

    @GetMapping
    @Operation(summary = "Listar almacenes", description = "Parámetro opcional: estado (ACTIVO o INACTIVO).")
    public List<AlmacenDTO> listar(
            @RequestParam(required = false)
            @Pattern(regexp = "[A-Za-z]{0,20}", message = "Estado inválido")
            String estado) {
        return almacenService.listar(estado);
    }
}
