'use strict';

const $ = (selector, root = document) => root.querySelector(selector);
const pick = (values, key) => Object.prototype.hasOwnProperty.call(values, key) ? values[key] : '';
const e = value => String(value == null ? '' : value).replace(/[&<>"']/g, part =>
  ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[part]);
const validImage = value => typeof value === 'string' && /^https:\/\/image\.tmdb\.org\/t\/p\/w\d+\/[A-Za-z\d._-]+$/.test(value) ? value : '';
const qty = value => Number(value || 0).toLocaleString();
function size(value) {
  const units = ['B','KiB','MiB','GiB','TiB'];
  let amount = Math.max(0, Number(value) || 0), i = 0;
  while (amount >= 1024 && i < 4) { amount /= 1024; i++; }
  return amount.toFixed(i ? 1 : 0) + ' ' + units[i];
}
const percent = value => Math.round(Math.max(0, Math.min(1, Number(value) || 0)) * 100);
const glyphs = {
  queue:'M12 3v12m-4-4 4 4 4-4M5 19h14',
  search:'m20 20-4-4M17 10.5A6.5 6.5 0 1 1 4 10.5a6.5 6.5 0 0 1 13 0Z',
  discover:'m12 3 2.4 6.6L21 12l-6.6 2.4L12 21l-2.4-6.6L3 12l6.6-2.4L12 3Z',
  phone:'M8 3h8a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2Zm3 15h2',
  storage:'M3 6h7l2 2h9v10H3Z',
  analytics:'M4 19h16M6 15l4-4 3 2 5-7',
  rss:'M5 6a13 13 0 0 1 13 13M5 11a8 8 0 0 1 8 8M5 18v1',
  settings:'M5 6h14M5 12h14M5 18h14M8 4v4m7 2v4m-5 2v4',
  plus:'M12 5v14M5 12h14',
  pause:'M9 5v14m6-14v14',
  play:'m9 5 11 7-11 7Z',
  back:'m14 5-7 7 7 7',
  next:'m10 5 7 7-7 7',
  close:'m6 6 12 12M18 6 6 18',
  refresh:'M20 8v5h-5M4 16v-5h5m-4 0a7 7 0 0 1 12-4l3 3M4 14l3 3a7 7 0 0 0 12-4',
  movie:'M4 4h16v16H4ZM4 9h16M9 4v5m6-5v5',
  copy:'M8 8h12v12H8ZM4 16V4h12',
  tag:'M3 4h8l10 10-7 7L3 10Zm4 3h.01',
  radio:'M8 16a5.7 5.7 0 0 1 8-8m-11 3c-1.2 3.5 0 6 2 8M12 12h.01m4 4a5.7 5.7 0 0 0 0-8',
  check:'m5 13 4 4L19 7',
  qr:'M3 3h6v6H3Zm12 0h6v6h-6ZM3 15h6v6H3Zm11-3v3h3v5m3-7v3m-6 5h.01',
  list:'M8 5h12M8 12h12M8 19h12M4 5h.01M4 12h.01M4 19h.01'
};
function icon(name) {
  return name && glyphs[name] ? '<svg class="glyph" viewBox="0 0 24 24" aria-hidden="true"><path d="' + glyphs[name] + '"/></svg>' : '';
}
function btn(label, action, style = '', symbol = '', value = '') {
  return '<button type="button" class="button ' + e(style) + '" data-action="' + e(action) + '" data-value="' + e(value) + '">' +
    icon(symbol) + e(label) + '</button>';
}
function iconBtn(label, action, symbol, value = '') {
  return '<button type="button" class="icon-button" data-action="' + e(action) + '" data-value="' + e(value) +
    '" title="' + e(label) + '" aria-label="' + e(label) + '">' + icon(symbol) + '</button>';
}
const backButton = () => btn('Back','goBack','ghost','back');
const wait = message => '<div class="empty" role="status"><p><span class="spinner"></span>' + e(message) + '</p></div>';
const empty = (title, detail, symbol = 'queue', actions = '') =>
  '<div class="empty">' + icon(symbol) + '<h2>' + e(title) + '</h2><p>' + e(detail) + '</p>' + actions + '</div>';
const options = (items, selected) => items.map(item => '<option value="' + e(item) + '"' + (item === selected ? ' selected' : '') + '>' + e(item) + '</option>').join('');
const screen = $('#screen'), topbar = $('#topbar'), nav = $('#nav'), overlay = $('#overlay');
const listeners = new Map();
let sequence = 0;
const ui = {
  current: {name:'transfers',args:{},serial:0}, history:[], serial:0, jobs:[], selected:'', checked:new Set(),
  prefs:{theme:'Dark',motion:true,options:{categories:[]}}, demo:false, clipboard:'', clipboardPrompt:''
};
const navigation = [
  ['Workspace',[['transfers','Transfers','queue'],['search','Torrent search','search'],['discover','Discover','discover']]],
  ['Library',[['pairing','Mobile pairing','phone'],['storage','Storage','storage'],['analytics','Analytics','analytics'],
    ['rss','RSS feeds','rss'],['direct','Direct downloads','queue']]],
  ['', [['settings','Settings','settings']]]
];
function api(action, input = {}) {
  if (ui.demo) {
    const example = previewPayload(action,input);
    if (example !== undefined) return Promise.resolve(example);
  }
  return new Promise((resolve,reject) => {
    if (!window.dropletBackend) { reject(new Error('Droplet is starting.')); return; }
    const id = String(++sequence);
    listeners.set(id,{resolve,reject});
    try { window.dropletBackend.request(id,action,JSON.stringify(input)); }
    catch (failure) { listeners.delete(id); reject(failure); }
  });
}
window.dropletAnswer = (id, ok, text) => {
  const pending = listeners.get(id);
  if (!pending) return;
  listeners.delete(id);
  let body;
  try { body = JSON.parse(text); }
  catch (error) { pending.reject(error); return; }
  if (ok) pending.resolve(body); else pending.reject(new Error(body || 'Droplet could not finish the action.'));
};
function notice(message, error = false) {
  const entry = document.createElement('div');
  entry.className = 'notice' + (error ? ' error' : '');
  entry.textContent = String(message);
  $('#notices').append(entry);
  setTimeout(() => entry.remove(), error ? 5600 : 3000);
}
const failed = err => notice(err && err.message ? err.message : String(err), true);
async function perform(task, control) {
  if (control) control.disabled = true;
  try { return await task(); }
  catch (err) { failed(err); return undefined; }
  finally { if (control && control.isConnected) control.disabled = false; }
}
function top(title, subtitle, actions = '') {
  topbar.innerHTML = '<div><h1>' + e(title) + '</h1>' + (subtitle ? '<p>' + e(subtitle) + '</p>' : '') +
    '</div><div class="top-actions">' + actions + '</div>';
}
function applyPreferences(prefs) {
  ui.prefs = prefs;
  const theme = document.body.dataset;
  theme.theme = prefs.theme || 'System';
  theme.system = prefs.options.systemLight ? 'light' : 'dark';
  theme.motion = String(prefs.motion !== false);
  theme.living = String(Boolean(prefs.living));
  theme.scene = prefs.scene || 'Tide';
  const custom = prefs.options.windowsAccent;
  if (/^#[0-9a-f]{6}$/i.test(custom || '')) document.body.style.setProperty('--accent',custom);
  else document.body.style.removeProperty('--accent');
  $('#version').textContent = prefs.version || '';
  drawNavigation();
}
function drawNavigation() {
  const current = ['title','collection','watchlist','catalogSearch','player'].includes(ui.current.name) ? 'discover' : ui.current.name;
  nav.innerHTML = navigation.map(([group, items]) => (group ? '<div class="nav-group">' + e(group) + '</div>' : '') +
    items.filter(([id]) => (id !== 'discover' || ui.prefs.discover !== false) && (id !== 'direct' || ui.prefs.direct))
      .map(([id,name,mark]) => '<button class="nav-item" data-route="' + id + '"' +
        (current === id ? ' aria-current="page"' : '') + '>' + icon(mark) + e(name) + '</button>').join('')).join('');
}
function navigate(name, args = {}, replace = false) {
  if (!replace && ui.current.name) ui.history.push({name:ui.current.name,args:ui.current.args,scroll:screen.scrollTop});
  ui.current = {name,args,serial:++ui.serial};
  drawNavigation();
  screen.scrollTop = 0;
  renderRoute();
}
function goBack() {
  const last = ui.history.pop();
  if (!last) { navigate('transfers', {}, true); return; }
  navigate(last.name,last.args,true);
  requestAnimationFrame(() => { screen.scrollTop = last.scroll || 0; });
}
function renderRoute() {
  const render = pick({
    transfers:showTransfers, search:showSearch, discover:showDiscover, title:showTitle, collection:showCollection,
    watchlist:showWatchlist, catalogSearch:showCatalogSearch, player:showPlayer, pairing:showPairing, storage:showStorage, analytics:showAnalytics,
    rss:showRss, direct:showDirect, settings:showSettings
  },ui.current.name);
  if (render) render(ui.current.args);
}
const alive = serial => ui.current.serial === serial;
function page(html, classes = '') { screen.innerHTML = '<section class="page ' + classes + '">' + html + '</section>'; }
let oldFocus;
function dialog(title, body, options = {}) {
  if (overlay.hidden) oldFocus = document.activeElement;
  overlay.hidden = false;
  overlay.innerHTML = '<section class="dialog ' + (options.large ? 'large' : '') +
    '" role="dialog" aria-modal="true" aria-label="' + e(title) + '"><header><h2>' + e(title) + '</h2>' +
    iconBtn('Close','closeDialog','close') + '</header><div class="dialog-body">' + body + '</div></section>';
  const focus = $('input,textarea,select',overlay) || $('button',overlay);
  if (focus) focus.focus();
  return $('.dialog-body',overlay);
}
function dismiss() {
  overlay.hidden = true; overlay.innerHTML = '';
  if (oldFocus && oldFocus.isConnected) oldFocus.focus();
}
function promptForm(title, fields, okay, result, message = '') {
  const body = dialog(title, '<form>' + (message ? '<p class="muted">' + e(message) + '</p>' : '') + fields +
    '<footer>' + btn('Cancel','closeDialog','ghost') + '<button type="submit" class="button primary">' + e(okay) + '</button></footer></form>');
  $('form',body).onsubmit = event => {
    event.preventDefault();
    const values = Object.fromEntries(new FormData(event.currentTarget));
    body.querySelectorAll('input[type=checkbox]').forEach(box => { if (box.name) values[box.name] = box.checked; });
    perform(async () => { const close = await result(values, body); if (close !== false) dismiss(); }, $('button[type=submit]',body));
  };
  return body;
}
function input(name,label,value = '',type = 'text',extra = '') {
  return '<label>' + e(label) + '<input name="' + e(name) + '" type="' + e(type) + '" value="' + e(value) + '" ' + extra + '></label>';
}
function checkbox(name,label,value = false) {
  return '<label class="inline"><input type="checkbox" name="' + e(name) + '"' + (value ? ' checked' : '') + '>' + e(label) + '</label>';
}
function fieldSearch(id, placeholder, value = '') {
  return '<label class="field">' + icon('search') + '<input id="' + e(id) + '" aria-label="' + e(placeholder) +
    '" placeholder="' + e(placeholder) + '" value="' + e(value) + '" autocomplete="off"></label>';
}
function detailsRow(head, description, action = '') {
  return '<div class="data-row"><div><strong>' + e(head) + '</strong>' +
    (description ? '<small class="muted">' + e(description) + '</small>' : '') + '</div>' +
    (action ? '<div class="actions">' + action + '</div>' : '') + '</div>';
}
const actionHandlers = {
  goBack, closeDialog:dismiss,
  copy: async (value,control) => { await api('copy',{text:value}); notice('Copied'); },
  goSettings: () => navigate('settings',{}),
  routeDesktop: () => navigate('pairing',{})
};
document.addEventListener('click', event => {
  if (event.target === overlay) { dismiss(); return; }
  const route = event.target.closest('[data-route]');
  if (route) { navigate(route.dataset.route,{}); return; }
  const control = event.target.closest('[data-action]');
  if (!control || control.disabled) return;
  const handler = pick(actionHandlers,control.dataset.action);
  if (handler) perform(() => handler(control.dataset.value,control,event),null);
});
document.addEventListener('keydown', event => {
  if (event.key === 'Escape') {
    if (!overlay.hidden) { event.preventDefault(); dismiss(); }
    else if (ui.history.length) { event.preventDefault(); goBack(); }
  }
  if (event.key === 'Tab' && !overlay.hidden) {
    const items = Array.from(overlay.querySelectorAll('button:not([disabled]),input:not([disabled]),textarea,select,a[href]'));
    if (items.length && (event.shiftKey && document.activeElement === items[0] ||
      !event.shiftKey && document.activeElement === items[items.length - 1])) {
      event.preventDefault();
      items[event.shiftKey ? items.length - 1 : 0].focus();
    }
  }
});
const samples = [
  {id:'sample1',name:'Fedora Workstation 43 · x86_64',state:'Downloading',progress:.64,downloadBytesPerSecond:22470000,uploadBytesPerSecond:275000,sizeBytes:3610000000,category:'Linux',peers:18,seeds:32},
  {id:'sample2',name:'Debian 13 · Netinst',state:'Seeding',progress:1,downloadBytesPerSecond:0,uploadBytesPerSecond:1050000,sizeBytes:790000000,category:'Linux',peers:9,seeds:15},
  {id:'sample3',name:'Blender Open Movie · Spring',state:'Paused',progress:.28,downloadBytesPerSecond:0,uploadBytesPerSecond:0,sizeBytes:1800000000,category:'Media',peers:0,seeds:0},
  {id:'sample4',name:'Ubuntu 26.04 LTS · Desktop',state:'Queued',progress:.09,downloadBytesPerSecond:0,uploadBytesPerSecond:0,sizeBytes:4035000000,category:'Linux',peers:0,seeds:0}
];
window.dropletStart = async preview => {
  ui.demo = Boolean(preview);
  try {
    applyPreferences(await api('state'));
    if (ui.demo) {
      applyPreferences({...ui.prefs,theme:'Dark',living:true,scene:'Tide',motion:true,direct:true,
        options:{...ui.prefs.options,tmdb:true,categories:['Linux','Media']}});
      ui.jobs = samples.slice(); ui.selected = samples[0].id;
    } else ui.jobs = await api('queue');
    navigate(preview==='smoke' ? 'transfers' : preview || 'transfers', {}, true);
    $('#engine-state').textContent = 'Engine ready';
    if (preview==='smoke') runUiSmoke();
    if (!ui.demo) {
      setInterval(async () => {
        if (document.hidden) return;
        try {
          const next = await api('queue');
          if (JSON.stringify(next) !== JSON.stringify(ui.jobs)) {
            ui.jobs = next;
            if (ui.current.name === 'transfers') updateQueue();
          }
          if (ui.current.name === 'direct') updateDirect(false);
        } catch (_) { /* periodic refresh will retry */ }
      }, 1700);
      setInterval(async () => {
        if (document.hidden || !document.hasFocus() || !ui.prefs.options.clipboard) return;
        try {
          const copied = await api('clipboard');
          if (typeof copied === 'string' && /^magnet:\?/i.test(copied) && copied.length < 32000 && copied !== ui.clipboard) {
            ui.clipboard = copied; ui.clipboardPrompt = copied;
            if (ui.current.name === 'transfers') updateQueue();
          }
        } catch (_) { /* clipboard can be occupied by another app */ }
      }, 3500);
    }
  } catch (failure) { $('#engine-state').textContent = 'Startup error'; failed(failure); }
};
window.dropletNavigate = route => navigate(route,{});
window.dropletActivate = serialized => {
  try { addDialog(JSON.parse(serialized).join('\n')); }
  catch (error) { failed(error); }
};
window.dropletOpen = () => addDialog('');
window.dropletRefresh = () => {
  if (ui.current.name === 'discover') showDiscover({refresh:true});
  else renderRoute();
};
