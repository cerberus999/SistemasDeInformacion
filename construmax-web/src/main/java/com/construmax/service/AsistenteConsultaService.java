package com.construmax.service;

import com.construmax.security.Permisos;
import com.construmax.security.UsuarioAutenticado;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import com.construmax.domain.*;
import com.construmax.repository.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Asistente de consulta en lenguaje natural (P7; A2 RF-16, RF-17, RN-07; A4 §4.3 responderConsulta).
 * <pre>
 *  intencion = clasificar(pregunta)
 *  si intencion no está en {SALDO, PUNTO_PEDIDO, ALERTA, MOVIMIENTOS}: DERIVAR("consulta fuera de alcance")
 *  si no autorizado(usuario, intencion): NEGAR
 *  sku = identificarProducto(pregunta);  si sku es null: PEDIR_ACLARACION("indicar código o nombre del producto")
 *  datos = inventario.consultar(sku, almacén o "Central", ahora);  si datos es null: DERIVAR("sin fuente vigente")
 *  RESPUESTA(saldo, disponible, punto_pedido, alerta, fuente = "existencias + alertas", corte = ahora)
 * </pre>
 * Solo lectura: no escribe en el inventario (A4 §3.4). Cada consulta se registra en consulta_asistente.
 */
@Service
public class AsistenteConsultaService {

    private static final Logger log = LoggerFactory.getLogger(AsistenteConsultaService.class);
    private static final String ALMACEN_DEFAULT = "Central";
    private static final ZoneId ZONA = ZoneId.of("America/La_Paz");
    private static final Set<String> STOP = Set.of("para", "con", "sin", "los", "las", "del", "una", "uno", "que", "por",
            "metros", "kilos", "unidad", "unidades", "tipo", "marca");

    private final ProductoRepository productoRepo;
    private final ExistenciaRepository existenciaRepo;
    private final MovimientoInventarioRepository movimientoRepo;
    private final AlertaRepository alertaRepo;
    private final AlmacenRepository almacenRepo;
    private final ConsultaAsistenteRepository consultaRepo;

    public AsistenteConsultaService(ProductoRepository productoRepo, ExistenciaRepository existenciaRepo,
                                    MovimientoInventarioRepository movimientoRepo, AlertaRepository alertaRepo,
                                    AlmacenRepository almacenRepo, ConsultaAsistenteRepository consultaRepo) {
        this.productoRepo = productoRepo;
        this.existenciaRepo = existenciaRepo;
        this.movimientoRepo = movimientoRepo;
        this.alertaRepo = alertaRepo;
        this.almacenRepo = almacenRepo;
        this.consultaRepo = consultaRepo;
    }

    /** Resultado interno: tipo de resultado del A4 (RESPUESTA, PEDIR_ACLARACION, DERIVAR, NEGAR). */
    private record R(String intencion, String resultado, String texto, Object datos, String fuente, String derivarA) { }

    @Transactional
    public Map<String, Object> preguntar(String pregunta, UsuarioAutenticado u) {
        OffsetDateTime corte = OffsetDateTime.now(ZONA);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("pregunta", pregunta);
        out.put("modo", "LOCAL");
        out.put("corte", corte.toString());
        String sku = null, almacen = null;
        R r;
        try {
            String q = norm(pregunta);
            String intencion = clasificar(q);
            if (q.isBlank()) {
                r = new R("VACIA", "PEDIR_ACLARACION", "Escriba su consulta, por ejemplo: «¿Cuál es el saldo y el punto de pedido de P003?».", null, null, null);
            } else if ("AYUDA".equals(intencion)) {
                r = ayuda();
            } else if (intencion == null) {
                r = derivar(q);
            } else if (!autorizado(u)) {
                r = new R(intencion, "NEGAR", "Su rol no tiene permiso para consultar existencias.", null, null, null);
            } else {
                List<Map<String, Object>> productos = productoRepo.findAllByOrderBySkuAsc().stream()
                        .map(p -> Mapas.m("sku", p.getSku(), "nombre", p.getNombre(), "estado", p.getEstado())).toList();
                List<Map<String, Object>> cand = productosMencionados(q, productos);
                almacen = almacenMencionado(q);
                String alm = almacen == null ? ALMACEN_DEFAULT : almacen;
                if (cand.size() > 1) {
                    StringBuilder sb = new StringBuilder("No puedo identificar con certeza el producto. Indique el código o el nombre completo de uno de estos:\n");
                    List<Map<String, Object>> sinCifras = new ArrayList<>();
                    for (Map<String, Object> p : cand) {
                        sb.append("• ").append(p.get("sku")).append(" · ").append(p.get("nombre")).append('\n');
                        sinCifras.add(Map.of("sku", p.get("sku"), "nombre", p.get("nombre")));
                    }
                    r = new R(intencion, "PEDIR_ACLARACION", sb.toString().trim(), sinCifras, null, null);
                } else if (cand.isEmpty()) {
                    Matcher cod = Pattern.compile("(?<![a-z0-9])p-?\\d{2,}(?![a-z0-9])").matcher(q);
                    String txt = cod.find()
                            ? "No existe un producto con el código " + cod.group().toUpperCase(Locale.ROOT).replace("-", "") + ". Indique el código o el nombre del producto."
                            : "Indique el código o el nombre del producto (por ejemplo P003 o «tubo PVC»). No informo un saldo sin identificar el producto.";
                    r = new R(intencion, "PEDIR_ACLARACION", txt, null, null, null);
                } else {
                    sku = (String) cand.get(0).get("sku");
                    almacen = alm;
                    r = "MOVIMIENTOS".equals(intencion) ? movimientos(cand.get(0), alm, corte) : existencia(intencion, cand.get(0), alm, corte);
                }
            }
        } catch (DataAccessException e) {
            // A3/A4: sin fuente vigente se deriva al área dueña del dato; nunca se responde con cifras inventadas.
            log.warn("Fuente interna no disponible para el asistente", e);
            r = new R("SIN_FUENTE", "DERIVAR", "No hay una fuente vigente para responder en este momento. Consulte al área de Almacén o a Soporte.",
                    null, null, "Soporte");
        }
        out.put("intencion", r.intencion);
        out.put("resultado", r.resultado);
        out.put("respuesta", r.texto);
        out.put("fuente", r.fuente);
        out.put("sku", sku);
        out.put("almacen", almacen);
        if (r.derivarA != null) out.put("derivarA", r.derivarA);
        if (r.datos != null) out.put("datos", r.datos);
        out.put("sugerencias", sugerencias(r.resultado));
        registrar(u, pregunta, r, sku, almacen, corte);
        return out;
    }

    // ------------------------------------------------------------------ intención (A4: clasificar)
    static String clasificar(String q) {
        if (q.isBlank()) return null;
        if (q.split(" ").length <= 3 && tiene(q, "hola", "buenas", "buenos dias")) return "AYUDA";
        if (tiene(q, "ayuda", "que puedes", "que sabes", "en que me ayudas", "como te uso")) return "AYUDA";
        // Procedimientos, catálogo, proveedores, compras, conteos, usuarios: fuera del alcance de P7.
        String sinPunto = sinPuntoDePedido(q);
        if (tiene(sinPunto, "como ", "proveedor", "precio", "cuesta", "costo", "vale", "orden", "pedido", "comprar", "repon", "conteo",
                "ajuste", "autoriz", "usuario", "contrasena", "rol ", "roles", "permiso", "modulo", "registr", "crear")) return null;
        if (tiene(q, "movimiento", "historial", "entradas", "salidas", "ultima salida", "ultima entrada", "se movio", "kardex")) return "MOVIMIENTOS";
        if (tiene(q, "alerta", "bajo stock", "stock bajo", "se esta acabando", "se acaba", "agotad")) return "ALERTA";
        if (tiene(q, "punto de pedido", "punto de reposicion", "minimo")) return "PUNTO_PEDIDO";
        if (tiene(q, "saldo", "stock", "existencia", "disponible", "cuanto", "cuantos", "cuantas", "hay ", "queda", "inventario",
                "informacion", "datos del producto", "estado del producto")) return "SALDO";
        return null;
    }

    private static boolean autorizado(UsuarioAutenticado u) {
        // A4 F-02: usuario interno con rol autorizado para consultar existencias (todos los roles del sistema).
        return u != null && Permisos.esRolValido(u.rol());
    }

    // ------------------------------------------------------------------ respuestas
    private R existencia(String intencion, Map<String, Object> prod, String almacen, OffsetDateTime corte) {
        String sku = (String) prod.get("sku");
        Existencia e = existenciaRepo.findBySkuAndAlmacen(sku, almacen).orElse(null);
        if (e == null) {
            return new R(intencion, "DERIVAR", "No hay saldo registrado de " + sku + " en el almacén " + almacen
                    + " (sin fuente vigente para el corte). Consulte al área de Almacén.", null, null, "Almacén");
        }
        Map<String, Object> f = Mapas.m("fisico", e.getFisico(), "comprometidos", e.getComprometidos(), "disponible", e.getDisponible(),
                "puntoPedido", e.getProducto().getPuntoPedido());
        String alerta = estadoAlerta(sku, almacen);
        String unidad = e.getProducto().getUnidadMedida() == null ? "unidades" : e.getProducto().getUnidadMedida().getNombre();
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("sku", sku);
        datos.put("nombre", prod.get("nombre"));
        datos.put("almacen", almacen);
        datos.put("saldo", f.get("fisico"));
        datos.put("comprometidos", f.get("comprometidos"));
        datos.put("disponible", f.get("disponible"));
        datos.put("puntoPedido", f.get("puntoPedido"));
        datos.put("unidad", unidad);
        datos.put("alerta", alerta);
        String inactivo = "INACTIVO".equals(prod.get("estado")) ? " (producto INACTIVO)" : "";
        String texto = String.format("%s · %s%s (%s): saldo %s %s, disponible %s (comprometidos %s), punto de pedido %s, alerta %s.%nFuente: existencias + alertas. Corte: %s.",
                sku, prod.get("nombre"), inactivo, almacen, fmt(f.get("fisico")), unidad, fmt(f.get("disponible")), fmt(f.get("comprometidos")),
                fmt(f.get("puntoPedido")), alerta, corte);
        return new R(intencion, "RESPUESTA", texto, datos, "existencias + alertas", null);
    }

    private R movimientos(Map<String, Object> prod, String almacen, OffsetDateTime corte) {
        String sku = (String) prod.get("sku");
        List<Map<String, Object>> filas = movimientoRepo.historial(sku, almacen, null, PageRequest.of(0, 5)).stream()
                .map(m -> Mapas.m("fecha", m.getFecha(), "tipo", m.getTipo(), "cantidad", m.getCantidad(), "origen", m.getOrigen(), "usuario", m.getUsuario()))
                .toList();
        if (filas.isEmpty()) {
            return new R("MOVIMIENTOS", "DERIVAR", "No hay movimientos registrados de " + sku + " en " + almacen
                    + " (sin fuente vigente). Consulte al área de Almacén.", null, null, "Almacén");
        }
        R saldo = existencia("MOVIMIENTOS", prod, almacen, corte);
        StringBuilder sb = new StringBuilder("Últimos movimientos de " + sku + " · " + prod.get("nombre") + " (" + almacen + "):\n");
        for (Map<String, Object> f : filas) {
            sb.append("• ").append(f.get("tipo")).append(' ').append(fmt(f.get("cantidad"))).append(" · ").append(nv(f.get("origen")))
                    .append(" · usuario ").append(nv(f.get("usuario"))).append('\n');
        }
        if ("RESPUESTA".equals(saldo.resultado)) {
            @SuppressWarnings("unchecked") Map<String, Object> d = (Map<String, Object>) saldo.datos;
            sb.append("Saldo actual ").append(fmt(d.get("saldo"))).append(' ').append(d.get("unidad")).append(", alerta ").append(d.get("alerta")).append(".\n");
        }
        sb.append("Fuente: movimientos + existencias. Corte: ").append(corte).append('.');
        return new R("MOVIMIENTOS", "RESPUESTA", sb.toString(), filas, "movimientos + existencias", null);
    }

    private String estadoAlerta(String sku, String almacen) {
        List<Alerta> a = alertaRepo.activas(sku, almacen);
        return a.isEmpty() ? "sin alerta activa" : a.get(0).getEstado();
    }

    private static R ayuda() {
        return new R("AYUDA", "RESPUESTA", """
                Respondo consultas de saldo, disponible, punto de pedido, alerta y movimientos de un producto, con fuente y corte. Ejemplos:
                • «¿Cuál es el saldo y el punto de pedido de P003?» · «¿Cuánto cemento hay?» · «Stock de P002 en Central»
                • «¿Tiene alerta el tubo PVC?» · «Últimos movimientos de P001»
                Indique siempre el código o el nombre del producto. Otras consultas (proveedores, compras, conteos o uso del sistema) las derivo al área responsable.""",
                null, null, null);
    }

    /** A4: DERIVAR("consulta fuera de alcance") al área dueña del dato. */
    private static R derivar(String qOriginal) {
        String q = sinPuntoDePedido(qOriginal);
        String area;
        String donde;
        if (tiene(q, "proveedor", "precio", "cuesta", "costo", "vale", "orden", "pedido", "comprar", "repon")) {
            area = "Compras"; donde = "los módulos Proveedores y Reposiciones";
        } else if (tiene(q, "conteo", "ajuste", "autoriz")) {
            area = "Administración"; donde = "el módulo Existencias y conteos";
        } else {
            area = "Soporte"; donde = "Soporte técnico";
        }
        return new R("FUERA_DE_ALCANCE", "DERIVAR", "Esa consulta está fuera de mi alcance (solo respondo saldo, punto de pedido, alerta y movimientos). "
                + "La derivo al área de " + area + " (" + donde + ").", null, null, area);
    }

    private static List<String> sugerencias(String resultado) {
        return switch (resultado) {
            case "PEDIR_ACLARACION", "DERIVAR" -> List.of("¿Cuál es el saldo y el punto de pedido de P003?", "ayuda");
            default -> List.of("Últimos movimientos de P003", "¿Tiene alerta el cemento?");
        };
    }

    private void registrar(UsuarioAutenticado u, String pregunta, R r, String sku, String almacen, OffsetDateTime corte) {
        try {
            consultaRepo.save(ConsultaAsistente.builder().usuario(u == null ? "SISTEMA" : u.username())
                    .pregunta(pregunta.length() > 500 ? pregunta.substring(0, 500) : pregunta).intencion(r.intencion).resultado(r.resultado)
                    .sku(sku).almacenId(almacen).fuente(r.fuente).corte(corte).respuesta(r.texto).build());
        } catch (DataAccessException e) {
            log.warn("No se pudo registrar la consulta del asistente", e);
        }
    }

    // ------------------------------------------------------------------ utilidades
    /** Productos citados por código (P003, p-003) o por palabras de su nombre (singular o plural). */
    List<Map<String, Object>> productosMencionados(String q, List<Map<String, Object>> productos) {
        List<Map<String, Object>> porCodigo = new ArrayList<>();
        String qs = q.replace("-", "");
        for (Map<String, Object> p : productos) {
            String sku = norm((String) p.get("sku")).trim().replace("-", "");
            if (Pattern.compile("(?<![a-z0-9])" + Pattern.quote(sku) + "(?![a-z0-9])").matcher(qs).find()) porCodigo.add(p);
        }
        if (!porCodigo.isEmpty()) return porCodigo;
        Set<String> tokens = new java.util.HashSet<>();
        for (String t : q.split("[^a-z0-9]+")) if (!t.isBlank()) tokens.add(raiz(t));
        List<Map<String, Object>> r = new ArrayList<>();
        for (Map<String, Object> p : productos) {
            for (String w : norm((String) p.get("nombre")).split("[^a-z0-9]+")) {
                if (w.length() < 3 || STOP.contains(w) || w.matches("\\d+")) continue;
                if (tokens.contains(raiz(w))) { r.add(p); break; }
            }
        }
        return r;
    }

    private String almacenMencionado(String q) {
        for (String id : almacenRepo.findAllByOrderByIdAsc().stream().map(Almacen::getId).toList()) {
            if (Pattern.compile("(?<![a-z0-9])" + Pattern.quote(norm(id).trim()) + "(?![a-z0-9])").matcher(q).find()) return id;
        }
        return null;
    }

    private static String raiz(String t) {
        if (t.length() > 4 && t.endsWith("es")) return t.substring(0, t.length() - 2);
        if (t.length() > 3 && t.endsWith("s")) return t.substring(0, t.length() - 1);
        return t;
    }

    static String norm(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        n = n.replaceAll("[¿?¡!.,;:()«»\"']", " ").replaceAll("\\s+", " ").trim();
        return n.isEmpty() ? "" : n + " ";
    }

    /** "punto de pedido" es una consulta válida; no debe confundirse con una consulta de pedidos a Compras. */
    private static String sinPuntoDePedido(String q) {
        return q.replace("punto de pedido", " ").replace("punto de reposicion", " ");
    }

    private static boolean tiene(String q, String... claves) {
        for (String c : claves) {
            if (Pattern.compile("(?<![a-z])" + Pattern.quote(c)).matcher(q).find()) return true;
        }
        return false;
    }

    private static String nv(Object o) { return o == null || o.toString().isBlank() ? "sin registrar" : o.toString(); }

    private static String fmt(Object o) {
        if (o == null) return "N/D";
        if (o instanceof BigDecimal b) return b.stripTrailingZeros().toPlainString();
        return o.toString();
    }
}
