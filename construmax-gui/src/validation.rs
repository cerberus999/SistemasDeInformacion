//! Validación de formato del lado del cliente.
//!
//! El cliente solo valida formato. Pendiente, permisos, duplicados y saldo los decide
//! el servidor. Las cantidades se manejan como enteros en milésimas (`i64`) para no usar
//! `f64` en inventario; coincide con `NUMERIC(12,3)` de la base.

use std::time::{SystemTime, UNIX_EPOCH};

pub const MAX_REFERENCIA: usize = 40;
pub const MAX_USUARIO: usize = 100;
const MAX_ENTEROS: usize = 9;
const MAX_DECIMALES: usize = 3;

fn solo_caracteres_id(s: &str) -> bool {
    s.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-'))
}

/// Referencia de recepción (clave de idempotencia). Mismo formato que valida el servidor.
pub fn validar_referencia(txt: &str) -> Result<String, String> {
    let t = txt.trim().to_uppercase();
    if t.is_empty() {
        return Err("La referencia es obligatoria.".into());
    }
    if t.len() > MAX_REFERENCIA {
        return Err(format!("Máximo {MAX_REFERENCIA} caracteres."));
    }
    if !solo_caracteres_id(&t) {
        return Err("Solo letras, números, punto, guion y guion bajo.".into());
    }
    Ok(t)
}

pub fn validar_usuario(txt: &str) -> Result<String, String> {
    let t = txt.trim();
    if t.is_empty() {
        return Err("El usuario es obligatorio.".into());
    }
    if t.chars().count() > MAX_USUARIO {
        return Err(format!("Máximo {MAX_USUARIO} caracteres."));
    }
    if t.chars().any(char::is_control) {
        return Err("Contiene caracteres no permitidos.".into());
    }
    Ok(t.to_string())
}

/// Nombre de persona: letras (con tildes), espacios, punto, apóstrofo y guion; 2 a 80 caracteres.
pub fn validar_nombre_cliente(txt: &str) -> Result<String, String> {
    let t = txt.split_whitespace().collect::<Vec<_>>().join(" ");
    if t.is_empty() {
        return Err("El nombre del cliente es obligatorio.".into());
    }
    let n = t.chars().count();
    if n < 2 {
        return Err("Mínimo 2 caracteres.".into());
    }
    if n > 80 {
        return Err("Máximo 80 caracteres.".into());
    }
    if !t.chars().any(char::is_alphabetic) || !t.chars().all(|c| c.is_alphabetic() || matches!(c, ' ' | '.' | '\'' | '-')) {
        return Err("Solo letras, espacios, punto, apóstrofo y guion.".into());
    }
    Ok(t)
}

/// Documento del cliente (CI o NIT): 5 a 12 dígitos, con complemento opcional (`1234567-1A`).
pub fn validar_documento(txt: &str) -> Result<String, String> {
    let t = txt.trim().to_uppercase();
    if t.is_empty() {
        return Err("El CI o NIT es obligatorio.".into());
    }
    let (num, comp) = match t.split_once('-') {
        Some((n, c)) => (n, Some(c)),
        None => (t.as_str(), None),
    };
    if !num.chars().all(|c| c.is_ascii_digit()) || !(5..=12).contains(&num.len()) {
        return Err("Debe tener de 5 a 12 dígitos (ej.: 1234567 o 1234567-1A).".into());
    }
    if let Some(c) = comp {
        if c.is_empty() || c.len() > 2 || !c.chars().all(|c| c.is_ascii_alphanumeric()) {
            return Err("Complemento inválido: 1 o 2 letras/números.".into());
        }
    }
    Ok(t)
}

/// Texto libre corto (proveedor, motivo): entre `min` y `max` caracteres, sin control.
pub fn validar_texto(txt: &str, etiqueta: &str, min: usize, max: usize) -> Result<String, String> {
    let t = txt.split_whitespace().collect::<Vec<_>>().join(" ");
    if t.is_empty() {
        return Err(format!("{etiqueta} es obligatorio."));
    }
    let n = t.chars().count();
    if n < min {
        return Err(format!("Mínimo {min} caracteres."));
    }
    if n > max {
        return Err(format!("Máximo {max} caracteres."));
    }
    if t.chars().any(char::is_control) {
        return Err("Contiene caracteres no permitidos.".into());
    }
    Ok(t)
}

/// Cantidad de una compra o pedido. `max_milli` es el tope (disponible) si aplica.
pub fn validar_cantidad_limite(txt: &str, max_milli: Option<i64>, unidad: &str) -> Result<i64, String> {
    if txt.trim().is_empty() {
        return Err("Ingrese la cantidad.".into());
    }
    let m = parse_cantidad(txt)?;
    match max_milli {
        Some(max) if m > max => Err(format!("Supera lo disponible ({} {unidad}).", fmt_milli(max)).trim_end().to_string()),
        _ => Ok(m),
    }
}

/// Interpreta una cantidad escrita por una persona y la devuelve en milésimas.
///
/// Acepta coma o punto decimal. Rechaza vacío, negativos, notación científica,
/// separadores de miles, más de 3 decimales y más de 9 enteros.
pub fn parse_cantidad(txt: &str) -> Result<i64, String> {
    let t = txt.trim();
    if t.is_empty() {
        return Err("Ingrese la cantidad recibida.".into());
    }
    if t.starts_with('-') {
        return Err("La cantidad no puede ser negativa.".into());
    }
    let t = t.replace(',', ".");
    if t.matches('.').count() > 1 {
        return Err("Use un solo separador decimal.".into());
    }
    let (ent, dec) = match t.split_once('.') {
        Some((e, d)) => (e, d),
        None => (t.as_str(), ""),
    };
    let digitos = |s: &str| s.chars().all(|c| c.is_ascii_digit());
    if ent.is_empty() && dec.is_empty() || !digitos(ent) || !digitos(dec) {
        return Err("Solo números (ej.: 18 o 18,5).".into());
    }
    if ent.len() > MAX_ENTEROS {
        return Err(format!("Máximo {MAX_ENTEROS} dígitos enteros."));
    }
    if dec.len() > MAX_DECIMALES {
        return Err(format!("Máximo {MAX_DECIMALES} decimales."));
    }
    let ent_v: i64 = if ent.is_empty() { 0 } else { ent.parse().map_err(|_| "Número inválido.".to_string())? };
    let mut dec_s = dec.to_string();
    while dec_s.len() < MAX_DECIMALES {
        dec_s.push('0');
    }
    let dec_v: i64 = dec_s.parse().map_err(|_| "Número inválido.".to_string())?;
    let milli = ent_v * 1000 + dec_v;
    if milli <= 0 {
        return Err("La cantidad debe ser mayor que cero.".into());
    }
    Ok(milli)
}

/// Cantidad de un AJUSTE: admite signo (`-2` faltante, `3` o `+3` sobrante) pero no cero (RF-11).
pub fn parse_cantidad_ajuste(txt: &str) -> Result<i64, String> {
    let t = txt.trim();
    let (neg, resto) = match t.strip_prefix('-') {
        Some(r) => (true, r),
        None => (false, t.strip_prefix('+').unwrap_or(t)),
    };
    let m = parse_cantidad(resto).map_err(|e| if resto.trim().is_empty() { "Ingrese la cantidad del ajuste (ej.: -2 o 3).".to_string() } else { e })?;
    Ok(if neg { -m } else { m })
}

/// Valor no negativo (admite 0), p. ej. el punto de pedido.
pub fn parse_no_negativo(txt: &str) -> Result<i64, String> {
    let t = txt.trim();
    if t.starts_with('-') {
        return Err("No puede ser negativo.".into());
    }
    if !t.is_empty() && t.replace(',', ".").chars().all(|c| c == '0' || c == '.') {
        return Ok(0);
    }
    parse_cantidad(t).map_err(|e| if t.is_empty() { "Ingrese un valor (0 o más).".into() } else { e })
}

/// SKU: 1 a 20 caracteres, letras, dígitos y guiones; se normaliza a mayúsculas (RF-01).
pub fn validar_sku(txt: &str) -> Result<String, String> {
    let t = txt.trim();
    if t.is_empty() {
        return Err("Ingrese el SKU.".into());
    }
    if t.chars().count() > 20 {
        return Err("Máximo 20 caracteres.".into());
    }
    if !t.chars().all(|c| c.is_ascii_alphanumeric() || c == '-') {
        return Err("Solo letras, dígitos y guiones.".into());
    }
    Ok(t.to_uppercase())
}

/// Milésimas -> número JSON exacto para enviar a la API.
pub fn milli_a_json(m: i64) -> serde_json::Number {
    fmt_milli(m).parse().expect("fmt_milli produce un decimal válido")
}

/// Milésimas -> texto sin ceros sobrantes (`18000` -> `18`, `18500` -> `18.5`).
pub fn fmt_milli(m: i64) -> String {
    let signo = if m < 0 { "-" } else { "" };
    let a = m.abs();
    let (e, d) = (a / 1000, a % 1000);
    if d == 0 {
        format!("{signo}{e}")
    } else {
        let d = format!("{d:03}");
        format!("{signo}{e}.{}", d.trim_end_matches('0'))
    }
}

/// Convierte el número JSON del servidor (BigDecimal) a milésimas.
pub fn f64_a_milli(v: f64) -> i64 {
    (v * 1000.0).round() as i64
}

/// Valida la cantidad contra el pendiente informado por el servidor.
/// Es una ayuda de captura: el servidor vuelve a verificar con bloqueo.
pub fn validar_cantidad_contra_pendiente(txt: &str, pendiente_milli: i64) -> Result<i64, String> {
    let m = parse_cantidad(txt)?;
    if m > pendiente_milli {
        return Err(format!("Supera el pendiente ({}).", fmt_milli(pendiente_milli)));
    }
    Ok(m)
}

// Tiempo (sin dependencias externas)

fn civil_desde_dias(z: i64) -> (i64, u32, u32) {
    let z = z + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z.rem_euclid(146_097);
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let y = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = (doy - (153 * mp + 2) / 5 + 1) as u32;
    let m = if mp < 10 { mp + 3 } else { mp - 9 } as u32;
    (if m <= 2 { y + 1 } else { y }, m, d)
}

/// (año, mes, día, hora, min, seg) en hora de Bolivia (UTC-4, sin horario de verano).
fn ahora_bolivia() -> (i64, u32, u32, u32, u32, u32) {
    let s = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs() as i64).unwrap_or(0) - 4 * 3600;
    let (y, m, d) = civil_desde_dias(s.div_euclid(86_400));
    let r = s.rem_euclid(86_400);
    (y, m, d, (r / 3600) as u32, ((r % 3600) / 60) as u32, (r % 60) as u32)
}

/// Texto de corte para mostrar, ej.: `2026-12-12 18:00:00 (America/La_Paz)`.
pub fn corte_ahora() -> String {
    let (y, mo, d, h, mi, s) = ahora_bolivia();
    format!("{y:04}-{mo:02}-{d:02} {h:02}:{mi:02}:{s:02} (America/La_Paz)")
}

/// Hora local para mostrar en listados, ej.: `18:05:09`.
pub fn hora_ahora() -> String {
    let (_, _, _, h, mi, s) = ahora_bolivia();
    format!("{h:02}:{mi:02}:{s:02}")
}

/// Referencia con prefijo, única en la práctica: `PREFIJO-YYYYMMDD-HHMMSS-XXXX`.
pub fn generar_referencia_con(prefijo: &str) -> String {
    let (y, mo, d, h, mi, s) = ahora_bolivia();
    let nanos = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.subsec_nanos()).unwrap_or(0);
    format!("{prefijo}-{y:04}{mo:02}{d:02}-{h:02}{mi:02}{s:02}-{:04X}", nanos & 0xFFFF)
}

/// Referencia sugerida para recepciones: `REC-YYYYMMDD-HHMMSS-XXXX`.
pub fn generar_referencia() -> String {
    generar_referencia_con("REC")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cantidad_valida() {
        assert_eq!(parse_cantidad("18"), Ok(18_000));
        assert_eq!(parse_cantidad(" 18,5 "), Ok(18_500));
        assert_eq!(parse_cantidad("0.001"), Ok(1));
        assert_eq!(parse_cantidad(".5"), Ok(500));
        assert_eq!(parse_cantidad("999999999.999"), Ok(999_999_999_999));
    }

    #[test]
    fn cantidad_invalida() {
        for malo in ["", " ", "0", "0,000", "-3", "1e3", "abc", "1.2.3", "1,2,3", "1.2345", "1234567890", ".", "1 000", "+5"] {
            assert!(parse_cantidad(malo).is_err(), "debía fallar: {malo:?}");
        }
    }

    #[test]
    fn contra_pendiente() {
        assert_eq!(validar_cantidad_contra_pendiente("18", 30_000), Ok(18_000));
        assert_eq!(validar_cantidad_contra_pendiente("30", 30_000), Ok(30_000));
        assert!(validar_cantidad_contra_pendiente("31", 30_000).is_err());
    }

    #[test]
    fn formato_milli() {
        assert_eq!(fmt_milli(18_000), "18");
        assert_eq!(fmt_milli(18_500), "18.5");
        assert_eq!(fmt_milli(1), "0.001");
        assert_eq!(fmt_milli(12_340), "12.34");
        assert_eq!(f64_a_milli(30.0), 30_000);
        assert_eq!(f64_a_milli(0.001), 1);
    }

    #[test]
    fn identificadores() {
        assert!(validar_referencia(&"A".repeat(41)).is_err());
        assert_eq!(validar_referencia("rec-t01"), Ok("REC-T01".into()));
        assert!(validar_usuario("   ").is_err());
        assert!(validar_usuario("UALM-01").is_ok());
        assert!(validar_usuario("a\nb").is_err());
    }

    #[test]
    fn cliente_y_documento() {
        assert_eq!(validar_nombre_cliente("  José   Pérez-Gómez "), Ok("José Pérez-Gómez".into()));
        for malo in ["", " ", "A", "Ana2", "<b>", "123"] {
            assert!(validar_nombre_cliente(malo).is_err(), "{malo:?}");
        }
        assert_eq!(validar_documento("1234567"), Ok("1234567".into()));
        assert_eq!(validar_documento("1234567-1a"), Ok("1234567-1A".into()));
        for malo in ["", "1234", "1234567890123", "12a4567", "1234567-", "1234567-ABC", "1234567-1-2"] {
            assert!(validar_documento(malo).is_err(), "{malo:?}");
        }
    }

    #[test]
    fn cantidad_con_limite() {
        assert_eq!(validar_cantidad_limite("3", Some(8_000), "bolsas"), Ok(3_000));
        assert_eq!(validar_cantidad_limite("8", Some(8_000), "bolsas"), Ok(8_000));
        assert!(validar_cantidad_limite("9", Some(8_000), "bolsas").is_err());
        assert!(validar_cantidad_limite("", None, "").is_err());
        assert_eq!(validar_cantidad_limite("50", None, ""), Ok(50_000));
    }

    #[test]
    fn texto_corto() {
        assert!(validar_texto(" ", "El proveedor", 2, 100).is_err());
        assert!(validar_texto("A", "El proveedor", 2, 100).is_err());
        assert_eq!(validar_texto(" Proveedor  Demo ", "El proveedor", 2, 100), Ok("Proveedor Demo".into()));
    }

    #[test]
    fn referencia_generada_es_valida() {
        let r = generar_referencia();
        assert!(validar_referencia(&r).is_ok(), "{r}");
        assert!(r.len() <= MAX_REFERENCIA);
    }

    #[test]
    fn fecha_civil() {
        assert_eq!(civil_desde_dias(0), (1970, 1, 1));
        assert_eq!(civil_desde_dias(20_800), (2026, 12, 13));
        assert_eq!(civil_desde_dias(20_804), (2026, 12, 17));
        assert_eq!(civil_desde_dias(19_782), (2024, 2, 29)); // año bisiesto
    }

    #[test]
    fn ajuste_con_signo() {
        assert_eq!(parse_cantidad_ajuste("-2"), Ok(-2_000));
        assert_eq!(parse_cantidad_ajuste("+3,5"), Ok(3_500));
        assert_eq!(parse_cantidad_ajuste("4"), Ok(4_000));
        for malo in ["", "0", "-0", "--2", "-", "abc"] {
            assert!(parse_cantidad_ajuste(malo).is_err(), "{malo}");
        }
    }

    #[test]
    fn punto_de_pedido_admite_cero() {
        assert_eq!(parse_no_negativo("0"), Ok(0));
        assert_eq!(parse_no_negativo("15"), Ok(15_000));
        assert!(parse_no_negativo("-1").is_err());
        assert!(parse_no_negativo("").is_err());
    }

    #[test]
    fn sku_normalizado() {
        assert_eq!(validar_sku(" p010 "), Ok("P010".into()));
        assert!(validar_sku("").is_err());
        assert!(validar_sku("P 01").is_err());
        assert!(validar_sku(&"A".repeat(21)).is_err());
    }

    #[test]
    fn json_exacto() {
        assert_eq!(milli_a_json(-2_000).to_string(), "-2");
        assert_eq!(milli_a_json(18_500).to_string(), "18.5");
    }
}
