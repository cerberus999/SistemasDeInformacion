package com.construmax.service;

import com.construmax.domain.Existencia;
import com.construmax.domain.ExistenciaId;
import com.construmax.domain.ParametroReposicion;
import com.construmax.domain.Producto;
import com.construmax.dto.ReposicionRequestDTO;
import com.construmax.dto.ReposicionResponseDTO;
import com.construmax.repository.ExistenciaRepository;
import com.construmax.repository.LineaOrdenRepository;
import com.construmax.repository.ParametroReposicionRepository;
import com.construmax.repository.ProductoRepository;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Motor de reposición (A2 RF-14/RF-15; A4 §5.1-§5.3). Lee existencia, parámetros vigentes al corte del
 * producto y almacén, y las entradas elegibles (órdenes APROBADAS con destino al almacén y entrega
 * prevista dentro de corte + L). Si falta un dato crítico no inventa valores: DATOS_INSUFICIENTES.
 */
@Service
public class ReposicionService {
    private static final String ALMACEN_DEFAULT = "Central";
    private final ProductoRepository productoRepo;
    private final ExistenciaRepository existenciaRepo;
    private final ParametroReposicionRepository parametroRepo;
    private final LineaOrdenRepository lineaOrdenRepo;
    private final com.construmax.repository.AlmacenRepository almacenRepo;
    /** Opcional en pruebas unitarias: si falta, no se guarda la fotografía. */
    private com.construmax.repository.SugerenciaReposicionRepository sugerenciaRepo;
    private com.construmax.repository.AlertaRepository alertaRepo;

    public ReposicionService(ProductoRepository productoRepo, ExistenciaRepository existenciaRepo,
                             ParametroReposicionRepository parametroRepo, LineaOrdenRepository lineaOrdenRepo,
                             com.construmax.repository.AlmacenRepository almacenRepo) {
        this.productoRepo = productoRepo;
        this.existenciaRepo = existenciaRepo;
        this.parametroRepo = parametroRepo;
        this.lineaOrdenRepo = lineaOrdenRepo;
        this.almacenRepo = almacenRepo;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setSugerenciaRepo(com.construmax.repository.SugerenciaReposicionRepository r) { this.sugerenciaRepo = r; }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setAlertaRepo(com.construmax.repository.AlertaRepository alertaRepo) { this.alertaRepo = alertaRepo; }

    /** Calcula sin registrar (vistas previas, listados de candidatos). */
    @Transactional(readOnly = true)
    public ReposicionResponseDTO calcular(ReposicionRequestDTO req) {
        return calcularInterno(req);
    }

    /**
     * Calcula y guarda la fotografía de la decisión en sugerencia_reposicion (A4 §3.6), enlazada a la alerta
     * abierta del producto y almacén si la hay.
     */
    @Transactional
    public ReposicionResponseDTO calcularYRegistrar(ReposicionRequestDTO req, String usuario) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.REPOSICIONES_VER);
        ReposicionResponseDTO r = calcularInterno(req);
        if (sugerenciaRepo == null) return r;
        Long idAlerta = null;
        if (alertaRepo != null) {
            var a = alertaRepo.activas(r.getSku(), r.getAlmacenId());
            idAlerta = a.isEmpty() ? null : a.get(0).getId();
        }
        List<String> falt = new ArrayList<>(r.getFaltantes());
        falt.addAll(r.getInvalidos());
        com.construmax.domain.SugerenciaReposicion sg = sugerenciaRepo.save(com.construmax.domain.SugerenciaReposicion.builder()
                .sku(r.getSku()).almacenId(r.getAlmacenId()).idAlerta(idAlerta)
                .posicionP(r.getPosicionProyectadaP()).puntoS(r.getPuntoReposicionS()).objetivoS(r.getObjetivoCoberturaSmax())
                .brecha(r.getBrecha()).cantidadSugerida(r.getCantidadSugeridaQ()).unidad(r.getUnidad()).decision(r.getDecision())
                .faltante(falt.isEmpty() ? null : String.join(", ", falt)).corte(r.getCorte()).snapshotId(r.getSnapshotId())
                .conOverrides(hasOverrides(req)).usuario(usuario).build());
        r.setIdSugerencia(sg.getId());
        return r;
    }

    private ReposicionResponseDTO calcularInterno(ReposicionRequestDTO req) {
        String sku = req.getSku().trim().toUpperCase();
        String almacen = (req.getAlmacenId() == null || req.getAlmacenId().isBlank()) ? ALMACEN_DEFAULT : req.getAlmacenId().trim();
        if (!almacenRepo.existsById(almacen)) throw new EntityNotFoundException("Almacén no encontrado: " + almacen);
        Producto producto = productoRepo.findBySkuWithRelations(sku)
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado: " + sku));

        OffsetDateTime corte;
        if (req.getCorte() != null && !req.getCorte().isBlank()) {
            try {
                corte = OffsetDateTime.parse(req.getCorte().trim());
            } catch (Exception e) {
                throw new IllegalArgumentException("Corte inválido (ISO-8601 esperado): " + req.getCorte());
            }
        } else {
            corte = OffsetDateTime.now(ZoneOffset.UTC);
        }
        // Determinista: misma entrada y mismo corte => misma instantánea.
        String snapshotId = "snap-" + sku + "-" + almacen + "-" + corte.toEpochSecond();

        Existencia ex = existenciaRepo.findBySkuAndAlmacen(sku, almacen).orElse(null);
        ParametroReposicion param = parametroRepo.vigente(sku, almacen, corte.toLocalDate()).orElse(null);

        BigDecimal fisico = nvl(req.getFisicoOverride(), ex != null ? ex.getFisico() : null);
        BigDecimal comprometidos = nvl(req.getComprometidosOverride(), ex != null ? ex.getComprometidos() : null);
        BigDecimal d = nvl(req.getDemandaDiaria(), param != null ? param.getDemandaDiaria() : null);
        Integer L = nvl(req.getLeadTimeDias(), param != null ? param.getLeadTimeDias() : null);
        BigDecimal ss = nvl(req.getStockSeguridad(), param != null ? param.getStockSeguridad() : null);
        Integer R = nvl(req.getRevisionDias(), param != null ? param.getRevisionDias() : null);
        BigDecimal minimo = nvl(req.getMinimo(), param != null ? param.getMinimo() : null);
        BigDecimal multiplo = nvl(req.getMultiplo(), param != null ? param.getMultiplo() : null);
        BigDecimal puntoPedido = nvl(producto.getPuntoPedido(), BigDecimal.ZERO);
        BigDecimal umbralCritico = nvl(req.getUmbralCritico(), ex != null ? ex.getUmbralCritico() : null);

        // Entradas elegibles: solo con plazo L conocido se puede fijar el horizonte corte + L (A4 §5.2).
        BigDecimal entradas = req.getEntradasElegiblesOverride();
        BigDecimal sinFecha = null;
        if (entradas == null && L != null && L > 0) {
            entradas = nvl(lineaOrdenRepo.sumEntradasElegibles(sku, almacen, corte.toLocalDate().plusDays(L)), BigDecimal.ZERO);
            sinFecha = lineaOrdenRepo.sumPendienteSinFecha(sku, almacen);
        }
        String unidad = producto.getUnidadMedida() != null ? producto.getUnidadMedida().getNombre() : "unidades";
        String fuente = "BD PostgreSQL (existencia/movimientos/parametro_reposicion/orden_compra) + cálculo motor A5; overrides=" + hasOverrides(req);

        ReposicionResponseDTO r = calcularDesdeValores(snapshotId, corte, sku, producto.getNombre(), almacen, unidad, fuente,
                fisico, comprometidos, entradas, d, L, ss, R, minimo, multiplo, puntoPedido, umbralCritico);
        if (ex == null && req.getFisicoOverride() == null && !r.getFaltantes().contains("existencia")) {
            // A4 §5.3: sin registro de existencia no hay saldo comprobable.
            r.getFaltantes().add(0, "existencia");
        }
        if (sinFecha != null && sinFecha.signum() > 0) {
            r.setEntradasSinFechaPrevista(sinFecha);
            r.setMotivo(r.getMotivo() + " No se cuentan " + fmt(sinFecha) + " " + unidad
                    + " de órdenes aprobadas sin fecha de entrega prevista (no consta que lleguen antes de corte + L).");
        }
        return r;
    }

    public static ReposicionResponseDTO calcularDesdeValores(String snapshotId, OffsetDateTime corte, String sku, String nombre,
            String almacen, String unidad, String fuente,
            BigDecimal fisico, BigDecimal comprometidos, BigDecimal entradas,
            BigDecimal d, Integer L, BigDecimal ss, Integer R,
            BigDecimal minimo, BigDecimal multiplo, BigDecimal puntoPedido, BigDecimal umbralCritico) {
        List<String> faltantes = new ArrayList<>();
        List<String> invalidos = new ArrayList<>();
        reqField(faltantes, "fisico", fisico); reqField(faltantes, "comprometidos", comprometidos);
        reqField(faltantes, "entradasElegibles", entradas); reqField(faltantes, "demandaDiaria(d)", d);
        reqField(faltantes, "leadTimeDias(L)", L); reqField(faltantes, "stockSeguridad(SS)", ss);
        reqField(faltantes, "revisionDias(R)", R); reqField(faltantes, "minimo", minimo);
        reqField(faltantes, "multiplo", multiplo);
        pos(invalidos, "fisico", fisico, true); pos(invalidos, "comprometidos", comprometidos, true);
        pos(invalidos, "entradasElegibles", entradas, true); pos(invalidos, "demandaDiaria(d)", d, true);
        posInt(invalidos, "leadTimeDias(L)", L, false); pos(invalidos, "stockSeguridad(SS)", ss, true);
        posInt(invalidos, "revisionDias(R)", R, false); pos(invalidos, "minimo", minimo, true);
        if (multiplo != null && multiplo.compareTo(BigDecimal.ZERO) <= 0) invalidos.add("multiplo debe ser > 0");

        ReposicionResponseDTO.ReposicionResponseDTOBuilder b = ReposicionResponseDTO.builder()
                .sku(sku).nombreProducto(nombre).almacenId(almacen).unidad(unidad)
                .corte(corte).snapshotId(snapshotId).fuenteDatos(fuente)
                .fisico(fisico).comprometidos(comprometidos).entradasElegibles(entradas)
                .demandaDiaria(d).leadTimeDias(L).stockSeguridad(ss).revisionDias(R)
                .minimo(minimo).multiplo(multiplo).puntoPedido(nvl(puntoPedido, BigDecimal.ZERO)).umbralCritico(umbralCritico)
                .horizonteDias(L).faltantes(faltantes).invalidos(invalidos)
                .politica("P=disponible+entradasElegibles; s=d*L+SS; S=d*(L+R)+SS; Q=ceil(max(max(0,S-P),minimo)/multiplo)*multiplo si P<=s")
                .formula("disponible=fisico-comprometidos; brecha=max(0,S-P)");

        if (!faltantes.isEmpty()) {
            return b.disponible(safeSub(fisico, comprometidos))
                    .alertaStock(fisico != null && puntoPedido != null && fisico.compareTo(puntoPedido) <= 0)
                    .alertaCritica(safeSub(fisico, comprometidos) != null && umbralCritico != null && safeSub(fisico, comprometidos).compareTo(umbralCritico) <= 0)
                    .decision("DATOS_INSUFICIENTES").cantidadSugeridaQ(null).debeReponer(false)
                    .motivo("Faltan datos críticos para calcular la reposición: " + String.join(", ", faltantes) + ". No se inventan valores.").build();
        }
        if (!invalidos.isEmpty()) {
            return b.disponible(safeSub(fisico, comprometidos))
                    .decision("DATO_INVALIDO").cantidadSugeridaQ(null).debeReponer(false)
                    .motivo("Datos inválidos: " + String.join(", ", invalidos) + ". Corrija la entrada.").build();
        }

        BigDecimal disponible = fisico.subtract(comprometidos);
        BigDecimal P = disponible.add(entradas);
        BigDecimal s = d.multiply(BigDecimal.valueOf(L)).add(ss);
        BigDecimal Smax = d.multiply(BigDecimal.valueOf(L + R)).add(ss);
        BigDecimal brecha = Smax.subtract(P).max(BigDecimal.ZERO);
        boolean alertaStock = fisico.compareTo(nvl(puntoPedido, BigDecimal.ZERO)) <= 0;
        boolean alertaCritica = umbralCritico != null && disponible.compareTo(umbralCritico) <= 0;
        boolean debeReponer = P.compareTo(s) <= 0;

        BigDecimal q = null;
        String decision;
        String motivo;
        if (!debeReponer) {
            decision = "SIN_SUGERENCIA";
            motivo = String.format("P (%s) > s (%s): la posición proyectada cubre el punto de reposición. No se sugiere compra.", fmt(P), fmt(s));
        } else if (brecha.compareTo(BigDecimal.ZERO) <= 0) {
            decision = "SIN_SUGERENCIA";
            motivo = String.format("P (%s) <= s (%s) pero brecha=0 (S-P <= 0). No hay cantidad pendiente por sugerir.", fmt(P), fmt(s));
        } else {
            BigDecimal base = brecha.max(minimo);
            q = ceilDiv(base, multiplo).multiply(multiplo);
            decision = "SUGERIR";
            motivo = String.format("P (%s) <= s (%s): disparó reposición. Brecha S-P=%s; base=max(brecha,minimo)=%s; Q redondeada a múltiplo %s = %s %s.",
                    fmt(P), fmt(s), fmt(brecha), fmt(base), fmt(multiplo), fmt(q), unidad);
        }
        if (alertaCritica) motivo += " Alerta CRÍTICA: disponible <= umbral crítico.";
        else if (alertaStock) motivo += " Alerta de stock (A2 RN-06): físico <= punto de pedido.";
        if (umbralCritico == null) motivo += " Umbral crítico no configurado: no se evalúa la alerta crítica.";

        return b.disponible(disponible).posicionProyectadaP(P).puntoReposicionS(s).objetivoCoberturaSmax(Smax)
                .brecha(brecha).alertaStock(alertaStock).alertaCritica(alertaCritica).debeReponer(debeReponer)
                .decision(decision).cantidadSugeridaQ(q).motivo(motivo).build();
    }

    private static BigDecimal ceilDiv(BigDecimal a, BigDecimal b) {
        BigDecimal[] dr = a.divideAndRemainder(b);
        return dr[1].compareTo(BigDecimal.ZERO) == 0 ? dr[0] : dr[0].add(BigDecimal.ONE).setScale(0, RoundingMode.DOWN);
    }
    private static void reqField(List<String> out, String name, Object v) { if (v == null) out.add(name); }
    private static void pos(List<String> out, String name, BigDecimal v, boolean allowZero) {
        if (v == null) return;
        if (allowZero ? v.compareTo(BigDecimal.ZERO) < 0 : v.compareTo(BigDecimal.ZERO) <= 0) out.add(name + " fuera de rango");
    }
    private static void posInt(List<String> out, String name, Integer v, boolean allowZero) {
        if (v == null) return;
        if (allowZero ? v < 0 : v <= 0) out.add(name + " fuera de rango");
    }
    private static <T> T nvl(T a, T b) { return a != null ? a : b; }
    private static BigDecimal safeSub(BigDecimal a, BigDecimal b) { return (a == null || b == null) ? null : a.subtract(b); }
    private static boolean hasOverrides(ReposicionRequestDTO r) {
        return r.getFisicoOverride()!=null||r.getComprometidosOverride()!=null||r.getEntradasElegiblesOverride()!=null
                ||r.getDemandaDiaria()!=null||r.getLeadTimeDias()!=null||r.getStockSeguridad()!=null
                ||r.getRevisionDias()!=null||r.getMinimo()!=null||r.getMultiplo()!=null;
    }
    private static String fmt(BigDecimal n) { return n == null ? "N/D" : n.stripTrailingZeros().toPlainString(); }
}
