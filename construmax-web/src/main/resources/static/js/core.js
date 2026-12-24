/* Núcleo del frontend: sesión, API, escape de HTML, toasts, modales y formularios. */
'use strict';

/** Registro de vistas: nombre -> { perm, render(contenedor) }. Lo completan los archivos views-*.js. */
const VIEWS = {};

/* ---------- HTML seguro ---------- */
class Raw { constructor(s) { this.s = s; } toString() { return this.s; } }
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const raw = s => new Raw(s);
/** Plantilla que escapa todo valor interpolado salvo fragmentos creados con html`` o raw(). */
function html(strings, ...vals) {
  const part = v => v instanceof Raw ? v.s : Array.isArray(v) ? v.map(part).join('') : esc(v);
  return new Raw(strings.reduce((a, s, i) => a + s + (i < vals.length ? part(vals[i]) : ''), ''));
}
const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];
function mount(el, content) { el.innerHTML = content instanceof Raw ? content.s : esc(content); }

/* ---------- Formato ---------- */
const fmt = n => n === null || n === undefined || n === '' ? '—' : new Intl.NumberFormat('es', { maximumFractionDigits: 3 }).format(Number(n));
const money = n => n === null || n === undefined ? '—' : new Intl.NumberFormat('es', { minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(Number(n));
const fdate = s => { if (!s) return '—'; const d = new Date(s); return isNaN(d) ? '—' : d.toLocaleString('es', { dateStyle: 'short', timeStyle: 'short' }); };
const badge = (text, kind = '') => html`<span class="badge ${kind}">${text}</span>`;
const ESTADOS = {
  NORMAL: ['Normal', 'ok'], BAJO_STOCK: ['Bajo stock', 'warn'], AGOTADO: ['Agotado', 'err'], SIN_PUNTO_CONFIGURADO: ['Sin punto', 'gray'],
  PENDIENTE: ['Pendiente', 'warn'], ASIGNADA: ['Asignada', ''], EN_ATENCION: ['En atención', ''], ATENDIDA: ['Atendida', 'ok'], REABIERTA: ['Reabierta', 'err'], APROBADO: ['Aprobado', 'ok'], RECHAZADO: ['Rechazado', 'err'],
  SIN_DIFERENCIA: ['Sin diferencia', 'ok'], EN_REVISION: ['En revisión', 'warn'], LISTA: ['Lista', 'ok'], CONFIRMADA: ['Confirmada', 'ok'], CANCELADA: ['Cancelada', 'gray'],
  ACTIVO: ['Activo', 'ok'], INACTIVO: ['Inactivo', 'gray'], APROBADA: ['Aprobada', 'ok'], BORRADOR: ['Borrador', 'gray'], RECIBIDA: ['Recibida', 'ok'], CERRADA: ['Cerrada', 'gray'], ANULADA: ['Anulada', 'err'],
  ENTRADA: ['Entrada', 'ok'], SALIDA: ['Salida', 'err'], AJUSTE: ['Ajuste', 'warn'], APERTURA: ['Apertura', 'gray'],
};
const estadoBadge = e => { const [t, k] = ESTADOS[e] || [e, 'gray']; return badge(t, k); };

/* ---------- Sesión ---------- */
const session = {
  get token() { return sessionStorage.getItem('cm_token'); },
  set token(v) { v ? sessionStorage.setItem('cm_token', v) : sessionStorage.removeItem('cm_token'); },
  user: null,
  can(p) { return !!this.user && this.user.permisos.includes(p); },
};

/* ---------- API ---------- */
class ApiError extends Error {
  constructor(status, body) {
    super(body && (body.detail || body.title) || 'Error de comunicación con el servidor');
    this.status = status; this.body = body || {}; this.codigo = body && (body.codigo || body.title);
    this.campos = body && body.errores;
  }
}
async function api(method, path, body, extraHeaders) {
  const headers = { Accept: 'application/json', ...(extraHeaders || {}) };
  if (session.token) headers.Authorization = 'Bearer ' + session.token;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  let res;
  try { res = await fetch('/api' + path, { method, headers, body: body !== undefined ? JSON.stringify(body) : undefined }); }
  catch (e) { throw new ApiError(0, { detail: 'No hay conexión con el servidor. Verifique que la API esté en ejecución.' }); }
  let data = null;
  const text = await res.text();
  if (text) { try { data = JSON.parse(text); } catch { data = { detail: text.slice(0, 200) }; } }
  if (res.status === 401 && path !== '/auth/login') { session.token = null; session.user = null; location.hash = '#/login'; window.dispatchEvent(new Event('cm-logout')); }
  if (!res.ok) throw new ApiError(res.status, data);
  return { status: res.status, data };
}
const GET = async p => (await api('GET', p)).data;
const POST = async (p, b) => (await api('POST', p, b ?? {})).data;
const PUT = async (p, b) => (await api('PUT', p, b)).data;
const DEL = async p => (await api('DELETE', p)).data;
const qs = o => { const q = new URLSearchParams(); Object.entries(o).forEach(([k, v]) => { if (v !== '' && v !== null && v !== undefined) q.set(k, v); }); const s = q.toString(); return s ? '?' + s : ''; };

/* ---------- Toasts ---------- */
function toast(type, title, msg) {
  const box = $('#toasts');
  const el = document.createElement('div');
  el.className = 'toast ' + type;
  el.setAttribute('role', type === 'error' ? 'alert' : 'status');
  el.innerHTML = `<div><div class="t-title">${esc(title)}</div>${msg ? `<div class="small">${esc(msg)}</div>` : ''}</div><button aria-label="Cerrar">×</button>`;
  el.querySelector('button').onclick = () => el.remove();
  box.appendChild(el);
  setTimeout(() => el.remove(), type === 'error' ? 9000 : 5500);
}
const ok = (t, m) => toast('success', t, m);
const warn = (t, m) => toast('warning', t, m);
const fail = (e, titulo) => {
  if (e instanceof ApiError && e.status === 401) return;
  const t = titulo || (e.status === 403 ? 'Sin permiso' : e.status === 409 ? 'Conflicto' : e.status === 422 ? 'Operación rechazada' : e.status === 400 ? 'Datos inválidos' : 'Error');
  toast(e.status === 409 || e.status === 422 || e.status === 403 ? 'warning' : 'error', t, e.message);
};

/* ---------- Modal y formularios ---------- */
function modal({ title, body, footer, wide }) {
  const ov = document.createElement('div');
  ov.className = 'overlay';
  ov.innerHTML = `<div class="modal" role="dialog" aria-modal="true" aria-label="${esc(title)}" ${wide ? 'style="width:min(960px,100%)"' : ''}>
    <header><h2>${esc(title)}</h2><button class="x" aria-label="Cerrar">×</button></header><div class="body"></div><footer></footer></div>`;
  document.body.appendChild(ov);
  const close = () => { ov.remove(); document.removeEventListener('keydown', onKey); };
  const onKey = e => { if (e.key === 'Escape') close(); };
  document.addEventListener('keydown', onKey);
  ov.querySelector('.x').onclick = close;
  ov.addEventListener('mousedown', e => { if (e.target === ov) close(); });
  if (body) mount(ov.querySelector('.body'), body);
  const f = ov.querySelector('footer');
  if (footer) mount(f, footer); else f.remove();
  return { el: ov, body: ov.querySelector('.body'), footer: f, close };
}
function confirmDialog(title, message, okText = 'Confirmar', danger = false) {
  return new Promise(resolve => {
    const m = modal({ title, body: html`<p>${message}</p>`, footer: html`<button class="btn ghost" data-r="0">Cancelar</button><button class="btn ${danger ? 'danger' : ''}" data-r="1">${okText}</button>` });
    m.footer.addEventListener('click', e => { const b = e.target.closest('[data-r]'); if (b) { m.close(); resolve(b.dataset.r === '1'); } });
  });
}

/**
 * Formulario modal con validación en cliente.
 * fields: [{name,label,type,required,options:[{v,t}],validate(valor,valores),help,value,max,full,placeholder,step,min}]
 */
function formModal({ title, fields, submitText = 'Guardar', onSubmit, intro, wide }) {
  const fieldHtml = f => {
    const id = 'f_' + f.name;
    const common = `id="${id}" name="${f.name}" ${f.required ? 'required' : ''} ${f.max ? `maxlength="${f.max}"` : ''} ${f.placeholder ? `placeholder="${esc(f.placeholder)}"` : ''} ${f.disabled ? 'disabled' : ''}`;
    let input;
    if (f.type === 'select') input = `<select ${common}>${f.options.map(o => `<option value="${esc(o.v)}" ${String(o.v) === String(f.value ?? '') ? 'selected' : ''}>${esc(o.t)}</option>`).join('')}</select>`;
    else if (f.type === 'textarea') input = `<textarea ${common}>${esc(f.value ?? '')}</textarea>`;
    else input = `<input ${common} type="${f.type || 'text'}" ${f.step ? `step="${f.step}"` : ''} ${f.min !== undefined ? `min="${f.min}"` : ''} value="${esc(f.value ?? '')}" ${f.type === 'password' ? 'autocomplete="new-password"' : ''}>`;
    return `<div class="field ${f.full ? 'full' : ''}" data-f="${f.name}"><label for="${id}">${esc(f.label)}${f.required ? ' <span class="req">*</span>' : ''}</label>${input}${f.help ? `<span class="help">${esc(f.help)}</span>` : ''}<span class="err-msg" aria-live="polite"></span></div>`;
  };
  const m = modal({
    title, wide,
    body: raw(`${intro ? `<div class="notice">${intro}</div>` : ''}<div id="formErr"></div><form novalidate class="form-grid">${fields.map(fieldHtml).join('')}<button type="submit" class="hidden"></button></form>`),
    footer: html`<button class="btn ghost" data-r="cancel">Cancelar</button><button class="btn" data-r="ok">${submitText}</button>`,
  });
  const form = $('form', m.el);
  const values = () => Object.fromEntries(fields.map(f => [f.name, $('#f_' + f.name, m.el).value]));
  const setErr = (name, msg) => { const w = $(`[data-f="${name}"]`, m.el); if (!w) return; w.classList.toggle('invalid', !!msg); $('.err-msg', w).textContent = msg || ''; };
  const validate = () => {
    const v = values(); let first = null;
    fields.forEach(f => {
      let msg = null;
      if (f.required && V.blank(v[f.name])) msg = `${f.label} es obligatorio.`;
      else if (f.validate && !V.blank(v[f.name])) msg = f.validate(v[f.name], v);
      else if (f.validate && f.validateEmpty) msg = f.validate(v[f.name], v);
      setErr(f.name, msg);
      if (msg && !first) first = f.name;
    });
    if (first) $('#f_' + first, m.el).focus();
    return !first;
  };
  const submit = async () => {
    if (!validate()) { warn('Revise el formulario', 'Hay campos con datos faltantes o inválidos.'); return; }
    const btn = $('[data-r=ok]', m.el); btn.disabled = true;
    $('#formErr', m.el).innerHTML = '';
    try { await onSubmit(values(), m); }
    catch (e) {
      if (e.campos) Object.entries(e.campos).forEach(([k, msg]) => setErr(k, msg));
      $('#formErr', m.el).innerHTML = `<div class="notice err" role="alert">${esc(e.message)}</div>`;
      fail(e);
    } finally { btn.disabled = false; }
  };
  form.addEventListener('submit', e => { e.preventDefault(); submit(); });
  m.footer.addEventListener('click', e => { const b = e.target.closest('[data-r]'); if (!b) return; if (b.dataset.r === 'cancel') m.close(); else submit(); });
  fields.forEach(f => { const i = $('#f_' + f.name, m.el); i.addEventListener('blur', () => { const v = i.value; let msg = null; if (f.required && V.blank(v)) msg = `${f.label} es obligatorio.`; else if (f.validate && !V.blank(v)) msg = f.validate(v, values()); setErr(f.name, msg); }); });
  const first = $('input:not([disabled]),select:not([disabled]),textarea:not([disabled])', form); if (first) first.focus();
  return m;
}

/* ---------- Tablas ---------- */
/** cols: [{h, k|fn, cls}] ; fn(row) devuelve string o html``. */
function table(cols, rows, { empty = 'Sin resultados.' } = {}) {
  if (!rows.length) return html`<div class="empty">${empty}</div>`;
  return html`<div class="table-wrap"><table class="stack"><thead><tr>${cols.map(c => html`<th class="${c.cls || ''}">${c.h}</th>`)}</tr></thead>
    <tbody>${rows.map(r => html`<tr>${cols.map(c => html`<td class="${c.cls || ''}" data-label="${c.h}">${c.fn ? c.fn(r) : (r[c.k] ?? '—')}</td>`)}</tr>`)}</tbody></table></div>`;
}
const options = (list, v, t, { blank } = {}) => [...(blank ? [{ v: '', t: blank }] : []), ...list.map(x => ({ v: x[v], t: typeof t === 'function' ? t(x) : x[t] }))];
