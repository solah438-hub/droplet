'use strict';

const $ = (selector, root = document) => root.querySelector(selector);
const pick = (values, key) => Object.prototype.hasOwnProperty.call(values, key) ? values[key] : '';
const e = value => String(value == null ? '' : value).replace(/[&<>"']/g, part =>
  ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[part]);
const validImage = value => typeof value === 'string' && /^https:\/\/image\.tmdb\.org\/t\/p\/w(?:342|780)\/[A-Za-z0-9_-]+\.jpe?g$/.test(value) ? value : '';
const qty = value => Number(value || 0).toLocaleString();
function size(value) {
  const units = ['B','KiB','MiB','GiB','TiB'];
  let amount = Math.max(0, Number(value) || 0), i = 0;
  while (amount >= 1024 && i < 4) { amount /= 1024; i++; }
  return amount.toFixed(i ? 1 : 0) + ' ' + units[i];
}
const percent = value => Math.round(Math.max(0, Math.min(1, Number(value) || 0)) * 100);
// Lucide 1.85.0 vector geometry. See licenses/lucide.txt.
const glyphs = {
  queue:["M12 15V3","M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4","m7 10 5 5 5-5"],
  search:["m21 21-4.34-4.34","M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0Z"],
  discover:["M11.017 2.814a1 1 0 0 1 1.966 0l1.051 5.558a2 2 0 0 0 1.594 1.594l5.558 1.051a1 1 0 0 1 0 1.966l-5.558 1.051a2 2 0 0 0-1.594 1.594l-1.051 5.558a1 1 0 0 1-1.966 0l-1.051-5.558a2 2 0 0 0-1.594-1.594l-5.558-1.051a1 1 0 0 1 0-1.966l5.558-1.051a2 2 0 0 0 1.594-1.594z","M20 2v4","M22 4h-4","M2 20a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z"],
  phone:["M8 2h8q2 0 2 2v16q0 2 -2 2h-8q-2 0 -2 -2v-16q0 -2 2 -2Z","M12 18h.01"],
  storage:["M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z"],
  analytics:["M3 3v16a2 2 0 0 0 2 2h16","m19 9-5 5-4-4-3 3"],
  rss:["M4 11a9 9 0 0 1 9 9","M4 4a16 16 0 0 1 16 16","M4 19a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z"],
  settings:["M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915","M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z"],
  plus:["M5 12h14","M12 5v14"],
  pause:["M15 3h3q1 0 1 1v16q0 1 -1 1h-3q-1 0 -1 -1v-16q0 -1 1 -1Z","M6 3h3q1 0 1 1v16q0 1 -1 1h-3q-1 0 -1 -1v-16q0 -1 1 -1Z"],
  play:["M5 5a2 2 0 0 1 3.008-1.728l11.997 6.998a2 2 0 0 1 .003 3.458l-12 7A2 2 0 0 1 5 19z"],
  back:["m15 18-6-6 6-6"],
  next:["m9 18 6-6-6-6"],
  chevron:["m6 9 6 6 6-6"],
  close:["M18 6 6 18","m6 6 12 12"],
  refresh:["M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8","M21 3v5h-5","M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16","M8 16H3v5"],
  movie:["m12.296 3.464 3.02 3.956","M20.2 6 3 11l-.9-2.4c-.3-1.1.3-2.2 1.3-2.5l13.5-4c1.1-.3 2.2.3 2.5 1.3z","M3 11h18v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z","m6.18 5.276 3.1 3.899"],
  copy:["M10 8h10q2 0 2 2v10q0 2 -2 2h-10q-2 0 -2 -2v-10q0 -2 2 -2Z","M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"],
  tag:["M12.586 2.586A2 2 0 0 0 11.172 2H4a2 2 0 0 0-2 2v7.172a2 2 0 0 0 .586 1.414l8.704 8.704a2.426 2.426 0 0 0 3.42 0l6.58-6.58a2.426 2.426 0 0 0 0-3.42z","M7 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z"],
  radio:["M16.247 7.761a6 6 0 0 1 0 8.478","M19.075 4.933a10 10 0 0 1 0 14.134","M4.925 19.067a10 10 0 0 1 0-14.134","M7.753 16.239a6 6 0 0 1 0-8.478","M10 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z"],
  check:["M20 6 9 17l-5-5"],
  qr:["M4 3h3q1 0 1 1v3q0 1 -1 1h-3q-1 0 -1 -1v-3q0 -1 1 -1Z","M17 3h3q1 0 1 1v3q0 1 -1 1h-3q-1 0 -1 -1v-3q0 -1 1 -1Z","M4 16h3q1 0 1 1v3q0 1 -1 1h-3q-1 0 -1 -1v-3q0 -1 1 -1Z","M21 16h-3a2 2 0 0 0-2 2v3","M21 21v.01","M12 7v3a2 2 0 0 1-2 2H7","M3 12h.01","M12 3h.01","M12 16v.01","M16 12h1","M21 12v.01","M12 21v-1"],
  list:["M3 5h.01","M3 12h.01","M3 19h.01","M8 5h13","M8 12h13","M8 19h13"]
};
function icon(name) {
  return name && glyphs[name] ? '<svg class="glyph glyph-' + name + '" viewBox="0 0 24 24" aria-hidden="true">' +
    glyphs[name].map(stroke=>'<path pathLength="1" d="'+stroke+'"/>').join('') + '</svg>' : '';
}

function iconHoverTarget(node) {
  if (!(node instanceof Element)) return null;
  return node.closest('button,.field') || node.closest('.glyph');
}
document.addEventListener('pointerover', event=>{
  if((event.pointerType!=='mouse' && event.pointerType!=='pen') || event.buttons!==0) return;
  const target=iconHoverTarget(event.target);
  if(target && target!==iconHoverTarget(event.relatedTarget)) target.setAttribute('data-icon-hover','');
});
document.addEventListener('pointerout', event=>{
  if(event.pointerType!=='mouse' && event.pointerType!=='pen') return;
  const target=iconHoverTarget(event.target);
  if(target && target!==iconHoverTarget(event.relatedTarget)) target.removeAttribute('data-icon-hover');
});
function btn(label, action, style = '', symbol = '', value = '') {
  return '<button type="button" class="button ' + e(style) + (glyphs[symbol] ? ' has-glyph' : '') + '" data-action="' + e(action) + '" data-value="' + e(value) + '">' +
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
const livingCanvas=$('.living-backdrop');
const livingBrush=livingCanvas.getContext('2d');
const reducedMotion=window.matchMedia('(prefers-reduced-motion: reduce)');
const livingColors={Tide:['48,168,220','110,92,245'],Aurora:['48,201,148','52,124,219'],
  Dusk:['218,118,164','155,89,224'],'Ember Bloom':['255,143,86','200,66,113'],
  'Polar Glass':['111,217,247','89,141,237'],'Solar Eclipse':['235,174,103','116,102,206']};
let livingBounds=[], livingFrame=0, livingAnimation=0, livingLastPaint=0, livingPhase=0, livingLastFrame=null;
let livingScale=1;
const livingTextures=new Map();
function layoutLivingSurfaces() {
  if(document.body.dataset.living!=='true' || !ui.visible || livingFrame) return;
  livingFrame=requestAnimationFrame(()=>{
    livingFrame=0;
    const area=livingCanvas.getBoundingClientRect(), viewport=screen.getBoundingClientRect(), bounds=[];
    livingScale=Math.min(.65,800/Math.max(1,area.width));
    const width=Math.round(area.width*livingScale), height=Math.round(area.height*livingScale);
    if(livingCanvas.width!==width) livingCanvas.width=width;
    if(livingCanvas.height!==height) livingCanvas.height=height;
    const add=(areaNode,clip=area)=>{
      const box=areaNode.getBoundingClientRect();
      const left=Math.max(box.left,clip.left), right=Math.min(box.right,clip.right);
      const top=Math.max(box.top,clip.top), bottom=Math.min(box.bottom,clip.bottom);
      if(right<=left || bottom<=top) return;
      bounds.push([box.left-area.left,box.top-area.top,box.width,box.height,
        parseFloat(getComputedStyle(areaNode).borderTopLeftRadius) || 0,
        left-area.left,top-area.top,right-left,bottom-top]);
    };
    livingCanvas.classList.toggle('dialog-light',!overlay.hidden);
    if (!overlay.hidden) {
      overlay.querySelectorAll('.dialog:not(.quiet-dialog)').forEach(node=>add(node));
    } else {
      document.querySelectorAll('.rail .brand,.rail-bottom,.topbar .page-heading,.topbar .top-actions > *')
        .forEach(node=>add(node));
      const navViewport=nav.getBoundingClientRect();
      nav.querySelectorAll('.nav-item').forEach(node=>add(node,navViewport));
      screen.querySelectorAll('.panel:not(.queue-list):not(.settings-menu):not(#settings-fields),#settings-groups button,.settings-field,#settings-fields .panel-heading,.metric,.poster-grid .poster,.hero,.detail-hero,.detail-overview,.queue-item,.shelf-head')
        .forEach(node=>add(node,viewport));
      screen.querySelectorAll('.shelf-track').forEach(rail=>{
        const track=rail.getBoundingClientRect();
        if(track.bottom<=viewport.top || track.top>=viewport.bottom) return;
        const clip={left:Math.max(track.left,viewport.left),right:Math.min(track.right,viewport.right),
          top:Math.max(track.top,viewport.top),bottom:Math.min(track.bottom,viewport.bottom)};
        rail.querySelectorAll('.poster').forEach(node=>add(node,clip));
      });
    }
    livingBounds=bounds;
    if(!livingAnimation) livingAnimation=requestAnimationFrame(paintLivingTheme);
  });
}
function livingTexture(color) {
  if(livingTextures.has(color)) return livingTextures.get(color);
  const tile=document.createElement('canvas');
  tile.width=tile.height=128;
  const brush=tile.getContext('2d'), paint=brush.createRadialGradient(64,64,0,64,64,64);
  paint.addColorStop(0,'rgba('+color+',.16)');
  paint.addColorStop(1,'rgba('+color+',0)');
  brush.fillStyle=paint;
  brush.fillRect(0,0,128,128);
  livingTextures.set(color,tile);
  return tile;
}
function drawLivingScene(brush,width,height,scene,time) {
  const colors=livingColors[scene] || livingColors.Tide;
  const phase=time/1000;
  const orbits=colors.map((color,index)=>{
    if(scene==='Tide') return [.32+index*.35+Math.sin(phase*.26+index*Math.PI)*.31,
      .41+index*.25+Math.sin(phase*.16+index)*.07,.52];
    if(scene==='Aurora') return [.23+index*.49+Math.sin(phase*.21+index)*.12,
      .35+index*.25+Math.cos(phase*.32+index*Math.PI)*.27,.40];
    if(scene==='Dusk') return [.32+index*.35+Math.sin(phase*.13+index*Math.PI)*.24,
      .28+index*.36+Math.sin(phase*.13+index*Math.PI)*.19,.53];
    if(scene==='Ember Bloom') {
      const rise=(1-Math.cos(phase*.54+index*1.9))/2;
      return [.26+index*.47+Math.sin(phase*.35+index)*.09,.96-rise*.65,.36+rise*.13];
    }
    if(scene==='Polar Glass') return [.42+Math.sin(phase*.44+index*2.1)*.46,.24+index*.49,.38];
    if(scene==='Solar Eclipse') {
      const angle=phase*.34+index*Math.PI;
      return [.50+Math.cos(angle)*.32,.51+Math.sin(angle)*.33,.38];
    }
    return [.26+index*.48+Math.sin(phase/(index?12:9)+index)*.21,
      .42+index*.23+Math.cos(phase/(index?12:9)+index)*.17,index ? .49 : .55];
  });
  orbits.forEach(([x,y,spread],index)=>{
    const radius=Math.max(width,height)*spread;
    brush.drawImage(livingTexture(colors[index]),width*x-radius,height*y-radius,radius*2,radius*2);
  });
}
function paintLivingTheme(time) {
  livingAnimation=0;
  if(document.body.dataset.living!=='true' || document.hidden || !ui.visible) return;
  const moving=livingBounds.length>0 && ui.focused && document.body.dataset.motion!=='false' && !reducedMotion.matches;
  if(moving) livingAnimation=requestAnimationFrame(paintLivingTheme);
  if(moving && livingLastPaint && time-livingLastPaint<40) return;
  if(moving && livingLastFrame!=null) livingPhase+=Math.min(90,time-livingLastFrame);
  livingLastFrame=moving?time:null;
  livingLastPaint=time;
  const width=livingCanvas.width, height=livingCanvas.height;
  livingBrush.clearRect(0,0,width,height);
  if(!width || !height || !livingBounds.length) return;
  livingBrush.save();
  livingBrush.scale(livingScale,livingScale);
  livingBrush.beginPath();
  livingBounds.forEach(([x,y,w,h,r,left,top,width,height])=>{
    if(livingBrush.roundRect && x===left && y===top && w===width && h===height) livingBrush.roundRect(x,y,w,h,Math.min(r,w/2,h/2));
    else livingBrush.rect(left,top,width,height);
  });
  livingBrush.clip();
  drawLivingScene(livingBrush,width/livingScale,height/livingScale,document.body.dataset.scene,livingPhase);
  livingBrush.restore();
}
const livingLayoutObserver=new MutationObserver(records=>{
  if(records.some(record=>record.type==='attributes' ||
    [...record.addedNodes,...record.removedNodes].some(node=>node.nodeType===1))) layoutLivingSurfaces();
});
livingLayoutObserver.observe($('#app'),{childList:true,subtree:true,attributes:true,attributeFilter:['hidden']});
livingLayoutObserver.observe(overlay,{childList:true,subtree:true,attributes:true,attributeFilter:['hidden']});
screen.addEventListener('scroll',layoutLivingSurfaces,true);
nav.addEventListener('scroll',layoutLivingSurfaces);
window.addEventListener('resize',()=>{
  layoutLivingSurfaces();
  $('.dialog-body',overlay)?.inspectResize?.();
});
screen.addEventListener('animationend',event=>{if(event.target.classList.contains('page')) layoutLivingSurfaces();});
overlay.addEventListener('animationend',event=>{if(event.target.classList.contains('dialog')) layoutLivingSurfaces();});
document.addEventListener('visibilitychange',layoutLivingSurfaces);
if(typeof ResizeObserver==='function') new ResizeObserver(layoutLivingSurfaces).observe(screen);
const listeners = new Map();
let sequence = 0;
const ui = {
  current: {name:'transfers',args:{},serial:0}, history:[], serial:0, jobs:[], selected:'', checked:new Set(),
  prefs:{theme:'Dark',motion:true,options:{categories:[]}}, demo:false, visible:true, focused:true, clipboard:'', clipboardPrompt:''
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
  topbar.innerHTML = '<div class="page-heading"><h1>' + e(title) + '</h1>' + (subtitle ? '<p>' + e(subtitle) + '</p>' : '') +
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
  layoutLivingSurfaces();
  const custom = prefs.options.windowsAccent;
  if (/^#[0-9a-f]{6}$/i.test(custom || '')) document.body.style.setProperty('--accent',custom);
  else document.body.style.removeProperty('--accent');
  const palette = getComputedStyle(document.body);
  api('frameTheme',{dark:theme.theme!=='Light' && (theme.theme!=='System' || theme.system!=='light'),
    iconMotion:prefs.motion!==false && !reducedMotion.matches,
    background:palette.getPropertyValue('--base').trim(),text:palette.getPropertyValue('--text').trim(),
    border:palette.getPropertyValue('--stroke').trim()}).catch(()=>{});
  $('#version').textContent = prefs.version || '';
  drawNavigation();
}
function drawNavigation() {
  const current = ['title','collection','watchlist','catalogSearch'].includes(ui.current.name) ? 'discover' : ui.current.name;
  nav.innerHTML = navigation.map(([group, items]) => (group ? '<div class="nav-group">' + e(group) + '</div>' : '') +
    items.filter(([id]) => (id !== 'discover' || ui.prefs.discover !== false) && (id !== 'direct' || ui.prefs.direct))
      .map(([id,name,mark]) => '<button class="nav-item" data-route="' + id + '"' +
        (current === id ? ' aria-current="page"' : '') + '>' + icon(mark) + e(name) + '</button>').join('')).join('');
}
function navigate(name, args = {}, replace = false) {
  closeSelectMenu();
  closeContextMenu();
  if (!replace && ui.current.name) ui.history.push({name:ui.current.name,args:ui.current.args,scroll:screen.scrollTop});
  ui.current = {name,args,serial:++ui.serial};
  document.body.dataset.page=name;
  drawNavigation();
  screen.scrollTop = 0;
  renderRoute();
  if(name==='transfers' && engineReady && !ui.demo) refreshTransferQueue(true).catch(()=>{});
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
    watchlist:showWatchlist, catalogSearch:showCatalogSearch, pairing:showPairing, storage:showStorage, analytics:showAnalytics,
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
  overlay.innerHTML = '<section class="dialog ' + (options.large ? 'large ' : '') + e(options.style || '') +
    '" role="dialog" aria-modal="true" aria-label="' + e(title) + '"><header><div class="dialog-title">' +
    '<span class="dialog-mark">' + icon(options.icon || 'discover') + '</span><h2>' + e(title) + '</h2></div>' +
    iconBtn('Close','closeDialog','close') + '</header><div class="dialog-body">' + body + '</div></section>';
  const focus = $('input,textarea,select',overlay) || $('button',overlay);
  if (focus) focus.focus();
  return $('.dialog-body',overlay);
}
function dismiss() {
  closeSelectMenu();
  closeContextMenu();
  overlay.hidden = true; overlay.innerHTML = '';
  if (oldFocus && oldFocus.isConnected) oldFocus.focus();
}
function promptForm(title, fields, okay, result, message = '', appearance = {}) {
  const body = dialog(title, '<form>' + (message ? '<p class="muted">' + e(message) + '</p>' : '') + fields +
    '<footer>' + btn('Cancel','closeDialog','ghost') + '<button type="submit" class="button primary">' + e(okay) + '</button></footer></form>',appearance);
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
let selectMenu;
let contextMenu;
function closeContextMenu(restoreFocus=false) {
  if(!contextMenu) return;
  const {box,source}=contextMenu;
  contextMenu=null;
  box.remove();
  if(restoreFocus && source?.isConnected) source.focus();
}
function openContextMenu(source,x,y) {
  if (!(source instanceof Element)) return;
  closeSelectMenu(); closeContextMenu();
  const queue=source.closest('.queue-item');
  const result=source.closest('.result-card');
  const poster=source.closest('.poster[data-action=openTitle]');
  const file=source.closest('.data-row')?.querySelector('[data-action=fileMenu]');
  const id=queue?.dataset.value, searchIndex=result?.dataset.resultIndex;
  let entries=[];
  if(id) {
    const item=ui.jobs.find(row=>row.id===id);
    if(!item) return;
    const paused=['Paused','Paused by rule','Error','Complete'].includes(item.state);
    entries=[
      ['Open torrent details','list',()=>actionHandlers.selectTransfer(id,queue,{})],
      [paused?'Resume':'Pause',paused?'play':'pause',()=>queueAction(paused?'resume':'pause',false,[id])],
      ['Open download folder','storage',()=>api('openFolder',{id})],
      ['Copy magnet link','copy',async()=>{await api('copy',{text:await api('magnet',{id})});notice('Magnet copied');}],
      ['Torrent actions','settings',()=>{actionHandlers.selectTransfer(id,queue,{});transferMenu();}],
      ['Delete torrent','close',()=>confirmTorrentRemoval([id])]
    ];
  } else if(searchIndex!=null) {
    const row=searchState.results[Number(searchIndex)];
    if(!row) return;
    entries=[['Inspect files','list',()=>inspectSearch(row,true)],
      ['Download','queue',()=>inspectSearch(row)],['Copy source link','copy',async()=>{
        await api('copy',{text:row.magnet});notice('Source link copied');
      }]];
  } else if(poster) {
    const key=poster.dataset.value;
    entries=[['Open title details','movie',()=>actionHandlers.openTitle(key)],
      ['Toggle watchlist','plus',()=>actionHandlers.watchFromHero(key)]];
  } else if(file) {
    const index=file.dataset.value;
    entries=[['File actions','list',()=>actionHandlers.fileMenu(index)],['Set priority','settings',()=>actionHandlers.setFilePriority(index)],
      ['Open in VLC','play',()=>actionHandlers.playFile(index)]];
  } else if(source.closest('input,textarea')) {
    const field=source.closest('input,textarea');
    const allowed=['text','search','url','tel','email','password','textarea'].includes(field.type);
    if(!allowed) return;
    const edit=!field.readOnly && !field.disabled;
    if(field.type!=='password' && field.selectionStart<field.selectionEnd) {
      entries.push(['Copy selection','copy',()=>api('copy',{text:field.value.slice(field.selectionStart,field.selectionEnd)})]);
    }
    if(edit) entries.push(['Paste','copy',async()=>{
      const text=await api('clipboard');
      if(!text) return;
      const start=field.selectionStart ?? field.value.length, end=field.selectionEnd ?? start;
      field.value=field.value.slice(0,start)+text+field.value.slice(end);
      field.dispatchEvent(new Event('input',{bubbles:true}));
    }]);
    entries.push(['Select all','list',()=>{field.focus();field.select();}]);
  } else {
    const selected=String(window.getSelection() || '');
    if(selected.trim()) entries.push(['Copy selection','copy',()=>api('copy',{text:selected})]);
    if(overlay.hidden) entries.push(['Refresh this page','refresh',renderRoute]);
  }
  showContextOptions(source,x,y,entries);
}
function showContextOptions(source,x,y,entries) {
  closeSelectMenu(); closeContextMenu();
  if(!entries.length) return;
  const box=document.createElement('div');
  box.className='select-menu context-menu';
  box.setAttribute('role','menu');box.setAttribute('aria-label','Context actions');
  box.innerHTML=entries.map(([title,symbol],index)=>'<button type="button" role="menuitem" data-context-index="'+index+'">'+
    icon(symbol)+e(title)+'</button>').join('');
  document.body.append(box);
  box.style.left=Math.max(8,Math.min(x,window.innerWidth-box.offsetWidth-8))+'px';
  box.style.top=Math.max(8,Math.min(y,window.innerHeight-box.offsetHeight-8))+'px';
  contextMenu={box,source};
  box.onclick=event=>{
    const choice=event.target.closest('[data-context-index]');
    if(!choice) return;
    closeContextMenu(true); perform(entries[Number(choice.dataset.contextIndex)][2]);
  };
  $('button',box)?.focus();
}
window.dropletContextRequest = (x,y,keyboard) => {
  const source = keyboard ? document.activeElement : document.elementFromPoint(x,y);
  if (!(source instanceof Element)) return false;
  if(keyboard) {
    const bounds=source.getBoundingClientRect();
    x=bounds.left+10; y=bounds.bottom;
  }
  openContextMenu(source,x,y);
  return Boolean(contextMenu);
};
document.addEventListener('contextmenu',event=>event.preventDefault());
document.addEventListener('keydown',event=>{
  if(event.key==='ContextMenu' || event.shiftKey && event.key==='F10') {
    event.preventDefault();
    const box=event.target.getBoundingClientRect();
    openContextMenu(event.target,box.left+10,box.bottom);
  } else if(contextMenu) {
    const items=Array.from(contextMenu.box.querySelectorAll('button'));
    if(event.key==='Tab') {closeContextMenu(true);return;}
    if(event.key==='Escape') {event.preventDefault();event.stopImmediatePropagation();closeContextMenu(true);return;}
    if(event.key==='ArrowDown' || event.key==='ArrowUp') {
      event.preventDefault();
      const next=(items.indexOf(document.activeElement)+items.length+(event.key==='ArrowDown'?1:-1))%items.length;
      items[next]?.focus();
    }
  }
},true);
function closeSelectMenu(restoreFocus = false) {
  if (!selectMenu) return;
  const {box,source}=selectMenu;
  selectMenu=null;
  box.remove();
  source.removeAttribute('aria-expanded');
  if (restoreFocus && source.isConnected) source.focus();
}
function openSelectMenu(source) {
  if (selectMenu?.source===source) { closeSelectMenu(true); return; }
  closeSelectMenu();
  const box=document.createElement('div');
  const options=Array.from(source.options);
  if (!options.length) return;
  box.className='select-menu'; box.setAttribute('role','listbox');
  box.setAttribute('aria-label',source.getAttribute('aria-label') || source.labels?.[0]?.textContent.trim() || 'Choose an option');
  box.innerHTML=options.map((option,index)=>'<button type="button" role="option" aria-selected="'+
    String(index===source.selectedIndex)+'" data-select-index="'+index+'"'+(option.disabled?' disabled':'')+
    '>'+e(option.textContent || 'None')+'</button>').join('');
  document.body.append(box);
  const anchor=source.getBoundingClientRect();
  const roomBelow=window.innerHeight-anchor.bottom, roomAbove=anchor.top;
  const above=roomBelow<200 && roomAbove>roomBelow;
  const maxHeight=Math.min(288,(above?roomAbove:roomBelow)-14);
  box.style.maxHeight=Math.max(60,maxHeight)+'px';
  box.style.minWidth=Math.min(anchor.width,window.innerWidth-16)+'px';
  box.style.left=Math.min(anchor.left,window.innerWidth-box.offsetWidth-8)+'px';
  box.style.top=(above ? anchor.top-box.offsetHeight-5 : anchor.bottom+5)+'px';
  source.setAttribute('aria-expanded','true');
  selectMenu={box,source};
  box.onclick=event=>{
    const option=event.target.closest('[data-select-index]');
    if (!option || option.disabled) return;
    source.selectedIndex=Number(option.dataset.selectIndex);
    closeSelectMenu(true);
    source.dispatchEvent(new Event('input',{bubbles:true}));
    source.dispatchEvent(new Event('change',{bubbles:true}));
  };
  ($('[aria-selected=true]:not([disabled])',box) || $('button:not([disabled])',box))?.focus();
}
document.addEventListener('mousedown',event=>{
  if(contextMenu && !contextMenu.box.contains(event.target)) closeContextMenu();
  const select=event.target.closest('select');
  if (select && !select.disabled && !select.multiple && select.size<2) {
    event.preventDefault(); openSelectMenu(select);
  } else if (selectMenu && !selectMenu.box.contains(event.target)) closeSelectMenu();
},true);
document.addEventListener('keydown',event=>{
  if (selectMenu) {
    const {box}=selectMenu;
    const items=Array.from(box.querySelectorAll('button:not([disabled])'));
    const position=items.indexOf(document.activeElement);
    if (event.key==='Tab') { closeSelectMenu(true); return; }
    if (event.key==='Escape') { event.preventDefault(); event.stopImmediatePropagation(); closeSelectMenu(true); return; }
    if (['ArrowUp','ArrowDown','Home','End'].includes(event.key)) {
      event.preventDefault();
      const next=event.key==='Home'?0:event.key==='End'?items.length-1:
        Math.max(0,Math.min(items.length-1,position+(event.key==='ArrowUp'?-1:1)));
      items[next]?.focus();
    }
  } else if (event.target.matches('select:not([disabled]):not([multiple])') &&
    [' ','Enter','F4','ArrowDown','ArrowUp'].includes(event.key)) {
    event.preventDefault(); openSelectMenu(event.target);
  }
},true);
window.addEventListener('resize',()=>{closeSelectMenu(true);closeContextMenu(true);});
document.addEventListener('scroll',event=>{
  if (selectMenu && !selectMenu.box.contains(event.target)) closeSelectMenu();
},true);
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
  if (window.dropletShortcut(event.key)) event.preventDefault();
  if (event.key === 'Tab' && !overlay.hidden) {
    const items = Array.from(overlay.querySelectorAll('button:not([disabled]),input:not([disabled]),textarea,select,a[href]'));
    if (items.length && (event.shiftKey && document.activeElement === items[0] ||
      !event.shiftKey && document.activeElement === items[items.length - 1])) {
      event.preventDefault();
      items[event.shiftKey ? items.length - 1 : 0].focus();
    }
  }
});
window.dropletShortcut = key => {
  if(key==='ContextMenu') return window.dropletContextRequest(0,0,true);
  if(key==='Escape') {
    if (contextMenu) closeContextMenu(true);
    else if (selectMenu) closeSelectMenu(true);
    else if (!overlay.hidden) dismiss();
    else if (ui.current.name==='transfers' && ui.selected) actionHandlers.closeInspector();
    else if (ui.history.length) goBack();
    else return false;
    return true;
  }
  if (!['Backspace','Delete'].includes(key)) return false;
  if (document.activeElement?.closest('input,textarea,select,[contenteditable="true"]') ||
      !overlay.hidden || contextMenu || selectMenu) return false;
  if(key==='Backspace' && ui.history.length) { goBack(); return true; }
  if(key==='Delete' && ui.current.name==='transfers' && selectedIds().length) {
    actionHandlers.removeSelected(); return true;
  }
  return false;
};
window.dropletVisibility = visible => {
  const reopening=visible && !ui.visible;
  ui.visible=visible;
  if(visible) layoutLivingSurfaces(); else livingLastFrame=null;
  if(reopening && engineReady && !ui.demo) refreshTransferQueue(true).catch(()=>{});
};
window.dropletWindowFocus = focused => {
  ui.focused=focused;
  document.body.dataset.windowFocused=String(focused);
  if(focused) layoutLivingSurfaces();
  else {
    livingLastFrame=null;
    closeContextMenu();
    closeSelectMenu();
  }
};
const samples = [
  {id:'sample1',name:'Fedora Workstation 43 · x86_64',state:'Downloading',progress:.64,downloadBytesPerSecond:22470000,uploadBytesPerSecond:275000,sizeBytes:3610000000,category:'Linux',peers:18,seeds:32},
  {id:'sample2',name:'Debian 13 · Netinst',state:'Seeding',progress:1,downloadBytesPerSecond:0,uploadBytesPerSecond:1050000,sizeBytes:790000000,category:'Linux',peers:9,seeds:15},
  {id:'sample3',name:'Blender Open Movie · Spring',state:'Paused',progress:.28,downloadBytesPerSecond:0,uploadBytesPerSecond:0,sizeBytes:1800000000,category:'Media',peers:0,seeds:0},
  {id:'sample4',name:'Ubuntu 26.04 LTS · Desktop',state:'Queued',progress:.09,downloadBytesPerSecond:0,uploadBytesPerSecond:0,sizeBytes:4035000000,category:'Linux',peers:0,seeds:0}
];
let starting = false;
let engineReady = false;
let queueRead = null, queueInvalidated = false, queueWrite = 0;

function setTransferQueue(next) {
  if(!Array.isArray(next)) throw new Error('Droplet PC returned an invalid transfer queue.');
  ++queueWrite;
  if(JSON.stringify(next)===JSON.stringify(ui.jobs)) return;
  ui.jobs=next;
  if(ui.current.name==='transfers') updateQueue();
}

// Phone actions invalidate any older read. Polling and manual refresh use the same queue reader.
function refreshTransferQueue(invalidate = false) {
  if(queueRead) {
    queueInvalidated=queueInvalidated || invalidate;
    return queueRead;
  }
  queueRead=(async()=>{
    do {
      queueInvalidated=false;
      const before=queueWrite;
      const next=await api('queue');
      if(before===queueWrite && !queueInvalidated) setTransferQueue(next);
    } while(queueInvalidated);
  })().finally(()=>{queueRead=null;});
  return queueRead;
}
function showFolderSetup() {
  top('Transfers','Set your download location to get started');
  page('<section class="panel folder-setup"><span class="folder-setup-mark">'+icon('storage')+'</span>'+
    '<div><h2>Choose a download folder</h2><p class="muted">New torrents will use this folder. Existing torrents keep their locations.</p></div>'+
    '<div class="empty-actions">'+btn('Use Downloads / Droplet','chooseStartupFolder','primary','queue','default')+
    btn('Choose another folder','chooseStartupFolder','ghost','storage')+'</div></section>','folder-setup-page');
  $('#engine-state').textContent='Ready';
}
window.dropletStart = async (preview, useService = false) => {
  if (starting || engineReady) return;
  starting = true;
  ui.demo = Boolean(preview);
  if (useService) {
    $('#engine-state').textContent = 'Connecting';
    top('Starting Droplet PC','Connecting to Droplet Remote Access');
    page(empty('Waiting for the Windows service','Droplet will open your transfers as soon as the service is ready.','queue'));
  }
  try {
    for (let attempt = 0; ; attempt++) {
      try {
        const prefs = await api('state');
        if (!ui.demo) ui.jobs = await api('queue');
        applyPreferences(prefs);
        break;
      } catch (failure) {
        if (!useService || attempt >= 3) throw failure;
        await new Promise(resolve => setTimeout(resolve,1500));
      }
    }
    if (ui.demo) {
      applyPreferences({...ui.prefs,theme:'Dark',living:true,scene:'Tide',motion:true,direct:true,
        options:{...ui.prefs.options,tmdb:true,categories:['Linux','Media']}});
      ui.jobs = samples.slice(); ui.selected = samples[0].id;
    }
    if (!ui.demo && await api('needsDownloadFolder')) {
      showFolderSetup();
      actionHandlers.chooseStartupFolder = (option, control) => perform(async () => {
        const path = await api('picker',{kind:option==='default'?'defaultDownloads':'folder'});
        if (!path) return;
        await api('confirmDownloadFolder',{path});
        await window.dropletStart(preview,useService);
      },control);
      return;
    }
    navigate(preview==='smoke' ? 'transfers' : preview || 'transfers', preview==='search'?{query:'Fedora'}:{}, true);
    $('#engine-state').textContent = 'Engine ready';
    engineReady = true;
    if (preview==='smoke') runUiSmoke();
    if (!ui.demo) {
      let queuePolling = false;
      setInterval(async () => {
        if (queuePolling || !ui.visible || !['transfers','direct'].includes(ui.current.name)) return;
        queuePolling = true;
        try {
          await refreshTransferQueue();
          if (ui.current.name === 'direct') updateDirect(false);
        } catch (_) { /* periodic refresh will retry */ }
        finally { queuePolling = false; }
      }, 1700);
      setInterval(async () => {
        if (document.hidden || !ui.visible || !document.hasFocus() || !ui.prefs.options.clipboard) return;
        try {
          const copied = await api('clipboard');
          if (typeof copied === 'string' && /^magnet:\?/i.test(copied) && copied.length < 32000 && copied !== ui.clipboard) {
            ui.clipboard = copied; ui.clipboardPrompt = copied;
            if (ui.current.name === 'transfers') updateQueue();
          }
        } catch (_) { /* clipboard can be occupied by another app */ }
      }, 3500);
    }
  } catch (failure) {
    $('#engine-state').textContent = 'Startup error';
    top('Droplet PC could not start',useService ? 'Check the Droplet Remote Access service' : 'Check the startup error below');
    const retry = btn('Retry','retryEngineStartup','ghost','refresh');
    const startService = useService ? btn('Start Windows service','startEngineService','primary','check') : '';
    page(empty(useService ? 'Could not connect to the Windows service' : 'Could not load your transfers',
      failure.message || String(failure),'queue',retry + startService));
    actionHandlers.retryEngineStartup = () => window.dropletStart(preview,useService);
    actionHandlers.startEngineService = async (_value, control) => {
      await perform(async () => {
        await api('startEngineService');
        await window.dropletStart(preview,useService);
      },control);
    };
  } finally {
    starting = false;
  }
};
window.dropletNavigate = route => navigate(route,{});
window.dropletSearchTorrents = query => {
  if (!engineReady || !query.trim()) return false;
  navigate('search',{query:query.trim()},ui.current.name==='search');
  return true;
};
window.dropletRemoteQueueChanged = async (message, id) => {
  if(message) showHandoffNotice(message,id);
  if(engineReady) await refreshTransferQueue(true).catch(()=>{});
};

function showHandoffNotice(message,id) {
  const entry=document.createElement('div');
  entry.className='notice handoff-notice';
  entry.innerHTML='<span class="handoff-mark" aria-hidden="true">'+icon('phone')+'</span>'+
    '<div><strong>Torrent received from phone</strong><p>'+e(message)+'</p></div>'+
    '<button type="button" class="button ghost">Show in Transfers</button>';
  $('#notices').append(entry);
  const timeout=setTimeout(()=>entry.remove(),7500);
  $('button',entry).onclick=()=>{
    clearTimeout(timeout);
    entry.remove();
    perform(async()=>{
      await refreshTransferQueue(true);
      Object.assign(transferState.filters,{query:'',state:'All states',category:'All categories'});
      if(id && ui.jobs.some(item=>item.id===id)) {
        ui.checked.clear();
        ui.selected=id;
        transferState.pieceOffset=0;
      }
      navigate('transfers',{},ui.current.name==='transfers');
      const row=Array.from(document.querySelectorAll('#queue-rows .queue-item')).find(item=>item.dataset.value===id);
      row?.scrollIntoView({block:'nearest'});
    });
  };
}
window.dropletActivate = serialized => {
  try { addDialog(JSON.parse(serialized).join('\n')); }
  catch (error) { failed(error); }
};
window.dropletOpen = () => addDialog('');
window.dropletRefresh = async () => {
  if (ui.current.name === 'discover') showDiscover({refresh:true});
  else if (ui.current.name === 'transfers' && engineReady) {
    try {
      await refreshTransferQueue(true);
    } catch (error) { failed(error); }
  }
  else renderRoute();
};
