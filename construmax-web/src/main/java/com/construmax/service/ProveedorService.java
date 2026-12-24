package com.construmax.service;

import com.construmax.dto.ProveedorRequestDTO;
import com.construmax.exception.ConflictoException;
import com.construmax.exception.NegocioException;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.construmax.domain.*;
import com.construmax.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Proveedores, sus condiciones comerciales y los productos que suministran. */
@Service
public class ProveedorService {

    private final ProveedorRepository proveedorRepo;
    private final ProductoProveedorRepository productoProveedorRepo;
    private final ProductoRepository productoRepo;
    private final BitacoraService bitacora;

    public ProveedorService(ProveedorRepository proveedorRepo, ProductoProveedorRepository productoProveedorRepo,
                            ProductoRepository productoRepo, BitacoraService bitacora) {
        this.proveedorRepo = proveedorRepo;
        this.productoProveedorRepo = productoProveedorRepo;
        this.productoRepo = productoRepo;
        this.bitacora = bitacora;
    }

    /** Fila de la API para un proveedor, con los datos que faltan. */
    static Map<String, Object> fila(Proveedor p) {
        Map<String, Object> r = Mapas.m("id", p.getId(), "razonSocial", p.getRazonSocial(), "documentoFiscal", p.getDocumentoFiscal(),
                "contacto", p.getContacto(), "telefono", p.getTelefono(), "email", p.getEmail(), "direccion", p.getDireccion(),
                "condicionesPago", p.getCondicionesPago(), "condicionesSuministro", p.getCondicionesSuministro(), "estado", p.getEstado());
        List<String> falta = datosFaltantes(r);
        r.put("datosFaltantes", falta);
        r.put("datosCompletos", falta.isEmpty());
        return r;
    }

    /** Datos importantes que faltan. Un contacto puede ser persona, teléfono o email. */
    public static List<String> datosFaltantes(Map<String, Object> p) {
        List<String> f = new ArrayList<>();
        if (vacio(p.get("documentoFiscal"))) f.add("Documento fiscal (RUC/NIT)");
        if (vacio(p.get("contacto")) && vacio(p.get("telefono")) && vacio(p.get("email"))) f.add("Contacto (persona, teléfono o email)");
        if (vacio(p.get("condicionesPago"))) f.add("Condiciones de pago");
        if (vacio(p.get("condicionesSuministro"))) f.add("Condiciones de suministro");
        return f;
    }

    private static boolean vacio(Object o) { return o == null || o.toString().isBlank(); }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listar(String q, String estado) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.PROVEEDORES_VER);
        String filtro = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase() + "%";
        String est = estado == null || estado.isBlank() ? null : estado.trim().toUpperCase();
        return proveedorRepo.buscar(filtro, est).stream().map(ProveedorService::fila).toList();
    }

    /** Estado y completitud de cada proveedor, sin datos de contacto ni condiciones (para los indicadores del panel). */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> resumenParaPanel() {
        return proveedorRepo.findAll().stream().map(ProveedorService::fila)
                .map(p -> Mapas.m("estado", p.get("estado"), "datosCompletos", p.get("datosCompletos"))).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> obtener(int id) {
        Proveedor p = entidad(id);
        Map<String, Object> r = fila(p);
        r.put("productos", productoProveedorRepo.deProveedor(id).stream()
                .map(pp -> Mapas.m("sku", pp.getProducto().getSku(), "nombre", pp.getProducto().getNombre(), "precioUnitario", pp.getPrecioUnitario(),
                        "plazoDias", pp.getPlazoDias(), "cantidadMinima", pp.getCantidadMinima(), "observaciones", pp.getObservaciones())).toList());
        return r;
    }

    private Proveedor entidad(int id) {
        return proveedorRepo.findById(id).orElseThrow(() -> new EntityNotFoundException("Proveedor no encontrado: " + id));
    }

    @Transactional
    public Map<String, Object> crear(ProveedorRequestDTO req, String usuario) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.PROVEEDORES_ESCRIBIR);
        validar(req);
        if (proveedorRepo.existsByRazonSocialIgnoreCase(req.razonSocial().trim())) {
            throw new ConflictoException("PROVEEDOR_DUPLICADO", "Ya existe un proveedor con la razón social " + req.razonSocial().trim() + ".");
        }
        validarDocumentoUnico(req.documentoFiscal(), null);
        Proveedor p = new Proveedor();
        p.setEstado("ACTIVO");
        copiar(req, p);
        p = proveedorRepo.saveAndFlush(p);
        bitacora.registrar(usuario, "PROVEEDOR_CREADO", "proveedor", String.valueOf(p.getId()), p.getRazonSocial());
        return obtener(p.getId());
    }

    @Transactional
    public Map<String, Object> editar(int id, ProveedorRequestDTO req, String usuario) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.PROVEEDORES_ESCRIBIR);
        Map<String, Object> antes = obtener(id);
        validar(req);
        validarDocumentoUnico(req.documentoFiscal(), id);
        if (proveedorRepo.existsByRazonSocialIgnoreCaseAndIdNot(req.razonSocial().trim(), id)) {
            throw new ConflictoException("PROVEEDOR_DUPLICADO", "Ya existe otro proveedor con esa razón social.");
        }
        String estado = req.estado() == null || req.estado().isBlank() ? "ACTIVO" : req.estado().trim().toUpperCase();
        if (!estado.equals("ACTIVO") && !estado.equals("INACTIVO")) {
            throw new NegocioException("VALIDACION", "El estado debe ser ACTIVO o INACTIVO.");
        }
        Proveedor p = entidad(id);
        copiar(req, p);
        p.setEstado(estado);
        proveedorRepo.saveAndFlush(p);
        Map<String, Object> despues = obtener(id);
        bitacora.registrarCambio(usuario, "PROVEEDOR_EDITADO", "proveedor", String.valueOf(id), resumen(antes), resumen(despues), null, null);
        return despues;
    }

    private static void copiar(ProveedorRequestDTO r, Proveedor p) {
        p.setRazonSocial(r.razonSocial().trim());
        p.setDocumentoFiscal(nn(r.documentoFiscal()));
        p.setContacto(nn(r.contacto()));
        p.setTelefono(nn(r.telefono()));
        p.setEmail(nn(r.email()));
        p.setDireccion(nn(r.direccion()));
        p.setCondicionesPago(nn(r.condicionesPago()));
        p.setCondicionesSuministro(nn(r.condicionesSuministro()));
    }

    private static String resumen(Map<String, Object> p) {
        return "razonSocial=" + p.get("razonSocial") + ", documentoFiscal=" + p.get("documentoFiscal") + ", contacto=" + p.get("contacto")
                + ", condicionesPago=" + p.get("condicionesPago") + ", condicionesSuministro=" + p.get("condicionesSuministro")
                + ", estado=" + p.get("estado");
    }

    /** Relaciona (o actualiza) un producto con el proveedor y sus condiciones de compra (A2 RF-04). */
    @Transactional
    public Map<String, Object> vincularProducto(int idProveedor, String sku, BigDecimal precio, Integer plazo,
                                                BigDecimal cantidadMinima, String observaciones, String usuario) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.PROVEEDORES_ESCRIBIR);
        Proveedor prov = entidad(idProveedor);
        Producto prod = productoRepo.findById(sku).orElseThrow(() -> new EntityNotFoundException("Producto no encontrado: " + sku));
        if (precio != null && precio.signum() <= 0) throw new NegocioException("VALIDACION", "El precio unitario debe ser mayor que cero.");
        if (plazo != null && plazo <= 0) throw new NegocioException("VALIDACION", "El plazo de entrega debe ser mayor que cero.");
        if (cantidadMinima != null && cantidadMinima.signum() <= 0) throw new NegocioException("VALIDACION", "La cantidad mínima debe ser mayor que cero.");
        ProductoProveedorId pk = new ProductoProveedorId(sku, idProveedor);
        ProductoProveedor pp = productoProveedorRepo.findById(pk)
                .orElseGet(() -> ProductoProveedor.builder().id(pk).producto(prod).proveedor(prov).build());
        pp.setPrecioUnitario(precio);
        pp.setPlazoDias(plazo);
        pp.setCantidadMinima(cantidadMinima);
        pp.setObservaciones(nn(observaciones));
        productoProveedorRepo.saveAndFlush(pp);
        bitacora.registrar(usuario, "PROVEEDOR_PRODUCTO_VINCULADO", "proveedor", String.valueOf(idProveedor),
                sku + " precio=" + precio + " plazo=" + plazo);
        return obtener(idProveedor);
    }

    @Transactional
    public Map<String, Object> desvincularProducto(int idProveedor, String sku, String usuario) {
        com.construmax.security.ContextoSeguridad.exigir(com.construmax.security.Permisos.PROVEEDORES_ESCRIBIR);
        entidad(idProveedor);
        ProductoProveedorId pk = new ProductoProveedorId(sku, idProveedor);
        if (!productoProveedorRepo.existsById(pk)) throw new EntityNotFoundException("El proveedor no suministra el producto " + sku);
        productoProveedorRepo.deleteById(pk);
        productoProveedorRepo.flush();
        bitacora.registrar(usuario, "PROVEEDOR_PRODUCTO_DESVINCULADO", "proveedor", String.valueOf(idProveedor), sku);
        return obtener(idProveedor);
    }

    private void validar(ProveedorRequestDTO r) {
        if (r.razonSocial() == null || r.razonSocial().isBlank()) throw new NegocioException("VALIDACION", "La razón social es obligatoria.");
        // A2 RF-03: al guardar un proveedor se exige identificador y datos de contacto.
        if (r.documentoFiscal() == null || r.documentoFiscal().isBlank()) {
            throw new NegocioException("VALIDACION", "El identificador del proveedor (documento fiscal RUC/NIT) es obligatorio.");
        }
        if (vacio(r.contacto()) && vacio(r.telefono()) && vacio(r.email())) {
            throw new NegocioException("VALIDACION", "Indique al menos un dato de contacto (persona, teléfono o email).");
        }
        limite(r.razonSocial(), 200, "La razón social");
        limite(r.documentoFiscal(), 30, "El documento fiscal");
        limite(r.contacto(), 100, "El contacto");
        limite(r.telefono(), 30, "El teléfono");
        limite(r.email(), 120, "El email");
        limite(r.direccion(), 200, "La dirección");
        limite(r.condicionesPago(), 200, "Las condiciones de pago");
        limite(r.condicionesSuministro(), 300, "Las condiciones de suministro");
        if (r.email() != null && !r.email().isBlank() && !r.email().trim().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new NegocioException("VALIDACION", "El email no tiene un formato válido.");
        }
        if (r.telefono() != null && !r.telefono().isBlank() && !r.telefono().trim().matches("[0-9+()\\-\\s]{5,30}")) {
            throw new NegocioException("VALIDACION", "El teléfono solo admite números, espacios, +, - y paréntesis (mínimo 5 caracteres).");
        }
    }

    private void validarDocumentoUnico(String doc, Integer idActual) {
        if (doc == null || doc.isBlank()) return;
        boolean existe = idActual == null ? proveedorRepo.existsByDocumentoFiscalIgnoreCase(doc.trim())
                : proveedorRepo.existsByDocumentoFiscalIgnoreCaseAndIdNot(doc.trim(), idActual);
        if (existe) throw new ConflictoException("DOCUMENTO_DUPLICADO", "Ya existe un proveedor con el documento fiscal " + doc.trim() + ".");
    }

    private static void limite(String v, int max, String campo) {
        if (v != null && v.trim().length() > max) throw new NegocioException("VALIDACION", campo + " no puede superar " + max + " caracteres.");
    }

    private static String nn(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
