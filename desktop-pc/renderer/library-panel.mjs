import { coverArt } from './cover-art.mjs';

export const drawnCheck = '<svg class="ico drawn-check" aria-hidden="true" viewBox="0 0 24 24"><path pathLength="1" d="m5 12 4.4 4.4L19 7" /></svg>';

export function bindLibraryPanel(dialog, api, songIdentity, onSave) {
  const title = dialog.querySelector('h2');
  const nameLabel = dialog.querySelector('.library-name');
  const name = nameLabel.querySelector('input');
  const modes = dialog.querySelector('.library-modes');
  const tabs = dialog.querySelector('.library-tabs');
  const tabButtons = [...tabs.querySelectorAll('[data-tab]')];
  const line = tabs.querySelector('.library-tab-line');
  const body = dialog.querySelector('.library-choices');
  const status = dialog.querySelector('.library-status');
  const save = dialog.querySelector('#library-save');
  const picked = new Map();
  const lists = new Map();
  let mode;
  let tab;
  let song;
  let busy = false;
  let revision = 0;
  let session = 0;
  let focusFrom;

  function message(text) {
    const el = document.createElement('p');
    el.className = 'library-empty';
    el.textContent = text;
    return el;
  }

  function button(text, className, action) {
    const el = document.createElement('button');
    el.type = 'button';
    el.className = className;
    el.textContent = text;
    el.onclick = action;
    return el;
  }

  function controls() {
    status.textContent = mode === 'merge' ? `已选 ${lists.size} / 2 个歌单`
      : mode === 'add' ? (lists.values().next().value?.name || '选一个歌单') : `已选 ${picked.size} 首`;
    save.disabled = busy || (mode !== 'add' && !name.value.trim()) ||
      (mode === 'merge' && lists.size !== 2) || (mode === 'add' && lists.size !== 1);
  }

  function toggleItem(map, key, item, limit = Infinity) {
    if (map.has(key)) map.delete(key);
    else if (map.size < limit) map.set(key, item);
    else if (limit === 1) { map.clear(); map.set(key, item); }
    else { status.textContent = '请先取消一个已选歌单'; return; }
    controls();
    for (const el of body.querySelectorAll('[data-choice]')) el.setAttribute('aria-pressed', String(map.has(el.dataset.choice)));
  }

  function choice(label, subtitle, cover, action, selected, key) {
    const el = button('', 'library-choice', action);
    const text = document.createElement('span');
    text.className = 'library-choice-text';
    const main = document.createElement('strong');
    main.textContent = label;
    const sub = document.createElement('span');
    sub.textContent = subtitle;
    text.append(main, sub);
    el.append(coverArt(cover, 'library-choice-art'), text);
    if (key !== undefined) {
      el.dataset.choice = key;
      el.setAttribute('aria-pressed', String(selected));
      el.insertAdjacentHTML('beforeend', drawnCheck);
    }
    return el;
  }

  function songChoices(tracks, target) {
    if (!tracks.length) { target.replaceChildren(message('这里还没有歌曲')); return; }
    target.replaceChildren(...tracks.map(track => {
      const key = songIdentity(track);
      return choice(track.title, track.artist, track.coverUrl, () => toggleItem(picked, key, track), picked.has(key), key);
    }));
  }

  async function showSongsInPlaylist(id) {
    const token = ++revision;
    body.replaceChildren(message('正在读取歌单…'));
    try {
      const playlist = await api.playlists.get(id);
      if (token !== revision) return;
      if (!playlist) throw new Error('歌单已不存在');
      const songs = document.createElement('div');
      songChoices(playlist.songs, songs);
      body.replaceChildren(button('‹ 返回歌单', 'library-inline', loadTab), songs);
      body.scrollTop = 0;
    } catch (error) { if (token === revision) body.replaceChildren(message(error.message)); }
  }

  function showSearch(token) {
    const form = document.createElement('form');
    form.className = 'library-search';
    const input = document.createElement('input');
    input.type = 'search';
    input.placeholder = '搜索歌曲、歌手';
    input.setAttribute('aria-label', input.placeholder);
    const submit = button('搜索', 'library-inline', null);
    submit.type = 'submit';
    const results = document.createElement('div');
    form.append(input, submit);
    body.replaceChildren(form, results);
    let search = 0;
    form.onsubmit = async event => {
      event.preventDefault();
      const query = input.value.trim();
      if (!query) return;
      const request = ++search;
      results.replaceChildren(message('正在搜索…'));
      try {
        const result = await api.search(query, 40);
        if (token === revision && request === search) songChoices(result.songs, results);
      } catch (error) { if (token === revision && request === search) results.replaceChildren(message(error.message)); }
    };
  }

  async function loadTab() {
    const token = ++revision;
    body.scrollTop = 0;
    if (mode === 'create' && tab === 'search') { showSearch(token); return; }
    body.replaceChildren(message('正在加载…'));
    try {
      if (mode === 'create' && tab === 'favorites') {
        const favorites = await api.favorites.list();
        if (token === revision) songChoices(favorites, body);
        return;
      }
      const playlists = await api.playlists.list();
      if (token !== revision) return;
      body.replaceChildren(...playlists.map(playlist => {
        const key = playlist.id;
        const act = mode === 'create' ? () => showSongsInPlaylist(key)
          : () => toggleItem(lists, key, playlist, mode === 'merge' ? 2 : 1);
        return choice(playlist.name, `${playlist.count} 首`, playlist.coverUrl, act, lists.has(key), mode === 'create' ? undefined : key);
      }));
      if (!playlists.length) body.append(message('还没有歌单'));
      if (mode === 'add') body.append(button('+ 新建歌单', 'library-inline', () => {
        picked.set(songIdentity(song), song);
        setMode('create');
        name.focus();
      }));
    } catch (error) { if (token === revision) body.replaceChildren(message(error.message)); }
  }

  function positionLine(animate = false) {
    const active = tabButtons.find(el => el.dataset.tab === tab);
    const left = active.offsetLeft;
    const right = left + active.offsetWidth;
    if (animate) {
      const currentCenter = line.offsetLeft + line.offsetWidth / 2;
      line.dataset.slide = (left + right) / 2 > currentCenter ? 'right' : 'left';
    } else {
      delete line.dataset.slide;
    }
    line.style.left = `${left}px`;
    line.style.right = `${tabs.clientWidth - right}px`;
  }

  function setTab(next, animate = false) {
    tab = next;
    for (const el of tabButtons) {
      const selected = el.dataset.tab === tab;
      el.setAttribute('aria-selected', String(selected));
      el.tabIndex = selected ? 0 : -1;
    }
    body.setAttribute('aria-labelledby', 'library-tab-' + tab);
    positionLine(animate);
    loadTab();
  }

  function setMode(next) {
    mode = next;
    lists.clear();
    title.textContent = { create: '新建歌单', merge: '合并歌单', add: '添加到歌单' }[mode];
    nameLabel.hidden = mode === 'add';
    modes.hidden = mode === 'add';
    tabs.hidden = mode !== 'create';
    save.textContent = { create: '创建歌单', merge: '合并为新歌单', add: '添加' }[mode];
    for (const el of modes.children) el.setAttribute('aria-pressed', String(el.dataset.mode === mode));
    body.setAttribute('role', mode === 'create' ? 'tabpanel' : 'group');
    body.removeAttribute('aria-labelledby');
    if (mode === 'create') setTab(tab || 'playlists');
    else loadTab();
    controls();
  }

  function open(next, track) {
    session++;
    busy = false;
    song = track;
    picked.clear();
    tab = 'playlists';
    name.value = '';
    focusFrom = document.activeElement;
    if (!dialog.open) dialog.showModal();
    setMode(next);
    if (next !== 'add') name.focus();
  }

  for (const el of modes.children) el.onclick = () => { if (!busy && mode !== el.dataset.mode) setMode(el.dataset.mode); };
  for (const el of tabButtons) el.onclick = () => { if (tab !== el.dataset.tab) setTab(el.dataset.tab, true); };
  tabs.onkeydown = event => {
    const step = { ArrowLeft: -1, ArrowRight: 1 }[event.key];
    if (!step) return;
    const index = (tabButtons.indexOf(document.activeElement) + step + tabButtons.length) % tabButtons.length;
    event.preventDefault();
    tabButtons[index].click();
    tabButtons[index].focus();
  };
  name.oninput = controls;
  dialog.querySelector('#library-close').onclick = () => dialog.close();
  dialog.onclick = event => { if (event.target === dialog) {
    const r = dialog.getBoundingClientRect();
    if (event.clientX < r.left || event.clientX > r.right || event.clientY < r.top || event.clientY > r.bottom) dialog.close();
  } };
  dialog.onclose = () => {
    if (dialog.open) return;
    revision++;
    session++;
    if (focusFrom?.getClientRects().length) focusFrom.focus({ preventScroll: true });
  };
  save.onclick = async () => {
    if (busy) return;
    const current = session;
    const operation = mode;
    busy = true;
    controls();
    try {
      const result = mode === 'create' ? await api.playlists.create(name.value, [...picked.values()])
        : mode === 'merge' ? await api.playlists.merge(name.value, [...lists.keys()])
        : await api.playlists.append(lists.keys().next().value, song);
      if (session === current && dialog.open) dialog.close();
      onSave(result, operation);
    } catch (error) {
      if (session === current) { busy = false; controls(); status.textContent = error.message.replace(/^Error invoking remote method '[^']+': Error: /, ''); }
    }
  };
  new ResizeObserver(() => { if (dialog.open && mode === 'create') positionLine(); }).observe(tabs);
  return { open };
}
