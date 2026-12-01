/* Ajuste de pantalla: la app está diseñada a 1280x720; se escala a la ventana real (Android TV). */
(function () {
  function fit() {
    var w = window.innerWidth || 1280, h = window.innerHeight || 720;
    var k = Math.min(w / 1280, h / 720), b = document.body;
    if (!b) { return; }
    if (Math.abs(k - 1) < 0.01) { b.style.webkitTransform = b.style.transform = ''; b.style.left = b.style.top = '0px'; return; }
    b.style.position = 'absolute';
    b.style.webkitTransformOrigin = b.style.transformOrigin = '0 0';
    b.style.webkitTransform = b.style.transform = 'scale(' + k + ')';
    b.style.left = Math.round((w - 1280 * k) / 2) + 'px';
    b.style.top = Math.round((h - 720 * k) / 2) + 'px';
  }
  function info() {
    var d = document.getElementById('zinfo');
    if (!d) { d = document.createElement('div'); d.id = 'zinfo'; d.style.cssText = 'position:absolute;left:10px;bottom:4px;font-size:13px;color:#A3E635;z-index:99'; document.body.appendChild(d); }
    d.textContent = 'v' + (window.Z && Z.version) + ' ventana ' + window.innerWidth + 'x' + window.innerHeight + ' pantalla ' + screen.width + 'x' + screen.height + ' dpr ' + window.devicePixelRatio;
  }
  window.addEventListener('resize', function () { fit(); info(); });
  window.addEventListener('load', info);
  window.addEventListener('resize', fit);
  window.addEventListener('load', fit);
  fit();
})();
/* Zintonia - arranque y manejo del control remoto. ES5. */
(function () {
  'use strict';
  var Z = window.Z = window.Z || {};
  function $(id) { return document.getElementById(id); }

  // Qué zonas pueden recibir foco con las flechas.
  Z.scopeRoots = function () {
    if (Z.pl && Z.pl.open) { return [$('pPanel')]; }
    return [$('side'), $('main')];
  };

  function keyName(e) {
    var c = e.keyCode;
    if (c === 37) { return 'left'; }
    if (c === 38) { return 'up'; }
    if (c === 39) { return 'right'; }
    if (c === 40) { return 'down'; }
    if (c === 13) { return 'ok'; }
    if (c === 461 || c === 27 || c === 8 || c === 10009) { return 'back'; }
    if (c === 427 || c === 33) { return 'chup'; }
    if (c === 428 || c === 34) { return 'chdown'; }
    if (c === 415) { return 'play'; }
    if (c === 19) { return 'pause'; }
    if (c === 413) { return 'stop'; }
    if (c === 405 || c === 185) { return 'yellow'; }
    if (c === 183) { return 'red'; }
    if (c === 184) { return 'green'; }
    if (c === 186) { return 'blue'; }
    if (c === 179 || c === 85) { return 'toggle'; }
    if (c === 403) { return 'red'; }
    if (c === 404) { return 'green'; }
    if (c === 406) { return 'blue'; }
    return '';
  }

  function isTextInput(el) {
    return el && el.tagName === 'INPUT' && (el.type === 'text' || el.type === 'url');
  }

  var downAt = {};
  function onKey(e) {
    try { onKeyInner(e); } catch (err) {
      if (Z.debugKey) { Z.debugKey('ERROR ' + (err && err.message ? err.message : err)); }
    }
  }
  function onKeyInner(e) {
    var k = keyName(e), el = document.activeElement, v = Z.state.view;
    downAt[e.keyCode] = new Date().getTime();
    if (Z.pl && Z.pl.open && Z.debugKey) { Z.debugKey(e.keyCode); }

    if (Z.pl.open) {
      if (k && Z.playerKey(e, k)) { e.preventDefault(); }
      return;
    }

    // Campo de texto: Atrás o flechas arriba/abajo salen del campo; el resto escribe.
    if (isTextInput(el)) {
      // Borrar (8) y Supr (46) son para editar el texto: se dejan pasar tal cual.
      if (e.keyCode === 8 || e.keyCode === 46) { return; }
      if (k === 'back') { el.blur(); Z.focusFirst($('main')); e.preventDefault(); return; }
      if (k === 'up' || k === 'down') { e.preventDefault(); Z.nav(k); return; }
      return;
    }

    if (k === 'left' || k === 'right' || k === 'up' || k === 'down') {
      e.preventDefault();
      Z.nav(k);
      return;
    }
    if (k === 'ok') {
      if (el && Z.hasClass(el, 'f')) {
        e.preventDefault();
        if (isTextInput(el)) { return; }
        if (el.tagName === 'INPUT') { el.focus(); return; }
        Z.activate(el);
      }
      return;
    }
    if (k === 'yellow') {
      if (el && el.getAttribute('data-act') === 'play') { e.preventDefault(); Z.toggleFavOf(el); }
      return;
    }
    if (k === 'back') {
      e.preventDefault();
      if (v !== 'home') { Z.showView('home'); }
      else if (window.Capacitor && window.Capacitor.Plugins && window.Capacitor.Plugins.App) { window.Capacitor.Plugins.App.exitApp(); }
      else if (window.webOS && window.webOS.platformBack) { window.webOS.platformBack(); }
      else if (window.history.length > 1) { window.history.back(); }
      return;
    }
    // En búsqueda, el teclado físico también escribe (por si hay teclado USB o control con teclado).
    if (v === 'search' && e.keyCode >= 48 && e.keyCode <= 90 && !e.ctrlKey && !e.altKey) {
      e.preventDefault();
      Z.typeKey(String.fromCharCode(e.keyCode).toLowerCase());
    }
  }

  function onClick(e) {
    var t = e.target;
    while (t && t !== document.body) {
      if (t.getAttribute && t.getAttribute('data-act') && Z.hasClass(t, 'f')) {
        if (Z.pl.open) {
          if (t.getAttribute('data-act') === 'pswitch') { t.focus(); Z.playerKey(e, 'ok'); }
        } else { Z.activate(t); }
        return;
      }
      t = t.parentNode;
    }
  }

  function boot() {
    var i, nav = document.querySelectorAll('#side .f.nav');
    Z.loadAll();
    Z.initPlayer();
    $('ver').innerHTML = 'v' + Z.version;
    for (i = 0; i < nav.length; i++) {
      nav[i].addEventListener('focus', function () { /* el menú no cambia de vista hasta pulsar OK */ }, false);
    }
    window.addEventListener('keydown', onKey, true);
    // Respaldo: en algunos TV la tecla Atrás solo llega al soltarla.
    window.addEventListener('keyup', function (e) {
      if ((e.keyCode === 461 || e.keyCode === 10009) && !(downAt[e.keyCode] && new Date().getTime() - downAt[e.keyCode] < 1500)) { onKey(e); }
    }, true);
    document.addEventListener('click', onClick, false);
    // Android (Capacitor): el botón Atrás del control llega como evento propio.
    if (window.Capacitor && window.Capacitor.Plugins && window.Capacitor.Plugins.App) {
      window.Capacitor.Plugins.App.addListener('backButton', function () {
        onKey({ keyCode: 461, preventDefault: function () { /* nada */ } });
      });
    }
    Z.showView('home');
  }

  if (document.readyState === 'loading') { document.addEventListener('DOMContentLoaded', boot, false); }
  else { boot(); }
})();
