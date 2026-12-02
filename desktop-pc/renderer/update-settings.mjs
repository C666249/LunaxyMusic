export function bindUpdateSettings(api) {
  const select = id => document.getElementById('updates-' + id);
  const check = select('check');
  const download = select('download');
  const open = select('open');
  const progress = select('progress');
  const status = select('status');
  if (!api) {
    check.disabled = true;
    return;
  }
  let busy = false;

  function setBusy(value) {
    busy = value;
    for (const button of [check, download, open]) button.disabled = value;
  }
  function showProgress(received, total) {
    if (progress.hidden || !total) return;
    progress.value = Math.floor(received / total * 100);
    status.textContent = progress.value >= 100 ? '正在验证下载文件…' : '正在下载新版 ' + progress.value + '%';
  }

  api.info().then(({ version }) => {
    select('current').textContent = '当前版本 ' + version;
    document.getElementById('pc-version').textContent = 'v' + version;
  }).catch(() => {});
  api.onProgress(({ received, total }) => showProgress(received, total));

  check.addEventListener('click', async () => {
    if (busy) return;
    setBusy(true);
    open.hidden = download.hidden = true;
    status.textContent = '正在检查 GitHub 上的 PC 版本…';
    try {
      const result = await api.check();
      if (result.error) status.textContent = result.error;
      else if (result.upToDate) status.textContent = '已是最新发布的 PC 版本';
      else {
        status.textContent = '发现新版 v' + result.version + ' · ' + Math.round(result.size / 1048576) + ' MB';
        download.hidden = false;
      }
    } catch { status.textContent = '检查更新失败，请稍后重试'; }
    finally { setBusy(false); }
  });
  download.addEventListener('click', async () => {
    if (busy) return;
    setBusy(true);
    progress.hidden = false;
    progress.value = 0;
    status.textContent = '正在连接下载服务器…';
    try {
      const result = await api.download();
      if (result.error) status.textContent = result.error;
      else {
        status.textContent = 'v' + result.version + ' 已下载到「下载 / Lunaxy PC」并通过校验';
        open.textContent = result.type === 'portable' ? '打开新版' : '运行安装包';
        open.hidden = false;
        download.hidden = true;
      }
    } catch { status.textContent = '下载失败，请重试'; }
    finally { progress.hidden = true; setBusy(false); }
  });
  open.addEventListener('click', async () => {
    if (busy) return;
    setBusy(true);
    try {
      const result = await api.open();
      if (result.error) status.textContent = result.error;
    } catch { status.textContent = '无法打开更新文件'; }
    finally { setBusy(false); }
  });
}
