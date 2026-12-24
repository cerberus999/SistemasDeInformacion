package com.construmax.integracion;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.IntegracionBase;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Módulos 4 (existencias/conteos) y 5 (alertas): pruebas obligatorias CP-04 y CP-05. */
class ExistenciasAlertasIT extends IntegracionBase {

    private Map<String, Object> conteo(String sku, Object contado) {
        return m("sku", sku, "almacenId", "Central", "contado", contado, "observacion", "Conteo de prueba");
    }

    // ---------- Existencias y conteos ----------

    @Test
    void CP04_conteoDe13Contra16Da_Menos3_PendienteYElSaldoNoSeModifica() throws Exception {
        Resp r = post("/api/conteos", "almacen", conteo("P003", 13));
        assertEquals(201, r.status());
        assertEquals(16, r.body().path("saldoSistema").asInt());
        assertEquals(13, r.body().path("contado").asInt());
        assertEquals(-3, r.body().path("diferencia").asInt());
        assertEquals("PENDIENTE", r.texto("estado"));
        assertEquals(16.0, saldo("P003", "Central"), "Sin aprobación el saldo no cambia");
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario WHERE tipo='AJUSTE'", Integer.class));
    }

    @Test
    void CP04b_soloUnUsuarioAutorizadoAprueba_ElSaldoSeAjustaConMovimientoAuditado() throws Exception {
        long id = post("/api/conteos", "almacen", conteo("P003", 13)).body().path("id").asLong();
        assertEquals(403, post("/api/conteos/" + id + "/aprobar", "almacen", m("nota", "yo")).status(), "El encargado de almacén no autoriza");
        assertEquals(403, post("/api/conteos/" + id + "/aprobar", "compras", null).status());
        assertEquals(16.0, saldo("P003", "Central"));
        Resp ok = post("/api/conteos/" + id + "/aprobar", "administracion", m("nota", "Merma confirmada"));
        assertEquals(200, ok.status());
        assertEquals("APROBADO", ok.texto("estado"));
        assertEquals("administracion", ok.texto("resueltoPor"));
        assertEquals(13.0, saldo("P003", "Central"));
        assertEquals(-3.0, jdbc.queryForObject("SELECT cantidad FROM movimiento_inventario WHERE tipo='AJUSTE' AND sku='P003'", Double.class));
        assertEquals(409, post("/api/conteos/" + id + "/aprobar", "administracion", null).status(), "No se puede aprobar dos veces");
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM bitacora WHERE accion='CONTEO_APROBADO'", Integer.class));
        // A2 RC-01: el historial conserva estado anterior y nuevo con su referencia.
        var b = jdbc.queryForMap("SELECT estado_anterior, estado_nuevo, referencia FROM bitacora WHERE accion='CONTEO_APROBADO'");
        assertEquals("PENDIENTE (saldo 16)", b.get("estado_anterior"));
        assertEquals("APROBADO (saldo 13)", b.get("estado_nuevo"));
        assertEquals("CONTEO:" + id, b.get("referencia"));
        // A4 §3.7: diccionario de conteo_fisico (saldo_registrado y diferencia NOT NULL).
        assertEquals(16, jdbc.queryForObject("SELECT saldo_registrado FROM conteo_fisico WHERE id_conteo = ?", Integer.class, id));
    }

    @Test
    void CON01_rechazarExigeMotivoYNoTocaElSaldo() throws Exception {
        long id = post("/api/conteos", "almacen", conteo("P003", 13)).body().path("id").asLong();
        assertEquals(400, post("/api/conteos/" + id + "/rechazar", "administracion", m("nota", " ")).status());
        Resp r = post("/api/conteos/" + id + "/rechazar", "administracion", m("nota", "Conteo mal hecho"));
        assertEquals("RECHAZADO", r.texto("estado"));
        assertEquals(16.0, saldo("P003", "Central"));
    }

    @Test
    void CON02_conteoIgualAlSaldoNoGeneraDiferencia() throws Exception {
        Resp r = post("/api/conteos", "almacen", conteo("P003", 16));
        assertEquals("SIN_DIFERENCIA", r.texto("estado"));
        assertEquals(0, r.body().path("diferencia").asInt());
    }

    @Test
    void CON03_noSePermitenDosConteosPendientesDelMismoProducto() throws Exception {
        post("/api/conteos", "almacen", conteo("P003", 13));
        Resp r = post("/api/conteos", "almacen", conteo("P003", 12));
        assertEquals(409, r.status());
        assertEquals("CONTEO_PENDIENTE", r.texto("codigo"));
    }

    @Test
    void CON04_siElSaldoCambioDespuesDelConteoLaAprobacionSeBloquea() throws Exception {
        long id = post("/api/conteos", "almacen", conteo("P003", 13)).body().path("id").asLong();
        post("/api/movimientos/salidas", "almacen", m("sku", "P003", "almacenId", "Central", "cantidad", 2, "referencia", "S-CAMBIO"));
        Resp r = post("/api/conteos/" + id + "/aprobar", "administracion", null);
        assertEquals(409, r.status());
        assertEquals("SALDO_CAMBIO", r.texto("codigo"));
        assertEquals(14.0, saldo("P003", "Central"));
    }

    @Test
    void CON05_validaCantidadContada() throws Exception {
        assertEquals(400, post("/api/conteos", "almacen", conteo("P003", -1)).status());
        assertEquals(400, post("/api/conteos", "almacen", m("sku", "P003", "almacenId", "Central")).status());
        assertEquals(404, post("/api/conteos", "almacen", conteo("NOEXISTE", 1)).status());
        assertEquals(403, post("/api/conteos", "ventas", conteo("P003", 1)).status());
    }

    @Test
    void EXI01_listaExistenciasConEstadoDeInventario() throws Exception {
        var filas = get("/api/existencias?almacenId=Central", "ventas").body();
        assertEquals(3, filas.size());
        for (var f : filas) {
            switch (f.path("sku").asText()) {
                case "P001" -> { assertEquals(8, f.path("saldo").asInt()); assertEquals("BAJO_STOCK", f.path("estadoInventario").asText()); }
                case "P002" -> { assertEquals(12, f.path("saldo").asInt()); assertEquals("NORMAL", f.path("estadoInventario").asText()); }
                case "P003" -> { assertEquals(12, f.path("disponible").asInt()); assertEquals("BAJO_STOCK", f.path("estadoInventario").asText()); }
                default -> fail();
            }
        }
        assertEquals(2, get("/api/existencias?almacenId=Central&soloBajos=true", "ventas").body().size());
    }

    @Test
    void EXI02_reconstruirSaldoRequiereAutorizacionYSeAudita() throws Exception {
        jdbc.update("UPDATE existencia SET fisico = 99 WHERE sku='P002' AND almacen_id='Central'");
        assertEquals(403, post("/api/existencias/P002/reconstruir", "almacen", null).status());
        Resp r = post("/api/existencias/P002/reconstruir", "administracion", null);
        assertEquals(12, r.body().path("fisico").asInt());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM bitacora WHERE accion='SALDO_RECONSTRUIDO'", Integer.class));
    }

    // ---------- Alertas ----------

    @Test
    void CP05_p003Con16UnidadesYPunto18GeneraAlertaPendienteParaCompras() throws Exception {
        var alertas = get("/api/alertas", "ventas").body();
        var a = java.util.stream.StreamSupport.stream(alertas.spliterator(), false)
                .filter(x -> x.path("sku").asText().equals("P003") && x.path("almacenId").asText().equals("Central")).findFirst().orElseThrow();
        assertEquals(16, a.path("saldo").asInt());
        assertEquals(18, a.path("puntoPedido").asInt());
        assertEquals("PENDIENTE", a.path("estado").asText());
        assertEquals("compras", a.path("destinatario").asText());
        assertTrue(a.path("motivo").asText().contains("16") && a.path("motivo").asText().contains("18"));
    }

    @Test
    void ALE01_soloHayAlertasDeProductosEnOBajoSuPunto() throws Exception {
        var alertas = get("/api/alertas", "ventas").body();
        assertEquals(2, alertas.size(), "P001 Central (8<=15) y P003 Central (16<=18); P002 (12>8) no");
        for (var a : alertas) assertNotEquals("P002", a.path("sku").asText());
    }

    @Test
    void ALE02_unaSalidaQueCruzaElPuntoGeneraLaAlertaEnElMomento() throws Exception {
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM alerta WHERE sku='P002'", Integer.class));
        assertEquals(201, post("/api/movimientos/salidas", "almacen", m("sku", "P002", "almacenId", "Central", "cantidad", 4, "referencia", "S-ALE")).status());
        Resp a = get("/api/alertas?estado=PENDIENTE", "ventas");
        assertTrue(a.body().toString().contains("\"sku\":\"P002\""));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM alerta WHERE sku='P002' AND estado='PENDIENTE'", Integer.class));
    }

    @Test
    void ALE03_senalRepetidaNoDuplicaLaAlerta() throws Exception {
        post("/api/movimientos/salidas", "almacen", m("sku", "P003", "almacenId", "Central", "cantidad", 1, "referencia", "S-1"));
        post("/api/movimientos/salidas", "almacen", m("sku", "P003", "almacenId", "Central", "cantidad", 1, "referencia", "S-2"));
        post("/api/alertas/evaluar", "compras", null);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM alerta WHERE sku='P003' AND almacen_id='Central' AND estado<>'CERRADA'", Integer.class));
        assertEquals(14, jdbc.queryForObject("SELECT saldo FROM alerta WHERE sku='P003' AND almacen_id='Central' AND estado='PENDIENTE'", Integer.class), "Se actualiza el saldo");
    }

    private long idAlerta(String sku) {
        return jdbc.queryForObject("SELECT id_alerta FROM alerta WHERE sku=? AND almacen_id='Central'", Long.class, sku);
    }

    @Test
    void ALE04_cicloDeEstadosDeLaFigura7DelA4() throws Exception {
        long id = idAlerta("P003");
        assertEquals(409, post("/api/alertas/" + id + "/iniciar-seguimiento", "compras", null).status(), "Primero se asigna");
        Resp as = post("/api/alertas/" + id + "/asignar", "compras", null);
        assertEquals("ASIGNADA", as.texto("estado"));
        assertEquals("compras", as.texto("destinatario"));
        assertEquals(409, post("/api/alertas/" + id + "/asignar", "compras", null).status(), "No se reasigna una asignada");
        assertEquals("EN_ATENCION", post("/api/alertas/" + id + "/iniciar-seguimiento", "compras", null).texto("estado"));
        assertEquals(400, post("/api/alertas/" + id + "/registrar-accion", "compras", m("evidencia", " ")).status(), "La evidencia es obligatoria");
        Resp at = post("/api/alertas/" + id + "/registrar-accion", "compras", m("evidencia", "Solicitud de reposición #1"));
        assertEquals("ATENDIDA", at.texto("estado"));
        assertEquals("compras", at.texto("atendidaPor"));
        assertEquals("Solicitud de reposición #1", at.texto("evidencia"));
        Resp noCierra = post("/api/alertas/" + id + "/cerrar", "compras", null);
        assertEquals(409, noCierra.status(), "cerrar() exige saldo > PP");
        assertTrue(noCierra.texto("detail").contains("16"));
        assertEquals(403, post("/api/alertas/" + id + "/asignar", "ventas", null).status());
        assertEquals(403, post("/api/alertas/" + id + "/cerrar", "almacen", null).status());
        // Historial de estados (A2 RF-13 y RC-01)
        var hist = jdbc.queryForList("SELECT estado_anterior || '>' || estado_nuevo AS t FROM bitacora WHERE entidad='alerta' AND entidad_id=? ORDER BY id", String.class, String.valueOf(id));
        assertEquals(java.util.List.of("NO_GENERADA>PENDIENTE", "PENDIENTE>ASIGNADA", "ASIGNADA>EN_ATENCION", "EN_ATENCION>ATENDIDA"), hist);
    }

    @Test
    void ALE05_laAlertaAtendidaSeCierraConSaldoSobreElPuntoYSeReabreConUnaNuevaSenal() throws Exception {
        long id = idAlerta("P003");
        // Si el saldo supera el punto antes de atenderla, la alerta sigue en seguimiento (no se cierra sola).
        assertEquals(201, post("/api/recepciones", "almacen", recepcion("R-ALE", "P003", "OC-E02", 2, 5)).status());
        assertEquals(21.0, saldo("P003", "Central"));
        assertEquals("PENDIENTE", jdbc.queryForObject("SELECT estado FROM alerta WHERE id_alerta=?", String.class, id));
        post("/api/alertas/" + id + "/asignar", "compras", null);
        post("/api/alertas/" + id + "/iniciar-seguimiento", "compras", null);
        post("/api/alertas/" + id + "/registrar-accion", "compras", m("evidencia", "Recepción R-ALE"));
        Resp c = post("/api/alertas/" + id + "/cerrar", "compras", null);
        assertEquals(200, c.status());
        assertEquals("CERRADA", c.texto("estado"));
        // nuevaSeñal() [saldo <= PP]: se reabre la misma alerta, no se crea otra.
        assertEquals(201, post("/api/movimientos/salidas", "almacen", m("sku", "P003", "almacenId", "Central", "cantidad", 5, "referencia", "S-REA")).status());
        assertEquals("REABIERTA", jdbc.queryForObject("SELECT estado FROM alerta WHERE id_alerta=?", String.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM alerta WHERE sku='P003' AND almacen_id='Central'", Integer.class));
        Resp r = post("/api/alertas/" + id + "/reasignar", "compras", null);
        assertEquals("EN_ATENCION", r.texto("estado"));
    }

    @Test
    void ALE05b_unaAlertaAtendidaSeCierraSolaCuandoElSaldoSuperaElPunto() throws Exception {
        long id = idAlerta("P003");
        post("/api/alertas/" + id + "/asignar", "compras", null);
        post("/api/alertas/" + id + "/iniciar-seguimiento", "compras", null);
        post("/api/alertas/" + id + "/registrar-accion", "compras", m("evidencia", "Pedido OC-E02 en tránsito"));
        post("/api/recepciones", "almacen", recepcion("R-ALE2", "P003", "OC-E02", 2, 5));
        assertEquals("CERRADA", jdbc.queryForObject("SELECT estado FROM alerta WHERE id_alerta=?", String.class, id));
        assertEquals("SISTEMA", jdbc.queryForObject("SELECT usuario FROM bitacora WHERE accion='ALERTA_CERRADA'", String.class));
    }

    @Test
    void ALE06_productoSinPuntoConfiguradoNoGeneraAlertas() throws Exception {
        assertEquals(201, post("/api/productos", "almacen", m("sku", "SIN-PTO", "nombre", "Sin punto", "idCategoria", 1, "idUnidad", 1)).status());
        post("/api/recepciones", "almacen", m("referencia", "R-SP", "almacenId", "Central", "lineas", java.util.List.of(m("sku", "SIN-PTO", "cantidad", 1))));
        assertEquals(1.0, saldo("SIN-PTO", "Central"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM alerta WHERE sku='SIN-PTO'", Integer.class));
    }

    @Test
    void ALE07_sinUsuarioDeComprasLaAlertaQuedaSinDestinatarioYSoloSeAsignaAUnUsuarioDeCompras() throws Exception {
        jdbc.update("UPDATE usuario SET activo=false WHERE rol='COMPRAS'");
        post("/api/movimientos/salidas", "almacen", m("sku", "P002", "almacenId", "Central", "cantidad", 5, "referencia", "S-SD"));
        long id = idAlerta("P002");
        assertNull(jdbc.queryForObject("SELECT destinatario FROM alerta WHERE id_alerta=?", String.class, id));
        jdbc.update("UPDATE usuario SET activo=true WHERE rol='COMPRAS'");
        assertEquals(400, post("/api/alertas/" + id + "/asignar", "compras", m("destinatario", "almacen")).status(), "El responsable debe ser de Compras");
        Resp ok = post("/api/alertas/" + id + "/asignar", "compras", null);
        assertEquals("ASIGNADA", ok.texto("estado"));
        assertEquals("compras", ok.texto("destinatario"));
    }
}
