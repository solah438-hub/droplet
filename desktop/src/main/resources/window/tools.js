const pair = {status:null, ip:'', qr:'', manual:null, expires:0, timer:0};
function showPairing() {
  top('Mobile pairing','Connect Droplet on Android',btn('Refresh devices','refreshPairing','ghost','refresh'));
  page('<div id="pair-status" class="panel pad section">' + wait('Finding local network adapters…') + '</div>' +
    '<div class="duo section"><section class="panel pad"><div class="panel-heading"><h2>Scan a QR code</h2>' + icon('qr') +
    '</div><p class="pair-note">On Android, open Settings → Desktop handoff → Scan desktop QR.</p>' +
    btn('Show new QR','showPairQr','primary','qr') + '<div id="pair-qr"></div></section>' +
    '<section class="panel pad"><div class="panel-heading"><h2>Enter details manually</h2>' + icon('phone') +
    '</div><p class="pair-note">Copy this address and generate a separate access token for each phone. Paste both into Android’s desktop handoff settings.</p>' +
    '<label class="small muted" for="manual-address">Desktop HTTPS address</label><div class="row section">' +
    '<input readonly class="secret-field" id="manual-address" type="text"><button class="button ghost" data-action="copyPairAddress">' +
    icon('copy') + 'Copy address</button></div>' + btn('Generate access token','pairManualDialog','primary','plus') +
    '<div id="pair-manual"></div></section></div>' +
    '<section class="panel pad"><div class="panel-heading"><h2>Paired devices</h2></div><div id="pair-devices"></div></section>');
  updatePairing();
  showPairCredentials();
  clearInterval(pair.timer);
  pair.timer=setInterval(() => {
    if (ui.current.name !== 'pairing') { clearInterval(pair.timer); return; }
    updatePairing(true);
    tickQr();
  }, 3500);
}
async function updatePairing(quiet = false) {
  try {
    const status = await api('pairStatus'), band = $('#pair-status');
    if (!band) return;
    pair.status = status;
    if (!status.addresses.includes(pair.ip)) pair.ip = status.addresses.includes(status.preferred) ? status.preferred : status.addresses[0] || '';
    if (!quiet || !$('#pair-ip')) {
      band.innerHTML = '<div class="row between"><div><h2>Desktop on your network</h2><p class="pair-note">Connect the phone and PC to the same local network.</p></div>' +
        '<div class="actions"><label for="pair-ip" class="small muted">PC address</label><select id="pair-ip">' +
        options(status.addresses,pair.ip) + '</select>' + (status.active ? btn('Stop service','pairStop','ghost') : '') + '</div></div>';
      $('#pair-ip').onchange = event => { pair.ip=event.target.value; pair.qr=''; pair.manual=null; showPairCredentials(); };
    }
    $('#pair-devices').innerHTML = status.devices.length ? status.devices.map(device => detailsRow(device.name,
      'Paired ' + String(device.pairedAt || '').slice(0,10),btn('Revoke','pairRevoke','danger','',device.id))).join('')
      : '<p class="muted">No phones are paired yet.</p>';
    showPairAddress();
  } catch (error) { if (!quiet) failed(error); }
}
function showPairAddress() {
  const input = $('#manual-address');
  if (input) input.value = pair.manual?.address || (pair.ip && 'https://' + pair.ip + ':46327/') || '';
}
function showPairCredentials() {
  const code = $('#pair-qr'), fields = $('#pair-manual');
  if (!code || !fields) return;
  code.innerHTML = pair.qr ? '<img class="pair-code" alt="Desktop pairing QR code" src="' + e(pair.qr) +
    '"><p class="small muted" id="qr-expiry"></p>' : '';
  fields.innerHTML = pair.manual ? '<div class="section" style="margin-top:13px"><label class="small muted" for="manual-token">Access token</label>' +
    '<input id="manual-token" class="secret-field" type="password" readonly value="' + e(pair.manual.accessToken) + '">' +
    '<div class="actions" style="margin-top:8px">' + btn('Copy token','copyPairToken','ghost','copy') +
    btn('Show token','revealPairToken','ghost') + '</div><p class="small muted">Save this token on your phone. You can revoke it from the list below.</p></div>' : '';
  showPairAddress();
  tickQr();
}
function tickQr() {
  const time=$('#qr-expiry');
  if (!time) return;
  const left=Math.max(0,Math.ceil((pair.expires-Date.now())/1000));
  time.textContent=left ? 'One use · expires in ' + Math.floor(left/60) + ':' + String(left%60).padStart(2,'0') :
    'This code expired. Generate a new one.';
}

function showStorage() {
  top('Storage','Review folders and cached artwork',btn('Refresh','reloadPage','ghost','refresh') +
    btn('Review cleanup','cleanupStorage','primary','storage'));
  page('<div class="panel pad" id="storage-lines">' + wait('Scanning download folders…') + '</div>');
  const output=$('#storage-lines');
  api('storage').then(rows => {
    if (!output.isConnected) return;
    output.innerHTML='<div class="panel-heading"><h2>Download folders</h2></div>' + (rows.length ?
      rows.map(row => detailsRow(row.path,row.available ? size(row.bytes) + ' stored · ' + size(row.free) + ' free' : 'Folder unavailable')).join('') :
      '<p class="muted">No download folders configured.</p>');
  }).catch(error => { if (output.isConnected) output.innerHTML=empty('Storage is unavailable',error.message,'storage'); });
}
async function cleaningDialog() {
  const rows=await api('cleanupList');
  if (!rows.length) { notice('There is no cached artwork to remove.'); return; }
  const total=rows.reduce((bytes,row) => bytes+row.bytes,0);
  const content = '<div style="max-height:290px;overflow:auto">' + rows.map((row,index) =>
    '<label class="data-row"><span>Cached image ' + qty(index+1) + ' · ' + size(row.bytes) +
    '</span><input type="checkbox" checked name="artwork" value="' + e(row.name) + '"></label>').join('') + '</div>';
  promptForm('Clear cached artwork',content,'Delete selected',async (_values,body) => {
    const names=Array.from(body.querySelectorAll('[name=artwork]:checked')).map(node => node.value);
    await api('cleanup',{names}); showStorage(); notice(qty(names.length)+' cached images removed');
  },qty(rows.length)+' files · '+size(total));
}
function showAnalytics() {
  top('Transfer analytics','Daily and monthly usage',btn('Export CSV','exportAnalytics','primary','queue'));
  page('<div id="analytics-body">' + wait('Reading transfer history…') + '</div>');
  const output=$('#analytics-body');
  api('analytics').then(value => {
    if (!output.isConnected) return;
    const rows=value.trim().split('\n').slice(1).filter(Boolean).map(line => {
      const [day,a,b,c,d]=line.split(',');
      return {day,download:Number(a)+Number(c),upload:Number(b)+Number(d),metered:Number(c)+Number(d)};
    });
    const month=new Date().toLocaleDateString('sv-SE').slice(0,7);
    const recent=rows.filter(row=>row.day.startsWith(month));
    const sum=field=>recent.reduce((all,row)=>all+row[field],0);
    output.innerHTML='<div class="stats">'+metric('Downloaded this month',size(sum('download')),'↓')+
      metric('Uploaded this month',size(sum('upload')),'↑')+metric('Metered this month',size(sum('metered')))+
      metric('Tracked days',String(rows.length))+'</div><section class="panel pad"><div class="panel-heading"><h2>Daily activity</h2></div>'+
      (rows.length ? '<div class="graph"><canvas id="analytics-chart" width="760" height="130"></canvas></div>'+rows.slice().reverse().map(row=>
        detailsRow(row.day,'↓ '+size(row.download)+' · ↑ '+size(row.upload)+' · Metered '+size(row.metered))).join('') :
        empty('No transfer history yet','Usage appears here as torrents transfer data.','analytics'))+'</section>';
    plot($('#analytics-chart'),rows.map(row=>row.download+row.upload));
  }).catch(error=>{if(output.isConnected) output.innerHTML=empty('Analytics unavailable',error.message,'analytics');});
}

let feedState={list:[],preview:[]};
function showRss() {
  top('RSS feeds','Preview subscriptions and auto-add matching releases',btn('Add feed','newFeed','primary','plus'));
  page('<div class="duo"><div id="rss-feeds" class="panel pad">'+wait('Loading subscriptions…')+
    '</div><div id="rss-preview" class="panel pad">'+empty('Preview a feed','Select a subscription to see its entries.','rss')+'</div></div>');
  loadFeeds();
}
async function loadFeeds() {
  const panel=$('#rss-feeds');
  if (!panel) return;
  try {
    const list=await api('rss');
    if (!panel.isConnected) return;
    feedState.list=list;
    panel.innerHTML='<div class="panel-heading"><h2>Subscriptions</h2></div>'+
      (list.map((feed,index)=>detailsRow(feed.url,feed.automatic ? 'Auto-add · '+(feed.expression || 'All entries') : 'Preview only',
        btn('Preview','rssPreview','ghost','',index)+btn('Edit','editFeed','ghost','settings',index))).join('')
        || '<p class="muted">No feeds yet.</p>');
  } catch (error) { if (panel.isConnected) panel.innerHTML=empty('Feeds unavailable',error.message,'rss'); }
}
function editFeed(original) {
  promptForm(original ? 'Edit RSS subscription' : 'Add RSS subscription',
    input('url','RSS address',original?.url || '','url','required')+input('expression','Title regex (optional)',original?.expression || '')+
    checkbox('automatic','Automatically add matching releases',original?.automatic || false)+
    (original ? btn('Remove this feed','removeFeed','danger','',original.url) : ''),'Save subscription',async values=>{
      await api('rssSave',values);
      if(original && original.url!==values.url) await api('rssRemove',{url:original.url});
      await loadFeeds(); notice('RSS subscription saved');
    });
}
async function previewFeed(index) {
  const node=$('#rss-preview'), subscription=feedState.list[Number(index)];
  if (!node || !subscription) return;
  node.innerHTML=wait('Fetching feed entries…');
  try {
    const result=await api('rssPreview',subscription);
    if (!node.isConnected) return;
    feedState.preview=result;
    node.innerHTML='<div class="panel-heading"><h2>Matching entries</h2></div>'+
      (result.map((item,i)=>detailsRow(item.title,'',btn('Inspect','addFeedItem','ghost','queue',i))).join('')
      || '<p class="muted">No items match this subscription.</p>');
  } catch (error) { if (node.isConnected) node.innerHTML=empty('Feed unavailable',error.message,'rss'); }
}
function showDirect() {
  top('Direct downloads','HTTP and HTTPS transfers',btn('Add URL','directAdd','primary','plus'));
  page('<div id="direct-jobs" class="panel pad">'+wait('Loading download queue…')+'</div>');
  updateDirect(true);
}
async function updateDirect(report) {
  const target=$('#direct-jobs');
  if (!target || target.dataset.loading) return;
  target.dataset.loading='true';
  try {
    const result=await api('direct');
    if (!target.isConnected) return;
    const digest=JSON.stringify(result);
    if (digest===target.dataset.jobs) return;
    target.dataset.jobs=digest;
    target.innerHTML=result.length ? result.map(row=>detailsRow(row.name,
      row.state+' · '+size(row.bytes)+(row.total>0 ? ' / '+size(row.total) : ''),
      row.state === 'Complete' ? badge('Complete') : btn(row.state==='Downloading' || row.state==='Queued' ? 'Pause' : 'Resume',
        row.state==='Downloading' || row.state==='Queued' ? 'directPause' : 'directResume','ghost','',row.id))).join('')
      : empty('No direct downloads','Add an HTTP or HTTPS URL to start.','queue',btn('Add URL','directAdd','primary','plus'));
  } catch(error) { if(report && target.isConnected) target.innerHTML=empty('Downloads unavailable',error.message,'queue'); }
  finally { delete target.dataset.loading; }
}

const settingsGroups = {
  'Appearance':[
    ['theme','Color theme','select',['System','Light','Dark','AMOLED']],['dynamicColor','Use Windows accent color','bool'],
    ['compact','Compact torrent rows','bool'],['livingTheme','Living Theme','bool'],
    ['livingScene','Living Theme scene','select',['Tide','Aurora','Dusk']],['motion','Interface and artwork motion','bool'],
    ['closeToTray','Keep transfers running when the window closes','bool'],['notifyComplete','Completion notifications','bool'],
    ['notifyErrors','Transfer error notifications','bool']],
  'Storage':[
    ['downloadFolder','Default download folder','folder'],['incompleteFolder','Incomplete folder','folder'],
    ['lowSpaceMiB','Pause below available space (MiB)','number'],['categories','Category folders','categories']],
  'Transfers':[
    ['downKiB','Global download limit (KiB/s)','number'],['upKiB','Global upload limit (KiB/s)','number'],
    ['activeDownloads','Active downloads','number'],['activeSeeds','Active seeds','number'],['activeTotal','Total active torrents','number'],
    ['connections','Connection limit','number'],['speedHours','Speed cap hours (HH:mm-HH:mm)','text'],
    ['scheduledDownKiB','Scheduled download limit (KiB/s)','number'],['scheduledUpKiB','Scheduled upload limit (KiB/s)','number'],
    ['seedRatio','Default seeding ratio','decimal'],['seedMinutes','Default seeding minutes','number'],
    ['keepSeeding','Keep seeding after completion','bool'],['removeAtSeedLimit','Remove from queue when seeding limit is reached','bool'],
    ['sequential','Sequential downloads by default','bool'],['recoverStalled','Recover stalled transfers','bool'],
    ['magnetClipboard','Offer to add copied magnet links','bool']],
  'Network':[
    ['listenInterface','Bind to a network interface IP','text'],['listenPort','Listening port','number'],
    ['randomPort','Choose a port automatically','bool'],['vpnOnly','VPN kill switch on the selected interface','bool'],
    ['dht','Distributed hash table (DHT)','bool'],['pex','Peer exchange (PEX)','bool'],['lsd','Local peer discovery','bool'],
    ['upnp','UPnP and NAT-PMP','bool'],['utp','uTP','bool'],['webTrackers','WebTorrent tracker discovery','bool'],
    ['anonymous','Anonymous mode','bool'],['validateTrackers','Validate HTTPS tracker certificates','bool'],
    ['encryption','Protocol encryption','select',['Enabled','Required','Disabled']],['ipFilter','IP filter file','filter'],
    ['defaultTrackers','Default trackers, one per line','textarea'],['autoTrackers','Add default trackers to public torrents','bool']],
  'Proxy':[
    ['proxyType','Proxy scheme','select',['none','HTTP','SOCKS5']],['proxyHost','Proxy address','text'],['proxyPort','Proxy port','number'],
    ['proxyUser','Proxy username','text'],['proxyPassword','Proxy password','password'],['proxyHostnames','Proxy hostname lookups','bool'],
    ['proxyPeers','Proxy peer connections','bool'],['proxyTrackers','Proxy tracker connections','bool']],
  'Power':[
    ['acOnly','Only transfer on AC power','bool'],['minimumBattery','Pause below battery percentage','number'],
    ['keepAwake','Keep the computer awake during active transfers','bool'],['wifiOnly','Only transfer on Wi-Fi','bool'],
    ['meteredMiB','Daily metered data budget (MiB)','number'],['activeHours','Active hours (HH:mm-HH:mm)','text'],
    ['idleStop','Quit when idle in the system tray','bool'],['startAtSignIn','Launch at Windows sign-in','bool'],
    ['profile','Timed profile','select',['','Battery saver','Travel','Overnight seeding']],['profileHours','Profile duration in hours','number']],
  'Media':[
    ['mediaView','Use Media torrent details','bool'],['discover','Show Discover in navigation','bool'],
    ['tmdbKey','TMDB API key or read token','password'],['subtitles','Enable online subtitles','bool'],
    ['opensubtitlesKey','OpenSubtitles.com API key','password'],['subdlKey','SubDL API key','password']],
  'Automation':[
    ['watchFolder','Watch folder','folder'],['removeImported','Remove watch-folder files after import','bool'],
    ['directDownloads','Show the direct download queue','bool']],
  'Updates':[['dailyUpdates','Daily GitHub update reminders','bool']]
};
let settingsView={data:null,group:'Appearance',query:''};
function showSettings(args = {}) {
  top('Settings','Appearance, transfers, networking, and integrations',btn('Save settings','savePreferences','primary','check'));
  page('<div class="toolbar">'+fieldSearch('settings-search','Search settings',settingsView.query)+'</div>'+
    '<div class="settings-grid"><aside class="settings-menu panel" id="settings-groups"></aside><section id="settings-fields" class="panel pad">'+
    wait('Loading settings…')+'</section></div>');
  if (args.group) settingsView.group=args.group;
  const target=$('#settings-fields');
  $('#settings-search').oninput=event=>{settingsView.query=event.target.value;drawSettings();};
  api('preferences').then(prefs=>{if(target.isConnected){
    settingsView.data=prefs;
    settingsView.originalProfile=prefs.profile;
    settingsView.changedDuration=false;
    settingsView.data.profileHours=4;
    drawSettings();
  }})
    .catch(error=>{if(target.isConnected)target.innerHTML=empty('Settings unavailable',error.message,'settings');});
}
function drawSettings() {
  const fields=$('#settings-fields'), menu=$('#settings-groups'), data=settingsView.data;
  if (!fields || !menu || !data) return;
  const query=settingsView.query.trim().toLowerCase();
  const groups=Object.entries(settingsGroups).map(([name,rows]) =>
    [name,rows.filter(([,label])=>!query || (name+' '+label).toLowerCase().includes(query))]).filter(([,rows])=>rows.length);
  let current=groups.find(([name])=>name===settingsView.group);
  if (!current && groups.length) { current=groups[0]; settingsView.group=current[0]; }
  menu.innerHTML=groups.map(([name]) => '<button class="nav-item" data-action="settingsGroup" data-value="' + e(name) +
    '"' + (name===settingsView.group ? ' aria-current="page"' : '') + '>' + e(name) + '</button>').join('');
  if (!current) { fields.innerHTML=empty('No settings match','Try another setting name.','settings'); return; }
  const [group, rows]=current;
  fields.innerHTML='<div class="panel-heading"><h2>'+e(group)+'</h2></div>' +
    rows.map(([key,label,type,choices]) => settingField(key,label,type,choices,data[key])).join('') + settingUtilities(group);
  fields.querySelectorAll('[data-key]').forEach(control => {
    const update=()=>{
      const key=control.dataset.key;
      if (control.type==='checkbox') data[key]=control.checked;
      else if (control.dataset.kind==='categories') data[key]=Object.fromEntries(control.value.split('\n')
        .map(line=>line.trim()).filter(Boolean).map(line=>{
          const cut=line.indexOf('=');
          return cut<0 ? [line,''] : [line.slice(0,cut).trim(),line.slice(cut+1).trim()];
        }).filter(([name])=>name && !['__proto__','constructor','prototype'].includes(name)));
      else if (control.type==='number') {
        data[key]=Number(control.value)||0;
        if (key==='profileHours') settingsView.changedDuration=true;
      }
      else data[key]=control.value;
    };
    control.addEventListener('input',update);
    control.addEventListener('change',update);
  });
}
function settingField(key,label,type,choices,value) {
  const id='setting-'+key, attr=' id="'+id+'" data-key="'+key+'"';
  let content;
  if (type==='bool') content='<label class="switch" aria-label="'+e(label)+'"><input type="checkbox"'+attr+
      (value?' checked':'')+'><i></i></label>';
  else if (type==='select') content='<select'+attr+'>'+options(choices,value)+'</select>';
  else if (type==='textarea') content='<textarea'+attr+'>'+e(value)+'</textarea>';
  else if (type==='categories') content='<textarea'+attr+' data-kind="categories" placeholder="Movies=C:\\Downloads\\Movies">'+
    e(Object.entries(value || {}).map(([name,path])=>name+'='+path).join('\n'))+'</textarea>';
  else if (type==='folder' || type==='filter') content='<div class="row" style="flex-wrap:nowrap"><input'+attr+
    ' value="'+e(value)+'">'+btn('Browse','pickSettingFile','ghost','storage',key+':'+type)+'</div>';
  else {
    const fieldType=['decimal','number'].includes(type)?'number':type==='password'?'password':'text';
    content='<input'+attr+' type="'+fieldType+'" value="'+e(value)+'"'+(type==='decimal'?' step="0.1"':'')+'>';
  }
  return '<div class="settings-field"><label for="'+id+'">'+e(label)+'</label><div>'+content+'</div></div>';
}
function settingUtilities(group) {
  const values={
    'Transfers':btn('Register Windows magnet links','registerMagnet','ghost'),
    'Network':btn('Network diagnostics','health','ghost','radio')+btn('Use public tracker preset','fillTrackerPreset','ghost','plus'),
    'Automation':btn('Back up settings and queue','createBackup','ghost','queue')+btn('Restore backup','restoreBackup','ghost','storage'),
    'Updates':btn('Check GitHub for updates','checkUpdates','primary','refresh')
  };
  return values[group] ? '<div class="actions" style="margin-top:14px">'+values[group]+'</div>' : '';
}
async function savePreferences(_key,control) {
  if (!settingsView.data) return;
  return perform(async ()=>{
    const state={...settingsView.data};
    if (state.profile !== (settingsView.originalProfile || '') || settingsView.changedDuration) {
      state.profileUntil=state.profile ? Date.now()+Math.max(1,Math.min(120,Number(state.profileHours)||4))*3600000 : 0;
    }
    delete state.profileHours;
    applyPreferences(await api('savePreferences',state));
    notice('Settings saved');
    showSettings({group:settingsView.group});
  },control);
}
async function checkUpdates(_value,control) {
  return perform(async()=>{
    const release=await api('updates');
    if (!release) { notice('You have the latest Windows version.'); return; }
    const body=dialog('Droplet '+release.version,
      '<p class="muted">The installer will be verified against the GitHub release before it opens.</p><pre class="muted" style="white-space:pre-wrap">'+
      e(release.notes || '')+'</pre><div class="actions">'+btn('Download verified installer','getUpdate','primary','queue',release.version)+'</div>');
    body.dataset.version=release.version;
  },control);
}
Object.assign(actionHandlers,{
  reloadPage:renderRoute,
  refreshPairing:() => updatePairing(false),
  showPairQr:(_key,control) => perform(async()=>{
    if (!pair.ip) throw new Error('Choose a local network address first.');
    const ready=await api('pairQr',{ip:pair.ip});
    pair.qr=ready.qr; pair.expires=Date.now()+180000;
    showPairCredentials(); await updatePairing(false);
  },control),
  pairManualDialog:()=> {
    if (!pair.ip) { notice('Choose a local network address first.',true); return; }
    promptForm('Manual pairing token',input('name','Name for this device','Android phone'),'Generate',async values=>{
      pair.manual=await api('pairManual',{ip:pair.ip,name:values.name});
      showPairCredentials(); await updatePairing(false);
    },'Create a separate token for each phone so you can revoke access individually.');
  },
  copyPairAddress:async()=> {
    const value=$('#manual-address')?.value;
    if (value) { await api('copy',{text:value});notice('Address copied'); }
  },
  copyPairToken:async()=> {
    if (pair.manual?.accessToken) { await api('copy',{text:pair.manual.accessToken});notice('Access token copied'); }
  },
  revealPairToken:(_key,control)=>{
    const token=$('#manual-token');
    if(token){token.type=token.type==='password'?'text':'password';control.textContent=token.type==='password'?'Show token':'Hide token';}
  },
  pairRevoke:id=>promptForm('Revoke this device?','','Revoke',async()=>{
    await api('pairRevoke',{id});
    pair.manual=null; showPairCredentials(); await updatePairing(false); notice('Device revoked');
  },'This phone will need a new QR or access token to connect again.'),
  pairStop:async()=>{await api('pairStop');pair.qr='';pair.manual=null;showPairCredentials();await updatePairing(false);},
  cleanupStorage:cleaningDialog,
  exportAnalytics:async()=>{const path=await api('picker',{kind:'saveCsv',name:'Droplet analytics.csv'});if(path){
    await api('analyticsExport',{path});notice('Analytics exported');
  }},
  newFeed:()=>editFeed(null),editFeed:index=>editFeed(feedState.list[Number(index)]),rssPreview:previewFeed,
  removeFeed:async url=>{await api('rssRemove',{url});dismiss();await loadFeeds();notice('RSS subscription removed');},
  addFeedItem:index=>{const item=feedState.preview[Number(index)];if(item)inspectInput(item.source,item.title,false);},
  directAdd:()=>promptForm('Add direct download',input('url','HTTP or HTTPS URL','','url','required'),'Add to queue',
    async values=>{await api('directAdd',values);await updateDirect(true);}),
  directPause:async id=>{await api('directPause',{id});await updateDirect(true);},
  directResume:async id=>{await api('directResume',{id});await updateDirect(true);},
  settingsGroup:group=>{settingsView.group=group;drawSettings();},savePreferences,
  pickSettingFile:async value=>{
    const [key,kind]=value.split(':',2),path=await api('picker',{kind});
    if(path && settingsView.data){settingsView.data[key]=path;drawSettings();}
  },
  registerMagnet:()=>promptForm('Register Windows magnet links','','Register',async()=>{
    await api('registerMagnet');notice('Droplet registered for magnet links');
  },'Windows will use Droplet for magnet links in this account when no different default is selected.'),
  fillTrackerPreset:()=>{
    settingsView.data.defaultTrackers='udp://tracker.opentrackr.org:1337/announce\nudp://open.stealth.si:80/announce';
    drawSettings();
  },
  createBackup:async()=>{const path=await api('picker',{kind:'saveBackup',name:'Droplet backup.json'});if(path){
    await api('backup',{path});notice('Backup saved');
  }},
  restoreBackup:async()=>{
    const path=await api('picker',{kind:'backup'});
    if(path)promptForm('Restore Droplet backup',input('destination','Optional replacement download folder')+
      btn('Choose folder','pickDestination','ghost','storage'),'Restore',async values=>{
      ui.jobs=await api('restore',{path,destination:values.destination});applyPreferences(await api('state'));navigate('transfers',{},true);
      notice('Backup restored');
    },'Restored torrents will be queued paused.');
  },
  checkUpdates,
  getUpdate:(version,control)=>perform(async()=>{
    await api('updateDownload',{version});
    dialog('Installer verified','<p class="muted">Open the installer and close Droplet?</p><div class="actions">'+
      btn('Open installer','installUpdate','primary','play',version)+'</div>');
  },control),
  installUpdate:(version,control)=>perform(()=>api('updateInstall',{version}),control)
});
