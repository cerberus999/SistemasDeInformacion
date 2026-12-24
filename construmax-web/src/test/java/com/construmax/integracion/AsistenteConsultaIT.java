package com.construmax.integracion;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.IntegracionBase;
import org.junit.jupiter.api.Test;

/**
 * Asistente de consulta en lenguaje natural (POST /api/asistente/preguntar) según el A4 §4.3 responderConsulta,
 * la ficha F-02 y los casos CP-09, CP-10 y CP-11 del A4 §4.4. PostgreSQL real con las semillas del A2:
 * P001 Cemento 8 (PP 15), P002 Varilla 12 (PP 8), P003 Tubo PVC 16 con 4 comprometidos (PP 18), todos en Central.
 * Los esperados se escriben a mano a partir de esos datos.
 */
class AsistenteConsultaIT extends IntegracionBase {

    private Resp preg(String usuario, String texto) throws Exception {
        Resp r = post("/api/asistente/preguntar", usuario, m("pregunta", texto));
        assertEquals(200, r.status(), texto);
        return r;
    }
    private String resp(Resp r) { return r.texto("respuesta"); }

    @Test
    void CP09_consultaDeP003DaSaldoDisponiblePuntoAlertaFuenteYCorte() throws Exception {
        Resp r = preg("ventas", "¿Cuál es el saldo y el punto de pedido de P003?");
        assertEquals("RESPUESTA", r.texto("resultado"));
        assertEquals("P003", r.texto("sku"));
        assertEquals("Central", r.texto("almacen"), "Central por defecto");
        var d = r.body().path("datos");
        assertEquals(16, d.path("saldo").asInt());
        assertEquals(12, d.path("disponible").asInt());
        assertEquals(18, d.path("puntoPedido").asInt());
        assertEquals("PENDIENTE", d.path("alerta").asText());
        assertEquals("existencias + alertas", r.texto("fuente"));
        String t = resp(r);
        assertTrue(t.contains("saldo 16 tubos") && t.contains("disponible 12") && t.contains("punto de pedido 18") && t.contains("alerta PENDIENTE"), t);
        assertTrue(t.contains("Fuente: existencias + alertas") && t.contains("Corte:"), t);
        assertFalse(r.texto("corte").isBlank());
    }

    @Test
    void CP09b_lasCifrasCoincidenConLaConsultaDeExistenciasYSiguenLosCambios() throws Exception {
        var ex = get("/api/existencias/P003?almacenId=Central", "ventas").body();
        var d = preg("compras", "stock de P003").body().path("datos");
        assertEquals(ex.path("fisico").asInt(), d.path("saldo").asInt());
        assertEquals(ex.path("disponible").asInt(), d.path("disponible").asInt());
        assertEquals(201, post("/api/movimientos/salidas", "almacen", m("sku", "P002", "almacenId", "Central", "cantidad", 5, "referencia", "S-ASI")).status());
        assertEquals(7, preg("ventas", "saldo de P002 en Central").body().path("datos").path("saldo").asInt());
    }

    @Test
    void CP09c_reconocePorNombreSingularPluralYCodigoConGuion() throws Exception {
        assertEquals("P001", preg("ventas", "¿Cuánto cemento hay?").texto("sku"));
        assertEquals("P003", preg("ventas", "¿Cuántos tubos quedan?").texto("sku"));
        assertEquals("P002", preg("ventas", "saldo de p-002").texto("sku"));
        assertEquals("P002", preg("ventas", "¿Cuántas varillas hay?").texto("sku"));
    }

    @Test
    void CP09d_alertaYMovimientosSonIntencionesValidas() throws Exception {
        Resp a = preg("ventas", "¿Tiene alerta el cemento?");
        assertEquals("ALERTA", a.texto("intencion"));
        assertTrue(resp(a).contains("alerta PENDIENTE"), resp(a));
        Resp p2 = preg("ventas", "¿Tiene alerta la varilla?");
        assertTrue(resp(p2).contains("sin alerta activa"), resp(p2));
        Resp m = preg("ventas", "Últimos movimientos de P003");
        assertEquals("MOVIMIENTOS", m.texto("intencion"));
        assertTrue(resp(m).contains("SALIDA 14 · SALIDA:E05") && resp(m).contains("APERTURA 30"), resp(m));
        assertEquals("movimientos + existencias", m.texto("fuente"));
    }

    @Test
    void CP10_consultaSinProductoPideAclaracionYNoInventaSaldo() throws Exception {
        for (String q : new String[]{"¿Cuánto hay?", "¿Qué productos están bajos de stock?", "¿Cuál es el punto de pedido?"}) {
            Resp r = preg("ventas", q);
            assertEquals("PEDIR_ACLARACION", r.texto("resultado"), q);
            assertTrue(resp(r).contains("Indique el código o el nombre del producto"), resp(r));
            assertFalse(resp(r).matches("(?s).*saldo \\d.*"), "No informa un saldo: " + resp(r));
            assertTrue(r.body().path("datos").isMissingNode());
        }
    }

    @Test
    void CP10b_productoAmbiguoPideElCodigoSinCifras() throws Exception {
        jdbc.update("INSERT INTO producto (sku, nombre, id_categoria, id_unidad, punto_pedido, estado) VALUES ('P004','Tubo galvanizado',2,3,5,'ACTIVO')");
        Resp r = preg("ventas", "¿Cuánto tubo hay?");
        assertEquals("PEDIR_ACLARACION", r.texto("resultado"));
        assertTrue(resp(r).contains("P003") && resp(r).contains("P004"), resp(r));
        assertFalse(resp(r).contains("saldo"), resp(r));
    }

    @Test
    void CP10c_codigoInexistenteNoDevuelveDatosDeOtroProducto() throws Exception {
        Resp r = preg("ventas", "stock de P999");
        assertEquals("PEDIR_ACLARACION", r.texto("resultado"));
        assertTrue(resp(r).contains("P999"));
        assertFalse(resp(r).contains("saldo"), resp(r));
    }

    @Test
    void CP11_sinFuenteVigenteDerivaAlAreaDuenaDelDato() throws Exception {
        // P003 no tiene saldo registrado en Norte: no hay fuente para el corte.
        Resp r = preg("ventas", "saldo de P003 en Norte");
        assertEquals("DERIVAR", r.texto("resultado"));
        assertEquals("Almacén", r.texto("derivarA"));
        assertTrue(resp(r).contains("sin fuente vigente"), resp(r));
        assertTrue(r.body().path("datos").isMissingNode());
    }

    @Test
    void CP11b_consultaFueraDeAlcanceSeDerivaSinResponderla() throws Exception {
        Resp prov = preg("compras", "¿Qué proveedor vende el tubo y a qué precio?");
        assertEquals("DERIVAR", prov.texto("resultado"));
        assertEquals("Compras", prov.texto("derivarA"));
        assertFalse(resp(prov).contains("Proveedor Demo"), "No responde datos fuera de su alcance");
        assertEquals("Administración", preg("ventas", "¿Quién autoriza el ajuste del conteo?").texto("derivarA"));
        assertEquals("Soporte", preg("ventas", "¿Cómo registro una salida?").texto("derivarA"));
        assertEquals("Soporte", preg("ventas", "¿Quién ganó el mundial de 1994?").texto("derivarA"));
    }

    @Test
    void F02_ayudaExplicaElAlcanceDelAsistente() throws Exception {
        Resp r = preg("ventas", "ayuda");
        assertEquals("AYUDA", r.texto("intencion"));
        assertTrue(resp(r).contains("saldo") && resp(r).contains("punto de pedido") && resp(r).contains("movimientos"));
        assertEquals("AYUDA", preg("ventas", "Hola").texto("intencion"));
    }

    @Test
    void F02_cadaConsultaQuedaRegistradaEnConsultaAsistenteSinEscribirInventario() throws Exception {
        int movs = jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario", Integer.class);
        preg("ventas", "stock de P003");
        preg("ventas", "¿Cuánto hay?");
        var filas = jdbc.queryForList("SELECT usuario, resultado, sku, fuente FROM consulta_asistente ORDER BY id_consulta");
        assertEquals(2, filas.size());
        assertEquals("ventas", filas.get(0).get("usuario"));
        assertEquals("RESPUESTA", filas.get(0).get("resultado"));
        assertEquals("P003", filas.get(0).get("sku"));
        assertEquals("existencias + alertas", filas.get(0).get("fuente"));
        assertEquals("PEDIR_ACLARACION", filas.get(1).get("resultado"));
        assertEquals(movs, jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario", Integer.class), "Lectura sin efectos (A4 §3.4)");
        assertEquals(16.0, saldo("P003", "Central"));
    }

    @Test
    void F02_todosLosRolesAutorizadosPuedenConsultarExistencias() throws Exception {
        for (String u : new String[]{"almacen", "compras", "administracion", "ventas", "soporte"}) {
            assertEquals("RESPUESTA", preg(u, "stock de P003").texto("resultado"), u);
        }
    }

    @Test
    void SEG_validacionDeLaEntradaAutenticacionEInyeccion() throws Exception {
        assertEquals(400, post("/api/asistente/preguntar", "ventas", m("pregunta", "")).status());
        assertEquals(400, post("/api/asistente/preguntar", "ventas", m("pregunta", "x".repeat(501))).status());
        assertEquals(401, post("/api/asistente/preguntar", null, m("pregunta", "ayuda")).status());
        preg("ventas", "stock de P001'; DROP TABLE producto; --");
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM producto", Integer.class));
    }
}
