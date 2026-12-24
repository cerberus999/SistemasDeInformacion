package com.construmax.service;

import com.construmax.domain.Almacen;
import com.construmax.domain.Existencia;
import com.construmax.domain.ExistenciaId;
import com.construmax.domain.MovimientoInventario;
import com.construmax.domain.Producto;
import com.construmax.dto.MovimientoHistDTO;
import com.construmax.dto.MovimientoRequestDTO;
import com.construmax.dto.MovimientoResponseDTO;
import com.construmax.exception.ClaveReutilizadaException;
import com.construmax.exception.ConflictoException;
import com.construmax.exception.NegocioException;
import com.construmax.repository.AlmacenRepository;
import com.construmax.repository.ExistenciaRepository;
import com.construmax.repository.MovimientoInventarioRepository;
import com.construmax.repository.ProductoRepository;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entradas, salidas y ajustes manuales (RF-06, RF-07). Cada movimiento queda en el libro
 * movimiento_inventario y actualiza existencia.fisico en la misma transacción.
 *
 * Reglas:
 * - Solo productos y almacenes ACTIVOS.
 * - ENTRADA y SALIDA con cantidad > 0; AJUSTE con cantidad distinta de 0 (el signo es la corrección).
 * - SALIDA no puede superar el disponible (físico − comprometidos): SALDO_INSUFICIENTE, sin escribir nada.
 * - AJUSTE no puede dejar el físico negativo: SALDO_INSUFICIENTE. Además exige autorizadoPor y el rol
 *   ADMINISTRACION (RF-11, RN-05); el rol lo verifica el controlador.
 * - Cada movimiento guarda el usuario que lo registró (RF-08).
 * - La referencia es la clave de idempotencia (MOV:&lt;referencia&gt;): el reenvío idéntico responde DUPLICADO;
 *   con contenido distinto, CLAVE_REUTILIZADA.
 * - La existencia se lee con bloqueo pesimista para que dos salidas simultáneas no dejen saldo negativo.
 */
@Service
public class MovimientoService {

    private final MovimientoInventarioRepository movimientoRepo;
    private final ExistenciaRepository existenciaRepo;
    private final ProductoRepository productoRepo;
    private final AlmacenRepository almacenRepo;

    public MovimientoService(MovimientoInventarioRepository movimientoRepo, ExistenciaRepository existenciaRepo,
                             ProductoRepository productoRepo, AlmacenRepository almacenRepo) {
        this.movimientoRepo = movimientoRepo;
        this.existenciaRepo = existenciaRepo;
        this.productoRepo = productoRepo;
        this.almacenRepo = almacenRepo;
    }

    @Transactional
    public MovimientoResponseDTO registrar(MovimientoRequestDTO req) {
        String tipo = req.getTipo().trim().toUpperCase(Locale.ROOT);
        String sku = req.getSku().trim().toUpperCase(Locale.ROOT);
        String almacenId = req.getAlmacenId().trim();
        BigDecimal cantidad = req.getCantidad();
        validarCantidad(tipo, cantidad);

        Almacen almacen = almacenRepo.findById(almacenId)
                .orElseThrow(() -> new EntityNotFoundException("Almacén no encontrado: " + almacenId));
        if (!"ACTIVO".equals(almacen.getEstado())) {
            throw new NegocioException("ALMACEN_INACTIVO", "El almacén '" + almacenId + "' está inactivo.");
        }
        Producto producto = productoRepo.findById(sku)
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado: " + sku));
        if (!"ACTIVO".equals(producto.getEstado())) {
            throw new NegocioException("PRODUCTO_INACTIVO", "El producto " + sku + " está inactivo y no admite movimientos.");
        }

        String autorizadoPor = req.getAutorizadoPor() == null || req.getAutorizadoPor().isBlank() ? null : req.getAutorizadoPor().trim();
        if ("AJUSTE".equals(tipo) && autorizadoPor == null) {
            throw new IllegalArgumentException("El AJUSTE requiere indicar quién lo autoriza (RF-11, RN-05).");
        }

        String clave = "MOV:" + req.getReferencia().trim();
        var previo = movimientoRepo.findByIdempotencyKey(clave);
        if (previo.isPresent()) {
            MovimientoInventario m = previo.get();
            boolean mismo = m.getProducto().getSku().equals(sku) && m.getAlmacenId().equals(almacenId)
                    && m.getTipo().equals(tipo) && m.getCantidad().compareTo(cantidad) == 0;
            if (!mismo) throw new ClaveReutilizadaException(req.getReferencia().trim());
            Existencia e = existenciaRepo.findBySkuAndAlmacen(sku, almacenId).orElse(cero(producto, almacenId));
            return respuesta(m, "DUPLICADO", e.getFisico(), e, producto,
                    "Movimiento ya registrado con esta referencia; no se aplicó de nuevo.");
        }

        Existencia existencia = existenciaRepo.findBySkuAndAlmacenWithLock(sku, almacenId).orElse(cero(producto, almacenId));
        BigDecimal anterior = existencia.getFisico();
        BigDecimal efecto = switch (tipo) {
            case "SALIDA" -> cantidad.negate();
            default -> cantidad; // ENTRADA (+) y AJUSTE (con signo)
        };
        if ("SALIDA".equals(tipo) && cantidad.compareTo(existencia.getDisponible()) > 0) {
            throw new ConflictoException("SALDO_INSUFICIENTE", String.format(
                    "La salida de %s supera el disponible %s de %s en %s (físico %s, comprometidos %s). No se registró nada.",
                    fmt(cantidad), fmt(existencia.getDisponible()), sku, almacenId,
                    fmt(existencia.getFisico()), fmt(existencia.getComprometidos())));
        }
        if ("AJUSTE".equals(tipo) && anterior.add(efecto).signum() < 0) {
            throw new ConflictoException("SALDO_INSUFICIENTE", String.format(
                    "El ajuste de %s dejaría el físico de %s en %s negativo (físico actual %s). No se registró nada.",
                    fmt(cantidad), sku, almacenId, fmt(anterior)));
        }

        String motivo = req.getMotivo() == null || req.getMotivo().isBlank() ? "MANUAL" : req.getMotivo().trim();
        MovimientoInventario mov = movimientoRepo.save(MovimientoInventario.builder()
                .producto(producto).almacenId(almacenId).tipo(tipo)
                // El libro guarda SALIDA en positivo (la suma la resta); AJUSTE con su signo.
                .cantidad(cantidad).origen(motivo).idempotencyKey(clave)
                .usuario(req.getUsuario().trim()).autorizadoPor(autorizadoPor).fecha(OffsetDateTime.now())
                .build());
        existencia.setFisico(anterior.add(efecto));
        existenciaRepo.save(existencia);
        return respuesta(mov, "REGISTRADO", anterior, existencia, producto, "Movimiento registrado.");
    }

    @Transactional(readOnly = true)
    public List<MovimientoHistDTO> historial(String sku, String almacenId, int limite) {
        String s = sku.trim().toUpperCase(Locale.ROOT);
        if (!productoRepo.existsById(s)) throw new EntityNotFoundException("Producto no encontrado: " + s);
        if (!almacenRepo.existsById(almacenId)) throw new EntityNotFoundException("Almacén no encontrado: " + almacenId);
        int tope = Math.max(1, Math.min(limite, 500));
        return movimientoRepo.historial(s, almacenId, PageRequest.of(0, tope)).stream()
                .map(m -> MovimientoHistDTO.builder().id(m.getId()).fecha(m.getFecha()).tipo(m.getTipo())
                        .efecto("SALIDA".equals(m.getTipo()) ? m.getCantidad().negate() : m.getCantidad())
                        .origen(m.getOrigen()).referencia(m.getIdempotencyKey())
                        .usuario(m.getUsuario()).autorizadoPor(m.getAutorizadoPor()).build())
                .toList();
    }

    /** Regla de cantidad por tipo; se separa para probarla sin base de datos. */
    static void validarCantidad(String tipo, BigDecimal cantidad) {
        if (cantidad == null) throw new IllegalArgumentException("La cantidad es obligatoria.");
        if (cantidad.stripTrailingZeros().scale() > 3) throw new IllegalArgumentException("La cantidad admite hasta 3 decimales.");
        switch (tipo) {
            case "ENTRADA", "SALIDA" -> {
                if (cantidad.signum() <= 0) throw new IllegalArgumentException("En " + tipo + " la cantidad debe ser mayor que 0.");
            }
            case "AJUSTE" -> {
                if (cantidad.signum() == 0) throw new IllegalArgumentException("En AJUSTE la cantidad no puede ser 0.");
            }
            default -> throw new IllegalArgumentException("Tipo de movimiento inválido: " + tipo);
        }
    }

    private static Existencia cero(Producto p, String almacenId) {
        return Existencia.builder().id(new ExistenciaId(p.getSku(), almacenId)).producto(p)
                .fisico(BigDecimal.ZERO).comprometidos(BigDecimal.ZERO).build();
    }

    private static MovimientoResponseDTO respuesta(MovimientoInventario m, String resultado, BigDecimal anterior,
                                                   Existencia e, Producto p, String mensaje) {
        BigDecimal pp = p.getPuntoPedido() != null ? p.getPuntoPedido() : BigDecimal.ZERO;
        return MovimientoResponseDTO.builder().id(m.getId()).resultado(resultado).tipo(m.getTipo())
                .sku(p.getSku()).almacenId(m.getAlmacenId()).cantidad(m.getCantidad())
                .saldoAnterior(anterior).saldoNuevo(e.getFisico()).disponible(e.getDisponible())
                .puntoPedido(pp).alertaReposicion(ExistenciaService.hayAlerta(e.getFisico(), pp))
                .fecha(m.getFecha()).mensaje(mensaje).build();
    }

    private static String fmt(BigDecimal n) {
        return n.stripTrailingZeros().toPlainString();
    }
}
