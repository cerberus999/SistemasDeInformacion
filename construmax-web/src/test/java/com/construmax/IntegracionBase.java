package com.construmax;

import com.construmax.security.UsuariosInicializador;
import com.construmax.service.AlertaService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Base de las pruebas de integración: aplicación completa, PostgreSQL real, datos semilla reiniciados por prueba. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegracionBase {

    public static final String PASSWORD = "Test-Pass-2026";
    protected static final ObjectMapper JSON = new ObjectMapper();

    @Autowired protected MockMvc mvc;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired private Flyway flyway;
    @Autowired private UsuariosInicializador seed;
    @Autowired private AlertaService alertas;

    private final Map<String, String> tokens = new HashMap<>();

    @BeforeEach
    void reiniciarBase() {
        flyway.clean();
        flyway.migrate();
        seed.sembrar();
        alertas.evaluarTodo();
        tokens.clear();
    }

    protected String token(String usuario) throws Exception {
        if (tokens.containsKey(usuario)) return tokens.get(usuario);
        MvcResult r = mvc.perform(MockMvcRequestBuilders.post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("username", usuario, "password", PASSWORD)))).andReturn();
        String t = JSON.readTree(r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).path("token").asText();
        tokens.put(usuario, t);
        return t;
    }

    /** Resultado de una llamada: estado HTTP y cuerpo JSON. */
    public record Resp(int status, JsonNode body) {
        public String texto(String campo) { return body.path(campo).asText(); }
    }

    protected Resp call(String metodo, String url, String usuario, Object cuerpo) throws Exception {
        return call(metodo, url, usuario, cuerpo, Map.of());
    }

    protected Resp call(String metodo, String url, String usuario, Object cuerpo, Map<String, String> cabeceras) throws Exception {
        MockHttpServletRequestBuilder b = switch (metodo) {
            case "GET" -> MockMvcRequestBuilders.get(url);
            case "POST" -> MockMvcRequestBuilders.post(url);
            case "PUT" -> MockMvcRequestBuilders.put(url);
            case "DELETE" -> MockMvcRequestBuilders.delete(url);
            default -> throw new IllegalArgumentException(metodo);
        };
        if (usuario != null) b.header("Authorization", "Bearer " + token(usuario));
        cabeceras.forEach(b::header);
        if (cuerpo != null) b.contentType(MediaType.APPLICATION_JSON).content(cuerpo instanceof String s ? s : JSON.writeValueAsString(cuerpo));
        MvcResult r = mvc.perform(b).andReturn();
        String txt = r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return new Resp(r.getResponse().getStatus(), txt.isBlank() ? JSON.createObjectNode() : JSON.readTree(txt));
    }

    protected Resp get(String url, String usuario) throws Exception { return call("GET", url, usuario, null); }
    protected Resp post(String url, String usuario, Object body) throws Exception { return call("POST", url, usuario, body); }
    protected Resp put(String url, String usuario, Object body) throws Exception { return call("PUT", url, usuario, body); }

    protected static Map<String, Object> m(Object... kv) {
        Map<String, Object> r = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], kv[i + 1]);
        return r;
    }

    protected double saldo(String sku, String almacen) {
        return jdbc.queryForObject("SELECT COALESCE((SELECT fisico FROM existencia WHERE sku=? AND almacen_id=?),0)", Double.class, sku, almacen);
    }

    protected Map<String, Object> recepcion(String ref, String sku, String orden, int linea, Object cant) {
        return m("referenciaExterna", ref, "almacenId", "Central",
                "lineas", java.util.List.of(m("sku", sku, "idOrden", orden, "nroLinea", linea, "cantidadRecibida", cant)));
    }
}
