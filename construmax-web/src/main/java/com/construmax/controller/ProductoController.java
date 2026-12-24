package com.construmax.controller;

import com.construmax.dto.ProductoRequestDTO;
import com.construmax.dto.ProductoResumenDTO;
import com.construmax.security.AuthInterceptor;
import com.construmax.security.Permisos;
import com.construmax.security.RequierePermiso;
import com.construmax.security.UsuarioAutenticado;
import com.construmax.service.ProductoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@Tag(name = "Productos", description = "Catálogo de productos, categorías y unidades de medida")
public class ProductoController {

    private final ProductoService service;

    public ProductoController(ProductoService service) {
        this.service = service;
    }

    @GetMapping("/productos")
    @Operation(summary = "Listar productos (filtros: q, estado, idCategoria)")
    public List<Map<String, Object>> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String estado,
                                            @RequestParam(required = false) Integer idCategoria) {
        return service.listar(q, estado, idCategoria);
    }

    @GetMapping("/productos/resumen")
    public List<ProductoResumenDTO> resumen() {
        return service.listarActivos();
    }

    @GetMapping("/productos/{sku}")
    public Map<String, Object> obtener(@PathVariable String sku) {
        return service.obtener(sku.toUpperCase());
    }

    @PostMapping("/productos")
    @ResponseStatus(HttpStatus.CREATED)
    @RequierePermiso(Permisos.PRODUCTOS_ESCRIBIR)
    public Map<String, Object> crear(@RequestBody ProductoRequestDTO req, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.crear(req, u.username());
    }

    @PutMapping("/productos/{sku}")
    @RequierePermiso(Permisos.PRODUCTOS_ESCRIBIR)
    public Map<String, Object> editar(@PathVariable String sku, @RequestBody ProductoRequestDTO req,
                                      @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.editar(sku.toUpperCase(), req, u.username());
    }

    @GetMapping("/categorias")
    public List<Map<String, Object>> categorias() {
        return service.categorias();
    }

    @PostMapping("/categorias")
    @ResponseStatus(HttpStatus.CREATED)
    @RequierePermiso(Permisos.PRODUCTOS_ESCRIBIR)
    public Map<String, Object> crearCategoria(@RequestBody Map<String, String> b, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.crearCategoria(b.get("nombre"), b.get("descripcion"), u.username());
    }

    @GetMapping("/unidades")
    public List<Map<String, Object>> unidades() {
        return service.unidades();
    }

    @PostMapping("/unidades")
    @ResponseStatus(HttpStatus.CREATED)
    @RequierePermiso(Permisos.PRODUCTOS_ESCRIBIR)
    public Map<String, Object> crearUnidad(@RequestBody Map<String, String> b, @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado u) {
        return service.crearUnidad(b.get("nombre"), b.get("abreviatura"), u.username());
    }
}
