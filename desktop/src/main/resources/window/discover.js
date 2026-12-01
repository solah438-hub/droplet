const catalog = {
  shelves:['Today’s top picks','Popular on TMDB','New movies and series','Korean dramas','Japanese dramas',
    'Turkish dramas','Pakistani dramas','British dramas','Period dramas','Action and adventure','Crime',
    'Procedural','Science fiction','Fantasy','Mystery','Documentaries'],
  saved:[], recommended:[], entries:new Map(), known:new Map(), filter:'all', hero:0, active:0, timer:0,
  loadKeys:0, catalogQuery:'', detail:null, frame:0
};
const shelfHeading = index => catalog.shelves[index] || '';
const titleKey = title => title.kind + ':' + title.id;
const addTitle = title => { const key = titleKey(title); catalog.known.set(key,title); return key; };
function cover(url) {
  const src = validImage(url);
  return src ? '<div class="hero-image" data-artwork="' + e(src) + '"></div>' : '';
}
const artworkRequests = new Map();
function artworkImage(url) {
  return '<div class="poster-fallback">' + icon('movie') + '</div>' +
    (url ? '<img alt="" hidden data-artwork="' + e(url) + '">' : '');
}
function loadArtwork(node) {
  if (!node.isConnected) return;
  const url=node.dataset.artwork;
  let request=artworkRequests.get(url);
  if (!request) {
    request=api('artwork',{url}).catch(error=>{artworkRequests.delete(url);throw error;});
    if (artworkRequests.size>=80) artworkRequests.delete(artworkRequests.keys().next().value);
    artworkRequests.set(url,request);
  }
  request.then(image=>{
    if (!node.isConnected || !/^data:image\/jpeg;base64,[a-z\d+/=]+$/i.test(image)) return;
    if (node.tagName==='IMG') {
      node.onload=()=>{node.hidden=false; if(node.previousElementSibling) node.previousElementSibling.hidden=true;};
      node.src=image;
    } else node.style.backgroundImage='url("'+image+'")';
  }).catch(()=>{});
}
const artObserver = typeof IntersectionObserver === 'function' ? new IntersectionObserver(records=>{
  records.forEach(record=>{
    if (record.isIntersecting || !record.target.isConnected) {
      artObserver.unobserve(record.target);
      if (record.isIntersecting) loadArtwork(record.target);
    }
  });
},{rootMargin:'150px'}) : null;
function queueArtwork(node) {
  if (node.tagName==='IMG') {
    // Hidden images have no intersection box, so observe their always-visible placeholder.
    const placeholder=node.previousElementSibling;
    placeholder.artwork=node;
    if (artObserver) {
      imageObserver.observe(placeholder);
      return;
    }
  } else if (artObserver) { artObserver.observe(node); return; }
  loadArtwork(node);
}
const imageObserver = artObserver ? new IntersectionObserver(records=>{
  for (const record of records) {
    if (record.isIntersecting || !record.target.isConnected) {
      imageObserver.unobserve(record.target);
      if (record.isIntersecting) loadArtwork(record.target.artwork);
    }
  }
},{rootMargin:'150px'}) : null;
new MutationObserver(records=>{
  for (const record of records) {
    for (const node of record.addedNodes) if (node.nodeType===1) {
      if (node.matches('[data-artwork]')) queueArtwork(node);
      node.querySelectorAll('[data-artwork]').forEach(queueArtwork);
    }
    for (const node of record.removedNodes) if (node.nodeType===1 && !node.isConnected) {
      if (imageObserver && node.artwork) imageObserver.unobserve(node);
      node.querySelectorAll('.poster-fallback').forEach(placeholder=>imageObserver?.unobserve(placeholder));
      if (artObserver && node.matches('.hero-image')) artObserver.unobserve(node);
      node.querySelectorAll('.hero-image').forEach(cover=>artObserver?.unobserve(cover));
    }
  }
}).observe(screen,{childList:true,subtree:true});
const filterTitles = source => catalog.filter === 'all' ? source : source.filter(item => item.kind === catalog.filter);
function poster(title) {
  const key = addTitle(title), src = validImage(title.poster);
  return '<button class="poster" data-action="openTitle" data-value="' + e(key) + '" title="' + e(title.name) + '">' +
    artworkImage(src) +
    '<div class="poster-info"><strong>' + e(title.name) + '</strong><small>' + e([title.year,title.kind === 'tv' ? 'Series' : 'Movie'].filter(Boolean).join(' · ')) +
    '</small></div></button>';
}
function shelfSection(id,name,titles,more = true) {
  const filtered = filterTitles(titles);
  if (!filtered.length) return '';
  return '<section class="shelf"><div class="shelf-head"><h2>' + e(name) +
    '</h2><div class="actions">' + (more ? btn('View all','openShelf','ghost','next',id) : '') +
    iconBtn('Scroll row left','railLeft','back',id) + iconBtn('Scroll row right','railRight','next',id) +
    '</div></div><div class="shelf-track" data-shelf="' + e(id) + '">' +
    filtered.slice(0,16).map(poster).join('') + '</div></section>';
}
function showDiscover(args = {}) {
  top('Discover','Browse movies and series from TMDB',btn('My watchlist','openWatchlist','ghost','list') +
    btn('Refresh feed','refreshDiscover','ghost','refresh'));
  if (!ui.prefs.options.tmdb) {
    page('<div class="panel">' + empty('Explore movies and series','Add your TMDB key in Media settings to see collections, trailers and recommendations.',
      'discover',btn('Open Media settings','mediaSettings','primary','settings')) + '</div>');
    return;
  }
  const serial = ui.current.serial;
  if (!args.preserve || !$('#discover-shelves')) {
    page('<div class="discover-tabs" id="discover-tabs"></div><div id="discover-hero"></div><div id="discover-shelves"></div>','discover');
  }
  drawDiscoverTabs();
  drawHero();
  drawDiscoverShelves();
  if (catalog.entries.size || catalog.active) reflectRefresh(catalog.active !== 0);
  if (!catalog.entries.size || args.refresh) refreshCatalog(Boolean(args.refresh), serial);
}
function drawDiscoverTabs() {
  const node = $('#discover-tabs');
  if (!node) return;
  node.innerHTML = [['all','For you'],['movie','Movies'],['tv','TV series']].map(([id,name]) =>
    '<button class="chip" data-action="catalogFilter" data-value="' + id + '" aria-pressed="' + String(id===catalog.filter) + '">' +
    e(name) + '</button>').join('') +
    '<form id="media-query-form" style="margin-left:auto;min-width:226px">' + fieldSearch('media-query','Search movies and series', catalog.catalogQuery) + '</form>';
  $('#media-query-form').onsubmit = event => {
    event.preventDefault();
    const query = $('#media-query').value.trim();
    if (query) { catalog.catalogQuery = query; navigate('catalogSearch',{query,page:1}); }
  };
}
function heroTitles() {
  const all = filterTitles(catalog.entries.get(0) || []);
  const illustrated=all.filter(title => validImage(title.backdrop));
  return (illustrated.length ? illustrated : all).slice(0,8);
}
function drawHero() {
  const node = $('#discover-hero');
  if (!node) return;
  const heroes = heroTitles();
  if (!heroes.length) {
    node.innerHTML = catalog.entries.size ? '' :
      '<div class="hero"><div class="hero-copy"><div class="topline">Discover</div><h2>Find your next watch</h2>' +
      '<p>Loading today’s picks, new releases, and collections.</p></div></div>';
    return;
  }
  catalog.hero = ((catalog.hero % heroes.length) + heroes.length) % heroes.length;
  const title = heroes[catalog.hero], key = addTitle(title);
  node.innerHTML = '<section class="hero" aria-label="Featured title">' + cover(title.backdrop) +
    '<div class="hero-copy"><span class="topline">Today’s top picks</span><h2>' + e(title.name) +
    '</h2><p>' + e(title.synopsis || 'Explore title information, trailers, related picks and available torrents.') + '</p><div class="actions">' +
    btn('View details','openTitle','primary','movie',key) + btn('Add to watchlist','watchFromHero','ghost','plus',key) +
    '</div></div><div class="hero-nav">' + iconBtn('Previous featured title','heroLeft','back') +
    iconBtn('Next featured title','heroRight','next') + '</div></section>';
  clearTimeout(catalog.timer);
  if (ui.prefs.motion && !window.matchMedia('(prefers-reduced-motion: reduce)').matches && heroes.length > 1) {
    const advance=()=>{
      if(ui.current.name!=='discover' || !node.isConnected) return;
      if(document.visibilityState==='hidden' || node.matches(':hover') || node.contains(document.activeElement)) {
        catalog.timer=setTimeout(advance,2000);
        return;
      }
      catalog.hero++; drawHero();
    };
    catalog.timer=setTimeout(advance,8000);
  }
}
function drawDiscoverShelves() {
  const node = $('#discover-shelves');
  if (!node) return;
  const positions = {};
  node.querySelectorAll('[data-shelf]').forEach(row => { positions[row.dataset.shelf] = row.scrollLeft; });
  node.innerHTML = shelfSection('saved','My watchlist',catalog.saved) +
    shelfSection('recommended','Inspired by your watchlist and downloads',catalog.recommended) +
    catalog.shelves.map((name,index) => shelfSection(index,name,catalog.entries.get(index)||[])).join('');
  for (const rail of node.querySelectorAll('[data-shelf]')) rail.scrollLeft = positions[rail.dataset.shelf] || 0;
}
function reflectRefresh(busy) {
  const control = topbar.querySelector('[data-action=refreshDiscover]');
  if (control) { control.disabled = busy; control.lastChild.textContent = busy ? 'Refreshing…' : 'Refresh feed'; }
}
async function refreshCatalog(force,serial) {
  if (catalog.active) return;
  const token = ++catalog.loadKeys;
  catalog.active = token;
  reflectRefresh(true);
  let failedSources = 0;
  const tasks = catalog.shelves.map(async (_title,shelf) => {
    try {
      const rows = await api('discoverItems',{shelf,page:1,refresh:force});
      if (catalog.active !== token) return;
      catalog.entries.set(shelf,rows);
      if (ui.current.name === 'discover') {
        if (shelf === 0) drawHero();
        if(!catalog.frame) catalog.frame=requestAnimationFrame(()=>{
          catalog.frame=0;
          if(ui.current.name==='discover') drawDiscoverShelves();
        });
      }
    } catch (_) { failedSources++; }
  });
  tasks.push(api('watchlist').then(rows => { catalog.saved=rows; if (ui.current.name === 'discover') drawDiscoverShelves(); }).catch(() => {}));
  tasks.push(api('recommendations',{refresh:force}).then(rows => {
    catalog.recommended=rows; if (ui.current.name === 'discover') drawDiscoverShelves();
  }).catch(() => {}));
  await Promise.all(tasks);
  if (catalog.active === token) catalog.active = 0;
  if (ui.current.name === 'discover') {
    reflectRefresh(false);
    if (!catalog.entries.size) $('#discover-hero').innerHTML = '<div class="shelf panel">' +
      empty('Discover is unavailable','Check your TMDB credential and connection, then refresh.','discover') + '</div>';
    if (force) notice(failedSources ? 'Some collections could not refresh. Saved results are still available.' : 'Discover refreshed');
  }
}

function showCollection(args) {
  const {shelf,page:pageNumber = 1} = args;
  const saved = shelf === 'saved', recommended = shelf === 'recommended';
  const label = saved ? 'My watchlist' : recommended ? 'Recommended for you' : shelfHeading(Number(shelf));
  top(label,'Discover collection',backButton());
  page('<div id="collection-body" class="stack">' + wait('Loading titles…') + '</div>');
  const target = $('#collection-body');
  const request = saved ? api('watchlist') : recommended ? api('recommendations') :
    api('discoverItems',{shelf:Number(shelf),page:pageNumber});
  request.then(rows => {
    if (!target.isConnected) return;
    target.innerHTML = rows.length ? '<div class="poster-grid">' + filterTitles(rows).map(poster).join('') + '</div>' :
      '<div class="panel">' + empty('No titles here yet',saved ? 'Save a movie or series to add it to your watchlist.' : 'Try another page.','movie') + '</div>';
    if (!saved && !recommended) target.insertAdjacentHTML('beforeend','<div class="row between">' +
      (pageNumber > 1 ? btn('Previous','collectionPage','ghost','back',pageNumber-1) : '<span></span>') + '<small class="muted">Page ' +
      qty(pageNumber) + '</small>' + (rows.length ? btn('Next','collectionPage','ghost','next',pageNumber+1) : '<span></span>') + '</div>');
  }).catch(err => { if (target.isConnected) target.innerHTML = empty('Collection unavailable',err.message,'movie'); });
}
function showWatchlist() { showCollection({shelf:'saved'}); }
function showCatalogSearch(args) {
  top('Discover search','Find matching movies and series',backButton());
  const pageNumber = args.page || 1;
  page('<form id="catalog-search-form" class="panel search-shell">' + fieldSearch('catalog-query','Movie or series',args.query) +
    '<button class="button primary" type="submit">' + icon('search') + 'Search</button></form>' +
    '<div id="catalog-search-results">' + wait('Finding titles…') + '</div>');
  $('#catalog-search-form').onsubmit = event => {
    event.preventDefault();
    const query = $('#catalog-query').value.trim();
    if (query) navigate('catalogSearch',{query,page:1},true);
  };
  const target = $('#catalog-search-results');
  api('catalogSearch',{query:args.query,page:pageNumber}).then(rows => {
    if (!target.isConnected) return;
    target.innerHTML = rows.length ? '<div class="poster-grid">' + rows.map(poster).join('') + '</div>' :
      empty('No matching titles','Try a different movie or series name.','movie');
    if (rows.length || pageNumber > 1) target.insertAdjacentHTML('beforeend','<div class="row between section" style="margin-top:16px">' +
      (pageNumber > 1 ? btn('Previous','catalogPage','ghost','back',pageNumber-1) : '<span></span>') +
      '<small class="muted">Page ' + qty(pageNumber) + '</small>' +
      (rows.length ? btn('Next','catalogPage','ghost','next',pageNumber+1) : '<span></span>') + '</div>');
  }).catch(err => { if (target.isConnected) target.innerHTML = empty('Search unavailable',err.message,'search'); });
}

function showTitle(args) {
  const title = args.title, id = args.id;
  if (!title) { goBack(); return; }
  catalog.detail=null;
  addTitle(title);
  top('Title details',title.kind === 'tv' ? 'TV series' : 'Movie',backButton());
  page('<div class="detail-hero">' + cover(title.backdrop || title.poster) +
    '<div class="small">' + e([title.kind === 'tv' ? 'Series' : 'Movie',title.year].filter(Boolean).join(' · ')) +
    '</div><h2 class="title">' + e(title.name) + '</h2><div class="actions" id="title-actions" style="margin-top:14px">' +
    btn('Find torrents','findTitleTorrents','primary','search') + btn('Save to watchlist','toggleCurrentWatch','ghost','plus') +
    (id ? btn('Choose another match','rematchTitle','ghost','search') : '') + '</div></div><div id="trailer-slot"></div>' +
    '<div id="title-content">' + wait('Loading TMDB details…') + '</div>');
  const target = $('#title-content');
  api('title',{title}).then(result => {
    if (!target.isConnected) return;
    catalog.detail = result;
    const meta = result.details || {};
    const media = (meta.videos?.results || []).find(video => video.site==='YouTube' && video.type==='Trailer' && /^[A-Za-z0-9_-]{11}$/.test(video.key));
    const actions = $('#title-actions');
    actions.innerHTML = (media ? btn('Play trailer','playTrailer','primary','play',media.key) : '') +
      btn('Find torrents','findTitleTorrents',media ? 'ghost' : 'primary','search') +
      btn(result.saved ? 'Remove from watchlist' : 'Save to watchlist','toggleCurrentWatch','ghost',result.saved ? 'check' : 'plus') +
      (id ? btn('Choose another match','rematchTitle','ghost','search') : '');
    const posterUrl = validImage(title.poster);
    const cast = (meta.credits?.cast || []).slice(0,12).map(person => person.name).filter(Boolean);
    const crews = (meta.credits?.crew || []).filter(person => person.job === 'Director' || person.job === 'Creator').map(person => person.name);
    const facts = [
      ['Release',meta.release_date || meta.first_air_date],['Rating',typeof meta.vote_average === 'number' ? meta.vote_average.toFixed(1) + ' / 10' : ''],
      ['Runtime',meta.runtime > 0 ? meta.runtime + ' min' : ''],['Status',meta.status],
    ].filter(row => row[1]);
    const genres=(meta.genres || []).map(genre=>'<span class="detail-tag">'+e(genre.name)+'</span>').join('');
    const people=[['Starring',cast.join(', ')],['Created by',[...new Set(crews)].join(', ')]].filter(item=>item[1]);
    target.innerHTML = '<div class="detail-overview">' + artworkImage(posterUrl) + '<div><h2>About</h2><p>' +
      e(meta.overview || title.synopsis || 'No synopsis is available.') + '</p><dl class="detail-facts">' +
      facts.map(([name,value])=>'<div><dt>'+e(name)+'</dt><dd>'+e(value)+'</dd></div>').join('')+
      '</dl>'+(genres?'<div class="row detail-genres">'+genres+'</div>':'')+
      people.map(([name,value])=>'<p class="detail-credits"><strong>'+e(name)+'</strong> '+e(value)+'</p>').join('')+'</div></div>' +
      (title.kind === 'tv' && (meta.seasons || []).length ? '<section class="panel pad section"><div class="panel-heading"><h2>Episodes</h2>' +
        '<select id="title-season" aria-label="Season">' + (meta.seasons || []).map(season => '<option value="' + Number(season.season_number) +
          '">' + e(season.name || 'Season ' + season.season_number) + '</option>').join('') + '</select></div><div id="episode-list"></div></section>' : '') +
      ((result.related || []).length ? '<section class="panel pad"><div class="panel-heading"><h2>More like this</h2></div><div class="shelf-track">' +
        result.related.slice(0,16).map(poster).join('') + '</div></section>' : '');
    const season = $('#title-season');
    if (season) {
      const seasons = meta.seasons || [];
      const first = seasons.find(item => Number(item.season_number) > 0) || seasons[0];
      if (first) season.value = String(first.season_number);
      season.onchange = () => loadEpisodes(title,id,Number(season.value));
      loadEpisodes(title,id,Number(season.value));
    }
  }).catch(err => {
    if (target.isConnected) target.innerHTML = '<div class="panel">' + empty('Details unavailable',err.message,'movie') + '</div>';
  });
}
let episodes = [];
async function loadEpisodes(title,id,season) {
  const target = $('#episode-list');
  if (!target) return;
  const run = String(Date.now());
  target.dataset.run = run;
  target.innerHTML = wait('Loading season…');
  try {
    const [rows,files,links] = await Promise.all([api('episodes',{title,season}),id ? api('files',{id}) : [],
      id ? api('episodeLinks') : {}]);
    if (!target.isConnected || target.dataset.run !== run) return;
    episodes = rows.map(row => {
      const number = Number(row.episode_number), key = id + ':' + season + ':' + number;
      const pattern = new RegExp('s0*'+season+'[ ._-]*e0*'+number+'(?!\\d)|'+season+'x0*'+number+'(?!\\d)','i');
      const file = files.find(item => item.path === links[key]) || files.find(item => pattern.test(item.path));
      return {id,number,key,file,files,row};
    });
    const imdb=catalog.detail?.details?.external_ids?.imdb_id;
    target.innerHTML = episodes.map(({row,file,id},ix) => detailsRow('Episode ' + row.episode_number + ' · ' + row.name,
      file ? file.path : row.overview || row.air_date || '',(id ? (file ? btn('Play','playEpisode','primary','play',ix) : '') +
      btn('Link file','linkEpisode','ghost','',ix) : '')+(imdb ? btn('Find torrents','findEpisodeTorrents','ghost','search',
        imdb+':'+season+':'+row.episode_number) : ''))).join('') || '<p class="muted">This season has no listed episodes.</p>';
  } catch (err) { if (target.isConnected && target.dataset.run === run) target.innerHTML = '<p class="semantic-error">' + e(err.message) + '</p>'; }
}
async function beginPlayback(id,files) {
  const uri = await api('play',{id,files});
  dismiss(); navigate('player',{uri,name:job()?.name || 'Droplet player'});
}
function showPlayer(args) {
  top(args.name || 'Droplet player','Torrent playback',backButton());
  const uri = /^http:\/\/127\.0\.0\.1:\d+\/play\/[a-z\d-]+\/$/.test(args.uri || '') ? args.uri : '';
  page(uri ? '<iframe class="detail-media" allowfullscreen title="Droplet media player" src="' + e(uri) + '"></iframe>' :
    '<div class="panel">' + empty('Playback unavailable','Choose a playable file in the torrent.','play') + '</div>');
}
Object.assign(actionHandlers,{
  refreshDiscover:() => showDiscover({refresh:true,preserve:true}),
  catalogFilter:value => { catalog.filter=value; catalog.hero=0; drawDiscoverTabs(); drawHero(); drawDiscoverShelves(); },
  openWatchlist:() => navigate('watchlist',{}),
  openShelf:shelf => navigate(shelf === 'saved' ? 'watchlist' : 'collection',{shelf,page:1}),
  collectionPage:page => navigate('collection',{shelf:ui.current.args.shelf,page:Number(page)},true),
  catalogPage:page => navigate('catalogSearch',{query:ui.current.args.query,page:Number(page)},true),
  openTitle:key => { const title=catalog.known.get(key); if (title) navigate('title',{title}); },
  heroLeft:() => { catalog.hero--; drawHero(); },heroRight:() => { catalog.hero++; drawHero(); },
  railLeft:id => scrollShelf(id,-1),railRight:id => scrollShelf(id,1),
  mediaSettings:() => navigate('settings',{group:'Media'}),
  watchFromHero:async key => { catalog.saved=await api('watch',{title:catalog.known.get(key)}); drawDiscoverShelves(); notice('Watchlist updated'); },
  toggleCurrentWatch:async (_key,control) => {
    const title = ui.current.args.title, key = titleKey(title);
    catalog.saved = await api('watch',{title});
    if (control.isConnected) control.lastChild.textContent = catalog.saved.some(item => titleKey(item)===key) ? 'Remove from watchlist' : 'Save to watchlist';
    notice('Watchlist updated');
  },
  findTitleTorrents:() => {
    const title = ui.current.args.title;
    const imdb=catalog.detail?.details?.external_ids?.imdb_id || '';
    navigate('search',{query:title.name + (title.kind==='movie' && title.year ? ' '+title.year : ''),
      videoId:title.kind==='movie'?imdb:''});
  },
  findEpisodeTorrents:id => {
    const title=ui.current.args.title, parts=id.split(':');
    navigate('search',{query:title.name+' S'+parts[1].padStart(2,'0')+'E'+parts[2].padStart(2,'0'),videoId:id});
  },
  rematchTitle:() => {
    const id=ui.current.args.id, title=ui.current.args.title;
    promptForm('Choose the TMDB title',input('query','Title',title.name),'Find',async values => {
      const matched=await api('match',{id,query:values.query});
      navigate('title',{title:matched,id},true);
    });
  },
  playTrailer:async key => {
    if (!/^[A-Za-z0-9_-]{11}$/.test(key)) return;
    const slot=$('#trailer-slot');
    slot.innerHTML=wait('Opening trailer…');
    const url=await api('trailer',{key});
    if(!slot.isConnected) return;
    if(!/^http:\/\/127\.0\.0\.1:\d+\/trailer\/[A-Za-z0-9_-]{11}$/.test(url)) throw new Error('The trailer player is unavailable');
    slot.innerHTML = '<div class="panel pad trailer-panel" style="margin-top:15px">' +
      '<iframe class="detail-media" src="' + e(url) +
      '" title="Movie trailer" allow="autoplay; encrypted-media; picture-in-picture" allowfullscreen></iframe><div class="actions" style="margin-top:9px">' +
      btn('Open in YouTube','externalTrailer','ghost','play',key) + btn('Close trailer','closeTrailer','ghost','close') + '</div></div>';
    $('#trailer-slot').scrollIntoView({behavior:ui.prefs.motion ? 'smooth' : 'auto',block:'start'});
  },
  externalTrailer:key => api('openTrailer',{key}),
  closeTrailer:() => { $('#trailer-slot').innerHTML=''; },
  playEpisode:index => {
    const position=Number(index), entry=episodes[position];
    if (entry?.file) beginPlayback(entry.id,episodes.slice(position).filter(item => item.file).map(item => item.file.index));
  },
  linkEpisode:index => {
    const entry=episodes[Number(index)];
    if (!entry) return;
    promptForm('Link torrent file','<label>File<select name="path">' + options(entry.files.map(item => item.path),entry.file?.path) +
      '</select></label>','Save',async values => {
      await api('linkEpisode',{key:entry.key,path:values.path});
      loadEpisodes(ui.current.args.title,entry.id,Number($('#title-season').value));
    });
  },
  subtitleDialog:index => {
    const file=transferState.files.find(item => item.index===Number(index));
    if (!file) return;
    promptForm('Find online subtitles',input('query','Title',file.path.replace(/^.*[\\/]/,'').replace(/\.[^.]+$/,'')) +
      input('language','Language','en') + '<label>Provider<select name="provider">' + options(['OpenSubtitles.com','SubDL'],'OpenSubtitles.com') +
      '</select></label>','Search',async values => {
      const subdl=values.provider==='SubDL';
      const result=await api('subtitles',{...values,subdl});
      if (!result.length) { notice('No subtitle matches'); return false; }
      promptForm('Choose a subtitle','<label>Match<select name="subtitle">' + result.map((row,i) =>
        '<option value="' + i + '">' + e(row.label) + '</option>').join('') + '</select></label>','Play',async selected => {
        const uri=await api('playSubtitle',{id:ui.selected,files:[file.index],subtitle:result[Number(selected.subtitle)]});
        navigate('player',{uri,name:file.path});
      });
      return false;
    });
  }
});
function scrollShelf(id,direction) {
  const rail = Array.from(document.querySelectorAll('[data-shelf]')).find(row => row.dataset.shelf===id);
  if (rail) rail.scrollBy({left:direction*Math.max(160,rail.clientWidth*.68),behavior:ui.prefs.motion ? 'smooth' : 'auto'});
}
