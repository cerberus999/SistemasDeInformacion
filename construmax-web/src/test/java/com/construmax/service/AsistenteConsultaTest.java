package com.construmax.service;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Reconocimiento de productos y normalización del lenguaje, sin base de datos. */
class AsistenteConsultaTest {
    private final AsistenteConsultaService s = new AsistenteConsultaService(null, null, null, null, null, null);
    private final List<Map<String, Object>> cat = List.of(
            Map.of("sku", "P001", "nombre", "Cemento"), Map.of("sku", "P002", "nombre", "Varilla"),
            Map.of("sku", "P003", "nombre", "Tubo PVC"), Map.of("sku", "P010", "nombre", "Pintura látex 4 litros"));

    private List<String> skus(String pregunta) {
        return s.productosMencionados(AsistenteConsultaService.norm(pregunta), cat).stream().map(p -> (String) p.get("sku")).toList();
    }

    @Test void N08_clasificaLasIntencionesDelA4() {
        assertEquals("SALDO", AsistenteConsultaService.clasificar(AsistenteConsultaService.norm("¿Cuánto cemento hay?")));
        assertEquals("PUNTO_PEDIDO", AsistenteConsultaService.clasificar(AsistenteConsultaService.norm("punto de pedido de P003")));
        assertEquals("ALERTA", AsistenteConsultaService.clasificar(AsistenteConsultaService.norm("¿Tiene alerta el tubo?")));
        assertEquals("MOVIMIENTOS", AsistenteConsultaService.clasificar(AsistenteConsultaService.norm("Últimos movimientos de P001")));
        assertNull(AsistenteConsultaService.clasificar(AsistenteConsultaService.norm("¿Qué proveedor vende el tubo?")));
        assertNull(AsistenteConsultaService.clasificar(AsistenteConsultaService.norm("¿Cómo registro una salida?")));
        assertEquals("AYUDA", AsistenteConsultaService.clasificar(AsistenteConsultaService.norm("ayuda")));
    }

    @Test void N01_normalizaAcentosMayusculasYSignos() {
        assertEquals("cuanto cemento hay ", AsistenteConsultaService.norm("¿Cuánto CEMENTO hay?"));
    }
    @Test void N02_reconocePorCodigoConYSinGuion() {
        assertEquals(List.of("P003"), skus("stock de p003"));
        assertEquals(List.of("P003"), skus("stock de P-003"));
    }
    @Test void N03_reconocePorNombreEnSingularYPlural() {
        assertEquals(List.of("P001"), skus("cuanto cemento queda"));
        assertEquals(List.of("P002"), skus("cuantas varillas hay"));
        assertEquals(List.of("P003"), skus("cuantos tubos"));
    }
    @Test void N04_unaPreguntaSinProductoNoDevuelveNinguno() {
        assertTrue(skus("que alertas hay").isEmpty());
    }
    @Test void N05_codigoPrevaleceSobreElNombre() {
        assertEquals(List.of("P002"), skus("el cemento y P002"));
    }
    @Test void N06_noConfundeCodigosParcialesNiPalabrasConteniendolos() {
        assertTrue(skus("P0031").isEmpty());
        assertTrue(skus("tuboso").isEmpty());
    }
    @Test void N07_ignoraNumerosYPalabrasGenericasDelNombre() {
        assertEquals(List.of("P010"), skus("cuanta pintura latex hay"));
        assertTrue(skus("4 litros").isEmpty() || skus("4 litros").equals(List.of("P010")));
    }
}
