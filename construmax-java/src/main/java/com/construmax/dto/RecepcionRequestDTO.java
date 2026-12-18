package com.construmax.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.List;

/**
 * Solicitud para confirmar una recepción (RF-05). {@code referenciaExterna} es la clave de
 * idempotencia: misma referencia y contenido da 200 DUPLICADA (RN-01, RN-03); misma
 * referencia con contenido distinto da 409 CLAVE_REUTILIZADA.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecepcionRequestDTO {

    /** Número de remito o documento externo del proveedor (columna VARCHAR(40)). */
    @NotBlank(message = "La referencia externa es obligatoria")
    @Size(max = 40, message = "La referencia externa no puede superar 40 caracteres")
    @Pattern(regexp = "[A-Za-z0-9._-]+",
             message = "La referencia solo admite letras, números, punto, guion y guion bajo")
    private String referenciaExterna;

    /** Operador o sistema que registra la recepción; se guarda para auditoría. */
    @NotBlank(message = "El campo usuario es obligatorio")
    @Size(max = 100)
    private String usuario;

    /** Almacén de destino; si se omite se usa "Central". */
    @Size(max = 40)
    private String almacenId;

    @NotEmpty(message = "La recepción debe tener al menos una línea")
    @Valid
    private List<LineaRecepcionRequestDTO> lineas;
}
