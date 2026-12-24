package com.construmax.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Metadatos de la API publicada en /v3/api-docs y /swagger-ui.html. */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI construmaxOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("CONSTRUMAX API")
                        .description("""
                                API REST del sistema de información CONSTRUMAX.
                                Gestiona recepción de mercadería, movimientos de inventario
                                y sugerencias de reposición.
                                Referencia: Dossier A4 §4.2 – 4.3.
                                """)
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("Equipo CONSTRUMAX")
                                .email("construmax@upds.edu.bo"))
                        .license(new License()
                                .name("MIT")
                                .url("https://opensource.org/licenses/MIT")));
    }
}
