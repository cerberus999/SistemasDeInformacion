//! Interfaz gráfica.
//!
//! El cliente captura datos, valida formato y muestra estados. El servidor decide el
//! pendiente oficial, permisos, idempotencia y saldo. Los errores por campo aparecen
//! tras tocar el campo o intentar confirmar. La referencia es la clave de idempotencia:
//! ante una falla incierta se conserva para reintentar sin duplicar.

use std::collections::HashMap;
use std::sync::mpsc::{Receiver, Sender, channel};
use std::thread;

use eframe::egui::{self, Color32, RichText};

use crate::api::{Almacen, ApiError, Cliente, Existencia, Orden, OrdenResumen, Producto, RecepcionOk, SolicitudRecepcion, campo_formulario, ReposicionReq, ReposicionResp, AsistenteReq, AsistenteResp};
use crate::gestion::{self, Gestion};
use crate::sim_ui::{self, Accion};
use crate::simulacion::Simulacion;
use crate::validation as v;

const VERDE: Color32 = Color32::from_rgb(46, 160, 67);
const AMBAR: Color32 = Color32::from_rgb(210, 153, 34);
const ROJO: Color32 = Color32::from_rgb(235, 87, 80);

#[derive(Clone, Copy, PartialEq)]
enum Pestana {
    Catalogo,
    Proveedores,
    Movimientos,
    Inventario,
    Recepcion,
    Existencias,
    ReposicionAsistente,
    Compras,
    PedidoReposicion,
    Alertas,
}

#[derive(Clone, Copy, PartialEq)]
enum Nivel {
    Ok,
    Aviso,
    Error,
}

impl Nivel {
    fn color(self) -> Color32 {
        match self {
            Nivel::Ok => VERDE,
            Nivel::Aviso => AMBAR,
            Nivel::Error => ROJO,
        }
    }
}

struct Resultado {
    nivel: Nivel,
    titulo: String,
    detalle: String,
    datos: Vec<(String, String)>,
}

#[derive(Clone, Copy, PartialEq)]
enum OrigenOrden {
    Busqueda,
    Refresco,
}

enum Msg {
    Almacenes(Result<Vec<Almacen>, ApiError>),
    Ordenes(Result<Vec<OrdenResumen>, ApiError>),
    Orden(Result<Orden, ApiError>, OrigenOrden),
    Productos(Result<Vec<Producto>, ApiError>),
    Existencia(Result<Existencia, ApiError>),
    SaldoPost(Result<Existencia, ApiError>),
    Recepcion(Result<RecepcionOk, ApiError>, SolicitudRecepcion),
    Reposicion(Result<ReposicionResp, ApiError>),
    Asistente(Result<AsistenteResp, ApiError>),
    SimSaldo(Result<Vec<Existencia>, ApiError>),
    SimSugerencia(Result<ReposicionResp, ApiError>),
}

#[derive(Default)]
struct Tocados {
    cantidad: bool,
    referencia: bool,
    usuario: bool,
}

/// Resultado de validar el formulario completo.
struct Validado {
    cantidad: Result<i64, String>,
    referencia: Result<String, String>,
    usuario: Result<String, String>,
    almacen: Result<String, String>,
    linea: Result<usize, String>,
}

impl Validado {
    fn ok(&self) -> bool {
        self.cantidad.is_ok() && self.referencia.is_ok() && self.usuario.is_ok() && self.almacen.is_ok() && self.linea.is_ok()
    }
}

pub struct App {
    cliente: Cliente,
    tx: Sender<Msg>,
    rx: Receiver<Msg>,
    pestana: Pestana,

    // Recepción
    ordenes: Vec<OrdenResumen>,
    cargando_ordenes: bool,
    orden_sel: Option<String>,
    orden_err: Option<String>,
    buscando: bool,
    orden: Option<Orden>,
    linea_sel: Option<usize>,
    cantidad_txt: String,
    referencia_txt: String,
    usuario_txt: String,
    tocados: Tocados,
    intento: bool,
    err_servidor: HashMap<&'static str, String>,
    confirmando: Option<SolicitudRecepcion>,
    enviando: bool,
    resultado: Option<Resultado>,
    saldo_post: Option<Existencia>,

    // Existencias
    productos: Vec<Producto>,
    productos_msg: Option<String>,
    cargando_productos: bool,
    sku_sel: Option<usize>,
    almacenes: Vec<Almacen>,
    cargando_almacenes: bool,
    almacen_msg: Option<String>,
    almacen_recep: Option<String>,
    almacen_exist: Option<String>,
    consultando: bool,
    existencia: Option<Existencia>,
    existencia_msg: Option<(Nivel, String)>,
    corte: String,
    iniciado: bool,

    // Reposición y asistente
    sku_repo: String,
    almacen_repo: String,
    d_txt: String,
    l_txt: String,
    ss_txt: String,
    r_txt: String,
    min_txt: String,
    mult_txt: String,
    umbral_txt: String,
    corte_txt: String,
    fisico_ovr: String,
    comp_ovr: String,
    ent_ovr: String,
    calculando_repo: bool,
    reposicion: Option<ReposicionResp>,
    repo_msg: Option<(Nivel, String)>,
    pregunta_asistente: String,
    consultando_asistente: bool,
    asistente: Option<AsistenteResp>,
    asistente_msg: Option<(Nivel, String)>,

    // Simulación de compras y reposición
    sim: Simulacion,
    sim_vista: sim_ui::Vista,

    // A6: catálogo, proveedores, movimientos e inventario
    gestion: Gestion,
}

impl App {
    pub fn nueva(base: &str) -> Self {
        let (tx, rx) = channel();
        Self {
            cliente: Cliente::nuevo(base),
            tx,
            rx,
            pestana: Pestana::Catalogo,
            ordenes: Vec::new(),
            cargando_ordenes: false,
            orden_sel: None,
            orden_err: None,
            buscando: false,
            orden: None,
            linea_sel: None,
            cantidad_txt: String::new(),
            referencia_txt: String::new(),
            usuario_txt: String::new(),
            tocados: Tocados::default(),
            intento: false,
            err_servidor: HashMap::new(),
            confirmando: None,
            enviando: false,
            resultado: None,
            saldo_post: None,
            productos: Vec::new(),
            productos_msg: None,
            cargando_productos: false,
            sku_sel: None,
            almacenes: Vec::new(),
            cargando_almacenes: false,
            almacen_msg: None,
            almacen_recep: None,
            almacen_exist: None,
            consultando: false,
            existencia: None,
            existencia_msg: None,
            corte: String::new(),
            iniciado: false,
            sku_repo: "P003".into(),
            almacen_repo: "Central".into(),
            d_txt: "2".into(),
            l_txt: "6".into(),
            ss_txt: "6".into(),
            r_txt: "3".into(),
            min_txt: "10".into(),
            mult_txt: "5".into(),
            umbral_txt: "10".into(),
            corte_txt: "2026-12-11T18:00:00-04:00".into(),
            fisico_ovr: "16".into(),
            comp_ovr: "4".into(),
            ent_ovr: "6".into(),
            calculando_repo: false,
            reposicion: None,
            repo_msg: None,
            pregunta_asistente: "¿Debemos reponer este producto? ¿Cuánto y por qué?".into(),
            consultando_asistente: false,
            asistente: None,
            asistente_msg: None,
            sim: Simulacion::default(),
            sim_vista: sim_ui::Vista::default(),
            gestion: Gestion::nueva(),
        }
    }

    /// Ejecuta una llamada HTTP en un hilo y avisa a la interfaz al terminar.
    fn lanzar<F>(&self, ctx: &egui::Context, tarea: F)
    where
        F: FnOnce(Cliente) -> Msg + Send + 'static,
    {
        let tx = self.tx.clone();
        let cliente = self.cliente.clone();
        let ctx = ctx.clone();
        thread::spawn(move || {
            let _ = tx.send(tarea(cliente));
            ctx.request_repaint();
        });
    }

    fn cargar_almacenes(&mut self, ctx: &egui::Context) {
        self.cargando_almacenes = true;
        self.lanzar(ctx, |c| Msg::Almacenes(c.almacenes()));
    }

    fn cargar_ordenes(&mut self, ctx: &egui::Context) {
        self.cargando_ordenes = true;
        self.lanzar(ctx, |c| Msg::Ordenes(c.ordenes()));
    }

    fn cargar_productos(&mut self, ctx: &egui::Context) {
        self.cargando_productos = true;
        self.lanzar(ctx, |c| Msg::Productos(c.productos()));
    }

    /// Lee el saldo real de todos los productos en "Central" y reinicia la simulación.
    fn cargar_saldo_sim(&mut self, ctx: &egui::Context) {
        self.sim_vista.cargando_stock = true;
        self.lanzar(ctx, |c| {
            let r = c.productos().and_then(|ps| ps.iter().map(|p| c.existencia(&p.sku, "Central")).collect());
            Msg::SimSaldo(r)
        });
    }

    fn atender_accion_sim(&mut self, ctx: &egui::Context, accion: Option<Accion>) {
        match accion {
            None => {}
            Some(Accion::Recargar) => self.cargar_saldo_sim(ctx),
            Some(Accion::IrAPedido) => self.pestana = Pestana::PedidoReposicion,
            Some(Accion::Sugerir { sku, fisico, comprometidos, en_camino }) => {
                self.sim_vista.cargando_sug = true;
                self.sim_vista.sug_msg = None;
                self.lanzar(ctx, move |c| {
                    let req = ReposicionReq {
                        sku,
                        almacen_id: "Central".into(),
                        fisico_override: Some(fisico),
                        comprometidos_override: Some(comprometidos),
                        entradas_elegibles_override: Some(en_camino),
                        ..Default::default()
                    };
                    Msg::SimSugerencia(c.calcular_reposicion(&req))
                });
            }
        }
    }

    fn buscar_orden(&mut self, ctx: &egui::Context, id: String, origen: OrigenOrden) {
        if origen == OrigenOrden::Busqueda {
            self.buscando = true;
            self.orden_err = None;
        }
        self.lanzar(ctx, move |c| Msg::Orden(c.orden(&id), origen));
    }

    // Mensajes de los hilos

    fn procesar_mensajes(&mut self, ctx: &egui::Context) {
        while let Ok(m) = self.rx.try_recv() {
            match m {
                Msg::SimSaldo(r) => {
                    self.sim_vista.cargando_stock = false;
                    match r {
                        Ok(l) => {
                            self.sim.cargar(&l);
                            self.sim_vista.stock_msg = None;
                        }
                        Err(e) => self.sim_vista.stock_msg = Some(self.texto_error(&e)),
                    }
                }
                Msg::SimSugerencia(r) => {
                    self.sim_vista.cargando_sug = false;
                    match r {
                        Ok(s) => {
                            self.sim_vista.sug_msg = None;
                            self.sim_vista.sugerencia = Some(s);
                        }
                        Err(e) => {
                            self.sim_vista.sugerencia = None;
                            self.sim_vista.sug_msg = Some(self.texto_error(&e));
                        }
                    }
                }
                Msg::Reposicion(r) => {
                    self.calculando_repo = false;
                    match r {
                        Ok(v) => { self.repo_msg = None; self.reposicion = Some(v); }
                        Err(e) => { self.reposicion = None; self.repo_msg = Some((Nivel::Error, self.texto_error(&e))); }
                    }
                }
                Msg::Asistente(r) => {
                    self.consultando_asistente = false;
                    match r {
                        Ok(v) => { self.asistente_msg = None; self.asistente = Some(v); }
                        Err(e) => { self.asistente = None; self.asistente_msg = Some((Nivel::Error, self.texto_error(&e))); }
                    }
                }
                Msg::Almacenes(r) => {
                    self.cargando_almacenes = false;
                    match r {
                        Ok(l) => {
                            self.almacenes = l;
                            self.almacen_msg = None;
                            // Conservar la elección si sigue existiendo; si no, preferir "Central".
                            let existe = |sel: &Option<String>, l: &[Almacen], solo_activos: bool| {
                                sel.as_ref().map_or(false, |id| l.iter().any(|a| &a.id == id && (!solo_activos || a.activo())))
                            };
                            let por_defecto = |l: &[Almacen], solo_activos: bool| {
                                l.iter()
                                    .filter(|a| !solo_activos || a.activo())
                                    .find(|a| a.id == "Central")
                                    .or_else(|| l.iter().find(|a| !solo_activos || a.activo()))
                                    .map(|a| a.id.clone())
                            };
                            if !existe(&self.almacen_recep, &self.almacenes, true) {
                                self.almacen_recep = por_defecto(&self.almacenes, true);
                            }
                            if !existe(&self.almacen_exist, &self.almacenes, false) {
                                self.almacen_exist = por_defecto(&self.almacenes, false);
                            }
                        }
                        Err(e) => self.almacen_msg = Some(self.texto_error(&e)),
                    }
                }
                Msg::Ordenes(r) => {
                    self.cargando_ordenes = false;
                    match r {
                        Ok(l) => {
                            self.ordenes = l;
                            // Si la orden elegida ya no está en el listado, se descarta.
                            if let Some(id) = &self.orden_sel {
                                if !self.ordenes.iter().any(|o| &o.id == id) {
                                    self.orden_sel = None;
                                    self.orden = None;
                                    self.linea_sel = None;
                                }
                            }
                        }
                        Err(e) => self.orden_err = Some(self.texto_error(&e)),
                    }
                }
                Msg::Productos(r) => {
                    self.cargando_productos = false;
                    match r {
                        Ok(p) => {
                            self.productos = p;
                            self.productos_msg = None;
                        }
                        Err(e) => self.productos_msg = Some(self.texto_error(&e)),
                    }
                }
                Msg::Orden(r, origen) => self.al_recibir_orden(r, origen),
                Msg::Existencia(r) => {
                    self.consultando = false;
                    match r {
                        Ok(e) => {
                            self.existencia = Some(e);
                            self.existencia_msg = None;
                            self.corte = v::corte_ahora();
                        }
                        Err(e) => {
                            self.existencia = None;
                            self.existencia_msg = Some((Nivel::Error, self.texto_error(&e)));
                        }
                    }
                }
                Msg::SaldoPost(r) => self.saldo_post = r.ok(),
                Msg::Recepcion(r, sol) => self.al_recibir_recepcion(ctx, r, sol),
            }
        }
    }

    fn al_recibir_orden(&mut self, r: Result<Orden, ApiError>, origen: OrigenOrden) {
        if origen == OrigenOrden::Busqueda {
            self.buscando = false;
        }
        match r {
            Ok(o) => {
                if origen == OrigenOrden::Busqueda {
                    self.cantidad_txt.clear();
                    self.tocados = Tocados::default();
                    self.intento = false;
                    self.err_servidor.clear();
                    self.resultado = None;
                    self.saldo_post = None;
                    self.linea_sel = None;
                    let con_pendiente: Vec<usize> =
                        o.lineas.iter().enumerate().filter(|(_, l)| l.pendiente > 0.0).map(|(i, _)| i).collect();
                    if con_pendiente.len() == 1 {
                        self.linea_sel = Some(con_pendiente[0]);
                    }
                } else if let Some(sel) = self.linea_sel {
                    // Mantener la línea elegida si sigue existiendo y con pendiente.
                    let nro = self.orden.as_ref().and_then(|a| a.lineas.get(sel)).map(|l| l.nro_linea);
                    self.linea_sel = o
                        .lineas
                        .iter()
                        .position(|l| Some(l.nro_linea) == nro && l.pendiente > 0.0);
                }
                self.orden = Some(o);
            }
            Err(e) => {
                if origen == OrigenOrden::Busqueda {
                    self.orden = None;
                    self.linea_sel = None;
                    self.orden_err = Some(match &e {
                        ApiError::NoEncontrado(_) => "No existe una orden con ese número.".to_string(),
                        otro => self.texto_error(otro),
                    });
                }
            }
        }
    }

    fn al_recibir_recepcion(&mut self, ctx: &egui::Context, r: Result<RecepcionOk, ApiError>, sol: SolicitudRecepcion) {
        self.enviando = false;
        let cant = v::fmt_milli(sol.cantidad_milli);
        let unidad = sol.unidad.clone().unwrap_or_default();
        match r {
            Ok(ok) => {
                let duplicada = ok.resultado == "DUPLICADA";
                self.resultado = Some(Resultado {
                    nivel: if duplicada { Nivel::Aviso } else { Nivel::Ok },
                    titulo: if duplicada { "Recepción ya registrada" } else { "Recepción confirmada" }.into(),
                    detalle: if duplicada {
                        "La referencia ya existía con el mismo contenido. No se sumó de nuevo al saldo.".into()
                    } else {
                        ok.mensaje.clone().unwrap_or_default()
                    },
                    datos: vec![
                        ("Recepción".into(), ok.id.clone().unwrap_or_default()),
                        ("Referencia".into(), sol.referencia.clone()),
                        ("Línea".into(), format!("{} · {}", sol.nro_linea, sol.sku)),
                        ("Cantidad".into(), format!("{cant} {unidad}").trim().to_string()),
                    ],
                });
                // Formulario listo para la próxima recepción.
                self.cantidad_txt.clear();
                self.referencia_txt.clear();
                self.tocados.cantidad = false;
                self.tocados.referencia = false;
                self.intento = false;
                self.err_servidor.clear();
                // Pendiente y saldo oficiales, de nuevo desde el servidor.
                self.buscar_orden(ctx, sol.orden.clone(), OrigenOrden::Refresco);
                self.cargar_ordenes(ctx);
                let (sku, alm) = (sol.sku.clone(), sol.almacen.clone());
                self.lanzar(ctx, move |c| Msg::SaldoPost(c.existencia(&sku, &alm)));
            }
            Err(ApiError::Negocio { codigo, detalle }) if codigo == "EXCEDE_PENDIENTE" => {
                self.err_servidor.insert("cantidad", detalle.clone());
                self.resultado = Some(Resultado {
                    nivel: Nivel::Aviso,
                    titulo: "No se registró nada: excede el pendiente".into(),
                    detalle,
                    datos: vec![("Cantidad solicitada".into(), format!("{cant} {unidad}").trim().to_string())],
                });
                self.buscar_orden(ctx, sol.orden.clone(), OrigenOrden::Refresco);
            }
            Err(ApiError::Negocio { codigo, detalle }) if codigo == "CLAVE_REUTILIZADA" => {
                self.err_servidor.insert(
                    "referencia",
                    "Esta referencia ya se usó con otro contenido. Use Generar para obtener otra.".into(),
                );
                self.resultado = Some(Resultado {
                    nivel: Nivel::Aviso,
                    titulo: "Referencia reutilizada".into(),
                    detalle,
                    datos: vec![("Referencia".into(), sol.referencia.clone())],
                });
            }
            Err(ApiError::Negocio { codigo, detalle }) => {
                self.resultado = Some(Resultado {
                    nivel: Nivel::Aviso,
                    titulo: format!("Regla de negocio: {codigo}"),
                    detalle,
                    datos: vec![],
                });
            }
            Err(ApiError::Validacion { detalle, campos }) => {
                let mut sin_campo = true;
                for (clave, msg) in campos {
                    let destino = campo_formulario(&clave);
                    if destino != "general" {
                        self.err_servidor.insert(destino, msg);
                        sin_campo = false;
                    }
                }
                self.resultado = Some(Resultado {
                    nivel: Nivel::Error,
                    titulo: "El servidor rechazó los datos".into(),
                    detalle: if sin_campo { detalle } else { "Corrija los campos marcados.".into() },
                    datos: vec![],
                });
            }
            Err(ApiError::NoEncontrado(detalle)) => {
                self.resultado = Some(Resultado {
                    nivel: Nivel::Error,
                    titulo: "No encontrado".into(),
                    detalle,
                    datos: vec![],
                });
            }
            Err(e @ (ApiError::Red(_) | ApiError::Servidor(_))) => {
                // Falla incierta: la operación pudo haberse registrado.
                self.resultado = Some(Resultado {
                    nivel: Nivel::Error,
                    titulo: "Resultado incierto".into(),
                    detalle: format!(
                        "{} No se sabe si la recepción quedó registrada. Pulse «Confirmar recepción» de nuevo \
                         con la misma referencia ({}): si ya existe, el sistema responderá «ya registrada» y \
                         no sumará dos veces.",
                        self.texto_error(&e),
                        sol.referencia
                    ),
                    datos: vec![],
                });
            }
        }
    }

    fn texto_error(&self, e: &ApiError) -> String {
        match e {
            ApiError::Red(_) => format!(
                "No hay respuesta de la API en {}. Verifique que esté en ejecución.",
                self.cliente.base()
            ),
            ApiError::Servidor(d) => format!("Error del servidor: {d}"),
            ApiError::NoEncontrado(d) => d.clone(),
            ApiError::Validacion { detalle, .. } => detalle.clone(),
            ApiError::Negocio { detalle, .. } => detalle.clone(),
        }
    }

    // Validación del formulario de recepción

    fn validar(&self) -> Validado {
        let linea = match (&self.orden, self.linea_sel) {
            (Some(o), Some(i)) if i < o.lineas.len() => Ok(i),
            (Some(_), _) => Err("Seleccione la línea que recibe.".to_string()),
            _ => Err("Busque una orden.".to_string()),
        };
        let cantidad = match (&self.orden, &linea) {
            (Some(o), Ok(i)) => v::validar_cantidad_contra_pendiente(&self.cantidad_txt, v::f64_a_milli(o.lineas[*i].pendiente)),
            _ => v::parse_cantidad(&self.cantidad_txt),
        };
        let almacen = match &self.almacen_recep {
            None => Err("Seleccione el almacén de destino.".to_string()),
            Some(id) => match self.almacenes.iter().find(|a| &a.id == id) {
                Some(a) if a.activo() => Ok(a.id.clone()),
                Some(_) => Err("Ese almacén está inactivo.".to_string()),
                None => Err("Almacén desconocido: recargue la lista.".to_string()),
            },
        };
        Validado {
            almacen,
            cantidad,
            referencia: v::validar_referencia(&self.referencia_txt),
            usuario: v::validar_usuario(&self.usuario_txt),
            linea,
        }
    }

    fn construir_solicitud(&self, val: &Validado) -> Option<SolicitudRecepcion> {
        let o = self.orden.as_ref()?;
        let l = o.lineas.get(*val.linea.as_ref().ok()?)?;
        Some(SolicitudRecepcion {
            referencia: val.referencia.clone().ok()?,
            usuario: val.usuario.clone().ok()?,
            almacen: val.almacen.clone().ok()?,
            orden: o.id.clone(),
            nro_linea: l.nro_linea,
            sku: l.sku.clone(),
            cantidad_milli: *val.cantidad.as_ref().ok()?,
            unidad: l.unidad.clone(),
        })
    }

    // Dibujo

    fn ui_recepcion(&mut self, ui: &mut egui::Ui) {
        ui.label(
            RichText::new("El programa valida el formato. El servidor recalcula el pendiente y registra todo en una sola transacción.")
                .weak(),
        );
        ui.add_space(8.0);

        // Orden
        ui.group(|ui| {
            ui.set_width(ui.available_width());
            ui.heading("1. Orden de compra");
            ui.horizontal(|ui| {
                ui.label("Orden:");
                let actual = self
                    .orden_sel
                    .as_ref()
                    .and_then(|id| self.ordenes.iter().find(|o| &o.id == id))
                    .map(etiqueta_orden)
                    .unwrap_or_else(|| {
                        if self.cargando_ordenes { "Cargando…".into() } else { "Seleccione una orden…".into() }
                    });
                let antes = self.orden_sel.clone();
                egui::ComboBox::from_id_salt("orden").selected_text(actual).width(460.0).show_ui(ui, |ui| {
                    for o in &self.ordenes {
                        ui.selectable_value(&mut self.orden_sel, Some(o.id.clone()), etiqueta_orden(o));
                    }
                });
                if self.orden_sel != antes {
                    if let Some(id) = self.orden_sel.clone() {
                        let ctx = ui.ctx().clone();
                        self.buscar_orden(&ctx, id, OrigenOrden::Busqueda);
                    }
                }
                if ui.add_enabled(!self.cargando_ordenes, egui::Button::new("↻")).on_hover_text("Recargar órdenes").clicked() {
                    let ctx = ui.ctx().clone();
                    self.cargar_ordenes(&ctx);
                }
                if self.buscando || self.cargando_ordenes {
                    ui.spinner();
                }
            });
            if self.ordenes.is_empty() && !self.cargando_ordenes && self.orden_err.is_none() {
                ui.label(RichText::new("No hay órdenes de compra registradas.").weak());
            }
            if let Some(m) = &self.orden_err {
                ui.label(RichText::new(m).color(ROJO));
            }
            self.ui_tabla_lineas(ui);
        });

        // Datos
        if self.orden.is_some() {
            ui.add_space(8.0);
            self.ui_formulario(ui);
        }

        // Resultado
        if let Some(res) = &self.resultado {
            ui.add_space(8.0);
            ui.group(|ui| {
                ui.set_width(ui.available_width());
                ui.label(RichText::new(&res.titulo).heading().color(res.nivel.color()));
                if !res.detalle.is_empty() {
                    ui.label(&res.detalle);
                }
                if !res.datos.is_empty() {
                    egui::Grid::new("res_datos").num_columns(2).spacing([16.0, 4.0]).show(ui, |ui| {
                        for (k, val) in &res.datos {
                            ui.label(RichText::new(k).weak());
                            ui.label(val);
                            ui.end_row();
                        }
                    });
                }
                if res.nivel == Nivel::Ok {
                    if let Some(e) = &self.saldo_post {
                        ui.separator();
                        ui.label(format!(
                            "Saldo actual de {} en {}: físico {} · disponible {}",
                            e.sku,
                            e.almacen_id,
                            v::fmt_milli(v::f64_a_milli(e.fisico)),
                            v::fmt_milli(v::f64_a_milli(e.disponible)),
                        ));
                        if e.alerta_reposicion {
                            ui.label(RichText::new("Alerta de reposición: físico ≤ punto de pedido (RN-06).").color(AMBAR));
                        }
                    }
                }
            });
        }
    }

    fn ui_tabla_lineas(&mut self, ui: &mut egui::Ui) {
        let Some(orden) = self.orden.clone() else { return };
        ui.add_space(6.0);
        ui.horizontal(|ui| {
            ui.label(RichText::new(format!("Proveedor: {}", orden.proveedor)).strong());
            let (txt, col) = if orden.estado == "APROBADA" { (orden.estado.as_str(), VERDE) } else { (orden.estado.as_str(), AMBAR) };
            ui.label(RichText::new(format!("Estado: {txt}")).color(col));
        });
        if orden.estado != "APROBADA" {
            ui.label(RichText::new("Solo se reciben mercaderías de órdenes APROBADAS.").color(AMBAR));
        }
        egui::Grid::new("lineas").striped(true).num_columns(7).spacing([14.0, 5.0]).show(ui, |ui| {
            for h in ["", "Línea", "SKU", "Producto", "Pedida", "Recibida", "Pendiente"] {
                ui.label(RichText::new(h).weak());
            }
            ui.end_row();
            for (i, l) in orden.lineas.iter().enumerate() {
                let hay = l.pendiente > 0.0;
                ui.add_enabled_ui(hay, |ui| {
                    if ui.radio_value(&mut self.linea_sel, Some(i), "").clicked() {
                        self.err_servidor.remove("cantidad");
                    }
                });
                ui.label(l.nro_linea.to_string());
                ui.label(&l.sku);
                ui.label(format!("{} ({})", l.producto, l.unidad.clone().unwrap_or_default()));
                ui.label(v::fmt_milli(v::f64_a_milli(l.cantidad_pedida)));
                ui.label(v::fmt_milli(v::f64_a_milli(l.recibida_acum)));
                let p = v::fmt_milli(v::f64_a_milli(l.pendiente));
                if hay { ui.label(p); } else { ui.label(RichText::new("completa").color(VERDE)); }
                ui.end_row();
            }
        });
    }

    fn ui_formulario(&mut self, ui: &mut egui::Ui) {
        let val = self.validar();
        let aprobada = self.orden.as_ref().map(|o| o.estado == "APROBADA").unwrap_or(false);
        let unidad = self
            .orden
            .as_ref()
            .zip(val.linea.as_ref().ok())
            .and_then(|(o, i)| o.lineas[*i].unidad.clone())
            .unwrap_or_default();
        let mut pedir_confirmar = false;
        let mut limpiar = false;

        ui.group(|ui| {
            ui.set_width(ui.available_width());
            ui.heading("2. Datos de la recepción");

            if let Err(m) = &val.linea {
                if self.intento {
                    ui.label(RichText::new(m).color(ROJO));
                }
            }

            egui::Grid::new("form").num_columns(2).spacing([12.0, 10.0]).show(ui, |ui| {
                // Almacén de destino
                ui.label("Almacén de destino");
                ui.vertical(|ui| {
                    let actual = self
                        .almacen_recep
                        .as_ref()
                        .and_then(|id| self.almacenes.iter().find(|a| &a.id == id))
                        .map(etiqueta_almacen)
                        .unwrap_or_else(|| "Seleccione…".into());
                    egui::ComboBox::from_id_salt("almacen_recep").selected_text(actual).width(300.0).show_ui(ui, |ui| {
                        for a in self.almacenes.iter().filter(|a| a.activo()) {
                            ui.selectable_value(&mut self.almacen_recep, Some(a.id.clone()), etiqueta_almacen(a));
                        }
                    });
                    if let Some(m) = &self.almacen_msg {
                        ui.label(RichText::new(m).color(ROJO));
                    } else if let (Err(m), true) = (&val.almacen, self.intento) {
                        ui.label(RichText::new(m).color(ROJO));
                    }
                });
                ui.end_row();

                // Cantidad
                ui.label(format!("Cantidad recibida {}", if unidad.is_empty() { String::new() } else { format!("({unidad})") }));
                ui.vertical(|ui| {
                    let r = ui.add(
                        egui::TextEdit::singleline(&mut self.cantidad_txt)
                            .char_limit(13)
                            .desired_width(180.0)
                            .hint_text("Ej.: 18"),
                    );
                    if r.changed() {
                        self.cantidad_txt.retain(|c| c.is_ascii_digit() || c == ',' || c == '.');
                        self.tocados.cantidad = true;
                        self.err_servidor.remove("cantidad");
                    }
                    if let (Some(o), Ok(i)) = (&self.orden, &val.linea) {
                        ui.label(RichText::new(format!("Pendiente: {}", v::fmt_milli(v::f64_a_milli(o.lineas[*i].pendiente)))).weak());
                    }
                    self.mostrar_error(ui, "cantidad", &val.cantidad.clone().map(|_| ()), self.tocados.cantidad);
                });
                ui.end_row();

                // Referencia
                ui.label("Referencia de recepción");
                ui.vertical(|ui| {
                    ui.horizontal(|ui| {
                        let r = ui.add(
                            egui::TextEdit::singleline(&mut self.referencia_txt)
                                .char_limit(v::MAX_REFERENCIA)
                                .desired_width(240.0)
                                .hint_text("Ej.: REC-T01"),
                        );
                        if r.changed() {
                            self.referencia_txt = self.referencia_txt.to_uppercase();
                            self.tocados.referencia = true;
                            self.err_servidor.remove("referencia");
                        }
                        if ui.button("Generar").on_hover_text("Crea una referencia única").clicked() {
                            self.referencia_txt = v::generar_referencia();
                            self.tocados.referencia = true;
                            self.err_servidor.remove("referencia");
                        }
                    });
                    ui.label(RichText::new("Clave de idempotencia: repetirla no duplica el ingreso.").weak());
                    self.mostrar_error(ui, "referencia", &val.referencia.clone().map(|_| ()), self.tocados.referencia);
                });
                ui.end_row();

                // Usuario
                ui.label("Usuario que registra");
                ui.vertical(|ui| {
                    let r = ui.add(
                        egui::TextEdit::singleline(&mut self.usuario_txt)
                            .char_limit(v::MAX_USUARIO)
                            .desired_width(240.0)
                            .hint_text("Ej.: UALM-01"),
                    );
                    if r.changed() {
                        self.tocados.usuario = true;
                        self.err_servidor.remove("usuario");
                    }
                    self.mostrar_error(ui, "usuario", &val.usuario.clone().map(|_| ()), self.tocados.usuario);
                });
                ui.end_row();
            });

            // Vista previa (estimada; el servidor recalcula).
            if let (Some(o), Ok(i), Ok(c)) = (&self.orden, &val.linea, &val.cantidad) {
                let l = &o.lineas[*i];
                let quedara = v::f64_a_milli(l.pendiente) - c;
                ui.add_space(6.0);
                ui.label(
                    RichText::new(format!(
                        "Ingresarán {} {} de {} al almacén {}. Pendiente estimado después: {}.",
                        v::fmt_milli(*c),
                        unidad,
                        l.sku,
                        self.almacen_recep.clone().unwrap_or_default(),
                        v::fmt_milli(quedara)
                    ))
                    .color(VERDE),
                );
            }

            ui.add_space(8.0);
            ui.horizontal(|ui| {
                let puede = !self.enviando && aprobada;
                if ui.add_enabled(puede, egui::Button::new(RichText::new("Confirmar recepción").strong())).clicked() {
                    self.intento = true;
                    pedir_confirmar = true;
                }
                if ui.add_enabled(!self.enviando, egui::Button::new("Limpiar")).clicked() {
                    limpiar = true;
                }
                if self.enviando {
                    ui.spinner();
                    ui.label("Registrando…");
                }
            });
        });

        if limpiar {
            self.cantidad_txt.clear();
            self.referencia_txt.clear();
            self.tocados = Tocados::default();
            self.intento = false;
            self.err_servidor.clear();
            self.resultado = None;
        }
        if pedir_confirmar && val.ok() && self.err_servidor.is_empty() {
            self.confirmando = self.construir_solicitud(&val);
        }
    }

    /// Muestra el error de un campo (de formato o del servidor).
    fn mostrar_error(&self, ui: &mut egui::Ui, campo: &'static str, estado: &Result<(), String>, tocado: bool) {
        if let Some(m) = self.err_servidor.get(campo) {
            ui.label(RichText::new(m).color(ROJO));
        } else if let Err(m) = estado {
            if tocado || self.intento {
                ui.label(RichText::new(m).color(ROJO));
            }
        }
    }

    fn ui_modal_confirmacion(&mut self, ctx: &egui::Context) {
        let Some(sol) = self.confirmando.clone() else { return };
        let mut decision: Option<bool> = None;
        let resp = egui::Modal::new(egui::Id::unique("confirmar")).show(ctx, |ui| {
            ui.set_width(380.0);
            ui.heading("Confirmar recepción");
            ui.add_space(6.0);
            egui::Grid::new("conf").num_columns(2).spacing([14.0, 4.0]).show(ui, |ui| {
                for (k, val) in [
                    ("Orden", sol.orden.clone()),
                    ("Línea", format!("{} · {}", sol.nro_linea, sol.sku)),
                    ("Cantidad", format!("{} {}", v::fmt_milli(sol.cantidad_milli), sol.unidad.clone().unwrap_or_default())),
                    ("Referencia", sol.referencia.clone()),
                    ("Usuario", sol.usuario.clone()),
                    ("Almacén", sol.almacen.clone()),
                ] {
                    ui.label(RichText::new(k).weak());
                    ui.label(val);
                    ui.end_row();
                }
            });
            ui.add_space(6.0);
            ui.label(RichText::new("Se registra un movimiento de entrada que no se edita después.").weak());
            ui.add_space(8.0);
            ui.horizontal(|ui| {
                if ui.button(RichText::new("Registrar").strong()).clicked() {
                    decision = Some(true);
                }
                if ui.button("Volver").clicked() {
                    decision = Some(false);
                }
            });
        });
        if resp.should_close() && decision.is_none() {
            decision = Some(false);
        }
        match decision {
            Some(true) => {
                self.confirmando = None;
                self.enviando = true;
                self.resultado = None;
                self.saldo_post = None;
                let s = sol.clone();
                self.lanzar(ctx, move |c| {
                    let r = c.confirmar_recepcion(&s);
                    Msg::Recepcion(r, s)
                });
            }
            Some(false) => self.confirmando = None,
            None => {}
        }
    }

    fn ui_existencias(&mut self, ui: &mut egui::Ui) {
        ui.label(RichText::new("Consulta de solo lectura. No modifica el saldo.").weak());
        ui.add_space(8.0);
        ui.group(|ui| {
            ui.set_width(ui.available_width());
            ui.heading("Consultar existencia");
            ui.horizontal(|ui| {
                ui.label("Producto:");
                let actual = self
                    .sku_sel
                    .and_then(|i| self.productos.get(i))
                    .map(|p| format!("{} · {}", p.sku, p.nombre))
                    .unwrap_or_else(|| "Seleccione…".into());
                egui::ComboBox::from_id_salt("sku").selected_text(actual).width(240.0).show_ui(ui, |ui| {
                    for (i, p) in self.productos.iter().enumerate() {
                        ui.selectable_value(&mut self.sku_sel, Some(i), format!("{} · {}", p.sku, p.nombre));
                    }
                });
                if ui.button("↻").on_hover_text("Recargar productos").clicked() {
                    let ctx = ui.ctx().clone();
                    self.cargar_productos(&ctx);
                }
                if self.cargando_productos {
                    ui.spinner();
                }
            });
            if let Some(m) = &self.productos_msg {
                ui.label(RichText::new(m).color(ROJO));
            }
            ui.horizontal(|ui| {
                ui.label("Almacén:");
                let actual = self
                    .almacen_exist
                    .as_ref()
                    .and_then(|id| self.almacenes.iter().find(|a| &a.id == id))
                    .map(etiqueta_almacen)
                    .unwrap_or_else(|| "Seleccione…".into());
                egui::ComboBox::from_id_salt("almacen_exist").selected_text(actual).width(300.0).show_ui(ui, |ui| {
                    for a in &self.almacenes {
                        ui.selectable_value(&mut self.almacen_exist, Some(a.id.clone()), etiqueta_almacen(a));
                    }
                });
                if ui.button("↻").on_hover_text("Recargar almacenes").clicked() {
                    let ctx = ui.ctx().clone();
                    self.cargar_almacenes(&ctx);
                }
                if self.cargando_almacenes {
                    ui.spinner();
                }
            });
            if let Some(m) = &self.almacen_msg {
                ui.label(RichText::new(m).color(ROJO));
            }
            let alm = self.almacen_exist.clone();
            let puede = !self.consultando && self.sku_sel.is_some() && alm.is_some();
            ui.horizontal(|ui| {
                if ui.add_enabled(puede, egui::Button::new("Consultar")).clicked() {
                    if let (Some(i), Some(a)) = (self.sku_sel, alm) {
                        let sku = self.productos[i].sku.clone();
                        self.consultando = true;
                        self.existencia_msg = None;
                        let ctx = ui.ctx().clone();
                        self.lanzar(&ctx, move |c| Msg::Existencia(c.existencia(&sku, &a)));
                    }
                }
                if self.consultando {
                    ui.spinner();
                }
            });
        });

        ui.add_space(8.0);
        if let Some((nivel, m)) = &self.existencia_msg {
            ui.label(RichText::new(m).color(nivel.color()));
        }
        match &self.existencia {
            Some(e) => {
                ui.group(|ui| {
                    ui.set_width(ui.available_width());
                    ui.heading(format!("{} · {}", e.sku, e.nombre_producto));
                    egui::Grid::new("exist").num_columns(2).spacing([20.0, 5.0]).show(ui, |ui| {
                        let fila = |ui: &mut egui::Ui, k: &str, val: String| {
                            ui.label(RichText::new(k).weak());
                            ui.label(val);
                            ui.end_row();
                        };
                        fila(ui, "Almacén", e.almacen_id.clone());
                        fila(ui, "Saldo físico", v::fmt_milli(v::f64_a_milli(e.fisico)));
                        fila(ui, "Comprometidos", v::fmt_milli(v::f64_a_milli(e.comprometidos)));
                        fila(ui, "Disponible", v::fmt_milli(v::f64_a_milli(e.disponible)));
                        fila(ui, "Punto de pedido", v::fmt_milli(v::f64_a_milli(e.punto_pedido)));
                    });
                    ui.add_space(4.0);
                    if e.alerta_reposicion {
                        ui.label(RichText::new("ALERTA: físico ≤ punto de pedido (RN-06)").color(AMBAR).strong());
                    } else {
                        ui.label(RichText::new("Sin alerta").color(VERDE));
                    }
                    ui.label(RichText::new(format!("Fuente: existencias + producto · Corte: {}", self.corte)).weak());
                });
            }
            None if self.existencia_msg.is_none() => {
                ui.label(RichText::new("Elija un producto y pulse Consultar. No se muestra ningún saldo hasta tener una respuesta del servidor.").weak());
            }
            None => {}
        }
    }
    fn parse_f64(s: &str) -> Option<f64> { let t=s.trim().replace(',',"."); if t.is_empty(){None}else{t.parse().ok()} }
    fn parse_i32(s: &str) -> Option<i32> { let t=s.trim(); if t.is_empty(){None}else{t.parse().ok()} }

    fn ui_reposicion_asistente(&mut self, ui: &mut egui::Ui) {
        ui.label(RichText::new("A5: Motor de reposición + asistente IA/local. Muestra fuente, corte, snapshot y conserva la misma instantánea al fallback.").weak());
        ui.add_space(8.0);
        ui.group(|ui| {
            ui.set_width(ui.available_width());
            ui.heading("1. Caso (SKU + almacén)");
            ui.horizontal(|ui| {
                ui.label("SKU:"); ui.text_edit_singleline(&mut self.sku_repo);
                ui.label("Almacén:"); ui.text_edit_singleline(&mut self.almacen_repo);
            });
            ui.separator();
            ui.label(RichText::new("Parámetros / cambio controlado (vacío = usar BD)").weak());
            egui::Grid::new("repo_params").num_columns(6).spacing([10.0,4.0]).show(ui, |ui| {
                ui.label("d (demanda/día)"); ui.text_edit_singleline(&mut self.d_txt);
                ui.label("L (plazo días)"); ui.text_edit_singleline(&mut self.l_txt);
                ui.label("SS"); ui.text_edit_singleline(&mut self.ss_txt); ui.end_row();
                ui.label("R (revisión días)"); ui.text_edit_singleline(&mut self.r_txt);
                ui.label("Mínimo"); ui.text_edit_singleline(&mut self.min_txt);
                ui.label("Múltiplo"); ui.text_edit_singleline(&mut self.mult_txt); ui.end_row();
                ui.label("Físico override"); ui.text_edit_singleline(&mut self.fisico_ovr);
                ui.label("Comprometidos override"); ui.text_edit_singleline(&mut self.comp_ovr);
                ui.label("Entradas elegibles override"); ui.text_edit_singleline(&mut self.ent_ovr); ui.end_row();
            });
            ui.horizontal(|ui| {
                ui.label("Corte:"); ui.text_edit_singleline(&mut self.corte_txt);
                ui.label("Umbral crítico:"); ui.text_edit_singleline(&mut self.umbral_txt);
            });
            ui.horizontal(|ui| {
                if ui.add_enabled(!self.calculando_repo, egui::Button::new("Calcular reposición")).clicked() {
                    self.calculando_repo = true;
                    self.repo_msg = None;
                    let req = ReposicionReq {
                        sku: self.sku_repo.trim().to_uppercase(),
                        almacen_id: self.almacen_repo.trim().to_string(),
                        demanda_diaria: Self::parse_f64(&self.d_txt),
                        lead_time_dias: Self::parse_i32(&self.l_txt),
                        stock_seguridad: Self::parse_f64(&self.ss_txt),
                        revision_dias: Self::parse_i32(&self.r_txt),
                        minimo: Self::parse_f64(&self.min_txt),
                        multiplo: Self::parse_f64(&self.mult_txt),
                        umbral_critico: Self::parse_f64(&self.umbral_txt),
                        corte: Some(self.corte_txt.trim().to_string()),
                        fisico_override: Self::parse_f64(&self.fisico_ovr),
                        comprometidos_override: Self::parse_f64(&self.comp_ovr),
                        entradas_elegibles_override: Self::parse_f64(&self.ent_ovr),
                    };
                    let ctx = ui.ctx().clone();
                    self.lanzar(&ctx, move |c| Msg::Reposicion(c.calcular_reposicion(&req)));
                }
                if self.calculando_repo { ui.spinner(); }
                if ui.button("Cargar caso A4 (P003 ESC-01)").clicked() {
                    self.sku_repo="P003".into(); self.almacen_repo="Central".into(); self.d_txt="2".into(); self.l_txt="6".into();
                    self.ss_txt="6".into(); self.r_txt="3".into(); self.min_txt="10".into(); self.mult_txt="5".into();
                    self.fisico_ovr="16".into(); self.comp_ovr="4".into(); self.ent_ovr="6".into();
                }
            });
            if let Some((n,m)) = &self.repo_msg { ui.label(RichText::new(m).color(n.color())); }
        });

        if let Some(r) = &self.reposicion {
            ui.add_space(8.0);
            ui.group(|ui| {
                ui.set_width(ui.available_width());
                let color = match r.decision.as_deref() { Some("SUGERIR")=>ROJO, Some("SIN_SUGERENCIA")=>VERDE, _=>AMBAR };
                ui.label(RichText::new(format!("Decisión: {}", r.decision.clone().unwrap_or_default())).heading().color(color));
                ui.label(r.motivo.clone().unwrap_or_default());
                egui::Grid::new("repo_res").num_columns(4).spacing([12.0,4.0]).striped(true).show(ui, |ui| {
                    let row = |ui: &mut egui::Ui, k:&str, v:String| { ui.label(RichText::new(k).weak()); ui.label(v); };
                    row(ui,"SKU", format!("{} {}", r.sku.clone().unwrap_or_default(), r.nombre_producto.clone().unwrap_or_default()));
                    row(ui,"Almacén", r.almacen_id.clone().unwrap_or_default()); ui.end_row();
                    row(ui,"Físico", fmt_opt(r.fisico)); row(ui,"Comprometidos", fmt_opt(r.comprometidos)); ui.end_row();
                    row(ui,"Disponible", fmt_opt(r.disponible)); row(ui,"Entradas elegibles", fmt_opt(r.entradas_elegibles)); ui.end_row();
                    row(ui,"P (posición)", fmt_opt(r.posicion_proyectada_p)); row(ui,"s (punto reposición)", fmt_opt(r.punto_reposicion_s)); ui.end_row();
                    row(ui,"S (objetivo)", fmt_opt(r.objetivo_cobertura_smax)); row(ui,"Brecha", fmt_opt(r.brecha)); ui.end_row();
                    row(ui,"Q sugerida", format!("{} {}", fmt_opt(r.cantidad_sugerida_q), r.unidad.clone().unwrap_or_default()));
                    row(ui,"Alerta stock/crítica", format!("{} / {}", r.alerta_stock, r.alerta_critica)); ui.end_row();
                    row(ui,"Corte", r.corte.clone().unwrap_or_default()); row(ui,"Snapshot", r.snapshot_id.clone().unwrap_or_default()); ui.end_row();
                });
                ui.label(RichText::new(format!("Fuente: {}", r.fuente_datos.clone().unwrap_or_default())).weak());
                ui.label(RichText::new(format!("Política: {}", r.politica.clone().unwrap_or_default())).weak());
            });
        }

        ui.add_space(10.0);
        ui.group(|ui| {
            ui.set_width(ui.available_width());
            ui.heading("2. Asistente (IA real + respaldo local)");
            ui.label("Consulta el mismo SKU/almacén. La IA recibe solo hechos del snapshot; si falla/invalid, se usa fallback local con misma instantánea.");
            ui.horizontal(|ui| { ui.label("Pregunta:"); ui.text_edit_singleline(&mut self.pregunta_asistente); });
            ui.horizontal(|ui| {
                let req_base = |simular: bool, this: &Self| AsistenteReq {
                    tipo_consulta: "REPOSICION".into(),
                    sku: this.sku_repo.trim().to_uppercase(),
                    almacen_id: this.almacen_repo.trim().to_string(),
                    corte: Some(this.corte_txt.trim().to_string()),
                    pregunta: this.pregunta_asistente.clone(),
                    simular_fallo_ia: simular,
                    datos_reposicion: Some(ReposicionReq {
                        sku: this.sku_repo.trim().to_uppercase(), almacen_id: this.almacen_repo.trim().to_string(),
                        corte: Some(this.corte_txt.trim().to_string()),
                        demanda_diaria: Self::parse_f64(&this.d_txt), lead_time_dias: Self::parse_i32(&this.l_txt),
                        stock_seguridad: Self::parse_f64(&this.ss_txt), revision_dias: Self::parse_i32(&this.r_txt),
                        minimo: Self::parse_f64(&this.min_txt), multiplo: Self::parse_f64(&this.mult_txt),
                        umbral_critico: Self::parse_f64(&this.umbral_txt),
                        fisico_override: Self::parse_f64(&this.fisico_ovr), comprometidos_override: Self::parse_f64(&this.comp_ovr),
                        entradas_elegibles_override: Self::parse_f64(&this.ent_ovr),
                    }),
                };
                if ui.add_enabled(!self.consultando_asistente, egui::Button::new("Consultar con IA (real si configurada)")).clicked() {
                    self.consultando_asistente = true; let req=req_base(false,self); let ctx=ui.ctx().clone();
                    self.lanzar(&ctx, move |c| Msg::Asistente(c.consultar_asistente(&req)));
                }
                if ui.add_enabled(!self.consultando_asistente, egui::Button::new("Simular falla IA / modo local")).clicked() {
                    self.consultando_asistente = true; let req=req_base(true,self); let ctx=ui.ctx().clone();
                    self.lanzar(&ctx, move |c| Msg::Asistente(c.consultar_asistente(&req)));
                }
                if self.consultando_asistente { ui.spinner(); }
            });
            if let Some((n,m)) = &self.asistente_msg { ui.label(RichText::new(m).color(n.color())); }
            if let Some(a) = &self.asistente {
                ui.separator();
                let modo = a.modo.clone().unwrap_or_default();
                let color = if modo=="IA_REAL" { VERDE } else if modo=="LOCAL_FALLBACK" { AMBAR } else { ROJO };
                ui.label(RichText::new(format!("Modo: {modo}")).strong().color(color));
                ui.label(format!("Motivo: {}", a.motivo_modo.clone().unwrap_or_default()));
                ui.label(format!("Snapshot: {}  Corte: {}", a.snapshot_id.clone().unwrap_or_default(), a.corte.clone().unwrap_or_default()));
                ui.label(format!("Fuente: {}", a.fuente_datos.clone().unwrap_or_default()));
                ui.label(format!("Validación IA: {} ({})", a.validacion_ia, a.detalle_validacion_ia.clone().unwrap_or_default()));
                ui.add_space(4.0);
                ui.label(RichText::new("Respuesta:").strong());
                ui.label(a.respuesta.clone().unwrap_or_default());
            }
        });
    }
}

fn fmt_opt(v: Option<f64>) -> String { v.map(|n| { let s=format!("{:.3}", n); s.trim_end_matches('0').trim_end_matches('.').to_string() }).unwrap_or_else(|| "N/D".into()) }

impl eframe::App for App {
    fn logic(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        if !self.iniciado {
            self.iniciado = true;
            self.cargar_productos(ctx);
            self.cargar_ordenes(ctx);
            self.cargar_almacenes(ctx);
            self.cargar_saldo_sim(ctx);
        }
        self.procesar_mensajes(ctx);
        self.gestion.actualizar(ctx, &self.cliente);
    }

    fn ui(&mut self, ui: &mut egui::Ui, _frame: &mut eframe::Frame) {
        egui::Panel::top("barra").show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.heading("CONSTRUMAX");
                ui.label(RichText::new("Inventario · A6").weak());
                ui.separator();
                ui.selectable_value(&mut self.pestana, Pestana::Catalogo, "Productos (P1)");
                ui.selectable_value(&mut self.pestana, Pestana::Proveedores, "Proveedores (P2)");
                ui.selectable_value(&mut self.pestana, Pestana::Movimientos, "Movimientos (P3)");
                ui.selectable_value(&mut self.pestana, Pestana::Inventario, "Inventario y alertas (P4/P5)");
                ui.selectable_value(&mut self.pestana, Pestana::Recepcion, "Recepción (P3)");
                ui.selectable_value(&mut self.pestana, Pestana::Existencias, "Existencias (P4/P7)");
                ui.selectable_value(&mut self.pestana, Pestana::ReposicionAsistente, "A5 Reposición/IA");
                ui.separator();
                ui.selectable_value(&mut self.pestana, Pestana::Compras, "Compras");
                ui.selectable_value(&mut self.pestana, Pestana::PedidoReposicion, "Pedido reposición");
                let abiertas = self.sim.alertas_abiertas();
                let titulo_alertas = if abiertas > 0 { format!("Alertas ({abiertas})") } else { "Alertas".to_string() };
                ui.selectable_value(&mut self.pestana, Pestana::Alertas, RichText::new(titulo_alertas).color(if abiertas > 0 { AMBAR } else { ui.visuals().text_color() }));
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    ui.label(RichText::new(format!("API: {}", self.cliente.base())).weak());
                    let mut rol = self.cliente.rol().to_string();
                    egui::ComboBox::from_id_salt("rol").selected_text(&rol).width(150.0).show_ui(ui, |ui| {
                        for r in gestion::ROLES {
                            ui.selectable_value(&mut rol, r.to_string(), r);
                        }
                        ui.selectable_value(&mut rol, "INVITADO".to_string(), "INVITADO (sin permisos)");
                    });
                    if rol != self.cliente.rol() {
                        self.cliente.fijar_rol(&rol);
                    }
                    ui.label("Rol:");
                });
            });
        });

        let mut accion_sim = None;
        egui::CentralPanel::default().show(ui, |ui| {
            egui::ScrollArea::vertical().show(ui, |ui| match self.pestana {
                Pestana::Catalogo => self.gestion.ui_catalogo(ui, &self.cliente),
                Pestana::Proveedores => self.gestion.ui_proveedores(ui, &self.cliente),
                Pestana::Movimientos => self.gestion.ui_movimientos(ui, &self.cliente),
                Pestana::Inventario => self.gestion.ui_inventario(ui, &self.cliente),
                Pestana::Recepcion => self.ui_recepcion(ui),
                Pestana::Existencias => self.ui_existencias(ui),
                Pestana::ReposicionAsistente => self.ui_reposicion_asistente(ui),
                Pestana::Compras => accion_sim = sim_ui::ui_compras(ui, &mut self.sim_vista, &mut self.sim),
                Pestana::PedidoReposicion => accion_sim = sim_ui::ui_pedido(ui, &mut self.sim_vista, &mut self.sim),
                Pestana::Alertas => accion_sim = sim_ui::ui_alertas(ui, &mut self.sim_vista, &self.sim),
            });
        });

        let ctx = ui.ctx().clone();
        self.atender_accion_sim(&ctx, accion_sim);
        self.ui_modal_confirmacion(&ctx);
    }
}

/// Texto de una fila del selector: `OC-E02 · Proveedor · APROBADA · 2 de 2 líneas pendientes`.
fn etiqueta_orden(o: &OrdenResumen) -> String {
    let pend = if o.lineas_pendientes == 0 {
        "completa".to_string()
    } else {
        format!("{} de {} líneas pendientes", o.lineas_pendientes, o.lineas_total)
    };
    format!("{} · {} · {} · {}", o.id, o.proveedor, o.estado, pend)
}

/// Texto de una fila del selector de almacenes: `Norte · Sucursal Norte`.
fn etiqueta_almacen(a: &Almacen) -> String {
    if a.activo() {
        format!("{} · {}", a.id, a.descripcion)
    } else {
        format!("{} · {} [inactivo]", a.id, a.descripcion)
    }
}
