package com.construmax.domain;

import java.io.Serializable;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Clave de {@link ParametroReposicion}: producto + almacén + fecha de vigencia (A4 Fig. 15). */
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode
public class ParametroReposicionId implements Serializable {
    private String producto;
    private String almacenId;
    private LocalDate vigenteDe;
}
