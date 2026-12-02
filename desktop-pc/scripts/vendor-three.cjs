// 构建前置步骤：把 npm 包里的 three.js 复制到 renderer/vendor，渲染进程用相对路径 import。
// 这样打包时 three 不必作为生产依赖整体塞进 asar。
'use strict';
const fs = require('fs');
const path = require('path');

const root = path.join(__dirname, '..');
const outDir = path.join(root, 'renderer', 'vendor');
const outFile = path.join(outDir, 'three.module.min.js');

function candidates() {
  const list = [];
  try {
    const pkg = require.resolve('three/package.json', { paths: [root] });
    const dir = path.dirname(pkg);
    list.push(path.join(dir, 'build', 'three.module.min.js'));
    list.push(path.join(dir, 'build', 'three.module.js'));
  } catch (e) {
    // 没装 three 时下面给出手工路径兜底
  }
  list.push(path.join(root, 'node_modules', 'three', 'build', 'three.module.min.js'));
  list.push(path.join(root, 'node_modules', 'three', 'build', 'three.module.js'));
  return list;
}

const src = candidates().find((p) => fs.existsSync(p));
if (!src) {
  console.error('[vendor-three] 未找到 three.js，请先在 desktop-pc 目录执行 npm install');
  process.exit(1);
}

fs.mkdirSync(outDir, { recursive: true });
fs.copyFileSync(src, outFile);
fs.copyFileSync(path.join(root, 'build', 'icon.ico'), path.join(outDir, 'app-icon.ico'));
console.log('[vendor-three] ' + path.basename(src) + ' -> renderer/vendor/three.module.min.js');
