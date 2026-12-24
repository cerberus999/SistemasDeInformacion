//! Pantallas A6: catálogo de productos, proveedores, movimientos con historial e inventario con alertas.
//!
//! Igual que el resto de la interfaz, la GUI valida formato y muestra estados; las reglas (SKU único,
//! saldo suficiente, autorización de ajustes, baja con referencias) las decide la API. Cada llamada
//! corre en un hilo y avisa por canal; la pantalla nunca muestra una cifra que no vino del servidor.

use std::sync::mpsc::{Receiver, Sender, channel};
use std::thread;

use eframe::egui::{self, Color32, RichText};

use crate::api::{
    Almacen, ApiError, CatalogoItem, Cliente, Existencia, MovimientoHist, MovimientoReq, MovimientoResp, ProductoDet,
    ProductoReq, Proveedor, ProveedorReq,
};
use crate::validation as v;

const VERDE: Color32 = Color32::from_rgb(46, 160, 67);
const AMBAR: Color32 = Color32::from_rgb(210, 153, 34);
const ROJO: Color32 = Color32::from_rgb(235, 87, 80);

/// Roles del A4 (P1–P7). La API decide qué permite cada uno.
pub const ROLES: [&str; 5] = ["ALMACEN", "COMPRAS", "VENTAS", "SOPORTE", "ADMINISTRACION"];

enum GMsg {
    Productos(Result<Vec<ProductoDet>, ApiError>),
    Unidades(Result<Vec<CatalogoItem>, ApiError>),
    Categorias(Result<Vec<CatalogoItem>, ApiError>),
    Proveedores(Result<Vec<Proveedor>, ApiError>),
    Almacenes(Result<Vec<Almacen>, ApiError>),
    /// Resultado de alta, modificación, cambio de estado o baja de producto (texto para el usuario).
    ProductoOp(Result<String, ApiError>, bool),
    ProveedorOp(Result<String, ApiError>, bool),
    Movimiento(Result<MovimientoResp, ApiError>),
    Historial(Result<Vec<MovimientoHist>, ApiError>),
    SaldoMov(Result<Existencia, ApiError>),
    Inventario(Result<Vec<Existencia>, ApiError>),
}

#[derive(Default)]
struct FormProducto {
    /// SKU en edición; `None` es un alta.
    editando: Option<String>,
    sku: String,
    nombre: String,
    id_unidad: Option<i32>,
    id_categoria: Option<i32>,
    punto_pedido: String,
    intento: bool,
}

#[derive(Default)]
struct FormProveedor {
    editando: Option<i32>,
    razon: String,
    contacto: String,
    intento: bool,
}

pub struct Gestion {
    tx: Sender<GMsg>,
    rx: Receiver<GMsg>,
    iniciado: bool,
    ocupado: bool,

    // Catálogo
    productos: Vec<ProductoDet>,
    unidades: Vec<CatalogoItem>,
    categorias: Vec<CatalogoItem>,
    form_p: FormProducto,
    prod_msg: Option<(Color32, String)>,
    confirmar_baja: Option<String>,

    // Proveedores
    proveedores: Vec<Proveedor>,
    form_v: FormProveedor,
    prov_msg: Option<(Color32, String)>,
    confirmar_baja_prov: Option<i32>,

    // Movimientos
    almacenes: Vec<Almacen>,
    mov_sku: Option<String>,
    mov_alm: Option<String>,
    mov_tipo: &'static str,
    mov_cant: String,
    mov_ref: String,
    mov_usuario: String,
    mov_motivo: String,
    mov_autoriza: String,
    mov_intento: bool,
    mov_msg: Option<(Color32, String)>,
    mov_resp: Option<MovimientoResp>,
    saldo_mov: Option<Existencia>,
    historial: Vec<MovimientoHist>,

    // Inventario
    inv_alm: Option<String>,
    inventario: Vec<Existencia>,
    inv_msg: Option<(Color32, String)>,
    inv_corte: String,
}

impl Gestion {
    pub fn nueva() -> Self {
        let (tx, rx) = channel();
        Self {
            tx,
            rx,
            iniciado: false,
            ocupado: false,
            productos: Vec::new(),
            unidades: Vec::new(),
            categorias: Vec::new(),
            form_p: FormProducto::default(),
            prod_msg: None,
            confirmar_baja: None,
            proveedores: Vec::new(),
            form_v: FormProveedor::default(),
            prov_msg: None,
            confirmar_baja_prov: None,
            almacenes: Vec::new(),
            mov_sku: None,
            mov_alm: Some("Central".into()),
            mov_tipo: "SALIDA",
            mov_cant: String::new(),
            mov_ref: v::generar_referencia_con("MOV"),
            mov_usuario: String::new(),
            mov_motivo: String::new(),
            mov_autoriza: String::new(),
            mov_intento: false,
            mov_msg: None,
            mov_resp: None,
            saldo_mov: None,
            historial: Vec::new(),
            inv_alm: Some("Central".into()),
            inventario: Vec::new(),
            inv_msg: None,
            inv_corte: String::new(),
        }
    }

    fn lanzar<F>(&self, ctx: &egui::Context, cliente: &Cliente, tarea: F)
    where
        F: FnOnce(Cliente) -> GMsg + Send + 'static,
    {
        let tx = self.tx.clone();
        let c = cliente.clone();
        let ctx = ctx.clone();
        thread::spawn(move || {
            let _ = tx.send(tarea(c));
            ctx.request_repaint();
        });
    }

    /// Carga los catálogos la primera vez y procesa las respuestas pendientes.
    pub fn actualizar(&mut self, ctx: &egui::Context, cliente: &Cliente) {
        if !self.iniciado {
            self.iniciado = true;
            self.recargar_maestros(ctx, cliente);
            self.lanzar(ctx, cliente, |c| GMsg::Almacenes(c.almacenes()));
        }
        while let Ok(m) = self.rx.try_recv() {
            self.procesar(ctx, cliente, m);
        }
    }

    fn recargar_maestros(&self, ctx: &egui::Context, cliente: &Cliente) {
        self.lanzar(ctx, cliente, |c| GMsg::Productos(c.productos_todos()));
        self.lanzar(ctx, cliente, |c| GMsg::Unidades(c.unidades()));
        self.lanzar(ctx, cliente, |c| GMsg::Categorias(c.categorias()));
        self.lanzar(ctx, cliente, |c| GMsg::Proveedores(c.proveedores()));
    }

    fn procesar(&mut self, ctx: &egui::Context, cliente: &Cliente, m: GMsg) {
        match m {
            GMsg::Productos(r) => match r {
                Ok(l) => self.productos = l,
                Err(e) => self.prod_msg = Some((ROJO, texto_error(&e))),
            },
            GMsg::Unidades(r) => {
                if let Ok(l) = r {
                    self.unidades = l;
                }
            }
            GMsg::Categorias(r) => {
                if let Ok(l) = r {
                    self.categorias = l;
                }
            }
            GMsg::Proveedores(r) => match r {
                Ok(l) => self.proveedores = l,
                Err(e) => self.prov_msg = Some((ROJO, texto_error(&e))),
            },
            GMsg::Almacenes(r) => {
                if let Ok(l) = r {
                    self.almacenes = l;
                }
            }
            GMsg::ProductoOp(r, limpiar) => {
                self.ocupado = false;
                match r {
                    Ok(t) => {
                        self.prod_msg = Some((VERDE, t));
                        if limpiar {
                            self.form_p = FormProducto::default();
                        }
                    }
                    Err(e) => self.prod_msg = Some((ROJO, texto_error(&e))),
                }
                // Lo que se muestra siempre sale de una nueva lectura del servidor.
                self.lanzar(ctx, cliente, |c| GMsg::Productos(c.productos_todos()));
            }
            GMsg::ProveedorOp(r, limpiar) => {
                self.ocupado = false;
                match r {
                    Ok(t) => {
                        self.prov_msg = Some((VERDE, t));
                        if limpiar {
                            self.form_v = FormProveedor::default();
                        }
                    }
                    Err(e) => self.prov_msg = Some((ROJO, texto_error(&e))),
                }
                self.lanzar(ctx, cliente, |c| GMsg::Proveedores(c.proveedores()));
            }
            GMsg::Movimiento(r) => {
                self.ocupado = false;
                match r {
                    Ok(resp) => {
                        let color = if resp.resultado == "REGISTRADO" { VERDE } else { AMBAR };
                        self.mov_msg = Some((color, format!("{}: {}", resp.resultado, resp.mensaje.clone().unwrap_or_default())));
                        self.mov_resp = Some(resp);
                        // Referencia usada: se genera otra para el siguiente movimiento.
                        self.mov_ref = v::generar_referencia_con("MOV");
                        self.mov_cant.clear();
                        self.mov_intento = false;
                    }
                    Err(e) => {
                        self.mov_resp = None;
                        let extra = if matches!(e, ApiError::Red(_)) {
                            " Resultado incierto: se conserva la referencia para reintentar sin duplicar."
                        } else {
                            ""
                        };
                        self.mov_msg = Some((ROJO, format!("{}{extra}", texto_error(&e))));
                    }
                }
                self.recargar_movimiento(ctx, cliente);
            }
            GMsg::Historial(r) => match r {
                Ok(l) => self.historial = l,
                Err(e) => {
                    self.historial.clear();
                    self.mov_msg = Some((ROJO, texto_error(&e)));
                }
            },
            GMsg::SaldoMov(r) => self.saldo_mov = r.ok(),
            GMsg::Inventario(r) => match r {
                Ok(l) => {
                    self.inventario = l;
                    self.inv_corte = v::corte_ahora();
                    self.inv_msg = None;
                }
                Err(e) => {
                    self.inventario.clear();
                    self.inv_msg = Some((ROJO, texto_error(&e)));
                }
            },
        }
    }

    fn recargar_movimiento(&self, ctx: &egui::Context, cliente: &Cliente) {
        if let (Some(s), Some(a)) = (self.mov_sku.clone(), self.mov_alm.clone()) {
            let (s2, a2) = (s.clone(), a.clone());
            self.lanzar(ctx, cliente, move |c| GMsg::Historial(c.historial(&s, &a)));
            self.lanzar(ctx, cliente, move |c| GMsg::SaldoMov(c.existencia(&s2, &a2)));
        }
    }

    // ------------------------------------------------------------------ Catálogo de productos

    pub fn ui_catalogo(&mut self, ui: &mut egui::Ui, cliente: &Cliente) {
        let ctx = ui.ctx().clone();
        ui.label(RichText::new("RF-01 · Alta, modificación, desactivación y baja. El SKU es único y no cambia; un producto con historial no se borra, se desactiva.").weak());
        ui.add_space(6.0);

        ui.group(|ui| {
            ui.set_width(ui.available_width());
            let titulo = match &self.form_p.editando {
                Some(s) => format!("Modificar {s}"),
                None => "Alta de producto".to_string(),
            };
            ui.heading(titulo);
            let val_sku = if self.form_p.editando.is_some() { Ok(String::new()) } else { v::validar_sku(&self.form_p.sku) };
            let val_nombre = v::validar_texto(&self.form_p.nombre, "el nombre", 1, 150);
            let val_pp = v::parse_no_negativo(&self.form_p.punto_pedido);
            let val_unidad: Result<i32, String> = self.form_p.id_unidad.ok_or_else(|| "Elija la unidad.".into());
            let intento = self.form_p.intento;
            egui::Grid::new("form_prod").num_columns(2).spacing([12.0, 8.0]).show(ui, |ui| {
                ui.label("SKU");
                ui.vertical(|ui| {
                    let editable = self.form_p.editando.is_none();
                    ui.add_enabled(editable, egui::TextEdit::singleline(&mut self.form_p.sku).char_limit(20).desired_width(160.0).hint_text("Ej.: P010"));
                    error(ui, intento, &val_sku);
                });
                ui.end_row();
                ui.label("Nombre");
                ui.vertical(|ui| {
                    ui.add(egui::TextEdit::singleline(&mut self.form_p.nombre).char_limit(150).desired_width(300.0));
                    error(ui, intento, &val_nombre);
                });
                ui.end_row();
                ui.label("Unidad");
                ui.vertical(|ui| {
                    let actual = nombre_item(&self.unidades, self.form_p.id_unidad).unwrap_or("Seleccione…".into());
                    egui::ComboBox::from_id_salt("p_unidad").selected_text(actual).width(200.0).show_ui(ui, |ui| {
                        for u in &self.unidades {
                            ui.selectable_value(&mut self.form_p.id_unidad, Some(u.id), &u.nombre);
                        }
                    });
                    error(ui, intento, &val_unidad);
                });
                ui.end_row();
                ui.label("Categoría");
                let actual = nombre_item(&self.categorias, self.form_p.id_categoria).unwrap_or("(sin categoría)".into());
                egui::ComboBox::from_id_salt("p_categoria").selected_text(actual).width(200.0).show_ui(ui, |ui| {
                    ui.selectable_value(&mut self.form_p.id_categoria, None, "(sin categoría)");
                    for c in &self.categorias {
                        ui.selectable_value(&mut self.form_p.id_categoria, Some(c.id), &c.nombre);
                    }
                });
                ui.end_row();
                ui.label("Punto de pedido");
                ui.vertical(|ui| {
                    ui.add(egui::TextEdit::singleline(&mut self.form_p.punto_pedido).char_limit(13).desired_width(120.0).hint_text("Ej.: 15"));
                    error(ui, intento, &val_pp);
                });
                ui.end_row();
            });
            ui.horizontal(|ui| {
                let etiqueta = if self.form_p.editando.is_some() { "Guardar cambios" } else { "Dar de alta" };
                if ui.add_enabled(!self.ocupado, egui::Button::new(etiqueta)).clicked() {
                    self.form_p.intento = true;
                    if let (Ok(sku), Ok(nombre), Ok(pp), Ok(id_unidad)) = (&val_sku, &val_nombre, &val_pp, &val_unidad) {
                        let req = ProductoReq {
                            sku: if self.form_p.editando.is_some() { None } else { Some(sku.clone()) },
                            nombre: nombre.clone(),
                            id_categoria: self.form_p.id_categoria,
                            id_unidad: *id_unidad,
                            punto_pedido: v::milli_a_json(*pp),
                        };
                        self.ocupado = true;
                        self.prod_msg = None;
                        match self.form_p.editando.clone() {
                            Some(s) => self.lanzar(&ctx, cliente, move |c| {
                                GMsg::ProductoOp(c.actualizar_producto(&s, &req).map(|p| format!("Producto {} actualizado.", p.sku)), true)
                            }),
                            None => self.lanzar(&ctx, cliente, move |c| {
                                GMsg::ProductoOp(c.crear_producto(&req).map(|p| format!("Producto {} dado de alta.", p.sku)), true)
                            }),
                        }
                    }
                }
                if self.form_p.editando.is_some() && ui.button("Cancelar").clicked() {
                    self.form_p = FormProducto::default();
                }
                if ui.button("↻ Recargar").clicked() {
                    self.recargar_maestros(&ctx, cliente);
                }
                if self.ocupado {
                    ui.spinner();
                }
            });
            if let Some((c, m)) = &self.prod_msg {
                ui.label(RichText::new(m).color(*c));
            }
        });

        ui.add_space(8.0);
        let mut editar: Option<ProductoDet> = None;
        let mut accion: Option<(String, &'static str)> = None;
        egui::Grid::new("tabla_prod").striped(true).num_columns(7).spacing([14.0, 5.0]).show(ui, |ui| {
            for t in ["SKU", "Nombre", "Categoría", "Unidad", "P. pedido", "Estado", "Acciones"] {
                ui.label(RichText::new(t).strong());
            }
            ui.end_row();
            for p in &self.productos {
                ui.label(&p.sku);
                ui.label(&p.nombre);
                ui.label(p.categoria.clone().unwrap_or_else(|| "—".into()));
                ui.label(p.unidad.clone().unwrap_or_else(|| "—".into()));
                ui.label(v::fmt_milli(v::f64_a_milli(p.punto_pedido)));
                let activo = p.estado == "ACTIVO";
                ui.label(RichText::new(&p.estado).color(if activo { VERDE } else { AMBAR }));
                ui.horizontal(|ui| {
                    if ui.small_button("Editar").clicked() {
                        editar = Some(p.clone());
                    }
                    let (txt, est) = if activo { ("Desactivar", "INACTIVO") } else { ("Activar", "ACTIVO") };
                    if ui.small_button(txt).clicked() {
                        accion = Some((p.sku.clone(), est));
                    }
                    if self.confirmar_baja.as_deref() == Some(p.sku.as_str()) {
                        if ui.small_button(RichText::new("Confirmar baja").color(ROJO)).clicked() {
                            accion = Some((p.sku.clone(), "BAJA"));
                        }
                        if ui.small_button("No").clicked() {
                            accion = Some((String::new(), "NO"));
                        }
                    } else if ui.small_button("Eliminar").on_hover_text("Solo si no tiene historial; si no, la API lo rechaza").clicked() {
                        self.confirmar_baja = Some(p.sku.clone());
                    }
                });
                ui.end_row();
            }
        });
        if let Some(p) = editar {
            self.form_p = FormProducto {
                editando: Some(p.sku.clone()),
                sku: p.sku,
                nombre: p.nombre,
                id_unidad: p.id_unidad,
                id_categoria: p.id_categoria,
                punto_pedido: v::fmt_milli(v::f64_a_milli(p.punto_pedido)),
                intento: false,
            };
        }
        if let Some((sku, que)) = accion {
            self.confirmar_baja = None;
            self.prod_msg = None;
            match que {
                "NO" => {}
                "BAJA" => {
                    self.ocupado = true;
                    self.lanzar(&ctx, cliente, move |c| {
                        GMsg::ProductoOp(c.eliminar_producto(&sku).map(|o| o.mensaje.unwrap_or(o.resultado)), false)
                    });
                }
                est => {
                    self.ocupado = true;
                    let est = est.to_string();
                    self.lanzar(&ctx, cliente, move |c| {
                        GMsg::ProductoOp(c.estado_producto(&sku, &est).map(|p| format!("Producto {} ahora {}.", p.sku, p.estado)), false)
                    });
                }
            }
        }
    }

    // ------------------------------------------------------------------ Proveedores

    pub fn ui_proveedores(&mut self, ui: &mut egui::Ui, cliente: &Cliente) {
        let ctx = ui.ctx().clone();
        ui.label(RichText::new("RF-03 · La razón social no se repite. Un proveedor con órdenes de compra no se borra: se desactiva.").weak());
        ui.add_space(6.0);
        ui.group(|ui| {
            ui.set_width(ui.available_width());
            ui.heading(match self.form_v.editando {
                Some(id) => format!("Modificar proveedor {id}"),
                None => "Alta de proveedor".into(),
            });
            let val_razon = v::validar_texto(&self.form_v.razon, "la razón social", 1, 200);
            let intento = self.form_v.intento;
            egui::Grid::new("form_prov").num_columns(2).spacing([12.0, 8.0]).show(ui, |ui| {
                ui.label("Razón social");
                ui.vertical(|ui| {
                    ui.add(egui::TextEdit::singleline(&mut self.form_v.razon).char_limit(200).desired_width(320.0));
                    error(ui, intento, &val_razon);
                });
                ui.end_row();
                ui.label("Contacto");
                ui.add(egui::TextEdit::singleline(&mut self.form_v.contacto).char_limit(100).desired_width(320.0).hint_text("Opcional"));
                ui.end_row();
            });
            ui.horizontal(|ui| {
                let etiqueta = if self.form_v.editando.is_some() { "Guardar cambios" } else { "Dar de alta" };
                if ui.add_enabled(!self.ocupado, egui::Button::new(etiqueta)).clicked() {
                    self.form_v.intento = true;
                    if let Ok(razon) = &val_razon {
                        let contacto = self.form_v.contacto.trim();
                        let req = ProveedorReq { razon_social: razon.clone(), contacto: (!contacto.is_empty()).then(|| contacto.to_string()) };
                        self.ocupado = true;
                        self.prov_msg = None;
                        match self.form_v.editando {
                            Some(id) => self.lanzar(&ctx, cliente, move |c| {
                                GMsg::ProveedorOp(c.actualizar_proveedor(id, &req).map(|p| format!("Proveedor {} actualizado.", p.id)), true)
                            }),
                            None => self.lanzar(&ctx, cliente, move |c| {
                                GMsg::ProveedorOp(c.crear_proveedor(&req).map(|p| format!("Proveedor {} dado de alta.", p.id)), true)
                            }),
                        }
                    }
                }
                if self.form_v.editando.is_some() && ui.button("Cancelar").clicked() {
                    self.form_v = FormProveedor::default();
                }
                if self.ocupado {
                    ui.spinner();
                }
            });
            if let Some((c, m)) = &self.prov_msg {
                ui.label(RichText::new(m).color(*c));
            }
        });

        ui.add_space(8.0);
        let mut editar: Option<Proveedor> = None;
        let mut accion: Option<(i32, &'static str)> = None;
        egui::Grid::new("tabla_prov").striped(true).num_columns(5).spacing([14.0, 5.0]).show(ui, |ui| {
            for t in ["Id", "Razón social", "Contacto", "Estado", "Acciones"] {
                ui.label(RichText::new(t).strong());
            }
            ui.end_row();
            for p in &self.proveedores {
                ui.label(p.id.to_string());
                ui.label(&p.razon_social);
                ui.label(p.contacto.clone().unwrap_or_else(|| "—".into()));
                let activo = p.estado == "ACTIVO";
                ui.label(RichText::new(&p.estado).color(if activo { VERDE } else { AMBAR }));
                ui.horizontal(|ui| {
                    if ui.small_button("Editar").clicked() {
                        editar = Some(p.clone());
                    }
                    let (txt, est) = if activo { ("Desactivar", "INACTIVO") } else { ("Activar", "ACTIVO") };
                    if ui.small_button(txt).clicked() {
                        accion = Some((p.id, est));
                    }
                    if self.confirmar_baja_prov == Some(p.id) {
                        if ui.small_button(RichText::new("Confirmar baja").color(ROJO)).clicked() {
                            accion = Some((p.id, "BAJA"));
                        }
                        if ui.small_button("No").clicked() {
                            accion = Some((p.id, "NO"));
                        }
                    } else if ui.small_button("Eliminar").clicked() {
                        self.confirmar_baja_prov = Some(p.id);
                    }
                });
                ui.end_row();
            }
        });
        if let Some(p) = editar {
            self.form_v = FormProveedor { editando: Some(p.id), razon: p.razon_social, contacto: p.contacto.unwrap_or_default(), intento: false };
        }
        if let Some((id, que)) = accion {
            self.confirmar_baja_prov = None;
            self.prov_msg = None;
            match que {
                "NO" => {}
                "BAJA" => {
                    self.ocupado = true;
                    self.lanzar(&ctx, cliente, move |c| {
                        GMsg::ProveedorOp(c.eliminar_proveedor(id).map(|o| o.mensaje.unwrap_or(o.resultado)), false)
                    });
                }
                est => {
                    self.ocupado = true;
                    let est = est.to_string();
                    self.lanzar(&ctx, cliente, move |c| {
                        GMsg::ProveedorOp(c.estado_proveedor(id, &est).map(|p| format!("Proveedor {} ahora {}.", p.id, p.estado)), false)
                    });
                }
            }
        }
    }

    // ------------------------------------------------------------------ Movimientos

    pub fn ui_movimientos(&mut self, ui: &mut egui::Ui, cliente: &Cliente) {
        let ctx = ui.ctx().clone();
        ui.label(RichText::new("RF-06 a RF-08 · La salida no puede superar el disponible; el ajuste requiere rol ADMINISTRACION y autorizador (RF-11). La referencia evita aplicar dos veces el mismo movimiento.").weak());
        ui.add_space(6.0);
        let sku_antes = self.mov_sku.clone();
        let alm_antes = self.mov_alm.clone();

        ui.group(|ui| {
            ui.set_width(ui.available_width());
            ui.heading("Registrar movimiento");
            let tipo = self.mov_tipo;
            let val_cant = if tipo == "AJUSTE" { v::parse_cantidad_ajuste(&self.mov_cant) } else { v::parse_cantidad(&self.mov_cant) };
            let val_ref = v::validar_referencia(&self.mov_ref);
            let val_usr = v::validar_usuario(&self.mov_usuario);
            let val_aut: Result<String, String> = if tipo == "AJUSTE" {
                v::validar_texto(&self.mov_autoriza, "quién autoriza", 1, 100)
            } else {
                Ok(String::new())
            };
            let val_sku: Result<String, String> = self.mov_sku.clone().ok_or_else(|| "Elija el producto.".into());
            let val_alm: Result<String, String> = self.mov_alm.clone().ok_or_else(|| "Elija el almacén.".into());
            let intento = self.mov_intento;

            egui::Grid::new("form_mov").num_columns(2).spacing([12.0, 8.0]).show(ui, |ui| {
                ui.label("Tipo");
                ui.horizontal(|ui| {
                    for t in ["ENTRADA", "SALIDA", "AJUSTE"] {
                        ui.selectable_value(&mut self.mov_tipo, t, t);
                    }
                });
                ui.end_row();
                ui.label("Producto");
                ui.vertical(|ui| {
                    let actual = self.mov_sku.clone().map(|s| etiqueta_producto(&self.productos, &s)).unwrap_or("Seleccione…".into());
                    egui::ComboBox::from_id_salt("mov_sku").selected_text(actual).width(260.0).show_ui(ui, |ui| {
                        for p in self.productos.iter().filter(|p| p.estado == "ACTIVO") {
                            ui.selectable_value(&mut self.mov_sku, Some(p.sku.clone()), format!("{} · {}", p.sku, p.nombre));
                        }
                    });
                    error(ui, intento, &val_sku);
                });
                ui.end_row();
                ui.label("Almacén");
                ui.vertical(|ui| {
                    let actual = self.mov_alm.clone().unwrap_or("Seleccione…".into());
                    egui::ComboBox::from_id_salt("mov_alm").selected_text(actual).width(260.0).show_ui(ui, |ui| {
                        for a in &self.almacenes {
                            let txt = if a.activo() { format!("{} · {}", a.id, a.descripcion) } else { format!("{} · {} [inactivo]", a.id, a.descripcion) };
                            ui.selectable_value(&mut self.mov_alm, Some(a.id.clone()), txt);
                        }
                    });
                    error(ui, intento, &val_alm);
                });
                ui.end_row();
                ui.label("Cantidad");
                ui.vertical(|ui| {
                    let pista = if tipo == "AJUSTE" { "Ej.: -2 (faltante) o 3 (sobrante)" } else { "Ej.: 5" };
                    ui.add(egui::TextEdit::singleline(&mut self.mov_cant).char_limit(14).desired_width(160.0).hint_text(pista));
                    error(ui, intento, &val_cant.as_ref().map(|_| ()).map_err(|e| e.clone()));
                });
                ui.end_row();
                ui.label("Referencia");
                ui.vertical(|ui| {
                    ui.horizontal(|ui| {
                        ui.add(egui::TextEdit::singleline(&mut self.mov_ref).char_limit(v::MAX_REFERENCIA).desired_width(260.0));
                        if ui.small_button("Generar").clicked() {
                            self.mov_ref = v::generar_referencia_con("MOV");
                        }
                    });
                    error(ui, intento, &val_ref);
                });
                ui.end_row();
                ui.label("Usuario");
                ui.vertical(|ui| {
                    ui.add(egui::TextEdit::singleline(&mut self.mov_usuario).char_limit(v::MAX_USUARIO).desired_width(200.0).hint_text("Ej.: UALM-01"));
                    error(ui, intento, &val_usr);
                });
                ui.end_row();
                ui.label("Motivo");
                ui.add(egui::TextEdit::singleline(&mut self.mov_motivo).char_limit(100).desired_width(300.0).hint_text("Opcional"));
                ui.end_row();
                if tipo == "AJUSTE" {
                    ui.label("Autorizado por");
                    ui.vertical(|ui| {
                        ui.add(egui::TextEdit::singleline(&mut self.mov_autoriza).char_limit(100).desired_width(200.0).hint_text("Ej.: ADM-01"));
                        error(ui, intento, &val_aut);
                        if cliente.rol() != "ADMINISTRACION" {
                            ui.label(RichText::new(format!("Rol actual {}: la API rechazará el ajuste (403).", cliente.rol())).color(AMBAR));
                        }
                    });
                    ui.end_row();
                }
            });

            ui.horizontal(|ui| {
                if ui.add_enabled(!self.ocupado, egui::Button::new("Registrar")).clicked() {
                    self.mov_intento = true;
                    if let (Ok(sku), Ok(alm), Ok(cant), Ok(r), Ok(u), Ok(aut)) = (&val_sku, &val_alm, &val_cant, &val_ref, &val_usr, &val_aut) {
                        let motivo = self.mov_motivo.trim();
                        let req = MovimientoReq {
                            tipo: tipo.to_string(),
                            sku: sku.clone(),
                            almacen_id: alm.clone(),
                            cantidad: v::milli_a_json(*cant),
                            referencia: r.clone(),
                            motivo: (!motivo.is_empty()).then(|| motivo.to_string()),
                            usuario: u.clone(),
                            autorizado_por: (tipo == "AJUSTE").then(|| aut.clone()),
                        };
                        self.ocupado = true;
                        self.mov_msg = None;
                        self.lanzar(&ctx, cliente, move |c| GMsg::Movimiento(c.registrar_movimiento(&req)));
                    }
                }
                if self.ocupado {
                    ui.spinner();
                }
            });
            if let Some((c, m)) = &self.mov_msg {
                ui.label(RichText::new(m).color(*c));
            }
            if let Some(r) = &self.mov_resp {
                ui.label(format!(
                    "{} {} · {} en {}: saldo {} → {} · disponible {} · PP {}{}",
                    r.tipo,
                    v::fmt_milli(v::f64_a_milli(r.cantidad)),
                    r.sku,
                    r.almacen_id,
                    v::fmt_milli(v::f64_a_milli(r.saldo_anterior)),
                    v::fmt_milli(v::f64_a_milli(r.saldo_nuevo)),
                    v::fmt_milli(v::f64_a_milli(r.disponible)),
                    v::fmt_milli(v::f64_a_milli(r.punto_pedido)),
                    if r.alerta_reposicion { " · ALERTA de stock" } else { "" }
                ));
            }
        });

        if self.mov_sku != sku_antes || self.mov_alm != alm_antes {
            self.historial.clear();
            self.saldo_mov = None;
            self.mov_resp = None;
            self.recargar_movimiento(&ctx, cliente);
        }

        ui.add_space(8.0);
        ui.group(|ui| {
            ui.set_width(ui.available_width());
            ui.horizontal(|ui| {
                ui.heading("Saldo e historial");
                if ui.button("↻").clicked() {
                    self.recargar_movimiento(&ctx, cliente);
                }
            });
            match &self.saldo_mov {
                Some(e) => {
                    ui.label(format!(
                        "{} en {}: físico {} · comprometidos {} · disponible {} · punto de pedido {}",
                        e.sku,
                        e.almacen_id,
                        v::fmt_milli(v::f64_a_milli(e.fisico)),
                        v::fmt_milli(v::f64_a_milli(e.comprometidos)),
                        v::fmt_milli(v::f64_a_milli(e.disponible)),
                        v::fmt_milli(v::f64_a_milli(e.punto_pedido))
                    ));
                    alerta(ui, e.alerta_reposicion);
                }
                None => {
                    ui.label(RichText::new("Elija producto y almacén para ver el saldo.").weak());
                }
            }
            if !self.historial.is_empty() {
                egui::Grid::new("hist_mov").striped(true).num_columns(7).spacing([14.0, 4.0]).show(ui, |ui| {
                    for t in ["Fecha", "Tipo", "Efecto", "Origen", "Referencia", "Usuario", "Autorizó"] {
                        ui.label(RichText::new(t).strong());
                    }
                    ui.end_row();
                    for h in &self.historial {
                        ui.label(h.fecha.get(..19).unwrap_or(&h.fecha).replace('T', " "));
                        ui.label(&h.tipo);
                        let ef = v::f64_a_milli(h.efecto);
                        ui.label(RichText::new(format!("{}{}", if ef > 0 { "+" } else { "" }, v::fmt_milli(ef))).color(if ef < 0 { ROJO } else { VERDE }));
                        ui.label(h.origen.clone().unwrap_or_default());
                        ui.label(&h.referencia);
                        ui.label(h.usuario.clone().unwrap_or_default());
                        ui.label(h.autorizado_por.clone().unwrap_or_else(|| "—".into()));
                        ui.end_row();
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------ Inventario y alertas

    pub fn ui_inventario(&mut self, ui: &mut egui::Ui, cliente: &Cliente) {
        let ctx = ui.ctx().clone();
        ui.label(RichText::new("RF-09, RF-12 · Saldo por almacén. La alerta aparece cuando el físico es igual o menor al punto de pedido (RN-06), la misma regla del motor de reposición.").weak());
        ui.add_space(6.0);
        ui.horizontal(|ui| {
            ui.label("Almacén:");
            let actual = self.inv_alm.clone().unwrap_or("Seleccione…".into());
            egui::ComboBox::from_id_salt("inv_alm").selected_text(actual).width(240.0).show_ui(ui, |ui| {
                for a in &self.almacenes {
                    ui.selectable_value(&mut self.inv_alm, Some(a.id.clone()), format!("{} · {}", a.id, a.descripcion));
                }
            });
            if ui.add_enabled(self.inv_alm.is_some(), egui::Button::new("Consultar")).clicked() {
                if let Some(a) = self.inv_alm.clone() {
                    self.lanzar(&ctx, cliente, move |c| GMsg::Inventario(c.existencias_almacen(&a)));
                }
            }
        });
        if let Some((c, m)) = &self.inv_msg {
            ui.label(RichText::new(m).color(*c));
        }
        if self.inventario.is_empty() {
            ui.label(RichText::new("Pulse Consultar. No se muestra ningún saldo hasta tener respuesta del servidor.").weak());
            return;
        }
        let alertas = self.inventario.iter().filter(|e| e.alerta_reposicion).count();
        ui.label(RichText::new(format!("{alertas} de {} productos en alerta", self.inventario.len())).strong().color(if alertas > 0 { AMBAR } else { VERDE }));
        egui::Grid::new("inv").striped(true).num_columns(7).spacing([16.0, 5.0]).show(ui, |ui| {
            for t in ["SKU", "Producto", "Unidad", "Físico", "Disponible", "P. pedido", "Alerta"] {
                ui.label(RichText::new(t).strong());
            }
            ui.end_row();
            for e in &self.inventario {
                ui.label(&e.sku);
                ui.label(&e.nombre_producto);
                ui.label(e.unidad.clone().unwrap_or_default());
                ui.label(v::fmt_milli(v::f64_a_milli(e.fisico)));
                ui.label(v::fmt_milli(v::f64_a_milli(e.disponible)));
                ui.label(v::fmt_milli(v::f64_a_milli(e.punto_pedido)));
                alerta(ui, e.alerta_reposicion);
                ui.end_row();
            }
        });
        ui.label(RichText::new(format!("Fuente: API /api/existencias (BD PostgreSQL) · Corte: {}", self.inv_corte)).weak());
    }
}

fn alerta(ui: &mut egui::Ui, hay: bool) {
    if hay {
        ui.label(RichText::new("ALERTA: físico ≤ punto de pedido").color(AMBAR).strong());
    } else {
        ui.label(RichText::new("Sin alerta").color(VERDE));
    }
}

fn error<T>(ui: &mut egui::Ui, mostrar: bool, r: &Result<T, String>) {
    if let (true, Err(e)) = (mostrar, r) {
        ui.label(RichText::new(e).color(ROJO).small());
    }
}

fn nombre_item(items: &[CatalogoItem], id: Option<i32>) -> Option<String> {
    id.and_then(|i| items.iter().find(|x| x.id == i)).map(|x| x.nombre.clone())
}

fn etiqueta_producto(productos: &[ProductoDet], sku: &str) -> String {
    productos.iter().find(|p| p.sku == sku).map(|p| format!("{} · {}", p.sku, p.nombre)).unwrap_or_else(|| sku.to_string())
}

/// Mensaje para el usuario a partir del error de la API (código de negocio incluido).
pub fn texto_error(e: &ApiError) -> String {
    match e {
        ApiError::Validacion { detalle, campos } => {
            if campos.is_empty() {
                detalle.clone()
            } else {
                let mut c: Vec<String> = campos.iter().map(|(k, m)| format!("{k}: {m}")).collect();
                c.sort();
                format!("{detalle} ({})", c.join("; "))
            }
        }
        ApiError::NoEncontrado(d) => d.clone(),
        ApiError::Negocio { codigo, detalle } => format!("{codigo}: {detalle}"),
        ApiError::Servidor(d) => format!("Error del servidor: {d}"),
        ApiError::Red(d) => format!("No hay respuesta de la API ({d})."),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;

    #[test]
    fn error_de_negocio_muestra_el_codigo() {
        let e = ApiError::Negocio { codigo: "SALDO_INSUFICIENTE".into(), detalle: "La salida de 15 supera el disponible 12".into() };
        assert_eq!(texto_error(&e), "SALDO_INSUFICIENTE: La salida de 15 supera el disponible 12");
    }

    #[test]
    fn error_de_validacion_lista_campos_ordenados() {
        let mut campos = HashMap::new();
        campos.insert("puntoPedido".to_string(), "no puede ser negativo".to_string());
        campos.insert("nombre".to_string(), "obligatorio".to_string());
        let t = texto_error(&ApiError::Validacion { detalle: "Campos inválidos".into(), campos });
        assert_eq!(t, "Campos inválidos (nombre: obligatorio; puntoPedido: no puede ser negativo)");
    }

    /// Funcional contra la API real (`cargo test -- --ignored`), basada en CP-06: una salida mayor que el
    /// disponible de P002 se rechaza y el saldo y el historial quedan iguales. No depende del saldo inicial.
    #[test]
    #[ignore]
    fn salida_insuficiente_contra_api_real() {
        let base = std::env::var("CONSTRUMAX_API").unwrap_or_else(|_| "http://localhost:8080".into());
        let c = Cliente::nuevo(&base);
        let antes = c.existencia("P002", "Central").expect("existencia");
        let hist_antes = c.historial("P002", "Central").expect("historial").len();
        let req = MovimientoReq {
            tipo: "SALIDA".into(),
            sku: "P002".into(),
            almacen_id: "Central".into(),
            cantidad: v::milli_a_json(v::f64_a_milli(antes.disponible) + 3_000),
            referencia: v::generar_referencia_con("GUI"),
            motivo: Some("Prueba funcional GUI".into()),
            usuario: "UALM-01".into(),
            autorizado_por: None,
        };
        match c.registrar_movimiento(&req) {
            Err(ApiError::Negocio { codigo, .. }) => assert_eq!(codigo, "SALDO_INSUFICIENTE"),
            otro => panic!("se esperaba SALDO_INSUFICIENTE, llegó {otro:?}"),
        }
        let despues = c.existencia("P002", "Central").expect("existencia");
        assert_eq!(antes.fisico, despues.fisico);
        assert_eq!(hist_antes, c.historial("P002", "Central").expect("historial").len());
    }
}
