// 生成 renderer/__preview.html：以外部脚本方式挂载 mock（CSP 禁止内联脚本）。
// 仅本地开发用，产物已 gitignore，不进入打包。
'use strict';
const fs = require('fs');
const path = require('path');

const dir = path.join(__dirname, '..', 'renderer');
const html = fs.readFileSync(path.join(dir, 'index.html'), 'utf8');

const injected = html.replace(
  '<script type="module" src="galaxy.js"></script>',
  '<script src="/__preview-mock.js"></script>\n  <script type="module" src="galaxy.js"></script>'
);

if (injected === html) {
  console.error('[make-preview] 未找到注入点，请检查 index.html 的 script 标签');
  process.exit(1);
}
fs.writeFileSync(path.join(dir, '__preview.html'), injected, 'utf8');
console.log('[make-preview] renderer/__preview.html 已生成');
