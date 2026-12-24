package com.construmax.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.construmax.dto.AsistenteRequestDTO;
import com.construmax.dto.AsistenteResponseDTO;
import com.construmax.dto.ReposicionRequestDTO;
import com.construmax.dto.ReposicionResponseDTO;
import com.construmax.exception.GlobalExceptionHandler;
import com.construmax.service.AsistenteService;
import com.construmax.service.ReposicionService;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Prueba funcional A5: rutas HTTP reales con controladores, validación Bean,
 * serialización JSON y manejo de errores. Servicios simulados (la integración
 * de servicios reales se cubre en AsistenteIntegracionTest).
 */
@Tag("funcional")
@DisplayName("[FUNCIONAL] Rutas del motor y asistente con servicios simulados (A5)")
@WebMvcTest(controllers = {ReposicionController.class, AsistenteController.class})
@Import(GlobalExceptionHandler.class)
class ApiFuncionalTest {

    @Autowired private MockMvc mvc;
    @MockBean private ReposicionService reposicionService;
    @MockBean private AsistenteService asistenteService;

    private ReposicionResponseDTO respuestaMotor() {
        OffsetDateTime corte = OffsetDateTime.parse("2026-12-11T18:00:00-04:00");
        return ReposicionResponseDTO.builder()
                .sku("P003").nombreProducto("Tubo PVC").almacenId("Central").unidad("tubos")
                .corte(corte).snapshotId("snap-P003-Central-" + corte.toEpochSecond())
                .fuenteDatos("BD PostgreSQL").fisico(new BigDecimal("16"))
                .comprometidos(new BigDecimal("4")).disponible(new BigDecimal("12"))
                .entradasElegibles(new BigDecimal("6")).posicionProyectadaP(new BigDecimal("18"))
                .puntoReposicionS(new BigDecimal("18")).objetivoCoberturaSmax(new BigDecimal("24"))
                .brecha(new BigDecimal("6")).alertaStock(true).debeReponer(true)
                .decision("SUGERIR").cantidadSugeridaQ(new BigDecimal("10"))
                .motivo("P=18 <= s=18; Q=10 tubos").build();
    }

    private String casoJson() {
        return """
            {"sku":"P003","almacenId":"Central","corte":"2026-12-11T18:00:00-04:00",
             "fisicoOverride":16,"comprometidosOverride":4,"entradasElegiblesOverride":6}
            """;
    }

    @Test
    void motor_porRutaDevuelveDecisionCantidadUnidadFuenteYCorte() throws Exception {
        when(reposicionService.calcular(any(ReposicionRequestDTO.class))).thenReturn(respuestaMotor());
        mvc.perform(post("/api/reposicion/calcular").contentType(MediaType.APPLICATION_JSON).content(casoJson()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("P003"))
                .andExpect(jsonPath("$.almacenId").value("Central"))
                .andExpect(jsonPath("$.unidad").value("tubos"))
                .andExpect(jsonPath("$.decision").value("SUGERIR"))
                .andExpect(jsonPath("$.cantidadSugeridaQ").value(10))
                .andExpect(jsonPath("$.fuenteDatos").value("BD PostgreSQL"))
                .andExpect(jsonPath("$.corte").exists())
                .andExpect(jsonPath("$.snapshotId").exists());
    }

    @Test
    void asistenteConFallo_porRutaMantieneHechosDelMotor() throws Exception {
        ReposicionResponseDTO motor = respuestaMotor();
        AsistenteResponseDTO a = AsistenteResponseDTO.builder()
                .modo("LOCAL_FALLBACK").motivoModo("Falla simulada de IA").tipoConsulta("REPOSICION")
                .sku("P003").almacenId("Central")
                .snapshotId(motor.getSnapshotId()).corte(motor.getCorte()).fuenteDatos(motor.getFuenteDatos())
                .hechos(Map.of("decision", motor.getDecision(),
                        "cantidadSugeridaQ", motor.getCantidadSugeridaQ(), "unidad", motor.getUnidad()))
                .respuesta("Modo LOCAL. SKU P003, almacén Central. Decisión=SUGERIR. Cantidad sugerida=10 tubos. "
                        + "Fuente: BD PostgreSQL. Corte: 2026-12-11T18:00:00-04:00. Snapshot: " + motor.getSnapshotId())
                .validacionIa(false).build();
        when(asistenteService.consultar(any(AsistenteRequestDTO.class))).thenReturn(a);

        mvc.perform(post("/api/asistente/consultar").header("X-Rol", "COMPRAS").contentType(MediaType.APPLICATION_JSON).content("""
                {"tipoConsulta":"REPOSICION","sku":"P003","almacenId":"Central",
                 "simularFalloIa":true,"corte":"2026-12-11T18:00:00-04:00"}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modo").value("LOCAL_FALLBACK"))
                .andExpect(jsonPath("$.hechos.decision").value("SUGERIR"))
                .andExpect(jsonPath("$.hechos.cantidadSugeridaQ").value(10))
                .andExpect(jsonPath("$.hechos.unidad").value("tubos"))
                .andExpect(jsonPath("$.snapshotId").value(motor.getSnapshotId()))
                .andExpect(jsonPath("$.corte").exists())
                .andExpect(jsonPath("$.respuesta").value(org.hamcrest.Matchers.containsString("10 tubos")));
    }

    @Test
    void consultaAmbigua_porRutaPideAclaracion() throws Exception {
        when(asistenteService.consultar(any(AsistenteRequestDTO.class))).thenReturn(
                AsistenteResponseDTO.builder().modo("LOCAL_ERROR_FUENTE")
                        .respuesta("Indique tipoConsulta=EXISTENCIA o REPOSICION").build());
        mvc.perform(post("/api/asistente/consultar").header("X-Rol", "COMPRAS").contentType(MediaType.APPLICATION_JSON).content("""
                {"tipoConsulta":"","sku":"P003","almacenId":"Central"}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modo").value("LOCAL_ERROR_FUENTE"))
                .andExpect(jsonPath("$.respuesta").value(org.hamcrest.Matchers.containsString("tipoConsulta")));
    }

    @Test
    void datoInvalidoEnLaRuta_devuelve400() throws Exception {
        mvc.perform(post("/api/reposicion/calcular").contentType(MediaType.APPLICATION_JSON).content("""
                {"sku":"","almacenId":"Central"}
                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("VALIDACION_FALLIDA"));
    }
}
