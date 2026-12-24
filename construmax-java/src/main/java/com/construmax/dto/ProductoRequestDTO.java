package com.construmax.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Alta o modificación de producto. En la modificación el SKU de la ruta manda y este campo se ignora. */
@Getter @Setter @NoArgsConstructor
public class ProductoRequestDTO {
    @Size(max = 20)
    @Pattern(regexp = "^[A-Za-z0-9-]*$", message = "solo letras, dígitos y guiones")
    private String sku;

    @NotBlank @Size(max = 150)
    private String nombre;

    private Integer idCategoria;

    @NotNull(message = "la unidad de medida es obligatoria")
    private Integer idUnidad;

    @NotNull @DecimalMin(value = "0", message = "no puede ser negativo") @Digits(integer = 9, fraction = 3)
    private BigDecimal puntoPedido;
}
