package com.construmax.integracion;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.dto.MovimientoRequestDTO;
import com.construmax.dto.MovimientoResponseDTO;
import com.construmax.exception.ConflictoException;
import com.construmax.service.MovimientoService;
import com.construmax.soporte.BaseDatosPrueba;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Movimientos con persistencia real. Reales: MovimientoService, repositorios JPA y PostgreSQL.
 * Semilla: P001 Central físico 8 (apertura 20 − salida E01 12), 2 movimientos en el libro.
 */
@Tag("integracion")
@DisplayName("[INTEGRACION] Movimientos: saldo, libro e idempotencia en PostgreSQL (RF-06, RF-07, RF-08)")
class MovimientoPersistenciaTest extends BaseDatosPrueba {

    @Autowired private MovimientoService movimientos;

    private static MovimientoRequestDTO mov(String tipo, String cantidad, String ref) {
        MovimientoRequestDTO r = new MovimientoRequestDTO();
        r.setTipo(tipo); r.setSku("P001"); r.setAlmacenId("Central");
        r.setCantidad(new BigDecimal(cantidad)); r.setReferencia(ref); r.setUsuario("UALM-01");
        return r;
    }

    @Test
    @DisplayName("IT-MOV-01 Salida válida de 3: físico 8 → 5, un movimiento más con usuario y libro conciliado")
    void salidaValidaPersiste() {
        MovimientoResponseDTO r = movimientos.registrar(mov("SALIDA", "3", "IT-SAL-01"));
        assertEquals("REGISTRADO", r.getResultado());
        assertEquals(0, new BigDecimal("5").compareTo(fisicoEnBd("P001", "Central")));
        assertEquals(3, movimientosEnBd("P001", "Central"));
        assertEquals(0, fisicoEnBd("P001", "Central").compareTo(saldoDelLibro("P001", "Central")));
        assertEquals("UALM-01", jdbc.queryForObject(
                "SELECT usuario FROM movimiento_inventario WHERE idempotency_key = 'MOV:IT-SAL-01'", String.class));
    }

    @Test
    @DisplayName("IT-MOV-02 Salida de 9 con disponible 8: SALDO_INSUFICIENTE, saldo y libro sin cambios")
    void salidaInsuficienteNoEscribe() {
        ConflictoException ex = assertThrows(ConflictoException.class, () -> movimientos.registrar(mov("SALIDA", "9", "IT-SAL-02")));
        assertEquals("SALDO_INSUFICIENTE", ex.getCodigo());
        assertEquals(0, new BigDecimal("8").compareTo(fisicoEnBd("P001", "Central")));
        assertEquals(2, movimientosEnBd("P001", "Central"));
    }

    @Test
    @DisplayName("IT-MOV-03 Reenvío con la misma referencia: DUPLICADO, se aplica una sola vez")
    void reenvioIdempotente() {
        movimientos.registrar(mov("SALIDA", "3", "IT-SAL-03"));
        MovimientoResponseDTO segundo = movimientos.registrar(mov("SALIDA", "3", "IT-SAL-03"));
        assertEquals("DUPLICADO", segundo.getResultado());
        assertEquals(0, new BigDecimal("5").compareTo(fisicoEnBd("P001", "Central")));
        assertEquals(3, movimientosEnBd("P001", "Central"));
    }

    @Test
    @DisplayName("IT-MOV-04 Ajuste sin autorización: se rechaza y no modifica el saldo (RF-11, RN-05)")
    void ajusteSinAutorizacion() {
        assertThrows(IllegalArgumentException.class, () -> movimientos.registrar(mov("AJUSTE", "-2", "IT-AJU-01")));
        assertEquals(0, new BigDecimal("8").compareTo(fisicoEnBd("P001", "Central")));
        MovimientoRequestDTO autorizado = mov("AJUSTE", "-2", "IT-AJU-02");
        autorizado.setAutorizadoPor("ADM-01");
        assertEquals(0, new BigDecimal("6").compareTo(movimientos.registrar(autorizado).getSaldoNuevo()));
        assertEquals(0, fisicoEnBd("P001", "Central").compareTo(saldoDelLibro("P001", "Central")));
    }
}
