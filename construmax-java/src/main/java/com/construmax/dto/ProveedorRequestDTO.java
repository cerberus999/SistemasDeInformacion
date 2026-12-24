package com.construmax.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter @Setter @NoArgsConstructor
public class ProveedorRequestDTO {
    @NotBlank @Size(max = 200)
    private String razonSocial;
    @Size(max = 100)
    private String contacto;
}
