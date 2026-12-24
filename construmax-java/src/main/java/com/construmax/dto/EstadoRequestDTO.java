package com.construmax.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Activación o desactivación (baja lógica) de un maestro. */
@Getter @Setter @NoArgsConstructor
public class EstadoRequestDTO {
    @NotBlank @Pattern(regexp = "ACTIVO|INACTIVO", message = "debe ser ACTIVO o INACTIVO")
    private String estado;
}
