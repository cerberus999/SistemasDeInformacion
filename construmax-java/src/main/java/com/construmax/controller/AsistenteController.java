package com.construmax.controller;

import com.construmax.dto.AsistenteRequestDTO;
import com.construmax.dto.AsistenteResponseDTO;
import com.construmax.service.AsistenteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/asistente")
@Tag(name = "Asistente", description = "Asistente de inventario con IA real y respaldo local (A5)")
public class AsistenteController {
    private final AsistenteService service;
    public AsistenteController(AsistenteService service) { this.service = service; }

    @PostMapping("/consultar")
    @Operation(summary = "Consulta existencia o reposición (cabecera X-Rol obligatoria). Usa IA si está configurada; respaldo local ante falla. 403 ACCESO_DENEGADO si el rol no tiene permiso.")
    public ResponseEntity<AsistenteResponseDTO> consultar(
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Rol", required = false) String rol,
            @Valid @RequestBody AsistenteRequestDTO req) {
        // Autorización antes de leer datos: un rol sin permiso no recibe cifras (caso I07).
        com.construmax.service.PermisoAsistente.verificar(rol, req.getTipoConsulta());
        return ResponseEntity.ok(service.consultar(req));
    }
}
