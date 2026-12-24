package com.construmax.service;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.dto.ReposicionResponseDTO;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Escenarios obligatorios ESC-01 a ESC-09 del A4 §5.4 (motor en aislamiento, sin base de datos).
 * Los esperados P, s, S, Q y alertas se copian de la tabla del A4, no se calculan con el código evaluado.
 * Base: físico 16, comprometidos 4, entradas 6, d=2, L=6, SS=6, R=3, mínimo 10, múltiplo 5, PP 18, umbral crítico 10.
 */
class EscenariosA4Test {

    private static BigDecimal n(String s) { return s == null || s.isBlank() ? null : new BigDecimal(s); }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource(delimiter = ';', nullValues = "-", textBlock = """
            # id     ; escenario                         ; fis; comp; ent; d ; L ; P  ; s  ; S  ; Q  ; RN06 ; critica ; decision
            ESC-01   ; Caso base                         ; 16 ; 4   ; 6  ; 2 ; 6 ; 18 ; 18 ; 24 ; 10 ; true ; false   ; SUGERIR
            ESC-02   ; Entrada en tránsito (4 de 6)      ; 20 ; 4   ; 2  ; 2 ; 6 ; 18 ; 18 ; 24 ; 10 ; false; false   ; SUGERIR
            ESC-03   ; Entrada en tránsito (2 de 6)      ; 18 ; 4   ; 4  ; 2 ; 6 ; 18 ; 18 ; 24 ; 10 ; true ; false   ; SUGERIR
            ESC-04   ; En el límite por encima           ; 17 ; 4   ; 6  ; 2 ; 6 ; 19 ; 18 ; 24 ; -  ; true ; false   ; SIN_SUGERENCIA
            ESC-05   ; Cambio de demanda d=1             ; 16 ; 4   ; 6  ; 1 ; 6 ; 18 ; 12 ; 15 ; -  ; true ; false   ; SIN_SUGERENCIA
            ESC-06   ; Cambio de demanda d=3             ; 16 ; 4   ; 6  ; 3 ; 6 ; 18 ; 24 ; 33 ; 15 ; true ; false   ; SUGERIR
            ESC-07   ; Cambio de demanda d=5             ; 16 ; 4   ; 6  ; 5 ; 6 ; 18 ; 36 ; 51 ; 35 ; true ; false   ; SUGERIR
            ESC-08   ; Dato crítico ausente (L)          ; 16 ; 4   ; 6  ; 2 ; - ; -  ; -  ; -  ; -  ; true ; false   ; DATOS_INSUFICIENTES
            ESC-09   ; Conteo E06 aprobado               ; 13 ; 4   ; 6  ; 2 ; 6 ; 15 ; 18 ; 24 ; 10 ; true ; true    ; SUGERIR
            """)
    void escenarioDelA4(String id, String escenario, String fis, String comp, String ent, String d, String L,
                        String P, String s, String S, String Q, boolean rn06, boolean critica, String decision) {
        ReposicionResponseDTO r = ReposicionService.calcularDesdeValores("snap-" + id, OffsetDateTime.parse("2026-12-11T18:00:00-04:00"),
                "P003", "Tubo PVC", "Central", "tubos", "A4 §5.4",
                n(fis), n(comp), n(ent), n(d), L == null ? null : Integer.valueOf(L), n("6"), 3, n("10"), n("5"), n("18"), n("10"));
        assertEquals(decision, r.getDecision(), id);
        assertEquals(rn06, r.isAlertaStock(), id + " alerta RN-06");
        assertEquals(critica, r.isAlertaCritica(), id + " alerta crítica");
        if (P != null) assertEquals(0, n(P).compareTo(r.getPosicionProyectadaP()), id + " P");
        if (s != null) assertEquals(0, n(s).compareTo(r.getPuntoReposicionS()), id + " s");
        if (S != null) assertEquals(0, n(S).compareTo(r.getObjetivoCoberturaSmax()), id + " S");
        if (Q == null) assertNull(r.getCantidadSugeridaQ(), id + " Q");
        else assertEquals(0, n(Q).compareTo(r.getCantidadSugeridaQ()), id + " Q");
        if ("ESC-08".equals(id)) assertTrue(r.getFaltantes().contains("leadTimeDias(L)"), "ESC-08 informa el faltante L");
    }
}
