//! Simulación de compras de clientes y pedidos de reposición.
//!
//! Todo vive en memoria: parte del saldo real que informa la API y no escribe en la base.
//! Regla de alerta (RN-05): se abre una alerta cuando `disponible <= punto de pedido`.

use crate::api::Existencia;
use crate::validation::{f64_a_milli, fmt_milli};

#[derive(Debug, Clone)]
pub struct Item {
    pub sku: String,
    pub nombre: String,
    pub fisico: i64,
    pub comprometidos: i64,
    pub punto_pedido: i64,
}

impl Item {
    pub fn disponible(&self) -> i64 {
        self.fisico - self.comprometidos
    }

    pub fn en_alerta(&self) -> bool {
        self.disponible() <= self.punto_pedido
    }
}

impl From<&Existencia> for Item {
    fn from(e: &Existencia) -> Self {
        Item {
            sku: e.sku.clone(),
            nombre: e.nombre_producto.clone(),
            fisico: f64_a_milli(e.fisico),
            comprometidos: f64_a_milli(e.comprometidos),
            punto_pedido: f64_a_milli(e.punto_pedido),
        }
    }
}

#[derive(Debug, Clone)]
pub struct Compra {
    pub id: u32,
    pub hora: String,
    pub cliente: String,
    pub documento: String,
    pub sku: String,
    pub nombre: String,
    pub cantidad: i64,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum EstadoAlerta {
    /// Falta pedir reposición.
    Pendiente,
    /// Ya hay un pedido de reposición en camino.
    Atendida,
    /// El stock volvió por encima del punto de pedido.
    Cerrada,
}

impl EstadoAlerta {
    pub fn texto(self) -> &'static str {
        match self {
            EstadoAlerta::Pendiente => "PENDIENTE",
            EstadoAlerta::Atendida => "ATENDIDA",
            EstadoAlerta::Cerrada => "CERRADA",
        }
    }
}

#[derive(Debug, Clone)]
pub struct Alerta {
    pub id: u32,
    pub hora: String,
    pub sku: String,
    pub nombre: String,
    pub motivo: String,
    pub estado: EstadoAlerta,
}

impl Alerta {
    pub fn abierta(&self) -> bool {
        self.estado != EstadoAlerta::Cerrada
    }
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum EstadoPedido {
    EnCamino,
    Recibido,
}

#[derive(Debug, Clone)]
pub struct Pedido {
    pub id: u32,
    pub hora: String,
    pub referencia: String,
    pub sku: String,
    pub nombre: String,
    pub proveedor: String,
    pub cantidad: i64,
    pub estado: EstadoPedido,
}

/// Qué pasó al registrar una compra.
#[derive(Debug, PartialEq)]
pub struct ResultadoCompra {
    pub compra_id: u32,
    pub disponible: i64,
    pub alerta_nueva: bool,
}

#[derive(Debug, Default)]
pub struct Simulacion {
    pub items: Vec<Item>,
    pub compras: Vec<Compra>,
    pub alertas: Vec<Alerta>,
    pub pedidos: Vec<Pedido>,
    sig_id: u32,
}

impl Simulacion {
    /// Reinicia la simulación con el saldo que informa la API.
    pub fn cargar(&mut self, existencias: &[Existencia]) {
        *self = Simulacion { items: existencias.iter().map(Item::from).collect(), ..Default::default() };
    }

    fn nuevo_id(&mut self) -> u32 {
        self.sig_id += 1;
        self.sig_id
    }

    pub fn item(&self, sku: &str) -> Option<&Item> {
        self.items.iter().find(|i| i.sku == sku)
    }

    pub fn alertas_abiertas(&self) -> usize {
        self.alertas.iter().filter(|a| a.abierta()).count()
    }

    /// Cantidad de pedidos de reposición todavía sin recibir para un SKU.
    pub fn en_camino(&self, sku: &str) -> i64 {
        self.pedidos.iter().filter(|p| p.sku == sku && p.estado == EstadoPedido::EnCamino).map(|p| p.cantidad).sum()
    }

    /// Registra la compra de un cliente. El saldo se descuenta y se evalúa la alerta.
    pub fn comprar(
        &mut self,
        cliente: &str,
        documento: &str,
        sku: &str,
        cantidad: i64,
        hora: &str,
    ) -> Result<ResultadoCompra, String> {
        let idx = self.items.iter().position(|i| i.sku == sku).ok_or("Producto desconocido.")?;
        if cantidad <= 0 {
            return Err("La cantidad debe ser mayor que cero.".into());
        }
        let disponible = self.items[idx].disponible();
        if cantidad > disponible {
            return Err(format!("Stock insuficiente: disponible {}.", fmt_milli(disponible)));
        }
        self.items[idx].fisico -= cantidad;
        let (nombre, disponible) = (self.items[idx].nombre.clone(), self.items[idx].disponible());
        let compra_id = self.nuevo_id();
        self.compras.push(Compra {
            id: compra_id,
            hora: hora.into(),
            cliente: cliente.into(),
            documento: documento.into(),
            sku: sku.into(),
            nombre,
            cantidad,
        });
        let alerta_nueva = self.evaluar_alerta(idx, hora);
        Ok(ResultadoCompra { compra_id, disponible, alerta_nueva })
    }

    /// Abre una alerta si el producto llegó a su punto de pedido y no tiene una abierta.
    fn evaluar_alerta(&mut self, idx: usize, hora: &str) -> bool {
        let item = self.items[idx].clone();
        if !item.en_alerta() || self.alertas.iter().any(|a| a.sku == item.sku && a.abierta()) {
            return false;
        }
        let motivo = if item.disponible() <= 0 {
            format!("Sin stock. Punto de pedido: {}.", fmt_milli(item.punto_pedido))
        } else {
            format!(
                "Disponible {} <= punto de pedido {}.",
                fmt_milli(item.disponible()),
                fmt_milli(item.punto_pedido)
            )
        };
        let id = self.nuevo_id();
        self.alertas.push(Alerta {
            id,
            hora: hora.into(),
            sku: item.sku,
            nombre: item.nombre,
            motivo,
            estado: EstadoAlerta::Pendiente,
        });
        true
    }

    /// Registra un pedido de reposición. Las alertas pendientes del SKU pasan a atendidas.
    pub fn pedir_reposicion(
        &mut self,
        sku: &str,
        proveedor: &str,
        referencia: &str,
        cantidad: i64,
        hora: &str,
    ) -> Result<u32, String> {
        let nombre = self.item(sku).ok_or("Producto desconocido.")?.nombre.clone();
        if cantidad <= 0 {
            return Err("La cantidad debe ser mayor que cero.".into());
        }
        if self.pedidos.iter().any(|p| p.referencia == referencia) {
            return Err("Ya existe un pedido con esa referencia.".into());
        }
        let id = self.nuevo_id();
        self.pedidos.push(Pedido {
            id,
            hora: hora.into(),
            referencia: referencia.into(),
            sku: sku.into(),
            nombre,
            proveedor: proveedor.into(),
            cantidad,
            estado: EstadoPedido::EnCamino,
        });
        for a in self.alertas.iter_mut().filter(|a| a.sku == sku && a.estado == EstadoAlerta::Pendiente) {
            a.estado = EstadoAlerta::Atendida;
        }
        Ok(id)
    }

    /// Recibe un pedido: suma al saldo y cierra la alerta si el stock se recuperó.
    /// Si sigue bajo el punto de pedido, la alerta vuelve a pendiente.
    pub fn recibir_pedido(&mut self, id: u32) -> Result<(), String> {
        let p = self.pedidos.iter_mut().find(|p| p.id == id).ok_or("Pedido desconocido.")?;
        if p.estado == EstadoPedido::Recibido {
            return Err("El pedido ya fue recibido.".into());
        }
        p.estado = EstadoPedido::Recibido;
        let (sku, cantidad) = (p.sku.clone(), p.cantidad);
        let idx = self.items.iter().position(|i| i.sku == sku).ok_or("Producto desconocido.")?;
        self.items[idx].fisico += cantidad;
        let recuperado = !self.items[idx].en_alerta();
        let hay_otro_en_camino = self.en_camino(&sku) > 0;
        for a in self.alertas.iter_mut().filter(|a| a.sku == sku && a.abierta()) {
            a.estado = if recuperado {
                EstadoAlerta::Cerrada
            } else if hay_otro_en_camino {
                EstadoAlerta::Atendida
            } else {
                EstadoAlerta::Pendiente
            };
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sim() -> Simulacion {
        let mut s = Simulacion::default();
        s.items = vec![
            Item { sku: "P001".into(), nombre: "Cemento".into(), fisico: 30_000, comprometidos: 0, punto_pedido: 15_000 },
            Item { sku: "P003".into(), nombre: "Tubo PVC".into(), fisico: 16_000, comprometidos: 4_000, punto_pedido: 18_000 },
        ];
        s
    }

    #[test]
    fn compra_descuenta_y_no_alerta_sobre_el_punto() {
        let mut s = sim();
        let r = s.comprar("Ana", "1234567", "P001", 10_000, "10:00:00").unwrap();
        assert_eq!(r, ResultadoCompra { compra_id: 1, disponible: 20_000, alerta_nueva: false });
        assert!(s.alertas.is_empty());
    }

    #[test]
    fn compra_que_llega_al_punto_genera_una_sola_alerta() {
        let mut s = sim();
        assert!(s.comprar("Ana", "1234567", "P001", 15_000, "10:00:00").unwrap().alerta_nueva);
        assert!(!s.comprar("Ana", "1234567", "P001", 1_000, "10:01:00").unwrap().alerta_nueva);
        assert_eq!(s.alertas.len(), 1);
        assert_eq!(s.alertas[0].estado, EstadoAlerta::Pendiente);
    }

    #[test]
    fn producto_que_ya_nace_en_alerta_la_genera_con_la_primera_compra() {
        let mut s = sim();
        assert!(s.comprar("Ana", "1234567", "P003", 1_000, "10:00:00").unwrap().alerta_nueva);
    }

    #[test]
    fn rechaza_mas_que_el_disponible() {
        let mut s = sim();
        assert!(s.comprar("Ana", "1234567", "P003", 12_001, "10:00:00").is_err());
        assert_eq!(s.item("P003").unwrap().fisico, 16_000);
        assert!(s.compras.is_empty());
        assert!(s.comprar("Ana", "1234567", "NOPE", 1_000, "10:00:00").is_err());
        assert!(s.comprar("Ana", "1234567", "P001", 0, "10:00:00").is_err());
    }

    #[test]
    fn pedido_atiende_la_alerta_y_la_recepcion_la_cierra() {
        let mut s = sim();
        s.comprar("Ana", "1234567", "P001", 20_000, "10:00:00").unwrap();
        let id = s.pedir_reposicion("P001", "Proveedor", "PED-1", 30_000, "10:05:00").unwrap();
        assert_eq!(s.alertas[0].estado, EstadoAlerta::Atendida);
        assert_eq!(s.en_camino("P001"), 30_000);
        s.recibir_pedido(id).unwrap();
        assert_eq!(s.item("P001").unwrap().fisico, 40_000);
        assert_eq!(s.alertas[0].estado, EstadoAlerta::Cerrada);
        assert_eq!(s.en_camino("P001"), 0);
        assert!(s.recibir_pedido(id).is_err());
    }

    #[test]
    fn recepcion_insuficiente_reabre_la_alerta() {
        let mut s = sim();
        s.comprar("Ana", "1234567", "P001", 25_000, "10:00:00").unwrap();
        let id = s.pedir_reposicion("P001", "Proveedor", "PED-1", 5_000, "10:05:00").unwrap();
        s.recibir_pedido(id).unwrap();
        assert_eq!(s.alertas[0].estado, EstadoAlerta::Pendiente);
    }

    #[test]
    fn referencia_de_pedido_no_se_repite() {
        let mut s = sim();
        s.pedir_reposicion("P001", "Proveedor", "PED-1", 5_000, "10:05:00").unwrap();
        assert!(s.pedir_reposicion("P001", "Proveedor", "PED-1", 5_000, "10:06:00").is_err());
    }

    #[test]
    fn nueva_alerta_tras_cerrar_la_anterior() {
        let mut s = sim();
        s.comprar("Ana", "1234567", "P001", 20_000, "10:00:00").unwrap();
        let id = s.pedir_reposicion("P001", "Proveedor", "PED-1", 30_000, "10:05:00").unwrap();
        s.recibir_pedido(id).unwrap();
        assert!(s.comprar("Luis", "7654321", "P001", 30_000, "10:10:00").unwrap().alerta_nueva);
        assert_eq!(s.alertas.len(), 2);
    }
}
