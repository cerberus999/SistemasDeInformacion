package com.construmax.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Solicitud de cálculo de reposición (A5 motor).
 * Permite sobrescribir parámetros/datos para demostrar recalculo controlado.
 */
@Getter
@Setter
@NoArgsConstructor
public class ReposicionRequestDTO {
    @NotBlank
    @Size(max = 20)
    private String sku;

    @Size(max = 40)
    private String almacenId = "Central";

    /** Corte ISO-8601 opcional (solo referencia de la instantánea mostrada). */
    private String corte;

    @Digits(integer = 9, fraction = 3)
    @DecimalMin(value = "0.000", inclusive = true)
    private BigDecimal demandaDiaria;      // d

    @Digits(integer = 4, fraction = 0)
    private Integer leadTimeDias;           // L

    @Digits(integer = 9, fraction = 3)
    private BigDecimal stockSeguridad;      // SS

    @Digits(integer = 4, fraction = 0)
    private Integer revisionDias;           // R

    @Digits(integer = 9, fraction = 3)
    private BigDecimal minimo;

    @Digits(integer = 9, fraction = 3)
    private BigDecimal multiplo;

    @Digits(integer = 9, fraction = 3)
    private BigDecimal umbralCritico;       // opcional; si null usa punto_pedido

    /** Override para demo (cambio controlado). Null = usar BD. */
    @Digits(integer = 9, fraction = 3)
    private BigDecimal fisicoOverride;
    @Digits(integer = 9, fraction = 3)
    private BigDecimal comprometidosOverride;
    @Digits(integer = 9, fraction = 3)
    private BigDecimal entradasElegiblesOverride;
}
