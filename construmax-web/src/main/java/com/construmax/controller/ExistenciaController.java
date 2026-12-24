package com.construmax.controller;

import com.construmax.dto.ExistenciaDTO;
import com.construmax.security.AuthInterceptor;
import com.construmax.security.Permisos;
import com.construmax.security.RequierePermiso;
import com.construmax.security.UsuarioAutenticado;
import com.construmax.service.BitacoraService;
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
 * Consulta de existencias (A2 RF-09). Si se omite {@code almacenId} se usa "Central".
 */
@RestController
@RequestMapping("/api/existencias")
@Tag(name = "Existencias", description = "Consulta y auditoría de saldos de inventario (A2 RF-09)")
public class ExistenciaController {

    private final ExistenciaService existenciaService;

    private final BitacoraService bitacora;

    public ExistenciaController(ExistenciaService existenciaService, BitacoraService bitacora) {
        this.existenciaService = existenciaService;
        this.bitacora = bitacora;
    }

    /** Inventario completo de un almacén; {@code soloBajos=true} filtra productos en alerta o agotados. */
    @GetMapping
    @Operation(summary = "Listar existencias de un almacén")
    public java.util.List<java.util.Map<String, Object>> listar(
            @RequestParam(value = "almacenId", required = false) String almacenId,
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "soloBajos", defaultValue = "false") boolean soloBajos) {
        return existenciaService.listar(almacenId, q, soloBajos);
    }

    /**
     * Devuelve el saldo almacenado. Disponible = físico - comprometidos; la alerta de
     * reposición se activa con saldo registrado (físico) <= punto de pedido (A2 RN-06).
     */
    @GetMapping("/{sku}")
    @Operation(
        summary     = "Consultar existencia de un producto",
        description = "Retorna el saldo físico almacenado, comprometidos, disponible "
                    + "y si el stock disponible está en zona de alerta de reposición (A2 RN-06)."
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
    @PostMapping("/{sku}/reconstruir")
    @RequierePermiso(Permisos.CONTEOS_AUTORIZAR)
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
            @RequestParam(value = "almacenId", required = false) String almacenId,
            @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado usuario) {

        ExistenciaDTO dto = existenciaService.reconstruirSaldoDesdeMovimientos(sku, almacenId);
        bitacora.registrar(usuario.username(), "SALDO_RECONSTRUIDO", "existencia", sku + "@" + dto.getAlmacenId(),
                "Saldo recalculado desde movimientos: " + dto.getFisico());
        return ResponseEntity.ok(dto);
    }
}
