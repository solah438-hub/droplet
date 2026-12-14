const pair = {status:null, ip:'', qr:'', payload:'', manual:null, expires:0, timer:0, advanced:false};
function showPairing() {
  top('Mobile pairing','Send torrents from Android and control them on this PC',btn('Refresh devices','refreshPairing','ghost','refresh'));
  page('<section class="panel pad section pairing-guide"><div class="panel-heading"><h2>Pair your phone on Wi-Fi</h2>' + icon('phone') +
    '</div><ol class="pair-steps"><li>Connect your phone and this PC to the same network.</li>' +
    '<li>Choose the PC’s network adapter and allow local access if Windows asks.</li>' +
    '<li>Show a QR code, then open <strong>Settings → Desktop handoff → Scan desktop QR</strong> in Droplet on Android.</li></ol></section>' +
    '<div id="pair-status" class="panel pad section">' + wait('Finding local network adapters…') + '</div>' +
    '<div class="duo section"><section class="panel pad"><div class="panel-heading"><h2>Scan a QR code</h2>' + icon('qr') +
    '</div><p class="pair-note">Generate a fresh code for each phone. The code expires after three minutes.</p>' +
    btn('Show new QR','showPairQr','primary','qr') + '<div id="pair-qr"></div></section>' +
    '<section class="panel pad"><div class="panel-heading"><h2>Enter details manually</h2>' + icon('phone') +
    '</div><p class="pair-note">Copy this address and generate a separate access token for each phone. Paste both into Android’s desktop handoff settings.</p>' +
    '<label class="small muted" for="manual-address">Desktop HTTPS address</label><div class="pair-address-row section">' +
    '<input readonly class="secret-field" id="manual-address" type="text"><button class="button ghost" data-action="copyPairAddress">' +
    icon('copy') + 'Copy address</button></div>' + btn('Generate access token','pairManualDialog','primary','plus') +
    '<div id="pair-manual"></div></section></div>' +
    '<section id="pair-remote" class="panel pad section pair-remote"></section>' +
    '<section class="panel pad"><div class="panel-heading"><h2>Paired devices</h2></div><div id="pair-devices"></div></section>', 'pairing-page');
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
    const status = await api('pairStatus',{refreshFirewall:!quiet}), band = $('#pair-status');
    if (!band) return;
    const changed=JSON.stringify([status.adapters,status.active,status.firewall,status.problem]) !==
      JSON.stringify([pair.status?.adapters,pair.status?.active,pair.status?.firewall,pair.status?.problem]);
    pair.status = status;
    const remote = $('#pair-remote');
    const mode = status.internetMode || 'off', port = Number(status.internetPort) || 46328;
    const routes={direct:'Router or public IPv6',tunnel:'Desktop tunnel',tailnet:'Tailscale',off:'Off'};
    const previousAdvanced=$('.pair-advanced',remote);
    if(previousAdvanced) pair.advanced=previousAdvanced.open;
    const help = mode === 'direct'
      ? '<ol class="pair-steps"><li>For public IPv4, forward TCP '+port+' on your router to the same port on this PC.</li>' +
        '<li>For public IPv6, allow inbound TCP '+port+' to this PC on your router.</li>' +
        '<li>Enter the public HTTPS address with port '+port+' in Android’s Desktop handoff settings.</li></ol>' +
        (status.internetIpv6 || []).map(address => '<p class="pair-endpoint"><code>'+e(address)+'</code> ' +
          btn('Copy','copyPairInternetAddress','ghost','copy',address)+'</p>').join('')
      : mode === 'tunnel'
      ? '<ol class="pair-steps"><li>Install Tailscale on Windows, sign in and enable Funnel for this PC.</li>' +
        '<li>Run the command below in PowerShell. It forwards the original Droplet HTTPS connection.</li>' +
        '<li>Enter the public hostname from PowerShell in Android’s Desktop handoff settings, starting with https://. Enable Run unattended in Tailscale for access before Windows sign-in.</li></ol>' +
        '<p><code>tailscale funnel --bg --tcp=443 tcp://127.0.0.1:'+port+'</code></p>' +
        btn('Copy Funnel command','copyFunnelCommand','ghost','copy')
      : mode === 'tailnet'
      ? '<ol class="pair-steps"><li>Keep this PC and your phone connected to the same Tailscale network.</li>' +
        '<li>On your paired phone, open <strong>Settings → Desktop handoff → Tailscale</strong>. Paste and test the address below.</li></ol>' +
        (status.tailnetEndpoint
          ? '<div class="pair-address-row pair-endpoint"><code>'+e(status.tailnetEndpoint)+'</code>' +
            btn('Copy address','copyPairInternetAddress','ghost','copy',status.tailnetEndpoint)+'</div>'+
            '<div class="pair-route-actions pair-qr-actions">'+btn('Show Tailscale QR','pairTailnetQr','primary','qr')+'</div>'
          : '<p class="pair-note" role="status">Waiting for Tailscale on this PC. The address will appear when it connects.</p>') +
        '<p class="small muted">For access before Windows sign-in, also enable Run unattended in Tailscale.</p>' +
        btn('Allow Tailscale in Windows Firewall','pairTailnetFirewall','ghost','check')
      : '<p class="pair-note">After pairing locally, choose a route to this PC. Use Tailscale if both devices are already on the same tailnet.</p>';
    const options='<details class="pair-advanced"><summary>Other connection methods</summary>'+
      '<div class="pair-route-actions">'+
      (mode !== 'direct' ? btn('Use router or public IPv6','confirmInternetListener','ghost','globe') : '')+
      (mode !== 'tunnel' ? btn('Use a desktop tunnel','pairInternetMode','ghost','phone','tunnel') : '')+'</div></details>';
    const markup='<div class="panel-heading"><h2>Internet access</h2><span class="status '+(mode==='off'?'':'live')+'">'+e(routes[mode] || routes.off)+'</span></div>'+
      '<div class="pair-route-card">'+help+
      (['direct','tunnel'].includes(mode) ? '<p class="small muted">Test the saved internet address on Android with Wi-Fi off.</p>' : '')+
      (status.internetProblem ? '<p class="small semantic-error" role="status">'+e(status.internetProblem)+'</p>' : '')+
      (mode !== 'tailnet' ? btn('Use Tailscale','pairInternetMode','primary','phone','tailnet') : '')+'</div>'+
      options+'<div class="pair-startup"><div><strong>Startup before sign-in</strong><p class="pair-note">'+
      (status.engineService ? 'Windows starts the transfer engine before anyone signs in.' : 'Keep the engine reachable after Windows reboots.')+
      '</p></div>'+(status.engineService ? '<span class="status done">Enabled</span>' :
      btn('Enable startup before sign-in','remoteServiceInstall','ghost','check'))+'</div>'+
      (mode !== 'off' ? '<div class="pair-disable">'+btn('Turn off internet access','pairInternetMode','ghost','','off')+'</div>' : '');
    if(remote.pairMarkup!==markup){
      remote.pairMarkup=markup;
      remote.innerHTML=markup;
      const advanced=$('.pair-advanced',remote);
      advanced.open=pair.advanced;
      advanced.ontoggle=event=>{pair.advanced=event.target.open;};
    }
    if (!status.addresses.includes(pair.ip)) {
      pair.ip = status.addresses.includes(status.preferred) ? status.preferred : status.addresses[0] || '';
      pair.qr=''; pair.payload=''; pair.manual=null;
      showPairCredentials();
    }
    if (!quiet || changed || !$('#pair-ip')) {
      const messages = {
        allowed:'Local network access is configured for Droplet.',
        needsPermission:'Allow Droplet through Windows Firewall before pairing. This opens only TCP 46327 for this app on the local subnet.',
        blocked:'A Windows Firewall block rule for Droplet still takes priority. In Windows Firewall Advanced Settings, review inbound block rules for DropletDesktop.exe.',
        unknown:'Firewall status is unavailable. You can still allow access or check Windows Firewall.',
        unavailable:'The installed Windows app can request firewall access.'
      };
      band.innerHTML = '<div class="pair-startup"><div><h2>Local network</h2><p class="pair-note">Choose the adapter used for pairing on Wi-Fi.</p></div>' +
        '<div class="pair-route-actions"><label for="pair-ip" class="small muted">Network adapter</label><select id="pair-ip">' +
        (status.adapters || []).map(item => '<option value="' + e(item.ip) + '"' + (item.ip===pair.ip?' selected':'') +
          '>' + e(item.label+' · '+item.ip) + '</option>').join('') + '</select>' +
        (status.active ? btn('Stop LAN pairing','pairStop','ghost') : '') + '</div></div><div class="network-status row between">' +
        '<span class="' + (status.firewall==='allowed'?'small muted':'pair-note') + '">' + e(messages[status.firewall] || 'Checking Windows Firewall…') +
        '</span>' + (!['allowed','unavailable','blocked'].includes(status.firewall) ? btn('Allow local network','allowPairingNetwork','primary','check') : '') +
        (status.firewall==='blocked' ? btn('Open firewall settings','pairFirewallSettings','ghost','settings') : '') + '</div>' +
        (status.problem ? '<p role="status" class="semantic-error small">'+e(status.problem)+'</p>' : '');
      $('#pair-ip').onchange = event => { pair.ip=event.target.value; pair.qr=''; pair.payload=''; pair.manual=null; showPairCredentials(); };
    }
    const devices=$('#pair-devices'), key=JSON.stringify(status.devices);
    if(devices.dataset.rendered!==key) {
      devices.dataset.rendered=key;
      devices.innerHTML = status.devices.length ? status.devices.map(device => detailsRow(device.name,
        (device.webRtc?'WebRTC connected · ':'') + (device.fullQueue?'Full PC queue':'Only transfers sent by this phone') + ' · Paired ' +
        String(device.pairedAt || '').slice(0,10),btn('Permissions','pairPermissions','ghost','settings',device.id)+
        btn('Revoke','pairRevoke','danger','',device.id))).join('') : '<p class="muted">No phones are paired yet.</p>';
    }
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
  code.innerHTML = pair.qr ? '<div class="pair-qr-preview"><img class="pair-code pair-code-compact" alt="Desktop pairing QR code" src="'+e(pair.qr)+
    '"><div><p class="small muted" id="qr-expiry"></p><div class="actions">'+btn('Zoom','zoomPairQr','ghost','qr')+
    btn('Copy pairing link','copyPairLink','ghost','copy')+'</div></div></div>' : '';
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
  const zoom=$('[data-action="zoomPairQr"]');
  if (zoom) zoom.disabled=!left;
  time.textContent=left ? 'One use · expires in ' + Math.floor(left/60) + ':' + String(left%60).padStart(2,'0') :
    'This code expired. Generate a new one.';
}

function withPairingPermission(proceed) {
  if (!['needsPermission','unknown'].includes(pair.status?.firewall)) return proceed();
  const body=dialog('Allow local network pairing',
    '<p class="muted">Windows Firewall can block your phone from reaching Droplet PC. Allow the app on TCP 46327 for devices on your local subnet.</p>'+
    '<p class="semantic-error small" id="firewall-error" role="status"></p><footer>'+
    '<button type="button" class="button ghost" id="skip-firewall">Already allowed</button>'+
    '<button type="button" class="button primary" id="approve-firewall">Allow local network</button></footer>',{icon:'phone'});
  $('#skip-firewall',body).onclick=()=>{dismiss();perform(proceed);};
  $('#approve-firewall',body).onclick=event=>perform(async()=>{
    try {
      const result=await api('pairFirewall');
      await updatePairing(true);
      if(result.firewall!=='allowed') throw new Error('An existing firewall block must be reviewed in Windows Firewall before pairing.');
      if(!body.isConnected) return;
      dismiss(); await proceed();
    } catch(error) {
      if(body.isConnected) $('#firewall-error',body).textContent=error.message;
      else throw error;
    }
  },event.currentTarget);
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
    const [list,presets]=await Promise.all([api('rss'),api('rssPresets')]);
    if (!panel.isConnected) return;
    feedState.list=list;
    const toggle=(url,enabled)=>btn(enabled?'Turn off':'Turn on','toggleFeed',enabled?'ghost':'primary',
      enabled?'pause':'play',url);
    panel.innerHTML='<div class="panel-heading"><h2>Featured feeds</h2></div>'+
      (presets || []).map(preset=>{
        const index=list.findIndex(feed=>feed.url===preset.url);
        const active=index>=0 && list[index].enabled!==false;
        return detailsRow(preset.name,preset.description,toggle(preset.url,active)+(active?btn('Preview','rssPreview','ghost','',index):''));
      }).join('')+'<div class="panel-heading" style="margin-top:16px"><h2>Subscriptions</h2></div>'+
      (list.map((feed,index)=>{
        const preset=(presets || []).find(item=>item.url===feed.url);
        if(preset && feed.enabled===false) return '';
        return detailsRow(preset?.name || feed.url,feed.enabled===false?'Off':feed.automatic?'Auto-add · '+(feed.expression || 'All entries'):'Preview only',
          (feed.enabled===false?'':btn('Preview','rssPreview','ghost','',index))+btn('Edit','editFeed','ghost','settings',index)+
          (preset?'':toggle(feed.url,feed.enabled!==false)));
      }).join('') || '<p class="muted">No subscriptions yet.</p>');
  } catch (error) { if (panel.isConnected) panel.innerHTML=empty('Feeds unavailable',error.message,'rss'); }
}
function editFeed(original) {
  promptForm(original ? 'Edit RSS subscription' : 'Add RSS subscription',
    input('url','RSS address',original?.url || '','url','required')+input('expression','Title regex (optional)',original?.expression || '')+
    checkbox('enabled','Enable this feed',original?.enabled!==false)+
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
    ['livingScene','Living Theme scene','living'],['motion','Interface and artwork motion','bool'],
    ['closeToTray','Send Droplet to the tray when closed','bool'],['notifyComplete','Completion notifications','bool'],
    ['notifyErrors','Transfer error notifications','bool']],
  'Storage':[
    ['downloadFolder','Default download folder','folder'],['incompleteFolder','Incomplete folder','folder'],
    ['lowSpaceMiB','Pause below available space (MiB)','number'],['autoCategoryFolders','Create folders from category names','bool'],
    ['categories','Category folders','categories'],['downloadLocations','Saved download locations','locations']],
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
  'Torrent search':[
    ['torznabUrl','Prowlarr or Jackett Torznab API address','text'],['torznabKey','Torznab API key','password'],
    ['stremioManifest','Stremio or Torrentio manifest URL','password']],
  'Updates':[['dailyUpdates','Daily GitHub update reminders','bool'],['previewUpdates','Include preview updates','bool']]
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
      else if (['categories','locations'].includes(control.dataset.kind)) data[key]=Object.fromEntries(control.value.split('\n')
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
  else if (type==='living') content=btn('Preview '+String(value || 'Dusk'),'livingPicker','ghost','discover');
  else if (type==='textarea') content='<textarea'+attr+'>'+e(value)+'</textarea>';
  else if (type==='categories' || type==='locations') content='<textarea'+attr+' data-kind="'+type+'" placeholder="'+
    e(type==='categories'?'Movies or Movies=D:\\Media\\Movies':'Jellyfin movies=\\\\server\\media\\Movies')+'">'+
    e(Object.entries(value || {}).map(([name,path])=>name+(path?'='+path:'')).join('\n'))+'</textarea><small class="muted">'+
    (type==='categories'?'Enter one category per line. Add = followed by a full path to override its location.':
      'Enter one name and full path per line. Saved locations use the exact folder, including network shares.')+'</small>';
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
function openLivingPicker() {
  let scene=settingsView.data?.livingScene || ui.prefs.scene || 'Dusk';
  const body=dialog('Choose a Living Theme',
    '<div class="living-picker-preview"><canvas width="540" height="125" aria-hidden="true"></canvas><div><strong id="living-preview-label"></strong>'+
    '<span class="small">Active transfer · 62% complete</span></div></div>'+
    '<div class="living-picker-grid" aria-label="Living Theme scenes">'+Object.entries(livingColors).map(([name,colors])=>
      '<button class="living-picker-option" type="button" data-scene-preview="'+e(name)+'"><i style="background:linear-gradient(125deg,#101721,rgb('+
      colors[1]+'),rgb('+colors[0]+'))"></i>'+e(name)+'</button>').join('')+'</div>'+
    '<footer>'+btn('Cancel','closeDialog','ghost')+'<button type="button" class="button primary" id="apply-living-scene">Apply theme</button></footer>',{icon:'discover'});
  const canvas=$('canvas',body), brush=canvas.getContext('2d');
  const choices=Array.from(body.querySelectorAll('[data-scene-preview]'));
  function choose(next) {
    scene=next;
    $('#living-preview-label',body).textContent=scene+' preview';
    choices.forEach(button=>button.setAttribute('aria-pressed',String(button.dataset.scenePreview===scene)));
    brush.clearRect(0,0,canvas.width,canvas.height);
    drawLivingScene(brush,canvas.width,canvas.height,scene,0);
  }
  choose(livingColors[scene]?scene:'Dusk');
  choices.forEach(button=>{button.onclick=()=>choose(button.dataset.scenePreview);});
  let previous=0, phase=0;
  function animate(time) {
    if(!body.isConnected) return;
    if(!ui.visible || !ui.focused) {
      previous=0;
      setTimeout(()=>requestAnimationFrame(animate),200);
      return;
    }
    if(time-previous>=45) {
      if(previous) phase+=Math.min(90,time-previous);
      previous=time;
      brush.clearRect(0,0,canvas.width,canvas.height);
      drawLivingScene(brush,canvas.width,canvas.height,scene,phase);
    }
    requestAnimationFrame(animate);
  }
  if(settingsView.data?.motion!==false && !reducedMotion.matches) requestAnimationFrame(animate);
  $('#apply-living-scene',body).onclick=event=>perform(async()=>{
    const result=await api('applyLivingTheme',{scene});
    if(settingsView.data) {
      settingsView.data.livingScene=scene;
      settingsView.data.livingTheme=true;
    }
    applyPreferences(result);
    dismiss(); drawSettings(); notice(scene+' applied');
  },event.currentTarget);
}
function updateBanner(version,message) {
  const logo=$('.brand img');
  return '<div class="update-banner">'+(logo ? '<img src="'+e(logo.src)+'" alt="">' : '')+
    '<div><strong>Version '+e(version)+'</strong><p>'+e(message)+'</p></div></div>';
}
async function checkUpdates(_value,control) {
  return perform(async()=>{
    const release=await api('updates');
    if (!release) { notice('You have the latest Windows version.'); return; }
    const body=dialog('Droplet PC update',
      updateBanner(release.version,'Keep your transfers, settings, and paired devices.')+
      (release.notes ? '<details class="update-notes"><summary>Release notes</summary><pre>'+e(release.notes)+'</pre></details>' : '')+
      '<footer>'+btn('Later','closeDialog','ghost')+btn('Download and install','getUpdate','primary','queue',release.version)+'</footer>');
    body.closest('.dialog').classList.add('update-dialog');
    body.dataset.version=release.version;
  },control);
}
Object.assign(actionHandlers,{
  reloadPage:renderRoute,
  refreshPairing:() => updatePairing(false),
  allowPairingNetwork:(_key,control) => perform(async()=>{
    const result=await api('pairFirewall');
    await updatePairing(true);
    if(result.firewall==='allowed') notice('Windows Firewall now allows local pairing.');
  },control),
  pairFirewallSettings:()=>api('pairFirewallSettings'),
  confirmInternetListener:()=>dialog('Allow internet access',
    '<p class="muted">Windows will ask to allow TCP 46328 for Droplet PC. The listener uses your existing paired-phone credentials and permissions.</p>' +
    '<footer>'+btn('Cancel','closeDialog','ghost')+btn('Allow access','pairInternetMode','primary','check','direct')+'</footer>',{icon:'phone'}),
  pairInternetMode:(mode,control)=>perform(async()=>{
    if(mode==='direct') await api('pairAllowInternet');
    await api('pairInternetMode',{mode});
    if(mode==='direct') dismiss();
    await updatePairing(false);
  },control),
  pairTailnetFirewall:(_key,control)=>perform(async()=>{
    await api('pairAllowTailnet');
    notice('Windows Firewall now allows the Droplet Tailscale port.');
  },control),
  copyFunnelCommand:async()=>{
    await api('copy',{text:'tailscale funnel --bg --tcp=443 tcp://127.0.0.1:46328'});
    notice('Funnel command copied');
  },
  remoteServiceInstall:()=>dialog('Start Droplet PC before sign-in',
    '<p class="muted">Windows will ask for administrator approval. Droplet PC will close so the service can take ownership of the transfer queue.</p>' +
    '<footer>' + btn('Cancel','closeDialog','ghost') + btn('Enable','confirmRemoteServiceInstall','primary','check') + '</footer>',{icon:'phone'}),
  confirmRemoteServiceInstall:(_value, control)=>perform(()=>api('remoteServiceInstall'),control),
  copyPairInternetAddress:address=>api('copy',{text:address}).then(()=>notice('Internet address copied.')),
  zoomPairQr:()=>{
    if (!pair.qr || Date.now() >= pair.expires) return notice('Generate a fresh QR code to pair.');
    dialog('Scan desktop QR','<img class="pair-code" alt="Enlarged desktop pairing QR code" src="'+e(pair.qr)+'">' +
      '<p class="pair-note">On Android, open Settings → Desktop handoff → Scan desktop QR.</p>');
  },
  showPairQr:(_key,control) => withPairingPermission(()=>perform(async()=>{
    if (!pair.ip) throw new Error('Choose a local network address first.');
    const ready=await api('pairQr',{ip:pair.ip});
    pair.qr=ready.qr; pair.payload=ready.payload; pair.expires=Date.now()+180000;
    showPairCredentials(); await updatePairing(true);
  },control)),
  pairTailnetQr:()=>promptForm('Create Tailscale pairing code',
    input('name','Name for this device','Android phone','text','required maxlength="80"'),'Show QR',async values=>{
      const details=await api('pairTailnetQr',{name:values.name});
      const body=dialog('Scan Tailscale QR','<p class="pair-note">On Android, open Desktop handoff and choose Scan Tailscale QR. The code contains a new device token. Scan it privately.</p>'+
        '<img class="pair-code pair-tailnet-code" alt="Tailscale pairing QR code" src="'+e(details.qr)+'">'+
        '<div class="pair-address-row pair-endpoint"><code>'+e(details.address)+'</code>'+
        btn('Copy address','copyPairInternetAddress','ghost','copy',details.address)+'</div>'+
        '<footer><button class="button ghost" type="button" id="tailnet-copy-token">Copy access token</button>'+
        btn('Done','closeDialog','primary')+'</footer>',{icon:'qr'});
      $('#tailnet-copy-token',body).onclick=()=>perform(async()=>{
        await api('copy',{text:details.accessToken}); notice('Tailscale access token copied');
      },$('#tailnet-copy-token',body));
      await updatePairing(true);
      return false;
    },'Create a separate code for each phone. You can revoke a token under Paired devices.'),
  copyPairLink:async()=>{
    if(!pair.payload || pair.expires<=Date.now()) { notice('Show a fresh QR code first.',true); return; }
    await api('copy',{text:pair.payload}); notice('Pairing link copied. It expires after three minutes.');
  },
  pairManualDialog:()=> withPairingPermission(()=> {
    if (!pair.ip) { notice('Choose a local network address first.',true); return; }
    promptForm('Manual pairing token',input('name','Name for this device','Android phone'),'Generate',async values=>{
      pair.manual=await api('pairManual',{ip:pair.ip,name:values.name});
      showPairCredentials(); await updatePairing(true);
    },'Create a separate token for each phone so you can revoke access individually.');
  }),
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
  pairPermissions:id=>{
    const phone=pair.status?.devices.find(device=>device.id===id);
    if(!phone) return;
    promptForm('Permissions for '+phone.name,
      checkbox('fullQueue','Allow viewing and controlling all PC torrents',phone.fullQueue),
      'Save permissions',async values=>{
        await api('pairPermissions',{id,fullQueue:values.fullQueue}); await updatePairing(true);
      },'With this off, the phone can only see and control transfers it sent. Full access lets it pause, resume, or stop any PC torrent.');
  },
  pairStop:async()=>{await api('pairStop');pair.qr='';pair.payload='';pair.manual=null;showPairCredentials();await updatePairing(true);},
  cleanupStorage:cleaningDialog,
  exportAnalytics:async()=>{const path=await api('picker',{kind:'saveCsv',name:'Droplet analytics.csv'});if(path){
    await api('analyticsExport',{path});notice('Analytics exported');
  }},
  newFeed:()=>editFeed(null),editFeed:index=>editFeed(feedState.list[Number(index)]),rssPreview:previewFeed,
  toggleFeed:async(url,control)=>{
    const item=feedState.list.find(feed=>feed.url===url);
    await api('rssToggle',{url,enabled:!item || item.enabled===false}); await loadFeeds();
  },
  removeFeed:async url=>{await api('rssRemove',{url});dismiss();await loadFeeds();notice('RSS subscription removed');},
  addFeedItem:index=>{const item=feedState.preview[Number(index)];if(item)inspectInput(item.source,item.title,false);},
  directAdd:()=>promptForm('Add direct download',input('url','HTTP or HTTPS URL','','url','required'),'Add to queue',
    async values=>{await api('directAdd',values);await updateDirect(true);}),
  directPause:async id=>{await api('directPause',{id});await updateDirect(true);},
  directResume:async id=>{await api('directResume',{id});await updateDirect(true);},
  settingsGroup:group=>{settingsView.group=group;drawSettings();},savePreferences,
  livingPicker:openLivingPicker,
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
      setTransferQueue(await api('restore',{path,destination:values.destination}));applyPreferences(await api('state'));navigate('transfers',{},true);
      notice('Backup restored');
    },'Restored torrents will be queued paused.');
  },
  checkUpdates,
  getUpdate:(version,control)=>perform(async()=>{
    const body=dialog('Updating Droplet PC',
      updateBanner(version,'Droplet PC will close when the installer is ready.')+
      '<ol class="update-steps" aria-label="Update stages"><li aria-current="step">Download</li><li>Verify</li><li>Open setup</li></ol>'+
      '<p id="update-phase" role="status" class="muted">Connecting to GitHub…</p>'+
      '<div class="progress update-progress indeterminate" role="progressbar" aria-label="Installer download" aria-valuemin="0" aria-valuemax="100"><i></i></div>'+
      '<p id="update-bytes" class="mono small muted"></p>');
    body.closest('.dialog').classList.add('update-dialog');
    let complete=false;
    async function monitor() {
      if (complete || !body.isConnected) return;
      try {
        const progress=await api('updateStatus');
        if (!body.isConnected || complete) return;
        const labels={idle:'Connecting to GitHub…',connecting:'Connecting to GitHub…',downloading:'Downloading from GitHub…',
          verifying:'Verifying the installer…',installing:'Opening the installer…'};
        $('#update-phase',body).textContent=labels[progress.phase] || 'Updating…';
        const current=progress.phase==='installing' ? 2 : progress.phase==='verifying' ? 1 : 0;
        body.querySelectorAll('.update-steps li').forEach((step,index)=>{
          if(index===current) step.setAttribute('aria-current','step'); else step.removeAttribute('aria-current');
          step.classList.toggle('finished',index<current);
        });
        const node=$('.update-progress',body);
        node.classList.toggle('indeterminate',!progress.total);
        node.classList.toggle('moving',progress.phase==='downloading');
        if(progress.total) {
          const value=percent(progress.bytes/progress.total);
          node.setAttribute('aria-valuenow',value);
          $('i',node).style.width=value+'%';
          $('#update-bytes',body).textContent=size(progress.bytes)+' / '+size(progress.total)+' · '+value+'%';
        }
      } catch (_) {}
      if (!complete) setTimeout(monitor,240);
    }
    monitor();
    try { await api('updateApply',{version}); }
    catch(error) {
      if(body.isConnected) {
        const phase=$('#update-phase',body);
        phase.classList.add('semantic-error');
        phase.textContent=error.message;
        $('.update-progress',body).hidden=true;
        $('#update-bytes',body).hidden=true;
        body.insertAdjacentHTML('beforeend','<footer>'+btn('Close','closeDialog','ghost')+
          btn('Try again','getUpdate','primary','refresh',version)+'</footer>');
      }
      else throw error;
    } finally { complete=true; }
  },control)
});
