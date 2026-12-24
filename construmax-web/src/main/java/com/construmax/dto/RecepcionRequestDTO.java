package com.construmax.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.List;

/**
 * Solicitud para confirmar una recepción (A2 RF-05; contrato A4 §4.2):
 * {@code { "referencia": "REC-T01", "orden": "OC-E02", "usuario": "...", "lineas": [{ "nroLinea": 1,
 * "sku": "P001", "cantidad": 18, "unidad": "bolsas" }] }} con cabecera {@code Idempotency-Key: REC-T01}.
 * La referencia es la clave de idempotencia (A2 RN-04): mismo contenido → 200 DUPLICADA; contenido
 * distinto → 409 CLAVE_REUTILIZADA. Se aceptan también los nombres del prototipo A5
 * (referenciaExterna, idOrden por línea, cantidadRecibida).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecepcionRequestDTO {

    /** Número de remito o documento externo del proveedor (columna VARCHAR(40)). */
    @com.fasterxml.jackson.annotation.JsonAlias("referencia")
    @Size(max = 40, message = "La referencia externa no puede superar 40 caracteres")
    @Pattern(regexp = "[A-Za-z0-9._-]+",
             message = "La referencia solo admite letras, números, punto, guion y guion bajo")
    private String referenciaExterna;

    /** Orden de compra de todas las líneas (A4 §4.2); una línea puede indicar otra con idOrden. */
    @Size(max = 40)
    private String orden;

    /** Operador que registra. Se reemplaza por el usuario autenticado: no se confía en el cuerpo. */
    @Size(max = 100)
    private String usuario;

    /** Almacén de destino; si se omite se usa "Central". */
    @Size(max = 40)
    private String almacenId;

    @NotEmpty(message = "La recepción debe tener al menos una línea")
    @Valid
    private List<LineaRecepcionRequestDTO> lineas;
}
