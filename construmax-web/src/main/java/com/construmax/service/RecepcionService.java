package com.construmax.service;

import com.construmax.domain.*;
import com.construmax.dto.LineaRecepcionRequestDTO;
import com.construmax.dto.RecepcionRequestDTO;
import com.construmax.dto.RecepcionResponseDTO;
import com.construmax.exception.ClaveReutilizadaException;
import com.construmax.exception.ExcedePendienteException;
import com.construmax.repository.*;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.List;

/**
 * Confirma recepciones de mercadería (A2 RF-05), parciales o totales, de forma idempotente.
 *
 * A2 RN-04: si referencia_externa ya existe con el mismo contenido se devuelve DUPLICADA sin
 * insertar nada. A2 RN-04: si existe con contenido distinto se lanza ClaveReutilizadaException.
 * A2 RN-02: cantidad_recibida no puede superar cantidad_pedida - recibida_acum.
 *
 * La confirmación corre en aislamiento SERIALIZABLE para evitar lecturas fantasma al verificar
 * el pendiente; los bloqueos pesimistas sobre linea_orden y existencia acotan la espera.
 */
@Service
public class RecepcionService {

    private static final Logger log = LoggerFactory.getLogger(RecepcionService.class);

    private static final String ALMACEN_DEFAULT = "Central";

    private final RecepcionRepository recepcionRepo;
    private final LineaOrdenRepository lineaOrdenRepo;
    private final ProductoRepository productoRepo;
    private final MovimientoInventarioRepository movimientoRepo;
    private final ExistenciaRepository existenciaRepo;
    private final AlmacenRepository almacenRepo;
    private final AlertaService alertaService;
    private final BitacoraService bitacora;
    private final com.construmax.repository.OrdenCompraRepository ordenRepo;

    public RecepcionService(RecepcionRepository recepcionRepo,
                            LineaOrdenRepository lineaOrdenRepo,
                            ProductoRepository productoRepo,
                            MovimientoInventarioRepository movimientoRepo,
                            ExistenciaRepository existenciaRepo,
                            AlmacenRepository almacenRepo,
                            AlertaService alertaService,
                            BitacoraService bitacora,
                            com.construmax.repository.OrdenCompraRepository ordenRepo) {
        this.alertaService  = alertaService;
        this.bitacora       = bitacora;
        this.ordenRepo      = ordenRepo;
        this.recepcionRepo  = recepcionRepo;
        this.lineaOrdenRepo = lineaOrdenRepo;
        this.productoRepo   = productoRepo;
        this.movimientoRepo = movimientoRepo;
        this.existenciaRepo = existenciaRepo;
        this.almacenRepo    = almacenRepo;
    }

    /**
     * Confirma una recepción (A4 §4.3 confirmarRecepcion). Exige el permiso en el servicio (A4 §3.4),
     * procesa las líneas en orden fijo (orden, nroLinea) para evitar interbloqueos, bloquea cada línea
     * de orden con SELECT ... FOR UPDATE, verifica el pendiente vigente (A2 RN-02) y, en una sola
     * transacción, registra cabecera, detalle, movimiento ENTRADA y actualiza línea y existencia.
     * Si la referencia ya existe devuelve el resultado previo (DUPLICADA) o lanza CLAVE_REUTILIZADA (A2 RN-04).
     */
    // READ COMMITTED + SELECT ... FOR UPDATE sobre la línea (A4 §4.3): la segunda recepción espera el bloqueo,
    // lee el pendiente ya actualizado y recibe 409 EXCEDE_PENDIENTE. Con SERIALIZABLE recibía un 500 por fallo
    // de serialización (defecto D-08, detectado por la prueba A4_CP12).
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public RecepcionResponseDTO confirmarRecepcion(RecepcionRequestDTO request) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.MOVIMIENTOS_REGISTRAR);
        String referencia = request.getReferenciaExterna();
        if (referencia == null || referencia.isBlank()) {
            throw new com.construmax.exception.NegocioException("VALIDACION", "La referencia de la recepción es obligatoria.");
        }
        String almacenId  = request.getAlmacenId() != null ? request.getAlmacenId() : ALMACEN_DEFAULT;
        // La orden de la cabecera (A4 §4.2) se aplica a las líneas que no indican otra.
        if (request.getOrden() != null && !request.getOrden().isBlank()) {
            for (LineaRecepcionRequestDTO l : request.getLineas()) {
                if (l.getIdOrden() == null || l.getIdOrden().isBlank()) l.setIdOrden(request.getOrden().trim());
            }
        }
        for (LineaRecepcionRequestDTO l : request.getLineas()) {
            if (l.getIdOrden() != null && l.getNroLinea() == null) {
                throw new com.construmax.exception.NegocioException("VALIDACION", "Indique nroLinea para la línea de la orden " + l.getIdOrden() + ".");
            }
        }

        log.debug("Iniciando confirmarRecepcion: referencia={}, almacen={}", referencia, almacenId);

        Almacen almacen = almacenRepo.findById(almacenId)
                .orElseThrow(() -> new EntityNotFoundException("Almacén no encontrado: " + almacenId));
        if (!"ACTIVO".equals(almacen.getEstado())) {
            throw new com.construmax.exception.NegocioException(
                    "ALMACEN_INACTIVO", "El almacén '" + almacenId + "' está inactivo y no puede recibir mercadería.");
        }

        var existenteOpt = recepcionRepo.findByReferenciaExternaWithLineas(referencia);
        if (existenteOpt.isPresent()) {
            return evaluarDuplicado(existenteOpt.get(), request);
        }

        String idRecepcion = generarIdRecepcion();
        Recepcion recepcion = Recepcion.builder()
                .id(idRecepcion)
                .referenciaExterna(referencia)
                .fecha(OffsetDateTime.now())
                .usuario(request.getUsuario())
                .estado("CONFIRMADA")
                .build();

        // Orden fijo de bloqueo (A4 §4.3: ordenarPorNroLinea).
        List<LineaRecepcionRequestDTO> ordenadas = new java.util.ArrayList<>(request.getLineas());
        ordenadas.sort(java.util.Comparator
                .comparing((LineaRecepcionRequestDTO l) -> l.getIdOrden() == null ? "" : l.getIdOrden())
                .thenComparing(l -> l.getNroLinea() == null ? 0 : l.getNroLinea()));

        List<MovimientoInventario> movimientos = new java.util.ArrayList<>();
        int nroDet = 1;
        for (LineaRecepcionRequestDTO lineaReq : ordenadas) {
            movimientos.add(procesarLinea(recepcion, lineaReq, nroDet, referencia, almacenId));
            nroDet++;
        }

        recepcionRepo.saveAndFlush(recepcion);
        existenciaRepo.flush();
        movimientoRepo.flush();
        cerrarOrdenesCompletas(recepcion);
        for (LineaRecepcion lr : recepcion.getLineas()) {
            alertaService.evaluar(lr.getProducto().getSku(), almacenId);
        }
        bitacora.registrarCambio(request.getUsuario(), "RECEPCION_CONFIRMADA", "recepcion", idRecepcion, null, "CONFIRMADA",
                referencia, recepcion.getLineas().size() + " línea(s) en " + almacenId);
        log.info("Recepción confirmada: id={}, referencia={}, líneas={}", idRecepcion, referencia, recepcion.getLineas().size());

        return armarRespuesta(recepcion, "CONFIRMADA", "Recepción registrada correctamente.",
                movimientos.stream().map(MovimientoInventario::getId).toList(), almacenId);
    }

    /** Consulta una recepción por su referencia (A4 §4.4: verificar REC-T01 antes de reintentar). */
    @Transactional(readOnly = true)
    public RecepcionResponseDTO consultarPorReferencia(String referencia) {
        Recepcion r = recepcionRepo.findByReferenciaExternaWithLineas(referencia)
                .orElseThrow(() -> new EntityNotFoundException("No existe una recepción con la referencia " + referencia
                        + ". Puede reenviarla con la misma referencia."));
        return armarRespuesta(r, r.getEstado(), "La recepción ya está registrada; no la reenvíe.", movimientosDe(r.getId()), almacenDe(r.getId()));
    }

    private List<Long> movimientosDe(String idRecepcion) {
        return movimientoRepo.idsPorRecepcion(idRecepcion);
    }

    private String almacenDe(String idRecepcion) {
        List<String> a = movimientoRepo.almacenesPorRecepcion(idRecepcion);
        return a.isEmpty() ? ALMACEN_DEFAULT : a.get(0);
    }

    private RecepcionResponseDTO armarRespuesta(Recepcion r, String estado, String mensaje, List<Long> movimientos, String almacenId) {
        List<RecepcionResponseDTO.Linea> lineas = new java.util.ArrayList<>();
        for (LineaRecepcion lr : r.getLineas()) {
            String sku = lr.getProducto().getSku();
            BigDecimal saldo = existenciaRepo.findBySkuAndAlmacen(sku, almacenId).map(Existencia::getFisico).orElse(BigDecimal.ZERO);
            BigDecimal pendiente = null;
            if (lr.getIdOrden() != null) {
                pendiente = lineaOrdenRepo.findById(new com.construmax.domain.LineaOrdenId(lr.getIdOrden(), lr.getNroLinea()))
                        .map(l -> l.getCantidadPedida().subtract(l.getRecibidaAcum())).orElse(null);
            }
            lineas.add(RecepcionResponseDTO.Linea.builder().nroDet(lr.getId().getNroDet()).idOrden(lr.getIdOrden()).nroLinea(lr.getNroLinea())
                    .sku(sku).cantidad(lr.getCantidadRecibida()).saldo(saldo).pendiente(pendiente).build());
        }
        lineas.sort(java.util.Comparator.comparing(RecepcionResponseDTO.Linea::getNroDet));
        return RecepcionResponseDTO.builder().estado(estado).idRecepcion(r.getId()).referencia(r.getReferenciaExterna())
                .lineas(lineas).movimientos(movimientos).corte(r.getFecha()).mensaje(mensaje).build();
    }

    /**
     * A2 RN-04: duplicado idéntico devuelve el resultado previo (DUPLICADA). Misma referencia con
     * contenido distinto lanza CLAVE_REUTILIZADA. Se compara líneas, SKU, orden y cantidad.
     */
    private RecepcionResponseDTO evaluarDuplicado(Recepcion existente, RecepcionRequestDTO request) {
        boolean mismaCantLineas = existente.getLineas().size() == request.getLineas().size();
        boolean mismoContenido = mismaCantLineas &&
                existente.getLineas().stream()
                        .allMatch(lr -> request.getLineas().stream()
                                .anyMatch(req -> req.getSku().equals(lr.getProducto().getSku())
                                        && java.util.Objects.equals(req.getIdOrden(), lr.getIdOrden())
                                        && java.util.Objects.equals(req.getNroLinea(), lr.getNroLinea())
                                        && req.getCantidadRecibida() != null
                                        && req.getCantidadRecibida().compareTo(lr.getCantidadRecibida()) == 0));
        if (mismoContenido) {
            log.info("Recepción duplicada detectada: referencia={}", existente.getReferenciaExterna());
            return armarRespuesta(existente, "DUPLICADA", "Recepción ya registrada (duplicado idempotente): no se volvió a sumar.",
                    movimientosDe(existente.getId()), almacenDe(existente.getId()));
        }
        log.warn("Clave reutilizada con contenido distinto: referencia={}", existente.getReferenciaExterna());
        throw new ClaveReutilizadaException(request.getReferenciaExterna());
    }

    /**
     * Procesa una línea: bloquea la línea de orden y verifica el pendiente (A2 RN-02) si hay orden,
     * registra el movimiento ENTRADA vinculado a la línea de recepción y actualiza la existencia.
     */
    private MovimientoInventario procesarLinea(Recepcion recepcion, LineaRecepcionRequestDTO lineaReq, int nroDet,
                                               String referencia, String almacenId) {
        Producto producto = productoRepo.findById(lineaReq.getSku())
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado: " + lineaReq.getSku()));

        if (lineaReq.getIdOrden() != null && lineaReq.getNroLinea() != null) {
            LineaOrden lineaOrden = lineaOrdenRepo
                    .findByIdWithLock(lineaReq.getIdOrden(), lineaReq.getNroLinea())
                    .orElseThrow(() -> new EntityNotFoundException(String.format(
                            "LINEA_NO_ENCONTRADA: orden=%s, línea=%d", lineaReq.getIdOrden(), lineaReq.getNroLinea())));
            if (!lineaOrden.getProducto().getSku().equals(producto.getSku())) {
                throw new com.construmax.exception.NegocioException("SKU_NO_COINCIDE",
                        "La línea " + lineaReq.getNroLinea() + " de la orden " + lineaReq.getIdOrden()
                                + " corresponde al producto " + lineaOrden.getProducto().getSku()
                                + ", no a " + producto.getSku() + ".");
            }
            String estadoOrden = lineaOrden.getOrden().getEstado();
            if (!"APROBADA".equals(estadoOrden)) {
                throw new com.construmax.exception.NegocioException("ORDEN_NO_RECIBIBLE",
                        "La orden " + lineaReq.getIdOrden() + " está en estado " + estadoOrden
                                + " y no admite recepciones (debe estar APROBADA).");
            }
            BigDecimal pendiente = lineaOrden.getCantidadPedida().subtract(lineaOrden.getRecibidaAcum());
            if (lineaReq.getCantidadRecibida().compareTo(pendiente) > 0) {
                throw new ExcedePendienteException(lineaReq.getSku(), lineaReq.getIdOrden(), lineaReq.getNroLinea(),
                        lineaReq.getCantidadRecibida(), pendiente);
            }
            lineaOrden.setRecibidaAcum(lineaOrden.getRecibidaAcum().add(lineaReq.getCantidadRecibida()));
            lineaOrdenRepo.save(lineaOrden);
        }

        MovimientoInventario mov = MovimientoInventario.builder()
                .producto(producto)
                .almacenId(almacenId)
                .tipo("ENTRADA")
                .cantidad(lineaReq.getCantidadRecibida())
                .origen(recepcion.getId())
                .idRecepcion(recepcion.getId())
                .nroDet(nroDet)
                .usuario(recepcion.getUsuario())
                .idempotencyKey(referencia + ":" + nroDet)
                .fecha(OffsetDateTime.now())
                .build();
        movimientoRepo.save(mov);

        actualizarExistencia(producto, almacenId, lineaReq.getCantidadRecibida());

        LineaRecepcion lineaRec = LineaRecepcion.builder()
                .id(new LineaRecepcionId(recepcion.getId(), nroDet))
                .recepcion(recepcion)
                .idOrden(lineaReq.getIdOrden())
                .nroLinea(lineaReq.getNroLinea())
                .producto(producto)
                .cantidadRecibida(lineaReq.getCantidadRecibida())
                .unidad(lineaReq.getUnidad())
                .build();
        recepcion.getLineas().add(lineaRec);
        return mov;
    }

    /**
     * Suma la cantidad a existencia.fisico, creando el registro si no existe. Usa bloqueo
     * pesimista de escritura para evitar la carrera read-modify-write (A2 RN-02).
     */
    private void actualizarExistencia(Producto producto,
                                       String almacenId,
                                       BigDecimal cantidad) {

        ExistenciaId existenciaId = new ExistenciaId(producto.getSku(), almacenId);

        Existencia existencia = existenciaRepo
                .findBySkuAndAlmacenWithLock(producto.getSku(), almacenId)
                .orElseGet(() -> Existencia.builder()
                        .id(existenciaId)
                        .producto(producto)
                        .fisico(BigDecimal.ZERO)
                        .comprometidos(BigDecimal.ZERO)
                        .build());

        existencia.setFisico(existencia.getFisico().add(cantidad));
        existenciaRepo.save(existencia);

        log.debug("Existencia actualizada: sku={}, almacen={}, fisico={}",
                producto.getSku(), almacenId, existencia.getFisico());
    }

    /** Cuando todas las líneas de una orden quedan recibidas, la orden pasa a RECIBIDA. */
    private void cerrarOrdenesCompletas(Recepcion recepcion) {
        recepcion.getLineas().stream().map(LineaRecepcion::getIdOrden).filter(java.util.Objects::nonNull).distinct()
                .forEach(ordenRepo::marcarRecibidaSiCompleta);
    }

    /** Genera un id legible con formato REC-yyyyMMddHHmmss-<uuid_corto>. */
    private String generarIdRecepcion() {
        String timestamp = OffsetDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        String uuid = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        return "REC-" + timestamp + "-" + uuid;
    }
}
