/* Zintonia - navegación con control remoto (flechas) por cercanía espacial. ES5. */
(function () {
  'use strict';
  var Z = window.Z = window.Z || {};

  Z.hasClass = function (el, c) { return (' ' + el.className + ' ').indexOf(' ' + c + ' ') >= 0; };
  Z.addClass = function (el, c) { if (!Z.hasClass(el, c)) { el.className = (el.className + ' ' + c).replace(/^\s+/, ''); } };
  Z.removeClass = function (el, c) { el.className = (' ' + el.className + ' ').replace(' ' + c + ' ', ' ').replace(/^\s+|\s+$/g, ''); };

  function scrollerOf(el) {
    var p = el.parentNode;
    while (p && p.nodeType === 1) {
      if (Z.hasClass(p, 'scroller')) { return p; }
      p = p.parentNode;
    }
    return null;
  }

  function isVisible(el) {
    if (!el.offsetParent && el.tagName !== 'BODY') {
      var cs = window.getComputedStyle(el);
      if (cs.position !== 'fixed') { return false; }
    }
    var r = el.getBoundingClientRect();
    if (r.width === 0 || r.height === 0) { return false; }
    var sc = scrollerOf(el);
    // En las zonas "free" (como el Inicio) todo se puede enfocar: la zona se desplaza sola.
    if (sc && !Z.hasClass(sc, 'free')) {
      var s = sc.getBoundingClientRect();
      if (r.bottom <= s.top + 1 || r.top >= s.bottom - 1) { return false; }
    }
    return true;
  }

  // Mantiene visible el elemento enfocado dentro de sus zonas con desplazamiento
  // (vertical en listas; también horizontal en las filas "hrow" del Inicio).
  Z.ensureVisible = function (el) {
    var sc = scrollerOf(el), r, s, pad;
    while (sc) {
      if (el.getAttribute('data-top') === '1' && !Z.hasClass(sc, 'hrow')) { sc.scrollTop = 0; }
      r = el.getBoundingClientRect();
      s = sc.getBoundingClientRect();
      pad = parseInt(sc.getAttribute('data-pad'), 10) || 8;
      if (r.top < s.top + pad) { sc.scrollTop = Math.max(0, sc.scrollTop - (s.top + pad - r.top)); }
      else if (r.bottom > s.bottom - 8) { sc.scrollTop = sc.scrollTop + (r.bottom - s.bottom + 8); }
      if (Z.hasClass(sc, 'hrow')) {
        if (r.left < s.left + 4) { sc.scrollLeft = Math.max(0, sc.scrollLeft - (s.left + 4 - r.left)); }
        else if (r.right > s.right - 40) { sc.scrollLeft = sc.scrollLeft + (r.right - s.right + 40); }
      }
      sc = scrollerOf(sc);
    }
  };

  Z.focusEl = function (el) {
    if (!el) { return; }
    el.focus();
    Z.ensureVisible(el);
  };

  // Elementos que se pueden enfocar ahora mismo (barra lateral + vista activa, o el reproductor).
  Z.candidates = function () {
    var roots = Z.scopeRoots ? Z.scopeRoots() : [document.body], out = [], i, j, list;
    for (i = 0; i < roots.length; i++) {
      list = roots[i].querySelectorAll('.f');
      for (j = 0; j < list.length; j++) { if (isVisible(list[j])) { out.push(list[j]); } }
    }
    return out;
  };

  Z.focusFirst = function (root) {
    var list = (root || document.getElementById('main')).querySelectorAll('.f'), i, first = null;
    for (i = 0; i < list.length; i++) {
      if (list[i].getAttribute('data-first') === '1' && isVisible(list[i])) { Z.focusEl(list[i]); return; }
      if (!first && isVisible(list[i])) { first = list[i]; }
    }
    Z.focusEl(first);
  };

  Z.nav = function (dir) {
    var cur = document.activeElement;
    if (!cur || !Z.hasClass(cur, 'f')) {
      var c0 = Z.candidates();
      if (c0.length) { Z.focusEl(c0[0]); }
      return;
    }
    // Dentro de una fila horizontal, izquierda/derecha va al vecino de la misma fila.
    var row = scrollerOf(cur);
    if (row && Z.hasClass(row, 'hrow') && (dir === 'left' || dir === 'right')) {
      var items = row.querySelectorAll('.f'), k;
      for (k = 0; k < items.length; k++) {
        if (items[k] === cur) {
          if (dir === 'right') { if (items[k + 1]) { Z.focusEl(items[k + 1]); } return; }
          if (items[k - 1]) { Z.focusEl(items[k - 1]); return; }
          break;
        }
      }
    }
    // En el menú lateral, arriba/abajo se queda en el menú.
    var sideEl = document.getElementById('side');
    if ((dir === 'up' || dir === 'down') && sideEl && sideEl.contains(cur)) {
      var navs = sideEl.querySelectorAll('.f'), n;
      for (n = 0; n < navs.length; n++) {
        if (navs[n] === cur) {
          if (navs[n + (dir === 'down' ? 1 : -1)]) { Z.focusEl(navs[n + (dir === 'down' ? 1 : -1)]); }
          return;
        }
      }
    }
    // En una columna (lista de canales, grupos...), arriba/abajo no se sale de la columna.
    var col = scrollerOf(cur);
    if ((dir === 'up' || dir === 'down') && col && Z.hasClass(col, 'col')) {
      var its = col.querySelectorAll('.f'), m;
      for (m = 0; m < its.length; m++) {
        if (its[m] === cur) {
          if (its[m + (dir === 'down' ? 1 : -1)]) { Z.focusEl(its[m + (dir === 'down' ? 1 : -1)]); }
          return;
        }
      }
    }
    var r = cur.getBoundingClientRect(), cx = r.left + r.width / 2, cy = r.top + r.height / 2;
    var cands = Z.candidates(), best = null, bestScore = 1e9, i, el, q, dx, dy, prim, orth, score;
    // Izquierda/derecha: si hay algo a la misma altura, se prefiere eso.
    if (dir === 'left' || dir === 'right') {
      var same = [];
      for (i = 0; i < cands.length; i++) {
        q = cands[i].getBoundingClientRect();
        dx = (q.left + q.width / 2) - cx;
        if ((dir === 'left' ? -dx : dx) > 2 && q.bottom > r.top + 2 && q.top < r.bottom - 2) { same.push(cands[i]); }
      }
      if (same.length) { cands = same; }
      else {
        // Nada a la misma altura: izquierda lleva al menú, derecha desde el menú lleva al contenido.
        var sd = document.getElementById('side'), mn = document.getElementById('main');
        if (sd && mn && !(Z.pl && Z.pl.open)) {
          if (dir === 'left' && mn.contains(cur)) { Z.focusEl(sd.querySelector('.nav.on') || sd.querySelector('.f')); return; }
          if (dir === 'right' && sd.contains(cur)) { Z.focusFirst(mn); return; }
        }
        return;
      }
    }
    for (i = 0; i < cands.length; i++) {
      el = cands[i];
      if (el === cur) { continue; }
      q = el.getBoundingClientRect();
      dx = (q.left + q.width / 2) - cx;
      dy = (q.top + q.height / 2) - cy;
      if (dir === 'left') { prim = -dx; orth = Math.abs(dy); }
      else if (dir === 'right') { prim = dx; orth = Math.abs(dy); }
      else if (dir === 'up') { prim = -dy; orth = Math.abs(dx); }
      else { prim = dy; orth = Math.abs(dx); }
      if (prim <= 2) { continue; }
      if (orth > prim * 3 + r.height) { continue; }
      score = prim + orth * 2;
      if (score < bestScore) { bestScore = score; best = el; }
    }
    // Al entrar al menú lateral se llega a la sección activa, como en los TV.
    var side = document.getElementById('side');
    if (best && side && side.contains(best) && !side.contains(cur)) {
      var on = side.querySelector('.nav.on');
      if (on) { best = on; }
    }
    if (best) { Z.focusEl(best); }
  };
})();
