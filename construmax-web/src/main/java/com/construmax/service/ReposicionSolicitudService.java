package com.construmax.service;

import com.construmax.domain.*;
import com.construmax.dto.ReposicionRequestDTO;
import com.construmax.dto.ReposicionResponseDTO;
import com.construmax.dto.SolicitudRequestDTO;
import com.construmax.exception.ConflictoException;
import com.construmax.exception.NegocioException;
import com.construmax.repository.*;
import com.construmax.security.ContextoSeguridad;
import com.construmax.security.Permisos;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Productos que necesitan reposición y solicitudes de reposición (A2 RF-14, RF-15). Una solicitud solo puede
 * confirmarse (generando una orden de compra) cuando no faltan datos críticos; mientras tanto permanece
 * EN_REVISION. Nunca se completan valores por su cuenta. Entidades JPA y repositorios, sin SQL en el servicio.
 */
@Service
public class ReposicionSolicitudService {

    private static final List<String> ABIERTAS = List.of("EN_REVISION", "LISTA");

    private final SolicitudReposicionRepository solicitudRepo;
    private final ExistenciaRepository existenciaRepo;
    private final ProductoRepository productoRepo;
    private final AlmacenRepository almacenRepo;
    private final ProductoProveedorRepository productoProveedorRepo;
    private final ProveedorRepository proveedorRepo;
    private final OrdenCompraRepository ordenRepo;
    private final ReposicionService motor;
    private final ProveedorService proveedores;
    private final BitacoraService bitacora;

    public ReposicionSolicitudService(SolicitudReposicionRepository solicitudRepo, ExistenciaRepository existenciaRepo,
                                      ProductoRepository productoRepo, AlmacenRepository almacenRepo,
                                      ProductoProveedorRepository productoProveedorRepo, ProveedorRepository proveedorRepo,
                                      OrdenCompraRepository ordenRepo, ReposicionService motor, ProveedorService proveedores,
                                      BitacoraService bitacora) {
        this.solicitudRepo = solicitudRepo;
        this.existenciaRepo = existenciaRepo;
        this.productoRepo = productoRepo;
        this.almacenRepo = almacenRepo;
        this.productoProveedorRepo = productoProveedorRepo;
        this.proveedorRepo = proveedorRepo;
        this.ordenRepo = ordenRepo;
        this.motor = motor;
        this.proveedores = proveedores;
        this.bitacora = bitacora;
    }

    /**
     * Datos críticos que faltan para confirmar un pedido. Lista vacía = se puede confirmar.
     *
     * @param proveedor datos del proveedor (null si no hay proveedor elegido)
     * @param vinculo   condiciones producto_proveedor (null si el proveedor no está relacionado con el producto)
     */
    public static List<String> faltantes(BigDecimal cantidad, Map<String, Object> proveedor, Map<String, Object> vinculo) {
        List<String> f = new ArrayList<>();
        if (cantidad == null || cantidad.signum() <= 0) f.add("Cantidad a solicitar");
        if (proveedor == null) {
            f.add("Proveedor");
            return f;
        }
        if (!"ACTIVO".equals(proveedor.get("estado"))) f.add("Proveedor activo (el seleccionado está inactivo)");
        for (String d : ProveedorService.datosFaltantes(proveedor)) f.add("Proveedor: " + d);
        if (vinculo == null) {
            f.add("Relación producto-proveedor (el proveedor no consta como suministrador del producto)");
        } else {
            if (vinculo.get("precioUnitario") == null) f.add("Precio unitario pactado");
            if (vinculo.get("plazoDias") == null) f.add("Plazo de entrega (días)");
        }
        return f;
    }

    /** Productos con saldo igual o inferior a su punto de reposición, con proveedores y solicitud abierta. */
    @Transactional
    public List<Map<String, Object>> candidatos() {
        ContextoSeguridad.exigir(Permisos.REPOSICIONES_VER);
        List<Map<String, Object>> filas = new ArrayList<>();
        for (Existencia e : existenciaRepo.bajoPuntoDePedido()) {
            Producto p = e.getProducto();
            String alm = e.getId().getAlmacenId();
            Map<String, Object> f = Mapas.m("sku", p.getSku(), "nombre", p.getNombre(),
                    "unidad", p.getUnidadMedida() == null ? null : p.getUnidadMedida().getNombre(), "almacenId", alm,
                    "saldo", e.getFisico(), "comprometidos", e.getComprometidos(), "disponible", e.getDisponible(), "puntoPedido", p.getPuntoPedido());
            f.put("proveedores", proveedoresDe(p.getSku()));
            f.put("solicitud", solicitudAbierta(p.getSku(), alm));
            f.put("sugerenciaMotor", sugerencia(p.getSku(), alm));
            filas.add(f);
        }
        return filas;
    }

    private List<Map<String, Object>> proveedoresDe(String sku) {
        List<Map<String, Object>> r = new ArrayList<>();
        for (ProductoProveedor pp : productoProveedorRepo.deProducto(sku)) {
            Proveedor pr = pp.getProveedor();
            Map<String, Object> p = Mapas.m("id", pr.getId(), "razonSocial", pr.getRazonSocial(), "estado", pr.getEstado(),
                    "documentoFiscal", pr.getDocumentoFiscal(), "contacto", pr.getContacto(), "telefono", pr.getTelefono(), "email", pr.getEmail(),
                    "condicionesPago", pr.getCondicionesPago(), "condicionesSuministro", pr.getCondicionesSuministro(),
                    "precioUnitario", pp.getPrecioUnitario(), "plazoDias", pp.getPlazoDias(), "cantidadMinima", pp.getCantidadMinima());
            p.put("datosFaltantes", faltantes(BigDecimal.ONE, p, p));
            r.add(p);
        }
        return r;
    }

    private Map<String, Object> sugerencia(String sku, String almacen) {
        Map<String, Object> s = new LinkedHashMap<>();
        try {
            ReposicionRequestDTO req = new ReposicionRequestDTO();
            req.setSku(sku);
            req.setAlmacenId(almacen);
            ReposicionResponseDTO r = motor.calcular(req);
            s.put("decision", r.getDecision());
            s.put("cantidad", r.getCantidadSugeridaQ());
            s.put("motivo", r.getMotivo());
            s.put("faltantes", r.getFaltantes());
            s.put("entradasElegibles", r.getEntradasElegibles());
            s.put("corte", r.getCorte().toString());
        } catch (RuntimeException e) {
            s.put("decision", "NO_DISPONIBLE");
            s.put("motivo", "No se pudo calcular: " + e.getMessage());
        }
        return s;
    }

    private Map<String, Object> solicitudAbierta(String sku, String almacen) {
        List<SolicitudReposicion> a = solicitudRepo.findBySkuAndAlmacenIdAndEstadoIn(sku, almacen, ABIERTAS);
        return a.isEmpty() ? null : obtener(a.get(0).getId());
    }

    @Transactional
    public Map<String, Object> crear(SolicitudRequestDTO req, String usuario) {
        ContextoSeguridad.exigir(Permisos.REPOSICIONES_PREPARAR);
        String sku = req.sku() == null ? "" : req.sku().trim().toUpperCase();
        String alm = req.almacenId() == null || req.almacenId().isBlank() ? "Central" : req.almacenId().trim();
        Producto p = productoRepo.findById(sku).orElse(null);
        Almacen a = almacenRepo.findById(alm).orElse(null);
        if (p == null || a == null) throw new EntityNotFoundException("Producto o almacén no encontrado: " + sku + " / " + alm);
        if (!"ACTIVO".equals(p.getEstado()) || !"ACTIVO".equals(a.getEstado())) {
            throw new NegocioException("VALIDACION", "El producto y el almacén deben estar activos.");
        }
        BigDecimal saldo = existenciaRepo.findBySkuAndAlmacen(sku, alm).map(Existencia::getFisico).orElse(BigDecimal.ZERO);
        if (!ExistenciaService.enAlerta(saldo, p.getPuntoPedido())) {
            throw new NegocioException("NO_REQUIERE_REPOSICION",
                    "El producto " + sku + " no está en o bajo su punto de reposición en " + alm + ".");
        }
        if (!solicitudRepo.findBySkuAndAlmacenIdAndEstadoIn(sku, alm, ABIERTAS).isEmpty()) {
            throw new ConflictoException("SOLICITUD_ABIERTA", "Ya existe una solicitud de reposición abierta para " + sku + " en " + alm + ".");
        }
        validar(req.cantidad(), req.nota());
        Integer idProv = req.idProveedor();
        if (idProv == null) {
            List<ProductoProveedor> unicos = productoProveedorRepo.deProducto(sku);
            if (unicos.size() == 1) idProv = unicos.get(0).getProveedor().getId(); // único proveedor registrado para el producto
        }
        if (idProv != null) proveedores.obtener(idProv);
        SolicitudReposicion s = solicitudRepo.saveAndFlush(SolicitudReposicion.builder().sku(sku).almacenId(alm).idProveedor(idProv)
                .cantidad(req.cantidad()).nota(nz(req.nota())).creadaPor(usuario).estado("EN_REVISION").build());
        bitacora.registrar(usuario, "REPOSICION_PREPARADA", "solicitud_reposicion", String.valueOf(s.getId()), sku + "@" + alm);
        return obtener(s.getId());
    }

    @Transactional
    public Map<String, Object> actualizar(long id, SolicitudRequestDTO req, String usuario) {
        ContextoSeguridad.exigir(Permisos.REPOSICIONES_PREPARAR);
        SolicitudReposicion s = bloquearAbierta(id);
        validar(req.cantidad(), req.nota());
        if (req.idProveedor() != null) proveedores.obtener(req.idProveedor());
        s.setIdProveedor(req.idProveedor());
        s.setCantidad(req.cantidad());
        s.setNota(nz(req.nota()));
        solicitudRepo.saveAndFlush(s);
        bitacora.registrar(usuario, "REPOSICION_ACTUALIZADA", "solicitud_reposicion", String.valueOf(id), s.getSku());
        return obtener(id);
    }

    @Transactional
    public Map<String, Object> cancelar(long id, String usuario) {
        ContextoSeguridad.exigir(Permisos.REPOSICIONES_PREPARAR);
        SolicitudReposicion s = bloquearAbierta(id);
        String anterior = s.getEstado();
        s.setEstado("CANCELADA");
        solicitudRepo.saveAndFlush(s);
        bitacora.registrarCambio(usuario, "REPOSICION_CANCELADA", "solicitud_reposicion", String.valueOf(id), anterior, "CANCELADA", null, null);
        return obtener(id);
    }

    /** Confirma la solicitud y crea la orden de compra. Falla si faltan datos críticos. */
    @Transactional
    public Map<String, Object> confirmar(long id, String usuario) {
        ContextoSeguridad.exigir(Permisos.REPOSICIONES_CONFIRMAR);
        SolicitudReposicion s = bloquearAbierta(id);
        Map<String, Object> d = obtener(id);
        @SuppressWarnings("unchecked")
        List<String> falta = (List<String>) d.get("faltantes");
        if (!falta.isEmpty()) {
            bitacora.registrarAislado(usuario, "REPOSICION_CONFIRMACION_RECHAZADA", "solicitud_reposicion", String.valueOf(id),
                    "Faltan: " + String.join("; ", falta));
            throw new NegocioException("DATOS_INCOMPLETOS",
                    "No se puede confirmar el pedido; la solicitud sigue EN REVISIÓN. Faltan: " + String.join("; ", falta) + ".");
        }
        // Precio y plazo salen de las condiciones registradas del proveedor (A2 RF-04); la entrega prevista
        // (hoy + plazo) permite que el motor cuente la orden como entrada elegible (A4 §5.2).
        ProductoProveedor cond = productoProveedorRepo.findById(new ProductoProveedorId(s.getSku(), s.getIdProveedor())).orElseThrow();
        String idOrden = "OC-" + LocalDate.now().toString().replace("-", "") + "-" + id;
        OrdenCompra orden = OrdenCompra.builder().id(idOrden).proveedor(proveedorRepo.getReferenceById(s.getIdProveedor()))
                .estado("APROBADA").almacenId(s.getAlmacenId())
                .fechaEntregaPrevista(cond.getPlazoDias() == null ? null : LocalDate.now().plusDays(cond.getPlazoDias())).build();
        orden.getLineas().add(LineaOrden.builder().id(new LineaOrdenId(idOrden, 1)).orden(orden).producto(productoRepo.getReferenceById(s.getSku()))
                .cantidadPedida(s.getCantidad()).recibidaAcum(BigDecimal.ZERO).precioPactado(cond.getPrecioUnitario()).build());
        ordenRepo.saveAndFlush(orden);
        s.setEstado("CONFIRMADA");
        s.setConfirmadaPor(usuario);
        s.setFechaConfirmacion(OffsetDateTime.now());
        s.setIdOrden(idOrden);
        solicitudRepo.saveAndFlush(s);
        bitacora.registrarCambio(usuario, "REPOSICION_CONFIRMADA", "solicitud_reposicion", String.valueOf(id), "LISTA", "CONFIRMADA", idOrden, "Orden " + idOrden);
        return obtener(id);
    }

    @Transactional
    public List<Map<String, Object>> listar(String estado) {
        String e = nz(estado) == null ? null : estado.trim().toUpperCase();
        List<Map<String, Object>> r = new ArrayList<>();
        for (SolicitudReposicion s : solicitudRepo.buscar(e, PageRequest.of(0, 200))) r.add(obtener(s.getId()));
        return r;
    }

    /** Lee la solicitud recalculando faltantes; sincroniza EN_REVISION/LISTA si cambiaron los datos. */
    @Transactional
    public Map<String, Object> obtener(long id) {
        SolicitudReposicion s = solicitudRepo.findById(id).orElseThrow(() -> new EntityNotFoundException("Solicitud no encontrada: " + id));
        String nombre = productoRepo.findById(s.getSku()).map(Producto::getNombre).orElse(null);
        Map<String, Object> r = Mapas.m("id", s.getId(), "sku", s.getSku(), "producto", nombre, "almacenId", s.getAlmacenId(),
                "idProveedor", s.getIdProveedor(), "cantidad", s.getCantidad(), "estado", s.getEstado(), "nota", s.getNota(),
                "creadaPor", s.getCreadaPor(), "fecha", s.getFecha(), "confirmadaPor", s.getConfirmadaPor(),
                "fechaConfirmacion", s.getFechaConfirmacion(), "idOrden", s.getIdOrden());
        if (ABIERTAS.contains(s.getEstado())) {
            Map<String, Object> prov = s.getIdProveedor() == null ? null : proveedores.obtener(s.getIdProveedor());
            Map<String, Object> vinculo = null;
            if (prov != null) {
                vinculo = productoProveedorRepo.findById(new ProductoProveedorId(s.getSku(), s.getIdProveedor()))
                        .map(pp -> Mapas.m("precioUnitario", pp.getPrecioUnitario(), "plazoDias", pp.getPlazoDias(), "cantidadMinima", pp.getCantidadMinima()))
                        .orElse(null);
            }
            List<String> falta = faltantes(s.getCantidad(), prov, vinculo);
            String nuevo = falta.isEmpty() ? "LISTA" : "EN_REVISION";
            if (!nuevo.equals(s.getEstado())) {
                s.setEstado(nuevo);
                solicitudRepo.save(s);
                r.put("estado", nuevo);
            }
            r.put("faltantes", falta);
            r.put("proveedor", prov);
            r.put("condiciones", vinculo);
        } else {
            r.put("faltantes", List.of());
        }
        r.put("puedeConfirmar", "LISTA".equals(r.get("estado")));
        return r;
    }

    /** Bloquea la solicitud (SELECT ... FOR UPDATE) y exige que siga abierta. */
    private SolicitudReposicion bloquearAbierta(long id) {
        SolicitudReposicion s = solicitudRepo.bloquear(id).orElseThrow(() -> new EntityNotFoundException("Solicitud no encontrada: " + id));
        obtener(id); // recalcula EN_REVISION / LISTA con los datos vigentes
        if (!ABIERTAS.contains(s.getEstado())) {
            throw new ConflictoException("TRANSICION_INVALIDA", "La solicitud ya está " + s.getEstado() + " y no puede modificarse.");
        }
        return s;
    }

    private static void validar(BigDecimal cantidad, String nota) {
        if (cantidad != null && (cantidad.signum() <= 0 || cantidad.scale() > 3 || cantidad.precision() - cantidad.scale() > 9)) {
            throw new NegocioException("VALIDACION", "La cantidad debe ser mayor que cero (hasta 9 enteros y 3 decimales).");
        }
        if (nota != null && nota.length() > 300) throw new NegocioException("VALIDACION", "La nota no puede superar 300 caracteres.");
    }

    private static String nz(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
