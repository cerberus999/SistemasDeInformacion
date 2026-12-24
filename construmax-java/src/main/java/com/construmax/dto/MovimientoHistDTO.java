package com.construmax.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Fila del historial: efecto con signo sobre el saldo físico y documento de origen. */
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MovimientoHistDTO {
    private Long id;
    private OffsetDateTime fecha;
    private String tipo;
    private BigDecimal efecto;
    private String origen;
    private String referencia;
    private String usuario;
    private String autorizadoPor;
}
