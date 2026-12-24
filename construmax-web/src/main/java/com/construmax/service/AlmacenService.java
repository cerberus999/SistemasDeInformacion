package com.construmax.service;

import com.construmax.dto.AlmacenDTO;
import com.construmax.repository.AlmacenRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consulta de almacenes (solo lectura). */
@Service
public class AlmacenService {

    private final AlmacenRepository almacenRepo;

    public AlmacenService(AlmacenRepository almacenRepo) {
        this.almacenRepo = almacenRepo;
    }

    /** Lista los almacenes; si {@code estado} viene informado, filtra por ese estado. */
    @Transactional(readOnly = true)
    public List<AlmacenDTO> listar(String estado) {
        return almacenRepo.findAllByOrderByIdAsc().stream()
                .filter(a -> estado == null || estado.isBlank() || a.getEstado().equalsIgnoreCase(estado))
                .map(a -> AlmacenDTO.builder().id(a.getId()).descripcion(a.getDescripcion()).estado(a.getEstado()).build())
                .toList();
    }
}
