package com.construmax.integracion;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.IntegracionBase;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

/** Módulo 3: movimientos de inventario (pruebas obligatorias CP-01, CP-02 y CP-03). */
class MovimientosIT extends IntegracionBase {

    private Map<String, Object> salida(String sku, Object cant, String ref) {
        return m("sku", sku, "almacenId", "Central", "cantidad", cant, "referencia", ref, "observacion", "prueba");
    }

    @Test
    void CP01_recepcionParcialDe18DeUnPedidoDe30DejaDocePendientes() throws Exception {
        Resp r = post("/api/recepciones", "almacen", recepcion("REC-T01", "P001", "OC-E02", 1, 18));
        assertEquals(201, r.status());
        assertEquals("CONFIRMADA", r.texto("resultado"));
        var linea = get("/api/ordenes/OC-E02", "almacen").body().path("lineas").get(0);
        assertEquals(30, linea.path("cantidadPedida").asInt());
        assertEquals(18, linea.path("recibidaAcum").asInt());
        assertEquals(12, linea.path("pendiente").asInt());
        assertEquals(26.0, saldo("P001", "Central"), "8 existentes + 18 recibidas");
        assertEquals("APROBADA", get("/api/ordenes/OC-E02", "almacen").texto("estado"), "La orden sigue abierta");
    }

    @Test
    void CP02_salidaDe15Con12DisponiblesEsRechazadaYElSaldoNoCambia() throws Exception {
        assertEquals(16.0, saldo("P003", "Central"));
        Resp r = post("/api/movimientos/salidas", "almacen", salida("P003", 15, "SAL-T02"));
        assertEquals(422, r.status());
        assertEquals("STOCK_INSUFICIENTE", r.texto("codigo"));
        assertTrue(r.texto("detail").contains("15") && r.texto("detail").contains("12"), r.texto("detail"));
        assertEquals(16.0, saldo("P003", "Central"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario WHERE idempotency_key='SAL:SAL-T02'", Integer.class));
    }

    @Test
    void CP03_reenviarUnMovimientoRegistradoLoIdentificaComoDuplicadoSinReprocesar() throws Exception {
        assertEquals(201, post("/api/recepciones", "almacen", recepcion("REC-T01", "P001", "OC-E02", 1, 18)).status());
        double antes = saldo("P001", "Central");
        int movs = jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario", Integer.class);
        Resp r = post("/api/recepciones", "almacen", recepcion("REC-T01", "P001", "OC-E02", 1, 18));
        assertEquals(200, r.status());
        assertEquals("DUPLICADA", r.texto("resultado"));
        assertEquals(antes, saldo("P001", "Central"));
        assertEquals(movs, jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario", Integer.class));
        assertEquals(18, get("/api/ordenes/OC-E02", "almacen").body().path("lineas").get(0).path("recibidaAcum").asInt());
    }

    @Test
    void CP03b_salidaDuplicadaNoDescuentaDosVeces() throws Exception {
        assertEquals(201, post("/api/movimientos/salidas", "almacen", salida("P003", 5, "SAL-DUP")).status());
        assertEquals(11.0, saldo("P003", "Central"));
        Resp d = post("/api/movimientos/salidas", "almacen", salida("P003", 5, "SAL-DUP"));
        assertEquals(200, d.status());
        assertEquals("DUPLICADA", d.texto("resultado"));
        assertEquals(11.0, saldo("P003", "Central"));
    }

    @Test
    void MOV01_claveReutilizadaConOtroContenidoEsConflicto() throws Exception {
        post("/api/movimientos/salidas", "almacen", salida("P003", 5, "SAL-X"));
        Resp r = post("/api/movimientos/salidas", "almacen", salida("P003", 6, "SAL-X"));
        assertEquals(409, r.status());
        assertEquals("CLAVE_REUTILIZADA", r.texto("codigo"));
        post("/api/recepciones", "almacen", recepcion("REC-Q", "P001", "OC-E02", 1, 5));
        assertEquals(409, post("/api/recepciones", "almacen", recepcion("REC-Q", "P001", "OC-E02", 1, 6)).status());
    }

    @Test
    void MOV02_salidaValidaDescuentaSaldoYQuedaEnHistorialConUsuario() throws Exception {
        Resp r = post("/api/movimientos/salidas", "almacen", salida("P003", 12, "SAL-OK"));
        assertEquals(201, r.status());
        assertEquals(4.0, saldo("P003", "Central"));
        assertEquals(0, r.body().path("disponible").asInt());
        var h = get("/api/movimientos?sku=P003&tipo=SALIDA", "ventas").body();
        assertEquals(2, h.size(), "SAL-OK y la salida E05 del A2");
        assertEquals("almacen", h.get(0).path("usuario").asText());
        assertEquals(12, h.get(0).path("cantidad").asInt());
    }

    @Test
    void MOV03_validaEntradasInvalidas() throws Exception {
        // A4 CP-05: cantidad 0, negativa o mal formada → 400 VALIDACION, sin escribir.
        for (Object[] c : new Object[][]{{0, "R1"}, {-3, "R2"}, {1.2345, "R3"}, {1, ""}, {1, "con espacios"}}) {
            Resp r = post("/api/movimientos/salidas", "almacen", salida("P003", c[0], (String) c[1]));
            assertEquals(400, r.status(), String.valueOf(c[0]) + "/" + c[1]);
            assertEquals("VALIDACION", r.texto("estado"));
        }
        assertEquals(400, post("/api/movimientos/salidas", "almacen", "{\"sku\":\"P003\",\"cantidad\":\"texto\",\"referencia\":\"R-T\"}").status());
        assertEquals(16.0, saldo("P003", "Central"));
        assertEquals(404, post("/api/movimientos/salidas", "almacen", salida("NOEXISTE", 1, "R4")).status());
        assertEquals(422, post("/api/movimientos/salidas", "almacen", m("sku", "P003", "almacenId", "Sur", "cantidad", 1, "referencia", "R5")).status());
        assertEquals(404, post("/api/movimientos/salidas", "almacen", m("sku", "P003", "almacenId", "Inexistente", "cantidad", 1, "referencia", "R6")).status());
    }

    @Test
    void MOV04_salidaSinRegistroDeExistenciaEsRechazada() throws Exception {
        Resp r = post("/api/movimientos/salidas", "almacen", m("sku", "P003", "almacenId", "Norte", "cantidad", 1, "referencia", "R7"));
        assertEquals(422, r.status());
        assertEquals("STOCK_INSUFICIENTE", r.texto("codigo"));
    }

    @Test
    void MOV05_recepcionNoPuedeSuperarLoPendienteNiUsarOrdenBorradorNiOtroProducto() throws Exception {
        assertEquals(409, post("/api/recepciones", "almacen", recepcion("R-EXC", "P001", "OC-E02", 1, 31)).status());
        Resp bor = post("/api/recepciones", "almacen", recepcion("R-BOR", "P001", "OC-E04", 1, 1));
        assertEquals(422, bor.status());
        assertEquals("ORDEN_NO_RECIBIBLE", bor.texto("codigo"));
        assertEquals("SKU_NO_COINCIDE", post("/api/recepciones", "almacen", recepcion("R-SKU", "P002", "OC-E02", 1, 1)).texto("codigo"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM recepcion", Integer.class), "Nada debe quedar registrado");
    }

    @Test
    void MOV06_recepcionesSucesivasCompletanLaOrdenYLaCierranComoRecibida() throws Exception {
        post("/api/recepciones", "almacen", recepcion("R-A", "P001", "OC-E02", 1, 18));
        post("/api/recepciones", "almacen", recepcion("R-B", "P001", "OC-E02", 1, 12));
        assertEquals("APROBADA", get("/api/ordenes/OC-E02", "almacen").texto("estado"), "Falta la línea de P003");
        post("/api/recepciones", "almacen", recepcion("R-C", "P003", "OC-E02", 2, 20));
        assertEquals("RECIBIDA", get("/api/ordenes/OC-E02", "almacen").texto("estado"));
        assertEquals(36.0, saldo("P003", "Central"));
    }

    @Test
    void MOV07_entradaDirectaSinOrdenYPermisos() throws Exception {
        Resp r = post("/api/recepciones", "almacen", m("referenciaExterna", "ENT-1", "almacenId", "Central", "lineas", List.of(m("sku", "P002", "cantidadRecibida", 3))));
        assertEquals(201, r.status());
        assertEquals(15.0, saldo("P002", "Central"));
        assertEquals(403, post("/api/recepciones", "ventas", recepcion("R-Z", "P001", "OC-E02", 1, 1)).status());
        assertEquals(403, post("/api/movimientos/salidas", "compras", salida("P003", 1, "R-Y")).status());
    }

    @Test
    void MOV08_validacionDeCuerpoDeRecepcion() throws Exception {
        assertEquals(400, post("/api/recepciones", "almacen", m("referenciaExterna", "bad ref!", "lineas", List.of(m("sku", "P001", "cantidadRecibida", 1)))).status());
        assertEquals(400, post("/api/recepciones", "almacen", m("referenciaExterna", "R-V", "lineas", List.of())).status());
        assertEquals(400, post("/api/recepciones", "almacen", m("referenciaExterna", "R-V", "lineas", List.of(m("sku", "P001", "cantidadRecibida", -2)))).status());
    }

    @Test
    void MOV09_historialMantieneTodosLosMovimientosOrdenadosYFiltrables() throws Exception {
        post("/api/recepciones", "almacen", recepcion("R-H", "P001", "OC-E02", 1, 4));
        post("/api/movimientos/salidas", "almacen", salida("P001", 2, "S-H"));
        var todos = get("/api/movimientos?limite=50", "ventas").body();
        assertTrue(todos.size() >= 7);
        assertEquals("SALIDA", todos.get(0).path("tipo").asText(), "El más reciente primero");
        assertEquals(1, get("/api/movimientos?sku=P001&tipo=ENTRADA", "ventas").body().size());
    }

    // ---------- Contrato del A4 §4.2 y casos CP-01 a CP-12 del A4 §4.4 ----------

    private Map<String, Object> recepcionA4(String ref, int nroLinea, String sku, Object cantidad) {
        return m("referencia", ref, "orden", "OC-E02", "usuario", "U-ALM-01",
                "lineas", List.of(m("nroLinea", nroLinea, "sku", sku, "cantidad", cantidad, "unidad", "bolsas")));
    }

    @Test
    void A4_CP01_contratoDeRecepcionConIdempotencyKeyDevuelveSaldo26YPendiente12() throws Exception {
        Resp r = call("POST", "/api/recepciones", "almacen", recepcionA4("REC-T01", 1, "P001", 18), Map.of("Idempotency-Key", "REC-T01"));
        assertEquals(201, r.status());
        assertEquals("CONFIRMADA", r.texto("estado"));
        assertFalse(r.texto("idRecepcion").isBlank());
        var l = r.body().path("lineas").get(0);
        assertEquals(1, l.path("nroLinea").asInt());
        assertEquals(18, l.path("cantidad").asInt());
        assertEquals(26, l.path("saldo").asInt());
        assertEquals(12, l.path("pendiente").asInt());
        assertEquals(1, r.body().path("movimientos").size());
        assertFalse(r.texto("corte").isBlank());
        // El usuario se toma de la sesión, no del cuerpo.
        assertEquals("almacen", jdbc.queryForObject("SELECT usuario FROM recepcion WHERE referencia_externa='REC-T01'", String.class));
        // Fig. 14: el movimiento queda vinculado a su línea de recepción (1 - 0..1).
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM movimiento_inventario m JOIN linea_recepcion lr
                  ON lr.id_recepcion = m.id_recepcion AND lr.nro_det = m.nro_det WHERE lr.id_recepcion = ?""", Integer.class, r.texto("idRecepcion")));
    }

    @Test
    void A4_CP02_reenvioIdenticoDevuelveElResultadoPrevioSinDuplicar() throws Exception {
        Resp a = call("POST", "/api/recepciones", "almacen", recepcionA4("REC-T01", 1, "P001", 18), Map.of("Idempotency-Key", "REC-T01"));
        Resp b = call("POST", "/api/recepciones", "almacen", recepcionA4("REC-T01", 1, "P001", 18), Map.of("Idempotency-Key", "REC-T01"));
        assertEquals(200, b.status());
        assertEquals("DUPLICADA", b.texto("estado"));
        assertEquals(a.texto("idRecepcion"), b.texto("idRecepcion"));
        assertEquals(a.body().path("movimientos"), b.body().path("movimientos"));
        assertEquals(26.0, saldo("P001", "Central"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario WHERE idempotency_key LIKE 'REC-T01:%'", Integer.class));
    }

    @Test
    void A4_CP03_referenciaReutilizadaConOtraCantidadEsClaveReutilizadaYNoEscribe() throws Exception {
        post("/api/recepciones", "almacen", recepcionA4("REC-T01", 1, "P001", 18));
        Resp r = post("/api/recepciones", "almacen", recepcionA4("REC-T01", 1, "P001", 10));
        assertEquals(409, r.status());
        assertEquals("CLAVE_REUTILIZADA", r.texto("estado"));
        assertEquals(26.0, saldo("P001", "Central"));
    }

    @Test
    void A4_CP04_limiteExactoTreintaConfirmaYTreintaYUnoDevuelveExcedePendiente() throws Exception {
        Resp exc = post("/api/recepciones", "almacen", recepcionA4("REC-31", 1, "P001", 31));
        assertEquals(409, exc.status());
        assertEquals("EXCEDE_PENDIENTE", exc.texto("estado"));
        assertEquals(1, exc.body().path("linea").asInt());
        assertEquals(31, exc.body().path("solicitado").asInt());
        assertEquals(30, exc.body().path("pendiente").asInt());
        assertTrue(exc.texto("mensaje").contains("no se registró nada"));
        assertEquals(8.0, saldo("P001", "Central"), "Rollback completo: saldo sigue en 8");
        Resp ok = post("/api/recepciones", "almacen", recepcionA4("REC-30", 1, "P001", 30));
        assertEquals(201, ok.status());
        assertEquals(0, ok.body().path("lineas").get(0).path("pendiente").asInt());
    }

    @Test
    void A4_CP05_cantidadInvalidaEsValidacion400SinEscribir() throws Exception {
        for (Object q : new Object[]{0, -1}) {
            Resp r = post("/api/recepciones", "almacen", recepcionA4("REC-INV", 1, "P001", q));
            assertEquals(400, r.status());
            assertEquals("VALIDACION", r.texto("estado"));
        }
        assertEquals(400, post("/api/recepciones", "almacen",
                "{\"referencia\":\"REC-TXT\",\"orden\":\"OC-E02\",\"lineas\":[{\"nroLinea\":1,\"sku\":\"P001\",\"cantidad\":\"diez\"}]}").status());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM recepcion", Integer.class));
    }

    @Test
    void A4_CP06_E04SalidaDe15ConSaldo12DeP002EsRechazadaYElSaldoSigueEn12() throws Exception {
        Resp r = post("/api/movimientos/salidas", "almacen", salida("P002", 15, "E04"));
        assertEquals(422, r.status());
        assertEquals("STOCK_INSUFICIENTE", r.texto("estado"));
        assertEquals(12.0, saldo("P002", "Central"));
        int movs = jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario WHERE sku='P002'", Integer.class);
        assertEquals(1, movs, "Solo la apertura: la salida rechazada no deja movimiento");
    }

    @Test
    void A2_E05_reenviarLaSalidaE05NoVuelveADescontar14() throws Exception {
        Resp r = post("/api/movimientos/salidas", "almacen", salida("P003", 14, "E05"));
        assertEquals(200, r.status());
        assertEquals("DUPLICADA", r.texto("resultado"));
        assertEquals(16.0, saldo("P003", "Central"), "A2 RF-07: el saldo se mantiene en 16");
    }

    @Test
    void A4_CP12_recepcionesSimultaneasDe18Y13SobrePendiente30_unaConfirmaYLaOtra409() throws Exception {
        token("almacen");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Resp> a = () -> post("/api/recepciones", "almacen", recepcionA4("REC-C18", 1, "P001", 18));
        Callable<Resp> b = () -> post("/api/recepciones", "almacen", recepcionA4("REC-C13", 1, "P001", 13));
        List<Future<Resp>> f = pool.invokeAll(List.of(a, b));
        pool.shutdown();
        int ok = 0, conflicto = 0;
        for (Future<Resp> x : f) { int st = x.get().status(); if (st == 201) ok++; else if (st == 409) conflicto++; }
        assertEquals(1, ok, "Solo una cabe en el pendiente de 30");
        assertEquals(1, conflicto);
        int recibida = jdbc.queryForObject("SELECT recibida_acum FROM linea_orden WHERE id_orden='OC-E02' AND nro_linea=1", Integer.class);
        assertTrue(recibida == 18 || recibida == 13, "recibida=" + recibida);
        assertEquals(8.0 + recibida, saldo("P001", "Central"));
    }

    @Test
    void A4_cabeceraIdempotencyKeyDistintaDeLaReferenciaEsValidacion() throws Exception {
        Resp r = call("POST", "/api/recepciones", "almacen", recepcionA4("REC-T01", 1, "P001", 18), Map.of("Idempotency-Key", "OTRA"));
        assertEquals(400, r.status());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM recepcion", Integer.class));
    }

    @Test
    void A4_recuperacionSeguraConsultandoLaReferenciaAntesDeReintentar() throws Exception {
        assertEquals(404, get("/api/recepciones/REC-T01", "almacen").status(), "No existe: se puede reenviar");
        Resp c = post("/api/recepciones", "almacen", recepcionA4("REC-T01", 1, "P001", 18));
        Resp q = get("/api/recepciones/REC-T01", "almacen");
        assertEquals(200, q.status());
        assertEquals(c.texto("idRecepcion"), q.texto("idRecepcion"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario WHERE idempotency_key LIKE 'REC-T01:%'", Integer.class),
                "Exactamente 1 movimiento para la referencia (A4 §4.4)");
    }

    @Test
    void A4_reconstruccionYConciliacionDelSaldoConLosEventosDelA2() throws Exception {
        // E03: recepción REC-T01 de 18 (8 → 26). E07: salida de 10 (26 → 16).
        post("/api/recepciones", "almacen", recepcionA4("REC-T01", 1, "P001", 18));
        assertEquals(201, post("/api/movimientos/salidas", "almacen", salida("P001", 10, "E07")).status());
        // Consulta 1 del A4 §3.7: saldo desde el libro de movimientos.
        var saldos = jdbc.queryForList("""
                SELECT m.sku, SUM(CASE m.tipo WHEN 'SALIDA' THEN -m.cantidad ELSE m.cantidad END)::int AS saldo
                FROM movimiento_inventario m WHERE m.almacen_id = 'Central' GROUP BY m.sku ORDER BY m.sku""");
        assertEquals(List.of(Map.of("sku", "P001", "saldo", 16), Map.of("sku", "P002", "saldo", 12), Map.of("sku", "P003", "saldo", 16)), saldos,
                "Resultado esperado del A4: P001 = 16, P002 = 12, P003 = 16");
        // Consulta 2: conciliación existencia vs libro → sin diferencias.
        assertEquals(0, jdbc.queryForObject("""
                SELECT COUNT(*) FROM existencia e JOIN (
                    SELECT sku, almacen_id, SUM(CASE tipo WHEN 'SALIDA' THEN -cantidad ELSE cantidad END) AS saldo
                    FROM movimiento_inventario GROUP BY sku, almacen_id) l ON l.sku = e.sku AND l.almacen_id = e.almacen_id
                WHERE e.fisico <> l.saldo""", Integer.class));
        // A4 CP-08 al estado final: P001 16 > 15 no está en alerta; P003 16 <= 18 sí.
        assertFalse(get("/api/existencias/P001?almacenId=Central", "ventas").body().path("alertaReposicion").asBoolean());
        assertTrue(get("/api/existencias/P003?almacenId=Central", "ventas").body().path("alertaReposicion").asBoolean());
    }

    @Test
    void MOV10_salidasConcurrentesNuncaDejanSaldoNegativo() throws Exception {
        String t = token("almacen");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<Integer> a = () -> post("/api/movimientos/salidas", "almacen", salida("P003", 8, "CONC-A")).status();
        Callable<Integer> b = () -> post("/api/movimientos/salidas", "almacen", salida("P003", 8, "CONC-B")).status();
        List<Future<Integer>> f = pool.invokeAll(List.of(a, b));
        pool.shutdown();
        int ok = 0, rechazadas = 0;
        for (Future<Integer> x : f) { int s = x.get(); if (s == 201) ok++; else if (s == 422) rechazadas++; }
        assertEquals(1, ok, "Solo una salida de 8 cabe en 12 disponibles");
        assertEquals(1, rechazadas);
        assertEquals(8.0, saldo("P003", "Central"));
        assertNotNull(t);
    }
}
