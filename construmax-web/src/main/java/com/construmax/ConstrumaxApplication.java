package com.construmax;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Punto de entrada de la aplicación. Requiere las variables de entorno DB_URL, DB_USER
 * y DB_PASSWORD.
 */
@SpringBootApplication
public class ConstrumaxApplication {

    public static void main(String[] args) {
        SpringApplication.run(ConstrumaxApplication.class, args);
    }
}
