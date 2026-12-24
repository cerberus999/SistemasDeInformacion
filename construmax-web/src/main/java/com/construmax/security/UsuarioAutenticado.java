package com.construmax.security;

import java.util.Set;

public record UsuarioAutenticado(int id, String username, String nombre, String rol) {
    public Set<String> permisos() { return Permisos.deRol(rol); }
    public boolean puede(String permiso) { return permisos().contains(permiso); }
}
