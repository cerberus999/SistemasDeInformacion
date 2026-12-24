//! Cliente HTTP de la API Java.
//!
//! Traduce las respuestas `ProblemDetail` del servidor a [`ApiError`] para que la interfaz
//! decida qué mostrar y qué conservar (por ejemplo, la referencia).

use std::collections::HashMap;
use std::time::Duration;

use serde::Deserialize;
use serde_json::json;

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LineaOrden {
    pub nro_linea: i32,
    pub sku: String,
    pub producto: String,
    pub unidad: Option<String>,
    pub cantidad_pedida: f64,
    pub recibida_acum: f64,
    pub pendiente: f64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Orden {
    pub id: String,
    pub proveedor: String,
    pub estado: String,
    pub lineas: Vec<LineaOrden>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OrdenResumen {
    pub id: String,
    pub proveedor: String,
    pub estado: String,
    pub lineas_total: i32,
    pub lineas_pendientes: i32,
}

#[derive(Debug, Clone, Deserialize)]
pub struct Almacen {
    pub id: String,
    pub descripcion: String,
    pub estado: String,
}

impl Almacen {
    pub fn activo(&self) -> bool {
        self.estado == "ACTIVO"
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Producto {
    pub sku: String,
    pub nombre: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Existencia {
    pub sku: String,
    pub nombre_producto: String,
    pub almacen_id: String,
    pub fisico: f64,
    pub comprometidos: f64,
    pub disponible: f64,
    pub punto_pedido: f64,
    #[serde(default)]
    pub unidad: Option<String>,
    pub alerta_reposicion: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RecepcionOk {
    pub id: Option<String>,
    pub resultado: String,
    pub mensaje: Option<String>,
}

/// Datos que la interfaz envía para confirmar una recepción de una línea.
#[derive(Debug, Clone)]
pub struct SolicitudRecepcion {
    pub referencia: String,
    pub usuario: String,
    pub almacen: String,
    pub orden: String,
    pub nro_linea: i32,
    pub sku: String,
    pub cantidad_milli: i64,
    pub unidad: Option<String>,
}

#[derive(Debug, Clone, PartialEq)]
pub enum ApiError {
    /// 400: campos inválidos. Clave = nombre de campo del servidor.
    Validacion { detalle: String, campos: HashMap<String, String> },
    /// 404.
    NoEncontrado(String),
    /// 409/422: regla de negocio (`EXCEDE_PENDIENTE`, `CLAVE_REUTILIZADA`, ...).
    Negocio { codigo: String, detalle: String },
    /// 5xx: el servidor respondió con error técnico.
    Servidor(String),
    /// Sin respuesta (timeout, conexión rechazada, corte). El resultado es **incierto**:
    /// la operación pudo o no haberse registrado.
    Red(String),
}

#[derive(Debug, Deserialize, Default)]
struct Problema {
    title: Option<String>,
    detail: Option<String>,
    codigo: Option<String>,
    errores: Option<HashMap<String, String>>,
}

#[derive(Clone)]
pub struct Cliente {
    base: String,
    agente: ureq::Agent,
    /// Agente con timeout largo: la consulta al asistente espera al modelo de IA (puede tardar decenas de segundos).
    agente_ia: ureq::Agent,
    /// Rol declarado por el usuario (cabecera X-Rol). La API decide qué permite cada rol.
    rol: String,
}

impl Cliente {
    pub fn nuevo(base: &str) -> Self {
        let agente = ureq::AgentBuilder::new()
            .timeout_connect(Duration::from_secs(4))
            .timeout(Duration::from_secs(15))
            .build();
        let agente_ia = ureq::AgentBuilder::new()
            .timeout_connect(Duration::from_secs(4))
            .timeout(Duration::from_secs(150))
            .build();
        Self { base: base.trim_end_matches('/').to_string(), agente, agente_ia, rol: "ALMACEN".into() }
    }

    pub fn base(&self) -> &str {
        &self.base
    }

    pub fn rol(&self) -> &str {
        &self.rol
    }

    pub fn fijar_rol(&mut self, rol: &str) {
        self.rol = rol.to_string();
    }

    fn url(&self, ruta: &str) -> String {
        format!("{}{}", self.base, ruta)
    }

    /// `GET /api/ordenes`: listado de órdenes (más recientes primero).
    pub fn ordenes(&self) -> Result<Vec<OrdenResumen>, ApiError> {
        self.leer(self.agente.get(&self.url("/api/ordenes")).call())
    }

    /// `GET /api/ordenes/{id}`: orden con líneas y pendientes recalculados por el servidor.
    pub fn orden(&self, id: &str) -> Result<Orden, ApiError> {
        self.leer(self.agente.get(&self.url(&format!("/api/ordenes/{id}"))).call())
    }

    /// `GET /api/almacenes`.
    pub fn almacenes(&self) -> Result<Vec<Almacen>, ApiError> {
        self.leer(self.agente.get(&self.url("/api/almacenes")).call())
    }

    /// `GET /api/productos`.
    pub fn productos(&self) -> Result<Vec<Producto>, ApiError> {
        self.leer(self.agente.get(&self.url("/api/productos")).call())
    }

    /// `GET /api/existencias/{sku}?almacenId=...` (solo lectura).
    pub fn existencia(&self, sku: &str, almacen: &str) -> Result<Existencia, ApiError> {
        self.leer(
            self.agente
                .get(&self.url(&format!("/api/existencias/{sku}")))
                .query("almacenId", almacen)
                .call(),
        )
    }

    /// `POST /api/recepciones` (201 CONFIRMADA, 200 DUPLICADA).
    pub fn confirmar_recepcion(&self, s: &SolicitudRecepcion) -> Result<RecepcionOk, ApiError> {
        let cantidad = crate::validation::fmt_milli(s.cantidad_milli);
        // La cantidad viaja como número JSON exacto (texto decimal sin pasar por f64).
        let cantidad_json: serde_json::Number = cantidad
            .parse()
            .map_err(|_| ApiError::Validacion { detalle: "Cantidad inválida".into(), campos: HashMap::new() })?;
        let cuerpo = json!({
            "referenciaExterna": s.referencia,
            "usuario": s.usuario,
            "almacenId": s.almacen,
            "lineas": [{
                "sku": s.sku,
                "idOrden": s.orden,
                "nroLinea": s.nro_linea,
                "cantidadRecibida": cantidad_json,
                "unidad": s.unidad,
            }]
        });
        self.leer(
            self.agente
                .post(&self.url("/api/recepciones"))
                .set("Idempotency-Key", &s.referencia)
                .send_json(cuerpo),
        )
    }

    pub fn calcular_reposicion(&self, req: &ReposicionReq) -> Result<ReposicionResp, ApiError> {
        self.leer(self.agente.post(&self.url("/api/reposicion/calcular")).send_json(req))
    }

    pub fn consultar_asistente(&self, req: &AsistenteReq) -> Result<AsistenteResp, ApiError> {
        self.leer(self.agente_ia.post(&self.url("/api/asistente/consultar")).set("X-Rol", &self.rol).send_json(req))
    }

    // ---- A6: catálogo, proveedores, movimientos e inventario ----

    /// `GET /api/productos?incluirInactivos=true`: catálogo completo con estado.
    pub fn productos_todos(&self) -> Result<Vec<ProductoDet>, ApiError> {
        self.leer(self.agente.get(&self.url("/api/productos")).query("incluirInactivos", "true").call())
    }

    pub fn crear_producto(&self, p: &ProductoReq) -> Result<ProductoDet, ApiError> {
        self.leer(self.agente.post(&self.url("/api/productos")).send_json(p))
    }

    pub fn actualizar_producto(&self, sku: &str, p: &ProductoReq) -> Result<ProductoDet, ApiError> {
        self.leer(self.agente.put(&self.url(&format!("/api/productos/{sku}"))).send_json(p))
    }

    pub fn estado_producto(&self, sku: &str, estado: &str) -> Result<ProductoDet, ApiError> {
        self.leer(self.agente.request("PATCH", &self.url(&format!("/api/productos/{sku}/estado"))).send_json(json!({ "estado": estado })))
    }

    pub fn eliminar_producto(&self, sku: &str) -> Result<Operacion, ApiError> {
        self.leer(self.agente.delete(&self.url(&format!("/api/productos/{sku}"))).call())
    }

    pub fn unidades(&self) -> Result<Vec<CatalogoItem>, ApiError> {
        self.leer(self.agente.get(&self.url("/api/unidades")).call())
    }

    pub fn categorias(&self) -> Result<Vec<CatalogoItem>, ApiError> {
        self.leer(self.agente.get(&self.url("/api/categorias")).call())
    }

    pub fn proveedores(&self) -> Result<Vec<Proveedor>, ApiError> {
        self.leer(self.agente.get(&self.url("/api/proveedores")).call())
    }

    pub fn crear_proveedor(&self, p: &ProveedorReq) -> Result<Proveedor, ApiError> {
        self.leer(self.agente.post(&self.url("/api/proveedores")).send_json(p))
    }

    pub fn actualizar_proveedor(&self, id: i32, p: &ProveedorReq) -> Result<Proveedor, ApiError> {
        self.leer(self.agente.put(&self.url(&format!("/api/proveedores/{id}"))).send_json(p))
    }

    pub fn estado_proveedor(&self, id: i32, estado: &str) -> Result<Proveedor, ApiError> {
        self.leer(self.agente.request("PATCH", &self.url(&format!("/api/proveedores/{id}/estado"))).send_json(json!({ "estado": estado })))
    }

    pub fn eliminar_proveedor(&self, id: i32) -> Result<Operacion, ApiError> {
        self.leer(self.agente.delete(&self.url(&format!("/api/proveedores/{id}"))).call())
    }

    /// `POST /api/movimientos` (201 REGISTRADO, 200 DUPLICADO, 409 SALDO_INSUFICIENTE, 403 ajuste sin permiso).
    pub fn registrar_movimiento(&self, m: &MovimientoReq) -> Result<MovimientoResp, ApiError> {
        self.leer(self.agente.post(&self.url("/api/movimientos")).set("X-Rol", &self.rol).send_json(m))
    }

    pub fn historial(&self, sku: &str, almacen: &str) -> Result<Vec<MovimientoHist>, ApiError> {
        self.leer(self.agente.get(&self.url("/api/movimientos")).query("sku", sku).query("almacenId", almacen).query("limite", "50").call())
    }

    /// `GET /api/existencias?almacenId=`: saldo y alerta de todos los productos activos.
    pub fn existencias_almacen(&self, almacen: &str) -> Result<Vec<Existencia>, ApiError> {
        self.leer(self.agente.get(&self.url("/api/existencias")).query("almacenId", almacen).call())
    }

    fn leer<T: for<'de> Deserialize<'de>>(&self, r: Result<ureq::Response, ureq::Error>) -> Result<T, ApiError> {
        match r {
            Ok(resp) => resp
                .into_json::<T>()
                .map_err(|e| ApiError::Servidor(format!("Respuesta con formato inesperado: {e}"))),
            Err(ureq::Error::Status(code, resp)) => {
                let p: Problema = resp.into_json().unwrap_or_default();
                Err(traducir(code, p))
            }
            Err(ureq::Error::Transport(t)) => Err(ApiError::Red(t.to_string())),
        }
    }
}

fn traducir(code: u16, p: Problema) -> ApiError {
    let detalle = p.detail.clone().unwrap_or_else(|| format!("Error HTTP {code}"));
    match code {
        400 => ApiError::Validacion { detalle, campos: p.errores.unwrap_or_default() },
        404 => ApiError::NoEncontrado(detalle),
        403 | 409 | 422 => ApiError::Negocio { codigo: p.codigo.or(p.title).unwrap_or_else(|| "CONFLICTO".into()), detalle },
        _ => ApiError::Servidor(detalle),
    }
}

/// Asocia un campo del servidor (`lineas[0].cantidadRecibida`) con un campo del formulario.
pub fn campo_formulario(clave_servidor: &str) -> &'static str {
    if clave_servidor.ends_with("cantidadRecibida") {
        "cantidad"
    } else if clave_servidor.ends_with("referenciaExterna") {
        "referencia"
    } else if clave_servidor.ends_with("usuario") {
        "usuario"
    } else {
        "general"
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn traduce_409_con_codigo() {
        let p = Problema { title: Some("EXCEDE_PENDIENTE".into()), detail: Some("x".into()), codigo: Some("EXCEDE_PENDIENTE".into()), errores: None };
        assert_eq!(traducir(409, p), ApiError::Negocio { codigo: "EXCEDE_PENDIENTE".into(), detalle: "x".into() });
    }

    #[test]
    fn traduce_400_con_campos() {
        let mut m = HashMap::new();
        m.insert("lineas[0].cantidadRecibida".to_string(), "mala".to_string());
        let p = Problema { errores: Some(m), ..Default::default() };
        match traducir(400, p) {
            ApiError::Validacion { campos, .. } => assert_eq!(campos.len(), 1),
            otro => panic!("{otro:?}"),
        }
        assert_eq!(campo_formulario("lineas[0].cantidadRecibida"), "cantidad");
        assert_eq!(campo_formulario("referenciaExterna"), "referencia");
    }

    #[test]
    fn traduce_404_y_5xx() {
        assert!(matches!(traducir(404, Problema::default()), ApiError::NoEncontrado(_)));
        assert!(matches!(traducir(503, Problema::default()), ApiError::Servidor(_)));
    }

    // Prueba contra la API real (cargo test -- --ignored). Requiere la API Java en CONSTRUMAX_API (por defecto http://localhost:8080)
    // con la base recién creada (semilla V2) y SIN recepciones previas.
    #[test]
    #[ignore]
    fn flujo_e03_contra_api_real() {
        let base = std::env::var("CONSTRUMAX_API").unwrap_or_else(|_| "http://localhost:8080".into());
        let c = Cliente::nuevo(&base);

        let prods = c.productos().expect("productos");
        assert!(prods.iter().any(|p| p.sku == "P003"));

        let alm = c.almacenes().expect("almacenes");
        assert!(alm.iter().any(|a| a.id == "Central" && a.activo()));
        assert!(alm.iter().any(|a| a.id == "Sur" && !a.activo()));

        let lista = c.ordenes().expect("listado");
        assert!(lista.iter().any(|o| o.id == "OC-E02" && o.lineas_pendientes == 2));

        let o = c.orden("OC-E02").expect("orden");
        assert_eq!(o.estado, "APROBADA");
        assert_eq!(o.lineas[0].pendiente, 30.0);
        assert!(matches!(c.orden("NO-EXISTE"), Err(ApiError::NoEncontrado(_))));

        let sol = SolicitudRecepcion {
            referencia: "REC-T01".into(), usuario: "UALM-01".into(), almacen: "Central".into(),
            orden: "OC-E02".into(), nro_linea: 1, sku: "P001".into(), cantidad_milli: 18_000,
            unidad: Some("bolsas".into()),
        };
        assert_eq!(c.confirmar_recepcion(&sol).expect("E03").resultado, "CONFIRMADA");
        assert_eq!(c.confirmar_recepcion(&sol).expect("reintento").resultado, "DUPLICADA");

        let otra = SolicitudRecepcion { cantidad_milli: 5_000, ..sol.clone() };
        assert!(matches!(c.confirmar_recepcion(&otra),
            Err(ApiError::Negocio { ref codigo, .. }) if codigo == "CLAVE_REUTILIZADA"));

        let excede = SolicitudRecepcion { referencia: "REC-T02".into(), cantidad_milli: 31_000, ..sol };
        assert!(matches!(c.confirmar_recepcion(&excede),
            Err(ApiError::Negocio { ref codigo, .. }) if codigo == "EXCEDE_PENDIENTE"));

        let e = c.existencia("P001", "Central").expect("existencia");
        assert_eq!(e.fisico, 26.0);
        assert_eq!(c.orden("OC-E02").unwrap().lineas[0].pendiente, 12.0);
        let p3 = c.existencia("P003", "Central").unwrap();
        assert!(p3.alerta_reposicion && p3.disponible == 12.0);
    }

    #[test]
    fn sin_servidor_es_error_de_red() {
        let c = Cliente::nuevo("http://127.0.0.1:1");
        assert!(matches!(c.productos(), Err(ApiError::Red(_))));
    }
}

// Reposición y asistente

#[derive(Debug, Clone, Deserialize, serde::Serialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct ReposicionReq {
    pub sku: String,
    pub almacen_id: String,
    pub corte: Option<String>,
    pub demanda_diaria: Option<f64>,
    pub lead_time_dias: Option<i32>,
    pub stock_seguridad: Option<f64>,
    pub revision_dias: Option<i32>,
    pub minimo: Option<f64>,
    pub multiplo: Option<f64>,
    pub umbral_critico: Option<f64>,
    pub fisico_override: Option<f64>,
    pub comprometidos_override: Option<f64>,
    pub entradas_elegibles_override: Option<f64>,
}

#[derive(Debug, Clone, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct ReposicionResp {
    pub sku: Option<String>,
    pub nombre_producto: Option<String>,
    pub almacen_id: Option<String>,
    pub unidad: Option<String>,
    pub corte: Option<String>,
    pub fuente_datos: Option<String>,
    pub snapshot_id: Option<String>,
    pub fisico: Option<f64>,
    pub comprometidos: Option<f64>,
    pub disponible: Option<f64>,
    pub entradas_elegibles: Option<f64>,
    pub demanda_diaria: Option<f64>,
    pub lead_time_dias: Option<i32>,
    pub stock_seguridad: Option<f64>,
    pub revision_dias: Option<i32>,
    pub minimo: Option<f64>,
    pub multiplo: Option<f64>,
    pub punto_pedido: Option<f64>,
    pub umbral_critico: Option<f64>,
    pub posicion_proyectada_p: Option<f64>,
    pub punto_reposicion_s: Option<f64>,
    pub objetivo_cobertura_smax: Option<f64>,
    pub brecha: Option<f64>,
    pub alerta_stock: bool,
    pub alerta_critica: bool,
    pub debe_reponer: bool,
    pub decision: Option<String>,
    pub cantidad_sugerida_q: Option<f64>,
    pub motivo: Option<String>,
    pub faltantes: Option<Vec<String>>,
    pub invalidos: Option<Vec<String>>,
    pub politica: Option<String>,
}

#[derive(Debug, Clone, Deserialize, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AsistenteReq {
    pub tipo_consulta: String,
    pub sku: String,
    pub almacen_id: String,
    pub corte: Option<String>,
    pub pregunta: String,
    pub simular_fallo_ia: bool,
    pub datos_reposicion: Option<ReposicionReq>,
}

#[derive(Debug, Clone, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct AsistenteResp {
    pub modo: Option<String>,
    pub motivo_modo: Option<String>,
    pub tipo_consulta: Option<String>,
    pub sku: Option<String>,
    pub almacen_id: Option<String>,
    pub snapshot_id: Option<String>,
    pub corte: Option<String>,
    pub fuente_datos: Option<String>,
    pub respuesta: Option<String>,
    pub validacion_ia: bool,
    pub detalle_validacion_ia: Option<String>,
}

// A6: catálogo, proveedores y movimientos

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProductoDet {
    pub sku: String,
    pub nombre: String,
    pub id_categoria: Option<i32>,
    pub categoria: Option<String>,
    pub id_unidad: Option<i32>,
    pub unidad: Option<String>,
    pub punto_pedido: f64,
    pub estado: String,
}

#[derive(Debug, Clone, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ProductoReq {
    pub sku: Option<String>,
    pub nombre: String,
    pub id_categoria: Option<i32>,
    pub id_unidad: i32,
    pub punto_pedido: serde_json::Number,
}

#[derive(Debug, Clone, Deserialize)]
pub struct CatalogoItem {
    pub id: i32,
    pub nombre: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Proveedor {
    pub id: i32,
    pub razon_social: String,
    pub contacto: Option<String>,
    pub estado: String,
}

#[derive(Debug, Clone, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ProveedorReq {
    pub razon_social: String,
    pub contacto: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct Operacion {
    pub resultado: String,
    pub mensaje: Option<String>,
}

#[derive(Debug, Clone, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MovimientoReq {
    pub tipo: String,
    pub sku: String,
    pub almacen_id: String,
    /// Número JSON exacto (texto decimal validado, sin pasar por f64).
    pub cantidad: serde_json::Number,
    pub referencia: String,
    pub motivo: Option<String>,
    pub usuario: String,
    pub autorizado_por: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MovimientoResp {
    #[allow(dead_code)]
    pub id: Option<i64>,
    pub resultado: String,
    pub tipo: String,
    pub sku: String,
    pub almacen_id: String,
    pub cantidad: f64,
    pub saldo_anterior: f64,
    pub saldo_nuevo: f64,
    pub disponible: f64,
    pub punto_pedido: f64,
    pub alerta_reposicion: bool,
    pub mensaje: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MovimientoHist {
    #[allow(dead_code)]
    pub id: i64,
    pub fecha: String,
    pub tipo: String,
    pub efecto: f64,
    pub origen: Option<String>,
    pub referencia: String,
    pub usuario: Option<String>,
    pub autorizado_por: Option<String>,
}
