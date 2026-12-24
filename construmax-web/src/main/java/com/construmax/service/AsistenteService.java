package com.construmax.service;

import com.construmax.dto.AsistenteRequestDTO;
import com.construmax.dto.AsistenteResponseDTO;
import com.construmax.dto.ExistenciaDTO;
import com.construmax.dto.ReposicionRequestDTO;
import com.construmax.dto.ReposicionResponseDTO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class AsistenteService {
    private static final Logger log = LoggerFactory.getLogger(AsistenteService.class);
    private final ExistenciaService existenciaService;
    private final ReposicionService reposicionService;
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();

    @Value("${construmax.ai.base-url:}")
    private String baseUrl;
    @Value("${construmax.ai.model:gpt-4o-mini}")
    private String model;
    @Value("${construmax.ai.api-key:}")
    private String apiKey;
    @Value("${construmax.ai.timeout-ms:8000}")
    private long timeoutMs;

    /** Catálogo para verificar que la IA no mencione otro SKU (opcional: en pruebas unitarias puede faltar). */
    private com.construmax.repository.ProductoRepository productoRepo;

    public AsistenteService(ExistenciaService existenciaService, ReposicionService reposicionService) {
        this.existenciaService = existenciaService;
        this.reposicionService = reposicionService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setProductoRepo(com.construmax.repository.ProductoRepository productoRepo) {
        this.productoRepo = productoRepo;
    }

    public AsistenteResponseDTO consultar(AsistenteRequestDTO req) {
        String tipo = req.getTipoConsulta() == null ? "" : req.getTipoConsulta().trim().toUpperCase();
        if (!tipo.equals("EXISTENCIA") && !tipo.equals("REPOSICION")) {
            return AsistenteResponseDTO.builder().modo("LOCAL_ERROR_FUENTE").motivoModo("Solicitud ambigua: tipoConsulta debe ser EXISTENCIA o REPOSICION.")
                    .tipoConsulta(tipo).sku(req.getSku()).almacenId(req.getAlmacenId()).corte(OffsetDateTime.now())
                    .respuesta("No pude interpretar la consulta. Indique tipoConsulta=EXISTENCIA o REPOSICION, SKU y almacén.").validacionIa(false).build();
        }
        if (req.getSku() == null || req.getSku().isBlank() || req.getAlmacenId() == null || req.getAlmacenId().isBlank()) {
            return AsistenteResponseDTO.builder().modo("LOCAL_ERROR_FUENTE").motivoModo("Solicitud ambigua/incompleta: falta SKU o almacén.")
                    .tipoConsulta(tipo).sku(req.getSku()).almacenId(req.getAlmacenId()).corte(OffsetDateTime.now())
                    .respuesta("Faltan datos de la consulta (SKU y almacén son obligatorios).").validacionIa(false).build();
        }

        try {
            if (tipo.equals("EXISTENCIA")) return consultarExistencia(req);
            return consultarReposicion(req);
        } catch (jakarta.persistence.EntityNotFoundException e) {
            return AsistenteResponseDTO.builder().modo("LOCAL_ERROR_FUENTE").motivoModo("Fuente interna indisponible/inconsistente: " + e.getMessage())
                    .tipoConsulta(tipo).sku(req.getSku()).almacenId(req.getAlmacenId()).corte(OffsetDateTime.now())
                    .fuenteDatos("BD PostgreSQL").respuesta("No puedo responder con datos comprobables: " + e.getMessage()
                            + ". Indique el código exacto del producto (SKU) y un almacén válido.")
                    .validacionIa(false).detalleValidacionIa("No se consultó IA porque la fuente interna falló.").build();
        } catch (Exception e) {
            log.warn("Error consultando fuente interna", e);
            return AsistenteResponseDTO.builder().modo("LOCAL_ERROR_FUENTE").motivoModo("Fuente interna indisponible: " + e.getClass().getSimpleName())
                    .tipoConsulta(tipo).sku(req.getSku()).almacenId(req.getAlmacenId()).corte(OffsetDateTime.now())
                    .fuenteDatos("BD PostgreSQL").respuesta("No puedo responder con datos comprobables por una falla interna: " + e.getMessage())
                    .validacionIa(false).detalleValidacionIa("No se consultó IA porque la fuente interna falló.").build();
        }
    }

    private AsistenteResponseDTO consultarExistencia(AsistenteRequestDTO req) {
        ExistenciaDTO ex = existenciaService.consultarExistencia(req.getSku(), req.getAlmacenId());
        OffsetDateTime corte = OffsetDateTime.now();
        if (req.getCorte() != null && !req.getCorte().isBlank()) {
            try { corte = OffsetDateTime.parse(req.getCorte().trim()); }
            catch (Exception ignored) { /* se conserva el corte real de la consulta */ }
        }
        Map<String, Object> hechos = new LinkedHashMap<>();
        hechos.put("sku", ex.getSku()); hechos.put("nombre", ex.getNombreProducto()); hechos.put("almacenId", ex.getAlmacenId());
        hechos.put("fisico", ex.getFisico()); hechos.put("comprometidos", ex.getComprometidos()); hechos.put("disponible", ex.getDisponible());
        hechos.put("puntoPedido", ex.getPuntoPedido()); hechos.put("alertaReposicion", ex.isAlertaReposicion());
        hechos.put("estadoInventario", ex.getEstadoInventario());
        hechos.put("corte", corte.toString()); hechos.put("fuente", "BD PostgreSQL: tabla existencia/producto");
        String snapshot = "snap-ex-" + req.getSku() + "-" + req.getAlmacenId() + "-" + corte.toEpochSecond();
        return responderConIaOlocal("EXISTENCIA", req, hechos, snapshot, corte, "BD PostgreSQL (existencia/producto)",
                respuestaLocalExistencia(ex, corte), """
                        Responda SOLO con estas seis líneas, copiando literalmente los valores de HECHOS_JSON:
                        SKU: <sku>
                        Almacén: <almacenId>
                        Disponible: <disponible>
                        Alerta: <alertaReposicion>
                        Fuente: <fuente>
                        Corte: <corte>
                        No invente datos ni fechas; no cambie los valores.""");
    }

    private AsistenteResponseDTO consultarReposicion(AsistenteRequestDTO req) {
        ReposicionRequestDTO r = req.getDatosReposicion() != null ? req.getDatosReposicion() : new ReposicionRequestDTO();
        r.setSku(req.getSku()); r.setAlmacenId(req.getAlmacenId());
        if (req.getCorte() != null && !req.getCorte().isBlank()) r.setCorte(req.getCorte());
        ReposicionResponseDTO rep = reposicionService.calcularYRegistrar(r, "ASISTENTE");
        Map<String, Object> hechos = mapper.convertValue(rep, Map.class);
        // Normalizar valores temporales: convertValue puede emitir un epoch numérico.
        hechos.put("corte", rep.getCorte().toString());
        hechos.put("tipo", "reposicion");
        return responderConIaOlocal("REPOSICION", req, hechos, rep.getSnapshotId(), rep.getCorte(), rep.getFuenteDatos(),
                respuestaLocalReposicion(rep), """
                        Responda SOLO con estas siete líneas, copiando literalmente los valores de HECHOS_JSON:
                        SKU: <sku>
                        Almacén: <almacenId>
                        Decisión: <decision>
                        Cantidad: <cantidadSugeridaQ> <unidad>
                        Motivo: <motivo>
                        Fuente: <fuenteDatos>
                        Corte: <corte>
                        No invente datos ni fechas; no cambie los valores.""");
    }

    private AsistenteResponseDTO responderConIaOlocal(String tipo, AsistenteRequestDTO req, Map<String,Object> hechos, String snapshotId,
                                                      OffsetDateTime corte, String fuente, String local, String instruccion) {
        if (req.isSimularFalloIa()) {
            return build("LOCAL_FALLBACK", "Falla simulada de IA (timeout/controlado) para la defensa; se usó respuesta local con la misma instantánea.",
                    tipo, req, hechos, snapshotId, corte, fuente, local, false, "No se llamó a IA: simulación de fallo activada.");
        }
        if (baseUrl == null || baseUrl.isBlank()) {
            return build("LOCAL_FALLBACK", "No hay proveedor IA configurado (construmax.ai.base-url vacío); se usó respuesta local.",
                    tipo, req, hechos, snapshotId, corte, fuente, local, false, "Proveedor IA no configurado.");
        }
        try {
            String ia = llamarIa(instruccion, hechos);
            String validacion = validarSalidaIa(tipo, ia, hechos);
            if (validacion != null) {
                String extracto = ia.length() > 500 ? ia.substring(0, 500) + "..." : ia;
                return build("LOCAL_FALLBACK", "Salida de IA inválida/incompatible: " + validacion + ". Se usó respuesta local con la misma instantánea.",
                        tipo, req, hechos, snapshotId, corte, fuente, local, false, validacion + " | salida IA: " + extracto);
            }
            String respuesta = "IA REAL (validada): " + ia
                    + "\n\n[Comprobación local con los mismos hechos] " + local;
            return build("IA_REAL", "Respuesta generada por IA y validada contra contrato/hechos de la misma instantánea.",
                    tipo, req, hechos, snapshotId, corte, fuente, respuesta, true, "Salida IA válida.");
        } catch (Exception e) {
            log.warn("Fallo IA, usando fallback local", e);
            return build("LOCAL_FALLBACK", "Falla de IA/proveedor (" + e.getClass().getSimpleName() + ": " + safe(e.getMessage()) + "). Se usó respuesta local con la misma instantánea.",
                    tipo, req, hechos, snapshotId, corte, fuente, local, false, "Excepción al llamar/leer IA.");
        }
    }

    private String llamarIa(String instruccion, Map<String,Object> hechos) throws Exception {
        // Contexto autorizado (§3.1): hechos del snapshot; se omiten campos operativos (política, fórmula, faltantes, snapshotId).
        java.util.Set<String> permitidas = new java.util.LinkedHashSet<>(java.util.List.of(
                "sku", "nombre", "nombreProducto", "almacenId", "unidad", "fisico", "comprometidos", "disponible",
                "puntoPedido", "alertaReposicion", "estadoInventario", "entradasElegibles", "demandaDiaria", "leadTimeDias",
                "stockSeguridad", "revisionDias", "posicionProyectadaP", "puntoReposicionS",
                "objetivoCoberturaSmax", "brecha", "alertaStock", "alertaCritica", "decision",
                "cantidadSugeridaQ", "motivo", "fuente", "fuenteDatos", "corte"));
        Map<String, Object> contexto = new LinkedHashMap<>();
        hechos.forEach((k, v) -> { if (permitidas.contains(k)) contexto.put(k, v); });
        String context = mapper.writeValueAsString(contexto);
        String prompt = instruccion
                + "\nHECHOS_JSON=" + context
                + "\nCopie el campo corte literalmente (no invente fechas) y use solo los valores anteriores."
                + "\nDevuelva texto claro y breve; no incluya datos que no estén en los hechos.";
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", java.util.List.of(
                Map.of("role","system","content","Eres un asistente de inventario CONSTRUMAX. No inventes datos. Usa solo los hechos."),
                Map.of("role","user","content", prompt)
        ));
        body.put("temperature", 0);
        body.put("max_tokens", 280);
        HttpRequest.Builder rb = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl.replaceAll("/$", "") + "/chat/completions"))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
        if (apiKey != null && !apiKey.isBlank()) rb.header("Authorization", "Bearer " + apiKey);
        HttpResponse<String> resp = http.send(rb.build(), HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() / 100 != 2) throw new IllegalStateException("HTTP " + resp.statusCode() + " de IA: " + safe(resp.body()));
        JsonNode root = mapper.readTree(resp.body());
        JsonNode content = root.at("/choices/0/message/content");
        if (content.isMissingNode() || content.asText().isBlank()) throw new IllegalStateException("Respuesta IA sin contenido");
        return content.asText().trim();
    }

    /** Contrato mínimo comprobable: la salida IA sólo puede repetir hechos de la instantánea. */
    String validarSalidaIa(String tipo, String texto, Map<String,Object> hechos) {
        if (texto == null || texto.isBlank()) return "contenido vacío";
        if (texto.length() > 4000) return "respuesta demasiado larga";
        String t = texto.toLowerCase(java.util.Locale.ROOT);
        String sku = String.valueOf(hechos.get("sku"));
        String alm = String.valueOf(hechos.get("almacenId"));
        if (!contieneToken(texto, sku)) return "no menciona SKU del snapshot";
        if (!contieneToken(texto, alm)) return "no menciona almacén del snapshot";
        if (!t.contains("corte") && !t.contains("fecha")) return "no menciona corte/fecha";
        if (!t.contains("fuente")) return "no menciona fuente";
        Object corte = hechos.get("corte");
        if (corte != null) {
            String c = String.valueOf(corte);
            if (!texto.contains(c) && !(c.length() >= 10 && texto.contains(c.substring(0, 10)))) {
                return "no repite el corte del snapshot (" + c + ")";
            }
        }
        Object unidad = hechos.get("unidad");
        if (unidad != null && !t.contains(String.valueOf(unidad).toLowerCase(java.util.Locale.ROOT))) {
            return "no menciona la unidad del snapshot";
        }
        // Invención obvia: mencionar otro SKU (patrón Pnnn y cualquier código del catálogo).
        java.util.regex.Matcher otros = java.util.regex.Pattern.compile("(?i)\\bP\\d{3}\\b").matcher(texto);
        while (otros.find()) {
            if (!otros.group().equalsIgnoreCase(sku)) return "menciona otro SKU: " + otros.group();
        }
        if (productoRepo != null) {
            for (com.construmax.domain.Producto p : productoRepo.findAll()) {
                if (!p.getSku().equalsIgnoreCase(sku) && contieneToken(texto, p.getSku())) return "menciona otro SKU: " + p.getSku();
            }
        }
        if ("REPOSICION".equals(tipo)) {
            String decision = String.valueOf(hechos.get("decision"));
            String d1 = decision.toLowerCase(java.util.Locale.ROOT);
            String d2 = d1.replace('_', ' ');
            if (!t.contains(d1) && !t.contains(d2)) return "no repite la decisión del motor (" + decision + ")";
            Object q = hechos.get("cantidadSugeridaQ");
            if (q != null && !contieneNumero(texto, new BigDecimal(String.valueOf(q)))) {
                return "no incluye la cantidad del motor (" + fmt(new BigDecimal(String.valueOf(q))) + ")";
            }
        } else if ("EXISTENCIA".equals(tipo)) {
            if (!campoValido(texto, "disponible", hechos.get("disponible"))) return "no repite el disponible de la fuente";
            if (!campoValido(texto, "alerta", hechos.get("alertaReposicion"))) return "no repite la alerta de la fuente";
            if (!campoValido(texto, "fuente", hechos.get("fuente"))) return "no repite la fuente del snapshot";
        }
        return null;
    }

    private static boolean campoValido(String texto, String etiqueta, Object valor) {
        if (valor == null) return false;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?i)" + java.util.regex.Pattern.quote(etiqueta) + "\\s*:\\s*([^\\n]+)")
                .matcher(texto);
        while (m.find()) {
            String obtenido = m.group(1).trim();
            if (obtenido.equalsIgnoreCase(String.valueOf(valor))) return true;
            try {
                if (new BigDecimal(obtenido.replace(',', '.')).compareTo(new BigDecimal(String.valueOf(valor))) == 0) return true;
            } catch (NumberFormatException ignored) { }
        }
        return false;
    }

    private static boolean contieneToken(String texto, String token) {
        if (token == null || token.isBlank()) return false;
        return java.util.regex.Pattern.compile("(?i)(?<![A-Z0-9])" + java.util.regex.Pattern.quote(token) + "(?![A-Z0-9])")
                .matcher(texto).find();
    }

    private static boolean contieneNumero(String texto, BigDecimal esperado) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?<![A-Z0-9])\\d+(?:[.,]\\d+)?").matcher(texto);
        while (m.find()) {
            try {
                BigDecimal v = new BigDecimal(m.group().replace(',', '.'));
                if (v.compareTo(esperado) == 0) return true;
            } catch (NumberFormatException ignored) { }
        }
        return false;
    }

    private String respuestaLocalExistencia(ExistenciaDTO e, OffsetDateTime corte) {
        return String.format("Modo LOCAL. SKU %s (%s), almacén %s. Físico=%s, comprometidos=%s, disponible=%s, punto de pedido=%s. Estado de inventario=%s. Alerta reposición=%s. Fuente: BD PostgreSQL (existencia/producto). Corte: %s.",
                e.getSku(), e.getNombreProducto(), e.getAlmacenId(), fmt(e.getFisico()), fmt(e.getComprometidos()), fmt(e.getDisponible()), fmt(e.getPuntoPedido()), e.getEstadoInventario(), e.isAlertaReposicion(), corte);
    }

    private String respuestaLocalReposicion(ReposicionResponseDTO r) {
        String q = r.getCantidadSugeridaQ() == null ? "N/A" : fmt(r.getCantidadSugeridaQ()) + " " + r.getUnidad();
        return String.format("Modo LOCAL. SKU %s (%s), almacén %s. Decisión=%s. Cantidad sugerida=%s. Disponible=%s %s, P=%s, s=%s, S=%s, brecha=%s. Alerta stock=%s, alerta crítica=%s. Motivo: %s Fuente: %s. Corte: %s. Snapshot: %s.",
                r.getSku(), r.getNombreProducto(), r.getAlmacenId(), r.getDecision(), q,
                fmt(r.getDisponible()), r.getUnidad(), fmt(r.getPosicionProyectadaP()), fmt(r.getPuntoReposicionS()), fmt(r.getObjetivoCoberturaSmax()), fmt(r.getBrecha()),
                r.isAlertaStock(), r.isAlertaCritica(), r.getMotivo(), r.getFuenteDatos(), r.getCorte(), r.getSnapshotId());
    }

    private AsistenteResponseDTO build(String modo, String motivoModo, String tipo, AsistenteRequestDTO req, Map<String,Object> hechos,
                                       String snapshotId, OffsetDateTime corte, String fuente, String respuesta, boolean validacionIa, String detalle) {
        return AsistenteResponseDTO.builder().modo(modo).motivoModo(motivoModo).tipoConsulta(tipo).sku(req.getSku())
                .almacenId(req.getAlmacenId()).snapshotId(snapshotId).corte(corte).fuenteDatos(fuente).hechos(hechos)
                .respuesta(respuesta).validacionIa(validacionIa).detalleValidacionIa(detalle).build();
    }

    private static String fmt(BigDecimal n) { return n == null ? "N/D" : n.stripTrailingZeros().toPlainString(); }
    private static String safe(String s) { return s == null ? "" : (s.length() > 200 ? s.substring(0,200)+"..." : s); }
}
