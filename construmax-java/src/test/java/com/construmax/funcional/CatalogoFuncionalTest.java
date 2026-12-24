package com.construmax.funcional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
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
 * Catálogo persistente por la ruta real /api/productos y /api/proveedores.
 * Reales: controladores, validación, servicios, JPA y PostgreSQL. Se verifica la respuesta HTTP y la fila en la BD.
 */
@Tag("funcional")
@AutoConfigureMockMvc
@DisplayName("[FUNCIONAL] Catálogo de productos y proveedores persistente (RF-01, RF-03)")
class CatalogoFuncionalTest extends BaseDatosPrueba {

    @Autowired private MockMvc mvc;

    private int idUnidad(String nombre) {
        return jdbc.queryForObject("SELECT id FROM unidad_medida WHERE nombre = ?", Integer.class, nombre);
    }

    private String productoJson(String sku, String nombre, String pp) {
        return """
            {"sku":"%s","nombre":"%s","idUnidad":%d,"puntoPedido":%s}
            """.formatted(sku, nombre, idUnidad("bolsas"), pp);
    }

    @Test
    @DisplayName("FT-CAT-01 Alta de P010 persiste; el alta repetida (p010) devuelve 409 SKU_DUPLICADO y conserva la ficha original")
    void altaPersisteYDuplicadoSeRechaza() throws Exception {
        mvc.perform(post("/api/productos").contentType(MediaType.APPLICATION_JSON).content(productoJson("P010", "Cal hidratada", "6")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("P010"))
                .andExpect(jsonPath("$.estado").value("ACTIVO"));
        assertEquals("Cal hidratada", jdbc.queryForObject("SELECT nombre FROM producto WHERE sku = 'P010'", String.class));

        mvc.perform(post("/api/productos").contentType(MediaType.APPLICATION_JSON).content(productoJson("p010", "Otro nombre", "1")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("SKU_DUPLICADO"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM producto WHERE sku = 'P010'", Integer.class));
        assertEquals("Cal hidratada", jdbc.queryForObject("SELECT nombre FROM producto WHERE sku = 'P010'", String.class));

        mvc.perform(get("/api/productos")).andExpect(jsonPath("$[*].sku", hasItem("P010")));
    }

    @Test
    @DisplayName("FT-CAT-02 Modificación de punto de pedido persiste; datos inválidos devuelven 400 sin escribir")
    void modificacionYValidacion() throws Exception {
        mvc.perform(put("/api/productos/P002").contentType(MediaType.APPLICATION_JSON).content(productoJson("P002", "Varilla 12 mm", "13")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.puntoPedido").value(13));
        assertEquals(0, new BigDecimal("13").compareTo(jdbc.queryForObject("SELECT punto_pedido FROM producto WHERE sku='P002'", BigDecimal.class)));

        mvc.perform(put("/api/productos/P002").contentType(MediaType.APPLICATION_JSON).content(productoJson("P002", "Varilla", "-1")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errores.puntoPedido").exists());
        assertEquals(0, new BigDecimal("13").compareTo(jdbc.queryForObject("SELECT punto_pedido FROM producto WHERE sku='P002'", BigDecimal.class)));
    }

    @Test
    @DisplayName("FT-CAT-03 Baja de P001 con movimientos: 409 y se conserva; la desactivación lo saca de la lista activa sin perder historial")
    void bajaConReferenciasYDesactivacion() throws Exception {
        int movimientos = jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario WHERE sku='P001'", Integer.class);
        mvc.perform(delete("/api/productos/P001"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("PRODUCTO_CON_REFERENCIAS"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM producto WHERE sku='P001'", Integer.class));

        mvc.perform(patch("/api/productos/P001/estado").contentType(MediaType.APPLICATION_JSON).content("{\"estado\":\"INACTIVO\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("INACTIVO"));
        mvc.perform(get("/api/productos")).andExpect(jsonPath("$[*].sku", not(hasItem("P001"))));
        mvc.perform(get("/api/productos").param("incluirInactivos", "true")).andExpect(jsonPath("$[*].sku", hasItem("P001")));
        assertEquals(movimientos, jdbc.queryForObject("SELECT COUNT(*) FROM movimiento_inventario WHERE sku='P001'", Integer.class));

        // Un producto sin referencias sí se puede borrar.
        mvc.perform(post("/api/productos").contentType(MediaType.APPLICATION_JSON).content(productoJson("P011", "Temporal", "0")))
                .andExpect(status().isCreated());
        mvc.perform(delete("/api/productos/P011")).andExpect(status().isOk()).andExpect(jsonPath("$.resultado").value("ELIMINADO"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM producto WHERE sku='P011'", Integer.class));
    }

    @Test
    @DisplayName("FT-CAT-04 Proveedor: alta persiste, razón social repetida 409, y con órdenes no se borra")
    void proveedores() throws Exception {
        mvc.perform(post("/api/proveedores").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"razonSocial\":\"Ferretería Andina\",\"contacto\":\"ventas@andina.example\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("ACTIVO"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM proveedor WHERE razon_social='Ferretería Andina'", Integer.class));

        mvc.perform(post("/api/proveedores").contentType(MediaType.APPLICATION_JSON).content("{\"razonSocial\":\"  ferretería andina \"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("PROVEEDOR_DUPLICADO"));

        int demo = jdbc.queryForObject("SELECT id FROM proveedor WHERE razon_social='Proveedor Demo S.R.L.'", Integer.class);
        mvc.perform(delete("/api/proveedores/" + demo))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("PROVEEDOR_CON_REFERENCIAS"))
                .andExpect(jsonPath("$.detail", containsString("órdenes")));
    }
}
