package com.construmax.integracion;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.dto.ExistenciaDTO;
import com.construmax.dto.LineaRecepcionRequestDTO;
import com.construmax.dto.RecepcionRequestDTO;
import com.construmax.dto.ReposicionRequestDTO;
import com.construmax.dto.ReposicionResponseDTO;
import com.construmax.service.ExistenciaService;
import com.construmax.service.RecepcionService;
import com.construmax.service.ReposicionService;
import com.construmax.soporte.BaseDatosPrueba;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Reposición con persistencia real. Reales: ReposicionService, RecepcionService, ExistenciaService,
 * repositorios JPA y PostgreSQL (construmax_test con V1..V6). Sin simulaciones.
 *
 * Esperados calculados a mano desde la semilla (V2, V3, V5), no desde el código:
 *   P003 Central: físico 16, comprometidos 4 → disponible 12.
 *   Entradas elegibles (órdenes APROBADAS con pendiente): OC-E02 L2 20 + OC-E03 L2 10 = 30.
 *   P = 12 + 30 = 42; s = d·L + SS = 2·6 + 6 = 18; S = 2·(6+3) + 6 = 24.
 */
@Tag("integracion")
@DisplayName("[INTEGRACION] Reposición leída de PostgreSQL y efecto de recepciones (RF-14, RF-05, RN-06)")
class ReposicionPersistenciaTest extends BaseDatosPrueba {

    private static final String CORTE = "2026-12-21T10:00:00-04:00";

    @Autowired private ReposicionService motor;
    @Autowired private RecepcionService recepciones;
    @Autowired private ExistenciaService existencias;

    private ReposicionResponseDTO calcularP003() {
        ReposicionRequestDTO r = new ReposicionRequestDTO();
        r.setSku("P003");
        r.setAlmacenId("Central");
        r.setCorte(CORTE);
        return motor.calcular(r);
    }

    private static void igual(String esperado, BigDecimal obtenido) {
        assertNotNull(obtenido);
        assertEquals(0, new BigDecimal(esperado).compareTo(obtenido), "esperado " + esperado + ", obtenido " + obtenido);
    }

    @Test
    @DisplayName("IT-REP-01 Consulta real de P003/Central sin overrides: datos de la BD y SIN_SUGERENCIA")
    void consultaRealDesdeLaBase() {
        ReposicionResponseDTO r = calcularP003();
        igual("16", r.getFisico());
        igual("4", r.getComprometidos());
        igual("30", r.getEntradasElegibles());
        igual("42", r.getPosicionProyectadaP());
        igual("18", r.getPuntoReposicionS());
        assertEquals("SIN_SUGERENCIA", r.getDecision());
        assertNull(r.getCantidadSugeridaQ());
        assertTrue(r.isAlertaStock(), "16 <= 18: la alerta sigue aunque no se sugiera compra");
        assertEquals("tubos", r.getUnidad());
        assertTrue(r.getFuenteDatos().contains("overrides=false"));
        assertEquals("snap-P003-Central-" + java.time.OffsetDateTime.parse(CORTE).toEpochSecond(), r.getSnapshotId());
    }

    @Test
    @DisplayName("IT-REP-02 Recepción parcial de 15 tubos: sube el físico, baja lo pendiente y P no cambia (sin doble conteo)")
    void recepcionParcialNoSeCuentaDosVeces() {
        recepciones.confirmarRecepcion(RecepcionRequestDTO.builder()
                .referenciaExterna("IT-REC-01").usuario("UALM-01").almacenId("Central")
                .lineas(List.of(LineaRecepcionRequestDTO.builder().sku("P003").idOrden("OC-E02").nroLinea(2)
                        .cantidadRecibida(new BigDecimal("15")).unidad("tubos").build()))
                .build());

        igual("31", fisicoEnBd("P003", "Central"));
        igual("15", jdbc.queryForObject("SELECT recibida_acum FROM linea_orden WHERE id_orden='OC-E02' AND nro_linea=2", BigDecimal.class));
        ReposicionResponseDTO r = calcularP003();
        igual("31", r.getFisico());
        igual("15", r.getEntradasElegibles()); // 5 pendientes de OC-E02 + 10 de OC-E03
        igual("42", r.getPosicionProyectadaP()); // 27 + 15: lo recibido salió de "en tránsito"
        assertEquals("SIN_SUGERENCIA", r.getDecision());
    }

    @Test
    @DisplayName("IT-REP-03 Si las órdenes dejan de ser elegibles (ANULADAS), P cae a 12 y el motor sugiere 15 tubos")
    void ordenQueDejaDeSerElegible() {
        jdbc.update("UPDATE orden_compra SET estado = 'ANULADA' WHERE id IN ('OC-E02','OC-E03')");
        ReposicionResponseDTO r = calcularP003();
        igual("0", r.getEntradasElegibles());
        igual("12", r.getPosicionProyectadaP());
        igual("12", r.getBrecha()); // S 24 − P 12
        assertEquals("SUGERIR", r.getDecision());
        igual("15", r.getCantidadSugeridaQ()); // ceil(max(12, 10) / 5) · 5
    }

    @Test
    @DisplayName("IT-ALE-01 (D-01) La alerta de la consulta de existencias coincide con la del motor")
    void alertaCoherenteEntreExistenciaYMotor() {
        // Caso que distinguía las dos reglas: físico 20 > PP 18, pero disponible 16 <= 18.
        jdbc.update("UPDATE existencia SET fisico = 20 WHERE sku = 'P003' AND almacen_id = 'Central'");
        ExistenciaDTO e = existencias.consultarExistencia("P003", "Central");
        ReposicionResponseDTO r = calcularP003();
        assertFalse(e.isAlertaReposicion());
        assertEquals(r.isAlertaStock(), e.isAlertaReposicion());
    }
}
