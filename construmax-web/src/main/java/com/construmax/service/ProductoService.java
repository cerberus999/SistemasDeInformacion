package com.construmax.service;

import com.construmax.dto.ProductoRequestDTO;
import com.construmax.dto.ProductoResumenDTO;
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
 * Catálogo de productos (A2 RF-01, RF-02): alta, consulta, edición, desactivación lógica y catálogos auxiliares.
 * Sigue el patrón de ReposicionService: entidades JPA y repositorios, sin SQL en el servicio.
 */
@Service
public class ProductoService {

    private final ProductoRepository productoRepo;
    private final CategoriaRepository categoriaRepo;
    private final UnidadMedidaRepository unidadRepo;
    private final ExistenciaRepository existenciaRepo;
    private final ProductoProveedorRepository productoProveedorRepo;
    private final AlmacenRepository almacenRepo;
    private final BitacoraService bitacora;
    private final AlertaService alertas;

    public ProductoService(ProductoRepository productoRepo, CategoriaRepository categoriaRepo, UnidadMedidaRepository unidadRepo,
                           ExistenciaRepository existenciaRepo, ProductoProveedorRepository productoProveedorRepo,
                           AlmacenRepository almacenRepo, BitacoraService bitacora, AlertaService alertas) {
        this.productoRepo = productoRepo;
        this.categoriaRepo = categoriaRepo;
        this.unidadRepo = unidadRepo;
        this.existenciaRepo = existenciaRepo;
        this.productoProveedorRepo = productoProveedorRepo;
        this.almacenRepo = almacenRepo;
        this.bitacora = bitacora;
        this.alertas = alertas;
    }

    /** Resumen de productos activos (usado por los selectores de la interfaz). */
    @Transactional(readOnly = true)
    public List<ProductoResumenDTO> listarActivos() {
        return productoRepo.findActivosConUnidad().stream()
                .map(p -> ProductoResumenDTO.builder().sku(p.getSku()).nombre(p.getNombre())
                        .unidad(p.getUnidadMedida() == null ? null : p.getUnidadMedida().getNombre()).puntoPedido(p.getPuntoPedido()).build())
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listar(String q, String estado, Integer idCategoria) {
        String filtro = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase() + "%";
        String est = estado == null || estado.isBlank() ? null : estado.trim().toUpperCase();
        Map<String, BigDecimal> saldos = saldosTotales();
        return productoRepo.buscar(filtro, est, idCategoria).stream().map(p -> fila(p, saldos)).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> obtener(String sku) {
        Producto p = productoRepo.findBySkuWithRelations(sku)
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado: " + sku));
        Map<String, Object> r = fila(p, saldosTotales());
        r.put("existencias", existenciaRepo.deProducto(p.getSku()).stream()
                .map(e -> Mapas.m("almacenId", e.getId().getAlmacenId(), "saldo", e.getFisico(), "comprometidos", e.getComprometidos(),
                        "disponible", e.getDisponible())).toList());
        r.put("proveedores", productoProveedorRepo.deProducto(p.getSku()).stream()
                .map(pp -> Mapas.m("id", pp.getProveedor().getId(), "razonSocial", pp.getProveedor().getRazonSocial(),
                        "precioUnitario", pp.getPrecioUnitario(), "plazoDias", pp.getPlazoDias())).toList());
        return r;
    }

    private Map<String, BigDecimal> saldosTotales() {
        Map<String, BigDecimal> m = new java.util.HashMap<>();
        for (Object[] f : existenciaRepo.saldoTotalPorProducto()) m.put((String) f[0], (BigDecimal) f[1]);
        return m;
    }

    private static Map<String, Object> fila(Producto p, Map<String, BigDecimal> saldos) {
        return Mapas.m("sku", p.getSku(), "nombre", p.getNombre(), "descripcion", p.getDescripcion(),
                "idCategoria", p.getCategoria() == null ? null : p.getCategoria().getId(),
                "categoria", p.getCategoria() == null ? null : p.getCategoria().getNombre(),
                "idUnidad", p.getUnidadMedida() == null ? null : p.getUnidadMedida().getId(),
                "unidad", p.getUnidadMedida() == null ? null : p.getUnidadMedida().getNombre(),
                "puntoPedido", p.getPuntoPedido(), "estado", p.getEstado(),
                "saldoTotal", saldos.getOrDefault(p.getSku(), BigDecimal.ZERO));
    }

    @Transactional
    public Map<String, Object> crear(ProductoRequestDTO req, String usuario) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.PRODUCTOS_ESCRIBIR);
        String sku = normalizarCodigo(req.sku());
        validarComun(req);
        if (productoRepo.existsBySkuIgnoreCase(sku)) {
            throw new ConflictoException("CODIGO_DUPLICADO", "Ya existe un producto con el código " + sku + ".");
        }
        productoRepo.saveAndFlush(Producto.builder().sku(sku).nombre(req.nombre().trim()).descripcion(blankNull(req.descripcion()))
                .categoria(categoriaRepo.getReferenceById(req.idCategoria())).unidadMedida(unidadRepo.getReferenceById(req.idUnidad()))
                .puntoPedido(req.puntoPedido() == null ? BigDecimal.ZERO : req.puntoPedido()).estado("ACTIVO").build());
        bitacora.registrar(usuario, "PRODUCTO_CREADO", "producto", sku, req.nombre().trim());
        return obtener(sku);
    }

    @Transactional
    public Map<String, Object> editar(String sku, ProductoRequestDTO req, String usuario) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.PRODUCTOS_ESCRIBIR);
        Map<String, Object> antes = obtener(sku);
        validarComun(req);
        String estado = req.estado() == null || req.estado().isBlank() ? "ACTIVO" : req.estado().trim().toUpperCase();
        if (!estado.equals("ACTIVO") && !estado.equals("INACTIVO")) {
            throw new NegocioException("VALIDACION", "El estado debe ser ACTIVO o INACTIVO.");
        }
        Producto p = productoRepo.findById(sku).orElseThrow(() -> new EntityNotFoundException("Producto no encontrado: " + sku));
        p.setNombre(req.nombre().trim());
        p.setDescripcion(blankNull(req.descripcion()));
        p.setCategoria(categoriaRepo.getReferenceById(req.idCategoria()));
        p.setUnidadMedida(unidadRepo.getReferenceById(req.idUnidad()));
        p.setPuntoPedido(req.puntoPedido() == null ? BigDecimal.ZERO : req.puntoPedido());
        p.setEstado(estado);
        productoRepo.saveAndFlush(p);
        Map<String, Object> despues = obtener(sku);
        // A2 RF-02: el cambio de categoría, unidad o estado conserva historial (valor anterior y nuevo).
        bitacora.registrarCambio(usuario, "PRODUCTO_EDITADO", "producto", sku, resumen(antes), resumen(despues), null, null);
        // Un cambio del punto de pedido puede crear o reabrir alertas.
        for (Almacen alm : almacenRepo.findByEstadoOrderByIdAsc("ACTIVO")) {
            alertas.evaluar(sku, alm.getId());
        }
        return despues;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> categorias() {
        return categoriaRepo.findAllByOrderByNombreAsc().stream()
                .map(c -> Mapas.m("id", c.getId(), "nombre", c.getNombre(), "descripcion", c.getDescripcion())).toList();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> unidades() {
        return unidadRepo.findAllByOrderByNombreAsc().stream()
                .map(u -> Mapas.m("id", u.getId(), "nombre", u.getNombre(), "abreviatura", u.getAbreviatura())).toList();
    }

    @Transactional
    public Map<String, Object> crearCategoria(String nombre, String descripcion, String usuario) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.PRODUCTOS_ESCRIBIR);
        String n = textoObligatorio(nombre, "El nombre de la categoría", 100);
        if (categoriaRepo.existsByNombreIgnoreCase(n)) {
            throw new ConflictoException("CATEGORIA_DUPLICADA", "Ya existe la categoría " + n + ".");
        }
        Categoria c = categoriaRepo.save(Categoria.builder().nombre(n).descripcion(blankNull(descripcion)).build());
        bitacora.registrar(usuario, "CATEGORIA_CREADA", "categoria", String.valueOf(c.getId()), n);
        return Mapas.m("id", c.getId(), "nombre", n);
    }

    @Transactional
    public Map<String, Object> crearUnidad(String nombre, String abreviatura, String usuario) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.PRODUCTOS_ESCRIBIR);
        String n = textoObligatorio(nombre, "El nombre de la unidad", 50);
        String a = textoObligatorio(abreviatura, "La abreviatura", 10);
        if (unidadRepo.existsByNombreIgnoreCase(n)) {
            throw new ConflictoException("UNIDAD_DUPLICADA", "Ya existe la unidad " + n + ".");
        }
        UnidadMedida u = unidadRepo.save(UnidadMedida.builder().nombre(n).abreviatura(a).build());
        bitacora.registrar(usuario, "UNIDAD_CREADA", "unidad_medida", String.valueOf(u.getId()), n);
        return Mapas.m("id", u.getId(), "nombre", n, "abreviatura", a);
    }

    // ---- validaciones ----

    private static String resumen(Map<String, Object> p) {
        return "nombre=" + p.get("nombre") + ", categoria=" + p.get("categoria") + ", unidad=" + p.get("unidad")
                + ", puntoPedido=" + (p.get("puntoPedido") instanceof BigDecimal b ? b.stripTrailingZeros().toPlainString() : p.get("puntoPedido"))
                + ", estado=" + p.get("estado");
    }

    public static String normalizarCodigo(String sku) {
        if (sku == null || sku.isBlank()) throw new NegocioException("VALIDACION", "El código del producto es obligatorio.");
        String c = sku.trim().toUpperCase();
        if (!c.matches("[A-Z0-9][A-Z0-9._-]{1,19}")) {
            throw new NegocioException("VALIDACION",
                    "El código debe tener 2 a 20 caracteres: letras, números, punto, guion o guion bajo.");
        }
        return c;
    }

    private void validarComun(ProductoRequestDTO req) {
        if (req.nombre() == null || req.nombre().isBlank()) {
            throw new NegocioException("VALIDACION", "El nombre del producto es obligatorio.");
        }
        if (req.nombre().trim().length() > 150) throw new NegocioException("VALIDACION", "El nombre no puede superar 150 caracteres.");
        if (req.idCategoria() == null) throw new NegocioException("VALIDACION", "Debe seleccionar una categoría.");
        if (req.idUnidad() == null) throw new NegocioException("VALIDACION", "Debe seleccionar una unidad de medida.");
        if (!categoriaRepo.existsById(req.idCategoria())) {
            throw new NegocioException("VALIDACION", "La categoría seleccionada no existe.");
        }
        if (!unidadRepo.existsById(req.idUnidad())) {
            throw new NegocioException("VALIDACION", "La unidad de medida seleccionada no existe.");
        }
        if (req.puntoPedido() != null && req.puntoPedido().signum() < 0) {
            throw new NegocioException("VALIDACION", "El punto de reposición no puede ser negativo.");
        }
        if (req.descripcion() != null && req.descripcion().length() > 500) {
            throw new NegocioException("VALIDACION", "La descripción no puede superar 500 caracteres.");
        }
    }

    static String textoObligatorio(String v, String campo, int max) {
        if (v == null || v.isBlank()) throw new NegocioException("VALIDACION", campo + " es obligatorio.");
        String t = v.trim();
        if (t.length() > max) throw new NegocioException("VALIDACION", campo + " no puede superar " + max + " caracteres.");
        return t;
    }

    static String blankNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
