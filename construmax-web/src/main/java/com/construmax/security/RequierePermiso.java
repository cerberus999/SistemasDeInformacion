package com.construmax.security;

import java.lang.annotation.*;

/** Exige que el usuario autenticado tenga el permiso indicado (ver {@link Permisos}). */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequierePermiso {
    String value();
}
