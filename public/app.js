
"use strict";
/* ============ helpers ============ */
const $=s=>document.querySelector(s), $$=s=>[...document.querySelectorAll(s)];
const esc=s=>String(s??"").replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const fmt=s=>{s=Math.max(0,Math.round(+s||0));return Math.floor(s/60)+":"+String(s%60).padStart(2,"0")};
const clamp=(v,a,b)=>Math.min(b,Math.max(a,v));
const debounce=(fn,ms)=>{let t;return(...a)=>{clearTimeout(t);t=setTimeout(()=>fn(...a),ms)}};
let toastT=null;
function toast(msg){const t=$("#toast");t.textContent=msg;t.classList.add("show");clearTimeout(toastT);toastT=setTimeout(()=>t.classList.remove("show"),2300)}

/* ============ live backend (existing vesper server, read-only use) ============ */
const API_CANDIDATES=[...(location.protocol.startsWith("http")?[location.origin]:[]),"http://127.0.0.1:4321","http://localhost:4321"].filter((v,i,a)=>a.indexOf(v)===i);
let API=null;
async function api(path,params){
  if(!API) throw new Error("offline");
  const u=new URL(API+path); if(params) Object.entries(params).forEach(([k,v])=>{if(v!==undefined&&v!==null&&v!=="")u.searchParams.set(k,v)});
  const r=await fetch(u.toString(),{signal:AbortSignal.timeout(20000)});
  const j=await r.json().catch(()=>({}));
  if(!r.ok) throw new Error(j.error||("HTTP "+r.status));
  return j;
}
async function apiPost(path,body){
  if(!API)throw new Error("offline");
  const r=await fetch(API+path,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(body),signal:AbortSignal.timeout(20000)});
  const j=await r.json().catch(()=>({}));if(!r.ok)throw new Error(j.error||("HTTP "+r.status));return j;
}
async function connect(){
  for(const base of API_CANDIDATES){
    try{ const r=await fetch(base+"/api/health",{signal:AbortSignal.timeout(2500)}); if(r.ok){API=base;break} }catch(e){}
  }
  $("#livePill").classList.toggle("on",!!API);
  $("#liveTxt").textContent=API?"LIVE":"OFFLINE";
  $("#offlineBanner").classList.toggle("show",!API);
  return !!API;
}

/* ============ persisted state ============ */
const LS_KEY="vesper_state_v2";
const defaults={userName:"Vesper Listener",quality:"auto",likes:[],playlists:[],recent:[],playCounts:{},artistStats:{},dailyActivity:{},totalPlays:0,totalSeconds:0,streakCount:1,streakLastDate:new Date().toISOString().slice(0,10),recentSearches:[],
  playHours:{},
  settings:{dynamicTheme:true,glass:"balanced",glassStrength:62,atmosphere:"balanced",reduceMotion:false,notifLyrics:true,history:true,lyricsStyle:"Verse",lyricsOffset:0,lyricsScale:1,autoplaySimilar:false,eqEnabled:false,eqPreset:"flat",eqGains:[0,0,0,0,0],crossfade:false,volume:0.9},
  lastQueue:[],lastQueueIndex:-1,lastPositionMs:0};
let P; try{P={...structuredClone(defaults),...JSON.parse(localStorage.getItem(LS_KEY)||"{}")}; P.settings={...defaults.settings,...(JSON.parse(localStorage.getItem(LS_KEY)||"{}").settings||{})}}catch(e){P=structuredClone(defaults)}
function save(){try{localStorage.setItem(LS_KEY,JSON.stringify(P))}catch(e){}}
const EQ_PRESETS={flat:{label:"Flat",gains:[0,0,0,0,0]},bass:{label:"Bass Boost",gains:[7,4,0,1,2]},vocal:{label:"Vocal",gains:[-2,1,5,4,1]},night:{label:"Late Night",gains:[4,2,0,-3,-4]},hall:{label:"Concert Hall",gains:[5,2,-1,3,5]},electronic:{label:"Electronic",gains:[6,3,0,4,6]}};
const LYRIC_STYLES=["Verse","Wave","Halo","Constellation","Minimal"];

/* Internal stream routing. Provider names stay out of the interface. */
function sourceKey(t){
  if(!t)return "jiosaavn";
  if(t.demo)return "demo";
  if(t.source==="offline"||t._offline)return "offline";
  if(t.source==="audius"||String(t.id||"").startsWith("audius:"))return "audius";
  if(t.source==="youtube"||String(t.id||"").startsWith("yt:"))return "youtube";
  return "jiosaavn";
}
function artistOf(t){
  let a=String(t?.artist||"").trim(); const al=String(t?.album||"").trim();
  if(al&&a.endsWith(" - "+al))a=a.slice(0,-(" - "+al).length).trim();
  return a;
}
function primaryArtist(t){return artistOf(t).split(/,|&|feat\.?|ft\.?/i)[0].trim()}
function isSaavnUrl(url){try{return /(^|\.)saavncdn\.com$/i.test(new URL(url,location.href).hostname)}catch(e){return false}}
function sourceBadgeHTML(t){
  const k=sourceKey(t);
  if(k==="demo")return `<span class="badge off">DEMO</span>`;
  if(k==="offline")return `<span class="badge off">OFFLINE</span>`;
  return t.supports320?`<span class="badge">320</span>`:"";
}
function applySourceLabels(t,r){
  if(!t)return;
  const k=sourceKey(t), label=k==="offline"?"Offline":k==="demo"?"Demo audio":"Vesper";
  const badge=k==="offline"?"OFFLINE":k==="demo"?"DEMO":"STREAM";
  const ps=$("#plSource"); if(ps)ps.textContent=label;
  const ab=$("#artBadge"); if(ab)ab.textContent=badge;
}
// Remove unavailable legacy catalogue entries left in previous local saves.
P.likes=P.likes.filter(t=>sourceKey(t)!=="audius");
P.recent=P.recent.filter(t=>sourceKey(t)!=="audius");
P.lastQueue=P.lastQueue.filter(t=>sourceKey(t)!=="audius");
P.playlists=P.playlists.map(p=>({...p,tracks:(p.tracks||[]).filter(t=>sourceKey(t)!=="audius")}));
Object.keys(P.playCounts).forEach(k=>{if(sourceKey(P.playCounts[k]?.track)==="audius")delete P.playCounts[k]});
save();

/* ============ offline demo synth (fallback tones used only when live sources are unreachable) ============ */
const DEMO_TRACKS=[
 {id:"demo-1",title:"Moonlit Sonata Room",artist:"The Aurelia Ensemble",album:"Glass Nocturnes",durationSec:52,supports320:false,source:"demo",demo:true,demoHue:262},
 {id:"demo-2",title:"Velvet Hour Waltz",artist:"Celia Marchand",album:"Velvet Hour",durationSec:44,supports320:false,source:"demo",demo:true,demoHue:335},
 {id:"demo-3",title:"Paper Boats at Dawn",artist:"Jun-ho Park",album:"Riverie",durationSec:61,supports320:false,source:"demo",demo:true,demoHue:195},
 {id:"demo-4",title:"The Cartographer's Dream",artist:"Iris Bellamy",album:"Maps of Quiet",durationSec:48,supports320:false,source:"demo",demo:true,demoHue:150},
 {id:"demo-5",title:"Ember & Oak",artist:"Tomas Lindqvist",album:"Ember & Oak",durationSec:57,supports320:false,source:"demo",demo:true,demoHue:28},
 {id:"demo-6",title:"Midnight in the Conservatory",artist:"The Aurelia Ensemble",album:"Glass Nocturnes",durationSec:66,supports320:false,source:"demo",demo:true,demoHue:228},
 {id:"demo-7",title:"Salt Wind Lullaby",artist:"Marina Costa",album:"Atlantic Letters",durationSec:41,supports320:false,source:"demo",demo:true,demoHue:178},
 {id:"demo-8",title:"A Letter Unsent",artist:"Celia Marchand",album:"Velvet Hour",durationSec:53,supports320:false,source:"demo",demo:true,demoHue:305},
 {id:"demo-9",title:"Brass in the Rain",artist:"The Northgate Brass",album:"Streetlights",durationSec:47,supports320:false,source:"demo",demo:true,demoHue:42},
 {id:"demo-10",title:"Slow Cinema",artist:"Jun-ho Park",album:"Riverie",durationSec:59,supports320:false,source:"demo",demo:true,demoHue:210},
 {id:"demo-11",title:"The Last Ferry Home",artist:"Marina Costa",album:"Atlantic Letters",durationSec:50,supports320:false,source:"demo",demo:true,demoHue:165},
 {id:"demo-12",title:"Winter Library",artist:"Iris Bellamy",album:"Maps of Quiet",durationSec:63,supports320:false,source:"demo",demo:true,demoHue:120},
];
const DEMO_LINES_A=["The glass is holding the evening light","And every colour leans toward you","We were stations on a midnight train","Counting all the words we never drew","If the moon should forget its name","I would whisper yours until it came"];
const DEMO_LINES_B=["Paper boats on a river of stars","Carrying all the things we meant to say","Hold the lantern a little higher","So the road can remember the way","When the winter library closes","Your voice will keep the pages warm"];

/* ============ offline vault (IndexedDB) ============ */
const idb={db:null,
  open(){return new Promise((res,rej)=>{const r=indexedDB.open("vesper_offline_db",1);r.onupgradeneeded=()=>r.result.createObjectStore("tracks",{keyPath:"id"});r.onsuccess=()=>{idb.db=r.result;res()};r.onerror=()=>rej(r.error)})},
  all(){return new Promise((res,rej)=>{if(!idb.db)return res([]);const q=idb.db.transaction("tracks").objectStore("tracks").getAll();q.onsuccess=()=>res(q.result||[]);q.onerror=()=>rej(q.error)})},
  put(t){return new Promise((res,rej)=>{const tx=idb.db.transaction("tracks","readwrite");tx.objectStore("tracks").put(t);tx.oncomplete=res;tx.onerror=()=>rej(tx.error)})},
  del(id){return new Promise((res,rej)=>{const tx=idb.db.transaction("tracks","readwrite");tx.objectStore("tracks").delete(id);tx.oncomplete=res;tx.onerror=()=>rej(tx.error)})}
};
let offlineTracks=[]; // {id,title,artist,blob,durationSec}

/* ============ runtime state ============ */
const S={tab:"home",libTab:"online",home:null,queue:[],qi:-1,track:null,playing:false,buffering:false,
  shuffle:false,repeat:"off",speedIdx:0,speeds:[1,1.25,1.5,0.75],sleepMin:0,sleepEndAt:0,
  lyrics:{found:false,synced:false,lines:[],plain:null},lyricsLoading:false,activeLyric:-1,lyricFollow:true,
  loopA:null,loopB:null,seeking:false,retriedLowQ:false,statAcc:0,lastSave:0,drawer:null,hPane:"lyrics",
  playlistView:null,searchResults:[],volume:P.settings.volume??0.9};
let desktopIslandLastAt=0;
function syncDesktopIsland(force=false){
  if(!window.vesperDesktop?.publishIslandState)return;
  const now=Date.now();
  if(!force&&now-desktopIslandLastAt<450)return;
  desktopIslandLastAt=now;
  const track=S.track;
  let lyric="";
  if(P.settings.notifLyrics&&S.lyrics.found){
    if(S.lyrics.synced&&S.lyrics.lines.length){
      const index=S.activeLyric>=0?S.activeLyric:activeLineAt(mt()+(P.settings.lyricsOffset||0));
      lyric=S.lyrics.lines[index]?.text||S.lyrics.lines[0]?.text||"";
      if(index>=0&&S.lyrics.lines[index+1]?.text)lyric+=`\n${S.lyrics.lines[index+1].text}`;
    }else lyric=(S.lyrics.plain||"").split("\n").filter(Boolean).slice(0,2).join("\n");
  }
  window.vesperDesktop.publishIslandState({
    active:!!track,
    playing:!!S.playing,
    title:track?.title||"",
    artist:track?artistOf(track):"",
    artwork:track?.image||track?._alt?.image||"",
    lyric:lyric||(!track?"":"Lyrics unavailable"),
    position:mt(),
    duration:mdur(),
  });
}
if(window.vesperDesktop?.onIslandCommand){
  window.vesperDesktop.onIslandCommand((command)=>{
    if(command==="toggle")togglePlay();
    else if(command==="previous")prevTrack();
    else if(command==="next")nextTrack();
    else if(command==="lyrics"){
      if(isHorizontal())setPane("lyrics");
      else openDrawer("lyrics");
      $("#player").classList.add("open");
    }else if(command==="open")$("#player").classList.add("open");
  });
  // Chromium throttles requestAnimationFrame while the main window is minimized. This keeps
  // timed lyrics in the small always-on-top island current without a high-frequency IPC loop.
  setInterval(()=>syncDesktopIsland(),500);
}
const audio=$("#audio"); audio.crossOrigin="anonymous";
/* Non-CORS media element for streams whose host sends no CORS headers (e.g. Audius). Keeping it
   separate means the WebAudio EQ graph on #audio can never silence those streams. */
const audioPlain=document.createElement("audio"); audioPlain.id="audioPlain"; audioPlain.preload="metadata"; audioPlain.style.display="none"; document.body.appendChild(audioPlain);
let activeAudio=audio;
let nativeYMusic=false,ymusicState={positionMs:0,durationMs:0,playing:false,buffering:false,seekable:false};
function setActiveAudio(el){if(el===activeAudio)return;try{activeAudio.pause()}catch(e){} activeAudio=el}
function applyVolumes(v=S.volume){const vol=clamp(v,0,1);audio.volume=vol;audioPlain.volume=vol;if(nativeYMusic)apiPost("/api/ymusic/command",{command:"volume",value:vol}).catch(()=>{})}
applyVolumes(S.volume);
/* unified media clock: live <audio> element OR offline demo synth */
let demo=null; // {track,t,playing}
function mt(){return demo?demo.t:nativeYMusic?(ymusicState.positionMs||0)/1000:(activeAudio.currentTime||0)}
function mdur(){if(demo)return demo.track.durationSec||0;if(nativeYMusic)return(ymusicState.durationMs||0)/1000||S.durationOverride||S.track?.durationSec||0;const d=activeAudio.duration;return (isFinite(d)&&d>0)?d:(S.durationOverride||S.track?.durationSec||0)}
function isPlayingNow(){return demo?demo.playing:nativeYMusic?!!ymusicState.playing:!activeAudio.paused}
let yMusicPollTimer=null,yMusicEndedHandled=false,yMusicErrorShown="";
function pollYMusicStatus(){
  if(yMusicPollTimer)return;
  yMusicPollTimer=setInterval(async()=>{
    if(!nativeYMusic||sourceKey(S.track)!=="youtube")return;
    try{
      const state=await api("/api/ymusic/status");if(!nativeYMusic)return;
      ymusicState={...ymusicState,...state};
      S.buffering=!!state.buffering;
      if(state.error&&state.error!==yMusicErrorShown){yMusicErrorShown=state.error;toast("Audio playback couldn't continue. Try another track.")}
      if(typeof state.playing==="boolean"&&state.playing!==S.playing)setPlayingUI(state.playing);
      updateTimes();if($("#player").classList.contains("open")||S.playing)updateLyrics();
      if(state.ended&&!yMusicEndedHandled){yMusicEndedHandled=true;handleEnded()}
      if(!state.ended)yMusicEndedHandled=false;
    }catch(e){/* transient local IPC polling errors recover on the next tick */}
  },400);
}
function setPlayingUI(on){
  document.body.classList.toggle("playing",on); S.playing=on;
  updateTransportButtons();
  syncDesktopIsland(true);
}
async function playMedia(){
  if(demo){ensureDemoAudio(demo.track); if(demoCtx&&demoCtx.state==="suspended")await demoCtx.resume().catch(()=>{}); demo.playing=true; setPlayingUI(true); return}
  if(nativeYMusic){try{await apiPost("/api/ymusic/command",{command:"play"});setPlayingUI(true)}catch(e){toast(e.message||"Audio player unavailable")}return}
  try{ if(typeof actx!=="undefined"&&actx&&actx.state==="suspended")actx.resume().catch(()=>{}); await activeAudio.play() }catch(e){toast("Tap play again")}
}
function pauseMedia(){ if(demo){demo.playing=false; setPlayingUI(false); persistQueue(); return} if(nativeYMusic){apiPost("/api/ymusic/command",{command:"pause"}).then(()=>setPlayingUI(false)).catch(()=>toast("Audio player unavailable"));return} activeAudio.pause() }
function seekMedia(sec){
  sec=clamp(+sec||0,0,Math.max(0,mdur()));
  if(demo){demo.t=sec; demoStep=-1; updateTimes(); updateLyrics(true); return}
  if(nativeYMusic){ymusicState.positionMs=Math.round(sec*1000);apiPost("/api/ymusic/command",{command:"seek",positionMs:ymusicState.positionMs}).catch(()=>toast("Audio player unavailable"));updateTimes();return}
  activeAudio.currentTime=sec; updateTimes();
}
function handleEnded(){
  if(S.repeat==="one"){seekMedia(0); playMedia(); return}
  if(!nextTrack(false)) autoplayContinue();
}
/* demo synth: gentle generative melody seeded per track */
let demoCtx=null,demoNodes=null,demoSeq=[],demoStep=-1,demoBase=220;
function hashStr(s){let h=2166136261;for(let i=0;i<String(s).length;i++){h^=String(s).charCodeAt(i);h=Math.imul(h,16777619)}return h>>>0}
function mulberry(seed){return function(){seed|=0;seed=seed+0x6D2B79F5|0;let t=Math.imul(seed^seed>>>15,1|seed);t=t+Math.imul(t^t>>>7,61|t)^t;return((t^t>>>14)>>>0)/4294967296}}
function stopDemoNodes(){if(demoNodes){try{demoNodes.lead.disconnect();demoNodes.sub.disconnect();demoNodes.gain.disconnect();demoNodes.lead.stop()}catch(e){} demoNodes=null}}
function ensureDemoAudio(t){
  if(demoNodes&&demoNodes.trackId===t.id)return;
  stopDemoNodes();
  try{
    demoCtx=demoCtx||new (window.AudioContext||window.webkitAudioContext)();
    const rnd=mulberry(hashStr(t.id));
    const bases=[196,220,233.08,246.94,261.63]; demoBase=bases[Math.floor(rnd()*bases.length)];
    const scale=[0,3,5,7,10,12,15,12,10,7,5,3,0,5,7,10];
    demoSeq=Array.from({length:128},()=>scale[Math.floor(rnd()*scale.length)]);
    const gain=demoCtx.createGain(); gain.gain.value=0;
    const filt=demoCtx.createBiquadFilter(); filt.type="lowpass"; filt.frequency.value=1800;
    const lead=demoCtx.createOscillator(); lead.type="triangle"; lead.frequency.value=demoBase;
    const sub=demoCtx.createOscillator(); sub.type="sine"; sub.frequency.value=demoBase/2;
    const subG=demoCtx.createGain(); subG.gain.value=0.35;
    lead.connect(filt); sub.connect(subG); subG.connect(filt); filt.connect(gain); gain.connect(demoCtx.destination);
    lead.start(); sub.start();
    demoNodes={trackId:t.id,lead,sub,gain}; demoStep=-1;
  }catch(e){demoNodes=null}
}
function demoTick(){
  if(!demo||!demoNodes||!demoCtx)return;
  const step=Math.floor(demo.t/0.45);
  if(demo.playing&&step!==demoStep){
    demoStep=step;
    const semi=demoSeq[step%demoSeq.length]??0;
    const f=demoBase*Math.pow(2,semi/12);
    demoNodes.lead.frequency.setTargetAtTime(f,demoCtx.currentTime,0.04);
  }
  const target=demo.playing?0.14:0;
  demoNodes.gain.gain.setTargetAtTime(target,demoCtx.currentTime,0.08);
}
function startDemoTrack(t){
  stopDemoNodes();
  try{audio.pause();audio.removeAttribute("src");audio.load()}catch(e){}
  try{audioPlain.pause();audioPlain.removeAttribute("src");audioPlain.load()}catch(e){}
  demo={track:t,t:0,playing:false};
  S.bitrate=null; S.durationOverride=t.durationSec||0; S.streamInfo=null;
  applySourceLabels(t,null);
  setPlayingUI(false);
}

/* ============ artwork palette → aura ============ */
function shiftHue(hexShiftBase){return hexShiftBase}
async function applyPalette(url){
  const root=document.documentElement.style;
  if(!P.settings.dynamicTheme||!url){root.setProperty("--a1","#777777");root.setProperty("--a2","#b0b0b0");return}
  try{
    const img=new Image(); img.crossOrigin="anonymous"; img.referrerPolicy="no-referrer";
    await new Promise((res,rej)=>{img.onload=res;img.onerror=rej;img.src=url});
    const c=document.createElement("canvas");c.width=c.height=24;const x=c.getContext("2d");x.drawImage(img,0,0,24,24);
    const d=x.getImageData(0,0,24,24).data; let r=0,g=0,b=0,n=0,vR=0,vG=0,vB=0,vn=0;
    for(let i=0;i<d.length;i+=16){r+=d[i];g+=d[i+1];b+=d[i+2];n++;const sat=Math.max(d[i],d[i+1],d[i+2])-Math.min(d[i],d[i+1],d[i+2]);if(sat>50){vR+=d[i];vG+=d[i+1];vB+=d[i+2];vn++}}
    const avg=vn?[vR/vn,vG/vn,vB/vn]:[r/n,g/n,b/n];
    const css=c2=>`rgb(${c2.map(v=>Math.round(v)).join(",")})`;
    root.setProperty("--a1",css(avg));
    root.setProperty("--a2",css([avg[0]*.72+255*.28,avg[1]*.72+255*.28,avg[2]*.72+255*.28]));
  }catch(e){root.setProperty("--a1","#777777");root.setProperty("--a2","#b0b0b0")}
}

/* ============ track rendering ============ */
const isLiked=id=>P.likes.some(t=>t.id===id);
function artHTML(t,cls=""){const st=t.demoHue?` style="background:linear-gradient(140deg,hsl(${t.demoHue} 65% 42%),#141627 55%,hsl(${(t.demoHue+45)%360} 60% 38%))"`:"";return `<div class="art ${cls}"${st}>${t.image?`<img src="${esc(t.image)}" alt="" loading="lazy" referrerpolicy="no-referrer" onerror="this.remove()">`:`<span class="init">${esc((t.title||"V").trim().charAt(0).toUpperCase())}</span>`}</div>`}
function thumbHTML(t){const st=t.demoHue?` style="background:linear-gradient(140deg,hsl(${t.demoHue} 65% 42%),hsl(${(t.demoHue+45)%360} 60% 38%))"`:"";return `<div class="thumb"${st}>${t.image?`<img src="${esc(t.image)}" alt="" loading="lazy" referrerpolicy="no-referrer" onerror="this.remove()">`:`${esc((t.title||"V").trim().charAt(0).toUpperCase())}`}</div>`}
function rowHTML(t,i,queue){const cur=S.track&&S.track.id===t.id;const a=artistOf(t);return `<div class="trow ${cur?"playing":""}" data-qi="${i}">
  <span class="num">${String(i+1).padStart(2,"0")}</span>${thumbHTML(t)}
  <div class="meta"><h4>${esc(t.title)}</h4><p>${esc(a||"Unknown artist")}${t.album?` · ${esc(t.album)}`:""}</p></div>
  ${sourceBadgeHTML(t)}
  <span class="eqbars"><i></i><i></i><i></i></span><span class="dur">${t.durationSec?fmt(t.durationSec):""}</span>
  <button class="like ${isLiked(t.id)?"on":""}" data-like="${esc(t.id)}" title="Like">${isLiked(t.id)?"♥":"♡"}</button></div>`}
function cardHTML(t,i,queue){return `<button class="card glass" data-card="${i}">${artHTML(t)}<h4>${esc(t.title)}</h4><p>${esc(artistOf(t)||"")}</p></button>`}
function bindTrackClicks(scope){
  scope.querySelectorAll("[data-card]").forEach(el=>el.addEventListener("click",()=>playQueue(scope._queue||S.queue,+el.dataset.card,true,false,scope._mixArtists)));
  scope.querySelectorAll("[data-like]").forEach(el=>el.addEventListener("click",e=>{e.stopPropagation();toggleLikeById(el.dataset.like)}));
}
function renderList(el,list,mixArtists=false){registerTracks(list);el._queue=list;el._mixArtists=mixArtists;el.innerHTML=list.length?list.map((t,i)=>{const w=document.createElement("div");w.innerHTML=rowHTML(t,i);const r=w.firstElementChild;r.dataset.q=JSON.stringify(list.map(x=>x.id));return r.outerHTML}).join(""):`<div class="empty"><span class="serif">Nothing here yet</span>Try a search, or press play somewhere.</div>`;bindTrackClicks(el);
  // clicks resolve queue by ids captured in dataset via lookup map
  el.querySelectorAll("[data-qi]").forEach(r=>r.addEventListener("click",e=>{if(e.target.closest("[data-like]")||e.target.closest("button"))return;const ids=JSON.parse(r.dataset.q);const q=ids.map(id=>findTrack(id,list)).filter(Boolean);playQueue(q,+r.dataset.qi,true,false,el._mixArtists)}));
}
const trackCache=new Map();
function findTrack(id,fallback){return trackCache.get(id)||offlineTracks.find(t=>t.id===id)||(fallback||[]).find(t=>t.id===id)}
function registerTracks(list){(list||[]).forEach(t=>{if(t&&t.id)trackCache.set(t.id,t)}); (P.likes||[]).forEach(t=>trackCache.set(t.id,t)); (P.recent||[]).forEach(t=>trackCache.set(t.id,t)); (P.lastQueue||[]).forEach(t=>trackCache.set(t.id,t)); P.playlists.forEach(p=>(p.tracks||[]).forEach(t=>trackCache.set(t.id,t)))}

/* ============ likes / stats ============ */
function toggleLike(t){
  if(isLiked(t.id)){P.likes=P.likes.filter(x=>x.id!==t.id);toast("Removed from Liked Songs")}
  else{P.likes=[t,...P.likes];toast("Added to Liked Songs ♥")}
  save();refreshTrackBits();renderLibrary();renderHomeBits();
}
function toggleLikeById(id){const t=findTrack(id)||S.track;if(t&&t.id===id)toggleLike(t)}
function recordPlay(t){
  if(!P.settings.history)return;
  const meta=t._alt||t;
  P.totalPlays++; P.recent=[t,...P.recent.filter(x=>x.id!==t.id)].slice(0,24);
  const c=P.playCounts[t.id]||{count:0,track:t}; c.count++; c.track=t; P.playCounts[t.id]=c;
  const primary=primaryArtist(meta);
  if(primary&&primary!=="Local Artist"){const a=P.artistStats[primary]||{name:primary,count:0,imageUrl:meta.image||null};a.count++;a.imageUrl=meta.image||a.imageUrl;P.artistStats[primary]=a}
  save();
}
function addListeningTime(sec){
  if(!P.settings.history)return;
  const today=new Date().toISOString().slice(0,10);
  P.dailyActivity[today]=(P.dailyActivity[today]||0)+sec; P.totalSeconds+=sec; save();
}
function updateStreak(){
  if(!P.settings.history)return;
  const today=new Date().toISOString().slice(0,10), y=new Date(Date.now()-864e5).toISOString().slice(0,10);
  if(P.streakLastDate===today)return;
  P.streakCount=P.streakLastDate===y?P.streakCount+1:1; P.streakLastDate=today; save();
}

/* ============ playback core ============ */
let currentObjectUrl=null;
async function resolveSong(t){
  if(t.source==="offline"||t._offline){
    const o=offlineTracks.find(x=>x.id===t.id);if(!o)throw new Error("Offline file missing");
    if(currentObjectUrl){try{URL.revokeObjectURL(currentObjectUrl)}catch(e){}}
    currentObjectUrl=URL.createObjectURL(o.blob);
    return{url:currentObjectUrl,bitrate:null,cors:true,alt:null,source:"offline"};
  }
  const k=sourceKey(t);
  if(k==="youtube")return{native:true,bitrate:null,cors:false,alt:null,source:"youtube"};
  try{
    const d=await api("/api/song",{id:t.id,quality:P.quality});
    if(!d||!d.url)throw new Error("no playable stream");
    return{url:d.url,bitrate:d.bitrateKbps??null,cors:isSaavnUrl(d.url),alt:null,source:d.source||k};
  }catch(err){
    if(k==="audius"&&t.streamUrl)return{url:t.streamUrl,bitrate:null,cors:false,alt:null,source:"audius"};
    throw err;
  }
}
function coreTitle(s){
  return String(s||"").replace(/\([^)]*\)|\[[^\]]*\]/g," ").split(" - ")[0].split("|")[0]
    .replace(/\b(official|video|lyrics?|full song|audio|4k|8k|hd|music video|song)\b/gi," ")
    .replace(/[^\p{L}\p{N}]+/gu," ").trim().toLowerCase();
}
async function playQueue(list,idx,open=false,allowAnchorRepeat=false,mixArtists=false){
  list=(list||[]).filter(Boolean); if(!list.length)return;
  idx=clamp(idx,0,list.length-1);
  if(mixArtists){const seed=list[idx];const pool=[...list,...tasteMix(),...(S.home?.latest||[]),...(S.home?.trending||[]),...(S.home?.global||[]),...(S.home?.chill||[])];list=radioQueue(seed,pool);idx=0;allowAnchorRepeat=true}
  if(!allowAnchorRepeat){
    const rotated=[...list.slice(idx),...list.slice(0,idx)];
    const seen=new Set();
    list=rotated.filter(t=>{const k=coreTitle(t.title);if(!k)return true;if(seen.has(k))return false;seen.add(k);return true});
    if(!list.length)return;
    idx=0;
  }
  S.queue=list;S.qi=idx;registerTracks(list);
  if(open)$("#player").classList.add("open");
  await loadTrack(list[idx],true);
  persistQueue();
}
async function loadTrack(t,autoplay){
  if(nativeYMusic&&sourceKey(t)!=="youtube")apiPost("/api/ymusic/command",{command:"stop"}).catch(()=>{});
  nativeYMusic=false;ymusicState={positionMs:0,durationMs:0,playing:false,buffering:false,seekable:false};
  S.track=t;S.retriedLowQ=false;S.activeLyric=-1;S.lyrics={found:false,synced:false,lines:[],plain:null};S.lyricsLoading=true;
  syncDesktopIsland(true);
  S.loopA=S.loopB=null;S.streamInfo=null;S.streamUrl="";
  armTick();
  updatePlayerUI(); renderLyrics(); syncMediaSession(); applySourceLabels(t,null); applyVolumes(S.volume);
  if(t.demo){
    startDemoTrack(t);
    if(autoplay)await playMedia();
    recordPlay(t); fetchLyrics(t); applyPalette(null); updatePlayerUI(); return;
  }
  demo=null; stopDemoNodes();
  if(sourceKey(t)==="youtube"){
    nativeYMusic=true;
    try{audio.pause();audioPlain.pause();audio.removeAttribute("src");audioPlain.removeAttribute("src");audio.load();audioPlain.load()}catch(e){}
    S.streamInfo={native:true,bitrate:null,source:"youtube"};S.bitrate=null;S.durationOverride=t.durationSec||0;
    applySourceLabels(t,S.streamInfo);applyPalette(t.image);updatePlayerUI();renderLyrics();
    try{
      await apiPost("/api/ymusic/command",{command:"load",id:t.id,title:t.title,artist:artistOf(t),artwork:t.image||"",durationMs:t.durationSec?Math.round(t.durationSec*1000):undefined,playWhenReady:!!autoplay});
      if(S.track!==t)return;
      await Promise.all([
        apiPost("/api/ymusic/command",{command:"volume",value:S.volume}),
        apiPost("/api/ymusic/command",{command:"speed",value:S.speeds[S.speedIdx]||1}),
      ]);
      setPlayingUI(!!autoplay);recordPlay(t);fetchLyrics(t);persistQueue();pollYMusicStatus();
    }catch(error){
      if(S.track!==t)return;
      nativeYMusic=false;ymusicState.playing=false;S.lyricsLoading=false;renderLyrics();setPlayingUI(false);
      toast(`This audio stream couldn't start: ${error.message||"player unavailable"}`);
    }
    return;
  }
  let r=null,lastErr=null,autoRetried=false;
  for(let attempt=0;attempt<2&&!r;attempt++){
    try{r=await resolveSong(t)}
    catch(e){
      lastErr=e;
      if(!autoRetried&&P.quality!=="auto"){
        autoRetried=true;S.retriedLowQ=true;const old=P.quality;P.quality="auto";
        try{r=await resolveSong(t);if(r)toast("Playing at Auto quality")}catch(e2){lastErr=e2;P.quality=old}
      }
    }
  }
  if(S.track!==t)return;
  if(!r){
    S.lyricsLoading=false;renderLyrics();updateLyricPill();setPlayingUI(false);
      toast(`Couldn't stream “${t.title}” — ${lastErr?.message||"tap again or try another song"}`);
    return;
  }
  t._alt=r.alt||null; S.streamInfo=r; S.bitrate=r.bitrate; S.durationOverride=(r.alt&&r.alt.durationSec)||t.durationSec||0;
  if(r.alt&&!t.image&&r.alt.image)t.image=r.alt.image;
  const el=r.cors?audio:audioPlain; setActiveAudio(el);
  const other=el===audio?audioPlain:audio;
  try{other.pause();other.removeAttribute("src");other.load()}catch(e){}
  el.playbackRate=S.speeds[S.speedIdx]||1;
  el.src=r.url; S.streamUrl=r.url;
  updatePlayerUI(); renderLyrics(); applySourceLabels(t,r);
  if(autoplay){await playMedia()}
  recordPlay(t);
  fetchLyrics(t);
  applyPalette((r.alt&&r.alt.image)||t.image);
  persistQueue();
}
function persistQueue(){
  if(!S.track)return;
  P.lastQueue=S.queue.slice(0,100);P.lastQueueIndex=S.qi;P.lastPositionMs=Math.round(mt()*1000);save();
}
async function fetchLyrics(t){
  if(t.demo){
    const src=(hashStr(t.id)%2)?DEMO_LINES_B:DEMO_LINES_A;
    const dur=t.durationSec||48, step=dur/(src.length+2);
    S.lyrics={found:true,synced:true,plain:null,lines:src.map((text,i)=>({time:+(4+i*step).toFixed(2),text}))};
    S.lyricsLoading=false; renderLyrics(); updateLyricPill(); return;
  }
  if(t._offline||sourceKey(t)==="offline"){S.lyrics={found:false,synced:false,lines:[],plain:null};S.lyricsLoading=false;renderLyrics();return}
  const m=t._alt||t;
  try{
    const d=await api("/api/lyrics",{title:m.title||t.title,artist:primaryArtist(m),album:m.album||t.album,duration:m.durationSec||t.durationSec});
    if(S.track&&S.track.id!==t.id)return;
    S.lyrics={found:!!d.found,synced:!!d.synced,lines:(d.lines||[]).map(l=>({time:l.time??l.timeSec??0,text:l.text})).filter(l=>l.text!==undefined),plain:d.plain||null};
  }catch(e){if(S.track&&S.track.id===t.id)S.lyrics={found:false,synced:false,lines:[],plain:null}}
  S.lyricsLoading=false; renderLyrics();
  if(!S.lyrics.synced&&isHorizontal())setPane("controls"); else if(isHorizontal()&&S.hPane==="controls"&&S.lyrics.synced)setPane("lyrics");
  updateLyricPill();
  syncDesktopIsland(true);
}
function togglePlay(){
  if(!S.track){const first=(S.home?.latest||[])[0]||P.recent[0]||offlineTracks[0];if(first)playQueue(S.home?.latest?.length?S.home.latest:[first],0,false);return}
  if(isPlayingNow())pauseMedia();else playMedia();
}
function nextTrack(manual=true){
  if(!S.queue.length)return false;
  let n;
  if(S.shuffle&&S.queue.length>1){do{n=Math.floor(Math.random()*S.queue.length)}while(n===S.qi)}
  else{n=S.qi+1;if(n>=S.queue.length){if(S.repeat==="all")n=0;else{if(manual)toast("End of queue");return false}}}
  S.qi=n; loadTrack(S.queue[n],true).then(persistQueue); if(S.queue.length-S.qi<=4)refillQueueIfNeeded(); return true;
}
const liveOnly=list=>(list||[]).filter(t=>t&&t.mediaKind!=="video"&&sourceKey(t)!=="youtube");
const SPECIAL_AUDIO=/\b(instrumental|karaoke|backing track|no vocals?|only[\s-]*vocals?|vocals?[\s-]*only|acapella|a cappella|stems?)\b/i;
function isSpecialAudio(t){return SPECIAL_AUDIO.test(`${t?.title||""} ${t?.album||""}`)}
function requestedSpecialAudio(q){return SPECIAL_AUDIO.test(q||"")}
function filterAudioIntent(list,q=""){
  if(!requestedSpecialAudio(q))return (list||[]).filter(t=>!isSpecialAudio(t));
  const terms=String(q).toLowerCase();
  const wantsInstrumental=/instrumental|karaoke|backing track|no vocals?/.test(terms);
  const wantsVocalOnly=/only[\s-]*vocals?|vocals?[\s-]*only|acapella|a cappella/.test(terms);
  return (list||[]).filter(t=>isSpecialAudio(t)&&(!wantsInstrumental||/instrumental|karaoke|backing track|no vocals?/i.test(`${t.title} ${t.album||""}`))&&(!wantsVocalOnly||/only[\s-]*vocals?|vocals?[\s-]*only|acapella|a cappella/i.test(`${t.title} ${t.album||""}`)));
}
function radioQueue(seed,candidates){
  const seedKey=coreTitle(seed?.title), seedArtist=primaryArtist(seed).toLowerCase();
  const seen=new Set([seedKey]); const byArtist=new Map();
  for(const t of filterAudioIntent(candidates)){
    const key=coreTitle(t.title), artist=primaryArtist(t).toLowerCase();
    if(!key||seen.has(key)||key===seedKey||artist===seedArtist)continue;
    seen.add(key); if(!byArtist.has(artist))byArtist.set(artist,[]); byArtist.get(artist).push(t);
  }
  const artists=[...byArtist.keys()]; const picks=[];
  while(artists.length&&picks.length<18){
    const artist=artists.shift(), track=byArtist.get(artist)?.shift();
    if(track)picks.push(track); if(byArtist.get(artist)?.length)artists.push(artist);
  }
  if(!picks.length)return [seed];
  // Radio has a light recurring anchor every three discoveries, never immediate repeat.
  const queue=[seed]; picks.forEach((t,i)=>{queue.push(t);if((i+1)%3===0)queue.push(seed)});
  return queue;
}
async function autoplayContinue(){
  if(!S.track)return false;
  let list=[];
  if(API&&!S.track.demo){
    try{const q=`${primaryArtist(S.track)} similar songs`;const d=await api("/api/search",{q,n:32});list=audioList(d.results)}catch(e){}
  }
  const pool=[...list,...tasteMix(),...(S.home?.latest||[]),...(S.home?.trending||[]),...(S.home?.global||[]),...(S.home?.chill||[])];
  const queue=radioQueue(S.track,pool);
  if(queue.length<2)return false;
  S.queue=[...S.queue,...queue.slice(1)]; S.qi=S.queue.length-queue.length+1;
  await loadTrack(S.queue[S.qi],true); persistQueue(); return true;
}
let queueRefillPending=false;
async function refillQueueIfNeeded(){
  if(queueRefillPending||!S.track||S.queue.length-S.qi>4)return;
  queueRefillPending=true;
  try{
    let discovered=[];
    if(API&&!S.track.demo){try{const d=await api("/api/search",{q:`${primaryArtist(S.track)} songs`,n:36});discovered=audioList(d.results)}catch(e){}}
    const pool=[...discovered,...tasteMix(),...(S.home?.latest||[]),...(S.home?.trending||[]),...(S.home?.global||[]),...(S.home?.chill||[])];
    const batch=radioQueue(S.track,pool).slice(1);
    if(batch.length){registerTracks(batch);S.queue.push(...batch);persistQueue();renderQueue()}
  }finally{queueRefillPending=false}
}
async function shareTrack(){
  const t=S.track; if(!t)return;
  const text=`${t.title} — ${t.artist||""}`;
  const url=t.pageUrl||location.href;
  try{ if(navigator.share){await navigator.share({title:t.title,text,url});return} }catch(e){if(e.name==="AbortError")return}
  try{await navigator.clipboard.writeText(text+" "+url);toast("Link copied to clipboard")}catch(e){toast(text)}
}
async function startRadio(){
  const t=S.track; if(!t){toast("Play a song first");return}
  const primary=primaryArtist(t)||t.title;
  let list=[];
  if(API&&!t.demo){try{const d=await api("/api/search",{q:`${primary} similar artists songs`,n:32});list=audioList(d.results)}catch(e){}}
  const pool=[...list,...tasteMix(),...(S.home?.latest||[]),...(S.home?.trending||[]),...(S.home?.global||[]),...(S.home?.chill||[])];
  const queue=radioQueue(t,pool);
  if(queue.length<2){toast("Not enough different songs for this radio yet");return}
  registerTracks(queue); playQueue(queue,0,true,true); toast(`Radio · ${primary}`);
}
function prevTrack(){
  if(!S.queue.length)return;
  if(mt()>3){seekMedia(0);return}
  let n=S.qi-1; if(n<0)n=S.queue.length-1;
  S.qi=n; loadTrack(S.queue[n],true).then(persistQueue);
}
function seekFrac(f){seekMedia(clamp(f,0,1)*mdur())}
function cycleSpeed(){S.speedIdx=(S.speedIdx+1)%S.speeds.length;audio.playbackRate=S.speeds[S.speedIdx];audioPlain.playbackRate=S.speeds[S.speedIdx];if(nativeYMusic)apiPost("/api/ymusic/command",{command:"speed",value:S.speeds[S.speedIdx]}).catch(()=>toast("Audio player unavailable"));if(demo)demoStep=-1;toast("Speed "+S.speeds[S.speedIdx]+"×");updateTransportButtons()}
function cycleRepeat(){S.repeat=S.repeat==="off"?"all":S.repeat==="all"?"one":"off";toast("Repeat "+S.repeat);updateTransportButtons()}
function toggleShuffle(){S.shuffle=!S.shuffle;toast(S.shuffle?"Shuffle on":"Shuffle off");updateTransportButtons()}
function cycleSleep(){
  const steps=[0,15,30,60];const i=steps.indexOf(S.sleepMin);S.sleepMin=steps[(i+1)%steps.length];
  if(S.sleepMin>0){S.sleepEndAt=Date.now()+S.sleepMin*60000;toast(`Sleep timer · ${S.sleepMin} min`)}else toast("Sleep timer off");
  updateTransportButtons();
}
function cycleAB(){
  if(S.loopA==null){S.loopA=mt();S.loopB=null;toast("A–B loop: point A set")}
  else if(S.loopB==null){if(mt()<=S.loopA+0.5){S.loopA=null;toast("Point B must follow A")}else{S.loopB=mt();toast("A–B loop active")}}
  else{S.loopA=S.loopB=null;toast("A–B loop off")}
  updateTransportButtons();
}

/* audio events (both media elements) */
function bindMediaEvents(el){
  el.addEventListener("play",()=>{if(el===activeAudio)setPlayingUI(true)});
  el.addEventListener("pause",()=>{if(el===activeAudio&&!demo){setPlayingUI(false);persistQueue()}});
  el.addEventListener("loadedmetadata",()=>{if(el===activeAudio)updateTimes()});
  el.addEventListener("ended",()=>{if(el===activeAudio&&!demo)handleEnded()});
  el.addEventListener("error",()=>{if(el!==activeAudio||!S.track||demo)return;onMediaError(el)});
  el.addEventListener("timeupdate",()=>{if(el===activeAudio&&!S.seeking)updateTimes()});
}
bindMediaEvents(audio); bindMediaEvents(audioPlain);
function onMediaError(el){
  if(!S.track||!S.streamUrl)return;
  if(el===audio&&S.plainRetryFor!==S.track.id){
    S.plainRetryFor=S.track.id;setActiveAudio(audioPlain);
    audioPlain.src=S.streamUrl;audioPlain.playbackRate=S.speeds[S.speedIdx]||1;
    const p=audioPlain.play();if(p&&p.catch)p.catch(()=>{});
    toast("Switched stream to compatibility audio");return;
  }
  toast(`Couldn't play “${S.track.title}” — stream error`);setPlayingUI(false);
}
/* ============ EQ (real WebAudio processing for supported streams) ============ */
let actx=null,eqNodes=[],analyser=null,eqSource=null;
function ensureEQ(){
  if(actx)return true;
  try{
    actx=new (window.AudioContext||window.webkitAudioContext)();
    eqSource=actx.createMediaElementSource(audio);
    analyser=actx.createAnalyser(); analyser.fftSize=128;
    const specs=[[60,"lowshelf"],[230,"peaking"],[910,"peaking"],[3600,"peaking"],[14000,"highshelf"]];
    eqNodes=specs.map(([freq,type])=>{const b=actx.createBiquadFilter();b.type=type;b.frequency.value=freq;b.Q.value=type==="peaking"?1.1:0.7;return b});
    let node=eqSource; eqNodes.forEach(n=>{node.connect(n);node=n}); node.connect(analyser); analyser.connect(actx.destination);
    applyEQ(); return true;
  }catch(e){console.warn("EQ unavailable",e);return false}
}
function applyEQ(){if(!actx)return;eqNodes.forEach((n,i)=>n.gain.setTargetAtTime(P.settings.equEnabled?(P.settings.eqGains[i]||0):0,actx.currentTime,0.05))}

/* ============ UI update: player chrome ============ */
function isHorizontal(){return window.matchMedia("(orientation: landscape) and (min-width:700px)").matches || !!window.vesperDesktop?.isDesktop}
function syncTonearm(){
  const arm=$("#tonearm"); if(!arm)return;
  const dur=mdur();
  let a=24;
  if(dur>0){const f=clamp(mt()/dur,0,1);a=24+Math.sin(f*6.28318)*14;}
  arm.style.transform=`rotate(${a}deg)`;
}
function updatePlayerUI(){
  const t=S.track; if(!t)return;
  const a=artistOf(t)||"Unknown artist";
  $("#plTitle").textContent=t.title; $("#plArtist").textContent=a;
  $("#plTitleH").textContent=t.title; $("#plArtistH").textContent=a;
  $("#miniTitle").textContent=t.title; $("#miniArtist").textContent=a+(t.album?` · ${t.album}`:"");
  applySourceLabels(t,S.streamInfo);
  $("#artInit").textContent=(t.title||"V").trim().charAt(0).toUpperCase();
  const img=$("#artImg"),vimg=$("#vinylImg");
  if(t.image){img.src=t.image;img.style.display="";vimg.src=t.image;vimg.style.display=""}else{img.style.display="none";vimg.style.display="none"}
  const mt=$("#miniThumb"); mt.innerHTML=t.image?`<img src="${esc(t.image)}" referrerpolicy="no-referrer" onerror="this.remove()">`:`${esc((t.title||"V").charAt(0))}`;
  $("#miniplayer").classList.add("show");
  $("#plLike").textContent=isLiked(t.id)?"♥":"♡"; $("#plLike").classList.toggle("on",isLiked(t.id));
  $("#plLike").style.color=isLiked(t.id)?"#ff7aa8":"";
  $("#miniLike").textContent=isLiked(t.id)?"♥":"♡"; $("#miniLike").classList.toggle("on",isLiked(t.id));
  const hl=$("#hLike"); if(hl){hl.textContent=isLiked(t.id)?"♥ Liked":"♡ Like";hl.classList.toggle("on",isLiked(t.id))}
  $("#plBackdrop").style.backgroundImage=t.image?`url("${t.image}")`:"";
  buildPeaks(t); lastWaveKey="";
  syncTonearm();
  updateTransportButtons(); updateTimes(); updateLyricPill(); refreshTrackBits(); renderUpNext();
}
function refreshTrackBits(){
  const cur=S.track?S.track.id:null;
  $$(".trow").forEach(r=>{
    let ids=null;
    if(r.dataset.q){try{ids=JSON.parse(r.dataset.q)}catch(_){ids=null}}
    r.classList.toggle("playing",!!cur&&ids&&ids.includes(cur));
  });
  if(S.track){$("#plLike").textContent=isLiked(S.track.id)?"♥":"♡";$("#plLike").style.color=isLiked(S.track.id)?"#ff7aa8":"";$("#miniLike").textContent=isLiked(S.track.id)?"♥":"♡";$("#miniLike").classList.toggle("on",isLiked(S.track.id))}
  $$("[data-like]").forEach(b=>{b.classList.toggle("on",isLiked(b.dataset.like));b.textContent=isLiked(b.dataset.like)?"♥":"♡"});
}
const IC={
 play:'<svg viewBox="0 0 24 24" fill="currentColor"><path d="M8 5v14l11-7z"/></svg>',
 pause:'<svg viewBox="0 0 24 24" fill="currentColor"><rect x="6" y="5" width="4" height="14" rx="1.2"/><rect x="14" y="5" width="4" height="14" rx="1.2"/></svg>',
 next:'<svg viewBox="0 0 24 24" fill="currentColor"><path d="M6 6l8 6-8 6z"/><rect x="15.8" y="6" width="2.6" height="12" rx="1.2"/></svg>',
 prev:'<svg viewBox="0 0 24 24" fill="currentColor"><path d="M18 6l-8 6 8 6z"/><rect x="5.6" y="6" width="2.6" height="12" rx="1.2"/></svg>',
 shuffle:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M16 3h5v5"/><path d="M4 20 21 3"/><path d="M21 16v5h-5"/><path d="m15 15 6 6"/><path d="M4 4l5 5"/></svg>',
 repeat:'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m17 2 4 4-4 4"/><path d="M3 11v-1a4 4 0 0 1 4-4h14"/><path d="m7 22-4-4 4-4"/><path d="M21 13v1a4 4 0 0 1-4 4H3"/></svg>'
};
function transportHTML(idPrefix){
  return `<button class="tp ${S.shuffle?"on":""}" data-act="shuffle" title="Shuffle" aria-label="Shuffle">${IC.shuffle}</button>
  <button class="tp" data-act="prev" title="Previous" aria-label="Previous track">${IC.prev}</button>
  <button class="bigplay tp" data-act="toggle" title="Play / pause" aria-label="Play or pause">${S.playing?IC.pause:IC.play}</button>
  <button class="tp" data-act="next" title="Next" aria-label="Next track">${IC.next}</button>
  <button class="tp ${S.repeat!=="off"?"on":""}" data-act="repeat" title="Repeat" aria-label="Repeat" style="position:relative">${IC.repeat}${S.repeat==="one"?'<span style="position:absolute;top:4px;right:5px;font-size:9px;font-weight:800">1</span>':""}</button>`;
}
function updateTransportButtons(){
  $$("#transportV,#transportH").forEach(el=>el.innerHTML=transportHTML());
  $$("#miniPlay").forEach(b=>b.innerHTML=S.playing?IC.pause:IC.play);
  renderDockRow(); renderControlsPane(); renderUpNext();
}
function upNextTrack(){
  if(!S.queue.length||S.qi<0)return null;
  if(S.repeat==="one")return S.queue[S.qi];
  let n;
  if(S.shuffle&&S.queue.length>1)n=(S.qi+1)%S.queue.length;
  else{n=S.qi+1;if(n>=S.queue.length){if(S.repeat==="all")n=0;else return null}}
  return S.queue[n]||null;
}
function renderUpNext(){
  const t=upNextTrack();
  ["#upNext","#upNextH"].forEach(sel=>{
    const el=$(sel); if(!el)return;
    if(!t){el.style.display="none";return}
    el.style.display="";
    el.innerHTML=`<span class="athumb">${t.image?`<img src="${esc(t.image)}" referrerpolicy="no-referrer" onerror="this.remove()">`:esc((t.title||"V").charAt(0))}</span><span style="flex:1;min-width:0"><span class="eyebrow" style="font-size:8.5px">Up next</span><h5>${esc(t.title)}</h5><p>${esc(t.artist||"")}</p></span><span style="color:var(--gold)">⏭</span>`;
  });
}
function renderDockRow(){
  const sleep=S.sleepMin?`${S.sleepMin}m`:"Timer";
  const html=`
    <button class="dockbtn glass ${S.drawer==="lyrics"?"on":""}" data-dock="lyrics"><span class="ic">♪</span>Lyrics</button>
    <button class="dockbtn glass ${S.drawer==="eq"?"on":""}" data-dock="eq"><span class="ic">≋</span>EQ</button>
    <button class="dockbtn glass" data-dock="speed"><span class="ic">${S.speeds[S.speedIdx]}×</span>Speed</button>
    <button class="dockbtn glass ${S.sleepMin?"on":""}" data-dock="sleep"><span class="ic">☾</span>${S.sleepMin?sleep:"Timer"}</button>
    <button class="dockbtn glass ${S.drawer==="queue"?"on":""}" data-dock="queue"><span class="ic">☰</span>Queue</button>`;
  ["#dockRow","#dockRowH"].forEach(sel=>{const el=$(sel); if(el)el.innerHTML=html});
  $$("#dockRow [data-dock], #dockRowH [data-dock]").forEach(b=>b.addEventListener("click",()=>dockAction(b.dataset.dock)));
}
function dockAction(a){
  if(a==="speed")return cycleSpeed();
  if(a==="sleep")return cycleSleep();
  if(isHorizontal())setPane(a);else openDrawer(S.drawer===a?null:a);
}
function movePaneInto(paneEl,target){target.appendChild(paneEl);paneEl.style.display=""}
function openDrawer(which){
  S.drawer=which;
  const d=$("#drawer");
  ["#paneLyrics","#paneQueue","#paneEQ","#paneControls"].forEach(s=>{const e=$(s);if(e){e.classList.remove("on");e.style.display="none"}});
  if(!which){d.classList.remove("open")}
  else{
    const map={lyrics:"#paneLyrics",queue:"#paneQueue",eq:"#paneEQ"};
    const el=$(map[which]); if(!el){return}
    movePaneInto(el,$("#drawerBody"));
    el.classList.add("on"); el.style.display="";
    d.classList.add("open");
    if(which==="lyrics")renderLyrics(); if(which==="queue")renderQueue(); if(which==="eq")renderEQ();
  }
  renderDockRow();
}
function setPane(name){
  S.hPane=name;
  $$("#hTabs button").forEach(b=>b.classList.toggle("on",b.dataset.pane===name));
  const map={lyrics:"#paneLyrics",controls:"#paneControls",queue:"#paneQueue",eq:"#paneEQ"};
  const pageName={lyrics:"Lyrics",controls:"Controls",queue:"Queue",eq:"EQ"}[name]||"Lyrics";
  const page=$("#hPage"+pageName);
  $$(".pane").forEach(p=>{p.classList.remove("on");p.style.display="none"});
  movePaneInto($(map[name]),page);
  $(map[name]).classList.add("on");
  ["Lyrics","Controls","Queue","EQ"].forEach(n=>$("#hPage"+n).style.display=n===pageName?"":"none");
  if(name==="lyrics")renderLyrics(); if(name==="queue")renderQueue(); if(name==="eq")renderEQ(); if(name==="controls")renderControlsPane();
}
/* waveform seek (peaks are seeded per track — a visual map, drag to seek) */
let wavePeaks=[],lastWaveKey="",lastWaveProg=-1;
function buildPeaks(t){
  const rnd=mulberry(hashStr(t.id||"vesper"));
  wavePeaks=Array.from({length:96},(_,i)=>{const base=.3+rnd()*.62;return clamp(base+(i>0?(wavePeaks[i-1]||base)*.18:0),.12,1)});
  lastWaveProg=-1;
}
function drawWave(cv,frac){
  if(!cv||!cv.clientWidth)return;
  const key=cv.id+":"+cv.clientWidth+"x"+cv.clientHeight;
  const progKey=Math.round(frac*400);
  if(cv._wk===key&&cv._wp===progKey)return;
  cv._wk=key; cv._wp=progKey;
  const dpr=Math.min(2,window.devicePixelRatio||1);
  const W=cv.clientWidth,H=cv.clientHeight;
  if(cv.width!==Math.round(W*dpr)){cv.width=Math.round(W*dpr);cv.height=Math.round(H*dpr)}
  const x=cv.getContext("2d"); x.setTransform(dpr,0,0,dpr,0,0); x.clearRect(0,0,W,H);
  const n=wavePeaks.length||96, bw=W/n;
  for(let i=0;i<n;i++){
    const p=wavePeaks[i]||.4, h=Math.max(5,p*(H-16));
    const played=(i+.5)/n<=frac;
    x.fillStyle=played?"#c9a86a":"rgba(244,239,228,.28)";
    const bx=i*bw+bw*.22, by=(H-h)/2, br=Math.min(3,bw*.4);
    x.beginPath(); x.roundRect(bx,by,Math.max(2,bw*.56),h,br); x.fill();
  }
  const px=frac*W;
  x.fillStyle="#f4efe4"; x.beginPath(); x.arc(px,H/2,4.5,0,7); x.fill();
  x.strokeStyle="rgba(201,168,106,.9)"; x.lineWidth=2; x.beginPath(); x.moveTo(px,4); x.lineTo(px,H-4); x.stroke();
  cv.setAttribute("aria-valuenow",String(Math.round(frac*100)));
}
function updateTimes(){
  const cur=mt(), dur=mdur();
  const frac=dur?clamp(cur/dur,0,1):0;
  ["V","H"].forEach(s=>{
    const c=$("#tCur"+s),d=$("#tDur"+s); if(c)c.textContent=fmt(cur); if(d)d.textContent=fmt(dur);
    drawWave($("#wave"+s),frac);
  });
  $("#miniProgFill").style.width=(frac*100)+"%";
}
function wireWave(cv){
  if(!cv)return;
  let drag=false;
  const toFrac=e=>{const r=cv.getBoundingClientRect();return clamp((e.clientX-r.left)/r.width,0,1)};
  cv.addEventListener("pointerdown",e=>{drag=true;vizActive=true;cv.setPointerCapture(e.pointerId);seekFrac(toFrac(e))});
  cv.addEventListener("pointermove",e=>{if(drag){vizActive=true;seekFrac(toFrac(e))}});
  cv.addEventListener("pointerup",()=>{drag=false;vizActive=false});
  cv.addEventListener("keydown",e=>{
    if(e.key==="Home"){e.preventDefault();seekMedia(0)}
    if(e.key==="End"){e.preventDefault();seekMedia(mdur())}
  });
}
function wireVinyl(){
  const w=$("#vinylwrap"); if(!w)return;
  w.addEventListener("pointerdown",e=>{
    const r=w.getBoundingClientRect();
    const f=clamp((e.clientX-r.left)/r.width,0,1);
    seekFrac(f);
  });
}
function syncMediaSession(){
  if(!("mediaSession" in navigator)||!S.track)return;
  const m=S.track._alt||S.track; const art=m.image||S.track.image;
  try{
    navigator.mediaSession.metadata=new MediaMetadata({title:m.title||S.track.title,artist:artistOf(m)||artistOf(S.track),album:m.album||"",artwork:art?[{src:art,sizes:"500x500",type:"image/jpeg"}]:[]});
    navigator.mediaSession.setActionHandler("play",()=>playMedia()); navigator.mediaSession.setActionHandler("pause",()=>pauseMedia());
    navigator.mediaSession.setActionHandler("nexttrack",()=>nextTrack()); navigator.mediaSession.setActionHandler("previoustrack",()=>prevTrack());
    navigator.mediaSession.setActionHandler("seekto",(d)=>{if(d.seekTime!=null)seekMedia(d.seekTime)});
  }catch(e){}
}

/* ============ panes content ============ */
function renderControlsPane(){
  const el=$("#paneControls"); if(!el)return;
  const sleepLeft=S.sleepMin?Math.max(0,Math.round((S.sleepEndAt-Date.now())/1000)):0;
  const k=S.track?sourceKey(S.track):"jiosaavn";
  const savedOff=!!(S.track&&offlineTracks.some(x=>x.id===S.track.id));
  const badge=k==="offline"?"OFFLINE":k==="demo"?"DEMO":S.bitrate?S.bitrate+" KBPS":"STREAM";
  el.innerHTML=`
    <div class="pane-head"><span class="serif">Controls</span><span class="badge">${badge}</span></div>
    <div class="volrow"><span>🔈</span><input type="range" class="vol" id="volRange" min="0" max="100" value="${Math.round(S.volume*100)}"><span>🔊</span></div>
    <div class="setrow"><div class="meta"><b>Playback speed</b><p>${S.speeds[S.speedIdx]}× ${S.speedIdx===0?"· normal":""}</p></div><button class="mini gold" id="ctlSpeed">${S.speeds[S.speedIdx]}×</button></div>
    <div class="setrow"><div class="meta"><b>Sleep timer</b><p>${S.sleepMin?`Fades out, ${fmt(sleepLeft)} left`:"Off"}</p></div>
      <div class="pills">${[0,15,30,60].map(m=>`<button data-sleep="${m}" class="${S.sleepMin===m?"on":""}">${m===0?"Off":m+"m"}</button>`).join("")}</div></div>
    <div class="setrow"><div class="meta"><b>A–B loop</b><p>${S.loopA==null?"Tap to set point A":S.loopB==null?`A set at ${fmt(S.loopA)} · tap for B`:`${fmt(S.loopA)} → ${fmt(S.loopB)} · tap to clear`}</p></div><button class="mini gold" id="ctlAB">A–B</button></div>
    <div class="setrow"><div class="meta"><b>Radio from this artist</b><p>Builds a station around the current artist.</p></div><button class="mini gold" id="ctlRadio">Start radio</button></div>
    <div class="setrow"><div class="meta"><b>Offline vault</b><p>${savedOff?"Saved on this device — plays without the network.":"Keep this track on-device for offline listening."}</p></div><button class="mini ${savedOff?"":"gold"}" id="ctlOffline" ${savedOff?"disabled":""}>${savedOff?"In vault ✓":"Save offline"}</button></div>
    <div class="setrow"><div class="meta"><b>Keep music flowing</b><p>A fresh mixed queue is added near the end and continues while playback is active.</p></div><span class="badge">ON</span></div>
    <div class="setrow" style="border-bottom:0"><div class="meta"><b>End crossfade</b><p>Fade the last 3 seconds of a track into the next one.</p></div><button class="toggle ${P.settings.crossfade?"on":""}" id="tglCross" role="switch" aria-checked="${P.settings.crossfade}"></button></div>`;
  const vr=$("#volRange"); if(vr){const upd=()=>{vr.style.setProperty("--fill",vr.value+"%")};upd();vr.addEventListener("input",()=>{S.volume=vr.value/100;applyVolumes(S.volume);P.settings.volume=S.volume;save();upd()})}
  const sp=$("#ctlSpeed"); if(sp)sp.addEventListener("click",cycleSpeed);
  const ab=$("#ctlAB"); if(ab)ab.addEventListener("click",cycleAB);
  $$("#paneControls [data-sleep]").forEach(b=>b.addEventListener("click",()=>{S.sleepMin=+b.dataset.sleep;if(S.sleepMin>0){S.sleepEndAt=Date.now()+S.sleepMin*60000;toast(`Sleep timer · ${S.sleepMin} min`)}else{toast("Sleep timer off");applyVolumes(S.volume)}renderControlsPane();renderDockRow()}));
  const tg=$("#tglCross"); if(tg)tg.addEventListener("click",()=>{P.settings.crossfade=!P.settings.crossfade;save();if(!P.settings.crossfade)applyVolumes(S.volume);renderControlsPane();toast(P.settings.crossfade?"End crossfade on":"End crossfade off")});
  const rd=$("#ctlRadio"); if(rd)rd.addEventListener("click",startRadio);
  const of=$("#ctlOffline"); if(of)of.addEventListener("click",()=>saveCurrentOffline(of));
}
function renderQueue(){
  const el=$("#paneQueue");
  const rows=S.queue.map((t,i)=>`<div class="qrow ${i===S.qi?"cur":""}" draggable="true" data-qi2="${i}">
    ${thumbHTML(t)}<div class="meta"><h4>${esc(t.title)}</h4><p>${esc(t.artist||"")} · ${esc(t.album||"")}</p></div>
    ${i===S.qi?'<span class="eqbars" style="display:flex"><i></i><i></i><i></i></span>':""}
    <button class="qbtn" data-qup="${i}" title="Move up">↑</button><button class="qbtn" data-qdn="${i}" title="Move down">↓</button>
    <button class="qbtn" data-qrm="${i}" title="Remove">×</button></div>`).join("");
  el.innerHTML=`<div class="pane-head"><span class="serif">Queue</span><span class="badge">${S.queue.length} TRACKS</span><span style="flex:1"></span><button class="mini" id="qClear">Clear queue</button></div>
    ${S.queue.length?rows:`<div class="empty"><span class="serif">Queue is empty</span>Play a song from any shelf and it will gather here.</div>`}`;
  el.querySelectorAll(".qrow").forEach(r=>{
    r.addEventListener("click",e=>{if(e.target.closest("button"))return;const i=+r.dataset.qi2;if(i!==S.qi){S.qi=i;loadTrack(S.queue[i],true).then(persistQueue)}});
    r.addEventListener("dragstart",e=>{r.classList.add("dragging");e.dataTransfer.setData("text/plain",r.dataset.qi2)});
    r.addEventListener("dragover",e=>e.preventDefault());
    r.addEventListener("drop",e=>{e.preventDefault();moveQueue(+e.dataTransfer.getData("text/plain"),+r.dataset.qi2)});
  });
  el.querySelectorAll("[data-qup]").forEach(b=>b.addEventListener("click",()=>moveQueue(+b.dataset.qup,+b.dataset.qup-1)));
  el.querySelectorAll("[data-qdn]").forEach(b=>b.addEventListener("click",()=>moveQueue(+b.dataset.qdn,+b.dataset.qdn+1)));
  el.querySelectorAll("[data-qrm]").forEach(b=>b.addEventListener("click",()=>removeQueue(+b.dataset.qrm)));
  const cl=$("#qClear"); if(cl)cl.addEventListener("click",()=>{S.queue=S.track?[S.track]:[];S.qi=S.track?0:-1;renderQueue();persistQueue();toast("Queue cleared")});
}
function moveQueue(from,to){
  if(from<0||to<0||from>=S.queue.length||to>=S.queue.length||from===to)return;
  const [it]=S.queue.splice(from,1);S.queue.splice(to,0,it);
  if(S.qi===from)S.qi=to;else if(from<to&&S.qi>from&&S.qi<=to)S.qi--;else if(to<from&&S.qi>=to&&S.qi<from)S.qi++;
  renderQueue();persistQueue();
}
function removeQueue(i){
  if(i<0||i>=S.queue.length)return;
  const wasCur=i===S.qi;
  S.queue.splice(i,1);
  if(!S.queue.length){S.qi=-1;S.streamUrl="";try{activeAudio.pause();activeAudio.removeAttribute("src");activeAudio.load()}catch(e){}}
  else if(wasCur){S.qi=clamp(i,0,S.queue.length-1);loadTrack(S.queue[S.qi],S.playing)}
  else if(i<S.qi)S.qi--;
  renderQueue();persistQueue();
}
function renderEQ(){
  const el=$("#paneEQ");
  const labels=["60 Hz","230 Hz","910 Hz","3.6 kHz","14 kHz"];
  el.innerHTML=`<div class="pane-head"><span class="serif">Equaliser</span><span style="flex:1"></span>
    <button class="toggle ${P.settings.eqEnabled?"on":""}" id="tglEQ" role="switch" aria-checked="${P.settings.eqEnabled}"></button></div>
    <p class="sub" style="font-size:12px;margin:2px 0 8px">${P.settings.eqEnabled?"5-band equalizer is active for supported audio streams.":"Turn on the equalizer for supported audio streams. Some sources play untouched."}</p>
    <div class="pills" style="margin-bottom:8px">${Object.entries(EQ_PRESETS).map(([k,v])=>`<button data-preset="${k}" class="${P.settings.eqPreset===k?"on":""}">${v.label}</button>`).join("")}</div>
    ${labels.map((l,i)=>`<div class="eqband"><label>${l}</label><input type="range" class="eq" data-band="${i}" min="-12" max="12" value="${P.settings.eqGains[i]||0}"><span class="gv" data-gv="${i}">${(P.settings.eqGains[i]||0)>0?"+":""}${P.settings.eqGains[i]||0} dB</span></div>`).join("")}`;
  el.querySelectorAll(".eq").forEach(r=>{const upd=()=>r.style.setProperty("--fill",((+r.value+12)/24*100)+"%");upd();
    r.addEventListener("input",()=>{const i=+r.dataset.band;P.settings.eqGains[i]=+r.value;P.settings.eqPreset="custom";save();upd();el.querySelector(`[data-gv="${i}"]`).textContent=(+r.value>0?"+":"")+r.value+" dB";applyEQ();el.querySelectorAll("[data-preset]").forEach(b=>b.classList.remove("on"))})});
  el.querySelectorAll("[data-preset]").forEach(b=>b.addEventListener("click",()=>{const p=EQ_PRESETS[b.dataset.preset];P.settings.eqPreset=b.dataset.preset;P.settings.eqGains=[...p.gains];save();applyEQ();renderEQ();toast("EQ · "+p.label)}));
  $("#tglEQ").addEventListener("click",()=>{
    P.settings.eqEnabled=!P.settings.eqEnabled;save();
    if(P.settings.eqEnabled){if(!ensureEQ()){P.settings.eqEnabled=false;save();toast("EQ couldn't start on this device");renderEQ();return}actx.resume&&actx.resume();applyEQ()}
    else applyEQ();
    renderEQ(); toast(P.settings.eqEnabled?"EQ on":"EQ bypassed");
  });
}

/* ============ lyrics (Verse / Wave / Halo / Constellation / Minimal) ============ */
function wordSpans(text,lineStart,lineEnd){
  const words=text.split(/\s+/).filter(Boolean);
  const total=words.reduce((a,w)=>a+w.length+1,0)||1;
  let acc=0;
  return words.map(w=>{
    const start=lineStart+(acc/total)*Math.max(0.2,(lineEnd-lineStart));
    acc+=w.length+1;
    const end=lineStart+(acc/total)*Math.max(0.2,(lineEnd-lineStart));
    return `<span class="w wordfill" data-s="${start}" data-e="${end}">${esc(w)}</span>`;
  }).join(" ");
}
function renderLyrics(){
  const box=$("#paneLyrics"); if(!box)return;
  const style=P.settings.lyricsStyle;
  const wasOn=box.classList.contains("on");
  box.className="pane lstyle-"+style+(wasOn?" on":"");
  const off=P.settings.lyricsOffset||0;
  const head=`<div class="pane-head"><span class="serif">Lyrics</span><span style="flex:1"></span>
    ${LYRIC_STYLES.map(s=>`<button class="mini ${s===style?"on":""}" data-lstyle="${s}">${s}</button>`).join("")}</div>
    <div class="pane-head" style="margin-bottom:2px">
      <button class="mini" id="offMinus">−0.5s</button><span class="badge" title="Lyric offset">SHIFT ${off>0?"+":""}${(off).toFixed(1)}s</span><button class="mini" id="offPlus">+0.5s</button>
      <span style="flex:1"></span><button class="mini gold" id="lyrFollow">${S.lyricFollow?"Following ✓":"Follow lyrics"}</button></div>`;
  let body="";
  if(S.lyricsLoading)body=`<div class="lyr-note">Finding the words…</div>`;
  else if(!S.lyrics.found)body=`<div class="empty" style="margin-top:18px"><span class="serif">No lyrics for this one</span>Neither the exact match nor search returned words.<br><br><button class="mini gold" id="lyrToControls">Open Controls instead</button></div>`;
  else if(S.lyrics.synced&&S.lyrics.lines.length){
    if(style==="Halo"){
      body=`<div id="lyricsBox" class="haloMode lstyle-Halo"><div class="halo-wrap"><div class="halo-glow"></div><div class="halo-prev" id="haloPrev"></div><div class="halo-cur" id="haloCur"></div><div class="halo-next" id="haloNext"></div></div></div>`;
    }else{
      const lines=S.lyrics.lines.map((l,i)=>{
        const end=(S.lyrics.lines[i+1]?.time??l.time+4);
        const gapPrev=i>0?(l.time-S.lyrics.lines[i-1].time):0;
        const dots=(style==="Verse"&&i>0&&gapPrev>6)?`<div class="dots" data-dots="${i}">· · ·</div>`:"";
        return `${dots}<div class="lline" data-lt="${l.time}">${style==="Minimal"||style==="Constellation"?`<span class="ltxt">${esc(l.text)}</span>`:wordSpans(l.text,l.time,end)}</div>`;
      }).join("");
      body=`<div id="lyricsBox" class="lstyle-${style}">${lines}</div>`;
    }
  }else{
    body=`<div id="lyricsBox" class="lstyle-Minimal"><div style="white-space:pre-wrap;line-height:1.75;font-size:16px;color:var(--dim);padding:6px 10px" id="plainLyrics">${esc(S.lyrics.plain||"")}</div></div><div class="lyr-note">Unsynced lyrics · LRCLIB</div>`;
  }
  box.innerHTML=head+body;
  box.querySelectorAll("[data-lstyle]").forEach(b=>b.addEventListener("click",()=>{P.settings.lyricsStyle=b.dataset.lstyle;S.activeLyric=-1;save();renderLyrics();updateLyrics(true);toast("Lyrics · "+b.dataset.lstyle)}));
  const om=$("#offMinus"),op=$("#offPlus");
  if(om)om.addEventListener("click",()=>{P.settings.lyricsOffset=clamp((P.settings.lyricsOffset||0)-0.5,-10,10);save();renderLyrics()});
  if(op)op.addEventListener("click",()=>{P.settings.lyricsOffset=clamp((P.settings.lyricsOffset||0)+0.5,-10,10);save();renderLyrics()});
  const fl=$("#lyrFollow"); if(fl)fl.addEventListener("click",()=>{S.lyricFollow=true;updateLyrics(true);renderLyrics()});
  const tc=$("#lyrToControls"); if(tc)tc.addEventListener("click",()=>{if(isHorizontal())setPane("controls");else openDrawer(null)});
  const lb=$("#lyricsBox");
  if(lb){
    lb.querySelectorAll(".lline").forEach(el=>el.addEventListener("click",()=>{seekMedia(Math.max(0,parseFloat(el.dataset.lt)-(P.settings.lyricsOffset||0)));S.lyricFollow=true}));
    const hc=$("#haloCur"); if(hc)hc.addEventListener("click",()=>{const l=S.lyrics.lines[S.activeLyric];if(l)seekMedia(Math.max(0,l.time-(P.settings.lyricsOffset||0)))});
    let scrollT=null;
    lb.addEventListener("scroll",()=>{S.lyricFollow=false;const f=$("#lyrFollow");if(f)f.textContent="Follow lyrics";clearTimeout(scrollT);scrollT=setTimeout(()=>{},10)},{passive:true});
  }
  updateLyrics(true); updateLyricPill();
}
function activeLineAt(t){
  const lines=S.lyrics.lines; if(!lines.length)return -1;
  let idx=-1; for(let i=0;i<lines.length;i++){if(t>=(lines[i].time-0.12))idx=i;else break}
  return idx;
}
function updateLyrics(force=false){
  if(!S.lyrics.synced||!S.lyrics.lines.length)return;
  const t=(mt())+(P.settings.lyricsOffset||0);
  const idx=activeLineAt(t);
  const box=$("#lyricsBox"); if(!box)return;
  if(P.settings.lyricsStyle==="Halo"){
    if(idx!==S.activeLyric||force){
      S.activeLyric=idx;
      const lines=S.lyrics.lines;
      const prev=$("#haloPrev"),cur=$("#haloCur"),next=$("#haloNext");
      if(prev)prev.textContent=idx>0?lines[idx-1].text:"";
      if(next)next.textContent=idx>=0&&lines[idx+1]?lines[idx+1].text:"";
      if(cur){const l=lines[idx];cur.innerHTML=l?wordSpans(l.text,l.time,lines[idx+1]?.time??l.time+4):'<span style="font-size:18px;color:var(--dim)">· · ·</span>'}
    }
    const cur=$("#haloCur"); if(cur)cur.querySelectorAll(".w").forEach(w=>{const p=clamp((t-+w.dataset.s)/Math.max(.05,+w.dataset.e-+w.dataset.s),0,1);w.style.setProperty("--p",p);w.style.color=p>=1?"var(--gold2)":p>0?"var(--ivory)":"";w.style.opacity=p===0?.45:1});
    return;
  }
  const linesEl=box.querySelectorAll(".lline"); if(!linesEl.length)return;
  if(idx!==S.activeLyric||force){
    S.activeLyric=idx;
    linesEl.forEach((el,i)=>{el.classList.toggle("on",i===idx);el.classList.toggle("past",i<idx)});
    box.querySelectorAll(".dots").forEach(d=>{const i=+d.dataset.dots;d.classList.toggle("on",i===idx)});
    if(S.lyricFollow&&idx>=0&&linesEl[idx]){
      const target=linesEl[idx].offsetTop-box.clientHeight/2+linesEl[idx].clientHeight/2;
      box.scrollTo({top:Math.max(0,target),behavior:force?"auto":"smooth"});
    }
  }
  // word sweep + wave motion for lines near active
  for(let li=Math.max(0,idx-2);li<=Math.min(linesEl.length-1,idx+2);li++){
    const el=linesEl[li]; if(!el)continue;
    el.querySelectorAll(".w").forEach(w=>{
      const s=+w.dataset.s,e=+w.dataset.e; if(isNaN(s))return;
      const p=clamp((t-s)/Math.max(.05,e-s),0,1);
      w.style.setProperty("--p",p);
      if(P.settings.lyricsStyle==="Verse"){w.classList.toggle("now",p>0&&p<1)}
      if(P.settings.lyricsStyle==="Wave"){
        const dist=Math.abs(((s+e)/2)-t);
        const lift=dist<1.4?Math.sin((1-dist/1.4)*Math.PI)*-7:0;
        w.style.transform=`translateY(${lift}px) scale(${dist<1.4?1.06:1})`;
        w.style.color=p>=1?"var(--gold2)":p>0?"var(--ivory)":"";
      }
    });
  }
  updateLyricPill();
  syncDesktopIsland();
}
function setLyricPillText(){
  const pill=$("#lyricPill"),pillH=$("#lyricPillH");
  if(!pill&&!pillH)return;
  let txt="♪ ···";
  if(S.lyricsLoading)txt="♪ finding lyrics…";
  else if(!S.lyrics.found)txt="♪ no lyrics — tap for player";
  else if(S.lyrics.synced){const i=S.activeLyric>=0?S.activeLyric:activeLineAt((mt())+(P.settings.lyricsOffset||0));const l=S.lyrics.lines[i]||S.lyrics.lines[0];txt=l?("♪ "+l.text):"♪ ···"}
  else txt="♪ "+(S.lyrics.plain||"").split("\n")[0];
  if(pill)pill.textContent=txt;
  if(pillH)pillH.textContent=txt;
}
function updateLyricPill(){
  const show=!!P.settings.notifLyrics;
  ["#lyricPill","#lyricPillH"].forEach(s=>{const p=$(s);if(p)p.style.display=show?"":"none"});
  if(show)setLyricPillText();
}
$("#lyricPill").addEventListener("click",()=>{if(isHorizontal())setPane("lyrics");else openDrawer("lyrics")});
$("#lyricPillH").addEventListener("click",()=>{if(isHorizontal())setPane("lyrics");else openDrawer("lyrics")});

/* ============ ticker ============ */
let lastStatSave=0,lastQueueSave=0,statAcc=0;
function tick(ts){
  // battery: the rAF loop only lives while a track is loaded and the tab is visible
  if(!S.track)return;
  if(!document.hidden)requestAnimationFrame(tick);
  const t=mt(),dur=mdur();
  syncDesktopIsland();
  // AB loop
  if(S.loopB!=null&&t>=S.loopB)seekMedia(S.loopA||0);
  // sleep fade + stop, and end crossfade — volume rides the active media element
  let targetVol=S.volume,fading=false;
  if(S.sleepMin>0){
    const left=S.sleepEndAt-Date.now();
    if(left<=0){pauseMedia();S.sleepMin=0;toast("Sleep timer paused playback");updateTransportButtons()}
    else if(left<10000){targetVol=S.volume*clamp(left/10000,0.04,1);fading=true}
  }
  if(!fading&&S.sleepMin<=0&&P.settings.crossfade&&S.playing&&dur&&dur-t<3&&dur-t>0){targetVol=S.volume*clamp((dur-t)/3,0,1);fading=true}
  if(!demo&&(fading||Math.abs(audio.volume-targetVol)>0.004||Math.abs(audioPlain.volume-targetVol)>0.004))applyVolumes(targetVol);
  // only redraw the waveform/clock when the media time actually moved
  if(Math.abs(t-lastTickTime)>0.25||dur!==lastTickDur){lastTickTime=t;lastTickDur=dur;updateTimes();}
  if($("#player").classList.contains("open")||S.playing)updateLyrics();
  if(S.playing)syncTonearm();
  // stats every ~4s of playback
  if(S.playing){statAcc+=1/60;if(statAcc>=4){addListeningTime(Math.round(statAcc));statAcc=0}}
  if(ts-lastQueueSave>5000){lastQueueSave=ts;if(S.track)persistQueue()}
  if(S.playing||vizActive)drawViz(ts);
}
let lastTickTime=-1,lastTickDur=-1;
function armTick(){requestAnimationFrame(tick)}
if(typeof document!=="undefined"&&document.addEventListener){document.addEventListener("visibilitychange",()=>{if(!document.hidden&&S.track)armTick()})}
/* visualizer */
let vizActive=false;
const vizBars={V:[],H:[]};
["V","H"].forEach(s=>{const v=$("#viz"+s);for(let i=0;i<28;i++){const b=document.createElement("i");v.appendChild(b);vizBars[s].push(b)}});
let vizData=new Uint8Array(64);
function drawViz(ts){
  let vals=null;
  if(analyser&&actx&&actx.state==="running"){analyser.getByteFrequencyData(vizData);vals=vizData}
  ["V","H"].forEach((s,si)=>{
    vizBars[s].forEach((b,i)=>{
      let h;
      if(vals){h=3+(vals[Math.floor(i/28*44)]/255)*22}
      else if(S.playing){h=4+Math.abs(Math.sin(ts/340+i*0.9+si))*17*(0.5+0.5*Math.sin(ts/900+i))}
      else h=4;
      b.style.height=h+"px";
    });
  });
}
requestAnimationFrame(tick);

/* ============ home / search / library / profile data ============ */
const audioList=list=>filterAudioIntent((list||[]).filter(t=>t&&t.mediaKind!=="video"&&sourceKey(t)!=="audius"));
async function loadHome(forceRefresh=false){
  $("#latestList").innerHTML='<div class="skel"></div><div class="skel"></div><div class="skel"></div>';
  let feed=null;
  if(API){try{feed=await api("/api/home")}catch(e){feed=null}}
  if(feed){
    S.home={
      latest:audioList(feed.latest),trending:audioList(feed.trending),
      global:audioList(feed.global),chill:audioList(feed.chill),
      playlists:(feed.playlists||[]).map(p=>({...p,tracks:audioList(p.tracks)})).filter(p=>p.tracks.length)
    };
  }else{
    S.home={latest:[],trending:[],global:[],chill:[],playlists:[]};
  }
  registerTracks([...(S.home.latest||[]),...(S.home.trending||[]),...(S.home.global||[]),...(S.home.chill||[])]);
  renderHome(); renderLibrary();
}
function tasteMix(){
  const pool=[...P.likes,...P.recent];
  const seen=new Set(),out=[];
  for(const t of pool){if(!seen.has(t.id)){seen.add(t.id);out.push(t)}}
  return out.slice(0,20);
}
function renderHomeBits(){renderHomeChips();renderProfile()}
function renderHomeChips(){
  const mins=Math.round(((P.dailyActivity[new Date().toISOString().slice(0,10)]||0))/60);
  $("#homeChips").innerHTML=`<span class="chip">🔥 <b>${P.streakCount}</b> day streak</span><span class="chip">♪ <b>${mins}</b> min today</span><span class="chip">Quality <b>${esc(P.quality==="auto"?"Auto":P.quality+" kbps")}</b></span><span class="chip">Music <b>Online · Offline</b></span>`;
}
function renderHome(){
  const feed=S.home||{latest:[],trending:[],playlists:[]};
  renderHomeChips();
  const heroTrack=feed.latest[0]||P.recent[0];
  $("#heroSlot").innerHTML=heroTrack?`<div class="hero"><div class="eyebrow">Featured · Latest release</div><div class="row" style="margin-top:10px">
    <div style="width:128px;flex:none">${artHTML(heroTrack)}</div>
    <div style="min-width:0"><h3 style="margin-top:0">${esc(heroTrack.title)}</h3><p class="sub" style="margin:0 0 12px">${esc(heroTrack.artist||"")}</p>
    <div style="display:flex;gap:8px;flex-wrap:wrap"><button class="goldbtn" id="heroPlay">▶ Play</button><button class="ghostbtn" id="heroShuffle">⇄ Shuffle</button></div></div></div></div>`:"";
  const hp=$("#heroPlay"),hs=$("#heroShuffle");
  if(hp)hp.addEventListener("click",()=>playQueue(feed.latest,0,true,false,true));
  if(hs)hs.addEventListener("click",()=>{S.shuffle=true;playQueue(feed.latest,0,true,false,true);toast("Shuffle on")});
  const mixes=[
    {rn:"I",title:"Your Rotation",sub:"Made from your listening",tracks:tasteMix(),from:"mix",bg:"linear-gradient(140deg,rgba(124,92,255,.5),rgba(10,10,20,.4))"},
    {rn:"II",title:"Late Night",sub:"Easy, slower picks",tracks:feed.chill||[],bg:"linear-gradient(140deg,rgba(56,89,199,.55),rgba(10,10,20,.4))"},
    {rn:"III",title:"Fresh Finds",sub:"New and trending",tracks:[...(feed.trending||[]),...(feed.latest||[])],bg:"linear-gradient(140deg,rgba(201,168,106,.5),rgba(10,10,20,.4))"},
    {rn:"IV",title:"Global Pulse",sub:"Sounds from everywhere",tracks:feed.global||[],bg:"linear-gradient(140deg,rgba(31,138,110,.5),rgba(10,10,20,.4))"},
  ];
  $("#mixes").innerHTML=mixes.map((m,i)=>`<button class="mix" data-mix="${i}" style="background:${m.bg}"><span class="rn">${m.rn}.</span><h4>${m.title}</h4><p>${m.sub}</p><span class="n">${m.tracks.length} TRACKS</span></button>`).join("");
  $$("#mixes [data-mix]").forEach(b=>b.addEventListener("click",()=>{const m=mixes[+b.dataset.mix];if(m.tracks.length)playQueue(m.tracks,0,true,false,true);else toast("Play something first — this shelf fills from your listening")}));
  // recent
  const rec=P.recent.slice(0,12);
  $("#secRecent").style.display=rec.length?"":"none";
  const rr=$("#recentRow"); rr._queue=rec; rr._mixArtists=true; rr.innerHTML=rec.map((t,i)=>cardHTML(t,i)).join("");
  rr.querySelectorAll("[data-card]").forEach(el=>el.addEventListener("click",()=>playQueue(rec,+el.dataset.card,true,false,true)));
  renderList($("#latestList"),feed.latest||[],true);
  renderList($("#trendList"),feed.trending||[],true);
  const freq=Object.values(P.playCounts).sort((a,b)=>b.count-a.count).slice(0,8).map(c=>c.track);
  $("#secFreq").style.display=freq.length?"":"none"; renderList($("#freqList"),freq,true);
  const sh=$("#shelfRow"); sh.innerHTML=(feed.playlists||[]).map((p,i)=>`<button class="card glass" data-shelf="${i}">${artHTML(p.tracks[0]||{title:p.title})}<h4>${esc(p.title)}</h4><p>${esc(p.subtitle||p.tracks.length+" tracks")}</p></button>`).join("");
  sh.querySelectorAll("[data-shelf]").forEach(el=>el.addEventListener("click",()=>openPlaylist((feed.playlists[+el.dataset.shelf])?.title,(feed.playlists[+el.dataset.shelf])?.tracks||[])));
}
function applySearchFilter(){
  const all=S.searchResults||[], f=S.srcFilter||"all";
  const results=f==="all"?all:all.filter(t=>sourceKey(t)===f);
  renderList($("#searchResults"),results,true);
  if(!results.length)$("#searchResults").innerHTML=`<div class="empty"><span class="serif">No matches in this source</span>Try “All” or another source chip.</div>`;
}
function renderSourceChips(results){
  const wrap=$("#sourceChips"); if(!wrap)return;
  wrap.style.display="none";
  wrap.replaceChildren();
}
async function doSearch(q){
  q=(q||"").trim(); if(!q){$("#searchResults").innerHTML="";$("#searchCount").textContent="";$("#sourceChips").style.display="none";return}
  $("#searchTitle").textContent="Results";
  $("#searchResults").innerHTML='<div class="skel"></div><div class="skel"></div><div class="skel"></div><div class="skel"></div>';
  const recent=[q,...P.recentSearches.filter(x=>x.toLowerCase()!==q.toLowerCase())].slice(0,8);
  P.recentSearches=recent;save();renderRecentSearches();
  try{
    if(!API)throw new Error("offline");
    const d=await api("/api/search",{q,n:28});
    const results=filterAudioIntent(audioList(d.results),q);
    S.searchResults=results; S.srcFilter="all"; registerTracks(results);
    $("#searchCount").textContent=`${results.length} tracks · ready to play`;
    renderSourceChips(results);
    applySearchFilter();
    if(!results.length){$("#sourceChips").style.display="none";$("#searchResults").innerHTML=`<div class="empty"><span class="serif">No matches</span>Try a shorter title, or one of the mood tiles above.</div>`}
  }catch(e){
    S.searchResults=[]; $("#sourceChips").style.display="none";
    $("#searchResults").innerHTML=`<div class="empty"><span class="serif">Couldn't reach the music sources</span>${API?"Check your connection and try again.":"Start the local backend, then retry."}<br><br><button class="mini gold" id="retrySearch">Retry search</button></div>`;
    const r=$("#retrySearch"); if(r)r.addEventListener("click",()=>doSearch(q));
  }
}
function renderRecentSearches(){
  const el=$("#recentSearches");
  el.innerHTML=P.recentSearches.length?`<div class="chips" style="margin-top:14px">${P.recentSearches.map(s=>`<button class="chip" data-rs="${esc(s)}">◷ ${esc(s)}</button>`).join("")}<button class="chip" id="clearRS">Clear</button></div>`:"";
  el.querySelectorAll("[data-rs]").forEach(b=>b.addEventListener("click",()=>{$("#searchInput").value=b.dataset.rs;doSearch(b.dataset.rs)}));
  const c=$("#clearRS"); if(c)c.addEventListener("click",()=>{P.recentSearches=[];save();renderRecentSearches()});
}
const ARTISTS=["Arijit Singh","Shreya Ghoshal","A. R. Rahman","Taylor Swift","Ed Sheeran","KK","Mohit Chauhan","Atif Aslam"];
const MOODS=[["☾","Late Night","lofi chill night"],["♥","Romance","romantic hindi songs"],["⚡","Punjabi Pulse","punjabi hits"],["♨","Workout","workout energetic"],["❄","Chill","chill english pop"],["♫","Old Gold","old hindi classics"]];
function renderSearchStatic(){
  $("#artistChips").innerHTML=ARTISTS.map(a=>`<button class="chip" data-a="${esc(a)}">${esc(a)}</button>`).join("");
  $$("#artistChips [data-a]").forEach(b=>b.addEventListener("click",()=>{$("#searchInput").value=b.dataset.a;doSearch(b.dataset.a)}));
  $("#moodTiles").innerHTML=MOODS.map((m,i)=>`<button class="tile glass" data-mood="${i}"><span class="g">${m[0]}</span><b>${m[1]}</b><span>${m[2]}</span></button>`).join("");
  $$("#moodTiles [data-mood]").forEach(b=>b.addEventListener("click",()=>{const q=MOODS[+b.dataset.mood][2];$("#searchInput").value=q;doSearch(q)}));
  renderRecentSearches();
}
/* library */
function renderLibrary(){
  // liked
  const lc=$("#likedCard");
  lc.innerHTML=`<button class="plcard glass" id="likedOpen"><span class="art" style="width:62px;height:62px;border-radius:16px"><span class="init" style="font-size:26px">♥</span></span>
    <span style="flex:1;min-width:0"><b class="serif" style="font-size:18px;display:block">Liked Songs</b><span style="color:var(--dim);font-size:12px">${P.likes.length} tracks · your ♥ shelf</span></span><span style="color:var(--gold)">›</span></button>`;
  const lo=$("#likedOpen"); if(lo)lo.addEventListener("click",()=>openPlaylist("Liked Songs",P.likes));
  const pl=$("#playlistList");
  pl.innerHTML=P.playlists.length?P.playlists.map((p,i)=>`<button class="plcard glass" data-pl="${i}">${artHTML((p.tracks||[])[0]||{title:p.title})}<span style="flex:1;min-width:0"><b class="serif" style="font-size:17px;display:block;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${esc(p.title)}</b><span style="color:var(--dim);font-size:12px">${(p.tracks||[]).length} tracks</span></span><span style="color:var(--gold)">›</span></button>`).join(""):`<div class="empty"><span class="serif">No playlists yet</span>Your first shelf is one tap away.</div>`;
  pl.querySelectorAll("[data-pl]").forEach(b=>b.addEventListener("click",()=>{const p=P.playlists[+b.dataset.pl];openPlaylist(p.title,p.tracks||[],p.id)}));
  const shelves=(S.home?.playlists||[]);
  $("#libShelves").innerHTML=shelves.map((p,i)=>`<button class="plcard glass" data-shelf2="${i}">${artHTML((p.tracks||[])[0]||{title:p.title})}<span style="flex:1;min-width:0"><b class="serif" style="font-size:17px;display:block">${esc(p.title)}</b><span style="color:var(--dim);font-size:12px">${esc(p.subtitle||"")} · ${(p.tracks||[]).length} tracks</span></span><span style="color:var(--gold)">›</span></button>`).join("")||`<div class="empty"><span class="serif">Shelves are loading</span>Your curated mixes will appear here.</div>`;
  $$("#libShelves [data-shelf2]").forEach(b=>b.addEventListener("click",()=>openPlaylist(shelves[+b.dataset.shelf2].title,shelves[+b.dataset.shelf2].tracks)));
  renderOffline();
}
function openPlaylist(title,tracks,playlistId=null){
  P._viewPlaylist={title,tracks,playlistId}; // not persisted intentionally (transient view) — handled below without save of this key
  delete P._viewPlaylist;
  const sheet=$("#sheet");
  sheet.innerHTML=`<div class="grab" style="width:44px;height:5px;border-radius:5px;background:rgba(255,255,255,.3);margin:4px auto 14px"></div>
    <div class="eyebrow">Playlist</div><h2 class="serif" style="font-size:30px;margin:6px 0 2px;font-weight:900">${esc(title)}</h2>
    <p class="sub">${tracks.length} tracks · Vesper music</p>
    <div style="display:flex;gap:9px;margin:14px 0 8px"><button class="goldbtn" id="plPlayAll">▶ Play all</button><button class="ghostbtn" id="plPlayShuffle">⇄ Shuffle</button>${playlistId?'<button class="ghostbtn" id="plDelete" style="color:#ff8f8f">Delete shelf</button>':""}</div>
    <div id="plTracks"></div>`;
  openSheet();
  renderList(sheet.querySelector("#plTracks"),tracks);
  sheet.querySelector("#plPlayAll").addEventListener("click",()=>{closeSheet();playQueue(tracks,0,true)});
  sheet.querySelector("#plPlayShuffle").addEventListener("click",()=>{S.shuffle=true;closeSheet();playQueue(tracks,0,true);toast("Shuffle on")});
  const del=sheet.querySelector("#plDelete");
  if(del)del.addEventListener("click",()=>{P.playlists=P.playlists.filter(p=>p.id!==playlistId);save();closeSheet();renderLibrary();toast("Playlist deleted")});
}
function renderOffline(){
  const el=$("#offlineList"); if(!el)return;
  el.innerHTML=offlineTracks.filter(t=>t&&t.blob).map((t,i)=>{
    const fake={...t,source:"offline"};
    return `<div class="trow" data-off="${i}">${thumbHTML(fake)}<div class="meta"><h4>${esc(t.title)}</h4><p>${esc(t.artist)} · Offline Vault</p></div><span class="badge off">OFFLINE</span><span class="dur">${t.durationSec?fmt(t.durationSec):""}</span><button class="like" data-offdel="${esc(t.id)}" title="Remove">×</button></div>`;
  }).join("");
  $("#dropZone").style.display=offlineTracks.length?"none":"";
  el.querySelectorAll("[data-off]").forEach(r=>r.addEventListener("click",e=>{
    if(e.target.closest("[data-offdel]"))return;
    const list=offlineTracks.map(t=>({...t,source:"offline",_offline:true,image:t.image||null}));
    playQueue(list,+r.dataset.off,true);
  }));
  el.querySelectorAll("[data-offdel]").forEach(b=>b.addEventListener("click",async e=>{e.stopPropagation();await idb.del(b.dataset.offdel);offlineTracks=offlineTracks.filter(t=>t.id!==b.dataset.offdel);renderOffline();toast("Removed from vault")}));
}
async function saveCurrentOffline(btn){
  const t=S.track; if(!t){toast("Play a song first");return}
  if(t.source==="offline"||t._offline||offlineTracks.some(x=>x.id===t.id)){toast("Already in your offline vault");renderControlsPane();return}
  if(btn){btn.disabled=true;btn.textContent="Saving…"}
  try{
    let url=S.streamUrl;
    if(!url){const r=await resolveSong(t);url=r.url;S.streamUrl=url}
    let res;
    try{res=await fetch(url,{mode:"cors"})}catch(e){throw new Error("source doesn't allow offline download")}
    if(!res.ok)throw new Error("stream refused ("+res.status+")");
    const blob=await res.blob();
    if(!blob.size)throw new Error("empty audio file");
    const rec={id:t.id,title:t.title,artist:artistOf(t),album:t.album||"Offline Vault",durationSec:t.durationSec||null,image:t.image||null,source:"offline",_offline:true,supports320:false,blob};
    await idb.put(rec);
    if(!offlineTracks.some(x=>x.id===rec.id))offlineTracks.unshift(rec);
    renderOffline(); renderLibrary(); renderControlsPane();
    toast(`Saved “${t.title}” to your offline vault`);
  }catch(e){
    toast(`Couldn't save offline — ${e.message||"source blocked download"}`);
    renderControlsPane();
  }
}
async function importFiles(files){
  const audios=[...files].filter(f=>f.type.startsWith("audio")||/\.(mp3|m4a|wav|flac|ogg)$/i.test(f.name));
  if(!audios.length){toast("No audio files in that selection");return}
  let added=0;
  for(const f of audios){
    const base=f.name.replace(/\.[^.]+$/,"").replace(/_/g," ");
    const parts=base.split(" - ");
    const t={id:"local-"+Date.now()+"-"+Math.floor(Math.random()*9999),title:(parts.length>1?parts.slice(1).join(" - "):base).trim()||"Untitled Track",artist:(parts.length>1?parts[0].trim():"Local Artist")||"Local Artist",album:"Offline Vault",blob:f,durationSec:null,image:null,source:"offline"};
    try{await idb.put(t);offlineTracks.unshift(t);added++}catch(e){}
  }
  // probe durations lazily
  for(const t of offlineTracks){if(!t.durationSec){const a=new Audio();a.preload="metadata";a.src=URL.createObjectURL(t.blob);a.onloadedmetadata=()=>{t.durationSec=Math.round(a.duration||0);renderOffline()}}}
  renderOffline(); toast(`Saved ${added} offline track${added===1?"":"s"}`);
}
/* profile */
function renderProfile(){
  $("#profileName").textContent=P.userName||"Vesper Listener";
  $("#avatarBtn").textContent=(P.userName||"V").trim().charAt(0).toUpperCase()||"V";
  const artists=Object.values(P.artistStats).sort((a,b)=>b.count-a.count);
  const top=artists[0];
  $("#topArtistCard").innerHTML=top?`<div class="plcard glass" style="padding:0;overflow:hidden;position:relative;border-radius:24px">
    ${top.imageUrl?`<img src="${esc(top.imageUrl)}" referrerpolicy="no-referrer" style="position:absolute;inset:0;width:100%;height:100%;object-fit:cover;opacity:.55" onerror="this.remove()">`:""}
    <div style="position:relative;padding:22px;background:linear-gradient(90deg,rgba(5,5,12,.82),transparent)"><div class="eyebrow">Most listened artist</div>
    <div class="serif" style="font-size:28px;font-weight:900;margin:6px 0 2px">${esc(top.name)}</div><div style="color:var(--dim);font-size:12px">${top.count} plays on Vesper</div></div></div>`
    :`<div class="empty"><span class="serif">Your poster awaits</span>Play a few songs and your most-listened artist takes this stage.</div>`;
  const todayMin=Math.round((P.dailyActivity[new Date().toISOString().slice(0,10)]||0)/60);
  $("#statGrid").innerHTML=[[P.streakCount,"Day streak"],[todayMin,"Min today"],[P.totalPlays,"Total plays"],[Math.round(P.totalSeconds/60),"Minutes"]].map(s=>`<div class="stat"><b>${s[0]}</b><span>${s[1]}</span></div>`).join("");
  const days=[...Array(7)].map((_,i)=>{const d=new Date(Date.now()-(6-i)*864e5);const k=d.toISOString().slice(0,10);return{label:"SMTWTFS"[d.getDay()],val:Math.round((P.dailyActivity[k]||0)/60)}});
  const max=Math.max(10,...days.map(d=>d.val));
  $("#pulse").innerHTML=days.map(d=>`<div class="col"><div class="bar" style="height:${Math.max(5,d.val/max*78)}px"></div><div class="dl">${d.label}</div></div>`).join("");
  $("#topArtists").innerHTML=artists.length?artists.slice(0,5).map((a,i)=>`<div class="trow" style="cursor:default"><span class="num">${String(i+1).padStart(2,"0")}</span>${thumbHTML({title:a.name,image:a.imageUrl})}<div class="meta"><h4>${esc(a.name)}</h4><p>${a.count} plays</p></div></div>`).join(""):`<p class="sub">No artist stats yet.</p>`;
  const topTracks=Object.values(P.playCounts).sort((a,b)=>b.count-a.count).slice(0,6).map(c=>c.track);
  renderList($("#topTracks"),topTracks);
  // settings sync
  const setTgl=(id,on)=>{const e=$(id);if(e){e.classList.toggle("on",on);e.setAttribute("aria-checked",on)}};
  setTgl("#tglDynTheme",P.settings.dynamicTheme); setTgl("#tglMotion",P.settings.reduceMotion); setTgl("#tglNotifLyr",P.settings.notifLyrics); setTgl("#tglHistory",P.settings.history);
  $$("#qualityPills button").forEach(b=>b.classList.toggle("on",b.dataset.q===P.quality));
  $$("#glassPills button").forEach(b=>b.classList.toggle("on",b.dataset.g===P.settings.glass));
  $$("#atmosPills button").forEach(b=>b.classList.toggle("on",b.dataset.a===P.settings.atmosphere));
  document.body.dataset.glass=P.settings.glass; document.body.dataset.atmos=P.settings.atmosphere; document.documentElement.style.setProperty("--glass-strength",String(clamp(Number(P.settings.glassStrength??62),0,100)/100)); const gs=$("#glassStrength"); if(gs){gs.value=String(P.settings.glassStrength??62); gs.style.setProperty("--fill",gs.value+"%"); const out=$("#glassStrengthValue"); if(out)out.value=gs.value+"%";} document.body.dataset.motion=P.settings.reduceMotion?"reduced":"full";
}
/* sheets & modals */
function openSheet(){$("#modal").classList.add("open")}
function closeSheet(){$("#modal").classList.remove("open")}
$("#modal").addEventListener("click",e=>{if(e.target.id==="modal")closeSheet()});
function openAddToPlaylist(track){
  const sheet=$("#sheet");
  sheet.innerHTML=`<div class="grab" style="width:44px;height:5px;border-radius:5px;background:rgba(255,255,255,.3);margin:4px auto 14px"></div>
    <div class="eyebrow">Add to playlist</div><h2 class="serif" style="font-size:24px;margin:6px 0 4px;font-weight:900">${esc(track.title)}</h2>
    <p class="sub">${esc(track.artist||"")}</p>
    <div id="addList" style="margin-top:14px">${P.playlists.map(p=>`<button class="plcard glass" data-addpl="${esc(p.id)}">${artHTML((p.tracks||[])[0]||{title:p.title})}<span style="flex:1;text-align:left"><b class="serif" style="font-size:16px;display:block">${esc(p.title)}</b><span style="color:var(--dim);font-size:12px">${(p.tracks||[]).length} tracks</span></span></button>`).join("")||'<p class="sub">No playlists yet — create your first below.</p>'}</div>
    <input class="textinput" id="newPlName" placeholder="New playlist name…" style="margin-top:14px">
    <button class="goldbtn" id="createPlBtn" style="margin-top:12px">＋ Create & add</button>`;
  openSheet();
  sheet.querySelectorAll("[data-addpl]").forEach(b=>b.addEventListener("click",()=>{
    const p=P.playlists.find(x=>x.id===b.dataset.addpl);
    if(p&&!p.tracks.some(t=>t.id===track.id)){p.tracks.push(track);save();toast(`Added to “${p.title}”`)}else toast("Already in that playlist");
    closeSheet();renderLibrary();
  }));
  sheet.querySelector("#createPlBtn").addEventListener("click",()=>{
    const name=sheet.querySelector("#newPlName").value.trim();if(!name){toast("Name your playlist first");return}
    const p={id:"pl-"+Date.now(),title:name,tracks:[track]};P.playlists.unshift(p);save();closeSheet();renderLibrary();toast(`Created “${name}”`);
  });
}
function openCreatePlaylist(){
  const sheet=$("#sheet");
  sheet.innerHTML=`<div class="grab" style="width:44px;height:5px;border-radius:5px;background:rgba(255,255,255,.3);margin:4px auto 14px"></div>
    <div class="eyebrow">New playlist</div><h2 class="serif" style="font-size:26px;margin:6px 0 14px;font-weight:900">Name your shelf</h2>
    <input class="textinput" id="npName" placeholder="e.g. Late Night Drives">
    <button class="goldbtn" id="npCreate" style="margin-top:14px">Create playlist</button>`;
  openSheet();
  sheet.querySelector("#npCreate").addEventListener("click",()=>{
    const name=sheet.querySelector("#npName").value.trim();if(!name){toast("Give it a name first");return}
    P.playlists.unshift({id:"pl-"+Date.now(),title:name,tracks:[]});save();closeSheet();renderLibrary();toast(`Created “${name}”`);
  });
  setTimeout(()=>sheet.querySelector("#npName")?.focus(),120);
}
function openEditName(){
  const sheet=$("#sheet");
  sheet.innerHTML=`<div class="grab" style="width:44px;height:5px;border-radius:5px;background:rgba(255,255,255,.3);margin:4px auto 14px"></div>
    <div class="eyebrow">Profile</div><h2 class="serif" style="font-size:26px;margin:6px 0 14px;font-weight:900">Your name, in lights</h2>
    <input class="textinput" id="enName" value="${esc(P.userName)}" maxlength="40">
    <button class="goldbtn" id="enSave" style="margin-top:14px">Save name</button>`;
  openSheet();
  sheet.querySelector("#enSave").addEventListener("click",()=>{
    const v=sheet.querySelector("#enName").value.trim();if(!v)return;
    P.userName=v;save();closeSheet();renderProfile();toast("Profile updated");
  });
}

/* ============ navigation ============ */
function setTab(tab){
  S.tab=tab;
  $$(".view").forEach(v=>v.classList.toggle("on",v.id==="view-"+tab));
  $$("#navdock button").forEach(b=>b.classList.toggle("on",b.dataset.tab===tab));
  const order=["home","search","library","profile"];
  if(document.body.classList.contains("desktop")){
    $("#navLens").style.setProperty("--desktop-nav-top",`${76+order.indexOf(tab)*55}px`);
  }else $("#navLens").style.left=`calc(7px + ${order.indexOf(tab)} * (100% - 14px) / 4)`;
  if(tab==="profile")renderProfile();
  if(tab==="library")renderLibrary();
  if(tab==="home")renderHomeBits();
}
$$("#navdock button").forEach(b=>b.addEventListener("click",()=>setTab(b.dataset.tab)));
$("#avatarBtn").addEventListener("click",()=>setTab("profile"));
$("#topSearchBtn").addEventListener("click",()=>{setTab("search");setTimeout(()=>$("#searchInput").focus(),80)});
$("#topbar").addEventListener("dblclick",e=>{if(e.target.closest("#livePill"))connect().then(ok=>toast(ok?"Live backend connected":"Still offline"))});

/* ============ wiring: transport (delegated) ============ */
document.addEventListener("click",e=>{
  const tp=e.target.closest("[data-act]"); if(tp){
    const a=tp.dataset.act;
    if(a==="toggle")togglePlay(); else if(a==="next")nextTrack(); else if(a==="prev")prevTrack();
    else if(a==="shuffle")toggleShuffle(); else if(a==="repeat")cycleRepeat();
    return;
  }
  const like=e.target.closest("[data-like]"); if(like&&S.track&&like.closest("#player,#miniplayer")){toggleLike(S.track)}
});
$("#miniPlay").addEventListener("click",e=>{e.stopPropagation();togglePlay()});
$("#miniLike").addEventListener("click",e=>{e.stopPropagation();if(S.track)toggleLike(S.track)});
$("#plLike").addEventListener("click",()=>{if(S.track)toggleLike(S.track)});
$("#plAdd").addEventListener("click",()=>{if(S.track)openAddToPlaylist(S.track);else toast("Play a song first")});
$("#miniplayer").addEventListener("click",e=>{if(e.target.closest("button"))return;if(S.track)$("#player").classList.add("open")});
$("#plClose").addEventListener("click",()=>{$("#player").classList.remove("open");openDrawer(null)});
/* waveform seek */
wireWave($("#waveV")); wireWave($("#waveH"));
wireVinyl();
["#upNext","#upNextH"].forEach(sel=>{const el=$(sel);if(el)el.addEventListener("click",()=>nextTrack())});
$("#plShare").addEventListener("click",shareTrack);
$("#hShare").addEventListener("click",shareTrack);
$("#hLike").addEventListener("click",()=>{if(S.track)toggleLike(S.track)});
$("#hAdd").addEventListener("click",()=>{if(S.track)openAddToPlaylist(S.track);else toast("Play a song first")});
/* artwork gestures */
(function(){
  const card=$("#artCard");let sx=0,sy=0,active=false;
  card.addEventListener("pointerdown",e=>{sx=e.clientX;sy=e.clientY;active=true;card.setPointerCapture(e.pointerId)});
  card.addEventListener("pointermove",e=>{
    const r=card.getBoundingClientRect();card.style.setProperty("--sheen",clamp(((e.clientX-r.left)/r.width-0.5)*140-40,-90,110)+"%");
  });
  let lastTap=0;
  card.addEventListener("pointerup",e=>{
    if(!active)return;active=false;
    const dx=e.clientX-sx,dy=e.clientY-sy;
    const now=Date.now();
    if(Math.abs(dx)<=60&&Math.abs(dy)<=70&&now-lastTap<340){
      lastTap=0;
      const hb=$("#heartBurst"); hb.classList.remove("pop"); void hb.offsetWidth; hb.classList.add("pop");
      if(S.track&&!isLiked(S.track.id))toggleLike(S.track);
      return;
    }
    if(Math.abs(dx)<=60&&Math.abs(dy)<=70)lastTap=now;
    if(Math.abs(dx)>60&&Math.abs(dx)>Math.abs(dy)){dx<0?nextTrack():prevTrack()}
    else if(dy<-70){openDrawer("lyrics")}
    else if(Math.abs(dx)<=60&&Math.abs(dy)<=70){openDrawer(S.drawer==="lyrics"?null:"lyrics")}
  });
})();
/* horizontal tabs */
$$("#hTabs button").forEach(b=>b.addEventListener("click",()=>setPane(b.dataset.pane)));
/* search wiring */
const debSearch=debounce(q=>doSearch(q),320);
$("#searchInput").addEventListener("input",e=>debSearch(e.target.value));
$("#searchInput").addEventListener("keydown",e=>{if(e.key==="Enter")doSearch(e.target.value)});
$("#searchGo").addEventListener("click",()=>doSearch($("#searchInput").value));
$("#refreshHome").addEventListener("click",()=>{loadHome(true);toast("Refreshing shelves…")});
$("#clearRecent").addEventListener("click",()=>{P.recent=[];save();renderHome();toast("Recently listened cleared")});
/* library wiring */
$$("#libSeg button").forEach(b=>b.addEventListener("click",()=>{
  S.libTab=b.dataset.lib;
  $$("#libSeg button").forEach(x=>x.classList.toggle("on",x===b));
  $("#libOnline").style.display=S.libTab==="online"?"":"none";
  $("#libOffline").style.display=S.libTab==="offline"?"":"none";
}));
$("#newPlaylistBtn").addEventListener("click",openCreatePlaylist);
$("#importBtn").addEventListener("click",()=>$("#fileInput").click());
$("#fileInput").addEventListener("change",e=>{importFiles(e.target.files);e.target.value=""});
const dz=$("#dropZone");
["dragenter","dragover"].forEach(ev=>dz.addEventListener(ev,e=>{e.preventDefault();dz.style.borderColor="var(--gold)"}));
["dragleave","drop"].forEach(ev=>dz.addEventListener(ev,e=>{e.preventDefault();dz.style.borderColor=""}));
dz.addEventListener("drop",e=>importFiles(e.dataTransfer.files));
/* profile wiring */
$("#editNameBtn").addEventListener("click",openEditName);
$$("#qualityPills button").forEach(b=>b.addEventListener("click",()=>{P.quality=b.dataset.q;save();renderProfile();toast("Quality · "+(P.quality==="auto"?"Auto":P.quality+" kbps"))}));
$$("#glassPills button").forEach(b=>b.addEventListener("click",()=>{P.settings.glass=b.dataset.g;P.settings.glassStrength=b.dataset.g==="calm"?18:b.dataset.g==="rich"?88:62;save();renderProfile()}));
const glassStrengthInput=$("#glassStrength"); if(glassStrengthInput){glassStrengthInput.addEventListener("input",()=>{const v=Number(glassStrengthInput.value);P.settings.glassStrength=v;P.settings.glass=v<34?"calm":v>76?"rich":"balanced";document.documentElement.style.setProperty("--glass-strength",String(v/100));glassStrengthInput.style.setProperty("--fill",v+"%");const out=$("#glassStrengthValue");if(out)out.value=v+"%";save();$$("#glassPills button").forEach(b=>b.classList.toggle("on",b.dataset.g===P.settings.glass));});}
$$("#atmosPills button").forEach(b=>b.addEventListener("click",()=>{P.settings.atmosphere=b.dataset.a;save();renderProfile()}));
function bindToggle(id,key,after){
  $(id).addEventListener("click",()=>{P.settings[key]=!P.settings[key];save();renderProfile();if(after)after()});
}
bindToggle("#tglDynTheme","dynamicTheme",()=>applyPalette(S.track?.image));
bindToggle("#tglMotion","reduceMotion");
bindToggle("#tglNotifLyr","notifLyrics",()=>toast(P.settings.notifLyrics?"Notification lyrics on":"Notification lyrics off"));
bindToggle("#tglHistory","history",()=>toast(P.settings.history?"History tracking on":"History paused"));
$("#clearHistoryBtn").addEventListener("click",()=>{P.recent=[];P.playCounts={};P.artistStats={};P.dailyActivity={};P.totalPlays=0;P.totalSeconds=0;save();renderProfile();renderHome();toast("Listening history cleared")});
$("#retryConn").addEventListener("click",async()=>{toast("Reconnecting…");const ok=await connect();if(ok){toast("Music sources connected");loadHome()}else toast("Backend still offline")});
$("#livePill").addEventListener("click",async()=>{if(!API){const ok=await connect();if(ok)loadHome()}});
/* keyboard */
document.addEventListener("keydown",e=>{
  const typing=/INPUT|TEXTAREA/.test(document.activeElement?.tagName||"");
  if(e.key==="Escape"){if($("#modal").classList.contains("open"))closeSheet();else if(S.drawer)openDrawer(null);else $("#player").classList.remove("open");return}
  if(typing)return;
  if(e.code==="Space"){e.preventDefault();togglePlay()}
  else if(e.key==="ArrowRight"){seekMedia(Math.min(mdur(),mt()+10))}
  else if(e.key==="ArrowLeft"){seekMedia(Math.max(0,mt()-10))}
  else if(e.key==="ArrowDown"){e.preventDefault();nextTrack()}
  else if(e.key==="ArrowUp"){e.preventDefault();prevTrack()}
});

/* ============ splash ============ */
let splashDone=false;
function dismissSplash(){if(splashDone)return;splashDone=true;$("#splash").classList.add("hide")}
$("#splash").addEventListener("click",dismissSplash);
(function(){const fill=$("#splashFill");let p=0;const iv=setInterval(()=>{p+=8;fill.style.width=Math.min(100,p)+"%";if(p>=100){clearInterval(iv);dismissSplash()}},110)})();

/* ============ init ============ */
(async function init(){
  updateStreak();
  try{await idb.open();offlineTracks=(await idb.all()).filter(t=>t&&t.blob)}catch(e){offlineTracks=[]}
  registerTracks([]);
  renderSearchStatic();
  renderProfile();
  renderLibrary();
  renderControlsPane(); renderQueue(); renderEQ();
  // force horizontal stage on desktop
  if (window.vesperDesktop?.isDesktop) {
    document.body.classList.add("desktop");
    // also set the horizontal layout flags the user might expect
    S.hPane = "controls";
    S.drawer = "lyrics";
  }
  // restore queue/track (paused), re-resolve only when user presses play if offline file missing is handled in loadTrack
  if(P.lastQueue&&P.lastQueue.length){
    S.queue=P.lastQueue;S.qi=clamp(P.lastQueueIndex,0,S.queue.length-1);S.track=S.queue[S.qi];
    if(S.track){updatePlayerUI();renderLyrics();if(P.lastPositionMs){}}
  }
  const ok=await connect();
  loadHome();
  if(ok&&S.track&&!S.track.demo){
    // mount restored track paused, ready at the saved position
    try{
      const t=S.track, r=await resolveSong(t); if(S.track!==t)return;
      S.streamInfo=r; S.bitrate=r.bitrate; S.streamUrl=r.url; S.durationOverride=t.durationSec||null;
      const el=r.cors?audio:audioPlain; setActiveAudio(el);
      el.src=r.url; el.playbackRate=S.speeds[S.speedIdx]||1;
      el.addEventListener("loadedmetadata",()=>{
        if(el!==activeAudio)return;
        if(P.lastPositionMs){const pos=P.lastPositionMs/1000;if(isFinite(pos)&&pos>0&&pos<mdur()-2){try{el.currentTime=pos}catch(e){}}}
        updateTimes();
      },{once:true});
      el.load(); armTick(); applySourceLabels(t,r);
      fetchLyrics(t); applyPalette((r.alt&&r.alt.image)||t.image);
    }catch(e){}
  }
  setTab("home");
})();
