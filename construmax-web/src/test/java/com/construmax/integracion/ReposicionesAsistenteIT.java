package com.construmax.integracion;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.IntegracionBase;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Módulo 6 (reposiciones): prueba obligatoria CP-06, más panel, bitácora y seguridad. El asistente se prueba en AsistenteA5IT. */
class ReposicionesAsistenteIT extends IntegracionBase {

    private long crearSolicitudP003() throws Exception {
        Resp r = post("/api/reposiciones/solicitudes", "compras", m("sku", "P003", "almacenId", "Central"));
        assertEquals(201, r.status());
        return r.body().path("id").asLong();
    }

    private void completarDatosDeProveedor() {
        jdbc.update("UPDATE proveedor SET documento_fiscal='20100000001', condiciones_pago='Crédito 30 días', condiciones_suministro='Entrega en almacén central' WHERE id_proveedor=1");
        jdbc.update("UPDATE producto_proveedor SET precio_unitario=8.5, plazo_dias=6 WHERE id_producto='P003' AND id_proveedor=1");
    }

    // ---------- Reposiciones ----------

    @Test
    void CP06_p003SeDetectaConDatosDelProveedorYLaSolicitudQuedaEnRevisionSinConfirmarPedido() throws Exception {
        var cand = get("/api/reposiciones/candidatos", "compras").body();
        var p003 = java.util.stream.StreamSupport.stream(cand.spliterator(), false)
                .filter(c -> c.path("sku").asText().equals("P003")).findFirst().orElseThrow();
        assertEquals(16, p003.path("saldo").asInt());
        assertEquals(18, p003.path("puntoPedido").asInt());
        var prov = p003.path("proveedores").get(0);
        assertEquals("Proveedor Demo S.R.L.", prov.path("razonSocial").asText());
        assertTrue(prov.path("precioUnitario").isNull(), "No se inventa el precio");
        assertTrue(prov.path("datosFaltantes").toString().contains("Precio unitario pactado"));

        long id = crearSolicitudP003();
        Resp s = get("/api/reposiciones/solicitudes/" + id, "compras");
        assertEquals("EN_REVISION", s.texto("estado"));
        String falta = s.body().path("faltantes").toString();
        for (String f : new String[]{"Cantidad a solicitar", "Documento fiscal", "Condiciones de pago", "Condiciones de suministro", "Precio unitario pactado", "Plazo de entrega"})
            assertTrue(falta.contains(f), "Debe señalar: " + f + " en " + falta);

        Resp conf = post("/api/reposiciones/solicitudes/" + id + "/confirmar", "compras", null);
        assertEquals(422, conf.status());
        assertEquals("DATOS_INCOMPLETOS", conf.texto("codigo"));
        assertEquals("EN_REVISION", get("/api/reposiciones/solicitudes/" + id, "compras").texto("estado"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM orden_compra WHERE id_orden LIKE 'OC-2%'", Integer.class), "No se generó orden");
    }

    @Test
    void REP01_conTodosLosDatosLaSolicitudPasaAListaYSeConfirmaGenerandoOrdenRecibible() throws Exception {
        long id = crearSolicitudP003();
        completarDatosDeProveedor();
        put("/api/reposiciones/solicitudes/" + id, "compras", m("idProveedor", 1, "cantidad", 25));
        Resp s = get("/api/reposiciones/solicitudes/" + id, "compras");
        assertEquals("LISTA", s.texto("estado"));
        assertEquals(0, s.body().path("faltantes").size());
        Resp c = post("/api/reposiciones/solicitudes/" + id + "/confirmar", "compras", null);
        assertEquals(200, c.status());
        assertEquals("CONFIRMADA", c.texto("estado"));
        String oc = c.texto("idOrden");
        var orden = get("/api/ordenes/" + oc, "almacen").body();
        assertEquals("APROBADA", orden.path("estado").asText());
        assertEquals(25, orden.path("lineas").get(0).path("cantidadPedida").asInt());
        // La orden generada lleva precio pactado, almacén y entrega prevista (hoy + plazo 6) desde las condiciones del proveedor.
        var fila = jdbc.queryForMap("""
                SELECT o.almacen_id, o.fecha_entrega_prevista - CURRENT_DATE AS dias, l.precio_pactado
                FROM orden_compra o JOIN linea_orden l ON l.id_orden = o.id_orden WHERE o.id_orden = ?""", oc);
        assertEquals("Central", fila.get("almacen_id"));
        assertEquals(6, ((Number) fila.get("dias")).intValue());
        assertEquals(0, new java.math.BigDecimal("8.5").compareTo((java.math.BigDecimal) fila.get("precio_pactado")));
        assertEquals("P003", orden.path("lineas").get(0).path("sku").asText());
        assertEquals(201, post("/api/recepciones", "almacen", recepcion("R-REP", "P003", oc, 1, 10)).status(), "La orden generada se puede recibir");
        assertEquals(409, post("/api/reposiciones/solicitudes/" + id + "/confirmar", "compras", null).status(), "No se confirma dos veces");
    }

    @Test
    void REP02_unSoloProveedorRelacionadoSeAsignaAutomaticamente() throws Exception {
        long id = crearSolicitudP003();
        assertEquals(1, get("/api/reposiciones/solicitudes/" + id, "compras").body().path("idProveedor").asInt());
    }

    @Test
    void REP03_noSeCreanSolicitudesParaProductosSobreSuPuntoNiDuplicadas() throws Exception {
        assertEquals("NO_REQUIERE_REPOSICION", post("/api/reposiciones/solicitudes", "compras", m("sku", "P002", "almacenId", "Central")).texto("codigo"));
        crearSolicitudP003();
        assertEquals("SOLICITUD_ABIERTA", post("/api/reposiciones/solicitudes", "compras", m("sku", "P003", "almacenId", "Central")).texto("codigo"));
    }

    @Test
    void REP04_siSeCompletanLosDatosLaSolicitudSeRecalculaSola_YSiSeBorranVuelveARevision() throws Exception {
        long id = crearSolicitudP003();
        put("/api/reposiciones/solicitudes/" + id, "compras", m("idProveedor", 1, "cantidad", 10));
        completarDatosDeProveedor();
        assertEquals("LISTA", get("/api/reposiciones/solicitudes/" + id, "compras").texto("estado"));
        jdbc.update("UPDATE producto_proveedor SET plazo_dias=NULL WHERE id_producto='P003'");
        Resp s = get("/api/reposiciones/solicitudes/" + id, "compras");
        assertEquals("EN_REVISION", s.texto("estado"));
        assertTrue(s.body().path("faltantes").toString().contains("Plazo de entrega"));
    }

    @Test
    void REP05_proveedorInactivoOCantidadInvalidaImpidenConfirmar() throws Exception {
        long id = crearSolicitudP003();
        completarDatosDeProveedor();
        assertEquals(400, put("/api/reposiciones/solicitudes/" + id, "compras", m("idProveedor", 1, "cantidad", -4)).status());
        put("/api/reposiciones/solicitudes/" + id, "compras", m("idProveedor", 1, "cantidad", 10));
        jdbc.update("UPDATE proveedor SET estado='INACTIVO' WHERE id_proveedor=1");
        assertEquals("EN_REVISION", get("/api/reposiciones/solicitudes/" + id, "compras").texto("estado"));
        assertEquals(422, post("/api/reposiciones/solicitudes/" + id + "/confirmar", "compras", null).status());
    }

    @Test
    void REP06_permisosDeReposicion() throws Exception {
        assertEquals(403, get("/api/reposiciones/candidatos", "almacen").status());
        assertEquals(403, get("/api/reposiciones/candidatos", "ventas").status());
        assertEquals(200, get("/api/reposiciones/candidatos", "administracion").status(), "Administración revisa reportes");
        long id = crearSolicitudP003();
        assertEquals(403, post("/api/reposiciones/solicitudes/" + id + "/confirmar", "administracion", null).status(), "Solo Compras decide la reposición");
        assertEquals(403, post("/api/reposiciones/solicitudes/" + id + "/cancelar", "administracion", null).status());
        assertEquals(200, post("/api/reposiciones/solicitudes/" + id + "/cancelar", "compras", null).status());
        assertEquals(409, post("/api/reposiciones/solicitudes/" + id + "/cancelar", "compras", null).status());
    }

    // ---------- Panel, bitácora y trazabilidad ----------

    @Test
    void PAN01_dashboardResumeProductosProveedoresMovimientosExistenciasYAlertas() throws Exception {
        var d = get("/api/dashboard", "ventas").body();
        assertEquals(3, d.path("productos").path("activos").asInt());
        assertEquals(1, d.path("proveedores").path("total").asInt());
        assertEquals(1, d.path("proveedores").path("incompletos").asInt());
        assertEquals(5, d.path("movimientos").path("total").asInt(), "Aperturas P001, P002, P003 y salidas E01, E05");
        assertEquals(36, d.path("existencias").path("unidadesTotales").asInt(), "8 + 12 + 16 en Central");
        assertEquals(2, d.path("existencias").path("bajoStock").asInt());
        assertEquals(2, d.path("alertas").path("pendientes").asInt());
        assertEquals(2, d.path("alertas").path("activas").asInt());
        assertEquals(2, d.path("productosBajos").size());
        assertFalse(d.path("corte").asText().isBlank());
    }

    @Test
    void BIT01_lasOperacionesImportantesQuedanRegistradasConUsuario() throws Exception {
        post("/api/productos", "almacen", m("sku", "BIT-1", "nombre", "Bitácora", "idCategoria", 1, "idUnidad", 1));
        post("/api/movimientos/salidas", "almacen", m("sku", "P003", "almacenId", "Central", "cantidad", 15, "referencia", "S-BIT"));
        post("/api/recepciones", "almacen", recepcion("R-BIT", "P001", "OC-E02", 1, 1));
        var b = get("/api/bitacora?limite=200", "administracion").body().toString();
        for (String a : new String[]{"LOGIN", "PRODUCTO_CREADO", "SALIDA_RECHAZADA", "RECEPCION_CONFIRMADA", "ALERTA_GENERADA"}) assertTrue(b.contains(a), "Falta " + a);
        assertEquals("almacen", jdbc.queryForObject("SELECT usuario FROM bitacora WHERE accion='PRODUCTO_CREADO'", String.class));
        assertEquals(403, get("/api/bitacora", "compras").status());
    }

    @Test
    void BIT02_losIntentosRechazadosTambienQuedanAuditados() throws Exception {
        post("/api/auth/login", null, m("username", "soporte", "password", "mal"));
        long id = crearSolicitudP003();
        post("/api/reposiciones/solicitudes/" + id + "/confirmar", "compras", null);
        var acciones = jdbc.queryForList("SELECT accion FROM bitacora", String.class);
        assertTrue(acciones.contains("LOGIN_FALLIDO"), acciones.toString());
        assertTrue(acciones.contains("REPOSICION_CONFIRMACION_RECHAZADA"), acciones.toString());
    }

    @Test
    void SEG01_erroresDeApiSonJsonSinTrazasInternas() throws Exception {
        Resp r = post("/api/productos", "almacen", "{malformado");
        assertEquals(400, r.status());
        assertEquals("VALIDACION", r.texto("estado"));
        assertFalse(r.body().toString().contains("Exception"));
        assertEquals(403, post("/api/productos", "compras", "{\"sku\":\"X\"}").status(), "Compras no escribe catálogo");
        assertEquals(404, get("/api/productos/NOEXISTE", "compras").status());
    }

    @Test
    void SEG02_parametrosConInyeccionSqlNoAlteranLaConsulta() throws Exception {
        Resp r = get("/api/productos?q=" + java.net.URLEncoder.encode("' OR '1'='1", "UTF-8"), "ventas");
        assertEquals(200, r.status());
        assertEquals(0, r.body().size());
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM producto", Integer.class));
    }
}
