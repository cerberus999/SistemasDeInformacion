package com.construmax.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Resultado de registrar un movimiento: REGISTRADO o DUPLICADO (reenvío idempotente). */
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class MovimientoResponseDTO {
    private Long id;
    private String resultado;
    private String tipo;
    private String sku;
    private String almacenId;
    private BigDecimal cantidad;
    private BigDecimal saldoAnterior;
    private BigDecimal saldoNuevo;
    private BigDecimal disponible;
    private BigDecimal puntoPedido;
    private boolean alertaReposicion;
    private OffsetDateTime fecha;
    private String mensaje;
}
