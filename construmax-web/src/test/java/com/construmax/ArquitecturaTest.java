package com.construmax;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Component;

/**
 * Reglas de capas (A4 §3.2–3.4, dependencia D7): los servicios, controladores y componentes de seguridad
 * no ejecutan SQL directo; acceden a los datos solo por repositorios Spring Data. Los controladores no usan
 * repositorios: delegan en servicios.
 */
class ArquitecturaTest {

    private static final Set<String> PROHIBIDOS = Set.of(
            "org.springframework.jdbc.core.JdbcTemplate", "org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate",
            "javax.sql.DataSource", "java.sql.Connection", "jakarta.persistence.EntityManager");

    private static List<Class<?>> componentes(String paquete) throws ClassNotFoundException {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Component.class));
        List<Class<?>> r = new ArrayList<>();
        for (BeanDefinition bd : scanner.findCandidateComponents(paquete)) r.add(Class.forName(bd.getBeanClassName()));
        return r;
    }

    @Test
    void ARQ01_ningunServicioControladorNiSeguridadUsaSqlDirecto() throws Exception {
        List<String> violaciones = new ArrayList<>();
        for (String paquete : List.of("com.construmax.service", "com.construmax.controller", "com.construmax.security")) {
            List<Class<?>> clases = componentes(paquete);
            assertFalse(clases.isEmpty(), "Sin componentes en " + paquete);
            for (Class<?> c : clases) {
                for (Field f : c.getDeclaredFields()) {
                    if (PROHIBIDOS.contains(f.getType().getName())) violaciones.add(c.getSimpleName() + "." + f.getName() + " : " + f.getType().getSimpleName());
                }
            }
        }
        assertTrue(violaciones.isEmpty(), "Acceso a datos sin repositorio: " + violaciones);
    }

    @Test
    void ARQ02_losControladoresNoUsanRepositoriosSinoServicios() throws Exception {
        List<String> violaciones = new ArrayList<>();
        for (Class<?> c : componentes("com.construmax.controller")) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType().getName().startsWith("com.construmax.repository.")) violaciones.add(c.getSimpleName() + "." + f.getName());
            }
        }
        assertTrue(violaciones.isEmpty(), "Controladores con repositorios: " + violaciones);
    }

    @Test
    void ARQ03_todosLosRepositoriosSonInterfacesSpringData() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(org.springframework.beans.factory.annotation.AnnotatedBeanDefinition bd) {
                return bd.getMetadata().isInterface();
            }
        };
        scanner.addIncludeFilter((m, f) -> true);
        int n = 0;
        for (BeanDefinition bd : scanner.findCandidateComponents("com.construmax.repository")) {
            Class<?> c = Class.forName(bd.getBeanClassName());
            assertTrue(org.springframework.data.repository.Repository.class.isAssignableFrom(c), c.getSimpleName() + " no es un repositorio Spring Data");
            n++;
        }
        assertTrue(n >= 20, "Se esperaban los repositorios de todas las entidades, hay " + n);
    }
}
