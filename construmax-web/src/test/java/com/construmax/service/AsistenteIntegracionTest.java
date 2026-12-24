package com.construmax.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.construmax.domain.Almacen;
import com.construmax.domain.Existencia;
import com.construmax.domain.ExistenciaId;
import com.construmax.domain.ParametroReposicion;
import com.construmax.domain.Producto;
import com.construmax.domain.UnidadMedida;
import com.construmax.dto.AsistenteRequestDTO;
import com.construmax.dto.AsistenteResponseDTO;
import com.construmax.dto.ReposicionRequestDTO;
import com.construmax.dto.ReposicionResponseDTO;
import com.construmax.repository.AlmacenRepository;
import com.construmax.repository.ExistenciaRepository;
import com.construmax.repository.LineaOrdenRepository;
import com.construmax.repository.ParametroReposicionRepository;
import com.construmax.repository.ProductoRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityNotFoundException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Integración A5: servicios reales (motor + asistente + validación + HttpClient)
 * con repositorios JPA simulados y un servidor OpenAI-compatible local simulado.
 * Comprueba que IA y fallback conservan la MISMA instantánea del motor.
 */
class AsistenteIntegracionTest {

    private static final String CORTE = "2026-12-11T18:00:00-04:00";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static HttpServer servidorIa;
    private static boolean respuestaInvalida;

    @Mock private ProductoRepository productoRepo;
    @Mock private ExistenciaRepository existenciaRepo;
    @Mock private ParametroReposicionRepository parametroRepo;
    @Mock private LineaOrdenRepository lineaOrdenRepo;
    @Mock private AlmacenRepository almacenRepo;
    @Mock private ExistenciaService existenciaService;

    private ReposicionService motor;
    private AsistenteService asistente;

    @BeforeAll
    static void iniciarProveedorIaSimulado() throws Exception {
        servidorIa = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidorIa.createContext("/v1/chat/completions", exchange -> {
            String cuerpo = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String texto;
            try {
                JsonNode root = MAPPER.readTree(cuerpo);
                String prompt = root.at("/messages/1/content").asText();
                String jsonHechos = prompt.substring(prompt.indexOf("HECHOS_JSON=") + "HECHOS_JSON=".length());
                JsonNode h = MAPPER.readTree(jsonHechos);
                if (respuestaInvalida) {
                    texto = "SKU P003 en Central: decisión SUGERIR, cantidad 10 tubos, pero P001 también. "
                          + "Fuente: BD. Corte: " + h.get("corte").asText();
                } else {
                    texto = String.format(
                        "SKU %s en almacén %s: decisión %s, cantidad sugerida %s %s, motivo %s. "
                      + "Fuente: %s. Corte: %s.",
                        h.get("sku").asText(), h.get("almacenId").asText(),
                        h.get("decision").asText(), h.get("cantidadSugeridaQ").asText(),
                        h.get("unidad").asText(), h.get("motivo").asText(),
                        h.get("fuenteDatos").asText(), h.get("corte").asText());
                }
                Map<String, Object> msg = new LinkedHashMap<>();
                msg.put("role", "assistant");
                msg.put("content", texto);
                Map<String, Object> choice = new LinkedHashMap<>();
                choice.put("index", 0);
                choice.put("message", msg);
                Map<String, Object> respuesta = new LinkedHashMap<>();
                respuesta.put("choices", java.util.List.of(choice));
                byte[] salida = MAPPER.writeValueAsBytes(respuesta);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, salida.length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(salida); }
            } catch (Exception e) {
                byte[] err = ("{\"error\":\"" + e.getMessage() + "\"}").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(500, err.length);
                try (OutputStream os = exchange.getResponseBody()) { os.write(err); }
            }
        });
        servidorIa.start();
    }

    @AfterAll
    static void detenerProveedorIa() { servidorIa.stop(0); }

    @BeforeEach
    void preparar() {
        MockitoAnnotations.openMocks(this);
        UnidadMedida um = UnidadMedida.builder().id(3).nombre("tubos").abreviatura("tub").build();
        Producto producto = Producto.builder().sku("P003").nombre("Tubo PVC").unidadMedida(um)
                .puntoPedido(new BigDecimal("18")).estado("ACTIVO").build();
        ParametroReposicion param = ParametroReposicion.builder().producto(producto).almacenId("Central")
                .demandaDiaria(new BigDecimal("2")).leadTimeDias(6).stockSeguridad(new BigDecimal("6"))
                .revisionDias(3).minimo(new BigDecimal("10")).multiplo(new BigDecimal("5"))
                .vigenteDe(LocalDate.parse("2026-12-11")).build();

        when(almacenRepo.existsById("Central")).thenReturn(true);
        when(productoRepo.findBySkuWithRelations("P003")).thenReturn(Optional.of(producto));
        when(existenciaRepo.findBySkuAndAlmacen("P003", "Central")).thenReturn(Optional.of(
                Existencia.builder().id(new ExistenciaId("P003", "Central")).producto(producto)
                        .fisico(new BigDecimal("16")).comprometidos(new BigDecimal("4")).umbralCritico(new BigDecimal("10")).build()));
        when(parametroRepo.vigente(org.mockito.ArgumentMatchers.eq("P003"), org.mockito.ArgumentMatchers.eq("Central"),
                org.mockito.ArgumentMatchers.any())).thenReturn(Optional.of(param));
        when(lineaOrdenRepo.sumEntradasElegibles(org.mockito.ArgumentMatchers.eq("P003"), org.mockito.ArgumentMatchers.eq("Central"),
                org.mockito.ArgumentMatchers.any())).thenReturn(new BigDecimal("6"));

        motor = new ReposicionService(productoRepo, existenciaRepo, parametroRepo, lineaOrdenRepo, almacenRepo);
        asistente = new AsistenteService(existenciaService, motor);
        ReflectionTestUtils.setField(asistente, "baseUrl",
                "http://127.0.0.1:" + servidorIa.getAddress().getPort() + "/v1");
        ReflectionTestUtils.setField(asistente, "model", "llama3.2");
        ReflectionTestUtils.setField(asistente, "apiKey", "");
        ReflectionTestUtils.setField(asistente, "timeoutMs", 5000L);
        respuestaInvalida = false;
    }

    private ReposicionRequestDTO casoBase() {
        ReposicionRequestDTO r = new ReposicionRequestDTO();
        r.setSku("P003");
        r.setAlmacenId("Central");
        r.setCorte(CORTE);
        r.setFisicoOverride(new BigDecimal("16"));
        r.setComprometidosOverride(new BigDecimal("4"));
        r.setEntradasElegiblesOverride(new BigDecimal("6"));
        return r;
    }

    private AsistenteRequestDTO consulta(boolean simularFallo) {
        AsistenteRequestDTO a = new AsistenteRequestDTO();
        a.setTipoConsulta("REPOSICION");
        a.setSku("P003");
        a.setAlmacenId("Central");
        a.setCorte(CORTE);
        a.setPregunta("¿Debemos reponer P003? ¿Cuánto y por qué?");
        a.setSimularFalloIa(simularFallo);
        a.setDatosReposicion(casoBase());
        return a;
    }

    @Test
    void iaReal_conservaSnapshotCorteDecisionYCantidadDelMotor() {
        ReposicionResponseDTO esperado = motor.calcular(casoBase());
        AsistenteResponseDTO actual = asistente.consultar(consulta(false));

        assertEquals("SUGERIR", esperado.getDecision());
        assertEquals(0, new BigDecimal("10").compareTo(esperado.getCantidadSugeridaQ()));
        assertEquals("IA_REAL", actual.getModo());
        assertTrue(actual.isValidacionIa(), actual.getDetalleValidacionIa());
        assertEquals(esperado.getSnapshotId(), actual.getSnapshotId());
        assertEquals(esperado.getCorte(), actual.getCorte());
        assertEquals(esperado.getDecision(), actual.getHechos().get("decision"));
        assertEquals(0, new BigDecimal("10").compareTo(new BigDecimal(String.valueOf(actual.getHechos().get("cantidadSugeridaQ")))));
        assertTrue(actual.getRespuesta().contains("IA REAL (validada)"));
    }

    @Test
    void falloSimulado_conservaLaMismaInstantanea() {
        ReposicionResponseDTO esperado = motor.calcular(casoBase());
        AsistenteResponseDTO actual = asistente.consultar(consulta(true));

        assertEquals("LOCAL_FALLBACK", actual.getModo());
        assertFalse(actual.isValidacionIa());
        assertEquals(esperado.getSnapshotId(), actual.getSnapshotId());
        assertEquals(esperado.getCorte(), actual.getCorte());
        assertEquals(esperado.getDecision(), actual.getHechos().get("decision"));
        assertEquals(esperado.getCantidadSugeridaQ(), new BigDecimal(String.valueOf(actual.getHechos().get("cantidadSugeridaQ"))));
        assertEquals(esperado.getUnidad(), actual.getHechos().get("unidad"));
        assertTrue(actual.getRespuesta().contains("10 tubos"));
    }

    @Test
    void salidaIncompatible_caeAlRespaldoLocal() {
        respuestaInvalida = true;
        AsistenteResponseDTO actual = asistente.consultar(consulta(false));
        assertEquals("LOCAL_FALLBACK", actual.getModo());
        assertTrue(actual.getDetalleValidacionIa().contains("otro SKU"), actual.getDetalleValidacionIa());
        assertEquals("snap-P003-Central-" + OffsetDateTime.parse(CORTE).toEpochSecond(), actual.getSnapshotId());
    }

    @Test
    void fuenteInternaIndisponible_noMuestraCifras() {
        when(productoRepo.findBySkuWithRelations("P999"))
                .thenThrow(new EntityNotFoundException("Producto no encontrado: P999"));
        AsistenteRequestDTO req = new AsistenteRequestDTO();
        req.setTipoConsulta("REPOSICION");
        req.setSku("P999");
        req.setAlmacenId("Central");
        AsistenteResponseDTO actual = asistente.consultar(req);
        assertEquals("LOCAL_ERROR_FUENTE", actual.getModo());
        assertFalse(actual.getRespuesta().contains("P=18"));
        assertTrue(actual.getRespuesta().contains("No puedo responder"));
    }

    @Test
    void solicitudAmbigua_pideAclaracion() {
        AsistenteRequestDTO req = new AsistenteRequestDTO();
        req.setTipoConsulta("");
        req.setSku("P003");
        req.setAlmacenId("Central");
        AsistenteResponseDTO actual = asistente.consultar(req);
        assertEquals("LOCAL_ERROR_FUENTE", actual.getModo());
        assertTrue(actual.getRespuesta().contains("tipoConsulta"));
    }

    @Test
    void validador_rechazaSalidaQueMencionaOtroSku() {
        Map<String, Object> hechos = Map.of("sku", "P003", "almacenId", "Central",
                "decision", "SUGERIR", "cantidadSugeridaQ", "10");
        String valido = "SKU P003 en Central: decisión SUGERIR, cantidad 10 tubos. Fuente BD. Corte 2026-12-11.";
        assertNull(asistente.validarSalidaIa("REPOSICION", valido, hechos));
        assertNotNull(asistente.validarSalidaIa("REPOSICION",
                valido.replace("P003", "P001"), hechos));
    }
}
