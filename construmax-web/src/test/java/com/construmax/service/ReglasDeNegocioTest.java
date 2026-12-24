package com.construmax.service;

import static org.junit.jupiter.api.Assertions.*;

import com.construmax.exception.NegocioException;
import com.construmax.security.AuthService;
import com.construmax.security.Permisos;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Pruebas unitarias de las reglas puras (sin base de datos). */
class ReglasDeNegocioTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    // ---- Existencias y alertas ----
    @Test void U01_alertaCuandoSaldoIgualOInferiorAlPunto() {
        assertTrue(ExistenciaService.enAlerta(d("16"), d("18")));
        assertTrue(ExistenciaService.enAlerta(d("18"), d("18")), "Igual al punto también alerta");
        assertFalse(ExistenciaService.enAlerta(d("19"), d("18")));
    }
    @Test void U02_puntoCeroOsinConfigurarNoGeneraAlerta() {
        assertFalse(ExistenciaService.enAlerta(d("0"), d("0")));
        assertFalse(ExistenciaService.enAlerta(d("5"), null));
    }
    @Test void U03_estadoDeInventario() {
        assertEquals("AGOTADO", ExistenciaService.estadoInventario(d("0"), d("18")));
        assertEquals("BAJO_STOCK", ExistenciaService.estadoInventario(d("16"), d("18")));
        assertEquals("NORMAL", ExistenciaService.estadoInventario(d("30"), d("18")));
        assertEquals("SIN_PUNTO_CONFIGURADO", ExistenciaService.estadoInventario(d("30"), d("0")));
    }

    // ---- Productos ----
    @Test void U04_codigoDeProductoSeNormalizaYValida() {
        assertEquals("P004", ProductoService.normalizarCodigo(" p004 "));
        assertEquals("AB-1.2_3", ProductoService.normalizarCodigo("ab-1.2_3"));
        for (String malo : new String[]{null, "", "  ", "A", "con espacio", "x".repeat(21), "-ab", "a/b", "ñandú"})
            assertThrows(NegocioException.class, () -> ProductoService.normalizarCodigo(malo), String.valueOf(malo));
    }

    // ---- Proveedores ----
    @Test void U05_proveedorVacioListaTodoLoQueFalta() {
        List<String> f = ProveedorService.datosFaltantes(new HashMap<>());
        assertEquals(4, f.size());
    }
    @Test void U06_cualquierContactoBasta_YProveedorCompletoNoFalta() {
        Map<String, Object> p = new HashMap<>();
        p.put("documentoFiscal", "123"); p.put("email", "a@b.co"); p.put("condicionesPago", "30 días"); p.put("condicionesSuministro", "FOB");
        assertTrue(ProveedorService.datosFaltantes(p).isEmpty());
        p.put("condicionesPago", "   ");
        assertEquals(List.of("Condiciones de pago"), ProveedorService.datosFaltantes(p));
    }

    // ---- Reposición: datos críticos ----
    private Map<String, Object> proveedorCompleto() {
        Map<String, Object> p = new HashMap<>();
        p.put("estado", "ACTIVO"); p.put("documentoFiscal", "1"); p.put("contacto", "x"); p.put("condicionesPago", "c"); p.put("condicionesSuministro", "s");
        return p;
    }
    @Test void U07_sinProveedorNiCantidadFaltanDosCriticos() {
        assertEquals(List.of("Cantidad a solicitar", "Proveedor"), ReposicionSolicitudService.faltantes(null, null, null));
    }
    @Test void U08_proveedorSinPrecioNiPlazoMantieneEnRevision() {
        Map<String, Object> vinculo = new HashMap<>();
        List<String> f = ReposicionSolicitudService.faltantes(d("10"), proveedorCompleto(), vinculo);
        assertEquals(List.of("Precio unitario pactado", "Plazo de entrega (días)"), f);
    }
    @Test void U09_sinRelacionProductoProveedorFalta() {
        assertTrue(ReposicionSolicitudService.faltantes(d("10"), proveedorCompleto(), null).get(0).startsWith("Relación producto-proveedor"));
    }
    @Test void U10_todoCompletoNoFaltaNada() {
        Map<String, Object> v = new HashMap<>(); v.put("precioUnitario", d("5")); v.put("plazoDias", 4);
        assertTrue(ReposicionSolicitudService.faltantes(d("10"), proveedorCompleto(), v).isEmpty());
    }
    @Test void U11_cantidadCeroONegativaCuentaComoFaltante() {
        Map<String, Object> v = new HashMap<>(); v.put("precioUnitario", d("5")); v.put("plazoDias", 4);
        assertEquals(1, ReposicionSolicitudService.faltantes(d("0"), proveedorCompleto(), v).size());
        assertEquals(1, ReposicionSolicitudService.faltantes(d("-2"), proveedorCompleto(), v).size());
    }
    @Test void U12_proveedorInactivoNoSirve() {
        Map<String, Object> p = proveedorCompleto(); p.put("estado", "INACTIVO");
        Map<String, Object> v = new HashMap<>(); v.put("precioUnitario", d("5")); v.put("plazoDias", 4);
        assertTrue(ReposicionSolicitudService.faltantes(d("1"), p, v).get(0).startsWith("Proveedor activo"));
    }

    // ---- Seguridad ----
    @Test void U15_matrizDePermisos() {
        // Actores del A4 §1.3
        assertTrue(Permisos.deRol("ALMACEN").containsAll(java.util.Set.of(Permisos.PRODUCTOS_ESCRIBIR, Permisos.MOVIMIENTOS_REGISTRAR, Permisos.CONTEOS_REGISTRAR)));
        assertFalse(Permisos.deRol("ALMACEN").contains(Permisos.CONTEOS_AUTORIZAR), "Almacén no autoriza ajustes");
        assertTrue(Permisos.deRol("COMPRAS").containsAll(java.util.Set.of(Permisos.PROVEEDORES_ESCRIBIR, Permisos.ALERTAS_GESTIONAR, Permisos.REPOSICIONES_CONFIRMAR)));
        assertTrue(Permisos.deRol("ADMINISTRACION").contains(Permisos.CONTEOS_AUTORIZAR));
        assertFalse(Permisos.deRol("ADMINISTRACION").contains(Permisos.MOVIMIENTOS_REGISTRAR), "No opera la carga de movimientos");
        assertTrue(Permisos.deRol("VENTAS").isEmpty(), "Ventas solo consulta");
        assertTrue(Permisos.deRol("SOPORTE").contains(Permisos.USUARIOS_ADMINISTRAR));
        assertFalse(Permisos.deRol("SOPORTE").contains(Permisos.CONTEOS_AUTORIZAR), "No reemplaza la aprobación del área dueña");
        assertTrue(Permisos.deRol("INEXISTENTE").isEmpty());
        assertFalse(Permisos.esRolValido("ROOT"));
    }
    @Test void U16_contrasenaMinimaDeOchoCaracteres() {
        assertThrows(NegocioException.class, () -> AuthService.validarPassword("corta"));
        assertThrows(NegocioException.class, () -> AuthService.validarPassword(null));
        assertDoesNotThrow(() -> AuthService.validarPassword("suficiente1"));
    }
}
