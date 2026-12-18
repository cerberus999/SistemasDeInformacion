package com.construmax.controller;

import com.construmax.dto.ExistenciaDTO;
import com.construmax.service.ExistenciaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Consulta de existencias (RF-07). Si se omite {@code almacenId} se usa "Central".
 */
@RestController
@RequestMapping("/api/existencias")
@Tag(name = "Existencias", description = "Consulta y auditoría de saldos de inventario (RF-07)")
public class ExistenciaController {

    private final ExistenciaService existenciaService;

    public ExistenciaController(ExistenciaService existenciaService) {
        this.existenciaService = existenciaService;
    }

    /**
     * Devuelve el saldo almacenado. Disponible = físico - comprometidos; la alerta de
     * reposición se activa con disponible <= punto de pedido (RN-05).
     */
    @GetMapping("/{sku}")
    @Operation(
        summary     = "Consultar existencia de un producto",
        description = "Retorna el saldo físico almacenado, comprometidos, disponible "
                    + "y si el stock disponible está en zona de alerta de reposición (RN-05)."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200",
                     description  = "Existencia consultada",
                     content      = @Content(schema = @Schema(implementation = ExistenciaDTO.class))),
        @ApiResponse(responseCode = "404", description = "SKU no encontrado")
    })
    public ResponseEntity<ExistenciaDTO> consultar(
            @Parameter(description = "SKU del producto", required = true, example = "CEM-42-KG")
            @PathVariable String sku,

            @Parameter(description = "Almacén a consultar (omitir para usar 'Central')")
            @RequestParam(value = "almacenId", required = false) String almacenId) {

        ExistenciaDTO dto = existenciaService.consultarExistencia(sku, almacenId);
        return ResponseEntity.ok(dto);
    }

    /**
     * Recalcula el saldo físico sumando los movimientos y actualiza {@code existencia.fisico}.
     * Escribe en base de datos aunque sea GET; repetirlo da el mismo saldo.
     */
    @GetMapping("/{sku}/reconstruir")
    @Operation(
        summary     = "Reconstruir saldo desde movimientos",
        description = "Recalcula fisico sumando todos los movimientos del almacén "
                    + "y actualiza la tabla existencia. Útil para auditorías o correcciones."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200",
                     description  = "Saldo reconstruido",
                     content      = @Content(schema = @Schema(implementation = ExistenciaDTO.class))),
        @ApiResponse(responseCode = "404", description = "SKU no encontrado")
    })
    public ResponseEntity<ExistenciaDTO> reconstruir(
            @Parameter(description = "SKU del producto", required = true, example = "CEM-42-KG")
            @PathVariable String sku,

            @Parameter(description = "Almacén a reconstruir (omitir para usar 'Central')")
            @RequestParam(value = "almacenId", required = false) String almacenId) {

        ExistenciaDTO dto = existenciaService.reconstruirSaldoDesdeMovimientos(sku, almacenId);
        return ResponseEntity.ok(dto);
    }
}
