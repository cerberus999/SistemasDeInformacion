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

@Service
public class ReposicionService {
    private static final String ALMACEN_DEFAULT = "Central";
    private final ProductoRepository productoRepo;
    private final ExistenciaRepository existenciaRepo;
    private final ParametroReposicionRepository parametroRepo;
    private final LineaOrdenRepository lineaOrdenRepo;
    private final com.construmax.repository.AlmacenRepository almacenRepo;

    public ReposicionService(ProductoRepository productoRepo, ExistenciaRepository existenciaRepo,
                             ParametroReposicionRepository parametroRepo, LineaOrdenRepository lineaOrdenRepo,
                             com.construmax.repository.AlmacenRepository almacenRepo) {
        this.productoRepo = productoRepo;
        this.existenciaRepo = existenciaRepo;
        this.parametroRepo = parametroRepo;
        this.lineaOrdenRepo = lineaOrdenRepo;
        this.almacenRepo = almacenRepo;
    }

    @Transactional(readOnly = true)
    public ReposicionResponseDTO calcular(ReposicionRequestDTO req) {
        String sku = req.getSku().trim();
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

        Existencia ex = existenciaRepo.findBySkuAndAlmacen(sku, almacen)
                .orElse(Existencia.builder().id(new ExistenciaId(sku, almacen)).producto(producto)
                        .fisico(BigDecimal.ZERO).comprometidos(BigDecimal.ZERO).build());
        ParametroReposicion param = parametroRepo.findTopByProductoSkuOrderByVigenteDeDesc(sku).orElse(null);

        BigDecimal fisico = nvl(req.getFisicoOverride(), ex.getFisico());
        BigDecimal comprometidos = nvl(req.getComprometidosOverride(), ex.getComprometidos());
        BigDecimal entradas = req.getEntradasElegiblesOverride() != null
                ? req.getEntradasElegiblesOverride()
                : nvl(lineaOrdenRepo.sumEntradasElegibles(sku), BigDecimal.ZERO);
        BigDecimal d = nvl(req.getDemandaDiaria(), param != null ? param.getDemandaDiaria() : null);
        Integer L = nvl(req.getLeadTimeDias(), param != null ? param.getLeadTimeDias() : null);
        BigDecimal ss = nvl(req.getStockSeguridad(), param != null ? param.getStockSeguridad() : null);
        Integer R = nvl(req.getRevisionDias(), param != null ? param.getRevisionDias() : null);
        BigDecimal minimo = nvl(req.getMinimo(), param != null ? param.getMinimo() : null);
        BigDecimal multiplo = nvl(req.getMultiplo(), param != null ? param.getMultiplo() : null);
        BigDecimal puntoPedido = nvl(producto.getPuntoPedido(), BigDecimal.ZERO);
        BigDecimal umbralCritico = nvl(req.getUmbralCritico(), puntoPedido);
        String unidad = producto.getUnidadMedida() != null ? producto.getUnidadMedida().getNombre() : "unidades";
        String fuente = "BD PostgreSQL (existencia/movimientos/parametro_reposicion/orden_compra) + cálculo motor A5; overrides=" + hasOverrides(req);

        return calcularDesdeValores(snapshotId, corte, sku, producto.getNombre(), almacen, unidad, fuente,
                fisico, comprometidos, entradas, d, L, ss, R, minimo, multiplo, puntoPedido, umbralCritico);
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
                .minimo(minimo).multiplo(multiplo).puntoPedido(nvl(puntoPedido, BigDecimal.ZERO)).umbralCritico(nvl(umbralCritico, nvl(puntoPedido, BigDecimal.ZERO)))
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
        boolean alertaStock = ExistenciaService.hayAlerta(fisico, nvl(puntoPedido, BigDecimal.ZERO));
        boolean alertaCritica = disponible.compareTo(nvl(umbralCritico, nvl(puntoPedido, BigDecimal.ZERO))) <= 0;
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
        else if (alertaStock) motivo += " Alerta de stock (RN-06): físico <= punto de pedido.";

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
