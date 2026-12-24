package com.construmax.service;

import com.construmax.domain.Existencia;
import com.construmax.domain.ExistenciaId;
import com.construmax.domain.Producto;
import com.construmax.dto.ExistenciaDTO;
import com.construmax.repository.ExistenciaRepository;
import com.construmax.repository.MovimientoInventarioRepository;
import com.construmax.repository.ProductoRepository;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Consulta existencias de inventario y reconstruye el saldo físico desde los movimientos.
 */
@Service
public class ExistenciaService {

    private static final Logger log = LoggerFactory.getLogger(ExistenciaService.class);

    private static final String ALMACEN_DEFAULT = "Central";

    private final ExistenciaRepository existenciaRepo;
    private final MovimientoInventarioRepository movimientoRepo;
    private final ProductoRepository productoRepo;
    private final com.construmax.repository.AlmacenRepository almacenRepo;
    private final com.construmax.repository.ConteoFisicoRepository conteoRepo;

    public ExistenciaService(ExistenciaRepository existenciaRepo,
                              MovimientoInventarioRepository movimientoRepo,
                              ProductoRepository productoRepo,
                              com.construmax.repository.AlmacenRepository almacenRepo,
                              com.construmax.repository.ConteoFisicoRepository conteoRepo) {
        this.conteoRepo = conteoRepo;
        this.existenciaRepo  = existenciaRepo;
        this.movimientoRepo  = movimientoRepo;
        this.productoRepo    = productoRepo;
        this.almacenRepo     = almacenRepo;
    }

    /**
     * Devuelve el saldo de un producto en un almacén (por defecto "Central"). Si no hay registro
     * devuelve saldo cero, porque un producto activo puede no haber recibido stock. La alerta de
     * reposición se activa con saldo registrado (físico) <= punto de pedido (A2 RN-06).
     *
     * @throws EntityNotFoundException si el SKU no existe
     */
    @Transactional(readOnly = true)
    public ExistenciaDTO consultarExistencia(String sku, String almacenId) {

        String almacen = almacenId != null ? almacenId : ALMACEN_DEFAULT;
        log.debug("Consultando existencia: sku={}, almacen={}", sku, almacen);
        if (!almacenRepo.existsById(almacen)) {
            throw new EntityNotFoundException("Almacén no encontrado: " + almacen);
        }

        Producto producto = productoRepo.findBySkuWithRelations(sku)
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado: " + sku));

        Existencia existencia = existenciaRepo
                .findBySkuAndAlmacen(sku, almacen)
                .orElseGet(() -> existenciaCero(producto, almacen));

        return mapToDTO(producto, existencia);
    }

    /**
     * Recalcula el saldo físico sumando con signo los movimientos (APERTURA, ENTRADA y AJUSTE
     * suman; SALIDA resta) y actualiza la tabla existencia. Sin movimientos el saldo queda en
     * cero. No toca comprometidos, que dependen de las órdenes de salida.
     *
     * @throws EntityNotFoundException si el SKU no existe
     */
    @Transactional
    public ExistenciaDTO reconstruirSaldoDesdeMovimientos(String sku, String almacenId) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.CONTEOS_AUTORIZAR);

        String almacen = almacenId != null ? almacenId : ALMACEN_DEFAULT;
        log.info("Reconstruyendo saldo desde movimientos: sku={}, almacen={}", sku, almacen);

        Producto producto = productoRepo.findBySkuWithRelations(sku)
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado: " + sku));

        // Suma con SUM/CASE en JPQL (ver el repositorio)
        BigDecimal saldoCalculado = movimientoRepo
                .sumarSaldoPorSkuYAlmacen(sku, almacen)
                .orElse(BigDecimal.ZERO);

        // Actualiza o crea el registro de existencia
        ExistenciaId existenciaId = new ExistenciaId(sku, almacen);
        Existencia existencia = existenciaRepo
                .findById(existenciaId)
                .orElseGet(() -> Existencia.builder()
                        .id(existenciaId)
                        .producto(producto)
                        .fisico(BigDecimal.ZERO)
                        .comprometidos(BigDecimal.ZERO)
                        .build());

        existencia.setFisico(saldoCalculado);
        existenciaRepo.save(existencia);

        log.info("Saldo reconstruido: sku={}, almacen={}, fisico={}", sku, almacen, saldoCalculado);

        return mapToDTO(producto, existencia);
    }

    /** Arma el DTO; la alerta de reposición se activa con saldo registrado (físico) <= punto de pedido (A2 RN-06). */
    private ExistenciaDTO mapToDTO(Producto producto, Existencia existencia) {
        BigDecimal disponible = existencia.getDisponible();
        BigDecimal puntoPedido = producto.getPuntoPedido();

        return ExistenciaDTO.builder()
                .sku(producto.getSku())
                .nombreProducto(producto.getNombre())
                .almacenId(existencia.getId().getAlmacenId())
                .fisico(existencia.getFisico())
                .comprometidos(existencia.getComprometidos())
                .disponible(disponible)
                .puntoPedido(puntoPedido)
                .alertaReposicion(enAlerta(existencia.getFisico(), puntoPedido))
                .estadoInventario(estadoInventario(existencia.getFisico(), puntoPedido))
                .build();
    }

    /**
     * Una existencia está en alerta cuando el saldo registrado es igual o inferior al punto de
     * reposición configurado. Un punto de 0 significa "sin punto configurado" y no genera alerta.
     */
    public static boolean enAlerta(BigDecimal saldo, BigDecimal puntoPedido) {
        return puntoPedido != null && puntoPedido.signum() > 0 && saldo.compareTo(puntoPedido) <= 0;
    }

    public static String estadoInventario(BigDecimal saldo, BigDecimal puntoPedido) {
        if (saldo.signum() <= 0) return "AGOTADO";
        if (puntoPedido == null || puntoPedido.signum() <= 0) return "SIN_PUNTO_CONFIGURADO";
        return saldo.compareTo(puntoPedido) <= 0 ? "BAJO_STOCK" : "NORMAL";
    }

    /** Lista el inventario de un almacén (todos los productos activos, con saldo 0 si no hay registro). */
    @Transactional(readOnly = true)
    public java.util.List<java.util.Map<String, Object>> listar(String almacenId, String q, boolean soloBajos) {
        String almacen = almacenId != null && !almacenId.isBlank() ? almacenId : ALMACEN_DEFAULT;
        if (!almacenRepo.existsById(almacen)) throw new EntityNotFoundException("Almacén no encontrado: " + almacen);
        String filtro = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase() + "%";
        java.util.Map<String, Existencia> ex = new java.util.HashMap<>();
        for (Existencia e : existenciaRepo.delAlmacen(almacen)) ex.put(e.getId().getSku(), e);
        java.util.Map<String, com.construmax.domain.ConteoFisico> ultimo = new java.util.HashMap<>();
        for (var c : conteoRepo.findByAlmacenIdOrderByIdDesc(almacen)) ultimo.putIfAbsent(c.getSku(), c);
        java.util.List<java.util.Map<String, Object>> salida = new java.util.ArrayList<>();
        for (Producto p : productoRepo.buscar(filtro, "ACTIVO", null)) {
            Existencia e = ex.get(p.getSku());
            BigDecimal saldo = e == null ? BigDecimal.ZERO : e.getFisico();
            BigDecimal comp = e == null ? BigDecimal.ZERO : e.getComprometidos();
            BigDecimal punto = p.getPuntoPedido();
            var c = ultimo.get(p.getSku());
            String estado = estadoInventario(saldo, punto);
            if (soloBajos && !enAlerta(saldo, punto) && !"AGOTADO".equals(estado)) continue;
            salida.add(Mapas.m("sku", p.getSku(), "nombre", p.getNombre(), "categoria", p.getCategoria() == null ? null : p.getCategoria().getNombre(),
                    "unidad", p.getUnidadMedida() == null ? null : p.getUnidadMedida().getNombre(), "puntoPedido", punto,
                    "saldo", saldo, "comprometidos", comp, "disponible", saldo.subtract(comp),
                    "ultimoConteo", c == null ? null : c.getContado(), "estadoConteo", c == null ? null : c.getEstado(),
                    "estadoInventario", estado, "alertaReposicion", enAlerta(saldo, punto), "almacenId", almacen));
        }
        return salida;
    }

    private Existencia existenciaCero(Producto producto, String almacenId) {
        return Existencia.builder()
                .id(new ExistenciaId(producto.getSku(), almacenId))
                .producto(producto)
                .fisico(BigDecimal.ZERO)
                .comprometidos(BigDecimal.ZERO)
                .build();
    }
}
