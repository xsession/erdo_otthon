/* ErdőOtthon view and filters. The Android bridge owns storage/network access. */
const state={sources:[],listings:[],crimeData:null,nearbyData:null}; let tab='homes',kind='all',shared='',visible=[],mapView=null,mapLayer=null,nearbyLayer=null,crimeLayer=null,crimeMapData=null,mapFitted=false,selectedMapUrl='',miniObserver=null;const miniMaps=[];
const $=id=>document.getElementById(id);
const esc=v=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const huf=v=>Number.isFinite(Number(v))&&v!==null?new Intl.NumberFormat('hu-HU').format(Number(v))+' Ft':'Ár nincs megadva';
const freshness=s=>{if(!s)return false;const t=Date.parse(s);return Number.isFinite(t)&&t<=Date.now()+3600000&&Date.now()-t<=7*86400000};
const mortgage=price=>{const equity=Number($('equity').value);if(!$('equity').value||!Number.isFinite(equity)||equity<0||price==null)return null;const loan=Math.max(0,Number(price)-equity),r=.03/12,n=300;return {loan,payment:Math.round(loan*r/(1-Math.pow(1+r,-n))),eligibleAmount:loan<=50000000}};
const filterIds=['min-area','min-rooms','max-rent','heating','air-conditioning','furnished','storage','terrace','garden-view','include-unknown'];
const defaults={'min-area':'60','min-rooms':'2.5','max-rent':'250000',heating:'all','air-conditioning':'all',furnished:'all',storage:'all',terrace:'all','garden-view':'all','include-unknown':true};
function limit(id){const v=$(id).value.trim();return v===''?null:Math.max(0,Number(v))}
function featureMatch(actual,wanted,unknown){if(wanted==='all')return true;if(actual===null||actual===undefined||actual==='')return unknown;return actual===(wanted==='yes')}
function passesFilters(x,unknown=$('include-unknown').checked){
  for(const [key,id] of [['areaM2','min-area'],['rooms','min-rooms']]){
    const min=limit(id);if(min!==null && (x[key]===null||x[key]===undefined ? !unknown : Number(x[key])<min))return false;
  }
  const max=limit('max-rent');if(x.kind==='rent'&&max!==null&&(x.priceHuf===null||x.priceHuf===undefined?!unknown:Number(x.priceHuf)>max))return false;
  const wanted=$('heating').value;if(wanted!=='all'&&(x.heating==null||x.heating===''? !unknown : x.heating!==wanted))return false;
  return [['airConditioning','air-conditioning'],['furnished','furnished'],['storage','storage'],['terrace','terrace'],['gardenView','garden-view']].every(([key,id])=>featureMatch(x[key],$(id).value,unknown));
}
function status(x){
  const rent=x.kind==='rent',sale=x.kind==='sale';
  const areaMin=limit('min-area'),roomMin=limit('min-rooms'),rentMax=limit('max-rent');
  const basics=x.areaM2!==null&&x.areaM2!==undefined&&(areaMin===null||Number(x.areaM2)>=areaMin)&&x.rooms!==null&&x.rooms!==undefined&&(roomMin===null||Number(x.rooms)>=roomMin);
  const price=rent&&x.priceHuf!==null&&x.priceHuf!==undefined&&(rentMax===null||Number(x.priceHuf)<=rentMax);
  const forest=x.forest&&x.forestWalkMinutes!==null&&Number.isFinite(Number(x.forestWalkMinutes))&&String(x.forestEvidence||'').trim();
  if(rent&&basics&&price&&forest&&freshness(x.activeVerifiedAt)&&passesFilters(x,false))return 'verified';
  if(rent&&rentMax!==null&&x.priceHuf!==null&&x.priceHuf!==undefined&&Number(x.priceHuf)>rentMax)return 'excluded';
  if(areaMin!==null&&x.areaM2!==null&&x.areaM2!==undefined&&Number(x.areaM2)<areaMin)return 'excluded';
  if(roomMin!==null&&x.rooms!==null&&x.rooms!==undefined&&Number(x.rooms)<roomMin)return 'excluded';
  if(!rent&&!sale)return 'review';
  return 'review';
}
function safetyText(x){
  if(x.latitude==null||x.longitude==null)return 'Környéki közbiztonsági adat: a hirdetéshez nincs térképi pont.';
  const scope=x.locationPrecision==='area'?'A megjelölt terület középpontja körül, nem a lakás címén. ':'';
  const s=x.crimeSummary;if(!s)return 'A rendőrségi pontadat jelenleg nem elérhető.';
  if(s.stale)return `A rendőrségi adatsor elavult (utolsó esemény: ${esc(s.last)}); frissítés után lesz értelmezhető környéki jellemzés.`;
  const top=(s.categories||[]).sort((a,b)=>b.count-a.count).slice(0,3).map(a=>`${esc(a.name)}: ${a.count}`).join(' · ');
  return `${scope}Rendőrségi ponttérkép, 1 km-es körzet: ${s.count} nyilvántartott eseménypont (${esc(s.first)}–${esc(s.last)}). ${top?'Leggyakoribb kategóriák: '+top+'.':'A rétegen nincs rögzített pont a körzetben.'} A nyilvántartás tájékoztató jellegű, nem teljes körű, és a darabszám önmagában nem minősíti a személyes biztonságot.`;
}
function crimeChartMarkup(x){
  const s=x.crimeSummary,data=s?.monthly;if(!data?.length)return '';
  const width=360,height=138,left=30,right=8,top=10,bottom=29,plotW=width-left-right,plotH=height-top-bottom,max=Math.max(1,...data.map(d=>Number(d.count)||0));
  const coords=data.map((d,i)=>({x:left+(data.length===1?plotW/2:i*plotW/(data.length-1)),y:top+plotH-(Number(d.count)||0)*plotH/max,d}));
  const grid=[0,.5,1].map(f=>{const y=top+plotH-f*plotH;return `<line class="grid" x1="${left}" y1="${y}" x2="${width-right}" y2="${y}"/><text class="axis-label" x="${left-5}" y="${y+3}" text-anchor="end">${Math.round(max*f)}</text>`}).join('');
  const labelIndexes=[...new Set([0,Math.round((data.length-1)/4),Math.round((data.length-1)/2),Math.round((data.length-1)*3/4),data.length-1])];
  const labels=labelIndexes.map(i=>`<text class="axis-label" x="${coords[i].x}" y="${height-7}" text-anchor="middle">${esc(data[i].label)}</text>`).join('');
  const line=coords.map(p=>`${p.x},${p.y}`).join(' '),points=coords.map(p=>`<circle class="point" cx="${p.x}" cy="${p.y}" r="2.7"><title>${esc(p.d.label)}: ${Number(p.d.count)||0} eseménypont</title></circle>`).join('');
  return `<div class="crime-chart"><div class="crime-chart-heading"><strong>Havi rendőrségi eseménypontok</strong><span>1 km · elmúlt év</span></div><svg viewBox="0 0 ${width} ${height}" role="img" aria-label="Havi rendőrségi eseménypontok az elmúlt évben">${grid}<polyline class="plot" points="${line}"/>${points}${labels}</svg></div>`;
}
function crimeTrendText(s){
  if(!s?.trend)return '';
  const comparison=s.trendComparison?` · ${esc(s.trendComparison)}`:'';
  const percent=s.trendPercent!==null&&s.trendPercent!==undefined?` (${Number(s.trendPercent)>0?'+':''}${Number(s.trendPercent)}%)`:'';
  return `Trend: ${esc(s.trend)}${percent}${comparison}. A trend az utolsó két, egyenként három teljes hónapos időszak összevetése.`;
}
const shopType={supermarket:'szupermarket',convenience:'kisbolt',grocery:'élelmiszerbolt',greengrocer:'zöldséges',bakery:'pékség',butcher:'hentes',mall:'bevásárlóközpont'};
function nearbyText(x,key){
  if(x.latitude==null||x.longitude==null)return 'Nincs térképi pont ehhez a hirdetéshez.';
  const places=x.nearby?.[key];if(!places)return 'A környéki adat nem elérhető.';
  if(!places.length)return key==='transit'?'A BKK-adatban 1 km-en belül nincs megálló.':'Az OSM-adatban 1,2 km-en belül nincs ilyen üzlet.';
  return (x.locationPrecision==='area'?'A terület középpontjától: ':'')+places.slice(0,3).map(p=>`${esc(p.name)} (${key==='transit'?esc(p.detail):esc(shopType[p.detail]||p.detail)}, ${p.distanceM} m)`).join(' · ')+'. Távolság légvonalban.';
}
function trustMarkup(x){
  const t=x.trust;if(!t)return '';
  const head={ok:'Nincs figyelmeztető jel',caution:'Óvatosság javasolt',warning:'Figyelmeztető jelek',unchecked:'Az adatlap nem volt ellenőrizhető'}[t.level]||'';
  const who={agency:'Ingatlaniroda / cég',private:'Magánszemély',unknown:'Nem derül ki'}[t.advertiserType]||'Nem derül ki';
  const items=(t.signals||[]).map(s=>`<li class="trust-${esc(s.level)}">${esc(s.text)}</li>`).join('');
  const photos=t.photosChecked?`${t.photosChecked} fotó ellenőrizve${t.perceptualHash?'':' (csak pontos egyezés)'}`:'fotó nem volt ellenőrizhető';
  return `<div class="trust trust-level-${esc(t.level)}"><strong>Hirdető és fotók · ${esc(head)}</strong><p>Hirdető: ${esc(who)}${t.agencyName?' · '+esc(t.agencyName):''}${t.advertiserListings>1?` · ${esc(t.advertiserListings)} hirdetése van a gyűjtésben`:''} · ${esc(photos)}</p>${items?`<ul>${items}</ul>`:''}<small>Jelzések, nem bizonyítékok. Azt, hogy egy fotó mennyire AI-val készült vagy módosított, nem lehet megbízhatóan kimutatni: csak a fájlban jelölt AI-eredetet, szerkesztőprogramot és a más hirdetésekben is felbukkanó fotókat jelezzük. Megtekintés előtt ne utalj pénzt.</small></div>`;
}
function hasPlace(x){return x.latitude!=null&&x.longitude!=null&&Number.isFinite(Number(x.latitude))&&Number.isFinite(Number(x.longitude))&&Number(x.latitude)>=47.15&&Number(x.latitude)<=47.85&&Number(x.longitude)>=18.6&&Number(x.longitude)<=19.75}
function miniMapMarkup(x,pane){
  if(!hasPlace(x))return `<div class="mini-unlocated">A hirdetésből nem találtunk használható térképi helyadatot. Kerület, település vagy utca sem volt kiolvasható a hirdetésből.</div>`;
  const key=`${pane}-${state.listings.indexOf(x)}`;
  const incident=x.crimeSummary&&!x.crimeSummary.stale?` · rendőrségi pontok 1 km: ${Number(x.crimeSummary.count)||0}`:'';
  return `<section class="mini-maps" aria-label="Hirdetés helye két léptékben"><div class="mini-map-block"><strong>Közeli környék</strong><div class="mini-map" id="mini-local-${key}" data-mini-url="${esc(x.url)}" data-mini-scale="local" role="img" aria-label="${esc(x.locationLabel||'Megjelölt hely')} közeli térképe"></div><small><span class="mini-key transit">●</span> megálló · <span class="mini-key shopping">●</span> üzlet · kör: 1 km${incident}</small></div><div class="mini-map-block"><strong>Hol van Budapesten?</strong><div class="mini-map" id="mini-city-${key}" data-mini-url="${esc(x.url)}" data-mini-scale="city" role="img" aria-label="${esc(x.locationLabel||'Megjelölt hely')} Budapest térképén"></div><small>${x.locationPrecision==='area'?'Szaggatott terület: a környék becsült kiterjedése':x.locationPrecision==='street'?'Pont: az utca becsült helye, a házszám nem ismert':'Pont: a hirdetés térképi helye'}</small></div><div class="mini-map-caption">${esc(x.locationLabel||'A hirdetésben jelölt térképi pont')}${x.locationPrecision==='area'?' · A lakás pontos helye nem ismert.':''}</div></section>`;
}
function releaseMiniMaps(){if(miniObserver){miniObserver.disconnect();miniObserver=null}for(const map of miniMaps)map.remove();miniMaps.length=0;document.querySelectorAll('.mini-map[data-loaded]').forEach(el=>delete el.dataset.loaded)}
function miniBounds(x){const b=(x.locationBounds||'').split(',').map(Number);return b.length===4&&b.every(Number.isFinite)&&b[0]<b[2]&&b[1]<b[3]?[[b[0],b[1]],[b[2],b[3]]]:null}
function drawMiniMap(el){
  if(!window.L||el.dataset.loaded)return;
  const x=state.listings.find(item=>item.url===el.dataset.miniUrl);if(!x||!hasPlace(x))return;
  el.dataset.loaded='yes';const center=[Number(x.latitude),Number(x.longitude)],city=el.dataset.miniScale==='city',bounds=miniBounds(x);
  const map=L.map(el,{zoomControl:!city,scrollWheelZoom:false,dragging:true,touchZoom:true,attributionControl:true});miniMaps.push(map);
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:18,attribution:'© OpenStreetMap contributors'}).addTo(map);
  if(city)map.fitBounds([[47.32,18.86],[47.64,19.31]],{padding:[8,8]});
  else if(bounds)map.fitBounds(bounds,{padding:[18,18],maxZoom:14});
  else map.setView(center,14);
  if(bounds)L.rectangle(bounds,{color:'#1d6b4b',weight:2,dashArray:'5,4',fillOpacity:.12}).addTo(map);
  L.circleMarker(center,{radius:city?8:7,color:'#fff',weight:2,fillColor:'#146344',fillOpacity:1}).addTo(map).bindPopup(esc(x.locationLabel||'Hirdetés térképi helye'));
  if(!city){
    L.circle(center,{radius:1000,color:'#557c72',weight:1,fillOpacity:.025,interactive:false}).addTo(map);
    for(const [type,color] of [['transit','#3975b5'],['shopping','#dc8443']])for(const place of x.nearby?.[type]||[]){
      if(!Number.isFinite(Number(place.latitude))||!Number.isFinite(Number(place.longitude)))continue;
      L.circleMarker([Number(place.latitude),Number(place.longitude)],{radius:5,color:'#fff',weight:1.5,fillColor:color,fillOpacity:1}).addTo(map)
        .bindPopup(`${esc(place.name)}<br>${esc(type==='transit'?place.detail:shopType[place.detail]||place.detail)} · ${Number(place.distanceM)} m a ${x.locationPrecision==='area'?'környék középpontjától':'térképi ponttól'}`);
    }
  }
  requestAnimationFrame(()=>map.invalidateSize());
}
function observeMiniMaps(){
  if(tab!=='homes'&&tab!=='saved')return;
  const elements=document.querySelectorAll(`#${tab} .mini-map`);
  if('IntersectionObserver' in window){miniObserver=new IntersectionObserver(entries=>{for(const entry of entries)if(entry.isIntersecting){drawMiniMap(entry.target);miniObserver.unobserve(entry.target)}},{rootMargin:'160px'});elements.forEach(el=>miniObserver.observe(el));}
  else elements.forEach(drawMiniMap);
}
function card(x,pane){
  const s=status(x),source=state.sources.find(a=>a.id===x.sourceId)?.name||'Forrás';
  const badge=s==='verified'?`<span class="badge">Igazolt feltételek</span>`:s==='excluded'?`<span class="badge review">Nem felel meg</span>`:`<span class="badge review">Tisztázandó</span>`;
  const forest=x.forest?esc(x.forest)+(x.forestWalkMinutes!==null&&x.forestEvidence?` · ${esc(x.forestWalkMinutes)} perc gyalog`:' · gyalogtáv ellenőrizendő'):'Erdőközelség nem igazolt';
  const m=x.kind==='sale'?mortgage(x.priceHuf):null;
  const financing=m?`<p>Tájékoztató törlesztő: <b>${huf(m.payment)}/hó</b> · hiteligény ${huf(m.loan)} · ${m.eligibleAmount&&m.payment<=250000?'belefér a számított havi keretbe':'a megadott hitelkereten vagy havi kereten kívül'}. Jogosultság és egyéb költségek külön.</p>`:'';
  const heating={gas:'Gáz',district:'Távfűtés',electric:'Elektromos',heatpump:'Hőszivattyú',other:'Egyéb'}[x.heating]||'Nem ismert';
  const featureText=[`Fűtés: ${heating}`,...[['Klíma','airConditioning'],['Bútorozott','furnished'],['Tároló','storage'],['Terasz / erkély','terrace'],['Kertre néző','gardenView']].map(([label,key])=>`${label}: ${x[key]===true?'igen':x[key]===false?'nem':'nem ismert'}`)].join(' · ');
  const sCrime=x.crimeSummary;
  const safety=`<div class="safety"><strong>Környék · Rendőrségi adatok az elmúlt 365 napból</strong><p>${safetyText(x)}</p>${crimeChartMarkup(x)}${sCrime?`<p class="crime-trend">${crimeTrendText(sCrime)}${sCrime.stale?` Az adatbázis legfrissebb pontja: ${esc(sCrime.last)}.`:''}</p>`:''}${x.locationLabel?`<small>${esc(x.locationLabel)} · </small>`:''}${hasPlace(x)?`<button class="crime-map-button" data-crime-map="${esc(x.url)}">Rendőrségi eseménypontok térképen</button>`:'<p>Nincs megjeleníthető rendőrségi térkép, mert a hirdetéshez még nincs helyadat.</p>'}</div>`;
  const hideAction=pane==='ignored'?`<button data-restore-listing="${esc(x.url)}">Vissza a találatokhoz</button>`:`<button data-ignore-listing="${esc(x.url)}">Nem érdekel</button>`;
  return `<article class="card"><div class="card-top"><div><h3>${esc(x.title||'Hirdetés')}</h3><div class="meta">${esc(x.district||'Budapest')} · ${x.kind==='sale'?'Eladó':x.kind==='rent'?'Kiadó':'Típus nélkül'} · ${esc(source)}</div></div><div class="price">${huf(x.priceHuf)}${x.kind==='rent'?'<small style="font-size:10px;font-weight:400">/hó</small>':''}</div></div><div class="meta">${x.areaM2!=null?esc(x.areaM2)+' m²':'Méret ?'} · ${x.rooms!=null?esc(x.rooms)+' szoba':'Szobák ?'} · ${forest}</div><div class="features">${esc(featureText)}</div>${badge}${financing}<p>${esc((x.description||'').slice(0,250))}${x.activeVerifiedAt?`\nAktív státusz forrás szerint: ${esc(x.activeVerifiedAt)}`:'\nAktív státusz nincs igazolva'}</p>${miniMapMarkup(x,pane)}<div class="nearby"><strong>Közösségi közlekedés</strong><p>${nearbyText(x,'transit')}</p><strong>Bevásárlás</strong><p>${nearbyText(x,'shopping')}</p><small>BKK GTFS: ${esc(state.nearbyData?.transitSource||'nem elérhető')} · OSM üzletek: ${esc(state.nearbyData?.shoppingRetrieved||'nem elérhető')}${state.nearbyData?.transitValidTo&&Date.now()>Date.parse(state.nearbyData.transitValidTo)?' · A menetrendi adat érvényessége lejárt.':''}</small><div><button data-open="https://go.bkk.hu/">BKK útvonaltervező ↗</button> · <button data-open="https://www.openstreetmap.org/">OpenStreetMap ↗</button></div></div>${safety}${trustMarkup(x)}<div class="card-actions"><button data-open="${esc(x.url)}">Adatlap ↗</button>${hasPlace(x)?`<button data-map="${esc(x.url)}">Környék térképe</button>`:''}<button data-save="${esc(x.url)}">${x.saved?'★ Mentve':'☆ Mentés'}</button>${hideAction}</div></article>`;
}
function render(){
  const activeListings=state.listings.filter(x=>!x.ignored),ignoredListings=state.listings.filter(x=>x.ignored);
  $('total').textContent=activeListings.length;
  $('matches').textContent=activeListings.filter(x=>status(x)==='verified').length;
  $('review').textContent=activeListings.filter(x=>status(x)==='review').length;
  const q=$('query').value.toLocaleLowerCase('hu'),mode=$('mode').value;
  const selectedGroup=$('group-filter').value;
  const list=activeListings.filter(x=>(selectedGroup==='all'||x.sourceId===Number(selectedGroup))&&(kind==='all'||kind===x.kind)&&(mode==='all'||status(x)===mode)&&passesFilters(x)&&[x.title,x.district,x.forest,x.description].some(y=>String(y||'').toLocaleLowerCase('hu').includes(q)));visible=list;
  const activeFilters=filterIds.filter(id=>$(id).type==='checkbox'?$(id).checked!==defaults[id]:$(id).value!==defaults[id]).length;
  $('visible-count').textContent=`${list.length} hirdetés látható${!list.length&&activeListings.length?` · ${activeListings.length} aktív találat van, a keresés vagy a szűrők elrejtik`:''}`;
  $('filter-count').textContent=`· ${activeFilters} módosított feltétel`;
  releaseMiniMaps();
  const sourceProgress=state.sources.filter(x=>x.enabled&&x.type!=='manual'&&x.type!=='facebook').map(x=>`<div><strong>${esc(x.name)}</strong>: ${esc(x.status||'Még nem frissült')}${x.lastSync?' · '+new Date(x.lastSync).toLocaleString('hu-HU'):''}</div>`).join('');
  $('cards').innerHTML=list.length?list.map(x=>card(x,'homes')).join(''):activeListings.length?`<div class="empty">${activeListings.length} aktív hirdetés összegyűjtve, de a jelenlegi keresés és szűrők mindet elrejtik.<br><button type="button" data-clear-search>Összes aktív találat megjelenítése</button></div>`:ignoredListings.length?`<div class="empty">Minden eddigi hirdetést elrejtettél. Az új találatok ide kerülnek; a rejtetteket a Mentettek fülön tudod visszaállítani.</div>`:`<div class="empty">Még nincs összegyűjtött hirdetés.<br><button type="button" data-refresh-now>Források frissítése</button>${sourceProgress?`<div class="empty-source-status"><strong>Forrásállapot</strong>${sourceProgress}</div>`:''}</div>`;
  const saved=activeListings.filter(x=>x.saved);$('saved-cards').innerHTML=saved.length?saved.map(x=>card(x,'saved')).join(''):'<div class="empty">Nincs mentett hirdetés.</div>';
  $('ignored-count').textContent=`· ${ignoredListings.length}`;$('ignored-cards').innerHTML=ignoredListings.length?ignoredListings.map(x=>card(x,'ignored')).join(''):'<div class="empty">Nincs elrejtett hirdetés.</div>';
  $('source-list').innerHTML=state.sources.filter(x=>x.type!=='manual'&&x.type!=='facebook').map(x=>`<div class="source"><input type="checkbox" data-enabled="${x.id}" ${x.enabled?'checked':''} aria-label="${esc(x.name)} engedélyezése"><div class="source-main"><strong>${esc(x.name)}</strong><small>${esc(x.url)}</small><span class="status">${esc(x.status||'Még nem frissült')}${x.lastSync?' · '+new Date(x.lastSync).toLocaleString('hu-HU'):''}</span></div>${['koltozzbe','portal'].includes(x.type)?'':`<button data-remove="${x.id}" aria-label="Forrás törlése">×</button>`}</div>`).join('')||'<div class="empty">Nincs automatikus adatfolyam.</div>';
  const groups=state.sources.filter(x=>x.type==='facebook');
  const groupFilter=$('group-filter').value;
  $('group-filter').innerHTML='<option value="all">Minden forrás</option>'+groups.map(x=>`<option value="${x.id}">${esc(x.name)}</option>`).join('');
  $('group-filter').value=groups.some(x=>String(x.id)===groupFilter)?groupFilter:'all';
  $('group-list').innerHTML=groups.length?groups.map(x=>`<div class="source"><div class="source-main"><strong>${esc(x.name)}</strong><small>${esc(x.url)}</small><span class="status">${activeListings.filter(a=>a.sourceId===x.id).length} aktív importált hirdetés · kézi figyelés</span></div><button class="group-open" data-open="${esc(x.url)}" aria-label="${esc(x.name)} megnyitása">Megnyitás ↗</button><button data-remove="${x.id}" aria-label="${esc(x.name)} törlése">×</button></div>`).join(''):'<div class="empty">Még nincs hozzáadott Facebook-csoport.</div>';
  const selection=$('manual-group').value;
  $('manual-group').innerHTML='<option value="">Saját import (nem csoportból)</option>'+groups.map(x=>`<option value="${x.id}">${esc(x.name)}</option>`).join('');
  $('manual-group').value=groups.some(x=>String(x.id)===selection)?selection:'';
  if(tab==='map')renderMap();else observeMiniMaps();
}
window.receiveState=function(next){state.sources=next.sources||[];state.listings=next.listings||[];state.crimeData=next.crimeData||null;state.nearbyData=next.nearbyData||null;render()};
function showNearbyOnMap(x){
  if(!nearbyLayer)return;nearbyLayer.clearLayers();if(!x||x.latitude==null)return;
  L.circle([Number(x.latitude),Number(x.longitude)],{radius:1000,color:'#557c72',weight:1,fillOpacity:.035,interactive:false}).addTo(nearbyLayer);
  for(const [key,color] of [['transit','#3975b5'],['shopping','#dc8443']])for(const p of (x.nearby?.[key]||[])) {
    L.circleMarker([Number(p.latitude),Number(p.longitude)],{radius:6,color:'#fff',weight:2,fillColor:color,fillOpacity:1}).addTo(nearbyLayer)
      .bindPopup(`<strong>${esc(p.name)}</strong><br>${esc(key==='transit'?p.detail:shopType[p.detail]||p.detail)}<br>${p.distanceM} m légvonalban`);
  }
}
function showCrimeEventsOnMap(data,focus=false){
  if(!crimeLayer||!data?.available)return;
  crimeLayer.clearLayers();
  const center=[Number(data.latitude),Number(data.longitude)];
  const radius=L.circle(center,{radius:1000,color:'#b74343',weight:1.5,dashArray:'5,5',fillColor:'#c95656',fillOpacity:.055,interactive:false}).addTo(crimeLayer);
  for(const event of data.events||[]){
    const marker=L.circleMarker([Number(event.latitude),Number(event.longitude)],{radius:5,color:'#fff',weight:1.25,fillColor:'#c53f3f',fillOpacity:.92}).addTo(crimeLayer);
    marker.bindPopup(`<strong>${esc(event.category)}</strong><br>${esc(event.date)}`);
  }
  if(focus){mapView.fitBounds(radius.getBounds(),{padding:[28,28],maxZoom:15});mapFitted=true;}
  const shown=Number(data.plotted)||0,total=Number(data.count)||0;
  $('map-count').textContent=`${shown} piros rendőrségi eseménypont a hirdetés körüli 1 km-es körzetben · adatok: ${esc(data.first)}–${esc(data.last)}${data.truncated?` · a térképen a ${shown} legfrissebb látható`:''}`;
  $('map-unlocated').innerHTML=`<div class="empty">Piros pont = esemény helye · kör = 1 km-es körzet. ${total} rögzített pontból ${shown} látható. Az adatok közelítő helyek és nem teljes körű nyilvántartások.</div>`;
}
function renderMap(){
  if(!window.L){$('map-count').textContent='A térképkönyvtár nem töltődött be.';return}
  if(!mapView){mapView=L.map('map-canvas',{zoomControl:true}).setView([47.4979,19.0402],11);
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:18,attribution:'© OpenStreetMap contributors'}).addTo(mapView);
    mapLayer=L.layerGroup().addTo(mapView);nearbyLayer=L.layerGroup().addTo(mapView);crimeLayer=L.layerGroup().addTo(mapView);
  }
  mapView.invalidateSize(true);mapLayer.clearLayers();const located=visible.filter(x=>Number.isFinite(Number(x.latitude))&&Number.isFinite(Number(x.longitude))&&x.latitude!=null&&x.longitude!=null);
  for(const x of located){
    const bounds=(x.locationBounds||'').split(',').map(Number);
    if(x.locationPrecision==='area'&&bounds.length===4&&bounds.every(Number.isFinite))
      L.rectangle([[bounds[0],bounds[1]],[bounds[2],bounds[3]]],{color:x.kind==='sale'?'#bd8334':'#278b59',weight:2,dashArray:'6,5',fillOpacity:.075}).addTo(mapLayer);
    const marker=L.circleMarker([Number(x.latitude),Number(x.longitude)],{radius:x.locationPrecision==='area'?6:9,color:'#0d2824',weight:2,fillColor:x.kind==='sale'?'#e4a64e':'#46aa70',fillOpacity:.95}).addTo(mapLayer);
    marker.bindPopup(`<strong>${esc(x.title||'Hirdetés')}</strong><br>${esc(x.district||'Budapest')} · ${huf(x.priceHuf)}<br><small>Hely: ${esc(x.locationLabel||'megadott térképi pont')}</small><br><button data-open="${esc(x.url)}">Adatlap ↗</button>`);
    marker.on('click',()=>{selectedMapUrl=x.url;showNearbyOnMap(x)});
  }
  showNearbyOnMap(located.find(x=>x.url===selectedMapUrl));
  const selected=located.find(x=>x.url===selectedMapUrl);
  if(crimeMapData&&selected&&crimeMapData.url===selectedMapUrl)showCrimeEventsOnMap(crimeMapData);
  else {if(crimeLayer)crimeLayer.clearLayers();if(crimeMapData&&!selected){crimeMapData=null;selectedMapUrl='';}}
  if(located.length&&!mapFitted){const all=L.latLngBounds(located.map(x=>[Number(x.latitude),Number(x.longitude)]));for(const x of located){const b=(x.locationBounds||'').split(',').map(Number);if(b.length===4&&b.every(Number.is)){all.extend([b[0],b[1]]);all.extend([b[2],b[3]])}}mapView.fitBounds(all,{padding:[22,22],maxZoom:13});mapFitted=true}
  if(!crimeMapData||crimeMapData.url!==selectedMapUrl){$('map-count').textContent=`${located.length} térképen elhelyezett hirdetés (szaggatott terület: közelítő környék) · ${visible.length-located.length} térképi pont nélkül · zöld: kiadó, sárga: eladó · kiválasztva kék: megálló, narancs: üzlet`;
    $('map-unlocated').innerHTML=visible.length-located.length?`<div class="empty">${visible.length-located.length} találathoz nincs térképi pont. Ezek a Találatok fülön láthatók.</div>`:'';}
}
window.NativeEvent=function(name,value){if(name==='busy'||name==='error'){const box=$('refresh-state');box.textContent=value;box.classList.remove('hidden');return}if(name==='crimeMap'){
  let data;try{data=JSON.parse(value)}catch(e){toast('Nem sikerült beolvasni a rendőrségi térképadatot.');return}
  if(!data.available){toast(data.message||'Ehhez a hirdetéshez nincs rendőrségi térképadat.');return}
  crimeMapData=data;selectedMapUrl=data.url;document.querySelector('.tabs button[data-tab="map"]').click();
  requestAnimationFrame(()=>{if(mapView){mapView.invalidateSize(true);showCrimeEventsOnMap(crimeMapData,true)}});
  toast(`${Number(data.plotted)||0} rendőrségi eseménypont betöltve a térképre.`);return;
}if(name==='sharedDescription'){if($('manual-dialog').open)$('manual-form').elements.description.value=value;return}if(name==='sharedUrl'){
  shared=value;
  try{const u=new URL(value);if(/^(www\.|m\.|web\.)?facebook\.com$/i.test(u.hostname)&&/^\/groups\/[A-Za-z0-9._-]+\/?$/.test(u.pathname)){
    $('group-dialog').showModal();$('group-form').elements.url.value=value;return;
  }}catch(e){}
  $('manual-dialog').showModal();$('manual-form').elements.url.value=value;
  let group;try{const u=new URL(value);if(/^(www\.|m\.|web\.)?facebook\.com$/i.test(u.hostname))group=state.sources.find(x=>x.type==='facebook'&&u.pathname.startsWith(new URL(x.url).pathname+'/'))}catch(e){}
  $('manual-group').value=group?String(group.id):'';
}else toast(value)};
function toast(t){const el=$('toast');el.textContent=t;el.classList.add('show');clearTimeout(toast.timer);toast.timer=setTimeout(()=>el.classList.remove('show'),3500)}
function useNative(name,...args){if(window.Native&&typeof Native[name]==='function')Native[name](...args);else toast('Android alkalmazásban használható funkció')}
document.querySelectorAll('.tabs button').forEach(b=>b.onclick=()=>{tab=b.dataset.tab;document.querySelectorAll('.tabs button').forEach(e=>e.classList.toggle('selected',e===b));document.querySelectorAll('.tab').forEach(e=>e.classList.toggle('hidden',e.id!==tab));if(tab==='map'){requestAnimationFrame(()=>{renderMap();requestAnimationFrame(()=>mapView?.invalidateSize(true))})}else{releaseMiniMaps();observeMiniMaps()}});
document.querySelectorAll('.chips button').forEach(b=>b.onclick=()=>{kind=b.dataset.kind;document.querySelectorAll('.chips button').forEach(e=>e.classList.toggle('active',e===b));render()});
$('query').oninput=render;$('mode').onchange=render;$('group-filter').onchange=render;
try{const saved=JSON.parse(localStorage.getItem('housing-filters')||'{}');for(const id of filterIds){if(saved[id]===undefined)continue;if($(id).type==='checkbox')$(id).checked=saved[id]===true;else if($(id).tagName==='SELECT'?[...$(id).options].some(o=>o.value===saved[id]):/^\d*(?:\.\d*)?$/.test(String(saved[id])))$(id).value=saved[id]}}catch(e){}
function saveFilters(){try{localStorage.setItem('housing-filters',JSON.stringify(Object.fromEntries(filterIds.map(id=>[id,$(id).type==='checkbox'?$(id).checked:$(id).value]))))}catch(e){}render()}
for(const id of filterIds)$(id).addEventListener($(id).tagName==='INPUT'&&$(id).type==='number'?'input':'change',saveFilters);
$('reset-filters').onclick=()=>{for(const id of filterIds){if($(id).type==='checkbox')$(id).checked=defaults[id];else $(id).value=defaults[id]}saveFilters()};
try{$('equity').value=localStorage.getItem('equity')||''}catch(e){$('equity').value=''}
$('equity').oninput=()=>{try{localStorage.setItem('equity',$('equity').value)}catch(e){}render()};$('refresh').onclick=()=>useNative('refresh');
$('theme-toggle').onclick=()=>{const next=document.documentElement.dataset.theme==='dark'?'light':'dark';applyTheme(next);try{localStorage.setItem('foresthome-theme',next)}catch(e){}};
function applyTheme(theme){const dark=theme==='dark';document.documentElement.dataset.theme=dark?'dark':'light';$('theme-toggle').textContent=dark?'☀':'☾';$('theme-toggle').setAttribute('aria-label',dark?'Világos téma bekapcsolása':'Sötét téma bekapcsolása');$('theme-toggle').title=dark?'Világos téma':'Sötét téma'}
try{const theme=localStorage.getItem('foresthome-theme');applyTheme(theme==='dark'?'dark':'light')}catch(e){applyTheme('light')}
$('show-source').onclick=()=>$('source-dialog').showModal();$('show-group').onclick=()=>$('group-dialog').showModal();$('show-manual').onclick=()=>$('manual-dialog').showModal();
document.querySelectorAll('.cancel').forEach(b=>b.onclick=()=>b.closest('dialog').close());
function formData(form){return Object.fromEntries(new FormData(form))}
$('source-form').onsubmit=e=>{e.preventDefault();const f=e.target;useNative('addSource',JSON.stringify(formData(f)));f.closest('dialog').close();f.reset()};
$('group-form').onsubmit=e=>{e.preventDefault();const f=e.target,o=formData(f);try{const u=new URL(o.url);if(u.protocol!=='https:'||!/^(www\.|m\.|web\.)?facebook\.com$/i.test(u.hostname)||!/^\/groups\/[A-Za-z0-9._-]+\/?$/.test(u.pathname))throw new Error('Közvetlen HTTPS Facebook-csoportlink szükséges (facebook.com/groups/…)');}catch(error){toast(error.message||'Érvénytelen csoportlink');return}useNative('addFacebookGroup',JSON.stringify(o));f.closest('dialog').close();f.reset()};
$('manual-form').onsubmit=e=>{e.preventDefault();const f=e.target,o=formData(f);for(const key of ['priceHuf','areaM2','rooms','forestWalkMinutes','latitude','longitude'])o[key]=o[key]===''?null:Number(o[key]);for(const key of ['airConditioning','furnished','storage','terrace','gardenView'])o[key]=o[key]===''?null:o[key]==='true';if(o.latitude!=null&&o.longitude!=null){o.locationLabel='Felhasználó által megadott közelítő pont';o.locationPrecision='point'}o.title=o.title||'Importált hirdetés';o.activeVerifiedAt='';useNative('addManual',JSON.stringify(o));f.closest('dialog').close();f.reset()};
document.body.addEventListener('click',e=>{const b=e.target.closest('button');if(!b)return;if(b.dataset.ignoreListing){useNative('ignoreListing',b.dataset.ignoreListing);return}if(b.dataset.restoreListing){useNative('restoreListing',b.dataset.restoreListing);return}if(b.dataset.crimeMap){selectedMapUrl=b.dataset.crimeMap;useNative('crimeMap',selectedMapUrl);return}if(b.dataset.open)useNative('open',b.dataset.open);if(b.dataset.map){selectedMapUrl=b.dataset.map;document.querySelector('.tabs button[data-tab="map"]').click();const x=state.listings.find(a=>a.url===b.dataset.map);if(x&&mapView){const b=(x.locationBounds||'').split(',').map(Number);if(x.locationPrecision==='area'&&b.length===4&&b.every(Number.isFinite))mapView.fitBounds([[b[0],b[1]],[b[2],b[3]]],{padding:[25,25],maxZoom:14});else mapView.setView([Number(x.latitude),Number(x.longitude)],15);showNearbyOnMap(x)}}if(b.dataset.refreshNow!==undefined){useNative('refresh');return}if(b.dataset.clearSearch!==undefined){$('query').value='';$('mode').value='all';kind='all';document.querySelectorAll('.chips button').forEach(e=>e.classList.toggle('active',e.dataset.kind==='all'));$('group-filter').value='all';for(const id of filterIds){if($(id).type==='checkbox')$(id).checked=defaults[id];else $(id).value=defaults[id]}saveFilters();return}if(b.dataset.refreshLocation)useNative('refreshLocation',b.dataset.refreshLocation);if(b.dataset.save)useNative('toggleSaved',b.dataset.save);if(b.dataset.remove&&confirm('Töröljük ezt a forrást és a hozzá tartozó hirdetéseket?'))useNative('removeSource',Number(b.dataset.remove));if(b.dataset.portal)useNative('open',b.dataset.portal)});
document.body.addEventListener('change',e=>{if(e.target.dataset.enabled)useNative('setEnabled',Number(e.target.dataset.enabled),e.target.checked)});
const portals=[
 ['ingatlan.com','Lakás és ház','https://ingatlan.com/budapest/kiado'],
 ['Költözzbe','Kiadó Budapesten','https://koltozzbe.hu/kiado-ingatlan-budapest'],
 ['Zenga','Kiadó ingatlan','https://www.zenga.hu/budapest+kiado+ingatlan'],
 ['Jófogás','Ingatlan','https://ingatlan.jofogas.hu/budapest/ingatlan?q=kiado'],
 ['megveszLAK','Kiadó lakás','https://megveszlak.hu/kiado-lakas-budapest'],
 ['Albérlet.hu','Budapest','https://www.alberlet.hu/kiado_alberlet/budapest'],
 ['Otthontérkép','Keresés','https://otthonterkep.hu/kiado+ingatlan/budapest'],
 ['Ingatlanok.hu','Kiadó lakás','https://ingatlanok.hu/kiado/lakas/budapest'],
 ['Facebook','Marketplace / csoportok','https://www.facebook.com/marketplace/budapest/propertyrentals/']
];
$('portals').innerHTML=portals.map(p=>`<button class="portal" data-portal="${esc(p[2])}">${esc(p[0])}<span>${esc(p[1])} ↗</span></button>`).join('');
const facebookGroups=[
 'Budapest albérlet 2026 kiadó lakások',
 'kiadó albérletek',
 'albérlet budapest',
 'budapesti albérletek (lakások) 250.000 Ft alatt',
 'kiadó lakások budapesten',
 'albérlet budapest - megfizethető áron',
 'olcsó albérlet kiadó',
 'Budapesti albérlet',
 'kiadó albérletek budapesten most',
 'albérlet budapest tulajdonostól',
 'albérlet kedvező áron',
 'kiadó albérlet (vecsés, gyál, üllő, gyömrő) monor',
 '17.kerület eladó - kiadó ingatlanok',
 'albérlet a XVII. kerületben és környékén',
 'albérlet vecsés, gyál környéke'
];
$('facebook-groups').innerHTML=facebookGroups.map(name=>`<button class="portal" data-portal="https://www.facebook.com/search/groups/?q=${encodeURIComponent(name)}">${esc(name)}<span>Csoport keresése Facebookon ↗</span></button>`).join('');
if($('fb-import')&&window.Native&&Native.importFacebookPosts){$('fb-import').classList.remove('hidden');fetch('fb-collector.js').then(r=>r.ok?r.text():Promise.reject()).then(code=>{$('fb-bookmarklet').href='javascript:'+encodeURIComponent(code.replace(/^\/\*[\s\S]*?\*\/\s*/,''))}).catch(()=>{$('fb-bookmarklet').textContent='A gyűjtő nem tölthető be'});$('fb-bookmarklet').onclick=e=>{e.preventDefault();toast('Húzd a linket a könyvjelzősávra, majd a Facebook-csoport oldalán kattints rá.')};$('fb-import-form').onsubmit=e=>{e.preventDefault();const t=$('fb-import-text').value.trim();if(!t){toast('Illeszd be a gyűjtő által másolt szöveget.');return}try{JSON.parse(t)}catch(err){toast('Ez nem az FB-gyűjtő által másolt adat.');return}Native.importFacebookPosts(t);$('fb-import-text').value=''}}
if(window.Native)Native.ready();else render();
