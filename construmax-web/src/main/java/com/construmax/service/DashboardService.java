package com.construmax.service;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.construmax.domain.Existencia;
import com.construmax.repository.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Indicadores del panel principal; todo se calcula en el momento desde la base de datos. */
@Service
public class DashboardService {

    private final ProductoRepository productoRepo;
    private final MovimientoInventarioRepository movimientoRepo;
    private final ExistenciaRepository existenciaRepo;
    private final AlertaRepository alertaRepo;
    private final ConteoFisicoRepository conteoRepo;
    private final SolicitudReposicionRepository solicitudRepo;
    private final OrdenCompraRepository ordenRepo;
    private final ProveedorService proveedores;

    public DashboardService(ProductoRepository productoRepo, MovimientoInventarioRepository movimientoRepo, ExistenciaRepository existenciaRepo,
                            AlertaRepository alertaRepo, ConteoFisicoRepository conteoRepo, SolicitudReposicionRepository solicitudRepo,
                            OrdenCompraRepository ordenRepo, ProveedorService proveedores) {
        this.productoRepo = productoRepo;
        this.movimientoRepo = movimientoRepo;
        this.existenciaRepo = existenciaRepo;
        this.alertaRepo = alertaRepo;
        this.conteoRepo = conteoRepo;
        this.solicitudRepo = solicitudRepo;
        this.ordenRepo = ordenRepo;
        this.proveedores = proveedores;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> resumen() {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("corte", OffsetDateTime.now().toString());
        d.put("productos", Mapas.m("total", productoRepo.count(), "activos", productoRepo.countByEstado("ACTIVO"),
                "sinPuntoConfigurado", productoRepo.countByEstadoAndPuntoPedidoLessThanEqual("ACTIVO", BigDecimal.ZERO)));
        // Conteos del panel: visibles para todos los roles; el detalle de proveedores sigue protegido.
        List<Map<String, Object>> provs = proveedores.resumenParaPanel();
        d.put("proveedores", Mapas.m("total", provs.size(), "activos", provs.stream().filter(p -> "ACTIVO".equals(p.get("estado"))).count(),
                "incompletos", provs.stream().filter(p -> Boolean.FALSE.equals(p.get("datosCompletos"))).count()));
        OffsetDateTime hoy = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toOffsetDateTime();
        d.put("movimientos", Mapas.m("total", movimientoRepo.count(), "hoy", movimientoRepo.contarDesde(hoy),
                "entradas", movimientoRepo.countByTipo("ENTRADA"), "salidas", movimientoRepo.countByTipo("SALIDA"), "ajustes", movimientoRepo.countByTipo("AJUSTE")));
        List<Existencia> ex = existenciaRepo.deProductosActivos();
        java.util.function.Predicate<Existencia> bajo = e -> e.getProducto().getPuntoPedido().signum() > 0
                && e.getFisico().compareTo(e.getProducto().getPuntoPedido()) <= 0;
        d.put("existencias", Mapas.m("unidadesTotales", ex.stream().map(Existencia::getFisico).reduce(BigDecimal.ZERO, BigDecimal::add),
                "conStock", ex.stream().filter(e -> e.getFisico().signum() > 0).count(), "bajoStock", ex.stream().filter(bajo).count(),
                "agotados", ex.stream().filter(e -> e.getFisico().signum() <= 0).count()));
        d.put("alertas", Mapas.m("pendientes", alertaRepo.countByEstadoIn(List.of("PENDIENTE", "REABIERTA")),
                "enSeguimiento", alertaRepo.countByEstadoIn(List.of("ASIGNADA", "EN_ATENCION")), "atendidas", alertaRepo.countByEstado("ATENDIDA"),
                "activas", alertaRepo.countByEstadoNot("CERRADA"), "cerradas", alertaRepo.countByEstado("CERRADA")));
        d.put("conteosPendientes", conteoRepo.countByEstado("PENDIENTE"));
        d.put("reposiciones", Mapas.m("enRevision", solicitudRepo.countByEstado("EN_REVISION"), "listas", solicitudRepo.countByEstado("LISTA")));
        d.put("ordenesAprobadas", ordenRepo.countByEstado("APROBADA"));
        d.put("ultimosMovimientos", movimientoRepo.historial(null, null, null, PageRequest.of(0, 6)).stream()
                .map(m -> Mapas.m("fecha", m.getFecha(), "sku", m.getProducto().getSku(), "producto", m.getProducto().getNombre(),
                        "almacenId", m.getAlmacenId(), "tipo", m.getTipo(), "cantidad", m.getCantidad(), "usuario", m.getUsuario())).toList());
        d.put("productosBajos", ex.stream().filter(bajo)
                .sorted(Comparator.comparing((Existencia e) -> e.getFisico().divide(e.getProducto().getPuntoPedido(), 6, RoundingMode.HALF_UP))
                        .thenComparing(e -> e.getId().getSku()))
                .limit(6)
                .map(e -> Mapas.m("sku", e.getId().getSku(), "nombre", e.getProducto().getNombre(), "almacenId", e.getId().getAlmacenId(),
                        "saldo", e.getFisico(), "puntoPedido", e.getProducto().getPuntoPedido())).toList());
        return d;
    }
}
