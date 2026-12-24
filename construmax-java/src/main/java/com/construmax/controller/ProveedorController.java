package com.construmax.controller;

import com.construmax.dto.EstadoRequestDTO;
import com.construmax.dto.OperacionDTO;
import com.construmax.dto.ProveedorDTO;
import com.construmax.dto.ProveedorRequestDTO;
import com.construmax.service.ProveedorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** ABM de proveedores (RF-02). */
@RestController
@RequestMapping("/api/proveedores")
@Tag(name = "Proveedores", description = "Alta, consulta, modificación, desactivación y baja de proveedores")
public class ProveedorController {
    private final ProveedorService service;

    public ProveedorController(ProveedorService service) {
        this.service = service;
    }

    @GetMapping
    public List<ProveedorDTO> listar() { return service.listar(); }

    @GetMapping("/{id}")
    public ProveedorDTO obtener(@PathVariable Integer id) { return service.obtener(id); }

    @PostMapping
    @Operation(summary = "Alta de proveedor. 409 PROVEEDOR_DUPLICADO si la razón social existe")
    public ResponseEntity<ProveedorDTO> crear(@Valid @RequestBody ProveedorRequestDTO req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.crear(req));
    }

    @PutMapping("/{id}")
    public ProveedorDTO actualizar(@PathVariable Integer id, @Valid @RequestBody ProveedorRequestDTO req) {
        return service.actualizar(id, req);
    }

    @PatchMapping("/{id}/estado")
    public ProveedorDTO cambiarEstado(@PathVariable Integer id, @Valid @RequestBody EstadoRequestDTO req) {
        return service.cambiarEstado(id, req.getEstado());
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Baja física solo sin órdenes. 409 PROVEEDOR_CON_REFERENCIAS en otro caso")
    public OperacionDTO eliminar(@PathVariable Integer id) { return service.eliminar(id); }
}
