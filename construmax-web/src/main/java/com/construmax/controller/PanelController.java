package com.construmax.controller;

import com.construmax.security.Permisos;
import com.construmax.security.RequierePermiso;
import com.construmax.service.BitacoraService;
import com.construmax.service.DashboardService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@Tag(name = "Panel y bitácora")
public class PanelController {

    private final DashboardService dashboard;
    private final BitacoraService bitacora;

    public PanelController(DashboardService dashboard, BitacoraService bitacora) {
        this.dashboard = dashboard;
        this.bitacora = bitacora;
    }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        return dashboard.resumen();
    }

    @GetMapping("/bitacora")
    @RequierePermiso(Permisos.BITACORA_VER)
    public List<Map<String, Object>> bitacora(@RequestParam(required = false) String usuario, @RequestParam(required = false) String accion,
                                              @RequestParam(required = false) String entidad, @RequestParam(required = false) String entidadId,
                                              @RequestParam(defaultValue = "100") int limite) {
        return bitacora.listar(usuario, accion, entidad, entidadId, limite);
    }
}
