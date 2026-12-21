'use strict';
// Готовит папку desktop/ к запуску и сборке:
//  - копирует index.html и icon/ из корня репозитория в desktop/app/
//  - вписывает номер сборки и версию (как это делает сборка APK)
//  - ставит версию из файла VERSION в desktop/package.json
// Запуск: node prepare.js   (в GitHub Actions переменные BUILD и GITHUB_REPOSITORY задаются сами)

const fs = require('fs');
const path = require('path');

const root = path.join(__dirname, '..');
const appDir = path.join(__dirname, 'app');

const ver = fs.readFileSync(path.join(root, 'VERSION'), 'utf8').trim();
const build = /^\d+$/.test(process.env.BUILD || '') ? process.env.BUILD : '0';
const repo = process.env.GITHUB_REPOSITORY || '';

let html = fs.readFileSync(path.join(root, 'index.html'), 'utf8');
const re = /\/\*BUILD_INFO\*\/[\s\S]*?\/\*END_BUILD_INFO\*\//;
if (!re.test(html)) throw new Error('В index.html не найден блок BUILD_INFO');
const info = '/*BUILD_INFO*/window.VITOK_BUILD=' + build + ';window.VITOK_REPO="' + repo + '";window.VITOK_VER="' + ver + '";/*END_BUILD_INFO*/';
html = html.replace(re, () => info);

fs.rmSync(appDir, { recursive: true, force: true });
fs.mkdirSync(appDir, { recursive: true });
fs.writeFileSync(path.join(appDir, 'index.html'), html);
if (fs.existsSync(path.join(root, 'icon'))) {
  fs.cpSync(path.join(root, 'icon'), path.join(appDir, 'icon'), { recursive: true });
}

// 5.16 -> 5.16.0 (electron-builder требует версию из трёх чисел)
const parts = ver.split('.').map(x => String(parseInt(x, 10) || 0));
while (parts.length < 3) parts.push('0');
const pkgPath = path.join(__dirname, 'package.json');
const pkg = JSON.parse(fs.readFileSync(pkgPath, 'utf8'));
pkg.version = parts.slice(0, 3).join('.');
pkg.homepage = repo ? 'https://github.com/' + repo : (pkg.homepage || 'https://github.com/');
fs.writeFileSync(pkgPath, JSON.stringify(pkg, null, 2) + '\n');

console.log('Готово: версия ' + pkg.version + ', сборка ' + build + ', файлы в ' + appDir);
