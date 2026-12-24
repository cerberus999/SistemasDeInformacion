package com.construmax.service;

import com.construmax.domain.Proveedor;
import com.construmax.dto.OperacionDTO;
import com.construmax.dto.ProveedorDTO;
import com.construmax.dto.ProveedorRequestDTO;
import com.construmax.exception.ConflictoException;
import com.construmax.repository.ProveedorRepository;
import jakarta.persistence.EntityNotFoundException;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Maestro de proveedores (RF-02). La razón social no se repite (PROVEEDOR_DUPLICADO). Un proveedor
 * con órdenes de compra no se borra: se desactiva (PROVEEDOR_CON_REFERENCIAS).
 */
@Service
public class ProveedorService {

    private final ProveedorRepository repo;

    public ProveedorService(ProveedorRepository repo) {
        this.repo = repo;
    }

    @Transactional(readOnly = true)
    public List<ProveedorDTO> listar() {
        return repo.findAllByOrderByIdAsc().stream().map(ProveedorService::aDto).toList();
    }

    @Transactional(readOnly = true)
    public ProveedorDTO obtener(Integer id) {
        return aDto(buscar(id));
    }

    @Transactional
    public ProveedorDTO crear(ProveedorRequestDTO req) {
        validarUnico(req.getRazonSocial(), null);
        Proveedor p = Proveedor.builder().razonSocial(req.getRazonSocial().trim())
                .contacto(vacioANull(req.getContacto())).estado("ACTIVO").build();
        return aDto(repo.save(p));
    }

    @Transactional
    public ProveedorDTO actualizar(Integer id, ProveedorRequestDTO req) {
        Proveedor p = buscar(id);
        validarUnico(req.getRazonSocial(), id);
        p.setRazonSocial(req.getRazonSocial().trim());
        p.setContacto(vacioANull(req.getContacto()));
        return aDto(repo.save(p));
    }

    @Transactional
    public ProveedorDTO cambiarEstado(Integer id, String estado) {
        Proveedor p = buscar(id);
        p.setEstado(estado);
        return aDto(repo.save(p));
    }

    @Transactional
    public OperacionDTO eliminar(Integer id) {
        Proveedor p = buscar(id);
        long ordenes = repo.contarOrdenes(id);
        if (ordenes > 0) {
            throw new ConflictoException("PROVEEDOR_CON_REFERENCIAS",
                    "El proveedor " + id + " tiene " + ordenes + " órdenes de compra. No se borra; desactívelo.");
        }
        repo.delete(p);
        return new OperacionDTO("ELIMINADO", "Proveedor " + id + " eliminado (no tenía órdenes).");
    }

    private void validarUnico(String razon, Integer excluir) {
        if (repo.existeRazonSocial(razon, excluir)) {
            throw new ConflictoException("PROVEEDOR_DUPLICADO", "Ya existe un proveedor con la razón social '" + razon.trim() + "'.");
        }
    }

    private Proveedor buscar(Integer id) {
        return repo.findById(id).orElseThrow(() -> new EntityNotFoundException("Proveedor no encontrado: " + id));
    }

    private static String vacioANull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    static ProveedorDTO aDto(Proveedor p) {
        return ProveedorDTO.builder().id(p.getId()).razonSocial(p.getRazonSocial())
                .contacto(p.getContacto()).estado(p.getEstado()).build();
    }
}
