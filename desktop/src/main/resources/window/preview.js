const previewTitles=[
  {kind:'movie',id:1,name:'Spring',year:'2019',poster:'',backdrop:'',synopsis:'A young shepherd discovers the guardians who keep the seasons in motion.'},
  {kind:'movie',id:2,name:'Sintel',year:'2010',poster:'',backdrop:'',synopsis:'A young traveler searches for a lost companion.'},
  {kind:'movie',id:3,name:'Big Buck Bunny',year:'2008',poster:'',backdrop:'',synopsis:'A gentle rabbit crosses paths with an unruly forest trio.'},
  {kind:'tv',id:4,name:'Open Movie Collection',year:'2024',poster:'',backdrop:'',synopsis:'Independent short films and behind-the-scenes stories.'},
  {kind:'movie',id:5,name:'Tears of Steel',year:'2012',poster:'',backdrop:'',synopsis:'A group makes one last attempt to save their city.'}
];
function previewPayload(action,input) {
  switch(action) {
    case 'queue': return ui.jobs;
    case 'discoverItems': return previewTitles.slice().sort((a,b) => (a.id+input.shelf)%5-(b.id+input.shelf)%5);
    case 'recommendations': return previewTitles.slice(1,4);
    case 'catalogSearch': return previewTitles;
    case 'watchlist': return previewTitles.slice(1,3);
    case 'title': return {saved:false,related:previewTitles.slice(2),details:{overview:input.title.synopsis,
      vote_average:7.8, status:'Released',genres:[{name:'Animation'}],seasons:[{season_number:1,name:'Season 1'}],
      credits:{cast:[],crew:[]},videos:{results:[]}}};
    case 'episodes': return [{episode_number:1,name:'Behind the scenes',overview:'An introduction to the project.'}];
    case 'search': return [
      {title:'Fedora Workstation 43 x86_64',magnet:'magnet:?xt=urn:btih:'+'a'.repeat(40),size:3610000000,seeds:275,peers:18,source:'Knaben'},
      {title:'Fedora Server 43 x86_64 DVD',magnet:'magnet:?xt=urn:btih:'+'b'.repeat(40),size:2780000000,seeds:151,peers:13,source:'Bitsearch'}
    ];
    case 'inspect': return {name:'Fedora Workstation',files:[{index:0,path:'Fedora-workstation.iso',bytes:3610000000}]};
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
  });
  await check('Torrent search and file preview',async()=>{
    navigate('search',{query:'Fedora'},true);
    const inspect=await settle('[data-action=searchInspect]');
    inspect.click();
    if((await settle('.dialog h2')).textContent!=='Fedora Workstation')stop('Wrong preview');
    await settle('[data-priority]');
    dismiss();
  });
  await check('Discover feature and in-window title navigation', async()=>{
    navigate('discover',{},true);
    const button=await settle('#discover-hero [data-action=openTitle]');
    await settle('.shelf-track .poster');
    button.click();
    await settle('.detail-hero');await settle('.detail-overview');
    if(ui.current.name!=='title' || !overlay.hidden)stop('Title navigated outside the page');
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
  settingsView.query='';
  navigate('transfers',{},true);
  await settle('#speed-chart');
  setTimeout(()=>window.dropletBackend.report(JSON.stringify({successes,errors,windowTitle:document.title})),450);
}
