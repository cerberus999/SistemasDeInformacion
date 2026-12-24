package com.construmax.funcional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.construmax.soporte.BaseDatosPrueba;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * CP-06 del A4 (evento E04): salida de 15 varillas (P002) con saldo 12 en Central. Se rechaza y el saldo y el
 * historial quedan iguales. Reales: rutas /api/movimientos y /api/existencias, servicios, JPA y PostgreSQL.
 */
@Tag("funcional")
@AutoConfigureMockMvc
@DisplayName("[FUNCIONAL] Rechazo de salida insuficiente con saldo e historial conservados (RF-06, CP-06)")
class SalidaInsuficienteFuncionalTest extends BaseDatosPrueba {

    @Autowired private MockMvc mvc;

    private static String salida(String cantidad, String ref) {
        return """
            {"tipo":"SALIDA","sku":"P002","almacenId":"Central","cantidad":%s,"referencia":"%s","usuario":"UALM-01","motivo":"Despacho obra"}
            """.formatted(cantidad, ref);
    }

    @Test
    @DisplayName("FT-MOV-01 Salida 15 con saldo 12: 409 SALDO_INSUFICIENTE; saldo 12 y 1 movimiento en pantalla y en la BD")
    void salidaInsuficienteConservaSaldoEHistorial() throws Exception {
        mvc.perform(get("/api/existencias/P002").param("almacenId", "Central")).andExpect(jsonPath("$.fisico").value(12));
        mvc.perform(get("/api/movimientos").param("sku", "P002").param("almacenId", "Central")).andExpect(jsonPath("$", hasSize(1)));

        mvc.perform(post("/api/movimientos").contentType(MediaType.APPLICATION_JSON).content(salida("15", "E04")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("SALDO_INSUFICIENTE"))
                .andExpect(jsonPath("$.detail", containsString("supera el disponible 12")));

        mvc.perform(get("/api/existencias/P002").param("almacenId", "Central")).andExpect(jsonPath("$.fisico").value(12));
        mvc.perform(get("/api/movimientos").param("sku", "P002").param("almacenId", "Central")).andExpect(jsonPath("$", hasSize(1)));
        assertEquals(0, new BigDecimal("12").compareTo(fisicoEnBd("P002", "Central")));
        assertEquals(1, movimientosEnBd("P002", "Central"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario WHERE idempotency_key='MOV:E04'", Integer.class));
    }

    @Test
    @DisplayName("FT-MOV-02 Salida válida de 5: 201, saldo 12 → 7 y el historial muestra −5 con su usuario")
    void salidaValidaCambiaSaldoEHistorial() throws Exception {
        mvc.perform(post("/api/movimientos").contentType(MediaType.APPLICATION_JSON).content(salida("5", "FT-SAL-02")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.resultado").value("REGISTRADO"))
                .andExpect(jsonPath("$.saldoAnterior").value(12))
                .andExpect(jsonPath("$.saldoNuevo").value(7))
                .andExpect(jsonPath("$.alertaReposicion").value(true)); // 7 <= PP 8
        mvc.perform(get("/api/movimientos").param("sku", "P002").param("almacenId", "Central"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].efecto").value(-5))
                .andExpect(jsonPath("$[0].usuario").value("UALM-01"));
        assertEquals(0, new BigDecimal("7").compareTo(fisicoEnBd("P002", "Central")));
        assertEquals(0, fisicoEnBd("P002", "Central").compareTo(saldoDelLibro("P002", "Central")));
    }

    @Test
    @DisplayName("FT-MOV-03 Ajuste desde rol ALMACEN: 403; con ADMINISTRACION y autorizador: 201")
    void ajusteRequiereAdministracion() throws Exception {
        String ajuste = """
            {"tipo":"AJUSTE","sku":"P002","almacenId":"Central","cantidad":-2,"referencia":"FT-AJU-01","usuario":"UALM-01","autorizadoPor":"ADM-01","motivo":"Conteo"}
            """;
        mvc.perform(post("/api/movimientos").header("X-Rol", "ALMACEN").contentType(MediaType.APPLICATION_JSON).content(ajuste))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ACCESO_DENEGADO"));
        assertEquals(0, new BigDecimal("12").compareTo(fisicoEnBd("P002", "Central")));
        mvc.perform(post("/api/movimientos").header("X-Rol", "ADMINISTRACION").contentType(MediaType.APPLICATION_JSON).content(ajuste))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.saldoNuevo").value(10));
    }
}
