package com.construmax.dto;

import lombok.*;

import java.time.OffsetDateTime;

/**
 * Respuesta de la confirmación de recepción. En un DUPLICADA el {@code id} es el de la
 * recepción original.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecepcionResponseDTO {

    /** Id de la recepción creada o ya existente; puede ser null en errores (409). */
    private String id;

    /** CONFIRMADA o DUPLICADA. */
    private String resultado;

    /** Referencia externa de la solicitud, para que el cliente correlacione. */
    private String referenciaExterna;

    /** Fecha y hora de la recepción almacenada. */
    private OffsetDateTime fecha;

    /** Mensaje descriptivo (duplicado o advertencia). */
    private String mensaje;
}
