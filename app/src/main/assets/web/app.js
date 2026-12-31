'use strict';
/* Translog — app UI. Runs inside the Android WebView (bridge: window.TL) and in a plain browser for testing. */
(()=>{
const DAY=864e5, MIN=6e4, KEY='translog-v1';
const W=[0.40255,1.18385,3.173,15.69105,7.1949,0.5345,1.4604,0.0046,1.54575,0.1192,1.01925,1.9395,0.11,0.29605,2.2698,0.2315,2.9898,0.51655,0.6621];
const DECAY=-0.5, FACTOR=19/81;
const Q=new URLSearchParams(location.search);
const MODE=Q.get('mode')=='capture'?'capture':'app';
const TL=window.TL||null;
let CFG={dark:matchMedia('(prefers-color-scheme: dark)').matches,hasKey:false,model:'',version:'web',legacy:false};
try{if(TL&&TL.config)CFG=Object.assign(CFG,JSON.parse(TL.config()))}catch(e){}
const setTheme=d=>{document.documentElement.dataset.theme=d?'dark':'light'};
setTheme(CFG.dark);

/* Curated meanings for idioms that machine translation gets wrong. Used when translating into Indonesian. */
const DICT={
 'break a leg':{lang:'en',arti:'semoga sukses',jenis:'idiom',penjelasan:'Ucapan untuk mendoakan sukses sebelum tampil; tidak berarti mematahkan kaki.',contoh:'Break a leg at your audition! (Semoga sukses di audisimu!)'},
 'nail it':{lang:'en',arti:'melakukannya dengan sempurna',jenis:'slang',penjelasan:'Berhasil melakukan sesuatu dengan sangat baik.',contoh:'You nailed the presentation. (Presentasimu sempurna.)'},
 'beat around the bush':{lang:'en',arti:'berbelit-belit',jenis:'idiom',penjelasan:'Tidak langsung ke inti pembicaraan.',contoh:'Stop beating around the bush. (Berhenti berbelit-belit.)'},
 'long shot':{lang:'en',arti:'peluang kecil',jenis:'idiom',penjelasan:'Usaha yang kemungkinan berhasilnya kecil.',contoh:'Winning is a long shot. (Peluang menangnya kecil.)'},
 'ghosted':{lang:'en',arti:'menghilang tanpa kabar',jenis:'slang',penjelasan:'Tiba-tiba memutus komunikasi tanpa penjelasan.',contoh:'She ghosted him. (Dia menghilang tanpa kabar darinya.)'},
 'swamped':{lang:'en',arti:'kewalahan, sangat sibuk',jenis:'common',penjelasan:'Punya terlalu banyak pekerjaan sampai kewalahan.',contoh:'I am swamped today. (Aku kewalahan hari ini.)'},
 '吃货':{lang:'zh',arti:'pecinta makan, doyan makan',pinyin:'chīhuò',jenis:'slang',penjelasan:'Sebutan santai untuk orang yang sangat suka makan; nadanya akrab, bukan menghina.',contoh:'我是个吃货。(Aku tukang makan.)'},
 '加油':{lang:'zh',arti:'semangat!',pinyin:'jiāyóu',jenis:'slang',penjelasan:'Seruan penyemangat; arti harfiahnya menambah bensin.',contoh:'加油！你可以的！(Semangat! Kamu pasti bisa!)'}};
const han=s=>/[\u4e00-\u9fff]/.test(s);
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const $=id=>document.getElementById(id);

/* ---------- state ---------- */
const DEF={cards:[],log:[],xp:0,streak:0,best:0,lastDay:null,title:'',ret:0.9,npd:15,remind:19,target:'id',asked:false,engine:'ai'};
let S={...DEF};
function load(){try{const raw=localStorage.getItem(KEY);S=Object.assign({...DEF},raw?JSON.parse(raw):{})}catch(e){S={...DEF}}}
load();
let syncT=null;
function save(){try{localStorage.setItem(KEY,JSON.stringify(S))}catch(e){toast('Could not save. Phone storage may be full.')}
 clearTimeout(syncT);syncT=setTimeout(syncNative,300)}
const now=()=>Date.now();
const dayKey=t=>{const d=new Date(t);return d.getFullYear()*1e4+(d.getMonth()+1)*100+d.getDate()};
const startOfDay=t=>{const d=new Date(t);d.setHours(0,0,0,0);return +d};

/* ---------- FSRS-5 ---------- */
const R=(t,s)=>(1+FACTOR*t/s)**DECAY;
const ivl=s=>Math.min(36500,Math.max(1,s/FACTOR*(S.ret**(1/DECAY)-1)));
const S0=g=>Math.max(W[g-1],.1);
const D0=g=>Math.min(10,Math.max(1,W[4]-Math.exp(W[5]*(g-1))+1));
const nD=(d,g)=>{const dp=d+(-W[6]*(g-3))*(10-d)/9;return Math.min(10,Math.max(1,W[7]*D0(4)+(1-W[7])*dp))};
const rS=(d,s,r,g)=>s*(Math.exp(W[8])*(11-d)*s**(-W[9])*(Math.exp(W[10]*(1-r))-1)*(g==2?W[15]:1)*(g==4?W[16]:1)+1);
const fS=(d,s,r)=>Math.min(W[11]*d**(-W[12])*((s+1)**W[13]-1)*Math.exp(W[14]*(1-r)),s);
const stS=(s,g)=>s*Math.exp(W[17]*(g-3+W[18]));
const inDays=(t,d)=>t+Math.max(1,Math.round(d))*DAY;
function sched(c,g,t){
 if(c.state==0){const s=S0(g),d=D0(g);
  return g==1?{s,d,state:1,due:t+MIN}:g==2?{s,d,state:1,due:t+6*MIN}:{s,d,state:2,due:inDays(t,ivl(s))}}
 if(c.state==1||c.state==3){const s=Math.max(.1,stS(c.s,g)),d=nD(c.d,g);
  return g==1?{s,d,state:c.state,due:t+MIN}:g==2?{s,d,state:c.state,due:t+10*MIN}:{s,d,state:2,due:inDays(t,ivl(s))}}
 const el=Math.max(0,(t-c.last)/DAY),r=R(el,c.s),d=nD(c.d,g);
 if(g==1)return{s:Math.max(.1,fS(c.d,c.s,r)),d,state:3,due:t+10*MIN};
 const s=Math.max(.1,el<1?stS(c.s,g):rS(c.d,c.s,r,g));return{s,d,state:2,due:inDays(t,ivl(s))}}
function preview(c,t){const o={};for(const g of[1,2,3,4])o[g]=sched(c,g,t);
 if(o[2].state==2&&o[3].due<o[2].due)o[3]={...o[3],due:o[2].due};
 if(o[4].due<=o[3].due)o[4]={...o[4],due:o[3].due+DAY};return o}
const span=ms=>{const m=Math.round(ms/MIN);return m<1?'<1m':m<60?m+'m':m<1440?Math.round(m/60)+'h':m<43200?Math.round(m/1440)+'d':m<525600?Math.round(m/43200)+'mo':Math.round(m/525600)+'y'};
const mastered=c=>c.state==2&&c.due-c.last>=21*DAY;
const stKey=c=>c.state==0?'new':mastered(c)?'mast':c.state==2?'rem':'learn';
const ST={new:'New',learn:'Learning',rem:'Familiar',mast:'Mastered'};
const label=c=>ST[stKey(c)];
function newToday(){const s=startOfDay(now());return new Set(S.log.filter(l=>l.at>=s&&l.before==0).map(l=>l.id)).size}
function nextCard(){const t=now();
 const due=S.cards.filter(c=>c.state!=0&&c.due<=t).sort((a,b)=>a.due-b.due)[0];if(due)return due;
 if(newToday()<S.npd){const n=S.cards.filter(c=>c.state==0).sort((a,b)=>a.created-b.created)[0];if(n)return n}
 return S.cards.filter(c=>(c.state==1||c.state==3)&&c.due<=t+20*MIN).sort((a,b)=>a.due-b.due)[0]}
const waiting=()=>{const t=now();return S.cards.filter(c=>c.state!=0&&c.due<=t).length+Math.min(S.cards.filter(c=>c.state==0).length,Math.max(0,S.npd-newToday()))};
const MILES=[10,25,50,100,250,500,1000,2500,5000];
const masteredCount=()=>S.cards.filter(mastered).length;
const level=()=>MILES.filter(m=>masteredCount()>=m).length+1;
const nextMile=()=>MILES.find(m=>m>masteredCount())||null;
const streak=()=>{const t=dayKey(now()),y=dayKey(now()-DAY);return S.lastDay==t||S.lastDay==y?S.streak:0};
function dayComplete(){const t=dayKey(now());if(S.lastDay==t)return false;
 S.streak=S.lastDay==dayKey(now()-DAY)?S.streak+1:1;S.best=Math.max(S.best,S.streak);S.lastDay=t;S.xp+=20;return true}
function addCard(o){const ex=S.cards.find(c=>c.lang==o.lang&&c.term.toLowerCase()==o.term.toLowerCase());
 if(ex){for(const k of['meaning','pinyin','ctx','title','exp','type'])if(!ex[k]&&o[k])ex[k]=o[k];save();return false}
 S.cards.push({id:Date.now()+Math.random(),created:now(),due:now(),s:0,d:0,state:0,last:0,reps:0,pos:null,...o});S.xp+=5;save();return true}
const todayCount=()=>S.cards.filter(c=>c.created>=startOfDay(now())).length;

/* ---------- native bridge ---------- */
let reqN=0;const pend=new Map();
function nat(method,args,onNote){return new Promise((res,rej)=>{if(!TL||!TL[method]){rej({code:'no_bridge'});return}
 const id=++reqN;pend.set(id,{res,rej,onNote});try{TL[method](id,...args)}catch(e){pend.delete(id);rej({code:'failed'})}})}
function syncNative(){if(!TL||!TL.sync)return;try{TL.sync(JSON.stringify({remind:S.remind,npd:S.npd,dues:S.cards.filter(c=>c.state!=0).map(c=>c.due),
 newCount:S.cards.filter(c=>c.state==0).length,newToday:newToday(),newDay:startOfDay(now()),streak:streak()}))}catch(e){}}
window.__tl={
 done(id,s){const p=pend.get(id);if(!p)return;pend.delete(id);let v;try{v=JSON.parse(s)}catch(e){v={ok:false,code:'failed'}}if(v&&v.ok===false)p.rej(v);else p.res(v)},
 note(id,kind){const p=pend.get(id);if(p&&p.onNote)p.onNote(kind)},
 saved(ok,msg){setIo(msg);if(ok)toast(msg)},
 msg(m){toast(m)},
 theme(d){setTheme(d)},
 resume(){try{if(TL&&TL.config)Object.assign(CFG,JSON.parse(TL.config()))}catch(e){}load();if(MODE=='capture'&&wtab=='catat'&&!term.value)focusTerm();render()},
 open(tab){if(MODE=='app'){closeSheet();appTab=NAVI[tab]?tab:'home';showAns=false;sess={done:0};renderApp()}},
 back(){if(MODE=='app'){if(sheetOpen()){closeSheet();return true}if(appTab!='home'){appTab='home';showAns=false;renderApp();return true}return false}
  if(wtab!='catat'){wtab='catat';showAns=false;renderWin();return true}return false}};
window.addEventListener('storage',e=>{if(e.key==KEY){load();render()}});

/* ---------- typo suggestions ---------- */
let WORDS=[];
fetch('words.txt').then(r=>r.ok?r.text():'').then(t=>{WORDS=t.split(/\s+/).filter(Boolean)}).catch(()=>{});
function osa(a,b,max){if(Math.abs(a.length-b.length)>max)return max+1;
 const m=a.length,n=b.length;let p2=[],p=Array.from({length:n+1},(_,j)=>j);
 for(let i=1;i<=m;i++){const c=[i];let best=i;
  for(let j=1;j<=n;j++){let v=Math.min(p[j]+1,c[j-1]+1,p[j-1]+(a[i-1]==b[j-1]?0:1));
   if(i>1&&j>1&&a[i-1]==b[j-2]&&a[i-2]==b[j-1])v=Math.min(v,p2[j-2]+1);c[j]=v;if(v<best)best=v}
  if(best>max)return max+1;p2=p;p=c}return p[n]}
function suggest(input){const q=input.trim().toLowerCase().replace(/\s+/g,' ');if(q.length<3||han(q))return[];
 const phrases=[...new Set([...Object.keys(DICT).filter(k=>!han(k)),...S.cards.filter(c=>!han(c.term)).map(c=>c.term.toLowerCase())])];
 if(phrases.includes(q)||(dicReady&&DIC.has(q)))return[];
 const out=new Map();
 for(const p of phrases){const d=osa(q,p,2);if(d>0&&d<=2)out.set(p,d-1.5)}
 const extra=phrases.flatMap(p=>p.split(' ')),known=new Set([...WORDS,...extra]);const inDict=x=>dicReady&&lemmas(x).some(k=>DIC.has(k));
 if(WORDS.length){const ws=q.split(' ');
  ws.forEach((w,i)=>{const clean=w.replace(/[^a-z']/g,'');if(clean.length<3||known.has(clean)||inDict(clean))return;const max=clean.length<=4?1:2,cand=[];
   [...extra,...WORDS].forEach((x,rank)=>{const d=osa(clean,x,max);if(d<=max)cand.push([d,rank,x])});
   cand.sort((a,b)=>a[0]-b[0]||a[1]-b[1]);
   for(const[d,,x]of cand.slice(0,3)){const s=ws.slice();s[i]=x;const ph=s.join(' ');if(!out.has(ph))out.set(ph,d)}})}
 return[...out].sort((a,b)=>a[1]-b[1]).slice(0,4).map(x=>x[0])}

/* ---------- offline dictionary (English -> Indonesian, from Wiktionary/FreeDict) ---------- */
const DIC=new Map();let dicReady=false;
fetch('dict-en-id.tsv').then(r=>r.ok?r.text():'').then(t=>{for(const line of t.split('\n')){if(!line||line[0]=='#')continue;const a=line.split('\t');if(a.length<3)continue;
 const k=a[0].toLowerCase();if(!DIC.has(k))DIC.set(k,{word:a[0],pos:a[1],m:a[2].split('|')})}dicReady=DIC.size>0;if(MODE=='app'&&appTab=='settings')renderApp()}).catch(()=>{});
function lemmas(w){const out=[w],add=x=>{if(x&&x.length>1&&!out.includes(x))out.push(x)};
 if(/\s/.test(w))return out;
 if(w.endsWith("'s"))add(w.slice(0,-2));
 if(w.endsWith('ies'))add(w.slice(0,-3)+'y');if(w.endsWith('es'))add(w.slice(0,-2));if(w.endsWith('s')&&!w.endsWith('ss'))add(w.slice(0,-1));
 if(w.endsWith('ied'))add(w.slice(0,-3)+'y');
 if(w.endsWith('ed')){const b=w.slice(0,-2);add(b);add(b+'e');if(/([^aeiou])\1$/.test(b))add(b.slice(0,-1))}
 if(w.endsWith('ing')){const b=w.slice(0,-3);add(b);add(b+'e');if(/([^aeiou])\1$/.test(b))add(b.slice(0,-1))}
 if(w.endsWith('er'))add(w.slice(0,-2));if(w.endsWith('est'))add(w.slice(0,-3));if(w.endsWith('ly'))add(w.slice(0,-2));
 return out}
function dictLookup(term){if(!dicReady||S.target!='id'||han(term))return null;const w=term.trim().toLowerCase().replace(/\s+/g,' ').replace(/^[^a-z']+|[^a-z']+$/g,'');if(!w)return null;
 for(const k of lemmas(w)){const e=DIC.get(k);if(e)return{lang:'en',arti:e.m[0],alt:e.m.slice(1,4),all:e.m.slice(),pos:e.pos,base:k!=w?e.word:'',dict:true}}return null}

/* ---------- translation ---------- */
const LANGS={id:'Indonesian',en:'English',ms:'Malay',vi:'Vietnamese',th:'Thai',tl:'Filipino'};
const JENIS={umum:'common',istilah:'term',kasar:'vulgar'};
const kind=j=>JENIS[j]||j||'';
function lookup(term){if(S.target!='id')return null;const k=term.trim().toLowerCase();return DICT[k]?{...DICT[k],local:true}:null}
async function translate(w,onNote){const local=lookup(w)||dictLookup(w);if(local)return local;
 if(!TL)return null;
 const r=await nat('translate',[w,S.target],onNote);
 const arti=String(r.arti||'').trim();
 if(!arti||arti.toLowerCase()==w.trim().toLowerCase())return null;
 return{lang:String(r.lang||(han(w)?'zh':'en')),arti,pinyin:String(r.pinyin||'')}}

/* ---------- icons ---------- */
const LOGO='<svg class="logo" viewBox="0 0 48 48" aria-hidden="true"><rect width="48" height="48" rx="12" fill="#9b1c31"/><rect x="9" y="14" width="30" height="5" rx="2.5" fill="#fff6e8"/><rect x="9" y="23" width="11" height="5" rx="2.5" fill="#fff6e8"/><rect x="22" y="23" width="17" height="5" rx="2.5" fill="#ffd84d"/><rect x="29" y="31" width="3" height="8" rx="1.5" fill="#ffd84d"/></svg>';
const ICO={plus:'<path d="M12 5v14M5 12h14" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',trash:'<path d="M5 7h14M10 7V5h4v2M7 7l1 12h8l1-12" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" stroke-linecap="round"/>',search:'<circle cx="11" cy="11" r="6" fill="none" stroke="currentColor" stroke-width="2"/><path d="M20 20l-4.5-4.5" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
 spk:'<path d="M4 9v6h4l5 4V5L8 9H4z" fill="currentColor"/><path d="M16 8.5a5 5 0 0 1 0 7M18.5 6a8.5 8.5 0 0 1 0 12" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>'};
const svg=k=>`<svg viewBox="0 0 24 24" aria-hidden="true">${ICO[k]}</svg>`;
const NAVI={home:['Today','<path d="M4 11l8-7 8 7v9h-5v-6H9v6H4z" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round"/>'],review:['Review','<rect x="5" y="4" width="14" height="16" rx="2" fill="none" stroke="currentColor" stroke-width="2"/><path d="M9 12l2 2 4-4" fill="none" stroke="currentColor" stroke-width="2"/>'],list:['Library','<path d="M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>'],settings:['Settings','<circle cx="12" cy="12" r="3" fill="none" stroke="currentColor" stroke-width="2"/><path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>']};

/* ---------- shell ---------- */
let appTab=NAVI[Q.get('tab')]?Q.get('tab'):'home', wtab='catat', showAns=false, sess={done:0};
const root=$('root'),win=$('win'),scrim=$('scrim');
if(MODE=='app'){
 root.innerHTML=`<div class="app"><header class="abar"><span class="lg">${LOGO}</span><h1 id="atitle"></h1></header><main class="abody" id="abody"></main>
<button class="fab" id="aCatat">${svg('plus')}Capture word</button>
<nav class="anav" aria-label="Main">${Object.entries(NAVI).map(([k,[l,p]])=>`<button data-nav="${k}"><svg viewBox="0 0 24 24" aria-hidden="true">${p}</svg><span>${l}</span></button>`).join('')}</nav></div>`;
 root.querySelectorAll('[data-nav]').forEach(b=>b.onclick=()=>{if(appTab==b.dataset.nav&&appTab!='review')$('abody').scrollTo({top:0,behavior:'smooth'});appTab=b.dataset.nav;showAns=false;if(appTab=='review')sess={done:0};renderApp()});
 $('aCatat').onclick=()=>openSheet();
 $('whTitle').innerHTML='Capture word';
 scrim.onclick=()=>closeSheet();
 $('wclose').onclick=()=>closeSheet();
}else{
 document.body.classList.add('capture');
 $('whTitle').innerHTML=`<span class="lg">${LOGO}</span>Translog`;
 $('wtabs').innerHTML=[['catat','Capture'],['home','Today'],['review','Review'],['list','Library']].map(([k,l])=>`<button role="tab" data-t="${k}">${l}</button>`).join('');
 $('wtabs').onclick=e=>{const b=e.target.closest('[data-t]');if(b){wtab=b.dataset.t;showAns=false;if(wtab=='review')sess={done:0};renderWin();if(wtab=='catat')focusTerm()}};
 $('wclose').setAttribute('aria-label','Close Translog');
 $('wclose').onclick=()=>{if(TL&&TL.close)TL.close();else history.back()};
}
const sheetOpen=()=>MODE=='app'&&win.classList.contains('open');
function openSheet(){wtab='catat';fillForm('',true);win.classList.add('open');scrim.classList.add('on');document.body.classList.add('sheet');renderWin();focusTerm()}
function closeSheet(){win.classList.remove('open');scrim.classList.remove('on');document.body.classList.remove('sheet');ctrl&&ctrl.abort();term.blur()}
function focusTerm(){setTimeout(()=>{term.focus();try{TL&&TL.showKeyboard&&TL.showKeyboard()}catch(e){}},80)}
function goTab(t){if(MODE=='app'){closeSheet();appTab=t;showAns=false;renderApp()}else{wtab=t;showAns=false;renderWin()}}
function renderApp(){if(MODE!='app')return;const body=$('abody');
 root.querySelectorAll('[data-nav]').forEach(b=>{if(b.dataset.nav==appTab)b.setAttribute('aria-current','page');else b.removeAttribute('aria-current')});
 $('atitle').textContent=NAVI[appTab][0];
 const fab=appTab=='home'||appTab=='list';$('aCatat').hidden=!fab;document.body.classList.toggle('nofab',!fab);
 body.classList.toggle('rv',appTab=='review');
 ({home:renderHome,review:renderReview,list:renderList,settings:renderSettings})[appTab](body)}
function renderWin(){const body=$('wbody');
 if(MODE=='capture')$('wtabs').querySelectorAll('button').forEach(b=>b.setAttribute('aria-selected',b.dataset.t==wtab));
 if(wtab=='catat'){if(form.parentNode!==body){body.innerHTML='';body.appendChild(form)}drawChip()}
 else{if(form.parentNode)form.remove();const pad=document.createElement('div');pad.className='pad';body.innerHTML='';body.appendChild(pad);
  ({home:renderHome,review:renderReview,list:renderList})[wtab](pad)}
 const f=$('wfoot');f.hidden=!(MODE=='capture'&&wtab=='catat');
 if(!f.hidden){const n=waiting(),tc=todayCount();f.innerHTML=`<span class="sp">${tc?tc+(tc==1?' word':' words')+' today · ':''}${n?n+' due':'Nothing due'}</span>${n?'<button class="ghost" id="goRev">Review</button>':''}`;
  const g=$('goRev');if(g)g.onclick=()=>{wtab='review';sess={done:0};renderWin()}}}
const render=()=>{if(MODE=='app')renderApp();if(MODE=='capture'||sheetOpen())renderWin()};
let undoFn=null;
function toast(m,undo){const t=$('toast');undoFn=undo||null;
 t.innerHTML=`<span>${esc(m)}</span>${undo?'<button id="undo">Undo</button>':''}`;t.classList.add('on');clearTimeout(toast.h);
 toast.h=setTimeout(()=>{t.classList.remove('on');undoFn=null},undo?6000:2500);
 const u=t.querySelector('#undo');if(u)u.onclick=()=>{const f=undoFn;undoFn=null;t.classList.remove('on');if(f)f()}}
const snap=()=>JSON.stringify({cards:S.cards,log:S.log,xp:S.xp,streak:S.streak,best:S.best,lastDay:S.lastDay});
const restore=j=>{Object.assign(S,JSON.parse(j));save();render()};

/* ---------- capture form ---------- */
const canSpeak=!!(TL&&TL.speak)||'speechSynthesis' in window;
function speak(text,lang){if(!text)return;if(TL&&TL.speak){try{TL.speak(text,lang||'en')}catch(e){}return}
 try{speechSynthesis.cancel();const u=new SpeechSynthesisUtterance(text);u.lang=lang=='zh'?'zh-CN':'en-US';u.rate=.9;speechSynthesis.speak(u)}catch(e){}}
const form=document.createElement('div');form.className='form';
form.innerHTML=`<input id="term" placeholder="Type a word or phrase" autocomplete="off" autocapitalize="off" spellcheck="false" enterkeyhint="done" aria-label="Word or phrase">
<div class="sugg" id="sugg" aria-live="polite"></div>
<div class="res"><div class="m" aria-live="polite"><div id="mean" class="mean wait">The meaning appears as you type.</div><div id="py" class="py"></div></div><button class="ib" id="say" aria-label="Play pronunciation" hidden>${svg('spk')}</button><button class="softb small" id="explain">Explain</button></div>
<p class="srcl" id="srcl" aria-live="polite"></p>
<div class="exp" id="exp" aria-live="polite"></div>
<textarea id="ctx" rows="2" placeholder="Subtitle line (optional)" style="display:none" aria-label="Subtitle line"></textarea>
<button class="chipT" id="tchip" aria-label="Change title"></button><input id="title" class="mt" placeholder="Film or episode title" aria-label="Film or episode title" enterkeyhint="done" hidden>
<div class="guard" id="guard" hidden></div>
<div class="row"><button class="ghost small" id="ctxbtn">+ Context</button><span class="sp"></span><button class="pri" id="save">Save word</button></div>`;
const term=form.querySelector('#term'),mean=form.querySelector('#mean'),py=form.querySelector('#py'),exp=form.querySelector('#exp'),ctx=form.querySelector('#ctx'),title=form.querySelector('#title'),sugg=form.querySelector('#sugg'),guard=form.querySelector('#guard'),sayBtn=form.querySelector('#say'),tchip=form.querySelector('#tchip'),ctxbtn=form.querySelector('#ctxbtn'),srcl=form.querySelector('#srcl');
function drawChip(){tchip.hidden=!title.hidden;tchip.innerHTML=`From <b>${esc(title.value||'No title')}</b> · Change`}
tchip.onclick=()=>{title.hidden=false;tchip.hidden=true;title.focus()};
const commitTitle=()=>{const v=title.value.trim();if(v){S.title=v;save();title.hidden=true;drawChip()}};
title.addEventListener('blur',commitTitle);
title.addEventListener('keydown',e=>{if(e.key=='Enter'){e.preventDefault();commitTitle();term.focus()}});
sayBtn.onclick=()=>speak(term.value.trim(),cur?cur.lang:(han(term.value)?'zh':'en'));
let cur=null,ctrl=null,timer=null,stimer=null,busy=false,saveQueued=false;
function fillForm(w,keep){if(keep&&term.value)return;title.value=S.title;title.hidden=!!S.title;drawChip();term.value=w||'';cur=null;exp.style.display='none';
 ctx.value='';ctx.style.display='none';ctxbtn.textContent='+ Context';w?run():idle()}
function idle(){srcl.textContent='';guard.hidden=true;sayBtn.hidden=true;mean.className='mean wait';mean.textContent='The meaning appears as you type.';py.textContent='';drawSugg([])}
function drawSugg(list){const l=[...new Set(list)].slice(0,4);sugg.classList.toggle('on',l.length>0);
 sugg.innerHTML=l.length?'<span>Did you mean</span>'+l.map(s=>`<button class="chip" data-s="${esc(s)}">${esc(s)}</button>`).join(''):''}
sugg.addEventListener('click',e=>{const b=e.target.closest('[data-s]');if(!b)return;term.value=b.dataset.s;drawSugg([]);run(true);term.focus()});
const useAI=()=>!!(TL&&CFG.hasKey&&S.engine!='offline');
const AIC=new Map();let aiPending=false,saveT=null;
function show(r){if(!r){mean.className='mean wait';mean.textContent=TL?'No meaning found. Check the spelling, or tap Explain.':'Translation runs in the Android app.';py.textContent='';srcl.textContent='';return}
 mean.className='mean';mean.innerHTML=esc(r.arti||'')+(r.jenis?`<span class="tag">${esc(kind(r.jenis))}</span>`:'');py.textContent=r.pinyin||'';
 srcl.textContent=r.dict?'Dictionary'+(r.base?` · from “${r.base}”`:'')+(r.alt&&r.alt.length?' · Also: '+r.alt.join(' · '):''):r.ai?'Gemini'+(r.alt&&r.alt.length?' · Also: '+r.alt.join(' · '):''):r.local?'':TL?'On-phone translation'+(S.engine!='offline'&&!CFG.hasKey?' · Add a Gemini key in Settings for better meanings':''):''}
const ERR={offline:'No internet. Translog needs it once to download each language pack.',failed:'Could not translate. Try again.',no_bridge:'Translation runs in the Android app.'};
const AIERR={bad_key:'Gemini did not accept the API key. Check it in Settings.',no_key:'Add your Gemini API key in Settings, under Gemini.',quota:'Gemini limit reached. Wait a minute and try again.',timeout:'Gemini took too long to answer.'};
/* Ask Gemini for a context-aware meaning (plus explanation, alternatives). Cached per word, context and language. */
async function aiTranslate(w,my){const c=ctx.value.trim(),key=S.target+'|'+w.toLowerCase()+'|'+c;
 let v=AIC.get(key);
 if(!v){v=await Promise.race([nat('explain',[w,cur?cur.lang:(han(w)?'zh':'en'),c,title.value.trim(),S.target]),new Promise((_,rej)=>setTimeout(()=>rej({code:'timeout',msg:'no answer after 25 seconds'}),25000))]);AIC.set(key,v)}
 if(my&&my.signal.aborted||term.value.trim()!==w)return false;
 const alt=(Array.isArray(v.alt)?v.alt:[]).map(String).filter(x=>x&&x.toLowerCase()!=String(v.arti||'').toLowerCase()).slice(0,3);
 cur={lang:han(w)?'zh':'en',pinyin:'',...(cur||{}),term:w,arti:String(v.arti||(cur&&cur.arti)||''),alt,jenis:String(v.jenis||(cur&&cur.jenis)||''),
  penjelasan:String(v.penjelasan||''),contoh:String(v.contoh||''),ctxUsed:c,ai:true};
 if(!cur.pinyin&&v.pinyin)cur.pinyin=String(v.pinyin);
 show(cur);sayBtn.hidden=!canSpeak;guard.hidden=true;return true}
function run(fromChip){clearTimeout(timer);clearTimeout(stimer);clearTimeout(saveT);ctrl&&ctrl.abort();cur=null;busy=false;aiPending=false;saveQueued=false;guard.hidden=true;exp.style.display='none';sayBtn.hidden=true;srcl.textContent='';const w=term.value.trim();if(!w)return idle();busy=true;
 if(!fromChip)stimer=setTimeout(()=>drawSugg(suggest(w)),180);else drawSugg([]);
 mean.className='mean wait';mean.textContent='Translating…';
 const local=lookup(w)||dictLookup(w);
 timer=setTimeout(async()=>{ctrl=new AbortController();const my=ctrl;
  let r=null,err=null;
  try{r=await translate(w,k=>{if(!my.signal.aborted&&k=='downloading')mean.textContent='Downloading the language pack. This happens once…'})}catch(e){err=e}
  if(my.signal.aborted)return;
  cur=r?{...r,term:w}:null;busy=false;
  const ai=!local&&useAI()&&(r||!suggest(w).length);
  if(r)show(r);else if(err&&!ai){mean.className='mean wait';mean.textContent=ERR[err.code]||ERR.failed}else if(!ai)show(null);
  if(r)sayBtn.hidden=!canSpeak;
  /* Dictionary hit: let the on-phone translator pick which listed meaning is the usual one. */
  if(r&&r.dict&&TL&&r.all.length>1)nat('translate',[r.base||w,S.target]).then(mk=>{if(my.signal.aborted||!cur||cur.term!==w||cur.ai)return;
   const a=String(mk.arti||'').trim().toLowerCase(),all=cur.all.slice(),i=all.findIndex(x=>x.toLowerCase()==a);
   if(i>0){all.unshift(all.splice(i,1)[0]);Object.assign(cur,{arti:all[0],alt:all.slice(1,4),all});show(cur)}}).catch(()=>{});
  if(ai){aiPending=true;if(r)srcl.textContent='Checking the meaning with Gemini…';else{mean.className='mean wait';mean.textContent='Translating with Gemini…'}
   try{await aiTranslate(w,my)}catch(e){if(my.signal.aborted)return;
    if(r)srcl.textContent=e&&(e.code=='quota'||e.code=='timeout')?AIERR[e.code]+' Showing the on-phone translation.':'Gemini did not answer'+(e&&e.msg?': '+e.msg.slice(0,140):'')+'. Showing the on-phone translation.';
    else{mean.className='mean wait';mean.textContent=AIERR[e&&e.code]||(err?ERR[err.code]||ERR.failed:'No meaning found. Check the spelling.');if(e&&e.msg&&!AIERR[e.code])srcl.textContent='Gemini: '+e.msg.slice(0,140)}}
   if(my.signal.aborted)return;aiPending=false}
  if(saveQueued){saveQueued=false;doSave(!cur&&!!err)}},local?120:(useAI()?550:400))}
term.addEventListener('input',()=>run(false));
term.addEventListener('keydown',e=>{if(e.key=='Enter'){e.preventDefault();doSave(false)}});
function showExp(){exp.style.display='block';exp.innerHTML=`${esc(cur.penjelasan)}${cur.contoh?`<span class="mute">Example: ${esc(cur.contoh)}</span>`:''}`}
form.querySelector('#explain').onclick=async()=>{const w=term.value.trim();exp.style.display='block';
 if(!w){exp.textContent='Type a word first.';return}
 if(cur&&cur.penjelasan&&(cur.ctxUsed===undefined||cur.ctxUsed===ctx.value.trim())){showExp();return}
 if(!TL){exp.textContent='Explanations run in the Android app.';return}
 if(!CFG.hasKey){exp.innerHTML='Explain uses Google Gemini. Add your API key in Settings, under Gemini.';return}
 exp.textContent='Explaining…';
 try{if(await aiTranslate(w,null))showExp()}
 catch(e){exp.textContent=AIERR[e&&e.code]||('Could not reach Gemini'+(e&&e.msg?': '+e.msg.slice(0,140):'. Check your connection and try again.'))}};
ctxbtn.onclick=()=>{const on=ctx.style.display=='none';ctx.style.display=on?'block':'none';ctxbtn.textContent=on?'− Context':'+ Context';if(on)ctx.focus()};
form.querySelector('#save').onclick=()=>doSave(false);
function doSave(force){const w=term.value.trim();if(!w){term.focus();return}
 if((busy||aiPending)&&!force){saveQueued=true;if(aiPending)srcl.textContent='Saving once Gemini answers…';else{mean.className='mean wait';mean.textContent='Saving once the meaning loads…'}
  clearTimeout(saveT);if(aiPending)saveT=setTimeout(()=>{if(saveQueued&&aiPending&&cur){saveQueued=false;aiPending=false;ctrl&&ctrl.abort();doSave(true)}},4000);return}
 clearTimeout(saveT);
 const r=cur||lookup(w)||dictLookup(w);
 const opts=!r&&!force?suggest(w).slice(0,2):[];
 if(opts.length){guard.hidden=false;
  guard.innerHTML=`<div>No meaning found for <b>${esc(w)}</b>. It may be a typo.</div><div class="row">${opts.map(o=>`<button class="softb" data-fix="${esc(o)}">Use “${esc(o)}”</button>`).join('')}<button class="ghost" data-asis="1">Save as typed</button></div>`;
  guard.querySelectorAll('[data-fix]').forEach(b=>b.onclick=()=>{term.value=b.dataset.fix;drawSugg([]);run(true);saveQueued=true;term.focus()});
  guard.querySelector('[data-asis]').onclick=()=>doSave(true);return}
 if(!title.hidden||title.value.trim())S.title=title.value.trim();
 const x=r||{},before=snap();
 const created=addCard({term:w,lang:x.lang||(han(w)?'zh':'en'),meaning:x.arti||'',alt:(x.alt||[]).join(', '),pinyin:x.pinyin||'',type:kind(x.jenis),exp:x.penjelasan?(x.penjelasan+(x.contoh?' Example: '+x.contoh:'')):'',ctx:ctx.value.trim(),title:S.title});
 save();term.value='';ctx.value='';ctx.style.display='none';ctxbtn.textContent='+ Context';cur=null;idle();
 if(MODE=='app')closeSheet();else term.focus();render();
 if(created)toast(`Saved “${w}” · +5 XP`,()=>{restore(before);toast('Save undone')});else toast(`“${w}” is already in your library`);
 if(created&&S.remind>=0&&!S.asked&&TL&&TL.askNotify){S.asked=true;save();try{TL.askNotify()}catch(e){}}}

/* ---------- shared pieces ---------- */
const pad2=n=>String(n).padStart(2,'0');
const fmtT=sec=>`${pad2(Math.floor(sec/60))}:${pad2(Math.round(sec%60))}`;
const clock=t=>{const d=new Date(t);return `${pad2(d.getHours())}:${pad2(d.getMinutes())}`};
const MON=['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'];
const when=t=>{const s=startOfDay(now());return t>=s?'Today, '+clock(t):t>=s-DAY?'Yesterday, '+clock(t):(()=>{const d=new Date(t);return d.getDate()+' '+MON[d.getMonth()]})()};
const hasPos=c=>Number.isFinite(c.pos);
const stamp=c=>hasPos(c)?fmtT(c.pos):clock(c.created);
const order=(a,b)=>hasPos(a)&&hasPos(b)?a.pos-b.pos:a.created-b.created;
const reEsc=t=>esc(t).replace(/[.*+?^${}()|[\]\\]/g,'\\$&');
function cloze(c,t){return esc(c).replace(new RegExp(reEsc(t),'gi'),'<span class="gap">_____</span>')}
function hilite(c,t){return esc(c).replace(new RegExp(reEsc(t),'gi'),m=>`<mark>${m}</mark>`)}
const dirOf=c=>c.meaning&&c.reps%2==1?'recall':'recog';
const langName=l=>({en:'English',zh:'Chinese'})[l]||String(l||'').toUpperCase();
const zhA=c=>c&&c.lang=='zh'?' lang="zh"':'';
const catatBtn=()=>{if(MODE=='app')openSheet();else{wtab='catat';renderWin();focusTerm()}};

function timelineHTML(name,uid){const cs=S.cards.filter(c=>(c.title||'')==name).sort(order);if(!cs.length)return'';
 const due=cs.filter(c=>c.state!=0&&c.due<=now()).length,nm=name||'No title';
 return `<div class="ep" data-tl="${uid}"><div class="eph"><b>${esc(nm)}</b><span>${cs.length} ${cs.length==1?'word':'words'}${due?` · ${due} due`:''}</span></div>
<div class="strip" role="group" aria-label="Words captured in ${esc(nm)}, in order"><div class="frames">${cs.map(c=>`<button class="fr s-${stKey(c)}" data-id="${esc(c.id)}" aria-pressed="false" aria-label="${esc(c.term)}, ${hasPos(c)?'at '+fmtT(c.pos):'captured '+when(c.created)}, ${label(c)}"><span class="ft">${stamp(c)}</span><span class="fw"${zhA(c)}>${esc(c.term)}</span><span class="fs">${label(c)}</span></button>`).join('')}</div></div>
<div class="epd" aria-live="polite"></div></div>`}
function bindTimelines(el){el.querySelectorAll('.ep').forEach(tl=>tl.addEventListener('click',e=>{const b=e.target.closest('.fr');if(!b)return;
 const c=S.cards.find(x=>String(x.id)===b.dataset.id);if(!c)return;const on=b.getAttribute('aria-pressed')!='true';
 tl.querySelectorAll('.fr').forEach(t=>t.setAttribute('aria-pressed',on&&t===b));
 tl.querySelector('.epd').innerHTML=on?`<b${zhA(c)}>${esc(c.term)}</b>${c.meaning?` <span class="m">${esc(c.meaning)}</span>`:''}${c.ctx?`<span class="q"${zhA(c)}>“${hilite(c.ctx,c.term)}”</span>`:''}`:''}))}
function cineHTML(c,w,later){
 const line=!c?`<p class="subl dim">Play a film or series. The first word you capture shows up here.</p>`
  :`<p class="subl"${zhA(c)}>${c.ctx?hilite(c.ctx,c.term):`<mark>${esc(c.term)}</mark>`}</p><p class="cmeta">${esc(c.title||'No title')} · ${hasPos(c)?fmtT(c.pos):when(c.created)}</p>`;
 return `<section class="cine" aria-label="${w?'Next word to review':'Latest captured word'}"><div class="scr">${line}</div>
<div class="cinfo">${w?`<p class="cdue"><span class="num">${w}</span><span>${w==1?'word':'words'} due<br><small>About ${Math.max(1,Math.round(w*8/60))} min</small></span></p><button class="inv" id="go">Start review</button>`
 :c?`<p class="cdue"><span class="num">0</span><span>words due<br><small>${later?`Next word due in ${span(later.due-now())}`:'New words come back tomorrow'}</small></span></p>`:''}</div></section>`}

/* ---------- Today ---------- */
function renderHome(el){const w=waiting(),ms=masteredCount(),nm=nextMile(),prev=MILES.filter(m=>m<=ms).pop()||0,pct=nm?Math.round((ms-prev)/(nm-prev)*100):100;
 if(!S.cards.length){el.innerHTML=`${cineHTML(null,0)}<section class="hero"><h2 class="h">Your library is empty</h2>
<ol class="how"><li>Play a film or series in any app.</li><li>When you hear a new word, open <b>Translog</b> from your smart sidebar. In a small window it opens straight to Capture word.</li><li>Type it and tap Save word. It comes back for review right before you would forget it.</li></ol>
<div class="acts"><button class="pri" id="eCatat">Capture your first word</button></div></section>`;
  el.querySelector('#eCatat').onclick=catatBtn;return}
 const week=S.cards.filter(c=>c.created>=now()-7*DAY).length;
 const titles=[...new Set([...S.cards].sort((a,b)=>b.created-a.created).map(c=>c.title||''))].slice(0,3);
 const later=S.cards.filter(x=>x.state!=0).sort((a,b)=>a.due-b.due)[0];
 const show=w?nextCard():[...S.cards].sort((a,b)=>b.created-a.created)[0];
 el.innerHTML=`${cineHTML(show,w,later)}
<section class="lvl"><div class="lvlh"><span><b>${ms}</b> mastered · Level ${level()}</span><span class="mute">${nm?`${nm-ms} more to Level ${level()+1}`:'Top level reached'}</span></div><div class="meter" role="progressbar" aria-label="Progress to next level" aria-valuenow="${pct}" aria-valuemin="0" aria-valuemax="100"><i style="width:${pct}%"></i></div></section>
<h2 class="sech">Recently watched</h2>${titles.map((t,i)=>timelineHTML(t,'h'+i)).join('')}
<p class="foot">${streak()?streak()+'-day streak':'No streak yet'} · ${week} ${week==1?'word':'words'} this week · ${S.xp} XP</p>`;
 const g=el.querySelector('#go');if(g)g.onclick=()=>{sess={done:0};goTab('review')};bindTimelines(el)}

/* ---------- Review ---------- */
function renderReview(el){const c=nextCard();
 if(!c){const later=S.cards.filter(x=>x.state!=0).sort((a,b)=>a.due-b.due)[0];
  el.innerHTML=`<section class="hero"><h2 class="h">${sess.done?`${sess.done} ${sess.done==1?'word':'words'} reviewed`:'Nothing due right now'}</h2><p class="mute">${S.cards.length?(later?`Next word due in ${span(later.due-now())}.`:'New words appear here after you save them.'):'Save a word while you watch to start reviewing.'}</p>${S.cards.length?'':'<div class="acts"><button class="pri" id="eCatat">Capture word</button></div>'}</section>`;
  const ec=el.querySelector('#eCatat');if(ec)ec.onclick=catatBtn;return}
 const t=now(),pv=preview(c,t),dir=dirOf(c),zh=zhA(c),left=waiting(),tot=sess.done+left;
 const audio=canSpeak?`<button class="ib" id="rsay" aria-label="Play pronunciation of ${esc(c.term)}">${svg('spk')}<span>Listen</span></button>`:'';
 const front=dir=='recog'
  ?`<p class="ask">What does it mean?</p><div class="term"${zh}>${esc(c.term)}</div>${audio}${c.ctx?`<div class="scr sm"><p class="subl"${zh}>${hilite(c.ctx,c.term)}</p></div>`:''}`
  :`<p class="ask">Which ${langName(c.lang)} word means this?</p><div class="term">${esc(c.meaning)}</div>${c.ctx?`<div class="scr sm"><p class="subl"${zh}>${cloze(c.ctx,c.term)}</p></div>`:''}`;
 const back=dir=='recog'
  ?`<div class="ansm">${esc(c.meaning||'No meaning saved.')}</div>${c.pinyin?`<div class="py">${esc(c.pinyin)}</div>`:''}${c.alt?`<p class="src">Also: ${esc(c.alt)}</p>`:''}`
  :`<div class="ansm"${zh}>${esc(c.term)}</div>${c.pinyin?`<div class="py">${esc(c.pinyin)}</div>`:''}${audio}`;
 el.innerHTML=`<div class="rvtop"><span>${Math.min(sess.done+1,tot)} of ${tot}</span><span class="mute">${langName(c.lang)} · ${label(c)}</span></div><div class="meter thin"><i style="width:${tot?Math.round(sess.done/tot*100):0}%"></i></div>
<article class="rcard">${front}${showAns?`<div class="ans">${back}${c.type?`<span class="tag">${esc(kind(c.type))}</span>`:''}${c.exp?`<p class="exp">${esc(c.exp)}</p>`:''}${c.title?`<p class="src">${esc(c.title)}${hasPos(c)?' · '+fmtT(c.pos):''}</p>`:''}</div>`:''}</article>
<div class="rvact">${showAns?`<div class="grade">${['Again','Hard','Good','Easy'].map((l,i)=>`<button class="gb${i==2?' pri':''}${i==0?' neg':''}" data-g="${i+1}">${l}<small>${span(pv[i+1].due-t)}</small></button>`).join('')}</div>`:'<button class="pri full" id="show">Show answer</button>'}</div>`;
 const rs=el.querySelector('#rsay');if(rs)rs.onclick=()=>speak(c.term,c.lang);
 const sh=el.querySelector('#show');if(sh)sh.onclick=()=>{showAns=true;render();if(dir=='recall')speak(c.term,c.lang)};
 el.querySelectorAll('[data-g]').forEach(b=>b.onclick=()=>{const g=+b.dataset.g,o=pv[g],before=snap(),bsess=sess.done;
  const wasM=mastered(c);S.log.push({id:c.id,at:t,g,before:c.state});if(S.log.length>5000)S.log=S.log.slice(-4000);
  Object.assign(c,{s:o.s,d:o.d,state:o.state,due:o.due,last:t,reps:c.reps+1});
  S.xp+=1;showAns=false;sess.done++;let msg=`Next review in ${span(o.due-t)} · +1 XP`;
  if(mastered(c)&&!wasM){S.xp+=10;msg=`“${c.term}” mastered · +11 XP`}
  if(!nextCard()&&dayComplete())msg='All reviews done for today · +20 XP';save();render();
  toast(msg,()=>{restore(before);sess.done=bsess;showAns=true;render();toast('Answer undone. Grade it again.')})})}

/* ---------- Library ---------- */
let lstat='all',lq='';
function renderList(el){const q=lq.toLowerCase().trim(),t=now();
 const cnt={all:S.cards.length};S.cards.forEach(c=>{const k=stKey(c);cnt[k]=(cnt[k]||0)+1});
 const list=S.cards.filter(c=>(lstat=='all'||stKey(c)==lstat)&&(!q||[c.term,c.meaning,c.pinyin,c.title].some(x=>String(x||'').toLowerCase().includes(q))));
 const groups=[...new Set([...list].sort((a,b)=>b.created-a.created).map(c=>c.title||''))];
 el.innerHTML=S.cards.length?`<label class="search">${svg('search')}<input id="q" type="search" placeholder="Search words, meanings or titles" value="${esc(lq)}" aria-label="Search library"></label>
<div class="chips" role="group" aria-label="Filter by status">${[['all','All'],['new','New'],['learn','Learning'],['rem','Familiar'],['mast','Mastered']].map(([k,l])=>`<button class="fchip" data-f="${k}" aria-pressed="${lstat==k}">${k!='all'?`<i class="dot s-${k}"></i>`:''}${l} <span>${cnt[k]||0}</span></button>`).join('')}</div>
${list.length?groups.map((g,gi)=>{const rows=list.filter(c=>(c.title||'')==g).sort(order);
 return `${!q&&lstat=='all'?timelineHTML(g,'l'+gi):`<h2 class="sech">${esc(g||'No title')}</h2>`}<ul class="rows">${rows.map(c=>`<li class="row1"><i class="dot s-${stKey(c)}" aria-hidden="true"></i><div class="rt"><b${zhA(c)}>${esc(c.term)}</b>${c.pinyin?` <span class="py">${esc(c.pinyin)}</span>`:''}<span class="m">${esc(c.meaning||'No meaning saved')}</span></div><div class="rm"><span>${label(c)}</span><span>${c.state?(c.due<=t?'Due now':'in '+span(c.due-t)):''}</span></div><button class="ib del" data-del="${esc(c.id)}" aria-label="Delete ${esc(c.term)}">${svg('trash')}</button></li>`).join('')}</ul>`}).join('')
 :`<p class="mute empty1">No words match${q?` “${esc(lq.trim())}”`:' this filter'}. <button class="link" id="clr">Clear filters</button></p>`}`
 :`<section class="hero"><h2 class="h">No saved words yet</h2><p class="mute">Words you capture while watching appear here, grouped by title.</p><div class="acts"><button class="pri" id="eCatat">Capture word</button></div></section>`;
 const ec=el.querySelector('#eCatat');if(ec)ec.onclick=catatBtn;
 const clr=el.querySelector('#clr');if(clr)clr.onclick=()=>{lq='';lstat='all';render()};
 el.querySelectorAll('[data-f]').forEach(b=>b.onclick=()=>{lstat=b.dataset.f;render()});
 const qi=el.querySelector('#q');if(qi)qi.oninput=()=>{lq=qi.value;const p=qi.selectionStart;render();const n=el.querySelector('#q');if(n){n.focus();n.setSelectionRange(p,p)}};
 bindTimelines(el);
 el.querySelectorAll('[data-del]').forEach(b=>b.onclick=()=>{const before=snap(),c=S.cards.find(c=>String(c.id)===b.dataset.del);S.cards=S.cards.filter(x=>x!==c);save();render();toast(`“${c?c.term:'Word'}” deleted`,()=>{restore(before);toast('Word restored')})})}

/* ---------- Settings ---------- */
let ioText='';
function setIo(m){ioText=m||'';const n=$('ioMsg');if(n)n.textContent=ioText}
const dstamp=()=>{const d=new Date();return `${d.getFullYear()}-${pad2(d.getMonth()+1)}-${pad2(d.getDate())}`};
function give(filename,mime,data){
 if(TL&&TL.saveFile){try{TL.saveFile(filename,mime,data);setIo('Choose where to save the file.')}catch(e){setIo('Could not open the save dialog.')}return}
 const a=document.createElement('a');a.href=URL.createObjectURL(new Blob([data],{type:mime}));a.download=filename;document.body.appendChild(a);a.click();a.remove();setIo(filename+' downloaded.')}
function exportJson(){if(!S.cards.length){setIo('There are no words to back up yet.');return}
 give(`translog-backup-${dstamp()}.json`,'application/json',JSON.stringify({app:'translog',version:1,exported:new Date().toISOString(),cards:S.cards,log:S.log,xp:S.xp,streak:S.streak,best:S.best,lastDay:S.lastDay},null,1))}
function exportAnki(){if(!S.cards.length){setIo('There are no words to export yet.');return}
 const q=v=>'"'+String(v||'').replace(/"/g,'""')+'"';
 const rows=S.cards.map(c=>[q(c.term+(c.ctx?' — '+c.ctx:'')),q([c.meaning,c.pinyin,c.exp,c.title&&('From: '+c.title)].filter(Boolean).join(' · ')),q(['translog',c.lang,c.type].filter(Boolean).join(' '))].join(','));
 give(`translog-anki-${dstamp()}.csv`,'text/csv','#separator:Comma\n#html:false\n#columns:Front,Back,Tags\n#tags column:3\n'+rows.join('\n'))}
function cleanCard(c){return{id:Date.now()+Math.random(),created:+c.created||now(),due:+c.due||now(),s:+c.s||0,d:+c.d||0,state:[0,1,2,3].includes(+c.state)?+c.state:0,last:+c.last||0,reps:+c.reps||0,
 term:String(c.term).trim(),lang:String(c.lang||(han(c.term)?'zh':'en')),meaning:String(c.meaning||''),alt:String(c.alt||''),pinyin:String(c.pinyin||''),type:String(c.type||''),exp:String(c.exp||''),ctx:String(c.ctx||''),title:String(c.title||''),pos:c.pos!==null&&c.pos!==''&&Number.isFinite(+c.pos)?+c.pos:null}}
function mergeCards(arr){let n=0;for(const c of arr){if(!c||typeof c.term!='string'||!c.term.trim())continue;
 if(S.cards.some(x=>x.lang==c.lang&&x.term.toLowerCase()==c.term.trim().toLowerCase()))continue;S.cards.push(cleanCard(c));n++}return n}
async function importFile(f){try{const d=JSON.parse(await f.text());if(!d||!Array.isArray(d.cards))throw 0;
 const before=snap(),n=mergeCards(d.cards);save();render();
 setIo(n?`${n} ${n==1?'word':'words'} imported from ${f.name}. Words you already had were skipped.`:'Every word in this file is already in your library.');
 if(n)toast(`${n} words imported`,()=>{restore(before);setIo('Import undone.')})}
 catch(err){setIo('This file is not a Translog backup. Choose a .json file made with Export backup.')}}
function renderSettings(el){
 const hrs=[6,7,8,12,17,19,20,21,22];if(S.remind>=0&&!hrs.includes(S.remind))hrs.push(S.remind);hrs.sort((a,b)=>a-b);
 el.innerHTML=`<section class="grp"><h2 class="sech">Translation</h2><div class="fld"><label for="sTarget">Translate into</label><select id="sTarget">${Object.entries(LANGS).map(([k,v])=>`<option value="${k}"${S.target==k?' selected':''}>${v}</option>`).join('')}</select>
</div>
<div class="fld"><label for="sEng">Translation engine</label><select id="sEng"><option value="ai"${S.engine!='offline'?' selected':''}>Gemini: most accurate</option><option value="offline"${S.engine=='offline'?' selected':''}>On this phone only</option></select>
<p class="fhint">${S.engine=='offline'?'Uses the offline dictionary, then on-phone translation. Works without internet, but is weaker on slang and idioms.':CFG.hasKey?'English words in the offline dictionary show instantly. Gemini is asked only for slang, idioms and words the dictionary does not have, and for Explain.':'Gemini needs your API key, added below. Until then, words are translated on this phone.'}</p></div></section>
<section class="grp"><h2 class="sech">Gemini</h2><div class="fld"><label for="sKey">Gemini API key</label><input id="sKey" type="password" autocomplete="off" spellcheck="false" placeholder="${CFG.hasKey?'Key saved. Paste a new key to replace it.':'Paste your key'}">
<p class="fhint">Gemini translates words in context and powers Explain, using your own key. Get a free key at <a href="https://aistudio.google.com/apikey" style="color:var(--ink)">aistudio.google.com/apikey</a>. The key stays on this phone.</p></div>
<div class="fld"><label for="sModel">Model</label><input id="sModel" autocomplete="off" spellcheck="false" value="${esc(CFG.model||'')}"></div>
<div class="acts"><button class="sec" id="sKeySave">Save key</button>${CFG.hasKey?'<button class="sec" id="sKeyTest">Test key</button><button class="ghost" id="sKeyDel">Remove key</button>':''}</div><p class="note" id="keyMsg" aria-live="polite"></p></section>
<section class="grp"><h2 class="sech">Review</h2><div class="fld"><label for="sNpd">New words per day<output id="vNpd">${S.npd}</output></label><input type="range" id="sNpd" min="5" max="50" step="5" value="${S.npd}"></div>
<div class="fld"><label for="sRet">Target retention<output id="vRet">${Math.round(S.ret*100)}%</output></label><input type="range" id="sRet" min="80" max="95" step="1" value="${Math.round(S.ret*100)}"><p class="fhint">A higher target means you forget less often, but words come back more often.</p></div></section>
<section class="grp"><h2 class="sech">Reminders</h2><div class="fld"><label for="sRem">Daily review reminder</label><select id="sRem"><option value="-1"${S.remind<0?' selected':''}>Off</option>${hrs.map(h=>`<option value="${h}"${S.remind==h?' selected':''}>${pad2(h)}:00</option>`).join('')}</select><p class="fhint">You get a notification at this time when words are due.</p></div></section>
<section class="grp"><h2 class="sech">Capture while watching</h2><p class="fhint" style="margin-top:0">Add <b>Translog</b> to your phone's smart sidebar. Opened from there as a small window over your video, it goes straight to Capture word. You can also press and hold the Translog icon and choose Capture word.</p></section>
<section class="grp"><h2 class="sech">Backup</h2><p class="fhint" style="margin-top:0">${S.cards.length} ${S.cards.length==1?'word is':'words are'} stored on this phone only. Export a backup now and then.</p><div class="acts"><button class="sec" id="sEx">Export backup</button><button class="sec" id="sAnki">Export to Anki</button><label class="filebtn">Import backup<input type="file" id="sImp" accept="application/json,.json,text/plain" hidden></label></div><p class="note" id="ioMsg" aria-live="polite">${esc(ioText)}</p></section>
<section class="grp"><p class="fhint" style="margin:0">Translog ${esc(CFG.version||'')}${dicReady?` · Offline dictionary: ${DIC.size.toLocaleString('en')} English words from Wiktionary and FreeDict (CC BY-SA 4.0)`:''}</p></section>`;
 el.querySelector('#sTarget').onchange=e=>{S.target=e.target.value;save();toast(`Translating into ${LANGS[S.target]}`)};
 el.querySelector('#sEng').onchange=e=>{S.engine=e.target.value;save();renderSettings(el);toast(S.engine=='offline'?'Translating on this phone only':'Translating with Gemini')};
 const npd=el.querySelector('#sNpd'),ret=el.querySelector('#sRet');
 npd.oninput=()=>{el.querySelector('#vNpd').textContent=npd.value};npd.onchange=()=>{S.npd=+npd.value;save()};
 ret.oninput=()=>{el.querySelector('#vRet').textContent=ret.value+'%'};ret.onchange=()=>{S.ret=+ret.value/100;save()};
 el.querySelector('#sRem').onchange=e=>{S.remind=+e.target.value;save();if(S.remind>=0&&TL&&TL.askNotify){try{TL.askNotify()}catch(_){}}toast(S.remind<0?'Reminder turned off':`Reminder set for ${pad2(S.remind)}:00`)};
 el.querySelector('#sKeySave').onclick=()=>{const k=el.querySelector('#sKey').value.trim(),m=el.querySelector('#sModel').value.trim();
  if(!TL||!TL.setGemini){toast('Keys are saved in the Android app.');return}
  if(!k&&!CFG.hasKey){toast('Paste a key first.');el.querySelector('#sKey').focus();return}
  try{TL.setGemini(k,m);if(k)CFG.hasKey=true;CFG.model=m||CFG.model;toast(k?'Gemini key saved':'Model saved');renderSettings(el)}catch(e){toast('Could not save the key.')}};
 const kt=el.querySelector('#sKeyTest');if(kt)kt.onclick=async()=>{const m=el.querySelector('#keyMsg');m.textContent='Asking Gemini…';
  const t0=Date.now();try{const v=await nat('explain',['break a leg','en','','',S.target]);m.textContent=`Gemini works (${((Date.now()-t0)/1000).toFixed(1)} s). “break a leg” = ${v.arti}`}
  catch(e){m.textContent=(AIERR[e&&e.code]||'Gemini did not answer.')+(e&&e.msg?' Details: '+e.msg.slice(0,200):'')}};
 const kd=el.querySelector('#sKeyDel');if(kd)kd.onclick=()=>{try{TL.setGemini('-','');CFG.hasKey=false;toast('Gemini key removed');renderSettings(el)}catch(e){}};
 el.querySelector('#sEx').onclick=exportJson;el.querySelector('#sAnki').onclick=exportAnki;
 el.querySelector('#sImp').onchange=e=>{const f=e.target.files[0];e.target.value='';if(f)importFile(f)}}

/* ---------- first run: move words from the previous version ---------- */
if(TL&&CFG.legacy&&TL.legacyCards){try{const arr=JSON.parse(TL.legacyCards());const n=mergeCards(arr);save();TL.legacyDone();if(n)setTimeout(()=>toast(`${n} ${n==1?'word':'words'} moved from the previous version`),600)}catch(e){}}

render();
if(MODE=='capture'){fillForm('');renderWin();focusTerm()}
syncNative();
})();
