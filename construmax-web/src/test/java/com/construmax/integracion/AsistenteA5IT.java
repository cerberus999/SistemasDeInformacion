package com.construmax.integracion;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.IntegracionBase;
import com.construmax.service.AsistenteService;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Asistente híbrido A5 (§3) de extremo a extremo: pantalla -> API -> motor/existencias (PostgreSQL real)
 * -> proveedor IA OpenAI-compatible simulado -> validación -> respuesta. Cubre las tres guardas:
 * IA_REAL, LOCAL_FALLBACK y LOCAL_ERROR_FUENTE.
 */
class AsistenteA5IT extends IntegracionBase {

    /** Qué devuelve el proveedor IA simulado: "eco" (copia los hechos), "otroSku", "http500", "lento". */
    private static final AtomicReference<String> COMPORTAMIENTO = new AtomicReference<>("eco");
    private static final AtomicReference<String> ULTIMO_PROMPT = new AtomicReference<>();
    private static HttpServer ia;

    @Autowired private AsistenteService asistente;

    @BeforeAll
    static void iniciarIa() throws Exception {
        ia = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ia.createContext("/v1/chat/completions", ex -> {
            String cuerpo = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            ULTIMO_PROMPT.set(cuerpo);
            try {
                if ("http500".equals(COMPORTAMIENTO.get())) { ex.sendResponseHeaders(500, -1); ex.close(); return; }
                if ("lento".equals(COMPORTAMIENTO.get())) Thread.sleep(1500);
                JsonNode root = JSON.readTree(cuerpo);
                String prompt = root.at("/messages/1/content").asText();
                String json = prompt.substring(prompt.indexOf("HECHOS_JSON=") + 12, prompt.indexOf('\n', prompt.indexOf("HECHOS_JSON=")));
                JsonNode h = JSON.readTree(json);
                String texto = h.has("decision")
                        ? String.format("SKU: %s%nAlmacén: %s%nDecisión: %s%nCantidad: %s %s%nMotivo: %s%nFuente: %s%nCorte: %s",
                            h.path("sku").asText(), h.path("almacenId").asText(), h.path("decision").asText(),
                            h.path("cantidadSugeridaQ").asText(), h.path("unidad").asText(), h.path("motivo").asText(),
                            h.path("fuenteDatos").asText(), h.path("corte").asText())
                        : String.format("SKU: %s%nAlmacén: %s%nDisponible: %s%nAlerta: %s%nFuente: %s%nCorte: %s",
                            h.path("sku").asText(), h.path("almacenId").asText(), h.path("disponible").asText(),
                            h.path("alertaReposicion").asText(), h.path("fuente").asText(), h.path("corte").asText());
                if ("otroSku".equals(COMPORTAMIENTO.get())) texto += "\nTambién conviene revisar SIN-PTO.";
                byte[] out = JSON.writeValueAsBytes(Map.of("choices", List.of(Map.of("index", 0, "message", Map.of("role", "assistant", "content", texto)))));
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, out.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(out); }
            } catch (Exception e) {
                ex.sendResponseHeaders(500, -1); ex.close();
            }
        });
        ia.start();
    }

    @AfterAll
    static void detenerIa() { ia.stop(0); }

    private void conIa() {
        ReflectionTestUtils.setField(asistente, "baseUrl", "http://127.0.0.1:" + ia.getAddress().getPort() + "/v1");
        ReflectionTestUtils.setField(asistente, "timeoutMs", 1000L);
        COMPORTAMIENTO.set("eco");
    }

    @AfterEach
    void sinIa() { ReflectionTestUtils.setField(asistente, "baseUrl", ""); }

    private Map<String, Object> reposicion(boolean simular, Map<String, Object> datos) {
        return m("tipoConsulta", "REPOSICION", "sku", "P003", "almacenId", "Central", "corte", MotorA5IT.CORTE,
                "pregunta", "¿Debemos reponer?", "simularFalloIa", simular, "datosReposicion", datos);
    }

    private Resp consultar(String usuario, Map<String, Object> body) throws Exception {
        return post("/api/asistente/consultar", usuario, body);
    }

    // ---------- Guarda normal: IA_REAL ----------

    @Test
    void IA01_iaValidaDaIaRealConLaMismaInstantaneaYComprobacionLocal() throws Exception {
        conIa();
        Resp r = consultar("compras", reposicion(false, MotorA5IT.esc01()));
        assertEquals("IA_REAL", r.texto("modo"));
        assertTrue(r.body().path("validacionIa").asBoolean());
        assertEquals("snap-P003-Central-1797026400", r.texto("snapshotId"));
        assertEquals("SUGERIR", r.body().path("hechos").path("decision").asText());
        assertEquals(10, r.body().path("hechos").path("cantidadSugeridaQ").asInt());
        String resp = r.texto("respuesta");
        assertTrue(resp.startsWith("IA REAL (validada):"));
        assertTrue(resp.contains("[Comprobación local con los mismos hechos]") && resp.contains("Cantidad sugerida=10 tubos"), resp);
    }

    @Test
    void IA02_laIaRecibeSoloHechosAutorizadosSinCamposOperativos() throws Exception {
        conIa();
        consultar("compras", reposicion(false, MotorA5IT.esc01()));
        String prompt = JSON.readTree(ULTIMO_PROMPT.get()).at("/messages/1/content").asText();
        JsonNode h = JSON.readTree(prompt.substring(prompt.indexOf("HECHOS_JSON=") + 12, prompt.indexOf('\n', prompt.indexOf("HECHOS_JSON="))));
        for (String c : List.of("sku", "almacenId", "fisico", "comprometidos", "disponible", "posicionProyectadaP", "puntoReposicionS",
                "objetivoCoberturaSmax", "cantidadSugeridaQ", "decision", "motivo", "fuenteDatos", "corte")) assertTrue(h.has(c), "Falta " + c);
        for (String c : List.of("politica", "formula", "snapshotId", "faltantes", "invalidos", "debeReponer")) assertFalse(h.has(c), "No debe enviarse " + c);
    }

    @Test
    void IA03_existenciaConIaValidaIncluyeSaldoPuntoYEstado() throws Exception {
        conIa();
        Resp r = consultar("ventas", m("tipoConsulta", "EXISTENCIA", "sku", "P003", "almacenId", "Central"));
        assertEquals("IA_REAL", r.texto("modo"), r.texto("detalleValidacionIa"));
        var h = r.body().path("hechos");
        assertEquals(16, h.path("fisico").asInt());
        assertEquals(18, h.path("puntoPedido").asInt());
        assertEquals("BAJO_STOCK", h.path("estadoInventario").asText());
        assertTrue(r.texto("respuesta").contains("Estado de inventario=BAJO_STOCK"));
    }

    // ---------- Guarda falla IA: LOCAL_FALLBACK ----------

    @Test
    void FB01_simulacionDeFallaConservaLaInstantaneaDelMotor() throws Exception {
        conIa();
        ULTIMO_PROMPT.set(null);
        Resp motor = post("/api/reposicion/calcular", "compras", MotorA5IT.esc01());
        Resp r = consultar("compras", reposicion(true, MotorA5IT.esc01()));
        assertEquals("LOCAL_FALLBACK", r.texto("modo"));
        assertTrue(r.texto("motivoModo").contains("simulada"));
        assertEquals(motor.texto("snapshotId"), r.texto("snapshotId"));
        assertEquals(java.time.OffsetDateTime.parse(motor.texto("corte")).toInstant(), java.time.OffsetDateTime.parse(r.texto("corte")).toInstant());
        assertTrue(r.texto("respuesta").contains("Decisión=SUGERIR") && r.texto("respuesta").contains("Cantidad sugerida=10 tubos"));
        assertNull(ULTIMO_PROMPT.get(), "Con la simulación activada no se llama a la IA");
    }

    @Test
    void FB02_cambioControladoEnRespaldoMantieneSnapshotYPasaASinSugerencia() throws Exception {
        Map<String, Object> d = MotorA5IT.esc01();
        d.put("fisicoOverride", 17);
        Resp r = consultar("compras", reposicion(true, d));
        assertEquals("LOCAL_FALLBACK", r.texto("modo"));
        assertEquals("snap-P003-Central-1797026400", r.texto("snapshotId"));
        assertEquals("SIN_SUGERENCIA", r.body().path("hechos").path("decision").asText());
        assertTrue(r.body().path("hechos").path("alertaStock").asBoolean());
        assertTrue(r.texto("respuesta").contains("Cantidad sugerida=N/A"));
    }

    @Test
    void FB03_sinProveedorConfiguradoUsaRespaldoLocal() throws Exception {
        Resp r = consultar("compras", reposicion(false, MotorA5IT.esc01()));
        assertEquals("LOCAL_FALLBACK", r.texto("modo"));
        assertTrue(r.texto("motivoModo").contains("No hay proveedor IA configurado"));
    }

    @Test
    void FB04_errorHttpDelProveedorCaeAlRespaldo() throws Exception {
        conIa();
        COMPORTAMIENTO.set("http500");
        Resp r = consultar("compras", reposicion(false, MotorA5IT.esc01()));
        assertEquals("LOCAL_FALLBACK", r.texto("modo"));
        assertTrue(r.texto("motivoModo").contains("HTTP 500"), r.texto("motivoModo"));
        assertEquals("snap-P003-Central-1797026400", r.texto("snapshotId"));
    }

    @Test
    void FB05_timeoutDelProveedorCaeAlRespaldo() throws Exception {
        conIa();
        COMPORTAMIENTO.set("lento");
        Resp r = consultar("compras", reposicion(false, MotorA5IT.esc01()));
        assertEquals("LOCAL_FALLBACK", r.texto("modo"));
        assertTrue(r.texto("motivoModo").contains("Timeout"), r.texto("motivoModo"));
    }

    @Test
    void FB06_salidaQueMencionaOtroSkuDelCatalogoSeRechazaYSeGuardaElExtracto() throws Exception {
        post("/api/productos", "almacen", m("sku", "SIN-PTO", "nombre", "Otro", "idCategoria", 1, "idUnidad", 1));
        conIa();
        COMPORTAMIENTO.set("otroSku");
        Resp r = consultar("compras", reposicion(false, MotorA5IT.esc01()));
        assertEquals("LOCAL_FALLBACK", r.texto("modo"));
        assertFalse(r.body().path("validacionIa").asBoolean());
        assertTrue(r.texto("motivoModo").contains("menciona otro SKU: SIN-PTO"), r.texto("motivoModo"));
        assertTrue(r.texto("detalleValidacionIa").contains("salida IA:"), "Guarda el extracto de la IA");
    }

    // ---------- Guarda sin fuente: LOCAL_ERROR_FUENTE ----------

    @Test
    void ERR01_tipoDeConsultaAmbiguoPideAclaracionSinCifras() throws Exception {
        Resp r = consultar("ventas", m("tipoConsulta", "", "sku", "P003", "almacenId", "Central"));
        assertEquals(200, r.status());
        assertEquals("LOCAL_ERROR_FUENTE", r.texto("modo"));
        assertTrue(r.texto("respuesta").contains("Indique tipoConsulta=EXISTENCIA o REPOSICION"));
        assertTrue(r.body().path("hechos").isNull() || r.body().path("hechos").isMissingNode());
    }

    @Test
    void ERR02_skuNoIdentificablePideElCodigoSinCifras() throws Exception {
        conIa();
        ULTIMO_PROMPT.set(null);
        Resp r = consultar("ventas", m("tipoConsulta", "EXISTENCIA", "sku", "TUBO", "almacenId", "Central"));
        assertEquals("LOCAL_ERROR_FUENTE", r.texto("modo"));
        assertTrue(r.texto("respuesta").contains("Indique el código exacto del producto"));
        assertTrue(r.body().path("hechos").isNull() || r.body().path("hechos").isMissingNode());
        assertNull(ULTIMO_PROMPT.get(), "Sin fuente no se consulta a la IA");
    }

    @Test
    void ERR03_almacenInexistenteYCamposObligatorios() throws Exception {
        assertEquals("LOCAL_ERROR_FUENTE", consultar("ventas", m("tipoConsulta", "EXISTENCIA", "sku", "P003", "almacenId", "Marte")).texto("modo"));
        assertEquals(400, consultar("ventas", m("tipoConsulta", "EXISTENCIA", "sku", "", "almacenId", "Central")).status(), "sku es obligatorio");
    }

    // ---------- Permisos y trazabilidad ----------

    @Test
    void PERM01_reposicionRequierePermiso_existenciaNo() throws Exception {
        assertEquals(403, consultar("almacen", reposicion(true, MotorA5IT.esc01())).status());
        assertEquals(403, consultar("ventas", reposicion(true, MotorA5IT.esc01())).status());
        assertEquals(200, consultar("almacen", m("tipoConsulta", "EXISTENCIA", "sku", "P003", "almacenId", "Central")).status());
    }

    @Test
    void BIT01_cadaConsultaQuedaEnLaBitacoraConModoYSnapshot() throws Exception {
        consultar("compras", reposicion(true, MotorA5IT.esc01()));
        String d = jdbc.queryForObject("SELECT detalle FROM bitacora WHERE accion='ASISTENTE_CONSULTA' ORDER BY id DESC LIMIT 1", String.class);
        assertTrue(d.contains("modo=LOCAL_FALLBACK") && d.contains("snap-P003-Central-1797026400"), d);
    }
}
