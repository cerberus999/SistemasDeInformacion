package com.construmax.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.construmax.domain.Almacen;
import com.construmax.domain.Producto;
import com.construmax.repository.AlmacenRepository;
import com.construmax.repository.ProductoRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unitaria")
@DisplayName("[UNITARIA] Resolución de producto y almacén en la pregunta (RF-16)")
class ResolutorPreguntaTest {
    private ResolutorPregunta r;

    @BeforeEach
    void preparar() {
        ProductoRepository pr = mock(ProductoRepository.class);
        AlmacenRepository ar = mock(AlmacenRepository.class);
        when(pr.findActivosConUnidad()).thenReturn(List.of(
                Producto.builder().sku("P001").nombre("Cemento").build(),
                Producto.builder().sku("P002").nombre("Varilla").build(),
                Producto.builder().sku("P003").nombre("Tubo PVC").build()));
        when(ar.findAllByOrderByIdAsc()).thenReturn(List.of(
                Almacen.builder().id("Central").descripcion("Almacén central").build(),
                Almacen.builder().id("Norte").descripcion("Almacén norte").build()));
        r = new ResolutorPregunta(pr, ar);
    }

    @Test
    void nombreEnPlural_resuelveElSku() {
        var x = r.resolver("¿Debemos reponer varillas? ¿Cuántas?", "P003", "Central");
        assertEquals("P002", x.sku());
        assertEquals("Central", x.almacenId());
        assertNotNull(x.nota());
    }

    @Test
    void almacenEnLaPregunta_loSobrescribe() {
        var x = r.resolver("¿Reponer cemento en el almacén Norte?", "P003", "Central");
        assertEquals("P001", x.sku());
        assertEquals("Norte", x.almacenId());
    }

    @Test
    void sinProductoNiAlmacen_conservaLosRecibidos() {
        var x = r.resolver("¿Debemos reponer? ¿Cuánto y por qué?", "P003", "Central");
        assertEquals("P003", x.sku());
        assertNull(x.nota());
    }

    @Test
    void dosProductos_pideAclaracion() {
        assertTrue(r.resolver("¿Reponer cemento o varillas?", "P003", "Central").requiereAclaracion());
    }

    @Test
    void dosAlmacenes_pideAclaracion() {
        assertTrue(r.resolver("¿Varillas en Norte o Central?", "P003", "Central").requiereAclaracion());
    }

    @Test
    void preguntaGeneral_activaModoCatalogo() {
        var x = r.resolver("¿Qué debemos reponer?", "P003", "Central");
        assertTrue(x.catalogo());
        assertEquals("Central", x.almacenId());
        assertTrue(r.resolver("¿Qué hay que comprar en Norte?", "P003", "Central").catalogo());
        assertEquals("Norte", r.resolver("¿Qué hay que comprar en Norte?", "P003", "Central").almacenId());
    }

    @Test
    void preguntasSobreUnProducto_noActivanCatalogo() {
        assertFalse(r.resolver("¿Debemos reponer este producto? ¿Cuánto y por qué?", "P003", "Central").catalogo());
        assertFalse(r.resolver("¿Qué cantidad de varillas debemos reponer?", "P003", "Central").catalogo());
        assertFalse(r.resolver("¿Debemos reponer?", "P003", "Central").catalogo());
    }
}
