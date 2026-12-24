package com.construmax.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Elemento de un catálogo auxiliar (unidad de medida o categoría) para los selectores. */
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class CatalogoItemDTO {
    private Integer id;
    private String nombre;
}
