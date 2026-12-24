package com.construmax.funcional;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.construmax.soporte.BaseDatosPrueba;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Respaldo local del asistente por la ruta real. Reales: rutas, permisos, AsistenteService, ReposicionService,
 * JPA y PostgreSQL. Simulada: la falla del proveedor de IA (simularFalloIa=true); en el perfil de prueba no
 * hay proveedor configurado, así que ninguna prueba depende de Ollama.
 */
@Tag("funcional")
@AutoConfigureMockMvc
@DisplayName("[FUNCIONAL] Asistente: respaldo local con los hechos del motor y acceso por rol (RF-16, RF-17, RN-07)")
class AsistenteLocalFuncionalTest extends BaseDatosPrueba {

    private static final String CASO = """
        {"sku":"P003","almacenId":"Central","corte":"2026-12-11T18:00:00-04:00",
         "fisicoOverride":16,"comprometidosOverride":4,"entradasElegiblesOverride":6,"umbralCritico":10}""";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;

    private String consulta(String tipo) {
        return """
            {"tipoConsulta":"%s","sku":"P003","almacenId":"Central","corte":"2026-12-11T18:00:00-04:00",
             "simularFalloIa":true,"datosReposicion":%s}""".formatted(tipo, CASO);
    }

    private int totalMovimientos() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario", Integer.class);
    }

    @Test
    @DisplayName("FT-ASI-01 Falla de IA simulada: LOCAL_FALLBACK con la misma decisión, cantidad, unidad, snapshot y corte del motor")
    void respaldoLocalConservaLosHechosDelMotor() throws Exception {
        int antes = totalMovimientos();
        JsonNode motor = json.readTree(mvc.perform(post("/api/reposicion/calcular").contentType(MediaType.APPLICATION_JSON).content(CASO))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertEquals("SUGERIR", motor.get("decision").asText());
        assertEquals(10, motor.get("cantidadSugeridaQ").asInt());

        mvc.perform(post("/api/asistente/consultar").header("X-Rol", "COMPRAS")
                        .contentType(MediaType.APPLICATION_JSON).content(consulta("REPOSICION")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modo").value("LOCAL_FALLBACK"))
                .andExpect(jsonPath("$.validacionIa").value(false))
                .andExpect(jsonPath("$.hechos.decision").value(motor.get("decision").asText()))
                .andExpect(jsonPath("$.hechos.cantidadSugeridaQ").value(motor.get("cantidadSugeridaQ").asInt()))
                .andExpect(jsonPath("$.hechos.unidad").value("tubos"))
                .andExpect(jsonPath("$.snapshotId").value(motor.get("snapshotId").asText()))
                .andExpect(jsonPath("$.respuesta", containsString("Modo LOCAL")))
                .andExpect(jsonPath("$.respuesta", containsString("10 tubos")))
                .andExpect(jsonPath("$.respuesta", containsString("Corte: 2026-12-11T18:00-04:00")));
        assertEquals(antes, totalMovimientos(), "RN-07: el asistente no modifica el inventario");
    }

    @Test
    @DisplayName("FT-ASI-02 Acceso: sin rol 403; VENTAS no consulta reposición (403) pero sí existencia (200)")
    void accesoPorRol() throws Exception {
        mvc.perform(post("/api/asistente/consultar").contentType(MediaType.APPLICATION_JSON).content(consulta("REPOSICION")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.codigo").value("ACCESO_DENEGADO"))
                .andExpect(jsonPath("$.hechos").doesNotExist());
        mvc.perform(post("/api/asistente/consultar").header("X-Rol", "VENTAS").contentType(MediaType.APPLICATION_JSON).content(consulta("REPOSICION")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.detail", containsString("REPOSICION")));
        mvc.perform(post("/api/asistente/consultar").header("X-Rol", "VENTAS").contentType(MediaType.APPLICATION_JSON).content(consulta("EXISTENCIA")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modo").value("LOCAL_FALLBACK"))
                .andExpect(jsonPath("$.hechos.disponible").value(12))
                .andExpect(jsonPath("$.hechos.fuente").value(containsString("BD PostgreSQL")));
    }
}
