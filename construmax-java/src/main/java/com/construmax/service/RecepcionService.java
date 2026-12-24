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

/**
 * Confirma recepciones de mercadería (RF-05), parciales o totales, de forma idempotente.
 *
 * RN-01: si referencia_externa ya existe con el mismo contenido se devuelve DUPLICADA sin
 * insertar nada. RN-03: si existe con contenido distinto se lanza ClaveReutilizadaException.
 * RN-02: cantidad_recibida no puede superar cantidad_pedida - recibida_acum.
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

    public RecepcionService(RecepcionRepository recepcionRepo,
                            LineaOrdenRepository lineaOrdenRepo,
                            ProductoRepository productoRepo,
                            MovimientoInventarioRepository movimientoRepo,
                            ExistenciaRepository existenciaRepo,
                            AlmacenRepository almacenRepo) {
        this.recepcionRepo  = recepcionRepo;
        this.lineaOrdenRepo = lineaOrdenRepo;
        this.productoRepo   = productoRepo;
        this.movimientoRepo = movimientoRepo;
        this.existenciaRepo = existenciaRepo;
        this.almacenRepo    = almacenRepo;
    }

    /**
     * Confirma una recepción. Si la referencia externa ya existe, devuelve DUPLICADA o lanza
     * ClaveReutilizadaException según el contenido. Si no, valida el pendiente de cada línea
     * (RN-02), registra movimientos y actualiza recibida_acum y existencia.fisico.
     *
     * @throws EntityNotFoundException si un SKU o una línea de orden no existen
     */
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public RecepcionResponseDTO confirmarRecepcion(RecepcionRequestDTO request) {

        String referencia = request.getReferenciaExterna();
        String almacenId  = request.getAlmacenId() != null ? request.getAlmacenId() : ALMACEN_DEFAULT;

        log.debug("Iniciando confirmarRecepcion: referencia={}, almacen={}", referencia, almacenId);

        // El almacén debe existir y estar activo (si no, la FK fallaría con un 500 poco claro).
        Almacen almacen = almacenRepo.findById(almacenId)
                .orElseThrow(() -> new EntityNotFoundException("Almacén no encontrado: " + almacenId));
        if (!"ACTIVO".equals(almacen.getEstado())) {
            throw new com.construmax.exception.NegocioException(
                    "ALMACEN_INACTIVO", "El almacén '" + almacenId + "' está inactivo y no puede recibir mercadería.");
        }

        // Idempotencia: buscar referencia_externa existente
        var existenteOpt = recepcionRepo.findByReferenciaExternaWithLineas(referencia);

        if (existenteOpt.isPresent()) {
            Recepcion existente = existenteOpt.get();
            return evaluarDuplicado(existente, request);
        }

        // Cabecera de la recepción
        String idRecepcion = generarIdRecepcion();

        Recepcion recepcion = Recepcion.builder()
                .id(idRecepcion)
                .referenciaExterna(referencia)
                .fecha(OffsetDateTime.now())
                .usuario(request.getUsuario())
                .estado("CONFIRMADA")
                .build();

        // Procesar cada línea
        int nroDet = 1;
        for (LineaRecepcionRequestDTO lineaReq : request.getLineas()) {

            procesarLinea(recepcion, lineaReq, nroDet, referencia, almacenId);
            nroDet++;
        }

        // Persistir la recepción completa (cabecera y líneas en cascada)
        recepcionRepo.save(recepcion);
        log.info("Recepción confirmada: id={}, referencia={}, líneas={}",
                idRecepcion, referencia, recepcion.getLineas().size());

        return RecepcionResponseDTO.builder()
                .id(idRecepcion)
                .resultado("CONFIRMADA")
                .referenciaExterna(referencia)
                .fecha(recepcion.getFecha())
                .mensaje("Recepción registrada correctamente")
                .build();
    }

    /**
     * RN-01: duplicado idéntico devuelve DUPLICADA. RN-03: contenido distinto lanza
     * ClaveReutilizadaException. Se compara líneas, SKUs, orden y cantidad.
     */
    private RecepcionResponseDTO evaluarDuplicado(Recepcion existente,
                                                   RecepcionRequestDTO request) {
        boolean mismaCantLineas = existente.getLineas().size() == request.getLineas().size();

        // Mismo contenido: cada línea guardada tiene su par en la solicitud con
        // igual SKU, orden, línea y cantidad.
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
            return RecepcionResponseDTO.builder()
                    .id(existente.getId())
                    .resultado("DUPLICADA")
                    .referenciaExterna(existente.getReferenciaExterna())
                    .fecha(existente.getFecha())
                    .mensaje("Recepción ya registrada (duplicado idempotente)")
                    .build();
        }

        log.warn("Clave reutilizada con contenido distinto: referencia={}", existente.getReferenciaExterna());
        throw new ClaveReutilizadaException(request.getReferenciaExterna());
    }

    /**
     * Procesa una línea: bloquea la línea de orden y verifica el pendiente (RN-02) si hay
     * orden, registra el movimiento con clave de idempotencia y actualiza la existencia.
     */
    private void procesarLinea(Recepcion recepcion,
                                LineaRecepcionRequestDTO lineaReq,
                                int nroDet,
                                String referencia,
                                String almacenId) {

        // Resolver producto
        Producto producto = productoRepo.findById(lineaReq.getSku())
                .orElseThrow(() -> new EntityNotFoundException(
                        "Producto no encontrado: " + lineaReq.getSku()));

        // Verificar y actualizar la línea de orden (si aplica)
        if (lineaReq.getIdOrden() != null && lineaReq.getNroLinea() != null) {

            LineaOrden lineaOrden = lineaOrdenRepo
                    .findByIdWithLock(lineaReq.getIdOrden(), lineaReq.getNroLinea())
                    .orElseThrow(() -> new EntityNotFoundException(
                            String.format("LineaOrden no encontrada: orden=%s, línea=%d",
                                    lineaReq.getIdOrden(), lineaReq.getNroLinea())));

            BigDecimal pendiente = lineaOrden.getCantidadPedida()
                    .subtract(lineaOrden.getRecibidaAcum());

            if (lineaReq.getCantidadRecibida().compareTo(pendiente) > 0) {
                throw new ExcedePendienteException(
                        lineaReq.getSku(),
                        lineaReq.getIdOrden(),
                        lineaReq.getNroLinea(),
                        lineaReq.getCantidadRecibida(),
                        pendiente);
            }

            lineaOrden.setRecibidaAcum(
                    lineaOrden.getRecibidaAcum().add(lineaReq.getCantidadRecibida()));
            lineaOrdenRepo.save(lineaOrden);
        }

        // Registrar movimiento de inventario
        String idempotencyKey = referencia + ":" + nroDet;

        MovimientoInventario mov = MovimientoInventario.builder()
                .producto(producto)
                .almacenId(almacenId)
                .tipo("ENTRADA")
                .cantidad(lineaReq.getCantidadRecibida())
                .origen(recepcion.getId())
                .idempotencyKey(idempotencyKey)
                .usuario(recepcion.getUsuario())
                .fecha(OffsetDateTime.now())
                .build();
        movimientoRepo.save(mov);

        // Actualizar existencia (upsert manual)
        actualizarExistencia(producto, almacenId, lineaReq.getCantidadRecibida());

        // Agregar la línea a la recepción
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
    }

    /**
     * Suma la cantidad a existencia.fisico, creando el registro si no existe. Usa bloqueo
     * pesimista de escritura para evitar la carrera read-modify-write (RN-02).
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

    /** Genera un id legible con formato REC-yyyyMMddHHmmss-<uuid_corto>. */
    private String generarIdRecepcion() {
        String timestamp = OffsetDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        String uuid = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        return "REC-" + timestamp + "-" + uuid;
    }
}
