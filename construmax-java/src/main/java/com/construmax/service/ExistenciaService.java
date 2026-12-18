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

    public ExistenciaService(ExistenciaRepository existenciaRepo,
                              MovimientoInventarioRepository movimientoRepo,
                              ProductoRepository productoRepo,
                              com.construmax.repository.AlmacenRepository almacenRepo) {
        this.existenciaRepo  = existenciaRepo;
        this.movimientoRepo  = movimientoRepo;
        this.productoRepo    = productoRepo;
        this.almacenRepo     = almacenRepo;
    }

    /**
     * Devuelve el saldo de un producto en un almacén (por defecto "Central"). Si no hay registro
     * devuelve saldo cero, porque un producto activo puede no haber recibido stock. La alerta de
     * reposición se activa con disponible <= punto de pedido (RN-05).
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

    /** Arma el DTO; la alerta de reposición se activa con disponible <= punto de pedido (RN-05). */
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
                .alertaReposicion(disponible.compareTo(puntoPedido) <= 0)
                .build();
    }

    /** Crea una existencia en memoria con saldo cero para productos sin registro. */
    private Existencia existenciaCero(Producto producto, String almacenId) {
        return Existencia.builder()
                .id(new ExistenciaId(producto.getSku(), almacenId))
                .producto(producto)
                .fisico(BigDecimal.ZERO)
                .comprometidos(BigDecimal.ZERO)
                .build();
    }
}
