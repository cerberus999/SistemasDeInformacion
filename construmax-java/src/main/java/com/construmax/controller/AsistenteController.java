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
    @Operation(summary = "Consulta existencia o reposición. Usa IA si está configurada; fallback local ante falla.")
    public ResponseEntity<AsistenteResponseDTO> consultar(@Valid @RequestBody AsistenteRequestDTO req) {
        return ResponseEntity.ok(service.consultar(req));
    }
}
