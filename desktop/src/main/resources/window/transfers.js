const transferState = {tab:'Activity', files:[], pieceOffset:0, filters:{query:'', state:'All states', category:'All categories'}, detail:null, history:[]};
let inspectedInput = null;
let inspectorGeneration = 0;
const job = () => ui.jobs.find(item => item.id === ui.selected);
const badge = state => '<span class="status ' + (state === 'Downloading' || state === 'Fetching metadata' ? 'live'
  : state === 'Complete' || state === 'Seeding' ? 'done' : state === 'Error' ? 'error' : '') + '">' + e(state) + '</span>';
const bar = (amount, active = false) =>
  '<div class="progress' + (active?' moving':'') + '" role="progressbar" aria-label="Download progress" aria-valuenow="' +
  percent(amount) + '"><i style="width:' + percent(amount) + '%"></i></div>';
const metric = (name,value,arrow = '') => '<div class="metric"><label>' + e(name) +
  '</label><strong>' + (arrow ? '<em>' + e(arrow) + '</em>' : '') + e(value) + '</strong></div>';

function queueCategories() {
  return ['All categories',...new Set([...(ui.prefs.options.categories || []),
    ...ui.jobs.map(item=>item.category).filter(Boolean)])];
}

function showTransfers() {
  top('Transfers','Monitor and manage the local queue',btn('Create torrent','createDialog','ghost','plus') +
    addTorrentButton());
  const filters = transferState.filters;
  page('<div id="transfer-metrics" class="stats"></div><div id="clipboard-banner"></div>' +
    '<div class="toolbar">' + fieldSearch('queue-query','Find a torrent',filters.query) +
    '<select id="queue-state" aria-label="Torrent state">' + options(['All states','Downloading','Seeding','Complete','Paused','Paused by rule','Queued','Checking','Fetching metadata','Error'],filters.state) +
    '</select><select id="queue-category" aria-label="Category">' + options(queueCategories(),filters.category) +
    '</select>' + iconBtn('Pause all','pauseAll','pause') + iconBtn('Resume all','resumeAll','play') +
    '<span id="selection-tools"></span></div><div id="transfer-split" class="split no-inspector"><section class="panel queue-list ' +
    (ui.prefs.compact ? 'compact' : '') + '">' +
    '<div class="queue-head"><span>Torrent</span><span>Status</span><span>Progress</span><span class="queue-rate">Transfer rate</span></div>' +
    '<div id="queue-rows" aria-label="Torrent queue"></div></section><button id="split-handle" class="split-handle" role="separator" aria-orientation="vertical" aria-label="Resize transfer inspector"></button><section id="inspector" class="panel inspector" hidden></section></div>');
  $('#queue-query').oninput = event => { filters.query = event.target.value; updateQueue(false); };
  $('#queue-state').onchange = event => { filters.state = event.target.value; updateQueue(false); };
  $('#queue-category').onchange = event => { filters.category = event.target.value; updateQueue(false); };
  enableSplitResize();
  updateQueue();
  if (job()) renderInspector();
}
function addTorrentButton() {
  return '<div class="add-torrent-control" role="group" aria-label="Add a torrent">'+
    '<button type="button" class="add-torrent-main" data-action="addDialog" title="Add torrent (Ctrl+O)">'+
    '<span class="add-torrent-mark">'+icon('plus')+'</span><span>Add torrent</span></button>'+
    '<button type="button" class="add-torrent-extra" data-action="addSourcesMenu" aria-label="Choose torrent source" aria-haspopup="menu">'+
    icon('chevron')+'</button></div>';
}
function enableSplitResize() {
  const handle=$('#split-handle'), split=$('#transfer-split');
  if (!handle || !split) return;
  const setWidth=value=>{
    const width=split.clientWidth;
    if(width>540) split.style.setProperty('--queue-width',Math.max(255,Math.min(width-283,value))+'px');
  };
  if (transferState.splitWidth) setWidth(transferState.splitWidth);
  handle.onpointerdown=event=>{handle.setPointerCapture(event.pointerId);};
  handle.onpointermove=event=>{
    if (!handle.hasPointerCapture || !handle.hasPointerCapture(event.pointerId)) return;
    transferState.splitWidth=event.clientX-split.getBoundingClientRect().left-4;
    setWidth(transferState.splitWidth);
  };
  handle.onkeydown=event=>{
    if (!['ArrowLeft','ArrowRight'].includes(event.key)) return;
    event.preventDefault();
    transferState.splitWidth=handle.offsetLeft-split.offsetLeft+(event.key==='ArrowLeft'?-24:24);
    setWidth(transferState.splitWidth);
  };
}

function updateQueue(refreshInspector = true) {
  const rows = $('#queue-rows');
  if (!rows) return;
  if (ui.selected && !job()) closeInspector();
  const categoryControl=$('#queue-category'), categories=queueCategories();
  if(categoryControl && categories.join('\0')!==Array.from(categoryControl.options,option=>option.value).join('\0')) {
    if(!categories.includes(transferState.filters.category)) transferState.filters.category='All categories';
    categoryControl.innerHTML=options(categories,transferState.filters.category);
  }
  const active = ui.jobs.filter(item => item.state === 'Downloading' || item.state === 'Seeding').length;
  const totalDown = ui.jobs.reduce((acc,item) => acc + item.downloadBytesPerSecond,0);
  const totalUp = ui.jobs.reduce((acc,item) => acc + item.uploadBytesPerSecond,0);
  queueMarkup($('#transfer-metrics'),metric('Download',size(totalDown) + '/s','↓') +
    metric('Upload',size(totalUp) + '/s','↑') + metric('Active',String(active)) + metric('In queue',String(ui.jobs.length)));
  queueMarkup($('#clipboard-banner'),ui.clipboardPrompt ? '<div class="panel pad row between section">' +
    '<span>Magnet link copied</span><div class="actions">' + btn('Inspect','inspectClipboard','primary','queue') +
    btn('Dismiss','dismissClipboard','ghost') + '</div></div>' : '');
  const {query,state,category} = transferState.filters;
  const find = query.trim().toLowerCase();
  const visible = ui.jobs.filter(item => (!find || (item.name + ' ' + item.id).toLowerCase().includes(find)) &&
    (state === 'All states' || item.state === state) && (category === 'All categories' || item.category === category));
  if(visible.length) renderQueueRows(rows,visible);
  else rows.innerHTML = empty(ui.jobs.length ? 'No matching torrents' : 'Your queue is empty',
      ui.jobs.length ? 'Try clearing a search or filter.' : 'Drop a .torrent file here or paste in a magnet link.',
      'queue', ui.jobs.length ? btn('Clear filters','clearQueueFilters','ghost','refresh') :
        '<div class="empty-actions">'+btn('Add torrent','addDialog','primary','plus')+
        '<button type="button" class="button ghost" data-route="search">'+icon('search')+'Search torrents</button></div>');
  queueMarkup($('#selection-tools'),ui.checked.size ? '<span class="muted small">' + qty(ui.checked.size) + ' selected</span> ' +
    btn('Pause','pauseSelected','ghost') + btn('Resume','resumeSelected','ghost') + btn('Remove','removeSelected','danger') : '');
  if (refreshInspector && job() && $('#inspector-title')) {
    queueText($('#inspector-title'),job().name);
    queueMarkup($('#inspector-summary'),badge(job().state) + ' · ' + percent(job().progress) + '% · ' + qty(job().peers) + ' peers');
    const plotArea=$('#speed-chart'), selectedId=ui.selected;
    if (plotArea && overlay.hidden && !ui.demo) api('detail',{id:selectedId}).then(data=>{
      if(plotArea.isConnected && ui.selected===selectedId) plot(plotArea,data.history || []);
    }).catch(()=>{});
  }
}

function queueText(node,value) { if(node.textContent!==value) node.textContent=value; }
function queueMarkup(node,value) {
  if(node.queueMarkup===value) return;
  node.queueMarkup=value;
  node.innerHTML=value;
}
function renderQueueRows(rows,visible) {
  $('.empty',rows)?.remove();
  const existing=new Map(Array.from(rows.children,row=>[row.dataset.value,row]));
  visible.forEach((item,index)=>{
    let row=existing.get(item.id);
    if(!row) {
      row=document.createElement('button');
      row.type='button'; row.className='queue-item';
      row.dataset.action='selectTransfer'; row.dataset.value=item.id;
      row.innerHTML='<span><span class="queue-name"></span><span class="queue-caption"></span></span>'+
        '<span class="queue-state"></span><span class="queue-progress mono"><span class="queue-percent"></span>'+
        bar(item.progress)+'</span><span class="queue-rate mono queue-progress"></span>';
    }
    existing.delete(item.id);
    row.setAttribute('aria-selected',String(item.id===ui.selected || ui.checked.has(item.id)));
    row.title=item.name;
    queueText($('.queue-name',row),item.name);
    const caption=$('.queue-caption',row);
    caption.hidden=Boolean(ui.prefs.compact);
    queueText(caption,(item.category ? item.category+' · ' : '')+size(item.sizeBytes));
    if(row.dataset.state!==item.state) {
      row.dataset.state=item.state;
      $('.queue-state',row).innerHTML=badge(item.state);
    }
    const value=percent(item.progress), meter=$('.progress',row);
    queueText($('.queue-percent',row),value+'%');
    if(meter.getAttribute('aria-valuenow')!==String(value)) meter.setAttribute('aria-valuenow',value);
    meter.classList.toggle('moving',item.state==='Downloading');
    $('i',meter).style.width=value+'%';
    queueMarkup($('.queue-rate',row),'↓ '+size(item.downloadBytesPerSecond)+'/s<br>↑ '+size(item.uploadBytesPerSecond)+'/s');
    if(rows.children[index]!==row) rows.insertBefore(row,rows.children[index] || null);
  });
  existing.forEach(row=>row.remove());
}

function renderInspector() {
  const selected = job(), inspector = $('#inspector');
  if (!selected || !inspector) return;
  inspector.hidden = false;
  $('#transfer-split').classList.remove('no-inspector');
  const tabs = ['Activity','Files'];
  if (ui.prefs.mediaView) tabs.push('Episodes','Media');
  tabs.push('Trackers','Peers','Pieces');
  if (!tabs.includes(transferState.tab)) transferState.tab = 'Activity';
  inspector.innerHTML = '<div class="top"><div class="inspector-head"><span class="dialog-mark">' + icon('queue') +
    '</span><div class="inspector-title-wrap"><h2 id="inspector-title" title="' + e(selected.name) + '">' + e(selected.name) + '</h2><div class="muted small" id="inspector-summary">' +
    badge(selected.state) + ' · ' + percent(selected.progress) + '% · ' + qty(selected.peers) + ' peers</div></div>' +
    iconBtn('Close details','closeInspector','close') + '</div></div>' +
    '<div class="tabs" role="tablist">' + tabs.map(tab => '<button class="tab" role="tab" aria-selected="' +
      String(tab === transferState.tab) + '" data-action="inspectorTab" data-value="' + e(tab) + '">' + e(tab) + '</button>').join('') +
    '</div><div id="inspector-body" class="inspector-body">' + wait('Loading details…') + '</div>';
  readInspector();
}

function closeInspector() {
  const inspector = $('#inspector');
  if (!inspector) return;
  ++inspectorGeneration;
  ui.selected = '';
  inspector.hidden = true;
  inspector.textContent = '';
  $('#transfer-split').classList.add('no-inspector');
  layoutLivingSurfaces();
}

async function readInspector() {
  const id = ui.selected, tab = transferState.tab, generation = ++inspectorGeneration;
  const body = $('#inspector-body');
  if (!body || !id) return;
  const still = () => generation === inspectorGeneration && body.isConnected;
  try {
    if (tab === 'Activity') {
      const detail = ui.demo ? {folder:'Downloads / Droplet',history:Array.from({length:55},(_, i) =>
        Math.max(0, i*315000 + Math.sin(i*.34)*1500000)),category:'Linux'} : await api('detail',{id});
      if (!still()) return;
      transferState.detail = detail;
      body.innerHTML = '<div class="row between"><span class="muted small">Download history</span><span class="accent mono small">' +
        size(job().downloadBytesPerSecond) + '/s</span></div><div class="graph inspector-graph"><canvas id="speed-chart" width="480" height="125"></canvas></div>' +
        '<div class="inspector-actions">' + btn('Pause','pauseOne','ghost','pause') + btn('Resume','resumeOne','ghost','play') +
        btn('Health','health','ghost','radio') + btn('Actions','transferMenu','ghost','list') +
        '</div><div class="small muted inspector-folder" title="' + e(detail.folder) + '">' + e(detail.folder) + '</div>';
      plot($('#speed-chart'),detail.history || []);
    } else if (tab === 'Files') {
      const files = await api('files',{id});
      if (!still()) return;
      transferState.files = files;
      const draw = (query = '', folders = false) => {
        const filtered = transferState.files.filter(f => f.path.toLowerCase().includes(query.toLowerCase()));
        $('#file-rows',body).innerHTML = folders ? fileTree(filtered) :
          (filtered.map(file => detailsRow(file.path,size(file.downloaded) + ' / ' + size(file.bytes) + ' · Priority ' + file.priority,
            btn('Options','fileMenu','ghost','',String(file.index)))).join('') || '<p class="muted">No files match.</p>');
      };
      body.innerHTML = '<div class="toolbar">' + fieldSearch('file-query','Find files') + btn('Open folder','openFolder','ghost','storage') +
        btn('Playlist in VLC','playAll','ghost','play') + '</div><label class="row small muted"><input type="checkbox" id="file-tree">Folder view</label><div id="file-rows"></div>';
      const changed = () => draw($('#file-query',body).value,$('#file-tree',body).checked);
      $('#file-query',body).oninput = changed;
      $('#file-tree',body).onchange = changed;
      draw();
    } else if (tab === 'Trackers' || tab === 'Peers') {
      const trackers = tab === 'Trackers', rows = await api(trackers ? 'trackers' : 'peers',{id});
      if (!still()) return;
      body.innerHTML = '<div class="actions section">' + (trackers ? btn('Add tracker','addTracker','primary','plus') +
        btn('Reannounce','reannounce','ghost','refresh') : btn('Connect to peer','addPeer','primary','plus') +
        btn('Ban IP','banPeer','ghost')) + btn('Refresh','reloadInspector','ghost','refresh') + '</div>' +
        (rows.map(value => detailsRow(value,'',trackers ? btn('Remove','removeTracker','danger','',value) : '')).join('')
          || '<p class="muted">No entries yet.</p>');
    } else if (tab === 'Pieces') {
      const pieces = await api('pieces',{id,offset:transferState.pieceOffset});
      if (!still()) return;
      body.innerHTML = '<div class="toolbar">' + iconBtn('Previous range','prevPieces','back') +
        '<span class="muted small">' + qty(pieces.from) + '–' + qty(pieces.from + pieces.verified.length) + ' of ' +
        qty(pieces.total) + '</span>' + iconBtn('Next range','nextPieces','next',pieces.total) + '</div>' +
        '<div class="piece-grid">' + pieces.verified.map((value,i) => '<i class="' + (value ? 'verified' : pieces.availability[i] > 0 ?
          'available' : '') + '" title="Piece ' + qty(pieces.from+i) + ' · ' + qty(pieces.availability[i]) + ' peers"></i>').join('') + '</div>';
    } else {
      body.innerHTML = '<p class="muted">Open the matched TMDB title to see artwork, cast, and episodes.</p>' +
        btn(tab === 'Episodes' ? 'Browse episodes' : 'Open media details','mediaMatch','primary','movie') +
        ' ' + btn('Choose a title','manualMatch','ghost','search');
    }
  } catch (error) { if (still()) body.innerHTML = empty('Details are unavailable',error.message,'queue',btn('Retry','reloadInspector','ghost','refresh')); }
}

function plot(canvas, points) {
  if (!canvas) return;
  const ctx = canvas.getContext('2d'), w = canvas.width,h = canvas.height;
  ctx.clearRect(0,0,w,h);
  ctx.strokeStyle = getComputedStyle(document.body).getPropertyValue('--line');
  for (let y = 19; y < h; y += 25) { ctx.beginPath(); ctx.moveTo(0,y); ctx.lineTo(w,y); ctx.stroke(); }
  if (!points.length) return;
  const max = Math.max(1,...points);
  ctx.beginPath();
  points.forEach((v,i) => {
    const x = 5 + (w-10)*i/Math.max(points.length-1,1), y = h-7 - (h-16)*v/max;
    if (i) ctx.lineTo(x,y); else ctx.moveTo(x,y);
  });
  ctx.strokeStyle = getComputedStyle(document.body).getPropertyValue('--accent-strong');
  ctx.lineWidth = 2.5;
  ctx.lineJoin = 'round';
  ctx.stroke();
}

function fileTree(items) {
  const tree = {folders:new Map(),files:[]};
  for (const row of items) {
    let folder = tree;
    const parts = row.path.split(/[\\/]/), leaf = parts.pop();
    for (const part of parts) {
      if (!folder.folders.has(part)) folder.folders.set(part,{folders:new Map(),files:[]});
      folder = folder.folders.get(part);
    }
    folder.files.push({row,leaf});
  }
  const draw = node => Array.from(node.folders.entries()).map(([name,contents]) =>
    '<details open><summary>' + icon('storage') + ' ' + e(name) + '</summary><div style="padding-left:13px">' + draw(contents) +
    '</div></details>').join('') + node.files.map(({row,leaf}) => detailsRow(leaf,size(row.bytes),
    btn('Options','fileMenu','ghost','',String(row.index)))).join('');
  return draw(tree) || '<p class="muted">No files match.</p>';
}
const selectedIds = () => ui.checked.size ? Array.from(ui.checked) : ui.selected ? [ui.selected] : [];
async function queueAction(operation, all = false, ids = selectedIds(), removeFiles = false) {
  if (!all && !ids.length) return;
  setTransferQueue(await api('transfer',{operation,all,ids,delete:removeFiles}));
}
function transferMenu() {
  const op=(label,value,symbol)=>btn(label,'transferAction','ghost',symbol,value);
  const groups=[
    ['Transfer',()=>op('Retry','retry','refresh')+op('Recheck','recheck','check')+op('Force start','force','play')+
      btn('Limits and category','torrentOptions','ghost','settings')],
    ['Queue',()=>op('Move earlier','up','next')+op('Move later','down','next')+op('Move to first','top','queue')+op('Move to last','bottom','queue')],
    ['Files & sharing',()=>btn('Move storage','moveTorrent','ghost','storage')+btn('Relink files','relinkTorrent','ghost','storage')+
      btn('Copy magnet','copyMagnet','ghost','copy')+btn('Share QR','magnetQr','ghost','qr')+btn('Save .torrent','exportTorrent','ghost','queue')],
    ['Swarm',()=>op('Sequential download','sequential','list')+op('First and last pieces','firstLast','list')+
      op('Super-seeding','superSeed','radio')+op('Boost peers','boost','radio')+btn('Related search','relatedSearch','ghost','search')+
      btn('Merge swarm','mergeSwarm','ghost','radio')]];
  const body=dialog('Torrent actions','<p class="muted torrent-action-name">'+e(job()?.name || '')+
    '</p><div class="action-switch" aria-label="Action groups">'+groups.map(([title],index)=>
      '<button type="button" class="chip" data-group="'+index+'">'+e(title)+'</button>').join('')+
    '</div><div class="action-items"></div><footer>'+btn('Remove torrent','removeSelected','danger','close')+
    '</footer>',{icon:'settings',style:'quiet-dialog actions-dialog'});
  const buttons=Array.from(body.querySelectorAll('[data-group]'));
  const select=index=>{
    buttons.forEach((button,i)=>button.setAttribute('aria-pressed',String(i===index)));
    $('.action-items',body).innerHTML=groups[index][1]();
  };
  buttons.forEach((button,index)=>{button.onclick=()=>select(index);});
  select(0);
}

function confirmTorrentRemoval(ids) {
    if (!ids.length) return;
    const label=ids.length===1 ? ui.jobs.find(item=>item.id===ids[0])?.name : ids.length+' selected torrents';
    const body=dialog('Remove '+(ids.length===1?'torrent':'torrents'),
      '<form><p class="remove-target" title="'+e(label || '')+'">'+e(label || 'Selected torrent')+'</p>'+
      checkbox('delete','Also delete downloaded files')+
      '<footer>'+btn('Cancel','closeDialog','ghost')+'<button class="button danger" type="submit">Remove</button></footer></form>',
      {icon:'queue',style:'compact-remove-dialog'});
    $('footer button',body).focus();
    const form=$('form',body);
    form.onsubmit=event=>{
      event.preventDefault();
      perform(async()=>{
        await queueAction('remove',false,ids,$('input',form).checked);
        ui.checked.clear(); updateQueue(false);
        if (body.isConnected) dismiss();
      },$('button[type=submit]',form));
    };
}

function showTransferHealth() {
  const id=ui.current.name==='transfers' ? ui.selected : '';
  const body=dialog(id?'Transfer health':'Network health',
    '<div id="health-content" aria-live="polite">'+wait('Reading transfer health…')+'</div>'+
    '<footer><button class="button ghost" type="button" id="health-refresh">'+icon('refresh')+' Refresh</button></footer>',
    {icon:'radio',style:'health-dialog'});
  const content=$('#health-content',body), refresh=$('#health-refresh',body);
  async function fetchHealth() {
    refresh.disabled=true;
    try {
      const data=await api('health',{id});
      if(!body.isConnected) return;
      const item=data.job;
      const listening=data.port>0 && data.endpoints!=='[]' && data.endpoints!=='null';
      const diagram='<div class="health-route '+(listening&&!data.rule?'online':'')+'" aria-hidden="true">'+
        '<span>'+icon('queue')+'</span><i></i><span>'+icon('globe')+'</span><i></i><span>'+icon('radio')+'</span></div>';
      content.innerHTML='<div class="health-hero">'+diagram+'<div><strong>'+
        e(data.rule?'Transfers restricted':listening?'Torrent listener active':'No active torrent listener')+
        '</strong><p class="muted">'+e(data.rule || (listening?'Droplet is listening locally. Public reachability depends on your network.':
          'Check the network interface and connection settings.'))+'</p></div></div>'+
        (item?'<section class="health-transfer"><div class="row between"><strong>'+e(item.name)+'</strong>'+badge(item.state)+
          '</div>'+bar(item.progress,item.state==='Downloading')+(item.message?'<p class="muted">'+e(item.message)+'</p>':'')+
          '<div class="health-metrics">'+metric('Download',size(item.downloadBytesPerSecond)+'/s')+
          metric('Upload',size(item.uploadBytesPerSecond)+'/s')+metric('Peers',qty(item.peers))+metric('Seeds',qty(item.seeds))+'</div></section>':'')+
        '<dl class="health-facts"><div><dt>Listening port</dt><dd>'+e(listening?data.port:'Unavailable')+
        '</dd></div><div><dt>DHT nodes</dt><dd>'+qty(data.dhtNodes)+'</dd></div><div><dt>External IP</dt><dd>'+
        e(data.externalAddress || 'Unknown')+'</dd></div><div><dt>Local endpoints</dt><dd>'+
        e(listening?data.endpoints:'None reported')+'</dd></div></dl>';
    }catch(error){
      if(body.isConnected) content.textContent=error.message;
    }finally { refresh.disabled=false; }
  }
  refresh.onclick=fetchHealth;
  fetchHealth();
}

function addDialog(initial = '') {
  const body = promptForm('Add torrent',
    '<label>Magnet links, hashes, URLs, or paths<textarea name="sources" placeholder="One torrent per line" required>' + e(initial) +
    '</textarea></label><div class="actions">' + btn('Browse .torrent','chooseTorrentInput','ghost','storage') +
    btn('Read QR image','chooseQrInput','ghost','qr') + btn('Paste','pasteSources','ghost','copy') + '</div>',
    'Continue',async values => {
      const sources = Array.from(new Set(values.sources.split(/\r?\n/).map(item => item.trim()).filter(Boolean)));
      if (sources.length === 1) { await inspectInput(sources[0],'',false); return false; }
      promptForm('Add ' + sources.length + ' torrents', checkbox('paused','Add paused'),'Add torrents',async selection => {
        setTransferQueue(await api('batchAdd',{sources,paused:selection.paused})); navigate('transfers',{},true); notice('Torrents added');
      });
      return false;
    });
  const field = $('textarea',body);
  field.dataset.sourceInput = 'true';
}

async function inspectInput(source, name, resolve, suggestedCategory = '') {
  const pending = resolve ? dialog('Inspecting torrent files',
    '<p class="muted">' + e(name || 'Connecting to the swarm') + '</p><div class="progress indeterminate" role="progressbar" aria-label="Fetching torrent metadata"><i></i></div>' +
    '<p class="small muted">Waiting for a peer to send the torrent’s file list.</p>', {icon:'list',large:true}) : null;
  let result;
  try { result = await api('inspect',{source,name,resolve}); }
  catch (error) {
    if (!pending) throw error;
    if (pending.isConnected) pending.innerHTML='<div class="stack"><p class="semantic-error">'+e(error.message)+
      '</p><div class="actions">'+btn('Close','closeDialog','ghost','close')+'</div></div>';
    return;
  }
  if (pending && !pending.isConnected) return;
  inspectedInput = {source,name,result,suggestedCategory};
  const categories = [...new Set(['',...(ui.prefs.options.categories || []),suggestedCategory])];
  const fileRows = result.files || [];
  const priorities = new Array(fileRows.reduce((count,row)=>Math.max(count,row.index+1),0)).fill(0);
  const normalPriority = 4;
  const choices = new Map(fileRows.map(row=>[row.index,{selected:true,priority:normalPriority}]));
  const body=promptForm(result.name || 'Torrent preview',
    '<div class="inspect-grid"><section class="inspect-pane"><h3>Files</h3>'+
    (fileRows.length ? '<div id="inspect-files"></div><div id="inspect-pages" class="inspect-pages"></div>' :
      '<p class="muted">Contact peers to see the file list before adding this torrent.</p>'+
      btn('Inspect files','resolveMetadata','ghost','search')) +
    '</section><section class="inspect-pane"><h3>Download settings</h3>'+
    savedDestinationField() + '<div class="inspect-folder">'+input('destination','Download folder (optional)') +
    btn('Browse','pickDestination','ghost','storage')+'</div>'+
    '<label>Category<select name="category">' + categories.map(category=>'<option value="'+e(category)+'"'+
      (category===suggestedCategory?' selected':'')+'>'+e(category || 'No category')+'</option>').join('')+'</select></label>' +
    '<div class="inspect-flags">'+checkbox('paused','Add paused') + checkbox('sequential','Sequential download') +
    checkbox('seedMode','Seed existing files')+'</div></section></div>',
    'Add torrent',async (form, body) => {
      for (const [index,choice] of choices) priorities[index]=choice.selected ? choice.priority : 0;
      const destination=destinationFrom(form);
      setTransferQueue(await api('add',{...form,destination,source,name,priorities}));
      navigate('transfers',{},true); notice('Torrent added');
    },'',{large:true,icon:'list',style:'inspect-dialog'});
  if (!fileRows.length) return;
  const files=$('#inspect-files',body), pager=$('#inspect-pages',body);
  let offset=0, pageSize=0;
  const render=()=>{
    if(!body.isConnected) return;
    pageSize=Math.max(1,Math.min(9,Math.floor(((overlay.clientHeight-36)*.92-225)/35)));
    offset=Math.min(offset,Math.max(0,Math.floor((fileRows.length-1)/pageSize)*pageSize));
    const end=Math.min(offset+pageSize,fileRows.length);
    files.innerHTML=fileRows.slice(offset,end).map(row=>{
      const choice=choices.get(row.index);
      return '<div class="inspect-file"><label class="inline" title="'+e(row.path)+'"><input type="checkbox" data-index="'+row.index+
        '"'+(choice.selected?' checked':'')+'><span>'+e(row.path)+'</span></label><small class="muted">'+size(row.bytes)+
        '</small><select data-priority="'+row.index+'" aria-label="Priority for '+e(row.path)+'">'+
        options(['1','2','3','4','5','6','7'],String(choice.priority))+'</select></div>';
    }).join('');
    pager.innerHTML='<button type="button" class="button ghost" data-file-page="-1"'+(!offset?' disabled':'')+
      '>Previous</button><span class="small muted" role="status">'+qty(offset+1)+'–'+qty(end)+' of '+qty(fileRows.length)+
      '</span><button type="button" class="button ghost" data-file-page="1"'+(end===fileRows.length?' disabled':'')+'>Next</button>';
  };
  files.onchange=event=>{
    const field=event.target;
    if (field.dataset.index!=null) choices.get(Number(field.dataset.index)).selected=field.checked;
    if (field.dataset.priority!=null) choices.get(Number(field.dataset.priority)).priority=Number(field.value);
  };
  pager.onclick=event=>{
    const button=event.target.closest('[data-file-page]');
    if (!button) return;
    const step=Number(button.dataset.filePage);
    offset=Math.max(0,offset+step*pageSize);
    render();
    const next=$('[data-file-page="'+step+'"]',pager);
    (next.disabled ? $('[data-file-page="'+(-step)+'"]',pager) : next).focus({preventScroll:true});
  };
  body.inspectResize=render;
  render();
}

function createDialog() {
  promptForm('Create torrent',input('source','File or folder') +
    '<div class="actions">' + btn('Choose file','chooseCreateFile','ghost','storage') + btn('Choose folder','chooseCreateFolder','ghost','storage') + '</div>' +
    '<label>Torrent version<select name="type">' + options(['Hybrid','v1','v2'],'Hybrid') + '</select></label>' +
    '<label>Piece size (KiB)<select name="piece">' + options(['0','256','512','1024','2048','4096','8192'],'0') + '</select></label>' +
    '<label>Trackers<textarea name="trackers"></textarea></label><label>Web seeds<textarea name="seeds"></textarea></label>' +
    input('comment','Comment (optional)') + checkbox('private','Private torrent') + checkbox('seed','Seed after creation') +
    input('path','Output path') + btn('Save as…','chooseCreateSave','ghost','storage'),'Create',async values => {
      await api('create',values); notice('Torrent file created');
    });
}
async function chooseInto(kind,selector,name = '') {
  const value = await api('picker',{kind,name}), field = $(selector,overlay);
  if (value && field) field.value = value;
}
function inspectSearch(data, resolve = false) {
  return inspectInput(data.magnet,data.title,resolve,searchState.resultCategory);
}
const searchState = {results:[],query:'',source:'All sources',videoId:'',prefilledQuery:'',mediaKind:'',resultCategory:'',min:0,sort:'Seeders'};
function showSearch(args = {}) {
  top('Torrent search','Search public and configured torrent sources',ui.history.length ? backButton() : '');
  searchState.mediaKind=args.mediaKind || '';
  searchState.resultCategory='';
  if (args.query != null) {
    searchState.query=args.query; searchState.prefilledQuery=args.query; searchState.videoId=args.videoId || '';
  }
  const providers=['All sources',...(ui.prefs.options.searchProviders || ['Knaben','Bitsearch'])];
  if(!providers.includes(searchState.source)) searchState.source='All sources';
  page('<form id="search-form" class="panel search-shell">' + fieldSearch('public-query','Search by title',searchState.query) +
    '<button class="button primary" type="submit">' + icon('search') + 'Search</button></form>' +
    '<div class="toolbar"><select id="public-source" aria-label="Provider">' + options(providers,searchState.source) +
    '</select><label class="row small muted">Minimum MiB <input id="public-size" type="number" min="0" value="' + searchState.min +
    '" style="width:76px"></label><select id="public-sort" aria-label="Sort results">' + options(['Seeders','Size','Title'],searchState.sort) +
    '</select><span id="result-count" class="muted small"></span><div class="view-switch" aria-label="Result layout">'+
    '<button class="chip" data-action="searchView" data-value="list" aria-pressed="'+String(!ui.prefs.options.searchGrid)+'">List</button>'+
    '<button class="chip" data-action="searchView" data-value="grid" aria-pressed="'+String(Boolean(ui.prefs.options.searchGrid))+'">Grid</button>'+
    '</div></div><div id="search-results" class="stack"></div>');
  $('#search-form').onsubmit = event => { event.preventDefault(); perform(runSearch); };
  $('#public-sort').onchange = event => { searchState.sort = event.target.value; drawSearchResults(); };
  $('#public-size').oninput = event => { searchState.min = Math.max(0,Number(event.target.value)||0); drawSearchResults(); };
  $('#public-source').onchange = event => { searchState.source = event.target.value; if (searchState.query) perform(runSearch); };
  drawSearchResults();
  if (args.query) perform(runSearch);
}
let searchSequence = 0;
async function runSearch() {
  searchState.query = $('#public-query').value.trim();
  if (!searchState.query) { searchState.results = []; searchState.resultCategory=''; drawSearchResults(); return; }
  const seq = ++searchSequence, target = $('#search-results');
  const fromTitle=searchState.query===searchState.prefilledQuery ? searchState.mediaKind : '';
  const aliases=fromTitle==='movie' ? /^(movies?|films?)$/i : /^(tv( shows?| series)?|series)$/i;
  const category=fromTitle==='movie' || fromTitle==='tv'
    ? (ui.prefs.options.categories || []).find(name=>aliases.test(name)) || (fromTitle==='movie'?'Movies':'TV Shows') : '';
  target.innerHTML = wait('Searching available sources…');
  try {
    const result = await api('search',{query:searchState.query,source:searchState.source,
      videoId:searchState.query===searchState.prefilledQuery ? searchState.videoId : ''});
    if (seq !== searchSequence || !target.isConnected) return;
    searchState.results = result; searchState.resultCategory=category; drawSearchResults();
  } catch (failure) { if (target.isConnected && seq === searchSequence) target.innerHTML = empty('Search unavailable',failure.message,'search'); }
}
function drawSearchResults() {
  const node = $('#search-results');
  if (!node) return;
  const sorters = {Size:(a,b) => b.size-a.size,Title:(a,b) => a.title.localeCompare(b.title),Seeders:(a,b) => b.seeds-a.seeds};
  const result = searchState.results.map((row,index) => ({...row,index})).filter(row => row.size >= searchState.min*1048576).sort(sorters[searchState.sort]);
  $('#result-count').textContent = result.length ? qty(result.length) + ' results' : '';
  node.classList.toggle('results-grid',Boolean(result.length && ui.prefs.options.searchGrid));
  node.innerHTML = result.length ? result.map(row => '<article tabindex="0" class="panel result-card" data-result-index="'+row.index+'"><div class="result-info">' + badge(row.source) +
    '<h2 title="'+e(row.title)+'">' + e(row.title) + '</h2><div class="meta">' + size(row.size) + ' · ' + qty(row.seeds) + ' seeders · ' + qty(row.peers) +
    ' peers</div></div><div class="actions">' + btn('Inspect files','searchInspect','ghost','list',row.index) +
    btn('Download','searchDownload','primary','queue',row.index) + '</div></article>').join('')
    : empty(searchState.query ? 'No matching torrents' : 'Search the public indexes',
      searchState.query ? 'Try another title or lower the minimum file size.' : 'Search by release title, then choose which files to download.', 'search');
}

Object.assign(actionHandlers,{
  addDialog:() => addDialog(),createDialog,
  addSourcesMenu:(_key,control)=>{
    const bounds=control.getBoundingClientRect();
    showContextOptions(control,bounds.right-200,bounds.bottom+5,[
      ['Open .torrent file','storage',async()=>{
        const file=await api('picker',{kind:'torrent'});
        if(file) await inspectInput(file,'',false);
      }],
      ['Paste a magnet or link','copy',async()=>addDialog(await api('clipboard') || '')],
      ['Read a QR image','qr',async()=>{
        const path=await api('picker',{kind:'qr'});
        if(path) addDialog(await api('decodeQrFile',{path}));
      }]
    ]);
  },
  searchView:async view=>{
    const grid=view==='grid';
    if(!ui.demo) await api('searchView',{grid});
    ui.prefs.options.searchGrid=grid;
    document.querySelectorAll('[data-action=searchView]').forEach(button=>
      button.setAttribute('aria-pressed',String(button.dataset.value===view)));
    drawSearchResults();
  },
  inspectClipboard:() => { const magnet = ui.clipboardPrompt; ui.clipboardPrompt=''; updateQueue(false); addDialog(magnet); },
  dismissClipboard:() => { ui.clipboardPrompt=''; updateQueue(false); },
  chooseTorrentInput:() => chooseInto('torrent','[data-source-input]'),
  chooseQrInput:async () => {
    const path = await api('picker',{kind:'qr'});
    if (path) $('[data-source-input]',overlay).value = await api('decodeQrFile',{path});
  },
  pasteSources:async () => { const text = await api('clipboard'); if (text) $('[data-source-input]',overlay).value = text; },
  pickDestination:() => chooseInto('folder','[name=destination]'),
  chooseCreateFile:() => chooseInto('file','[name=source]'),
  chooseCreateFolder:() => chooseInto('folder','[name=source]'),
  chooseCreateSave:() => chooseInto('saveTorrent','[name=path]','Droplet.torrent'),
  resolveMetadata:(_value,control) => perform(() => inspectInput(inspectedInput.source,inspectedInput.name,true,inspectedInput.suggestedCategory),control),
  selectTransfer:(id,_control,event) => {
    if (event.ctrlKey || event.metaKey || event.shiftKey) {
      if (ui.checked.has(id)) ui.checked.delete(id); else ui.checked.add(id);
    } else { ui.checked.clear(); ui.selected=id; transferState.pieceOffset=0; renderInspector(); }
    updateQueue();
  },
  closeInspector:() => { closeInspector(); updateQueue(false); },
  clearQueueFilters:() => {
    Object.assign(transferState.filters,{query:'',state:'All states',category:'All categories'});
    showTransfers();
  },
  inspectorTab:tab => { transferState.tab=tab; renderInspector(); },
  reloadInspector:readInspector,
  pauseAll:() => queueAction('pause',true),resumeAll:() => queueAction('resume',true),
  pauseSelected:() => queueAction('pause'),resumeSelected:() => queueAction('resume'),pauseOne:() => queueAction('pause',false,[ui.selected]),
  resumeOne:() => queueAction('resume',false,[ui.selected]),
  transferMenu, transferAction:async op => { await queueAction(op,false,[ui.selected]); dismiss(); readInspector(); },
  reannounce:async () => { await queueAction('reannounce',false,[ui.selected]); notice('Tracker announce requested'); },
  removeSelected:() => confirmTorrentRemoval(selectedIds()),
  health:showTransferHealth,
  torrentOptions:async () => {
    const id = ui.selected, data = await api('detail',{id});
    promptForm('Limits and category',input('down','Download cap (KiB/s)',data.down,'number','min="0"') +
      input('up','Upload cap (KiB/s)',data.up,'number','min="0"') +
      input('ratio','Seeding ratio (−1 uses global)',data.seeding[0],'number','step="0.1"') +
      input('minutes','Seeding minutes (−1 uses global)',data.seeding[1],'number') +
      '<label>Category<select name="category">' + options(['',...(ui.prefs.options.categories||[])],data.category) + '</select></label>',
      'Save',async values => { setTransferQueue(await api('torrentOptions',{...values,id})); });
  },
  moveTorrent:() => transferFolder(false),relinkTorrent:() => transferFolder(true),
  relatedSearch:() => { dismiss(); if (job()) navigate('search',{query:job().name}); },
  copyMagnet:async () => { await api('copy',{text:await api('magnet',{id:ui.selected})}); dismiss(); notice('Magnet copied'); },
  magnetQr:async () => dialog('Share magnet','<img class="pair-code" alt="Magnet QR code" src="' + e(await api('magnetQr',{id:ui.selected})) + '">'),
  exportTorrent:async () => {
    const path = await api('picker',{kind:'saveTorrent',name:'Droplet.torrent'});
    if (path) { await api('exportTorrent',{id:ui.selected,path}); dismiss(); notice('Torrent file saved'); }
  },
  mergeSwarm:() => {
    const id = ui.selected, sources = ui.jobs.filter(row => row.id!==id);
    if (!sources.length) { notice('Add another compatible public torrent first.',true); return; }
    promptForm('Merge verified pieces','<label>Source torrent<select name="donor">' + sources.map(row =>
      '<option value="' + e(row.id) + '">' + e(row.name) + '</option>').join('') + '</select></label>','Merge',async values =>
      notice(qty(await api('swarm',{id,donor:values.donor})) + ' verified pieces copied'));
  },
  addTracker:() => promptForm('Add tracker',input('url','Tracker URL','','text','required'),'Add',async values => {
    await api('tracker',{...values,id:ui.selected,add:true}); readInspector();
  }),
  removeTracker:async url => { await api('tracker',{url,id:ui.selected,add:false}); readInspector(); },
  addPeer:() => promptForm('Connect to a peer',input('ip','IP address','','text','required') + input('port','Port',6881,'number','min="1" max="65535"'),'Connect',
    async values => { await api('peer',{...values,id:ui.selected}); readInspector(); }),
  banPeer:() => promptForm('Ban peer IP',input('ip','IP address','','text','required'),'Ban',
    async values => { await api('ban',values); readInspector(); }),
  prevPieces:() => { transferState.pieceOffset = Math.max(0,transferState.pieceOffset-256); readInspector(); },
  nextPieces:max => { if (transferState.pieceOffset + 256 < Number(max)) { transferState.pieceOffset +=256; readInspector(); } },
  openFolder:() => api('openFolder',{id:ui.selected}),
  fileMenu:index => {
    const file = transferState.files.find(row => row.index === Number(index));
    if (!file) return;
    dialog(file.path,'<div class="actions">' + btn('Priority','setFilePriority','ghost','',index) +
    btn('Open in VLC','playFile','primary','play',index) + btn('Rename','renameFile','ghost','',index) +
      (ui.prefs.options.subtitles ? btn('Find subtitles','subtitleDialog','ghost','search',index) : '') + '</div>');
  },
  setFilePriority:index => promptForm('File priority','<label>Priority<select name="priority">' +
    options(['0','1','2','3','4','5','6','7'],String(transferState.files.find(f => f.index === Number(index))?.priority || 0)) +
    '</select></label>','Save',async values => { await api('priority',{id:ui.selected,index:Number(index),priority:Number(values.priority)}); readInspector(); }),
  renameFile:index => promptForm('Rename file',input('path','Relative path',transferState.files.find(f => f.index===Number(index))?.path || ''),
    'Rename',async values => { await api('rename',{...values,id:ui.selected,index:Number(index)}); readInspector(); }),
  playAll:() => beginPlayback(ui.selected,[]),playFile:index => beginPlayback(ui.selected,[Number(index)]),
  mediaMatch:() => openMatch(''),
  manualMatch:() => promptForm('Find the TMDB title', input('query','Title',job()?.name || ''),'Find',async values => { await openMatch(values.query); }),
  searchDownload:index => inspectSearch(searchState.results[Number(index)]),
  searchInspect:(_index,control) => perform(() => {
    const row = searchState.results[Number(control.dataset.value)];
    return inspectSearch(row,true);
  },control)
});

function savedDestinationField(categoryPath = '') {
  const names=Object.keys(ui.prefs.options.downloadLocations || {});
  if (!names.length && !categoryPath) return '';
  return '<label>Saved download location<select name="savedDestination"><option value="">Use the folder below</option>' +
    (categoryPath ? '<option value="category">Current category folder</option>' : '') +
    names.map(name=>'<option value="' + e('saved:'+name) + '">' + e(name) + '</option>').join('') +
    '</select></label>';
}
function destinationFrom(values, categoryPath = '') {
  const saved=values.savedDestination || '';
  if(saved==='category') return categoryPath;
  if(saved.startsWith('saved:')) return pick(ui.prefs.options.downloadLocations || {},saved.slice(6));
  return values.destination || '';
}
async function transferFolder(relink) {
  const id=ui.selected, details=await api('detail',{id});
  const categoryPath=details.category ? details.categoryFolder : '';
  promptForm(relink?'Relink existing files':'Move download',
    savedDestinationField(categoryPath)+input('destination','Folder')+
    btn('Browse','pickDestination','ghost','storage'),relink?'Relink':'Move',async fields=>{
      const destination=destinationFrom(fields,categoryPath);
      if(!destination) throw new Error('Choose a download location.');
      await api('storageMove',{id,destination,relink});
      notice('Storage operation started');
    },'Current folder: '+details.folder);
}
async function openMatch(query) {
  const id = ui.selected;
  const title = await api('match',{id,query});
  dismiss(); navigate('title',{title,id});
}
