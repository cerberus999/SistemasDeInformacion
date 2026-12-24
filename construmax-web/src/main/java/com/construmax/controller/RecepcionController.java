package com.construmax.controller;

import com.construmax.dto.RecepcionRequestDTO;
import com.construmax.dto.RecepcionResponseDTO;
import com.construmax.security.AuthInterceptor;
import com.construmax.security.Permisos;
import com.construmax.security.RequierePermiso;
import com.construmax.security.UsuarioAutenticado;
import com.construmax.service.RecepcionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Confirmación de recepciones de mercadería (A2 RF-05). 201 si es nueva, 200 si es duplicada,
 * 409 por clave reutilizada o exceso sobre lo pendiente.
 */
@RestController
@RequestMapping("/api/recepciones")
@Tag(name = "Recepciones", description = "Gestión de recepciones de mercadería (A2 RF-05, A2 RN-04, A2 RN-02)")
public class RecepcionController {

    private final RecepcionService recepcionService;

    public RecepcionController(RecepcionService recepcionService) {
        this.recepcionService = recepcionService;
    }

    /**
     * Confirma una recepción de forma idempotente. {@code referenciaExterna} es la clave:
     * con la misma referencia y contenido se responde 200 DUPLICADA sin crear registro (A2 RN-04).
     */
    @PostMapping
    @RequierePermiso(Permisos.MOVIMIENTOS_REGISTRAR)
    @Operation(
        summary     = "Confirmar recepción de mercadería",
        description = "Registra el ingreso físico de artículos al almacén. "
                    + "Es idempotente: reenvíos con la misma referencia y contenido retornan 200 DUPLICADA."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "201",
                     description  = "Recepción confirmada",
                     content      = @Content(schema = @Schema(implementation = RecepcionResponseDTO.class))),
        @ApiResponse(responseCode = "200",
                     description  = "Recepción duplicada idéntica (ya registrada)",
                     content      = @Content(schema = @Schema(implementation = RecepcionResponseDTO.class))),
        @ApiResponse(responseCode = "409",
                     description  = "Conflicto: clave reutilizada con contenido distinto "
                                  + "o cantidad excede la pendiente de la orden"),
        @ApiResponse(responseCode = "400", description = "Datos de entrada inválidos"),
        @ApiResponse(responseCode = "404", description = "SKU o línea de orden no encontrada")
    })
    public ResponseEntity<RecepcionResponseDTO> confirmarRecepcion(
            @Valid @RequestBody RecepcionRequestDTO request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado usuario) {

        // A4 §4.2: la cabecera Idempotency-Key y la referencia del cuerpo deben coincidir.
        String clave = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.trim();
        if (clave != null) {
            if (request.getReferenciaExterna() == null || request.getReferenciaExterna().isBlank()) request.setReferenciaExterna(clave);
            else if (!clave.equals(request.getReferenciaExterna().trim())) {
                throw new com.construmax.exception.NegocioException("VALIDACION",
                        "La cabecera Idempotency-Key (" + clave + ") no coincide con la referencia del cuerpo (" + request.getReferenciaExterna() + ").");
            }
        }
        request.setUsuario(usuario.username());

        RecepcionResponseDTO response = recepcionService.confirmarRecepcion(request);
        HttpStatus status = "DUPLICADA".equals(response.getEstado()) ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(response);
    }

    /** Recuperación segura (A4 §4.4): si se perdió la respuesta, consulte la referencia antes de reintentar. */
    @GetMapping("/{referencia}")
    @Operation(summary = "Consultar una recepción por su referencia (por ejemplo REC-T01)")
    public RecepcionResponseDTO consultar(@PathVariable String referencia) {
        return recepcionService.consultarPorReferencia(referencia);
    }
}
