const previewArt='https://image.tmdb.org/t/p/w342/Fixture.jpg';
let previewTrailer='';
let previewQueueRead=null;
const previewTitles=[
  {kind:'movie',id:1,name:'Spring',year:'2019',poster:'',backdrop:'',synopsis:'A young shepherd discovers the guardians who keep the seasons in motion.'},
  {kind:'movie',id:2,name:'Sintel',year:'2010',poster:previewArt,backdrop:'',synopsis:'A young traveler searches for a lost companion.'},
  {kind:'movie',id:3,name:'Big Buck Bunny',year:'2008',poster:'',backdrop:'',synopsis:'A gentle rabbit crosses paths with an unruly forest trio.'},
  {kind:'tv',id:4,name:'Open Movie Collection',year:'2024',poster:'',backdrop:'',synopsis:'Independent short films and behind-the-scenes stories.'},
  {kind:'movie',id:5,name:'Tears of Steel',year:'2012',poster:'',backdrop:'',synopsis:'A group makes one last attempt to save their city.'}
];
function previewPayload(action,input) {
  switch(action) {
    case 'queue': return previewQueueRead ? previewQueueRead() : ui.jobs;
    case 'health': return {port:6881,endpoints:'[127.0.0.1:6881]',externalAddress:'',dhtNodes:12,rule:'',
      job:ui.jobs.find(row=>row.id===input.id)};
    case 'pairStatus': return {addresses:['192.168.1.20'],adapters:[{ip:'192.168.1.20',label:'Wi-Fi'}],
      active:true,preferred:'192.168.1.20',firewall:'allowed',devices:[],internetMode:'embedded',node:{state:'Running',login:''},internetPort:46328,
      tailnetEndpoint:'https://100.64.0.20:46328/',engineService:true};
    case 'discoverItems': return previewTitles.slice().sort((a,b) => (a.id+input.shelf)%5-(b.id+input.shelf)%5);
    case 'recommendations': return previewTitles.slice(1,4);
    case 'catalogSearch': return previewTitles;
    case 'watchlist': return previewTitles.slice(1,3);
    case 'artwork': {
      const canvas=document.createElement('canvas');
      canvas.width=10; canvas.height=18;
      canvas.getContext('2d').fillRect(0,0,canvas.width,canvas.height);
      return canvas.toDataURL('image/jpeg');
    }
    case 'title': return {saved:false,related:previewTitles.slice(2),details:{overview:input.title.synopsis,
      vote_average:7.8, status:'Released',genres:[{name:'Animation'}],seasons:[{season_number:1,name:'Season 1'}],
      credits:{cast:[],crew:[]},videos:{results:[{site:'YouTube',type:'Trailer',key:'M7lc1UVf-VE'}]}}};
    case 'openTrailer': previewTrailer=input.key; return true;
    case 'episodes': return [{episode_number:1,name:'Behind the scenes',overview:'An introduction to the project.'}];
    case 'search': return [
      {title:'Fedora Workstation 43 x86_64',magnet:'magnet:?xt=urn:btih:'+'a'.repeat(40),size:3610000000,seeds:275,peers:18,source:'Knaben'},
      {title:'Fedora Server 43 x86_64 DVD',magnet:'magnet:?xt=urn:btih:'+'b'.repeat(40),size:2780000000,seeds:151,peers:13,source:'Bitsearch'}
    ];
    case 'inspect': return {name:'Fedora Workstation',files:Array.from({length:input.resolve?13:1},(_,index)=>({
      index,path:index===0?'Fedora-workstation.iso':'Supporting file '+index,bytes:3610000000
    }))};
  }
}

async function runUiSmoke() {
  const successes=[], errors=[];
  const stop = message => { throw new Error(message); };
  const settle = async selector => {
    for(let i=0;i<30;i++) {
      const element=$(selector);
      if(element && element.getBoundingClientRect().width>0) return element;
      await new Promise(resolve=>setTimeout(resolve,60));
    }
    return stop('Missing '+selector);
  };
  const check=async (label,work)=>{
    try{await work();successes.push(label);}
    catch(failure){errors.push(label+': '+failure.message);}
  };
  await check('Transfer queue and inspector',async()=>{
    await settle('#queue-rows .queue-item'); await settle('#speed-chart');
    await settle('#split-handle');
    const rendered=getComputedStyle($('.page')).animationName;
    if(rendered==='none') stop('Motion stylesheet did not load');
    await new Promise(resolve=>setTimeout(resolve,300));
    const panel=$('#inspector'), panelBox=panel.getBoundingClientRect();
    const panelClip=()=>livingBounds.some(([x,y,w])=>Math.abs(x-panelBox.left)<2 &&
      Math.abs(y-panelBox.top)<2 && Math.abs(w-panelBox.width)<2);
    if(!panelClip()) stop('Missing initial inspector mask');
    $('[data-action=closeInspector]').click();
    await new Promise(resolve=>setTimeout(resolve,100));
    if(!panel.hidden || panelClip() || panel.children.length) stop('Closed inspector left a background mask');
    (await settle('#queue-rows .queue-item')).click();
    await settle('#speed-chart');
  });
  await check('Torrent search and file preview',async()=>{
    if(!window.dropletSearchTorrents('Fedora'))stop('Title-bar search did not start');
    const inspect=await settle('[data-action=searchInspect]');
    inspect.click();
    await settle('[data-priority]');
    if((await settle('.dialog h2')).textContent!=='Fedora Workstation')stop('Wrong preview');
    const inspector=await settle('.inspect-dialog');
    if(inspector.getBoundingClientRect().width<900 || inspector.scrollHeight>inspector.clientHeight+2)
      stop('File inspector is narrow or scrolls');
    const first=$('[data-index="0"]',inspector);
    first.click();
    $('[data-file-page="1"]',inspector).click();
    if($('[data-index="0"]',inspector))stop('Next page did not replace the file rows');
    $('[data-file-page="-1"]',inspector).click();
    if($('[data-index="0"]',inspector).checked)stop('File choices did not survive pagination');
    dismiss();
  });
  await check('Phone queue changes replace stale reads and update the rendered PC queue',async()=>{
    navigate('transfers',{},true);
    const previous=ui.jobs.slice(), incoming={...previous[0],id:'phone-fixture',name:'Sent from test phone'};
    let latest=[...previous,incoming], finishOlder, reads=0;
    previewQueueRead=()=>++reads===1 ? new Promise(resolve=>{finishOlder=resolve;}) : latest;
    try {
      const pending=refreshTransferQueue();
      const changed=window.dropletRemoteQueueChanged('Sent from test phone',incoming.id);
      finishOlder(previous);
      await pending;
      await changed;
      const select='[data-value="phone-fixture"]';
      await settle(select+'.queue-item[data-state="Downloading"]');
      await settle('.handoff-notice .button');
      latest=[...previous,{...incoming,state:'Paused'}];
      await window.dropletRemoteQueueChanged('','');
      await settle(select+'.queue-item[data-state="Paused"]');
      latest=[...previous,incoming];
      await window.dropletRemoteQueueChanged('','');
      await settle(select+'.queue-item[data-state="Downloading"]');
      latest=previous;
      await window.dropletRemoteQueueChanged('','');
      if($(select))stop('Deleted PC transfer is still rendered');
      if(reads!==5)stop('The invalidation did not flush the older queue read');
    } finally {
      previewQueueRead=null;
      $('.handoff-notice')?.remove();
      setTransferQueue(previous);
    }
  });
  await check('Discover search keeps Movie and TV categories',async()=>{
    for(const [mediaKind,category] of [['movie','Movies'],['tv','TV Shows']]){
      navigate('search',{query:'Fedora',mediaKind},true);
      const target=$('#search-results');
      for(let i=0;i<30 && !target.querySelector('[data-action=searchDownload]');i++)
        await new Promise(resolve=>setTimeout(resolve,30));
      (await settle('[data-action=searchDownload]')).click();
      if((await settle('.inspect-dialog [name=category]')).value!==category)stop('Missing category '+category);
      dismiss();
    }
  });
  await check('Transfer actions, health and context-menu deletion',async()=>{
    navigate('transfers',{},true);
    const row=await settle('#queue-rows .queue-item');
    row.click();
    transferMenu();
    await settle('.quiet-dialog .action-items');
    $('.action-switch [data-group="2"]').click();
    await settle('.action-items [data-action=copyMagnet]');
    dismiss();
    actionHandlers.health();
    await settle('.health-route.online');
    await settle('.health-facts');
    dismiss();
    const bounds=row.getBoundingClientRect();
    openContextMenu(row,bounds.left+10,bounds.top+10);
    const menu=await settle('.context-menu');
    const remove=Array.from(menu.querySelectorAll('button')).find(button=>button.textContent.trim()==='Delete torrent');
    if(!remove)stop('Missing Delete torrent');
    remove.click();
    await settle('.compact-remove-dialog');
    dismiss();
  });
  await check('First launch keeps folder actions and version separate',async()=>{
    showFolderSetup();
    const panel=await settle('.folder-setup');
    if(panel.querySelectorAll('button').length!==2 || $('#engine-state').textContent!=='Ready')
      stop('Folder setup or status is incomplete');
    if(!(await settle('.version-pill')).textContent)stop('Version badge is missing');
    navigate('transfers',{},true);
  });
  await check('Compact removal prompt and optional file deletion',async()=>{
    navigate('transfers',{},true);
    (await settle('#queue-rows .queue-item')).click();
    actionHandlers.removeSelected();
    const dialog=await settle('.compact-remove-dialog');
    if(dialog.getBoundingClientRect().width>406 || $('input[name=delete]',dialog).checked)stop('Removal prompt is not compact or defaults to deleting files');
    dismiss();
  });
  await check('Tailscale pairing has separate route and startup controls',async()=>{
    navigate('pairing',{},true);
    await settle('.pair-route-card [data-action="pairTailnetQr"]');
    if ($('[data-action="pairTailnetFirewall"]')) stop('External adapter setup is still visible');
    await settle('.pair-startup .status');
    const alternatives=await settle('.pair-advanced');
    if(alternatives.open)stop('Alternate connection buttons should start collapsed');
  });
  await check('Living Theme and independent transfer states',async()=>{
    navigate('transfers',{},true);
    await settle('.queue-item[data-state=Downloading]');
    await settle('.queue-item[data-state=Seeding]');
    await new Promise(resolve=>setTimeout(resolve,400));
    const downloading=getComputedStyle($('.queue-item[data-state=Downloading]'),'::after').animationName;
    const seeding=getComputedStyle($('.queue-item[data-state=Seeding]'),'::after').animationName;
    const row=$('.queue-item[data-state=Downloading]').getBoundingClientRect();
    const area=livingCanvas.getBoundingClientRect();
    const inside=livingBrush.getImageData(Math.floor((row.x-area.x+28)*livingScale),
      Math.floor((row.y-area.y+22)*livingScale),1,1).data[3];
    const outside=livingBrush.getImageData(2,2,1,1).data[3];
    const sidebar=livingBounds.some(([x,y,w,h])=> x<120 && y>20 && w>100 && h>20);
    const heading=livingBounds.some(([x,y,w,h])=> x>165 && y<77 && w>100 && h>20);
    const base=getComputedStyle($('.living-home-background i'));
    if(downloading!=='state-download' || seeding!=='state-seed' || base.animationName!=='home-current' ||
       inside===0 || outside!==0 || !sidebar || !heading) {
      stop('Living Theme must render inside a queue row, leave the background clear, and animate states separately');
    }
    window.dropletWindowFocus(false);
    const phase=livingPhase;
    await new Promise(resolve=>setTimeout(resolve,120));
    if(livingPhase!==phase ||
        getComputedStyle($('.queue-item[data-state=Downloading]'),'::after').animationPlayState!=='paused' ||
        getComputedStyle($('.living-home-background i')).animationPlayState!=='paused') {
      stop('Animation continued while the window was out of focus');
    }
    window.dropletWindowFocus(true);
  });
  await check('List and grid results, aligned actions, and themed menus',async()=>{
    navigate('search',{query:'Fedora'},true);
    const card=await settle('.result-card');
    const searchIcon=$('[data-action=publicSearch] .glyph') || $('.search-shell .glyph-search');
    if(!searchIcon) stop('Missing Lucide search glyph');
    const hoverTarget=iconHoverTarget(searchIcon);
    searchIcon.dispatchEvent(new PointerEvent('pointerover',{bubbles:true,pointerType:'touch'}));
    if(hoverTarget.hasAttribute('data-icon-hover')) stop('Touch triggered Windows icon motion');
    searchIcon.dispatchEvent(new PointerEvent('pointerover',{bubbles:true,pointerType:'mouse'}));
    if(getComputedStyle(searchIcon).animationIterationCount!=='1' ||
       getComputedStyle(searchIcon).animationName!=='icon-search') stop('Windows search icon did not animate once on hover');
    searchIcon.dispatchEvent(new PointerEvent('pointerout',{bubbles:true,pointerType:'mouse'}));
    if(hoverTarget.hasAttribute('data-icon-hover')) stop('Windows icon remained active after hover');
    const cards=Array.from(document.querySelectorAll('.result-card'));
    if(Math.abs($('.actions',cards[0]).getBoundingClientRect().x-$('.actions',cards[1]).getBoundingClientRect().x)>1) stop('Misaligned list actions');
    const point=card.getBoundingClientRect();
    window.dropletBackend.checkNativeSecondaryClick(point.left+25,point.top+25);
    const menu=await settle('.context-menu');
    if(!menu.textContent.includes('Inspect files') || menu.textContent.includes('Pause'))stop('Wrong search context actions');
    closeContextMenu();
    $('#public-source').dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowDown',bubbles:true}));
    await settle('.select-menu [role=option]');
    closeSelectMenu();
    $('[data-action=searchView][data-value=grid]').click();
    await settle('.results-grid .result-card');
    $('[data-action=searchView][data-value=list]').click();
  });
  await check('Native keyboard shortcuts and Add torrent sources',async()=>{
    ui.history.length=0;
    navigate('transfers',{},true);
    const selected=await settle('.queue-item[aria-selected=true]');
    selected.focus();
    window.dropletBackend.checkNativeShortcut('DELETE');
    if(!(await settle('.dialog h2')).textContent.includes('Remove')) stop('Delete did not ask for confirmation');
    window.dropletBackend.checkNativeShortcut('ESCAPE');
    await new Promise(resolve=>setTimeout(resolve,120));
    if(!overlay.hidden) stop('Escape did not close the dialog');
    $('[data-action=addSourcesMenu]').click();
    if(!(await settle('.context-menu')).textContent.includes('Open .torrent file')) stop('Add torrent sources are missing');
    closeContextMenu();
    if(!window.dropletBackend.checkNativeTitleBar()) stop('Tray control must be adjacent to Minimize in the window title bar');
    navigate('search',{},false);
    $('#public-source').focus();
    await new Promise(resolve=>setTimeout(resolve,120));
    $('.result-card')?.focus();
    $('#screen').focus();
    window.dropletBackend.checkNativeShortcut('BACK_SPACE');
    await settle('#queue-rows');
  });
  await check('Discover feature and in-window title navigation', async()=>{
    navigate('discover',{},true);
    const button=await settle('#discover-hero [data-action=openTitle]');
    await settle('.shelf-track .poster');
    await settle('.shelf-track .poster img:not([hidden])');
    const shelf=$('[data-shelf-section=saved]');
    drawDiscoverShelves();
    if($('[data-shelf-section=saved]')!==shelf)stop('Unchanged Discover rows were rebuilt');
    button.click();
    await settle('.detail-hero');await settle('.detail-overview');
    await settle('.detail-facts');
    if(ui.current.name!=='title' || !overlay.hidden)stop('Title navigated outside the page');
    (await settle('[data-action=playTrailer]')).click();
    await new Promise(resolve=>setTimeout(resolve,60));
    if(previewTrailer!=='M7lc1UVf-VE' || $('iframe')) stop('Trailer did not use the browser action');
    goBack();
    await settle('#discover-hero .hero');
  });
  for(const [name,selector] of [['pairing','#manual-address'],['storage','#storage-lines'],['analytics','#analytics-body'],
    ['rss','#rss-feeds'],['direct','#direct-jobs'],['settings','#setting-theme']]){
    await check(name,async()=>{navigate(name,{},true);await settle(selector);});
  }
  await check('Settings search and categories',async()=>{
    const input=await settle('#settings-search'); input.value='battery';
    input.dispatchEvent(new Event('input',{bubbles:true}));
    await settle('#setting-minimumBattery');
  });
  await check('Living Theme preview and apply',async()=>{
    settingsView.query='';
    navigate('settings',{group:'Appearance'},true);
    (await settle('[data-action=livingPicker]')).click();
    const starter=await api('preferences');
    if(!starter.livingTheme || starter.livingScene!=='Dusk' || starter.closeToTray) {
      stop('Fresh Windows defaults are incorrect');
    }
    (await settle('[data-scene-preview="Polar Glass"]')).click();
    if($('#living-preview-label').textContent!=='Polar Glass preview' ||
       document.body.dataset.scene==='Polar Glass') stop('Preview changed the applied theme');
    $('#apply-living-scene').click();
    for(let i=0;i<25 && document.body.dataset.scene!=='Polar Glass';i++) await new Promise(resolve=>setTimeout(resolve,60));
    if(document.body.dataset.scene!=='Polar Glass') stop('The theme was not applied');
    applyPreferences({...ui.prefs,scene:'Dusk'});
  });
  settingsView.query='';
  navigate('transfers',{},true);
  if(!ui.selected) (await settle('#queue-rows .queue-item')).click();
  await settle('#speed-chart');
  await check('Status stays visible in a short window',async()=>{
    window.dropletBackend.setSmokeWindowSize(920,420);
    try {
      for(let i=0;i<25 && innerHeight>450;i++) await new Promise(resolve=>setTimeout(resolve,60));
      const status=$('.rail-bottom').getBoundingClientRect(), nav=$('#nav');
      if(innerHeight>450 || status.top<0 || status.bottom>innerHeight ||
         status.height===0 || nav.scrollHeight<=nav.clientHeight) {
        stop('Status must fit and navigation must scroll in the compact viewport');
      }
    } finally {
      window.dropletBackend.setSmokeWindowSize(1336,851);
    }
  });
  setTimeout(()=>window.dropletBackend.report(JSON.stringify({successes,errors,windowTitle:document.title})),450);
}
