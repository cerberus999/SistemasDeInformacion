package com.construmax.service;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.exception.AccesoDenegadoException;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Reglas sin base de datos: cantidad por tipo de movimiento (RF-06/RF-11) y permisos del asistente (RF-16, A4 P7). */
@Tag("unitaria")
@DisplayName("[UNITARIA] Reglas de cantidad por movimiento y permisos del asistente")
class ReglasMovimientoYPermisoTest {

    @Test
    @DisplayName("U-MOV-01 ENTRADA y SALIDA exigen cantidad > 0; AJUSTE admite signo pero no 0")
    void cantidadPorTipo() {
        assertThrows(IllegalArgumentException.class, () -> MovimientoService.validarCantidad("ENTRADA", BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> MovimientoService.validarCantidad("SALIDA", new BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class, () -> MovimientoService.validarCantidad("AJUSTE", new BigDecimal("0.000")));
        assertThrows(IllegalArgumentException.class, () -> MovimientoService.validarCantidad("SALIDA", new BigDecimal("1.2345")));
        assertDoesNotThrow(() -> MovimientoService.validarCantidad("AJUSTE", new BigDecimal("-3")));
        assertDoesNotThrow(() -> MovimientoService.validarCantidad("SALIDA", new BigDecimal("2.5")));
    }

    @Test
    @DisplayName("U-PER-01 Ventas consulta existencia pero no reposición; sin rol o rol ajeno: acceso denegado")
    void permisosDelAsistente() {
        assertDoesNotThrow(() -> PermisoAsistente.verificar("VENTAS", "EXISTENCIA"));
        assertDoesNotThrow(() -> PermisoAsistente.verificar("compras", "REPOSICION"));
        assertThrows(AccesoDenegadoException.class, () -> PermisoAsistente.verificar("VENTAS", "REPOSICION"));
        assertThrows(AccesoDenegadoException.class, () -> PermisoAsistente.verificar(null, "EXISTENCIA"));
        assertThrows(AccesoDenegadoException.class, () -> PermisoAsistente.verificar("INVITADO", "EXISTENCIA"));
    }

    @Test
    @DisplayName("U-ALE-01 Alerta de stock: físico igual o inferior al punto de pedido (RF-12, RN-06)")
    void reglaDeAlerta() {
        assertTrue(ExistenciaService.hayAlerta(new BigDecimal("18"), new BigDecimal("18")));
        assertTrue(ExistenciaService.hayAlerta(new BigDecimal("16"), new BigDecimal("18")));
        assertFalse(ExistenciaService.hayAlerta(new BigDecimal("16"), new BigDecimal("15")));
    }
}
