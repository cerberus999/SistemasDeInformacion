package com.construmax.service;

import com.construmax.domain.Almacen;
import com.construmax.domain.Producto;
import com.construmax.repository.AlmacenRepository;
import com.construmax.repository.ProductoRepository;
import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Identifica el producto y el almacén nombrados en una pregunta en texto libre, usando solo el
 * catálogo de la base. No interpreta intención ni calcula nada: el motor sigue decidiendo.
 * Si la pregunta no nombra producto ni almacén, se conservan el SKU y el almacén recibidos.
 */
@Service
public class ResolutorPregunta {
    private static final Pattern SKU = Pattern.compile("(?i)\\bP\\d{3}\\b");
    private final ProductoRepository productoRepo;
    private final AlmacenRepository almacenRepo;

    public ResolutorPregunta(ProductoRepository productoRepo, AlmacenRepository almacenRepo) {
        this.productoRepo = productoRepo;
        this.almacenRepo = almacenRepo;
    }

    /** Resultado: o bien sku/almacén resueltos (con nota opcional), o bien un pedido de aclaración. */
    public record Resolucion(String sku, String almacenId, String nota, String aclaracion, boolean catalogo) {
        public Resolucion(String sku, String almacenId, String nota, String aclaracion) { this(sku, almacenId, nota, aclaracion, false); }
        public boolean requiereAclaracion() { return aclaracion != null; }
    }

    @Transactional(readOnly = true)
    public Resolucion resolver(String pregunta, String skuRecibido, String almacenRecibido) {
        if (pregunta == null || pregunta.isBlank()) return new Resolucion(skuRecibido, almacenRecibido, null, null);
        Set<String> tokens = tokens(pregunta);

        Set<String> skus = new LinkedHashSet<>();
        Matcher m = SKU.matcher(pregunta);
        while (m.find()) skus.add(m.group().toUpperCase(Locale.ROOT));
        List<Producto> activos = productoRepo.findActivosConUnidad();
        for (Producto p : activos) {
            for (String palabra : tokens(p.getNombre())) {
                if (palabra.length() >= 4 && tokens.contains(palabra)) { skus.add(p.getSku()); break; }
            }
        }
        if (skus.size() > 1) {
            return new Resolucion(null, null, null,
                    "La pregunta menciona más de un producto (" + String.join(", ", skus) + "). Indique uno solo.");
        }

        Set<String> almacenes = new LinkedHashSet<>();
        for (Almacen a : almacenRepo.findAllByOrderByIdAsc()) {
            if (tokens.contains(norm(a.getId()))) almacenes.add(a.getId());
        }
        if (almacenes.size() > 1) {
            return new Resolucion(null, null, null,
                    "La pregunta menciona más de un almacén (" + String.join(", ", almacenes) + "). Indique uno solo.");
        }

        if (skus.isEmpty() && esPreguntaGeneral(pregunta)) {
            String alm = almacenes.isEmpty() ? almacenRecibido : almacenes.iterator().next();
            String nota = "Pregunta general: se evaluaron todos los productos activos del almacén " + alm + ".";
            return new Resolucion(skuRecibido, alm, nota, null, true);
        }
        String sku = skus.isEmpty() ? skuRecibido : skus.iterator().next();
        String almacen = almacenes.isEmpty() ? almacenRecibido : almacenes.iterator().next();
        StringBuilder nota = new StringBuilder();
        if (!sku.equalsIgnoreCase(skuRecibido)) nota.append("Producto tomado de la pregunta: ").append(sku).append(". ");
        if (!almacen.equalsIgnoreCase(almacenRecibido)) nota.append("Almacén tomado de la pregunta: ").append(almacen).append(". ");
        return new Resolucion(sku, almacen, nota.length() == 0 ? null : nota.toString().trim(), null);
    }

    /** Productos activos del catálogo, para responder preguntas generales ("¿qué debemos reponer?"). */
    @Transactional(readOnly = true)
    public List<Producto> productosActivos() { return productoRepo.findActivosConUnidad(); }

    private static final Pattern INTERROGATIVO = Pattern.compile("\\b(que|cuales|cual)\\b");
    private static final Pattern ACCION = Pattern.compile("\\b(repon\\w*|compr\\w*|pedir|pidamos|falta\\w*)");
    private static final Pattern ESTE = Pattern.compile("\\b(este|esta|ese|esa)\\s+(producto|articulo|item|sku)");

    /** "¿Qué debemos reponer?": interrogativo + acción de compra, sin producto y sin "este producto". */
    static boolean esPreguntaGeneral(String pregunta) {
        String n = norm(pregunta).replaceAll("\\bpor\\s+que\\b", " ");
        return INTERROGATIVO.matcher(n).find() && ACCION.matcher(n).find() && !ESTE.matcher(n).find();
    }

    static String norm(String s) {
        String n = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).trim();
    }

    /** Palabras en minúsculas, sin tildes y con el plural simple ("varillas" -> "varilla"). */
    static Set<String> tokens(String s) {
        Set<String> out = new LinkedHashSet<>();
        for (String w : norm(s).split("[^a-z0-9]+")) {
            if (w.isEmpty()) continue;
            out.add(w.length() > 3 && w.endsWith("s") ? w.substring(0, w.length() - 1) : w);
        }
        return out;
    }
}
