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
    // Números del control (y del teclado numérico): d0..d9
    if (c >= 48 && c <= 57) { return 'd' + (c - 48); }
    if (c >= 96 && c <= 105) { return 'd' + (c - 96); }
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

  // La app mide 1280x720 y Android la ajusta a la pantalla (MainActivity.java).
  // Aquí solo se evita que la vista se corra hacia un lado al mover el control.
  function fitScreen() {
    document.documentElement.style.zoom = '';
    window.scrollTo(0, 0);
  }
  Z.fitScreen = fitScreen;

  function boot() {
    var i, nav = document.querySelectorAll('#side .f.nav');
    fitScreen();
    window.addEventListener('resize', fitScreen, false);
    window.addEventListener('scroll', function () { if (window.scrollX || window.scrollY) { window.scrollTo(0, 0); } }, false);
    Z.loadAll();
    Z.initPlayer();
    $('ver').innerHTML = 'v' + Z.version;
    // Reloj de la barra superior
    window.setInterval(function () { if (!Z.pl.open) { Z.updateTop(); } }, 20000);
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
    // Lista de prueba (solo si el APK trae seed.js): se agrega una vez, cuando no hay listas.
    if (window.ZSEED && !Z.store.get('seeded', false) && !Z.data.lists.length) {
      Z.store.set('seeded', true);
      Z.addList(window.ZSEED.name, window.ZSEED.url, function () { Z.loadAll(); if (!Z.pl.open) { Z.showView('home', true); } });
    }
    // Si alguna lista no quedó guardada (p. ej. se borró la memoria), se descarga sola.
    if (Z.data.missing.length) {
      Z.state.updating = true;
      Z.showView('home');
      Z.refreshMissing(function (ok) {
        Z.state.updating = false;
        if (ok) { Z.toast('Listas actualizadas'); }
        if (!Z.pl.open && Z.state.view === 'home') { Z.showView('home'); }
      });
    }
  }

  if (document.readyState === 'loading') { document.addEventListener('DOMContentLoaded', boot, false); }
  else { boot(); }
})();
