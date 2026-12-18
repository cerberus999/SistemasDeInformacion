package com.construmax.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter @Setter @NoArgsConstructor
public class AsistenteRequestDTO {
    /** No @NotBlank: el servicio distingue una consulta ambigua y pide aclaración. */
    private String tipoConsulta; // EXISTENCIA | REPOSICION
    @NotBlank @Size(max=20)
    private String sku;
    @Size(max=40)
    private String almacenId = "Central";
    @Size(max=500)
    private String pregunta;
    /** Corte ISO-8601 opcional; se propaga al motor para compartir la instantánea. */
    @Size(max = 40)
    private String corte;
    /** Demo A5: fuerza fallo controlado del proveedor IA sin alterar la instantánea. */
    private boolean simularFalloIa;
    /** Opcional: sobrescribe para demo controlada del motor. */
    private ReposicionRequestDTO datosReposicion;
}
