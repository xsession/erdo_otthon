const fs=require('node:fs');
const vm=require('node:vm');
const assert=require('node:assert/strict');
const path=require('node:path');
const source=fs.readFileSync(path.join(__dirname,'../app/src/main/assets/app.js'),'utf8');
const logic=source.slice(0,source.indexOf('function card('));
const controls={
  'min-area':{value:'60'},'min-rooms':{value:'2.5'},'max-rent':{value:'250000'},
  heating:{value:'all'},'air-conditioning':{value:'all'},furnished:{value:'all'},storage:{value:'all'},terrace:{value:'all'},'garden-view':{value:'all'},
  'include-unknown':{checked:true},equity:{value:''}
};
const context={document:{getElementById:id=>controls[id]||{value:''}},Intl,Date,Number,String};
vm.createContext(context);vm.runInContext(logic,context);
const now=new Date().toISOString();
const base={kind:'rent',priceHuf:240000,areaM2:83,rooms:3,forest:'Farkas-erdő',forestWalkMinutes:8,forestEvidence:'Exact address to forest entrance',activeVerifiedAt:now};
const cases=[
  [base,'verified'],
  [{...base,forestEvidence:''},'review'],
  [{...base,activeVerifiedAt:'2026-01-01T00:00:00Z'},'review'],
  [{...base,areaM2:59},'excluded'],
  [{...base,priceHuf:260000},'excluded'],
  [{...base,kind:'sale',priceHuf:72000000},'review']
];
for(const [item,want] of cases) assert.equal(vm.runInContext('status('+JSON.stringify(item)+')',context),want);
const accept=item=>vm.runInContext('passesFilters('+JSON.stringify(item)+')',context);
assert.equal(accept(base),true);
controls['min-area'].value='90';assert.equal(accept(base),false);
controls['min-area'].value='60';controls.heating.value='gas';
assert.equal(accept({...base,heating:'gas'}),true);
assert.equal(accept({...base,heating:'district'}),false);
assert.equal(accept(base),true); // Unknown is visible while that option is enabled.
controls['include-unknown'].checked=false;assert.equal(accept(base),false);
controls.heating.value='all';controls.terrace.value='no';
assert.equal(accept({...base,terrace:false}),true);
assert.equal(accept({...base,terrace:true}),false);
controls.terrace.value='all';controls['max-rent'].value='230000';assert.equal(accept(base),false);
const safety=item=>vm.runInContext('safetyText('+JSON.stringify(item)+')',context);
assert.match(safety({latitude:null,longitude:null}),/nincs térképi pont/);
assert.match(safety({latitude:47.5,longitude:19.1,crimeSummary:{stale:true,last:'2026.01.01'}}),/elavult/);
assert.match(safety({latitude:47.5,longitude:19.1,crimeSummary:{count:4,first:'2025.11.17',last:'2026.10.17',categories:[{name:'Lopás',count:4}],stale:false}}),/Lopás: 4/);
const crimeSeries={monthly:Array.from({length:13},(_,i)=>({label:`hó ${i+1}`,count:i*2})),trend:'emelkedő',trendPercent:50,trendComparison:'2026/1–2026/3 → 2026/4–2026/6'};
const chart=vm.runInContext('crimeChartMarkup('+JSON.stringify({crimeSummary:crimeSeries})+')',context);
assert.match(chart,/<svg[^>]+role="img"/);assert.match(chart,/<polyline class="plot"/);assert.match(chart,/hó 13/);
assert.match(vm.runInContext('crimeTrendText('+JSON.stringify(crimeSeries)+')',context),/emelkedő \(\+50%\)/);
const nearby=item=>vm.runInContext('nearbyText('+JSON.stringify(item)+',"transit")',context);
assert.match(nearby({latitude:null}),/Nincs térképi pont/);
assert.match(nearby({latitude:47.5,longitude:19.1,nearby:{transit:[{name:'Próba tér',detail:'3 villamos',distanceM:150}]}}),/3 villamos, 150 m/);
const located={url:'https://example.com/1',latitude:47.5861629,longitude:19.0507049,locationPrecision:'area',locationLabel:'Csillaghegy',locationBounds:'47.575,19.025,47.607,19.073',crimeSummary:{count:2,stale:false}};
vm.runInContext('state.listings.push('+JSON.stringify(located)+')',context);
vm.runInContext(source.slice(source.indexOf('function card('),source.indexOf('function render()')),context);
assert.match(vm.runInContext('card(state.listings[0],"homes")',context),/data-ignore-listing=/);
assert.match(vm.runInContext('card(state.listings[0],"ignored")',context),/data-restore-listing=/);
const mini=vm.runInContext('miniMapMarkup(state.listings[0],"homes")',context);
assert.match(mini,/Közeli környék/);assert.match(mini,/Hol van Budapesten/);assert.match(mini,/rendőrségi pontok 1 km: 2/);assert.match(mini,/lakás pontos helye nem ismert/);
assert.match(vm.runInContext('miniMapMarkup({url:"https://example.com/2",latitude:null},"homes")',context),/automatikusan ellenőrzi/);
console.log(`${cases.length+26} filter, safety, crime-chart, dismiss/restore, nearby and mini-map cases passed`);
