/* Pruebas de la lógica base: node tests/test-lib.js */
var fs = require('fs'), path = require('path'), assert = require('assert');
global.window = global;
global.localStorage = { getItem: function () { return null; }, setItem: function () {}, removeItem: function () {} };
eval(fs.readFileSync(path.join(__dirname, '../js/lib.js'), 'utf8'));
var txt = fs.readFileSync(path.join(__dirname, '../pruebas/lista-prueba.m3u'), 'utf8');
var chs = Z.parseM3U(txt, 'l1');
assert.strictEqual(chs.length, 4);
assert.strictEqual(chs[1].group, 'Deportes, Fútbol');
assert.strictEqual(chs[3].group, 'Infantil');
assert.strictEqual(chs[0].num, '1');
Z.data.channels = chs.map(Z.index);
function names(q, g) { return Z.search(q, g).items.map(function (i) { return i.ch.name; }); }
assert.deepStrictEqual(names('futbol'), ['ESPN Fútbol Colombia']);
assert.deepStrictEqual(names('colombia espn'), ['ESPN Fútbol Colombia']);
assert.deepStrictEqual(names('noticas'), ['Canal Uno Noticias']);
assert.deepStrictEqual(names('noticias uno'), ['Canal Uno Noticias']);
assert.deepStrictEqual(names('notcias'), ['Canal Uno Noticias']);
assert.deepStrictEqual(names('infantil'), ['Caricaturas Niños']);
assert.deepStrictEqual(names('ninos'), ['Caricaturas Niños']);
assert.deepStrictEqual(names('', 'Películas'), ['Cine Acción HD']);
assert.deepStrictEqual(names('2'), ['ESPN Fútbol Colombia']);
console.log('OK: todas las pruebas pasaron');
