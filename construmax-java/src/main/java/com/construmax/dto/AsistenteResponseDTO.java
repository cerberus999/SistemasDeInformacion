package com.construmax.dto;

import java.time.OffsetDateTime;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AsistenteResponseDTO {
    private String modo; // IA_REAL | LOCAL_FALLBACK | LOCAL_ERROR_FUENTE
    private String motivoModo;
    private String tipoConsulta;
    private String sku;
    private String almacenId;
    private String snapshotId;
    private OffsetDateTime corte;
    private String fuenteDatos;
    private Map<String, Object> hechos;
    private String respuesta;
    private boolean validacionIa; // true si salida IA pasó contrato
    private String detalleValidacionIa;
}
