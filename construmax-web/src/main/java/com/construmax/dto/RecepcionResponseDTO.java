package com.construmax.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Respuesta del contrato A4 §4.2:
 * {@code { "estado": "CONFIRMADA", "idRecepcion": "...", "lineas": [{ "nroLinea": 1, "cantidad": 18,
 * "saldo": 26, "pendiente": 12 }], "movimientos": [..], "corte": "..." }}.
 * En DUPLICADA se devuelve el resultado previo (mismo idRecepcion y movimientos; saldo y pendiente vigentes).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecepcionResponseDTO {

    /** CONFIRMADA o DUPLICADA. */
    private String estado;
    /** Id de la recepción creada o ya existente. */
    private String idRecepcion;
    /** Referencia externa (clave de idempotencia). */
    private String referencia;
    /** Resultado por línea: cantidad recibida, saldo del producto y pendiente de la línea de orden. */
    @Builder.Default
    private List<Linea> lineas = new ArrayList<>();
    /** Movimientos ENTRADA generados (uno por línea). */
    @Builder.Default
    private List<Long> movimientos = new ArrayList<>();
    /** Momento en que se confirmó la recepción. */
    private OffsetDateTime corte;
    /** Mensaje para el usuario. */
    private String mensaje;

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class Linea {
        private Integer nroDet;
        private String idOrden;
        private Integer nroLinea;
        private String sku;
        private BigDecimal cantidad;
        private BigDecimal saldo;
        private BigDecimal pendiente;
    }

    // ---- Nombres del prototipo A5 (se mantienen para clientes existentes) ----
    @JsonProperty("resultado")
    public String getResultado() { return estado; }

    @JsonProperty("id")
    public String getId() { return idRecepcion; }

    @JsonProperty("referenciaExterna")
    public String getReferenciaExterna() { return referencia; }

    @JsonProperty("fecha")
    public OffsetDateTime getFecha() { return corte; }
}
