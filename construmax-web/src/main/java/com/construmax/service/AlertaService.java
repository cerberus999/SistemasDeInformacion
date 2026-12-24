package com.construmax.service;

import com.construmax.exception.ConflictoException;
import com.construmax.exception.NegocioException;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.construmax.domain.Alerta;
import com.construmax.domain.Existencia;
import com.construmax.repository.*;
import java.time.OffsetDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.construmax.security.ContextoSeguridad;
import com.construmax.security.Permisos;

/**
 * Alertas de punto de pedido (A2 RN-06, RF-12, RF-13). Ciclo de vida de la Fig. 7 del A4:
 * <pre>
 *  No generada --evaluarSaldo() [saldo <= PP]--> PENDIENTE (detectada)   señalRepetida() [ya activa] / no duplicar
 *  PENDIENTE  --asignarResponsable() / notificar--> ASIGNADA (Compras)
 *  ASIGNADA   --iniciarSeguimiento()--> EN_ATENCION
 *  EN_ATENCION --registrarAccion() [evidencia]--> ATENDIDA
 *  ATENDIDA   --cerrar() [saldo > PP]--> CERRADA
 *  CERRADA    --nuevaSeñal() [saldo <= PP]--> REABIERTA --reasignar()--> EN_ATENCION
 * </pre>
 * La alerta avisa; no modifica el saldo ni crea órdenes.
 */
@Service
public class AlertaService {

    private static final Logger log = LoggerFactory.getLogger(AlertaService.class);

    private final AlertaRepository alertaRepo;
    private final ExistenciaRepository existenciaRepo;
    private final ProductoRepository productoRepo;
    private final UsuarioRepository usuarioRepo;
    private final BitacoraService bitacora;

    public AlertaService(AlertaRepository alertaRepo, ExistenciaRepository existenciaRepo, ProductoRepository productoRepo,
                         UsuarioRepository usuarioRepo, BitacoraService bitacora) {
        this.alertaRepo = alertaRepo;
        this.existenciaRepo = existenciaRepo;
        this.productoRepo = productoRepo;
        this.usuarioRepo = usuarioRepo;
        this.bitacora = bitacora;
    }

    /** Responsable definido por defecto (A2 RN-06: alerta para Compras): primer usuario activo con rol COMPRAS. */
    public String destinatarioPorDefecto() {
        return usuarioRepo.findFirstByRolAndActivoTrueOrderByIdAsc("COMPRAS").map(com.construmax.domain.Usuario::getUsername).orElse(null);
    }

    /**
     * evaluarSaldo(): debe llamarse dentro de la transacción que modificó el saldo.
     * @return true si queda una alerta activa (cualquier estado distinto de CERRADA)
     */
    @Transactional
    public boolean evaluar(String sku, String almacenId) {
        Existencia e = existenciaRepo.findBySkuAndAlmacen(sku, almacenId).orElse(null);
        if (e == null || !"ACTIVO".equals(e.getProducto().getEstado())) return false; // sin registro: el producto nunca se almacenó ahí
        BigDecimal saldo = e.getFisico();
        BigDecimal punto = e.getProducto().getPuntoPedido();
        List<Alerta> activa = alertaRepo.activasBloqueadas(sku, almacenId);

        if (ExistenciaService.enAlerta(saldo, punto)) {
            String motivo = String.format("Existencias (%s) iguales o inferiores al punto de pedido (%s).", plano(saldo), plano(punto));
            if (!activa.isEmpty()) {
                // señalRepetida() [ya activa] / no duplicar
                Alerta a = activa.get(0);
                a.setSaldo(saldo);
                a.setPuntoPedido(punto);
                a.setMotivo(motivo);
                alertaRepo.save(a);
                return true;
            }
            var cerrada = alertaRepo.findFirstBySkuAndAlmacenIdAndEstadoOrderByIdDesc(sku, almacenId, "CERRADA");
            if (cerrada.isPresent()) {
                // nuevaSeñal() [saldo <= PP] sobre una alerta cerrada: se reabre la misma (Fig. 7)
                Alerta a = cerrada.get();
                a.setEstado("REABIERTA");
                a.setFechaReapertura(OffsetDateTime.now());
                a.setSaldo(saldo);
                a.setPuntoPedido(punto);
                a.setMotivo(motivo);
                a.setFechaCierre(null);
                alertaRepo.save(a);
                bitacora.registrarCambio("SISTEMA", "ALERTA_REABIERTA", "alerta", String.valueOf(a.getId()), "CERRADA", "REABIERTA", null, motivo);
                return true;
            }
            Alerta nueva = alertaRepo.saveAndFlush(Alerta.builder().sku(sku).almacenId(almacenId).motivo(motivo).estado("PENDIENTE")
                    .destinatario(destinatarioPorDefecto()).saldo(saldo).puntoPedido(punto).build());
            bitacora.registrarCambio("SISTEMA", "ALERTA_GENERADA", "alerta", String.valueOf(nueva.getId()), "NO_GENERADA", "PENDIENTE", sku + "@" + almacenId, motivo);
            log.info("Alerta generada: sku={} almacen={} saldo={} punto={}", sku, almacenId, saldo, punto);
            return true;
        }
        // saldo > PP: solo una alerta ATENDIDA puede cerrarse (guarda [saldo > PP]); las demás siguen en seguimiento.
        for (Alerta a : activa) {
            a.setSaldo(saldo);
            if ("ATENDIDA".equals(a.getEstado())) {
                a.setEstado("CERRADA");
                a.setFechaCierre(OffsetDateTime.now());
                bitacora.registrarCambio("SISTEMA", "ALERTA_CERRADA", "alerta", String.valueOf(a.getId()), "ATENDIDA", "CERRADA", null,
                        "Saldo " + plano(saldo) + " > punto " + plano(punto));
            }
            alertaRepo.save(a);
        }
        return activa.stream().anyMatch(a -> !"CERRADA".equals(a.getEstado()));
    }

    /** Evalúa todos los productos activos en almacenes activos. Devuelve cuántas alertas quedan activas. */
    @Transactional
    public int evaluarTodo() {
        int abiertas = 0;
        for (Existencia e : existenciaRepo.activas(null)) {
            if (evaluar(e.getId().getSku(), e.getId().getAlmacenId())) abiertas++;
        }
        return abiertas;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listar(String estado, String destinatario) {
        return alertaRepo.buscar(nz(estado), nz(destinatario)).stream().map(this::fila).toList();
    }

    private Map<String, Object> fila(Alerta a) {
        return Mapas.m("id", a.getId(), "sku", a.getSku(), "producto", productoRepo.findById(a.getSku()).map(com.construmax.domain.Producto::getNombre).orElse(null),
                "almacenId", a.getAlmacenId(), "motivo", a.getMotivo(), "estado", a.getEstado(), "fecha", a.getFecha(), "saldo", a.getSaldo(),
                "puntoPedido", a.getPuntoPedido(), "destinatario", a.getDestinatario(), "fechaAsignacion", a.getFechaAsignacion(),
                "fechaInicioAtencion", a.getFechaInicioAtencion(), "fechaAtencion", a.getFechaAtencion(), "atendidaPor", a.getAtendidaPor(),
                "evidencia", a.getEvidencia(), "fechaCierre", a.getFechaCierre(), "fechaReapertura", a.getFechaReapertura());
    }

    /** asignarResponsable() / notificar: PENDIENTE -> ASIGNADA (Compras). */
    @Transactional
    public Map<String, Object> asignar(long id, String destinatario, String usuario) {
        ContextoSeguridad.exigir(Permisos.ALERTAS_GESTIONAR);
        Alerta a = obtener(id);
        exigirEstado(a, "PENDIENTE", "asignar un responsable");
        String dest = destinatario == null || destinatario.isBlank() ? a.getDestinatario() : destinatario.trim();
        if (dest == null) dest = destinatarioPorDefecto();
        if (dest == null) {
            throw new NegocioException("SIN_DESTINATARIO", "No hay responsable de Compras: cree un usuario activo con rol COMPRAS antes de asignar la alerta.");
        }
        if (!usuarioRepo.existsByUsernameAndRolAndActivoTrue(dest, "COMPRAS")) {
            throw new NegocioException("VALIDACION", "El responsable debe ser un usuario activo de Compras.");
        }
        a.setEstado("ASIGNADA");
        a.setDestinatario(dest);
        a.setFechaAsignacion(OffsetDateTime.now());
        alertaRepo.save(a);
        bitacora.registrarCambio(usuario, "ALERTA_ASIGNADA", "alerta", String.valueOf(id), "PENDIENTE", "ASIGNADA", null, "Notificada a " + dest);
        return fila(a);
    }

    /** iniciarSeguimiento(): ASIGNADA -> EN_ATENCION. */
    @Transactional
    public Map<String, Object> iniciarSeguimiento(long id, String usuario) {
        ContextoSeguridad.exigir(Permisos.ALERTAS_GESTIONAR);
        Alerta a = obtener(id);
        exigirEstado(a, "ASIGNADA", "iniciar el seguimiento");
        a.setEstado("EN_ATENCION");
        a.setFechaInicioAtencion(OffsetDateTime.now());
        alertaRepo.save(a);
        bitacora.registrarCambio(usuario, "ALERTA_EN_ATENCION", "alerta", String.valueOf(id), "ASIGNADA", "EN_ATENCION", null, null);
        return fila(a);
    }

    /** reasignar(): REABIERTA -> EN_ATENCION. */
    @Transactional
    public Map<String, Object> reasignar(long id, String destinatario, String usuario) {
        ContextoSeguridad.exigir(Permisos.ALERTAS_GESTIONAR);
        Alerta a = obtener(id);
        exigirEstado(a, "REABIERTA", "reasignar");
        String dest = destinatario == null || destinatario.isBlank() ? a.getDestinatario() : destinatario.trim();
        if (dest == null) dest = destinatarioPorDefecto();
        if (dest == null) throw new NegocioException("SIN_DESTINATARIO", "No hay responsable de Compras activo.");
        OffsetDateTime ahora = OffsetDateTime.now();
        a.setEstado("EN_ATENCION");
        a.setDestinatario(dest);
        a.setFechaAsignacion(ahora);
        a.setFechaInicioAtencion(ahora);
        alertaRepo.save(a);
        bitacora.registrarCambio(usuario, "ALERTA_REASIGNADA", "alerta", String.valueOf(id), "REABIERTA", "EN_ATENCION", null, "Responsable " + dest);
        return fila(a);
    }

    /** registrarAccion() [evidencia]: EN_ATENCION -> ATENDIDA. La evidencia es obligatoria. */
    @Transactional
    public Map<String, Object> registrarAccion(long id, String evidencia, String usuario) {
        ContextoSeguridad.exigir(Permisos.ALERTAS_GESTIONAR);
        Alerta a = obtener(id);
        exigirEstado(a, "EN_ATENCION", "registrar la acción");
        String ev = evidencia == null ? "" : evidencia.trim();
        if (ev.isEmpty()) throw new NegocioException("VALIDACION", "Indique la evidencia de la acción tomada (p. ej. orden de compra o solicitud de reposición).");
        if (ev.length() > 300) throw new NegocioException("VALIDACION", "La evidencia no puede superar 300 caracteres.");
        a.setEstado("ATENDIDA");
        a.setFechaAtencion(OffsetDateTime.now());
        a.setAtendidaPor(usuario);
        a.setEvidencia(ev);
        alertaRepo.save(a);
        bitacora.registrarCambio(usuario, "ALERTA_ATENDIDA", "alerta", String.valueOf(id), "EN_ATENCION", "ATENDIDA", ev, null);
        return fila(a);
    }

    /** cerrar() [saldo > PP]: ATENDIDA -> CERRADA. Mientras el saldo siga en o bajo el punto, no se cierra. */
    @Transactional
    public Map<String, Object> cerrar(long id, String usuario) {
        ContextoSeguridad.exigir(Permisos.ALERTAS_GESTIONAR);
        Alerta a = obtener(id);
        exigirEstado(a, "ATENDIDA", "cerrar");
        Existencia e = existenciaRepo.findBySkuAndAlmacen(a.getSku(), a.getAlmacenId())
                .orElseThrow(() -> new EntityNotFoundException("Existencia no encontrada para la alerta " + id));
        BigDecimal saldo = e.getFisico();
        BigDecimal punto = e.getProducto().getPuntoPedido();
        if (ExistenciaService.enAlerta(saldo, punto)) {
            throw new ConflictoException("TRANSICION_INVALIDA", String.format(
                    "No se puede cerrar: el saldo (%s) sigue igual o inferior al punto de pedido (%s).", plano(saldo), plano(punto)));
        }
        a.setEstado("CERRADA");
        a.setFechaCierre(OffsetDateTime.now());
        a.setSaldo(saldo);
        alertaRepo.save(a);
        bitacora.registrarCambio(usuario, "ALERTA_CERRADA", "alerta", String.valueOf(id), "ATENDIDA", "CERRADA", null,
                "Saldo " + plano(saldo) + " > punto " + plano(punto));
        return fila(a);
    }

    private static void exigirEstado(Alerta a, String esperado, String accion) {
        if (!esperado.equals(a.getEstado())) {
            throw new ConflictoException("TRANSICION_INVALIDA",
                    "No se puede " + accion + ": la alerta está " + a.getEstado() + " y la transición requiere " + esperado + ".");
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detalle(long id) {
        return fila(alertaRepo.findById(id).orElseThrow(() -> new EntityNotFoundException("Alerta no encontrada: " + id)));
    }

    /** Alerta bloqueada (SELECT ... FOR UPDATE) para la transición. */
    private Alerta obtener(long id) {
        return alertaRepo.bloquear(id).orElseThrow(() -> new EntityNotFoundException("Alerta no encontrada: " + id));
    }

    private static String nz(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String plano(BigDecimal n) { return n.stripTrailingZeros().toPlainString(); }
}
