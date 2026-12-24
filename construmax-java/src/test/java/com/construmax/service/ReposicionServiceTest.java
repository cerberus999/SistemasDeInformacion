package com.construmax.service;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.dto.ReposicionResponseDTO;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unitaria")
@DisplayName("[UNITARIA] Motor de reposición aislado (M01-M05, RF-14/RN-06)")
class ReposicionServiceTest {

    private ReposicionResponseDTO calc(BigDecimal fis, BigDecimal comp, BigDecimal ent, String d, int L, String ss, int R, String min, String mul) {
        return ReposicionService.calcularDesdeValores("snap-test", OffsetDateTime.parse("2026-12-11T18:00:00Z"),
                "P003","Tubo PVC","Central","tubos","test",
                fis, comp, ent, new BigDecimal(d), L, new BigDecimal(ss), R, new BigDecimal(min), new BigDecimal(mul),
                new BigDecimal("18"), new BigDecimal("10"));
    }

    @Test void m01_recomendacionPositiva() {
        var r = calc(new BigDecimal("16"), new BigDecimal("4"), new BigDecimal("6"), "2", 6, "6", 3, "10", "5");
        assertEquals("SUGERIR", r.getDecision());
        assertEquals(0, r.getCantidadSugeridaQ().compareTo(new BigDecimal("10")));
        assertTrue(r.isAlertaStock());
        assertFalse(r.isAlertaCritica());
        assertEquals(0, r.getPosicionProyectadaP().compareTo(new BigDecimal("18")));
    }

    @Test void m02_igualPuntoPedido_dispara() {
        var r = calc(new BigDecimal("16"), new BigDecimal("4"), new BigDecimal("6"), "2", 6, "6", 3, "10", "5");
        assertTrue(r.isDebeReponer());
        assertEquals(0, r.getPosicionProyectadaP().compareTo(r.getPuntoReposicionS()));
    }

    @Test void m03_sobrePuntoPedido_noSugiere() {
        var r = calc(new BigDecimal("17"), new BigDecimal("4"), new BigDecimal("6"), "2", 6, "6", 3, "10", "5");
        assertEquals("SIN_SUGERENCIA", r.getDecision());
        assertNull(r.getCantidadSugeridaQ());
        assertFalse(r.isDebeReponer());
    }

    @Test void m04_datoCriticoFaltante() {
        var r = ReposicionService.calcularDesdeValores("s", OffsetDateTime.parse("2026-12-11T18:00:00Z"),"P003","Tubo PVC","Central","tubos","test",
                new BigDecimal("16"), new BigDecimal("4"), new BigDecimal("6"), null, 6, new BigDecimal("6"), 3, new BigDecimal("10"), new BigDecimal("5"),
                new BigDecimal("18"), new BigDecimal("10"));
        assertEquals("DATOS_INSUFICIENTES", r.getDecision());
        assertTrue(r.getMotivo().contains("Faltan"));
    }

    @Test void m05_datoInvalido() {
        var r = calc(new BigDecimal("16"), new BigDecimal("4"), new BigDecimal("6"), "2", 6, "6", 3, "10", "0");
        assertEquals("DATO_INVALIDO", r.getDecision());
        assertTrue(r.getInvalidos().stream().anyMatch(s -> s.contains("multiplo")));
    }
}
