package com.construmax.dto;

public record ProveedorRequestDTO(String razonSocial, String documentoFiscal, String contacto, String telefono,
                                  String email, String direccion, String condicionesPago,
                                  String condicionesSuministro, String estado) { }
