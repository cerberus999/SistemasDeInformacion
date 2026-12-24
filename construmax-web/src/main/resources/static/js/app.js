/* Shell de la aplicación: login, navegación, rutas. */
'use strict';

const ICONS = {
  home: '<path d="M3 9l9-7 9 7v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/><polyline points="9 22 9 12 15 12 15 22"/>',
  box: '<path d="M21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16z"/><polyline points="3.27 6.96 12 12.01 20.73 6.96"/><line x1="12" y1="22.08" x2="12" y2="12"/>',
  truck: '<rect x="1" y="3" width="15" height="13"/><polygon points="16 8 20 8 23 11 23 16 16 16 16 8"/><circle cx="5.5" cy="18.5" r="2.5"/><circle cx="18.5" cy="18.5" r="2.5"/>',
  swap: '<polyline points="17 1 21 5 17 9"/><path d="M3 11V9a4 4 0 0 1 4-4h14"/><polyline points="7 23 3 19 7 15"/><path d="M21 13v2a4 4 0 0 1-4 4H3"/>',
  layers: '<polygon points="12 2 2 7 12 12 22 7 12 2"/><polyline points="2 17 12 22 22 17"/><polyline points="2 12 12 17 22 12"/>',
  bell: '<path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"/><path d="M13.73 21a2 2 0 0 1-3.46 0"/>',
  refresh: '<polyline points="23 4 23 10 17 10"/><polyline points="1 20 1 14 7 14"/><path d="M3.51 9a9 9 0 0 1 14.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0 0 20.49 15"/>',
  chat: '<path d="M21 11.5a8.38 8.38 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.38 8.38 0 0 1-3.8-.9L3 21l1.9-5.7a8.38 8.38 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.38 8.38 0 0 1 3.8-.9h.5a8.48 8.48 0 0 1 8 8v.5z"/>',
  shield: '<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>',
  users: '<path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M23 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/>',
  check: '<polyline points="9 11 12 14 22 4"/><path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11"/>',
};
const ico = n => raw(`<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${ICONS[n]}</svg>`);

const NAV = [
  { r: 'panel', t: 'Panel principal', i: 'home' },
  { sep: 'Catálogo' },
  { r: 'productos', t: 'Productos', i: 'box' },
  { r: 'proveedores', t: 'Proveedores', i: 'truck', perm: 'proveedores:ver' },
  { sep: 'Inventario' },
  { r: 'movimientos', t: 'Movimientos', i: 'swap' },
  { r: 'existencias', t: 'Existencias y conteos', i: 'layers' },
  { r: 'alertas', t: 'Alertas', i: 'bell', badge: true },
  { r: 'reposiciones', t: 'Reposiciones', i: 'refresh', perm: 'reposiciones:ver' },
  { sep: 'Herramientas' },
  { r: 'asistente', t: 'Asistente', i: 'chat' },
  { r: 'bitacora', t: 'Bitácora', i: 'shield', perm: 'bitacora:ver' },
  { r: 'usuarios', t: 'Usuarios y roles', i: 'users', perm: 'usuarios:administrar' },
  { r: 'pruebas', t: 'Pruebas de aceptación', i: 'check', perm: 'pruebas:ejecutar' },
];
const ROLES = { ALMACEN: 'Almacén', COMPRAS: 'Compras', ADMINISTRACION: 'Administración', VENTAS: 'Ventas', SOPORTE: 'Soporte' };
const root = $('#root');

/* ---------- Login ---------- */
function renderLogin() {
  mount(root, html`<div class="login-wrap"><form class="login-card" id="loginForm" novalidate>
    <div class="brand"><span class="logo">C</span> CONSTRUMAX</div>
    <h1 style="font-size:1.2rem;margin-bottom:.2rem">Iniciar sesión</h1>
    <p class="muted small" style="margin:0 0 1rem">Sistema de gestión de ferretería</p>
    <div id="loginErr"></div>
    <div class="field"><label for="u">Usuario</label><input id="u" autocomplete="username" required autofocus><span class="err-msg"></span></div>
    <div class="field" style="margin-top:.6rem"><label for="p">Contraseña</label><input id="p" type="password" autocomplete="current-password" required><span class="err-msg"></span></div>
    <button class="btn" style="width:100%;justify-content:center;margin-top:1rem" id="loginBtn">Ingresar</button>
    <div class="login-hint">Usuarios iniciales (uno por actor del A2): <b>almacen</b>, <b>compras</b>, <b>administracion</b>, <b>ventas</b>, <b>soporte</b>. La contraseña inicial está en la guía de inicio; cámbiela tras ingresar.</div>
  </form></div>`);
  $('#loginForm').addEventListener('submit', async e => {
    e.preventDefault();
    const u = $('#u').value.trim(), p = $('#p').value;
    if (!u || !p) { mount($('#loginErr'), html`<div class="notice warn">Ingrese usuario y contraseña.</div>`); return; }
    $('#loginBtn').disabled = true;
    try {
      const r = await POST('/auth/login', { username: u, password: p });
      session.token = r.token; session.user = r;
      location.hash = '#/panel'; boot();
    } catch (err) { mount($('#loginErr'), html`<div class="notice err" role="alert">${err.message}</div>`); $('#loginBtn').disabled = false; }
  });
}

/* ---------- Shell ---------- */
function renderShell() {
  const u = session.user;
  const items = NAV.filter(n => n.sep || !n.perm || session.can(n.perm));
  mount(root, html`<div class="app" id="app">
    <aside class="sidebar" id="sidebar"><div class="brand"><span class="logo">C</span> CONSTRUMAX</div>
      <nav class="nav" aria-label="Principal">${items.map(n => n.sep ? html`<div class="sep">${n.sep}</div>` :
        html`<a href="#/${n.r}" data-r="${n.r}">${ico(n.i)}<span>${n.t}</span>${n.badge ? html`<span class="badge err hidden" id="navBadge"></span>` : ''}</a>`)}</nav>
    </aside><div class="scrim" id="scrim"></div>
    <div class="main"><header class="topbar">
      <button class="btn ghost menu-btn" id="menuBtn" aria-label="Abrir menú">☰</button>
      <div class="spacer"></div>
      <div class="user-chip"><div class="avatar">${(u.nombre || u.username)[0].toUpperCase()}</div>
        <div class="who"><div style="font-weight:700;line-height:1.1">${u.nombre}</div><div class="small muted">${ROLES[u.rol] || u.rol}</div></div></div>
      <button class="btn ghost sm" id="pwdBtn">Contraseña</button>
      <button class="btn secondary sm" id="logoutBtn">Salir</button>
    </header><main class="content" id="view" tabindex="-1"></main></div></div>`);
  const app = $('#app');
  $('#menuBtn').onclick = () => app.classList.toggle('menu-open');
  $('#scrim').onclick = () => app.classList.remove('menu-open');
  $('#sidebar').addEventListener('click', e => { if (e.target.closest('a')) app.classList.remove('menu-open'); });
  $('#logoutBtn').onclick = async () => { try { await POST('/auth/logout'); } catch {} session.token = null; session.user = null; location.hash = '#/login'; boot(); };
  $('#pwdBtn').onclick = () => formModal({
    title: 'Cambiar contraseña', submitText: 'Actualizar',
    fields: [
      { name: 'actual', label: 'Contraseña actual', type: 'password', required: true, full: true },
      { name: 'nueva', label: 'Nueva contraseña', type: 'password', required: true, validate: V.password, help: 'Mínimo 8 caracteres.', full: true },
      { name: 'repetir', label: 'Repetir nueva contraseña', type: 'password', required: true, full: true, validate: (v, all) => v !== all.nueva ? 'Las contraseñas no coinciden.' : null },
    ],
    onSubmit: async (v, m) => { await POST('/auth/password', { actual: v.actual, nueva: v.nueva }); m.close(); ok('Contraseña actualizada'); },
  });
}

/* ---------- Router ---------- */
let current = null;
async function route() {
  if (!session.user) return;
  const name = (location.hash.replace(/^#\//, '') || 'panel').split('?')[0];
  const view = VIEWS[name];
  const el = $('#view');
  if (!view) { location.hash = '#/panel'; return; }
  if (view.perm && !session.can(view.perm)) {
    mount(el, html`<div class="card"><h2>Acceso restringido</h2><div class="notice warn">Su rol (${ROLES[session.user.rol]}) no tiene permiso para este módulo.</div></div>`); return;
  }
  $$('.nav a').forEach(a => a.classList.toggle('active', a.dataset.r === name));
  $('#app').classList.remove('menu-open');
  current = name;
  el.onclick = null;
  mount(el, html`<div class="empty"><span class="spinner"></span> Cargando…</div>`);
  try { await view.render(el); } catch (e) { if (current === name) { mount(el, html`<div class="card"><div class="notice err" role="alert">${e.message}</div></div>`); fail(e); } }
  el.focus({ preventScroll: true });
  refreshBadge();
}
async function refreshBadge() {
  try {
    const d = await GET('/dashboard'); const n = d.alertas.pendientes + d.alertas.enSeguimiento; const b = $('#navBadge');
    if (b) { b.textContent = n; b.classList.toggle('hidden', n === 0); }
  } catch {}
}
function pageHead(titulo, sub, actions) {
  return html`<div class="page-head"><div class="grow"><h1>${titulo}</h1>${sub ? html`<p>${sub}</p>` : ''}</div><div>${actions || ''}</div></div>`;
}

async function boot() {
  if (!session.token) { renderLogin(); return; }
  if (!session.user) {
    try { session.user = await GET('/auth/me'); } catch { session.token = null; renderLogin(); return; }
  }
  renderShell();
  if (!location.hash || location.hash === '#/login') location.hash = '#/panel';
  route();
}
window.addEventListener('hashchange', route);
window.addEventListener('cm-logout', () => { session.user = null; renderLogin(); toast('warning', 'Sesión finalizada', 'Inicie sesión nuevamente.'); });
boot();
