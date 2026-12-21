'use strict';
// Выбор файла для адреса vitok://app/... Вынесено отдельно, чтобы проверять без Electron.

const path = require('path');
const fs = require('fs');

const SCHEME = 'vitok';
const HOST = 'app';

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.webmanifest': 'application/manifest+json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
  '.ico': 'image/x-icon',
  '.woff2': 'font/woff2',
  '.woff': 'font/woff',
  '.txt': 'text/plain; charset=utf-8'
};

function mimeFor(file) {
  return MIME[path.extname(file).toLowerCase()] || 'application/octet-stream';
}

// Возвращает полный путь к файлу внутри root или null, если адрес чужой,
// выходит за пределы папки приложения или файла нет.
function resolveAppFile(root, requestUrl) {
  let url;
  try { url = new URL(requestUrl); } catch (e) { return null; }
  if (url.protocol !== SCHEME + ':' || url.host !== HOST) return null;
  let rel;
  try { rel = decodeURIComponent(url.pathname); } catch (e) { return null; }
  if (rel === '' || rel === '/') rel = '/index.html';
  if (rel.indexOf('\0') >= 0) return null;
  const base = path.resolve(root);
  const file = path.resolve(base, '.' + rel);
  if (file !== base && !file.startsWith(base + path.sep)) return null;
  try { if (!fs.statSync(file).isFile()) return null; } catch (e) { return null; }
  return file;
}

module.exports = { resolveAppFile, mimeFor, SCHEME, HOST };
