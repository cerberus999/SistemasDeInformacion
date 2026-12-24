package com.construmax.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Movimiento manual de inventario (RF-06). ENTRADA y SALIDA llevan cantidad positiva; AJUSTE lleva
 * el signo de la corrección (+ sobrante, − faltante). La referencia es la clave de idempotencia.
 */
@Getter @Setter @NoArgsConstructor
public class MovimientoRequestDTO {
    @NotBlank @Pattern(regexp = "ENTRADA|SALIDA|AJUSTE", message = "debe ser ENTRADA, SALIDA o AJUSTE")
    private String tipo;
    @NotBlank @Size(max = 20)
    private String sku;
    @NotBlank @Size(max = 40)
    private String almacenId;
    @NotNull @Digits(integer = 9, fraction = 3)
    private BigDecimal cantidad;
    @NotBlank @Size(max = 40) @Pattern(regexp = "^[A-Za-z0-9._-]+$", message = "solo letras, dígitos, punto, guion y guion bajo")
    private String referencia;
    @Size(max = 100)
    private String motivo;
    @NotBlank @Size(max = 100)
    private String usuario;
    /** Obligatorio en AJUSTE (RF-11, RN-05): quién autoriza la corrección. */
    @Size(max = 100)
    private String autorizadoPor;
}
