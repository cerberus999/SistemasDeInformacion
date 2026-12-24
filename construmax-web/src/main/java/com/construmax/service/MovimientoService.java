package com.construmax.service;

import com.construmax.dto.SalidaRequestDTO;
import com.construmax.exception.ClaveReutilizadaException;
import com.construmax.exception.NegocioException;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.construmax.domain.*;
import com.construmax.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Salidas de inventario con validación de existencias, idempotencia e historial de movimientos. */
@Service
public class MovimientoService {

    private static final Logger log = LoggerFactory.getLogger(MovimientoService.class);

    private final AlmacenRepository almacenRepo;
    private final ProductoRepository productoRepo;
    private final ExistenciaRepository existenciaRepo;
    private final MovimientoInventarioRepository movimientoRepo;
    private final AlertaService alertas;
    private final BitacoraService bitacora;

    public MovimientoService(AlmacenRepository almacenRepo, ProductoRepository productoRepo, ExistenciaRepository existenciaRepo,
                             MovimientoInventarioRepository movimientoRepo, AlertaService alertas, BitacoraService bitacora) {
        this.almacenRepo = almacenRepo;
        this.productoRepo = productoRepo;
        this.existenciaRepo = existenciaRepo;
        this.movimientoRepo = movimientoRepo;
        this.alertas = alertas;
        this.bitacora = bitacora;
    }

    /**
     * Registra una salida. La referencia es la clave de idempotencia: reenviar la misma salida
     * devuelve DUPLICADA sin descontar de nuevo; reutilizarla con otro contenido es un conflicto.
     * La salida no puede superar el disponible (físico - comprometidos).
     */
    @Transactional
    public Map<String, Object> registrarSalida(SalidaRequestDTO req, String usuario) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.MOVIMIENTOS_REGISTRAR);
        String sku = req.sku() == null ? "" : req.sku().trim().toUpperCase();
        String almacen = req.almacenId() == null || req.almacenId().isBlank() ? "Central" : req.almacenId().trim();
        String ref = req.referencia() == null ? "" : req.referencia().trim();
        if (sku.isEmpty()) throw new NegocioException("VALIDACION", "El código del producto es obligatorio.");
        if (!ref.matches("[A-Za-z0-9._-]{1,40}")) {
            throw new NegocioException("VALIDACION", "La referencia es obligatoria (hasta 40 caracteres: letras, números, punto, guion o guion bajo).");
        }
        BigDecimal cantidad = req.cantidad();
        if (cantidad == null || cantidad.signum() <= 0) throw new NegocioException("VALIDACION", "La cantidad debe ser mayor que cero.");
        if (cantidad.scale() > 3 || cantidad.precision() - cantidad.scale() > 9) {
            throw new NegocioException("VALIDACION", "La cantidad admite hasta 9 enteros y 3 decimales.");
        }
        if (req.observacion() != null && req.observacion().length() > 300) {
            throw new NegocioException("VALIDACION", "La observación no puede superar 300 caracteres.");
        }

        Almacen alm = almacenRepo.findById(almacen).orElseThrow(() -> new EntityNotFoundException("Almacén no encontrado: " + almacen));
        if (!"ACTIVO".equals(alm.getEstado())) {
            throw new NegocioException("ALMACEN_INACTIVO", "El almacén '" + almacen + "' está inactivo.");
        }
        Producto prod = productoRepo.findById(sku).orElseThrow(() -> new EntityNotFoundException("Producto no encontrado: " + sku));
        if (!"ACTIVO".equals(prod.getEstado())) {
            throw new NegocioException("PRODUCTO_INACTIVO", "El producto " + sku + " está inactivo y no admite movimientos.");
        }

        // Bloquea la fila de existencia (SELECT ... FOR UPDATE) para serializar salidas concurrentes del mismo producto.
        Existencia ex = existenciaRepo.bloquear(sku, almacen).orElse(null);
        BigDecimal fisico = ex == null ? BigDecimal.ZERO : ex.getFisico();
        BigDecimal comprometidos = ex == null ? BigDecimal.ZERO : ex.getComprometidos();

        String key = "SAL:" + ref;
        var previo = movimientoRepo.findByIdempotencyKey(key);
        if (previo.isPresent()) {
            MovimientoInventario m = previo.get();
            boolean igual = "SALIDA".equals(m.getTipo()) && sku.equals(m.getProducto().getSku()) && almacen.equals(m.getAlmacenId())
                    && cantidad.compareTo(m.getCantidad()) == 0;
            if (!igual) throw new ClaveReutilizadaException(ref);
            log.info("Salida duplicada: ref={}", ref);
            return Mapas.m("resultado", "DUPLICADA", "mensaje", "El movimiento ya estaba registrado (referencia " + ref + "); no se procesó de nuevo.",
                    "idMovimiento", m.getId(), "referencia", ref, "saldo", fisico);
        }

        BigDecimal disponible = fisico.subtract(comprometidos);
        if (cantidad.compareTo(disponible) > 0) {
            bitacora.registrarAislado(usuario, "SALIDA_RECHAZADA", "movimiento", ref,
                    sku + "@" + almacen + ": solicitado " + plano(cantidad) + ", disponible " + plano(disponible));
            throw new NegocioException("STOCK_INSUFICIENTE", String.format(
                    "Stock insuficiente: se solicitan %s y solo hay %s disponibles de %s en %s (saldo %s, comprometidos %s).",
                    plano(cantidad), plano(disponible), sku, almacen, plano(fisico), plano(comprometidos)));
        }

        MovimientoInventario mov = movimientoRepo.save(MovimientoInventario.builder().producto(prod).almacenId(almacen).tipo("SALIDA")
                .cantidad(cantidad).origen("SALIDA:" + ref).idempotencyKey(key).usuario(usuario).observacion(blankNull(req.observacion()))
                .fecha(OffsetDateTime.now()).build());
        ex.setFisico(fisico.subtract(cantidad));
        existenciaRepo.saveAndFlush(ex);
        BigDecimal nuevoSaldo = ex.getFisico();
        alertas.evaluar(sku, almacen);
        bitacora.registrar(usuario, "SALIDA_REGISTRADA", "movimiento", ref,
                sku + "@" + almacen + " -" + plano(cantidad) + " (saldo " + plano(nuevoSaldo) + ")");

        return Mapas.m("resultado", "REGISTRADA", "mensaje", "Salida registrada correctamente.", "idMovimiento", mov.getId(),
                "referencia", ref, "saldo", nuevoSaldo, "disponible", nuevoSaldo.subtract(comprometidos), "fecha", OffsetDateTime.now().toString());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> historial(String sku, String almacen, String tipo, int limite) {
        int lim = Math.max(1, Math.min(limite, 500));
        return movimientoRepo.historial(nz(sku == null ? null : sku.toUpperCase()), nz(almacen), nz(tipo == null ? null : tipo.toUpperCase()),
                        org.springframework.data.domain.PageRequest.of(0, lim))
                .stream().map(m -> Mapas.m("id", m.getId(), "fecha", m.getFecha(), "sku", m.getProducto().getSku(), "producto", m.getProducto().getNombre(),
                        "almacenId", m.getAlmacenId(), "tipo", m.getTipo(), "cantidad", m.getCantidad(), "origen", m.getOrigen(),
                        "referencia", m.getIdempotencyKey(), "usuario", m.getUsuario(), "observacion", m.getObservacion())).toList();
    }

    private static String nz(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String blankNull(String s) { return nz(s); }
    private static String plano(BigDecimal n) { return n.stripTrailingZeros().toPlainString(); }
}
