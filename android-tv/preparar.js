/* Zintonia Android: copia la app web, genera el proyecto Android (si falta) y aplica los ajustes para TV.
   Uso (desde la carpeta android-tv):  node preparar.js            */
var fs = require('fs'), path = require('path'), cp = require('child_process');
var root = __dirname, app = path.resolve(root, '..'), www = path.join(root, 'www');
var isWin = process.platform === 'win32';

function rmrf(p) { if (fs.existsSync(p)) { fs.rmSync(p, { recursive: true, force: true }); } }
function copyDir(a, b) { fs.cpSync(a, b, { recursive: true, force: true }); }
function run(cmd, args) {
  var r = cp.spawnSync(cmd, args, { cwd: root, stdio: 'inherit', shell: isWin });
  if (r.status !== 0) { console.error('\n[ERROR] Falló: ' + cmd + ' ' + args.join(' ')); process.exit(1); }
}

// 1. Copiar SOLO lo que usa la app (sin pruebas, herramientas, dist...)
rmrf(www); fs.mkdirSync(www);
['index.html', 'icon80.png', 'icon130.png', 'css', 'js', 'fonts', 'img'].forEach(function (n) {
  var s = path.join(app, n);
  if (fs.statSync(s).isDirectory()) { copyDir(s, path.join(www, n)); } else { fs.copyFileSync(s, path.join(www, n)); }
});
var seedSrc = path.join(root, 'seed', 'seed.js');
if (fs.existsSync(seedSrc)) { fs.copyFileSync(seedSrc, path.join(www, 'js', 'seed.js')); }
console.log('[OK] App web copiada a www/');

// 2. Dependencias
if (!fs.existsSync(path.join(root, 'node_modules', '@capacitor', 'cli'))) { run('npm', ['install']); }

// 3. Crear proyecto Android la primera vez
var res = path.join(root, 'android', 'app', 'src', 'main', 'res');
if (!fs.existsSync(path.join(root, 'android'))) { run('npx', ['cap', 'add', 'android']); }

// 4. Ajustes para TV: manifiesto, íconos, banner
fs.copyFileSync(path.join(root, 'overrides', 'AndroidManifest.xml'), path.join(root, 'android', 'app', 'src', 'main', 'AndroidManifest.xml'));
rmrf(path.join(res, 'mipmap-anydpi-v26'));
// Reproductor nativo (ExoPlayer): clases Java + dependencias
var javaDir = path.join(root, 'android', 'app', 'src', 'main', 'java', 'com', 'softmasterscol', 'zintonia');
fs.mkdirSync(javaDir, { recursive: true });
copyDir(path.join(root, 'overrides', 'java'), javaDir);
var gradleFile = path.join(root, 'android', 'app', 'build.gradle');
var g = fs.readFileSync(gradleFile, 'utf8');
// versionCode creciente: sin esto Android no deja instalar encima de la version anterior
var vcode = parseInt(process.env.GITHUB_RUN_NUMBER || '0', 10) || Math.floor(Date.now() / 60000);
var vname = JSON.parse(fs.readFileSync(path.join(app, 'appinfo.json'), 'utf8')).version;
g = g.replace(/versionCode\s+\d+/, 'versionCode ' + vcode).replace(/versionName\s+"[^"]*"/, 'versionName "' + vname + '"');
fs.writeFileSync(gradleFile, g);
if (g.indexOf('media3-exoplayer') < 0) {
  g = g.replace(/dependencies\s*\{/, "dependencies {\n    implementation 'androidx.media3:media3-exoplayer:1.5.1'\n    implementation 'androidx.media3:media3-exoplayer-hls:1.5.1'\n    implementation 'androidx.media3:media3-ui:1.5.1'");
  fs.writeFileSync(gradleFile, g);
}
copyDir(path.join(root, 'overrides', 'res'), res);
console.log('[OK] Ajustes de Android TV aplicados');

// 5. Sincronizar la app web con el proyecto
run('npx', ['cap', 'sync', 'android']);
console.log('[OK] Proyecto Android listo');
