//! Cliente gráfico de CONSTRUMAX para la API Java.
//!
//! Variable de entorno opcional: `CONSTRUMAX_API` (por defecto `http://localhost:8080`).

mod api;
mod app;
mod gestion;
mod sim_ui;
mod simulacion;
mod validation;

fn main() -> eframe::Result {
    let base = std::env::var("CONSTRUMAX_API").unwrap_or_else(|_| "http://localhost:8080".into());
    let opciones = eframe::NativeOptions {
        viewport: eframe::egui::ViewportBuilder::default()
            .with_title("CONSTRUMAX · Inventario")
            .with_inner_size([900.0, 720.0])
            .with_min_inner_size([640.0, 480.0]),
        ..Default::default()
    };
    eframe::run_native("CONSTRUMAX", opciones, Box::new(move |_cc| Ok(Box::new(app::App::nueva(&base)))))
}
