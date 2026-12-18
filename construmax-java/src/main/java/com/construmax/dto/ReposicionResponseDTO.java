package com.construmax.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Resultado completo y trazable del motor de reposición (A5). */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReposicionResponseDTO {
    private String sku;
    private String nombreProducto;
    private String almacenId;
    private String unidad;
    private OffsetDateTime corte;
    private String fuenteDatos;
    private String snapshotId;

    private BigDecimal fisico;
    private BigDecimal comprometidos;
    private BigDecimal disponible;
    private BigDecimal entradasElegibles;
    private Integer horizonteDias; // L

    private BigDecimal demandaDiaria;
    private Integer leadTimeDias;
    private BigDecimal stockSeguridad;
    private Integer revisionDias;
    private BigDecimal minimo;
    private BigDecimal multiplo;
    private BigDecimal puntoPedido;
    private BigDecimal umbralCritico;

    private BigDecimal posicionProyectadaP;
    private BigDecimal puntoReposicionS;
    private BigDecimal objetivoCoberturaSmax;
    private BigDecimal brecha;

    private boolean alertaStock;      // RN-06: fisico <= puntoPedido
    private boolean alertaCritica;    // disponible <= umbralCritico
    private boolean debeReponer;      // P <= s
    private String decision;          // SUGERIR | SIN_SUGERENCIA | DATOS_INSUFICIENTES | DATO_INVALIDO
    private BigDecimal cantidadSugeridaQ;
    private String motivo;

    @Builder.Default
    private List<String> faltantes = new ArrayList<>();
    @Builder.Default
    private List<String> invalidos = new ArrayList<>();

    private String politica;
    private String formula;
}
