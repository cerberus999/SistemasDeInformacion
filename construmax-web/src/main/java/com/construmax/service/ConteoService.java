package com.construmax.service;

import com.construmax.dto.ConteoRequestDTO;
import com.construmax.exception.ConflictoException;
import com.construmax.exception.NegocioException;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import com.construmax.domain.*;
import com.construmax.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Conteos físicos. Registrar un conteo solo calcula la diferencia contra el saldo del sistema y
 * la deja PENDIENTE. El saldo únicamente cambia cuando un usuario autorizado aprueba el conteo.
 */
@Service
public class ConteoService {

    private final ConteoFisicoRepository conteoRepo;
    private final ProductoRepository productoRepo;
    private final AlmacenRepository almacenRepo;
    private final ExistenciaRepository existenciaRepo;
    private final MovimientoInventarioRepository movimientoRepo;
    private final AlertaService alertas;
    private final BitacoraService bitacora;

    public ConteoService(ConteoFisicoRepository conteoRepo, ProductoRepository productoRepo, AlmacenRepository almacenRepo,
                         ExistenciaRepository existenciaRepo, MovimientoInventarioRepository movimientoRepo,
                         AlertaService alertas, BitacoraService bitacora) {
        this.conteoRepo = conteoRepo;
        this.productoRepo = productoRepo;
        this.almacenRepo = almacenRepo;
        this.existenciaRepo = existenciaRepo;
        this.movimientoRepo = movimientoRepo;
        this.alertas = alertas;
        this.bitacora = bitacora;
    }

    @Transactional
    public Map<String, Object> registrar(ConteoRequestDTO req, String usuario) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.CONTEOS_REGISTRAR);
        String sku = req.sku() == null ? "" : req.sku().trim().toUpperCase();
        String almacen = req.almacenId() == null || req.almacenId().isBlank() ? "Central" : req.almacenId().trim();
        if (sku.isEmpty()) throw new NegocioException("VALIDACION", "El código del producto es obligatorio.");
        if (req.contado() == null || req.contado().signum() < 0) {
            throw new NegocioException("VALIDACION", "La cantidad contada es obligatoria y no puede ser negativa.");
        }
        if (req.contado().scale() > 3 || req.contado().precision() - req.contado().scale() > 9) {
            throw new NegocioException("VALIDACION", "La cantidad contada admite hasta 9 enteros y 3 decimales.");
        }
        if (req.observacion() != null && req.observacion().length() > 300) {
            throw new NegocioException("VALIDACION", "La observación no puede superar 300 caracteres.");
        }
        if (!productoRepo.existsById(sku)) throw new EntityNotFoundException("Producto no encontrado: " + sku);
        if (!almacenRepo.existsById(almacen)) throw new EntityNotFoundException("Almacén no encontrado: " + almacen);
        BigDecimal saldo = existenciaRepo.bloquear(sku, almacen).map(Existencia::getFisico).orElse(BigDecimal.ZERO);
        if (conteoRepo.existsBySkuAndAlmacenIdAndEstado(sku, almacen, "PENDIENTE")) {
            throw new ConflictoException("CONTEO_PENDIENTE",
                    "Ya existe un conteo pendiente de autorización para " + sku + " en " + almacen + ".");
        }
        BigDecimal dif = req.contado().subtract(saldo);
        ConteoFisico c = conteoRepo.saveAndFlush(ConteoFisico.builder().sku(sku).almacenId(almacen).contado(req.contado())
                .saldoRegistrado(saldo).diferencia(dif).estado(dif.signum() == 0 ? "SIN_DIFERENCIA" : "PENDIENTE")
                .observacion(req.observacion() == null || req.observacion().isBlank() ? null : req.observacion().trim()).usuario(usuario).build());
        bitacora.registrar(usuario, "CONTEO_REGISTRADO", "conteo", String.valueOf(c.getId()),
                sku + "@" + almacen + " sistema=" + plano(saldo) + " contado=" + plano(req.contado()) + " dif=" + plano(dif));
        return fila(c);
    }

    @Transactional
    public Map<String, Object> aprobar(long id, String usuario, String nota) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.CONTEOS_AUTORIZAR);
        ConteoFisico c = bloquear(id);
        String sku = c.getSku();
        String almacen = c.getAlmacenId();
        Existencia ex = existenciaRepo.bloquear(sku, almacen).orElse(null);
        BigDecimal saldoActual = ex == null ? BigDecimal.ZERO : ex.getFisico();
        if (saldoActual.compareTo(c.getSaldoRegistrado()) != 0) {
            throw new ConflictoException("SALDO_CAMBIO", String.format(
                    "El saldo cambió desde el conteo (era %s, ahora %s). Rechace este conteo y realice uno nuevo.",
                    plano(c.getSaldoRegistrado()), plano(saldoActual)));
        }
        BigDecimal dif = c.getContado().subtract(saldoActual);
        Producto prod = productoRepo.getReferenceById(sku);
        movimientoRepo.save(MovimientoInventario.builder().producto(prod).almacenId(almacen).tipo("AJUSTE").cantidad(dif)
                .origen("CONTEO:" + id).idempotencyKey("AJUSTE-CONTEO:" + id).usuario(usuario).observacion(nz(nota))
                .fecha(java.time.OffsetDateTime.now()).build());
        if (ex == null) {
            ex = Existencia.builder().id(new ExistenciaId(sku, almacen)).producto(prod).fisico(c.getContado()).comprometidos(BigDecimal.ZERO).build();
        } else {
            ex.setFisico(c.getContado());
        }
        existenciaRepo.save(ex);
        c.setEstado("APROBADO");
        c.setResueltoPor(usuario);
        c.setFechaResolucion(java.time.OffsetDateTime.now());
        c.setNotaResolucion(nz(nota));
        conteoRepo.saveAndFlush(c);
        alertas.evaluar(sku, almacen);
        bitacora.registrarCambio(usuario, "CONTEO_APROBADO", "conteo", String.valueOf(id), "PENDIENTE (saldo " + plano(saldoActual) + ")",
                "APROBADO (saldo " + plano(c.getContado()) + ")", "CONTEO:" + id,
                "Ajuste " + plano(dif) + " en " + sku + "@" + almacen + ": saldo " + plano(saldoActual) + " -> " + plano(c.getContado()));
        return fila(c);
    }

    @Transactional
    public Map<String, Object> rechazar(long id, String usuario, String nota) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.CONTEOS_AUTORIZAR);
        ConteoFisico c = bloquear(id);
        if (nota == null || nota.isBlank()) throw new NegocioException("VALIDACION", "Indique el motivo del rechazo.");
        if (nota.trim().length() > 300) throw new NegocioException("VALIDACION", "La nota no puede superar 300 caracteres.");
        c.setEstado("RECHAZADO");
        c.setResueltoPor(usuario);
        c.setFechaResolucion(java.time.OffsetDateTime.now());
        c.setNotaResolucion(nota.trim());
        conteoRepo.saveAndFlush(c);
        bitacora.registrarCambio(usuario, "CONTEO_RECHAZADO", "conteo", String.valueOf(id), "PENDIENTE", "RECHAZADO", "CONTEO:" + id, nota.trim());
        return fila(c);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listar(String estado, String sku) {
        String e = nz(estado) == null ? null : estado.trim().toUpperCase();
        String s = nz(sku) == null ? null : sku.trim().toUpperCase();
        return conteoRepo.buscar(e, s, org.springframework.data.domain.PageRequest.of(0, 200)).stream().map(this::fila).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> obtener(long id) {
        return fila(conteoRepo.findById(id).orElseThrow(() -> new EntityNotFoundException("Conteo no encontrado: " + id)));
    }

    private Map<String, Object> fila(ConteoFisico c) {
        String nombre = productoRepo.findById(c.getSku()).map(Producto::getNombre).orElse(null);
        return Mapas.m("id", c.getId(), "sku", c.getSku(), "producto", nombre, "almacenId", c.getAlmacenId(),
                "saldoSistema", c.getSaldoRegistrado(), "saldoRegistrado", c.getSaldoRegistrado(), "contado", c.getContado(),
                "diferencia", c.getDiferencia(), "estado", c.getEstado(), "fecha", c.getFecha(), "observacion", c.getObservacion(),
                "usuario", c.getUsuario(), "resueltoPor", c.getResueltoPor(), "fechaResolucion", c.getFechaResolucion(),
                "notaResolucion", c.getNotaResolucion());
    }

    /** Bloquea el conteo (SELECT ... FOR UPDATE) y exige que siga PENDIENTE. */
    private ConteoFisico bloquear(long id) {
        ConteoFisico c = conteoRepo.bloquear(id).orElseThrow(() -> new EntityNotFoundException("Conteo no encontrado: " + id));
        if (!"PENDIENTE".equals(c.getEstado())) {
            throw new ConflictoException("TRANSICION_INVALIDA", "Solo un conteo PENDIENTE puede resolverse (estado actual: " + c.getEstado() + ").");
        }
        return c;
    }

    private static String nz(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String plano(BigDecimal n) { return n.stripTrailingZeros().toPlainString(); }
}
