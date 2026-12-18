package com.construmax.controller;

import com.construmax.dto.RecepcionRequestDTO;
import com.construmax.dto.RecepcionResponseDTO;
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
 * Confirmación de recepciones de mercadería (RF-05). 201 si es nueva, 200 si es duplicada,
 * 409 por clave reutilizada o exceso sobre lo pendiente.
 */
@RestController
@RequestMapping("/api/recepciones")
@Tag(name = "Recepciones", description = "Gestión de recepciones de mercadería (RF-05, RN-01, RN-02)")
public class RecepcionController {

    private final RecepcionService recepcionService;

    public RecepcionController(RecepcionService recepcionService) {
        this.recepcionService = recepcionService;
    }

    /**
     * Confirma una recepción de forma idempotente. {@code referenciaExterna} es la clave:
     * con la misma referencia y contenido se responde 200 DUPLICADA sin crear registro (RN-01).
     */
    @PostMapping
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
            @Valid @RequestBody RecepcionRequestDTO request) {

        RecepcionResponseDTO response = recepcionService.confirmarRecepcion(request);

        HttpStatus status = "DUPLICADA".equals(response.getResultado())
                ? HttpStatus.OK
                : HttpStatus.CREATED;

        return ResponseEntity.status(status).body(response);
    }
}
