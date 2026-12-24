package com.construmax.controller;

import com.construmax.dto.AsistenteRequestDTO;
import com.construmax.dto.AsistenteResponseDTO;
import com.construmax.exception.SinPermisoException;
import com.construmax.security.AuthInterceptor;
import com.construmax.security.Permisos;
import com.construmax.security.UsuarioAutenticado;
import com.construmax.service.AsistenteService;
import com.construmax.service.BitacoraService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Asistente híbrido A5 (contrato §3.1): Pantalla -> AsistenteRequestDTO -> AsistenteService -> AsistenteResponseDTO.
 * EXISTENCIA está disponible para todo usuario autenticado; REPOSICION exige el permiso de ver reposiciones.
 */
@RestController
@RequestMapping("/api/asistente")
@Tag(name = "Asistente", description = "Asistente de inventario con IA real y respaldo local (A5)")
public class AsistenteController {
    private final AsistenteService service;
    private final BitacoraService bitacora;

    private final com.construmax.service.AsistenteConsultaService consultas;

    public AsistenteController(AsistenteService service, BitacoraService bitacora, com.construmax.service.AsistenteConsultaService consultas) {
        this.consultas = consultas;
        this.service = service;
        this.bitacora = bitacora;
    }

    @PostMapping("/consultar")
    @Operation(summary = "Consulta existencia o reposición. Usa IA si está configurada; fallback local ante falla.")
    public ResponseEntity<AsistenteResponseDTO> consultar(@Valid @RequestBody AsistenteRequestDTO req,
            @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado usuario) {
        String tipo = req.getTipoConsulta() == null ? "" : req.getTipoConsulta().trim().toUpperCase();
        if (tipo.equals("REPOSICION") && !usuario.puede(Permisos.REPOSICIONES_VER)) {
            throw new SinPermisoException("Su rol (" + usuario.rol() + ") no tiene permiso para consultar reposiciones.");
        }
        AsistenteResponseDTO r = service.consultar(req);
        bitacora.registrar(usuario.username(), "ASISTENTE_CONSULTA", "asistente", req.getSku() + "@" + req.getAlmacenId(),
                "tipo=" + tipo + ", modo=" + r.getModo() + ", snapshot=" + r.getSnapshotId());
        return ResponseEntity.ok(r);
    }

    /** Preguntas en lenguaje natural sobre la tienda y el sistema (intérprete local sobre PostgreSQL). */
    @PostMapping("/preguntar")
    @Operation(summary = "Consulta en lenguaje natural (A4 responderConsulta): saldo, punto de pedido, alerta o movimientos de un producto, con fuente y corte; pide aclaración o deriva.")
    public ResponseEntity<java.util.Map<String, Object>> preguntar(@Valid @RequestBody PreguntaDTO req,
            @RequestAttribute(AuthInterceptor.ATTR) UsuarioAutenticado usuario) {
        java.util.Map<String, Object> r = consultas.preguntar(req.pregunta(), usuario);
        bitacora.registrar(usuario.username(), "ASISTENTE_PREGUNTA", "asistente", r.get("intencion") + "/" + r.get("resultado"),
                "pregunta=" + (req.pregunta().length() > 120 ? req.pregunta().substring(0, 120) : req.pregunta()));
        return ResponseEntity.ok(r);
    }

    public record PreguntaDTO(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 500) String pregunta) { }
}
