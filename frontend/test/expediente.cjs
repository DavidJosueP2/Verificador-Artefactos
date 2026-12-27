// Prueba de la compilación Angular con un expediente sintético generado por CanalConstructorTest.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const http = require('node:http');
const crypto = require('node:crypto');
const { spawn } = require('node:child_process');
const WebSocket = require('ws');

const raiz = path.resolve(__dirname, '../..');
const carpeta = path.resolve(process.argv[2]);
const caso = JSON.parse(fs.readFileSync(path.join(carpeta, 'caso-sintetico.json'), 'utf8'));
const id = caso.id;
const commit = '1234567890abcdef1234567890abcdef12345678';
const proyecto = 'proyecto-sintetico';
const api = '/verificador-artefactos/api';
const ruta = '/proyectos/' + proyecto + '/revisiones/' + id;
const controlApi = api + '/verificaciones/' + id;
const dist = path.join(raiz, 'frontend/dist/verificador-frontend');
const recursos = path.join(raiz, 'backend/src/main/resources');
const ids = ['CV-B03.1', 'CV-B03.2', 'CV-B20.1', 'CV-B10.2', 'CV-B11.1',
  'CV-B18.1', 'CV-B18.2', 'CV-B12.2', 'CV-B13.3', 'CV-B21.2', 'CV-B13.2', 'CV-B06.2']
  .filter(id => caso.evaluaciones.some(e => e.id === id));
const totalControles = caso.informe.controles.length;
const nombresVisibles = {};
const nombresDescarga = {};
for (const nombre of Object.keys(caso.informe.evidencias)) {
  nombresVisibles[nombre] = 'Proyecto-' + commit.slice(0, 8) + '-' + nombre;
  nombresDescarga[nombre] = 'Proyecto-' + commit.slice(0, 8) + '-' + id.slice(0, 8) + '-' + nombre;
}
const datos = {
  id, estado: 'COMPLETADA', archivo: 'entrega.zip', bytes: 100, informe: caso.informe,
  controlesDetallados: caso.evaluaciones.map(e => e.id),
  creadaEn: caso.inicio, actualizadaEn: caso.fin, nombresVisibles, nombresDescarga,
};
const catalogo = JSON.parse(fs.readFileSync(path.join(recursos, 'slsa/catalogo.json'), 'utf8'));
catalogo.fichas = datos.controlesDetallados;
const mimetipos = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css',
  '.json': 'application/json', '.svg': 'image/svg+xml', '.woff2': 'font/woff2' };
function responder(res, contenido, tipo = 'application/json') {
  res.writeHead(200, { 'Content-Type': tipo, 'Cache-Control': 'no-store' });
  res.end(tipo === 'application/json' ? JSON.stringify(contenido) : contenido);
}
const servidor = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://localhost').pathname;
  if (url === api + '/acceso') return responder(res, { usuario: 'Prueba', githubDisponible: true });
  if (url === api + '/github/proyectos/' + proyecto) {
    return responder(res, { id: proyecto, nombre: 'Proyecto', nombreRepositorio: 'sintetico/constructor',
      repositorio: 1, instalacion: 1, activo: true, workflow: 0, comando: 'npm ci', salidas: 'dist' });
  }
  if (url === api + '/github/proyectos/' + proyecto + '/revisiones/' + id) {
    return responder(res, { id, revision: commit, referencia: 'refs/heads/main', estado: 'COMPLETADA',
      entrega: id, decision: caso.informe.decision, creadaEn: caso.inicio });
  }
  if (url === api + '/verificaciones/catalogo') return responder(res, catalogo);
  if (url === controlApi) return responder(res, datos);
  if (url.startsWith(controlApi + '/controles/')) {
    const control = url.split('/').pop();
    const evaluacion = caso.evaluaciones.find(e => e.id === control);
    const especificacion = JSON.parse(fs.readFileSync(path.join(recursos, 'controles',
      control + '-' + evaluacion.version + '.json'), 'utf8'));
    const evidencias = Object.fromEntries(especificacion.evidencias.filter(n => caso.informe.evidencias[n])
      .map(n => [n, caso.informe.evidencias[n]]));
    return responder(res, { ...datos, idRevision: id, perfil: caso.informe.perfil, sha256: caso.informe.sha256,
      resultado: caso.informe.controles.find(c => c.id === control), evaluacion, especificacion, evidencias });
  }
  if (url.startsWith(controlApi + '/evidencias/')) {
    const nombre = url.split('/').pop();
    if (caso.informe.evidencias[nombre]) return responder(res, fs.readFileSync(path.join(carpeta,nombre)), 'application/octet-stream');
  }
  if (url.startsWith(api + '/')) { res.writeHead(404); return res.end(); }
  let archivo = path.join(dist, url);
  if (!fs.existsSync(archivo) || !fs.statSync(archivo).isFile()) archivo = path.join(dist,'index.html');
  return responder(res, fs.readFileSync(archivo), mimetipos[path.extname(archivo)] || 'application/octet-stream');
});

const pausa = ms => new Promise(resolve => setTimeout(resolve, ms));
async function esperar(fn) {
  for (let i = 0; i < 100; i++) {
    const valor = await fn();
    if (valor) return valor;
    await pausa(150);
  }
  throw new Error('Tiempo agotado al esperar la vista del expediente.');
}

async function probar() {
  const perfil = fs.mkdtempSync(path.join(os.tmpdir(), 'consta-expediente-'));
  let navegador;
  let conexion;
  try {
    await new Promise(resolve => servidor.listen(0, '127.0.0.1', resolve));
    const origen = 'http://127.0.0.1:' + servidor.address().port;
    const ejecutable = process.env.CHROME_BIN || 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';
    navegador = spawn(ejecutable, ['--headless=new','--no-first-run','--disable-gpu','--remote-debugging-port=0',
      '--user-data-dir=' + perfil,'about:blank'], { stdio: 'ignore' });
    const puerto = await esperar(() => {
      const archivo = path.join(perfil,'DevToolsActivePort');
      return fs.existsSync(archivo) && fs.readFileSync(archivo,'utf8').split(/\r?\n/)[0];
    });
    const paginas = await (await fetch('http://127.0.0.1:' + puerto + '/json/list')).json();
    conexion = new WebSocket(paginas.find(p => p.type === 'page').webSocketDebuggerUrl);
    await new Promise((resolve,reject) => { conexion.once('open',resolve); conexion.once('error',reject); });
    let secuencia = 0;
    const pendientes = new Map();
    conexion.on('message', raw => {
      const respuesta = JSON.parse(raw);
      const pendiente = pendientes.get(respuesta.id);
      if (pendiente) {
        pendientes.delete(respuesta.id);
        respuesta.error ? pendiente.reject(respuesta.error) : pendiente.resolve(respuesta.result);
      }
    });
    function llamar(method, params = {}) {
      return new Promise((resolve,reject) => {
        const numero = ++secuencia;
        pendientes.set(numero,{resolve,reject});
        conexion.send(JSON.stringify({id: numero, method, params}));
      });
    }
    async function evaluar(expression) {
      const resultado = await llamar('Runtime.evaluate',{expression,returnByValue: true});
      if (resultado.exceptionDetails) return null;
      return resultado.result.value;
    }
    await llamar('Page.enable');
    for (const vista of [{width:1280,height:900,tema:'light'},{width:390,height:844,tema:'dark'}]) {
      await llamar('Emulation.setDeviceMetricsOverride',{width:vista.width,height:vista.height,deviceScaleFactor:1,mobile:false});
      await llamar('Emulation.setEmulatedMedia',{features:[{name:'prefers-color-scheme',value:vista.tema}]});
      await llamar('Page.navigate',{url: origen+ruta});
      await esperar(() => evaluar("document.body.innerText.includes('" + totalControles + " de " + totalControles + " acreditados')"));
      assert.equal(await evaluar('document.documentElement.classList.contains("dark")'),vista.tema==='dark');
      assert.equal(await evaluar('document.documentElement.scrollWidth <= window.innerWidth + 1'),true);
      if (totalControles > 10) {
        const pagina = await evaluar("document.querySelector('[aria-label=\"Página 2\"]')?.click(); true");
        assert.equal(pagina,true);
        await esperar(() => evaluar("document.body.innerText.includes('11–" + Math.min(20,totalControles)
          + " de " + totalControles + " controles')"));
      }
      if (totalControles > 20) {
        await evaluar("document.querySelector('[aria-label=\"Página 3\"]')?.click(); true");
        await esperar(() => evaluar("document.body.innerText.includes('21–" + totalControles + " de " + totalControles + " controles')"));
      }
      for (const control of ids) {
        await llamar('Page.navigate',{url: origen+ruta+'/controles/'+control});
        await esperar(() => evaluar('document.querySelector("#control-titulo")?.textContent.includes('+JSON.stringify(control)+')'));
        const pasos = await evaluar('document.querySelectorAll("app-detalle-control ol > li").length');
        assert.equal(pasos,caso.evaluaciones.find(e => e.id === control).verificaciones.length);
        assert.equal(await evaluar('document.documentElement.scrollWidth <= window.innerWidth + 1'),true);
        await llamar('Page.navigate',{url: origen+ruta+'/controles/'+control+'?seccion=evidencias'});
        await esperar(() => evaluar('document.querySelector("app-detalle-control a[download]")?.href'));
        const enlaces = await evaluar('Array.from(document.querySelectorAll("app-detalle-control a[download]"), a => a.href)');
        for (const enlace of enlaces) {
          const nombre = enlace.split('/').pop();
          const bytes = Buffer.from(await (await fetch(enlace)).arrayBuffer());
          assert.equal(crypto.createHash('sha256').update(bytes).digest('hex'),caso.informe.evidencias[nombre]);
        }
      }
      console.log(vista.width+'x'+vista.height+' '+vista.tema+': resultado, fichas del contrato y descargas verificadas');
    }
  } finally {
    if (conexion) conexion.close();
    if (navegador) {
      navegador.kill();
      await pausa(400);
    }
    servidor.close();
    // El perfil temporal se conserva si Chromium todavía mantiene archivos abiertos.
    try {
      const absoluta = fs.realpathSync(perfil);
      if (path.dirname(absoluta) === fs.realpathSync(os.tmpdir())
          && path.basename(absoluta).startsWith('consta-expediente-')) {
        fs.rmSync(absoluta,{recursive:true,force:true});
      }
    } catch (_) {}
  }
}

probar().catch(error => { console.error(error); process.exitCode = 1; });
