package com.construmax.integracion;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.IntegracionBase;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Motor de reposición contra PostgreSQL real, según el dossier A5 §2:
 * ESC-01 (§2.3), cambio controlado (§2.4), situaciones alternativas (§2.5) y recepción parcial M06 (§2.6).
 */
class MotorA5IT extends IntegracionBase {

    static final String CORTE = "2026-12-11T18:00:00-04:00";

    /** Instantánea A4: saldos y entradas fijados por override; política leída de parametro_reposicion (V5). */
    static Map<String, Object> esc01() {
        return m("sku", "P003", "almacenId", "Central", "corte", CORTE,
                "fisicoOverride", 16, "comprometidosOverride", 4, "entradasElegiblesOverride", 6, "umbralCritico", 10);
    }

    private Resp calcular(Map<String, Object> body) throws Exception {
        return post("/api/reposicion/calcular", "compras", body);
    }

    @Test
    void ESC01_casoBaseReproduceElCalculoManual() throws Exception {
        Resp r = calcular(esc01());
        assertEquals(200, r.status());
        var b = r.body();
        assertEquals("SUGERIR", b.path("decision").asText());
        assertEquals(10, b.path("cantidadSugeridaQ").asInt());
        assertEquals("tubos", b.path("unidad").asText());
        assertEquals(12, b.path("disponible").asInt(), "16 - 4");
        assertEquals(18, b.path("posicionProyectadaP").asInt(), "12 + 6");
        assertEquals(18, b.path("puntoReposicionS").asInt(), "2*6 + 6");
        assertEquals(24, b.path("objetivoCoberturaSmax").asInt(), "2*(6+3) + 6");
        assertEquals(6, b.path("brecha").asInt(), "max(0, 24-18)");
        assertTrue(b.path("debeReponer").asBoolean(), "P 18 <= s 18: la igualdad dispara");
        assertTrue(b.path("alertaStock").asBoolean(), "16 <= 18");
        assertFalse(b.path("alertaCritica").asBoolean(), "12 > 10");
        assertEquals("snap-P003-Central-1797026400", b.path("snapshotId").asText());
        assertTrue(b.path("fuenteDatos").asText().contains("overrides=true"));
        assertTrue(b.path("fuenteDatos").asText().startsWith("BD PostgreSQL"));
    }

    @Test
    void ESC01_laPoliticaSeLeeDeParametroReposicionVigenteV5() throws Exception {
        var b = calcular(esc01()).body();
        assertEquals(2, b.path("demandaDiaria").asInt());
        assertEquals(6, b.path("leadTimeDias").asInt());
        assertEquals(6, b.path("stockSeguridad").asInt());
        assertEquals(3, b.path("revisionDias").asInt());
        assertEquals(10, b.path("minimo").asInt());
        assertEquals(5, b.path("multiplo").asInt());
        assertEquals(18, b.path("puntoPedido").asInt());
        assertEquals(10, b.path("umbralCritico").asInt());
    }

    @Test
    void CAMBIO_fisico17PasaASinSugerenciaYLaAlertaSeMantiene() throws Exception {
        Map<String, Object> body = esc01();
        body.put("fisicoOverride", 17);
        var b = calcular(body).body();
        assertEquals(19, b.path("posicionProyectadaP").asInt());
        assertEquals("SIN_SUGERENCIA", b.path("decision").asText());
        assertTrue(b.path("cantidadSugeridaQ").isNull());
        assertTrue(b.path("alertaStock").asBoolean(), "17 <= 18: señales distintas");
        assertEquals("snap-P003-Central-1797026400", b.path("snapshotId").asText(), "Mismo corte, misma instantánea");
    }

    @Test
    void ALT01_sinSugerenciaMuestraTodasLasCifras() throws Exception {
        Map<String, Object> body = esc01();
        body.put("fisicoOverride", 30);
        var b = calcular(body).body();
        assertEquals("SIN_SUGERENCIA", b.path("decision").asText());
        for (String c : List.of("posicionProyectadaP", "puntoReposicionS", "objetivoCoberturaSmax", "brecha")) assertFalse(b.path(c).isNull(), c);
        assertTrue(b.path("cantidadSugeridaQ").isNull());
    }

    @Test
    void ALT02_productoSinParametrosDaDatosInsuficientesYNoCalculaQ() throws Exception {
        post("/api/productos", "almacen", m("sku", "SIN-PARAM", "nombre", "Sin parámetros", "idCategoria", 1, "idUnidad", 1, "puntoPedido", 5));
        var b = calcular(m("sku", "SIN-PARAM", "almacenId", "Central", "corte", CORTE)).body();
        assertEquals("DATOS_INSUFICIENTES", b.path("decision").asText());
        assertTrue(b.path("cantidadSugeridaQ").isNull());
        String f = b.path("faltantes").toString();
        for (String x : List.of("demandaDiaria(d)", "leadTimeDias(L)", "stockSeguridad(SS)", "revisionDias(R)", "minimo", "multiplo")) assertTrue(f.contains(x), x);
        assertTrue(b.path("motivo").asText().contains("No se inventan valores"));
    }

    @Test
    void ALT03_datosInvalidosNoCalculanQ() throws Exception {
        for (Map.Entry<String, Object> caso : Map.<String, Object>of("leadTimeDias", 0, "multiplo", 0, "stockSeguridad", -1, "revisionDias", -2).entrySet()) {
            Map<String, Object> body = esc01();
            body.put(caso.getKey(), caso.getValue());
            var b = calcular(body).body();
            assertEquals("DATO_INVALIDO", b.path("decision").asText(), caso.getKey());
            assertTrue(b.path("cantidadSugeridaQ").isNull(), caso.getKey());
            assertFalse(b.path("invalidos").isEmpty(), caso.getKey());
        }
    }

    @Test
    void ALT04_corteMalFormadoDa400SinInstantaneaFalsa() throws Exception {
        Map<String, Object> body = esc01();
        body.put("corte", "11/12/2026 18:00");
        Resp r = calcular(body);
        assertEquals(400, r.status());
        assertEquals("DATO_INVALIDO", r.texto("title"));
        assertTrue(r.body().path("snapshotId").isMissingNode());
    }

    private void fechaPrevista(String orden, String fecha) {
        jdbc.update("UPDATE orden_compra SET fecha_entrega_prevista = ?::date WHERE id_orden = ?", fecha, orden);
    }

    @Test
    void FUENTE01_sinFechaDeEntregaPrevistaLaOrdenNoCuentaComoEntradaElegible() throws Exception {
        // A4 §5.2: entradas elegibles = órdenes aprobadas con entrega prevista <= corte + L. Las semillas no tienen fecha.
        var b = calcular(m("sku", "P003", "almacenId", "Central", "corte", CORTE)).body();
        assertEquals(16, b.path("fisico").asInt());
        assertEquals(4, b.path("comprometidos").asInt());
        assertEquals(10, b.path("umbralCritico").asInt(), "Umbral crítico de la existencia (Fig. 15)");
        assertEquals(0, b.path("entradasElegibles").asInt());
        assertEquals(30, b.path("entradasSinFechaPrevista").asInt(), "OC-E02 L2 (20) + OC-E03 L2 (10) sin fecha");
        assertTrue(b.path("motivo").asText().contains("sin fecha de entrega prevista"));
        assertTrue(b.path("fuenteDatos").asText().contains("overrides=false"));
        // P = 12 + 0 = 12 <= s = 18; S = 24; brecha 12; Q = ceil(max(12,10)/5)*5 = 15
        assertEquals("SUGERIR", b.path("decision").asText());
        assertEquals(15, b.path("cantidadSugeridaQ").asInt());
    }

    @Test
    void FUENTE01b_soloCuentaLaEntregaPrevistaDentroDeCortePlusL() throws Exception {
        fechaPrevista("OC-E02", "2026-12-15");   // <= 11/12 + 6 días = 17/12: elegible
        fechaPrevista("OC-E03", "2026-12-20");   // > 17/12: fuera del horizonte
        var b = calcular(m("sku", "P003", "almacenId", "Central", "corte", CORTE)).body();
        assertEquals(20, b.path("entradasElegibles").asInt());
        assertEquals("SIN_SUGERENCIA", b.path("decision").asText(), "P = 12 + 20 = 32 > s = 18");
    }

    @Test
    void FUENTE02_lasOrdenesBorradorOCerradasNoCuentanComoEntradas() throws Exception {
        for (String o : List.of("OC-E02", "OC-E03", "OC-E04", "OC-E05")) fechaPrevista(o, "2026-12-12");
        // OC-E04 (BORRADOR) trae P001 x50 y OC-E05 (CERRADA) trae P002: no deben sumarse.
        assertEquals(30, calcular(m("sku", "P001", "almacenId", "Central", "corte", CORTE)).body().path("entradasElegibles").asInt(), "Solo OC-E02 L1 (30)");
        assertEquals(40, calcular(m("sku", "P002", "almacenId", "Central", "corte", CORTE)).body().path("entradasElegibles").asInt(), "Solo OC-E03 L1 (40)");
    }

    @Test
    void FUENTE03_unaRecepcionParcialReduceLasEntradasElegibles() throws Exception {
        fechaPrevista("OC-E02", "2026-12-12");
        fechaPrevista("OC-E03", "2026-12-12");
        post("/api/recepciones", "almacen", recepcion("R-ENT", "P003", "OC-E02", 2, 5));
        var b = calcular(m("sku", "P003", "almacenId", "Central", "corte", CORTE)).body();
        assertEquals(25, b.path("entradasElegibles").asInt());
        assertEquals(21, b.path("fisico").asInt());
    }

    @Test
    void FUENTE04_lasEntradasSeCuentanPorAlmacenDeDestino() throws Exception {
        fechaPrevista("OC-E02", "2026-12-12");
        fechaPrevista("OC-E03", "2026-12-12");
        jdbc.update("UPDATE orden_compra SET almacen_id = 'Norte' WHERE id_orden = 'OC-E03'");
        assertEquals(20, calcular(m("sku", "P003", "almacenId", "Central", "corte", CORTE)).body().path("entradasElegibles").asInt(),
                "OC-E03 va a Norte: no cuenta para Central");
    }

    @Test
    void PARAM01_losParametrosSonPorAlmacenYVigentesAlCorte() throws Exception {
        // Norte no tiene existencia ni parámetros de P003: no se inventan.
        var n = calcular(m("sku", "P003", "almacenId", "Norte", "corte", CORTE)).body();
        assertEquals("DATOS_INSUFICIENTES", n.path("decision").asText());
        assertTrue(n.path("faltantes").toString().contains("existencia"));
        assertTrue(n.path("faltantes").toString().contains("demandaDiaria(d)"));
        // Un parámetro con vigencia posterior al corte no se aplica.
        jdbc.update("""
                INSERT INTO parametro_reposicion (sku, almacen_id, demanda_diaria, lead_time_dias, stock_seguridad, revision_dias, minimo, multiplo, vigente_desde)
                VALUES ('P003','Central', 5, 6, 6, 3, 10, 5, DATE '2026-12-20')""");
        assertEquals(2, calcular(esc01()).body().path("demandaDiaria").asInt(), "Al 11/12 rige d=2");
        Map<String, Object> despues = esc01();
        despues.put("corte", "2026-12-21T18:00:00-04:00");
        assertEquals(5, calcular(despues).body().path("demandaDiaria").asInt(), "Al 21/12 rige d=5");
    }

    @Test
    void SUG01_cadaDecisionQuedaFotografiadaEnSugerenciaReposicionConSuAlerta() throws Exception {
        Resp r = calcular(esc01());
        long id = r.body().path("idSugerencia").asLong();
        var f = jdbc.queryForMap("SELECT * FROM sugerencia_reposicion WHERE id_sugerencia = ?", id);
        assertEquals("SUGERIR", f.get("decision"));
        assertEquals(18, ((Number) f.get("posicion_p")).intValue());
        assertEquals(18, ((Number) f.get("punto_s")).intValue());
        assertEquals(24, ((Number) f.get("objetivo_s")).intValue());
        assertEquals(6, ((Number) f.get("brecha")).intValue());
        assertEquals(10, ((Number) f.get("cantidad_sugerida")).intValue());
        assertEquals("snap-P003-Central-1797026400", f.get("snapshot_id"));
        assertEquals(Boolean.TRUE, f.get("con_overrides"));
        assertEquals("compras", f.get("usuario"));
        Long alerta = jdbc.queryForObject("SELECT id_alerta FROM alerta WHERE sku='P003' AND almacen_id='Central'", Long.class);
        assertEquals(alerta, ((Number) f.get("id_alerta")).longValue(), "Fig. 15: la sugerencia referencia la alerta (opcional)");
        // Si mañana cambian los parámetros, la fotografía de hoy no cambia (A4 §3.6).
        jdbc.update("UPDATE parametro_reposicion SET demanda_diaria = 9 WHERE sku='P003'");
        assertEquals(10, jdbc.queryForObject("SELECT cantidad_sugerida FROM sugerencia_reposicion WHERE id_sugerencia = ?", Integer.class, id));
        // Los faltantes quedan registrados cuando no se calcula Q.
        Map<String, Object> sinL = esc01();
        sinL.put("leadTimeDias", 0);
        long id2 = calcular(sinL).body().path("idSugerencia").asLong();
        assertTrue(jdbc.queryForObject("SELECT faltante FROM sugerencia_reposicion WHERE id_sugerencia = ?", String.class, id2).contains("leadTimeDias"));
    }

    @Test
    void SNAP01_mismaEntradaYCorteDanLaMismaInstantanea_otroCorteOtra() throws Exception {
        String a = calcular(esc01()).texto("snapshotId");
        assertEquals(a, calcular(esc01()).texto("snapshotId"));
        Map<String, Object> otro = esc01();
        otro.put("corte", "2026-12-12T18:00:00-04:00");
        assertNotEquals(a, calcular(otro).texto("snapshotId"));
    }

    @Test
    void ERR01_skuOAlmacenInexistentesDan404() throws Exception {
        assertEquals(404, calcular(m("sku", "NOEXISTE", "almacenId", "Central")).status());
        assertEquals(404, calcular(m("sku", "P003", "almacenId", "Marte")).status());
        assertEquals(400, calcular(m("sku", "", "almacenId", "Central")).status());
    }

    @Test
    void M06_recepcionParcialA5DemoYReenvioDuplicadoConElMismoId() throws Exception {
        Map<String, Object> body = m("referenciaExterna", "A5-DEMO-REC-01", "almacenId", "Central",
                "lineas", List.of(m("sku", "P001", "idOrden", "OC-E02", "nroLinea", 1, "cantidadRecibida", 6, "unidad", "bolsas")));
        Resp a = post("/api/recepciones", "almacen", body);
        assertEquals(201, a.status());
        assertEquals("CONFIRMADA", a.texto("resultado"), "Nombre del prototipo A5 (compatibilidad)");
        assertEquals("CONFIRMADA", a.texto("estado"), "Nombre del contrato A4");
        assertEquals(14.0, saldo("P001", "Central"), "físico 8 -> 14");
        var l = get("/api/ordenes/OC-E02", "almacen").body().path("lineas").get(0);
        assertEquals(6, l.path("recibidaAcum").asInt(), "recibidaAcum 0 -> 6");
        assertEquals(24, l.path("pendiente").asInt(), "pendiente 30 -> 24");
        Resp b = post("/api/recepciones", "almacen", body);
        assertEquals(200, b.status());
        assertEquals("DUPLICADA", b.texto("resultado"));
        assertEquals(a.texto("id"), b.texto("id"), "Mismo id de recepción");
        assertEquals(14.0, saldo("P001", "Central"), "Sin doble contabilización");
        assertEquals(6, jdbc.queryForObject("SELECT recibida_acum FROM linea_orden WHERE id_orden='OC-E02' AND nro_linea=1", Integer.class));
    }

    @Test
    void PERM01_elMotorRequierePermisoDeReposiciones() throws Exception {
        assertEquals(403, post("/api/reposicion/calcular", "almacen", esc01()).status());
        assertEquals(403, post("/api/reposicion/calcular", "ventas", esc01()).status());
        assertEquals(200, post("/api/reposicion/calcular", "administracion", esc01()).status());
    }
}
