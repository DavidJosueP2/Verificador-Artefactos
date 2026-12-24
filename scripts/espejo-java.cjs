// Este proceso vive dentro de un contenedor sin red. No tiene acceso al almacén del host.
// El único protocolo de salida es una ruta por línea. El host valida incluso mensajes falsificados.
const http = require('http');
const { spawn } = require('child_process');
const pendientes = [];
let buffer = Buffer.alloc(0);
let longitud = null;
process.stdin.on('data', bloque => {
  buffer = Buffer.concat([buffer, bloque]);
  if (longitud === null && buffer.length >= 4) {
    longitud = buffer.readUInt32BE();
    buffer = buffer.subarray(4);
  }
  if (longitud === null || buffer.length < longitud) return;
  const { res, req } = pendientes.shift();
  if (!longitud) res.writeHead(404).end();
  else {
    res.writeHead(200, { 'Content-Length': longitud });
    res.end(req.method === 'HEAD' ? undefined : buffer);
  }
  buffer = Buffer.alloc(0);
  longitud = null;
  if (pendientes.length) process.stdout.write(pendientes[0].req.url + '\n');
});
http.createServer((req, res) => {
  if (!['HEAD', 'GET'].includes(req.method) || pendientes.length > 32) return res.writeHead(403).end();
  pendientes.push({req, res});
  if (pendientes.length === 1) process.stdout.write(req.url + '\n');
}).listen(18483, '127.0.0.1', () => {
  const hijo = spawn('bash', ['-euo', 'pipefail', '-c', process.argv[1]], {stdio:['ignore', 'ignore', 'ignore']});
  hijo.on('exit', codigo => process.exit(codigo ?? 1));
});
