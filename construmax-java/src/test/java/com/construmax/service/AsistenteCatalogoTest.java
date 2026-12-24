package com.construmax.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.construmax.domain.Producto;
import com.construmax.dto.AsistenteRequestDTO;
import com.construmax.dto.AsistenteResponseDTO;
import com.construmax.dto.ReposicionRequestDTO;
import com.construmax.dto.ReposicionResponseDTO;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Pregunta general "¿qué debemos reponer?": motor real por producto, resolutor y motor de BD simulados. */
@Tag("integracion")
@DisplayName("[INTEGRACION] Asistente: pregunta general sobre el catálogo (RF-16)")
class AsistenteCatalogoTest {
    private static final String CORTE = "2026-12-11T18:00:00-04:00";
    private AsistenteService asistente;
    private Map<String, Object> hechos;

    private ReposicionResponseDTO caso(String sku, String nombre, String unidad, double fisico) {
        BigDecimal f = BigDecimal.valueOf(fisico);
        return ReposicionService.calcularDesdeValores("snap-" + sku, OffsetDateTime.parse(CORTE), sku, nombre, "Central", unidad,
                "BD PostgreSQL (prueba)", f, new BigDecimal("4"), new BigDecimal("6"), new BigDecimal("2"), 6,
                new BigDecimal("6"), 3, new BigDecimal("10"), new BigDecimal("5"), new BigDecimal("18"), new BigDecimal("10"));
    }

    @BeforeEach
    void preparar() {
        ResolutorPregunta resolutor = mock(ResolutorPregunta.class);
        ReposicionService motor = mock(ReposicionService.class);
        when(resolutor.resolver(any(), any(), any())).thenReturn(new ResolutorPregunta.Resolucion("P003", "Central", "Pregunta general.", null, true));
        when(resolutor.productosActivos()).thenReturn(List.of(
                Producto.builder().sku("P001").nombre("Cemento").build(),
                Producto.builder().sku("P003").nombre("Tubo PVC").build(),
                Producto.builder().sku("P009").nombre("Roto").build()));
        when(motor.calcular(any(ReposicionRequestDTO.class))).thenAnswer(inv -> {
            String sku = ((ReposicionRequestDTO) inv.getArgument(0)).getSku();
            if (sku.equals("P001")) return caso("P001", "Cemento", "bolsas", 30);   // P alto: sin sugerencia
            if (sku.equals("P003")) return caso("P003", "Tubo PVC", "tubos", 16);   // SUGERIR 10
            throw new jakarta.persistence.EntityNotFoundException("Producto no encontrado: P009");
        });
        asistente = new AsistenteService(mock(ExistenciaService.class), motor);
        ReflectionTestUtils.setField(asistente, "resolutor", resolutor);
        ReflectionTestUtils.setField(asistente, "baseUrl", "");
    }

    private AsistenteResponseDTO consultar(boolean simular) {
        AsistenteRequestDTO a = new AsistenteRequestDTO();
        a.setTipoConsulta("REPOSICION"); a.setSku("P003"); a.setAlmacenId("Central"); a.setCorte(CORTE);
        a.setPregunta("¿Qué debemos reponer?"); a.setSimularFalloIa(simular);
        return a == null ? null : asistente.consultar(a);
    }

    @SuppressWarnings("unchecked")
    @Test
    void listaTodosLosProductos_conDecisionCantidadUnidadFuenteYCorte() {
        AsistenteResponseDTO r = consultar(true);
        assertEquals("LOCAL_FALLBACK", r.getModo());
        assertEquals("CATALOGO", r.getTipoConsulta());
        List<Map<String, Object>> items = (List<Map<String, Object>>) r.getHechos().get("items");
        assertEquals(3, items.size());
        assertEquals("SIN_SUGERENCIA", items.get(0).get("decision"));
        assertEquals("SUGERIR", items.get(1).get("decision"));
        assertEquals(0, new BigDecimal("10").compareTo((BigDecimal) items.get(1).get("cantidadSugeridaQ")));
        assertEquals("NO_CALCULABLE", items.get(2).get("decision"));
        assertEquals(1L, r.getHechos().get("requierenReposicion"));
        assertTrue(r.getRespuesta().contains("P003 Tubo PVC: SUGERIR, 10 tubos"));
        assertTrue(r.getRespuesta().contains("Fuente: BD PostgreSQL (prueba)"));
        assertTrue(r.getRespuesta().contains("2026-12-11T18:00-04:00"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void validador_aceptaListaFielYRechazaOmisionesYCifrasAjenas() {
        Map<String, Object> h = consultar(true).getHechos();
        String ok = "Almacén: Central\nP001 Cemento: sin sugerencia\nP003 Tubo PVC: sugerir, 10 tubos\nP009 Roto: no calculable\nFuente: BD\nCorte: 2026-12-11T18:00-04:00";
        assertNull(asistente.validarCatalogo(ok, h));
        assertNotNull(asistente.validarCatalogo(ok.replace("P001 Cemento: sin sugerencia\n", ""), h));
        assertNotNull(asistente.validarCatalogo(ok.replace("10 tubos", "12 tubos"), h));
        assertNotNull(asistente.validarCatalogo(ok + "\nP777 Otro: sugerir", h));
    }
}
