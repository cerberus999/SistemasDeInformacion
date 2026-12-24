package com.construmax.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Resultado de una operación sin cuerpo propio (p. ej. ELIMINADO). */
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class OperacionDTO {
    private String resultado;
    private String mensaje;
}
