//! Pestañas de la simulación: compras de clientes, pedido de reposición y alertas.
//!
//! Las funciones dibujan y devuelven una [`Accion`] cuando hace falta algo que ya no es
//! solo interfaz (llamar a la API o cambiar de pestaña). Lo resuelve `app.rs`.

use eframe::egui::{self, Color32, RichText};

use crate::api::ReposicionResp;
use crate::simulacion::{EstadoAlerta, EstadoPedido, Simulacion};
use crate::validation as v;

const VERDE: Color32 = Color32::from_rgb(46, 160, 67);
const AMBAR: Color32 = Color32::from_rgb(210, 153, 34);
const ROJO: Color32 = Color32::from_rgb(235, 87, 80);

pub enum Accion {
    /// Volver a leer el saldo de la API (reinicia la simulación).
    Recargar,
    /// Pedir al servidor la cantidad sugerida de reposición.
    Sugerir { sku: String, fisico: f64, comprometidos: f64, en_camino: f64 },
    /// Abrir la pestaña de pedido con el producto de una alerta.
    IrAPedido,
}

#[derive(Default)]
pub struct Vista {
    pub cargando_stock: bool,
    pub stock_msg: Option<String>,

    c_nombre: String,
    c_doc: String,
    c_sku: Option<String>,
    c_cant: String,
    c_intento: bool,
    c_msg: Option<(bool, String)>,

    p_sku: Option<String>,
    p_cant: String,
    p_prov: String,
    p_ref: String,
    p_intento: bool,
    p_msg: Option<(bool, String)>,

    pub cargando_sug: bool,
    pub sug_msg: Option<String>,
    pub sugerencia: Option<ReposicionResp>,
}

impl Vista {
    /// Elige el producto del pedido (por ejemplo, desde una alerta).
    pub fn elegir_producto_pedido(&mut self, sku: &str) {
        self.p_sku = Some(sku.to_string());
        self.sugerencia = None;
        self.sug_msg = None;
    }
}

fn error_campo(ui: &mut egui::Ui, err: &Result<impl Sized, String>, mostrar: bool) {
    if let (Err(m), true) = (err, mostrar) {
        ui.label(RichText::new(m).color(ROJO));
    }
}

fn texto_item(sim: &Simulacion, sku: &Option<String>) -> String {
    sku.as_deref()
        .and_then(|s| sim.item(s))
        .map(|i| format!("{} · {}", i.sku, i.nombre))
        .unwrap_or_else(|| "Seleccione un producto…".into())
}

fn selector_producto(ui: &mut egui::Ui, id: &str, sim: &Simulacion, sel: &mut Option<String>) -> bool {
    let antes = sel.clone();
    egui::ComboBox::from_id_salt(id).selected_text(texto_item(sim, sel)).width(300.0).show_ui(ui, |ui| {
        for i in &sim.items {
            ui.selectable_value(sel, Some(i.sku.clone()), format!("{} · {}", i.sku, i.nombre));
        }
    });
    *sel != antes
}

fn cabecera_stock(ui: &mut egui::Ui, vista: &mut Vista, sim: &Simulacion) -> Option<Accion> {
    let mut accion = None;
    ui.horizontal(|ui| {
        ui.label(
            RichText::new("Simulación en memoria: parte del saldo real de la API y no escribe en la base.").weak(),
        );
        if ui.add_enabled(!vista.cargando_stock, egui::Button::new("↻ Recargar saldo")).clicked() {
            accion = Some(Accion::Recargar);
        }
        if vista.cargando_stock {
            ui.spinner();
        }
    });
    if let Some(m) = &vista.stock_msg {
        ui.label(RichText::new(m).color(ROJO));
    }
    if sim.items.is_empty() && !vista.cargando_stock && vista.stock_msg.is_none() {
        ui.label(RichText::new("Sin productos cargados.").weak());
    }
    accion
}

fn tabla_stock(ui: &mut egui::Ui, sim: &Simulacion) {
    egui::Grid::new("sim_stock").striped(true).num_columns(6).spacing([16.0, 5.0]).show(ui, |ui| {
        for h in ["SKU", "Producto", "Físico", "Disponible", "Punto de pedido", "Estado"] {
            ui.label(RichText::new(h).weak());
        }
        ui.end_row();
        for i in &sim.items {
            ui.label(&i.sku);
            ui.label(&i.nombre);
            ui.label(v::fmt_milli(i.fisico));
            ui.label(v::fmt_milli(i.disponible()));
            ui.label(v::fmt_milli(i.punto_pedido));
            if i.en_alerta() {
                ui.label(RichText::new("Reponer").color(AMBAR));
            } else {
                ui.label(RichText::new("OK").color(VERDE));
            }
            ui.end_row();
        }
    });
}

// Compras

pub fn ui_compras(ui: &mut egui::Ui, vista: &mut Vista, sim: &mut Simulacion) -> Option<Accion> {
    let accion = cabecera_stock(ui, vista, sim);
    ui.add_space(6.0);
    ui.group(|ui| {
        ui.set_width(ui.available_width());
        ui.heading("Saldo actual");
        tabla_stock(ui, sim);
    });
    ui.add_space(8.0);

    let nombre = v::validar_nombre_cliente(&vista.c_nombre);
    let doc = v::validar_documento(&vista.c_doc);
    let sku_ok: Result<String, String> = match vista.c_sku.as_deref().and_then(|s| sim.item(s)) {
        Some(i) => Ok(i.sku.clone()),
        None => Err("Seleccione un producto.".into()),
    };
    let cantidad = match vista.c_sku.as_deref().and_then(|s| sim.item(s)) {
        Some(i) => v::validar_cantidad_limite(&vista.c_cant, Some(i.disponible().max(0)), ""),
        None => v::validar_cantidad_limite(&vista.c_cant, None, ""),
    };
    let valido = nombre.is_ok() && doc.is_ok() && sku_ok.is_ok() && cantidad.is_ok();

    ui.group(|ui| {
        ui.set_width(ui.available_width());
        ui.heading("Compra de un cliente");
        egui::Grid::new("form_compra").num_columns(2).spacing([12.0, 10.0]).show(ui, |ui| {
            ui.label("Cliente");
            ui.vertical(|ui| {
                ui.add(egui::TextEdit::singleline(&mut vista.c_nombre).char_limit(80).desired_width(300.0).hint_text("Nombre y apellido"));
                error_campo(ui, &nombre, vista.c_intento || !vista.c_nombre.is_empty());
            });
            ui.end_row();

            ui.label("CI o NIT");
            ui.vertical(|ui| {
                let r = ui.add(egui::TextEdit::singleline(&mut vista.c_doc).char_limit(16).desired_width(200.0).hint_text("Ej.: 1234567"));
                if r.changed() {
                    vista.c_doc.retain(|c| c.is_ascii_alphanumeric() || c == '-');
                }
                error_campo(ui, &doc, vista.c_intento || !vista.c_doc.is_empty());
            });
            ui.end_row();

            ui.label("Producto");
            ui.vertical(|ui| {
                selector_producto(ui, "c_sku", sim, &mut vista.c_sku);
                error_campo(ui, &sku_ok, vista.c_intento);
            });
            ui.end_row();

            ui.label("Cantidad");
            ui.vertical(|ui| {
                let r = ui.add(egui::TextEdit::singleline(&mut vista.c_cant).char_limit(13).desired_width(140.0).hint_text("Ej.: 3"));
                if r.changed() {
                    vista.c_cant.retain(|c| c.is_ascii_digit() || c == ',' || c == '.');
                }
                if let Some(i) = vista.c_sku.as_deref().and_then(|s| sim.item(s)) {
                    ui.label(RichText::new(format!("Disponible: {}", v::fmt_milli(i.disponible()))).weak());
                }
                error_campo(ui, &cantidad, vista.c_intento || !vista.c_cant.is_empty());
            });
            ui.end_row();
        });

        ui.add_space(6.0);
        if ui.add_enabled(!sim.items.is_empty(), egui::Button::new("Registrar compra")).clicked() {
            vista.c_intento = true;
            if valido {
                let hora = v::hora_ahora();
                let (n, d, s, c) = (
                    nombre.clone().unwrap_or_default(),
                    doc.clone().unwrap_or_default(),
                    sku_ok.clone().unwrap_or_default(),
                    *cantidad.as_ref().unwrap_or(&0),
                );
                vista.c_msg = Some(match sim.comprar(&n, &d, &s, c, &hora) {
                    Ok(r) => {
                        vista.c_nombre.clear();
                        vista.c_doc.clear();
                        vista.c_cant.clear();
                        vista.c_intento = false;
                        let base = format!("Compra #{} registrada. Disponible: {}.", r.compra_id, v::fmt_milli(r.disponible));
                        if r.alerta_nueva {
                            (false, format!("{base} Se generó una alerta de reposición."))
                        } else {
                            (true, base)
                        }
                    }
                    Err(m) => (false, m),
                });
            } else {
                vista.c_msg = Some((false, "Corrija los campos marcados.".into()));
            }
        }
        if let Some((ok, m)) = &vista.c_msg {
            ui.label(RichText::new(m).color(if *ok { VERDE } else { AMBAR }));
        }
    });

    ui.add_space(8.0);
    ui.group(|ui| {
        ui.set_width(ui.available_width());
        ui.heading("Compras registradas");
        if sim.compras.is_empty() {
            ui.label(RichText::new("Todavía no hay compras.").weak());
        } else {
            egui::Grid::new("hist_compras").striped(true).num_columns(6).spacing([16.0, 5.0]).show(ui, |ui| {
                for h in ["#", "Hora", "Cliente", "CI/NIT", "Producto", "Cantidad"] {
                    ui.label(RichText::new(h).weak());
                }
                ui.end_row();
                for c in sim.compras.iter().rev() {
                    ui.label(c.id.to_string());
                    ui.label(&c.hora);
                    ui.label(&c.cliente);
                    ui.label(&c.documento);
                    ui.label(format!("{} · {}", c.sku, c.nombre));
                    ui.label(v::fmt_milli(c.cantidad));
                    ui.end_row();
                }
            });
        }
    });
    accion
}

// Pedido de reposición

pub fn ui_pedido(ui: &mut egui::Ui, vista: &mut Vista, sim: &mut Simulacion) -> Option<Accion> {
    let mut accion = None;
    ui.label(RichText::new("Pedido al proveedor para reponer un producto. Al recibirlo se suma al saldo simulado.").weak());
    ui.add_space(6.0);

    // Sin producto elegido, tomar el primero con alerta abierta.
    if vista.p_sku.is_none() {
        if let Some(a) = sim.alertas.iter().find(|a| a.abierta()) {
            vista.p_sku = Some(a.sku.clone());
        }
    }

    let item = vista.p_sku.as_deref().and_then(|s| sim.item(s)).cloned();
    let sku_ok: Result<String, String> = item.as_ref().map(|i| i.sku.clone()).ok_or("Seleccione un producto.".to_string());
    let cantidad = if vista.p_cant.trim().is_empty() {
        Err("Ingrese la cantidad.".to_string())
    } else {
        v::parse_cantidad(&vista.p_cant)
    };
    let proveedor = v::validar_texto(&vista.p_prov, "El proveedor", 2, 100);
    let referencia = v::validar_referencia(&vista.p_ref);
    let valido = sku_ok.is_ok() && cantidad.is_ok() && proveedor.is_ok() && referencia.is_ok();

    ui.group(|ui| {
        ui.set_width(ui.available_width());
        ui.heading("Nuevo pedido");
        egui::Grid::new("form_pedido").num_columns(2).spacing([12.0, 10.0]).show(ui, |ui| {
            ui.label("Producto");
            ui.vertical(|ui| {
                if selector_producto(ui, "p_sku", sim, &mut vista.p_sku) {
                    vista.sugerencia = None;
                    vista.sug_msg = None;
                }
                error_campo(ui, &sku_ok, vista.p_intento);
                if let Some(i) = &item {
                    ui.label(
                        RichText::new(format!(
                            "Físico {} · disponible {} · punto de pedido {} · en camino {}",
                            v::fmt_milli(i.fisico),
                            v::fmt_milli(i.disponible()),
                            v::fmt_milli(i.punto_pedido),
                            v::fmt_milli(sim.en_camino(&i.sku)),
                        ))
                        .weak(),
                    );
                }
            });
            ui.end_row();

            ui.label("Cantidad a pedir");
            ui.vertical(|ui| {
                ui.horizontal(|ui| {
                    let r = ui.add(egui::TextEdit::singleline(&mut vista.p_cant).char_limit(13).desired_width(140.0).hint_text("Ej.: 20"));
                    if r.changed() {
                        vista.p_cant.retain(|c| c.is_ascii_digit() || c == ',' || c == '.');
                    }
                    if ui.add_enabled(item.is_some() && !vista.cargando_sug, egui::Button::new("Calcular sugerida")).clicked() {
                        if let Some(i) = &item {
                            accion = Some(Accion::Sugerir {
                                sku: i.sku.clone(),
                                fisico: i.fisico as f64 / 1000.0,
                                comprometidos: i.comprometidos as f64 / 1000.0,
                                en_camino: sim.en_camino(&i.sku) as f64 / 1000.0,
                            });
                        }
                    }
                    if vista.cargando_sug {
                        ui.spinner();
                    }
                });
                error_campo(ui, &cantidad, vista.p_intento || !vista.p_cant.is_empty());
                if let Some(m) = &vista.sug_msg {
                    ui.label(RichText::new(m).color(ROJO));
                }
                if let Some(s) = &vista.sugerencia {
                    let q = s.cantidad_sugerida_q;
                    ui.horizontal(|ui| {
                        let txt = match q {
                            Some(q) if q > 0.0 => format!("Sugerido por el servidor: {}", v::fmt_milli(v::f64_a_milli(q))),
                            _ => format!("El servidor no sugiere reponer ({}).", s.decision.clone().unwrap_or_default()),
                        };
                        ui.label(RichText::new(txt).color(AMBAR));
                        if let Some(q) = q.filter(|q| *q > 0.0) {
                            if ui.small_button("Usar").clicked() {
                                vista.p_cant = v::fmt_milli(v::f64_a_milli(q));
                            }
                        }
                    });
                }
            });
            ui.end_row();

            ui.label("Proveedor");
            ui.vertical(|ui| {
                ui.add(egui::TextEdit::singleline(&mut vista.p_prov).char_limit(100).desired_width(300.0).hint_text("Razón social"));
                error_campo(ui, &proveedor, vista.p_intento || !vista.p_prov.is_empty());
            });
            ui.end_row();

            ui.label("Referencia");
            ui.vertical(|ui| {
                ui.horizontal(|ui| {
                    let r = ui.add(egui::TextEdit::singleline(&mut vista.p_ref).char_limit(v::MAX_REFERENCIA).desired_width(260.0));
                    if r.changed() {
                        vista.p_ref = vista.p_ref.to_uppercase();
                    }
                    if ui.button("Generar").clicked() {
                        vista.p_ref = v::generar_referencia_con("PED");
                    }
                });
                error_campo(ui, &referencia, vista.p_intento || !vista.p_ref.is_empty());
            });
            ui.end_row();
        });

        ui.add_space(6.0);
        if ui.add_enabled(!sim.items.is_empty(), egui::Button::new("Enviar pedido")).clicked() {
            vista.p_intento = true;
            if valido {
                let hora = v::hora_ahora();
                let res = sim.pedir_reposicion(
                    sku_ok.as_deref().unwrap_or_default(),
                    proveedor.as_deref().unwrap_or_default(),
                    referencia.as_deref().unwrap_or_default(),
                    *cantidad.as_ref().unwrap_or(&0),
                    &hora,
                );
                vista.p_msg = Some(match res {
                    Ok(id) => {
                        vista.p_cant.clear();
                        vista.p_ref.clear();
                        vista.p_intento = false;
                        vista.sugerencia = None;
                        (true, format!("Pedido #{id} enviado. Las alertas de este producto quedan atendidas."))
                    }
                    Err(m) => (false, m),
                });
            } else {
                vista.p_msg = Some((false, "Corrija los campos marcados.".into()));
            }
        }
        if let Some((ok, m)) = &vista.p_msg {
            ui.label(RichText::new(m).color(if *ok { VERDE } else { AMBAR }));
        }
    });

    ui.add_space(8.0);
    ui.group(|ui| {
        ui.set_width(ui.available_width());
        ui.heading("Pedidos");
        if sim.pedidos.is_empty() {
            ui.label(RichText::new("Todavía no hay pedidos.").weak());
            return;
        }
        let mut recibir = None;
        egui::Grid::new("hist_pedidos").striped(true).num_columns(7).spacing([16.0, 5.0]).show(ui, |ui| {
            for h in ["#", "Hora", "Referencia", "Producto", "Proveedor", "Cantidad", "Estado"] {
                ui.label(RichText::new(h).weak());
            }
            ui.end_row();
            for p in sim.pedidos.iter().rev() {
                ui.label(p.id.to_string());
                ui.label(&p.hora);
                ui.label(&p.referencia);
                ui.label(format!("{} · {}", p.sku, p.nombre));
                ui.label(&p.proveedor);
                ui.label(v::fmt_milli(p.cantidad));
                match p.estado {
                    EstadoPedido::EnCamino => {
                        if ui.button("Marcar recibido").clicked() {
                            recibir = Some(p.id);
                        }
                    }
                    EstadoPedido::Recibido => {
                        ui.label(RichText::new("Recibido").color(VERDE));
                    }
                }
                ui.end_row();
            }
        });
        if let Some(id) = recibir {
            if let Err(m) = sim.recibir_pedido(id) {
                vista.p_msg = Some((false, m));
            }
        }
    });
    accion
}

// Alertas

pub fn ui_alertas(ui: &mut egui::Ui, vista: &mut Vista, sim: &Simulacion) -> Option<Accion> {
    let mut accion = None;
    ui.label(RichText::new("Se generan al registrar compras cuando el disponible llega al punto de pedido.").weak());
    ui.add_space(6.0);
    ui.group(|ui| {
        ui.set_width(ui.available_width());
        ui.heading(format!("Alertas ({} abiertas)", sim.alertas_abiertas()));
        if sim.alertas.is_empty() {
            ui.label(RichText::new("No hay alertas. Registre compras en la pestaña Compras.").weak());
            return;
        }
        egui::Grid::new("alertas").striped(true).num_columns(6).spacing([16.0, 5.0]).show(ui, |ui| {
            for h in ["#", "Hora", "Producto", "Motivo", "Estado", ""] {
                ui.label(RichText::new(h).weak());
            }
            ui.end_row();
            for a in sim.alertas.iter().rev() {
                ui.label(a.id.to_string());
                ui.label(&a.hora);
                ui.label(format!("{} · {}", a.sku, a.nombre));
                ui.label(&a.motivo);
                let color = match a.estado {
                    EstadoAlerta::Pendiente => ROJO,
                    EstadoAlerta::Atendida => AMBAR,
                    EstadoAlerta::Cerrada => VERDE,
                };
                ui.label(RichText::new(a.estado.texto()).color(color));
                if a.estado == EstadoAlerta::Pendiente && ui.button("Pedir reposición").clicked() {
                    vista.elegir_producto_pedido(&a.sku);
                    accion = Some(Accion::IrAPedido);
                }
                ui.end_row();
            }
        });
    });
    accion
}
