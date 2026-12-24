package com.construmax.integracion;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.IntegracionBase;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Módulos 1 (productos) y 2 (proveedores). */
class ProductosProveedoresIT extends IntegracionBase {

    private Map<String, Object> producto(String sku) {
        return m("sku", sku, "nombre", "Pintura látex 4L", "idCategoria", 1, "idUnidad", 1, "puntoPedido", 5);
    }

    @Test
    void PRO01_registraProductoConCategoriaUnidadYCodigoNormalizado() throws Exception {
        Resp r = post("/api/productos", "almacen", producto("pin-01"));
        assertEquals(201, r.status());
        assertEquals("PIN-01", r.texto("sku"));
        assertEquals("Obra Gruesa", r.texto("categoria"));
        assertEquals("ACTIVO", r.texto("estado"));
    }

    @Test
    void PRO02_rechazaCodigoDuplicadoSinDistinguirMayusculas() throws Exception {
        assertEquals(409, post("/api/productos", "almacen", producto("p003")).status());
        Resp r = post("/api/productos", "almacen", producto("P003"));
        assertEquals("CODIGO_DUPLICADO", r.texto("codigo"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM producto WHERE sku='P003'", Integer.class));
    }

    @Test
    void PRO03_validaDatosObligatoriosConMensajesClaros() throws Exception {
        Resp sinCat = post("/api/productos", "almacen", m("sku", "ZZ1", "nombre", "Algo", "idUnidad", 1));
        assertEquals(400, sinCat.status());
        assertEquals("VALIDACION", sinCat.texto("estado"));
        assertEquals("Debe seleccionar una categoría.", sinCat.texto("detail"));
        assertEquals("Debe seleccionar una unidad de medida.", post("/api/productos", "almacen", m("sku", "ZZ1", "nombre", "Algo", "idCategoria", 1)).texto("detail"));
        assertEquals("El nombre del producto es obligatorio.", post("/api/productos", "almacen", m("sku", "ZZ1", "nombre", " ", "idCategoria", 1, "idUnidad", 1)).texto("detail"));
        assertEquals(400, post("/api/productos", "almacen", m("sku", "!!", "nombre", "A", "idCategoria", 1, "idUnidad", 1)).status());
        assertTrue(java.util.Set.of(400, 422).contains(post("/api/productos", "almacen", m("sku", "ZZ1", "nombre", "A", "idCategoria", 99, "idUnidad", 1)).status()));
        assertEquals(400, post("/api/productos", "almacen", m("sku", "ZZ1", "nombre", "A", "idCategoria", 1, "idUnidad", 1, "puntoPedido", -1)).status());
    }

    @Test
    void PRO04_editaYConsultaProducto() throws Exception {
        Resp e = put("/api/productos/P002", "almacen", m("nombre", "Varilla 3/8", "idCategoria", 1, "idUnidad", 2, "puntoPedido", 20, "estado", "ACTIVO"));
        assertEquals(200, e.status());
        Resp g = get("/api/productos/p002", "ventas");
        assertEquals("Varilla 3/8", g.texto("nombre"));
        assertEquals(20, g.body().path("puntoPedido").asInt());
        assertEquals(404, get("/api/productos/NOEXISTE", "ventas").status());
        // A2 RF-02: el cambio conserva historial con el valor anterior y el nuevo.
        var h = jdbc.queryForMap("SELECT estado_anterior, estado_nuevo FROM bitacora WHERE accion='PRODUCTO_EDITADO' AND entidad_id='P002'");
        assertTrue(h.get("estado_anterior").toString().contains("nombre=Varilla,") && h.get("estado_anterior").toString().contains("puntoPedido=8"), h.toString());
        assertTrue(h.get("estado_nuevo").toString().contains("nombre=Varilla 3/8") && h.get("estado_nuevo").toString().contains("puntoPedido=20"), h.toString());
        // Desactivación lógica (A4 §3.5: borrado lógico): el producto se conserva con sus referencias.
        assertEquals(200, put("/api/productos/P002", "almacen", m("nombre", "Varilla 3/8", "idCategoria", 1, "idUnidad", 2, "puntoPedido", 20, "estado", "INACTIVO")).status());
        assertEquals("INACTIVO", get("/api/productos/P002", "ventas").texto("estado"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario WHERE sku='P002'", Integer.class), "El historial se conserva");
        assertEquals(403, put("/api/productos/P002", "compras", m("nombre", "X", "idCategoria", 1, "idUnidad", 2, "estado", "ACTIVO")).status(),
                "Compras no mantiene el catálogo (P1 es de Almacén)");
    }

    @Test
    void PRO05_listaConFiltros() throws Exception {
        assertEquals(3, get("/api/productos", "ventas").body().size());
        assertEquals(1, get("/api/productos?q=tubo", "ventas").body().size());
        assertEquals(2, get("/api/productos?idCategoria=1", "ventas").body().size());
    }

    @Test
    void PRO06_cambiarElPuntoDeReposicionRecalculaAlertas() throws Exception {
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM alerta WHERE sku='P002' AND estado<>'CERRADA'", Integer.class));
        put("/api/productos/P002", "almacen", m("nombre", "Varilla", "idCategoria", 1, "idUnidad", 2, "puntoPedido", 12, "estado", "ACTIVO"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM alerta WHERE sku='P002' AND almacen_id='Central' AND estado='PENDIENTE'", Integer.class));
    }

    @Test
    void PRO07_creaCategoriasYUnidadesSinDuplicar() throws Exception {
        assertEquals(201, post("/api/categorias", "almacen", m("nombre", "Pinturas")).status());
        assertEquals(409, post("/api/categorias", "almacen", m("nombre", "pinturas")).status());
        assertEquals(201, post("/api/unidades", "almacen", m("nombre", "litros", "abreviatura", "l")).status());
        assertEquals(409, post("/api/unidades", "almacen", m("nombre", "Litros", "abreviatura", "L")).status());
    }

    @Test
    void PRV01_proveedorSemillaSeMarcaIncompletoYListaLoQueFalta() throws Exception {
        Resp l = get("/api/proveedores", "compras");
        assertEquals(1, l.body().size());
        var p = l.body().get(0);
        assertFalse(p.path("datosCompletos").asBoolean());
        String falta = p.path("datosFaltantes").toString();
        assertTrue(falta.contains("Documento fiscal"));
        assertTrue(falta.contains("Condiciones de pago"));
        assertTrue(falta.contains("Condiciones de suministro"));
        assertFalse(falta.contains("Contacto"), "El contacto sí consta en los datos");
    }

    @Test
    void PRV02_registraProveedorCompletoYEditaSusDatos() throws Exception {
        Map<String, Object> body = m("razonSocial", "Aceros del Norte S.A.", "documentoFiscal", "20123456789", "contacto", "Ana Pérez", "telefono", "+51 999 111 222",
                "email", "ventas@aceros.example", "direccion", "Av. 1", "condicionesPago", "Crédito 30 días", "condicionesSuministro", "Entrega en almacén");
        Resp c = post("/api/proveedores", "compras", body);
        assertEquals(201, c.status());
        assertTrue(c.body().path("datosCompletos").asBoolean());
        int id = c.body().path("id").asInt();
        body.put("condicionesPago", "");
        Resp e = put("/api/proveedores/" + id, "compras", body);
        assertFalse(e.body().path("datosCompletos").asBoolean());
        assertTrue(e.body().path("datosFaltantes").toString().contains("Condiciones de pago"));
    }

    @Test
    void PRV03_validaDuplicadosYFormatos() throws Exception {
        assertEquals(409, post("/api/proveedores", "compras", m("razonSocial", "proveedor demo s.r.l.", "documentoFiscal", "D-0", "contacto", "X")).status());
        assertEquals(201, post("/api/proveedores", "compras", m("razonSocial", "Uno SA", "documentoFiscal", "D-1", "contacto", "Ana")).status());
        assertEquals(409, post("/api/proveedores", "compras", m("razonSocial", "Dos SA", "documentoFiscal", "d-1", "contacto", "Luis")).status());
        assertEquals("El email no tiene un formato válido.", post("/api/proveedores", "compras", m("razonSocial", "Tres SA", "documentoFiscal", "D-3", "email", "mal")).texto("detail"));
        assertEquals(400, post("/api/proveedores", "compras", m("razonSocial", "Cuatro SA", "documentoFiscal", "D-4", "telefono", "abc")).status());
        assertEquals(400, post("/api/proveedores", "compras", m("razonSocial", "")).status());
        // A2 RF-03: se exige identificador y datos de contacto al guardar.
        assertEquals(400, post("/api/proveedores", "compras", m("razonSocial", "Cinco SA", "contacto", "Eva")).status());
        assertEquals(400, post("/api/proveedores", "compras", m("razonSocial", "Seis SA", "documentoFiscal", "D-6")).status());
    }

    @Test
    void PRV04_relacionaProveedorConProductosYCondicionesDeCompra() throws Exception {
        Resp v = put("/api/proveedores/1/productos/P002", "compras", m("precioUnitario", 12.5, "plazoDias", 7, "cantidadMinima", 10));
        assertEquals(200, v.status());
        var fila = v.body().path("productos");
        boolean visto = false;
        for (var f : fila) if (f.path("sku").asText().equals("P002")) { visto = true; assertEquals(12.5, f.path("precioUnitario").asDouble()); assertEquals(7, f.path("plazoDias").asInt()); }
        assertTrue(visto);
        assertEquals(400, put("/api/proveedores/1/productos/P002", "compras", m("precioUnitario", 0)).status());
        assertEquals(404, put("/api/proveedores/1/productos/NOEXISTE", "compras", m()).status());
    }

    @Test
    void PRV05_laRelacionInicialSeDeduceDeLasOrdenesSinInventarPrecios() {
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM producto_proveedor", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM producto_proveedor WHERE precio_unitario IS NOT NULL OR plazo_dias IS NOT NULL", Integer.class));
    }

    @Test
    void PRV06_soloComprasEscribeProveedores() throws Exception {
        assertEquals(403, post("/api/proveedores", "soporte", m("razonSocial", "X")).status());
        assertEquals(403, get("/api/proveedores", "ventas").status());
        assertEquals(403, post("/api/proveedores", "administracion", m("razonSocial", "X")).status());
        assertEquals(200, get("/api/proveedores", "administracion").status());
    }
}
