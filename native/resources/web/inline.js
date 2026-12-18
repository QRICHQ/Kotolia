// The site retains the media pipeline (including MSE). Only replace the controls.
// Native actions carry no URL. Consume them on a fresh scan of the same source.
((video, result, ui, speed, setSpeed, needsBuffer) => {
  const key = Symbol.for("kotolia.inline");
  const prior = document[key];
  const failed = Symbol.for("kotolia.inline.failed");
  if (!ui && video) delete video[failed];
  const eligible = ui && video?.tagName === "VIDEO" && !result.blocked && !video.error &&
    result.source && video.isConnected && video.parentElement && !video.closest("a[href]") &&
    (video.currentSrc || video.src || video.querySelector("source[src]") || video.hasAttribute("data-source") || video.hasAttribute("data-src"));
  if (prior && (!eligible || prior.video !== video || prior.source !== result.source || !prior.node.isConnected))
    prior.remove();
  if (!eligible) return;
  if (video[failed] === result.source && video.paused) return;
  delete video[failed];
  result.videoWidth=video.videoWidth;
  result.videoHeight=video.videoHeight;
  if (document[key]) {
    const intent = document[key].refresh(ui.active, ui.saved, ui.captionRanges, ui.downloaded);
    result.liveStream = (video.duration===Infinity || video.readyState>=1 && !Number.isFinite(video.duration)) ? 1 : 0;
    result.visibleControls = document[key]?.visible ? 1 : 0;
    result.expanded = document[key]?.expanded ? 1 : 0;
    result.inlineControls = nodeActive();
    if (intent) result.inlineIntent = intent;
    return;
  }
  function nodeActive() { return !!document[key]?.node?.isConnected; }
  const box = video.getBoundingClientRect();
  if (box.width < 200 || box.height < 100 || getComputedStyle(video).visibility === "hidden") return;
  const node = document.createElement("div");
  const root = node.attachShadow({mode:"closed"});
  const saved = new Map();
  function override(prop,value) {
    if (saved.has(prop)) saved.get(prop)[2]=value;
    else saved.set(prop,[video.style.getPropertyValue(prop),video.style.getPropertyPriority(prop),value]);
    video.style.setProperty(prop,value,"important");
  }
  const controls = video.controls, inline = video.playsInline;
  const controller = new AbortController();
  const listen = (el,name,fn) => el.addEventListener(name,fn,{signal:controller.signal});
  let timeout, pending, holding, holdTimer, held = false;
  function remove() {
    collapse();
    controller.abort();
    release();
    clearTimeout(noteTimer);
    clearTimeout(timeout);
    node.remove();
    for (const [prop,[value,priority,applied]] of saved)
      if (video.style.getPropertyValue(prop) === applied) video.style.setProperty(prop,value,priority);
    video.controls = controls;
    video.playsInline = inline;
    if (document[key]?.node === node) delete document[key];
  }
  const style = document.createElement("style");
  style.textContent = `
    :host {position:absolute!important;z-index:2147483646!important;display:block!important;
      overflow:hidden!important;isolation:isolate;direction:ltr;color-scheme:dark;container-type:inline-size}
    *{box-sizing:border-box;color:white;font:600 13px system-ui,sans-serif;user-select:none;
      -webkit-user-select:none;-webkit-touch-callout:none;-webkit-tap-highlight-color:transparent}
    section{position:absolute;inset:0;transition:opacity .18s;background:linear-gradient(#0005,transparent 35%,transparent 50%,#000c)}
    section.off{opacity:0} section.off button,section.off input{pointer-events:none}
    button{padding:0 6px;min-width:40px;height:40px;border:0;border-radius:22px;background:transparent;
      display:flex;align-items:center;justify-content:center;cursor:pointer;touch-action:manipulation;text-shadow:0 1px 3px #000}
    button:active,button:focus-visible{background:#ffffff38}
    svg{width:22px;height:22px;fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round}
    header,footer{position:absolute;display:flex;align-items:center;left:6px;right:6px;gap:2px}
    header{top:3px;justify-content:flex-end}footer{bottom:1px}
    .center{position:absolute;top:50%;left:50%;transform:translate(-50%,-50%);background:#0009;width:58px;height:58px;border-radius:50%}
    .center svg{width:30px;height:30px}
    .jump{position:absolute;top:50%;transform:translate(-50%,-50%);background:#0009;width:42px;height:42px}
    .jump svg{position:absolute;width:30px;height:30px}
    .jump span{font-size:11px;margin-top:3px}
    input{flex:1;min-width:20px;width:20px;height:32px;accent-color:#fff;margin:0 3px}
    .timeline{position:relative;flex:1;min-width:20px;margin:0 3px}
    .timeline input{display:block;width:100%;margin:0;position:relative;z-index:1;appearance:none;
      -webkit-appearance:none;background:transparent;padding:0;border:0}
    .timeline input::-webkit-slider-runnable-track{background:transparent;height:6px}
    .timeline input::-webkit-slider-thumb{-webkit-appearance:none;width:14px;height:14px;border-radius:50%;
      background:white;margin-top:-4px;box-shadow:0 1px 3px #0006}
    .timeline canvas{position:absolute;left:7px;top:50%;transform:translateY(-50%);width:calc(100% - 14px);
      height:6px;border-radius:3px;background:#444;pointer-events:none}
    time{font:500 11px system-ui;font-variant-numeric:tabular-nums}
    header button:first-child{margin-right:auto}
    .side{position:absolute;right:6px;top:50%;transform:translateY(-50%);background:#0006}
    .panel,.notice{position:absolute;right:8px;top:46px;background:#14171eef;border-radius:14px;z-index:2;max-height:calc(100% - 48px);overflow:auto}
    .panel{top:3px;right:3px;width:min(310px,88%);max-height:calc(100% - 6px);padding:4px 9px 10px;
      overscroll-behavior:contain;box-shadow:0 4px 16px #0004;backdrop-filter:blur(16px)}
    .panel div{display:flex;gap:4px;flex-wrap:wrap;align-items:center}
    .panel strong{display:block;padding:6px 4px;font-size:12px;color:#d6deea}
    .panel button{background:#ffffff18;min-height:35px;height:auto;padding:7px 10px;overflow-wrap:anywhere}
    .panel button.selected{background:#e0edff;color:#12365c;text-shadow:none}
    .panel div:first-child{justify-content:space-between;position:sticky;top:0;background:#181b21;z-index:1}
    .panel input{width:80px}
    .panel input[type=text]{font-size:16px;border-radius:9px;border:1px solid #ffffff42;background:#ffffff12;
      padding:4px 8px;user-select:text;-webkit-user-select:text;min-width:78px}
    /* A landscape measurement must not widen the page during the return to portrait. */
    :host(:not([data-expanded])){max-width:100vw!important}
    :host([data-expanded]){position:fixed!important;inset:0!important;width:100%!important;height:100%!important}
    :host([data-expanded]) section{touch-action:pinch-zoom}
    :host([data-expanded]) header{top:max(4px,env(safe-area-inset-top))}
    :host([data-expanded]) footer{bottom:max(4px,env(safe-area-inset-bottom))}
    .notice{left:8px;right:8px;text-align:center;padding:7px;pointer-events:none}
    .boost{position:absolute;top:12px;left:50%;transform:translateX(-50%);
      background:#0009;border-radius:12px;padding:3px 8px;font:600 12px system-ui;pointer-events:none}
    :host([data-expanded]) .boost{top:calc(12px + env(safe-area-inset-top))}
    :host([data-expanded]) :is(header,footer){left:max(6px,env(safe-area-inset-left));right:max(6px,env(safe-area-inset-right))}
    .cc{font-weight:bold;letter-spacing:1px}
    .on{color:#ffdf87} [hidden]{display:none!important}
    @container(max-width:260px){time:last-of-type{display:none}button{min-width:36px;padding:0 4px}}
  `;
  root.appendChild(style);
  function element(parent,tag,cls="") {
    const el = document.createElement(tag);
    el.className = cls;
    parent.appendChild(el);
    return el;
  }
  const surface = element(root,"section");
  const boost=element(root,"span","boost");
  boost.hidden=true;
  const top = element(surface,"header"), bar = element(surface,"footer");
  const panel=element(surface,"div","panel"), notice=element(surface,"div","notice");
  panel.hidden=notice.hidden=true;
  let noteTimer;
  function hint(text) {
    notice.textContent=text;
    notice.hidden=false;
    clearTimeout(noteTimer);
    noteTimer=setTimeout(()=>notice.hidden=true,1600);
  }
  const icons = {
    play:"M6 4L20 12L6 20Z", pause:"M8 5V19M16 5V19", download:"M12 3V15M6 10L12 16L18 10M4 16V21H20V16",
    expand:"M4 9V4H9M15 4H20V9M20 15V20H15M9 20H4V15", sound:"M3 9H7L12 5V19L7 15H3ZM16 8Q20 12 16 16M19 5Q25 12 19 19",
    muted:"M3 9H7L12 5V19L7 15H3ZM16 9L22 15M22 9L16 15"
  };
  function icon(b,name) {
    if (b.dataset.icon === name) return;
    b.dataset.icon = name;
    const svg = document.createElementNS("http://www.w3.org/2000/svg","svg");
    svg.setAttribute("viewBox","0 0 24 24");
    const path = document.createElementNS(svg.namespaceURI,"path");
    path.setAttribute("d",icons[name]);
    svg.appendChild(path);
    b.replaceChildren(svg);
  }
  function button(parent,label,action) {
    const b = element(parent,"button");
    b.type = "button";
    b.setAttribute("aria-label",label);
    listen(b,"click",e => {
      e.stopPropagation();
      if (!e.isTrusted || held || surface.classList.contains("off")) return;
      reveal();
      action();
    });
    return b;
  }
  function request(name) {
    if (video.mediaKeys || video.error || pending) return;
    pending = {name, ticket:ui.ticket, source:result.source};
    if (name !== "save") return;
    pending.time = Math.max(0, Math.floor(video.currentTime * 1000));
    if (!video.videoWidth || !video.videoHeight || video.readyState < 2) return;
    try {
      const canvas = document.createElement("canvas");
      const scale = Math.min(1, 720 / Math.max(video.videoWidth, video.videoHeight));
      canvas.width = Math.round(video.videoWidth * scale);
      canvas.height = Math.round(video.videoHeight * scale);
      canvas.getContext("2d").drawImage(video, 0, 0, canvas.width, canvas.height);
      const jpeg = canvas.toDataURL("image/jpeg", 0.8);
      if (jpeg.length < 256000) pending.cover = jpeg.split(",")[1];
    } catch { /* Cross-origin frames can be recovered from a completed download. */ }
  }
  // A tap on Play must never leave the page, including lazy sources.
  // Hand control back to the site if the WebView cannot play its format.
  let assigned = "";
  function fallback() {
    if (document[key]?.node !== node) return;
    video[failed] = result.source;
    remove();
    if (assigned && video.src === assigned) {
      video.removeAttribute("src");
      video.load();
    }
  }
  function toggle() {
    if (!video.paused) return video.pause();
    if (!video.currentSrc && !video.src && !video.querySelector("source[src]")) {
      const lazy = video.getAttribute("data-source") || video.getAttribute("data-src");
      try {
        if (!lazy || new URL(lazy, document.baseURI).href !== result.source) return fallback();
      } catch (_) { return fallback(); }
      assigned = result.source;
      video.src = assigned;
    }
    video.play().catch(fallback);
  }
  // Keep the site's media element in place. Moving it to another document
  // or requesting native video fullscreen would discard custom controls.
  let expanded=false, previousScroll, previousZoom, backdrop;
  const restore=[];
  function temporary(el,prop,value) {
    const old=el.style.getPropertyValue(prop), priority=el.style.getPropertyPriority(prop);
    el.style.setProperty(prop,value,"important");
    restore.push(()=>el.style.setProperty(prop,old,priority));
  }
  function collapse() {
    if (!expanded) return;
    expanded=false;
    backdrop.remove();
    node.removeAttribute("data-expanded");
    while (restore.length) restore.pop()();
    zoom=previousZoom;
    resize(false);
    window.scrollTo(...previousScroll);
    icon(full,"expand");
    full.setAttribute("aria-label",ui.full);
    requestAnimationFrame(()=>{ if (node.isConnected) { resize(); reveal(); } });
  }
  function expand() {
    if (expanded) return collapse();
    previousScroll=[scrollX,scrollY];
    previousZoom=zoom;
    expanded=true;
    for (let el=video.parentElement;el;el=el.parentElement) {
      const css=getComputedStyle(el);
      for (const prop of ["transform","translate","scale","rotate","filter","perspective","contain","clip-path","backdrop-filter"])
        if (css.getPropertyValue(prop) && css.getPropertyValue(prop)!=="none") temporary(el,prop,"none");
      if (css.contentVisibility!=="visible") temporary(el,"content-visibility","visible");
      if (css.containerType!=="normal") temporary(el,"container-type","normal");
      if (css.willChange!=="auto") temporary(el,"will-change","auto");
      if (css.position!=="static") temporary(el,"z-index","2147483644");
    }
    // Save longhands individually. A shorthand can read as empty for partial inline styles.
    for (const el of [document.documentElement, document.body]) {
      temporary(el,"overflow-x","hidden");
      temporary(el,"overflow-y","hidden");
    }
    backdrop=document.createElement("div");
    backdrop.style.cssText="position:fixed!important;inset:0!important;background:black!important;z-index:2147483644!important";
    video.before(backdrop);
    for (const [prop,value] of Object.entries({position:"fixed",width:"100%",height:"100%",
      "max-width":"none","max-height":"none",transform:"none"}))
      temporary(video,prop,value);
    for (const side of ["top","right","bottom","left"]) {
      temporary(video,side,"0");
      temporary(video,"margin-"+side,"0");
      temporary(video,"padding-"+side,"0");
    }
    for (const corner of ["top-left","top-right","bottom-left","bottom-right"])
      temporary(video,"border-"+corner+"-radius","0");
    node.setAttribute("data-expanded","");
    icons.shrink="M4 9H9V4M15 4V9H20M20 15H15V20M9 20V15H4";
    icon(full,"shrink");
    full.setAttribute("aria-label",ui.exit);
    resize();
  }
  const full=button(top,ui.full,expand);
  icon(full,"expand");
  listen(document,"keydown",e=>{if (expanded && e.key==="Escape") collapse();});
  const sound=button(top,ui.sound,()=>{video.muted=!video.muted;});
  const download=button(surface,ui.download,()=>request("download"));
  download.className="side";
  icon(download,"download");
  download.hidden=/\.flv(?:[?#]|$)/i.test(result.source);
  const center = button(surface,ui.play,toggle);
  center.className = "center";
  icon(center,"play");
  function jumpButton(seconds,label) {
    const b=button(surface,label,()=>{
      if (!video.seekable.length) return;
      video.currentTime=Math.max(video.seekable.start(0),Math.min(
        video.seekable.end(video.seekable.length-1),video.currentTime+seconds));
    });
    b.className="jump";
    b.style.left=seconds<0?"calc(50% - 62px)":"calc(50% + 62px)";
    icons.jump="M5 6A9 9 0 1 1 3 14M5 2V6H10";
    icon(b,"jump");
    if (seconds>0) b.firstChild.style.transform="scaleX(-1)";
    element(b,"span").textContent="10";
    return b;
  }
  const back=jumpButton(-10,ui.back), forward=jumpButton(10,ui.forward);
  const play = button(bar,ui.play,toggle);
  const elapsed = element(bar,"time");
  const timeline = element(bar,"div","timeline");
  const seek = element(timeline,"input");
  const coverage = element(timeline,"canvas");
  coverage.setAttribute("aria-hidden","true");
  coverage.height=12;
  let generated=[], downloaded=[];
  function drawRanges() {
    const total=video.duration*1000;
    const width=coverage.clientWidth*2;
    if (!width) return;
    if (coverage.width!==width) coverage.width=width;
    const ctx=coverage.getContext("2d");
    ctx.clearRect(0,0,width,12);
    if (!Number.isFinite(total) || total<=0) return;
    function span(start,end) {
      if (end>start) ctx.rect(start/total*width,0,(end-start)/total*width,coverage.height);
    }
    ctx.beginPath();
    const buffered=video.buffered;
    for (let i=0;i<buffered.length;++i) span(buffered.start(i)*1000,buffered.end(i)*1000);
    for (const part of downloaded) span(part.start,part.end);
    ctx.fillStyle="#777";
    ctx.fill();
    const captions=new Path2D();
    for (const {start,end} of generated) {
      if (end>start) captions.rect(start/total*width,0,(end-start)/total*width,coverage.height);
    }
    ctx.fillStyle="#aaa";
    ctx.fill(captions);
    ctx.save();
    ctx.clip();
    ctx.fillStyle="#ddd";
    ctx.fill(captions);
    ctx.restore();
    ctx.fillStyle="#fff";
    ctx.fillRect(0,0,Number(seek.value)*1000/total*width,12);
  }
  listen(video,"progress",drawRanges);
  seek.type="range"; seek.min="0"; seek.step="0.1"; seek.setAttribute("aria-label",ui.position);
  listen(seek,"input",()=>{if (Number.isFinite(video.duration)) video.currentTime=Number(seek.value);drawRanges();reveal();});
  const duration = element(bar,"time");
  const rate = button(bar,ui.rate,()=>{
    const rates=[0.75,1,1.25,1.5,2];
    setSpeed(video,rates[(rates.indexOf(speed(video))+1)%rates.length]);
    sync();
  });
  const tracks = () => Array.from(video.textTracks || []).filter(t=>["subtitles","captions"].includes(t.kind));
  let active=!!ui.active, savedVideo=!!ui.saved;
  const onDemand=()=>Number.isFinite(video.duration) && video.duration>0 && !/\.flv(?:[?#]|$)/i.test(result.source);
  const cc = button(top,ui.cc,()=>{
    panel.hidden=true;
    const list=tracks();
    if (active || !list.length) return request(active?"stop":"generate");
    const next=list.findIndex(t=>t.mode==="showing")+1;
    list.forEach((t,i)=>t.mode=i===next?"showing":"disabled");
    sync();
  });
  cc.className="cc";
  cc.textContent="CC";
  let holdRate=ui.hold, zoom=1, sx=1, sy=1, ratio=0;
  function resize(updatePosition=true) {
    const w=video.offsetWidth, h=video.offsetHeight;
    if (!w || !h) return;
    if (zoom===1 && !ratio && sx===1 && sy===1) {
      if (updatePosition) position();
      return;
    }
    sx=zoom*(ratio?Math.min(1,ratio*h/w):1);
    sy=zoom*(ratio?Math.min(1,w/h/ratio):1);
    override("transform-origin","center");
    override("scale",sx+" "+sy);
    const inset=n=>Math.max(0,50-50/n)+"%";
    override("clip-path","inset("+inset(sy)+" "+inset(sx)+")");
    if (updatePosition) position();
  }
  function closePanel() {
    panel.hidden=true;
    reveal();
  }
  function group(title) {
    if (title) element(panel,"strong").textContent=title;
    return element(panel,"div");
  }
  function choice(row,label,selected,apply) {
    const b=button(row,label,()=>{apply();closePanel();});
    b.textContent=label;
    if (selected) b.className="selected";
  }
  function menu() {
    panel.replaceChildren();
    const header=group();
    element(header,"strong").textContent=ui.settings;
    button(header,ui.close,closePanel).textContent="×";
    if (onDemand()) {
      const label=savedVideo?ui.savedLabel:ui.add;
      const save=button(group(),label,()=>{request("save");closePanel();});
      save.textContent=label;
      save.disabled=savedVideo;
    }
    const fits=group(ui.ratio);
    for (const [mode,title,aspect] of [["contain",ui.fit,0],["cover",ui.fill,0],["fill",ui.stretch,0],
      ["fill","16:9",16/9],["fill","4:3",4/3]]) {
      choice(fits,title,ratio===aspect && getComputedStyle(video).objectFit===mode,()=>{
        ratio=aspect;
        override("object-fit",mode);
        resize();
      });
    }
    for (const hold of [false,true]) {
      const row=group(hold?ui.longRate:ui.rate);
      for (const n of hold?[1.5,2,2.5,3,4]:[0.5,0.75,1,1.25,1.5,1.75,2,3]) {
        choice(row,n+"×",(hold?holdRate:speed(video))===n,()=>{
          if (hold) holdRate=n; else setSpeed(video,n);
          sync();
        });
      }
      const custom=group();
      const field=element(custom,"input");
      field.type="text";
      field.inputMode="decimal";
      field.maxLength=6;
      field.placeholder="0.1 – 30×";
      field.value=String(hold?holdRate:speed(video));
      field.setAttribute("aria-label",hold?ui.longRate:ui.rate);
      const apply=()=>{
        const value=Number(field.value.trim().replace(",","."));
        if (!(value>=0.1 && value<=30) || (!hold && !setSpeed(video,value))) {
          field.style.borderColor="#ff8888";
          field.select();
          return;
        }
        if (hold) holdRate=value;
        field.blur();
        closePanel();
        sync();
      };
      listen(field,"keydown",e=>{e.stopPropagation();if (e.key==="Enter") apply();});
      button(custom,ui.apply,apply).textContent=ui.apply;
    }
    const scale=group(ui.zoom);
    const slider=element(scale,"input");
    slider.type="range"; slider.min="50"; slider.max="250"; slider.step="5"; slider.value=zoom*100;
    slider.setAttribute("aria-label",ui.zoom);
    const amount=element(scale,"span");
    amount.textContent=slider.value+"%";
    listen(slider,"input",()=>{
      zoom=Number(slider.value)/100;
      amount.textContent=slider.value+"%";
      resize();
    });
    choice(scale,ui.reset,false,()=>{zoom=1;resize();});
    const list=tracks();
    const captions=group(ui.cc);
    choice(captions,active?ui.stop:ui.generate,active,()=>request(active?"stop":"generate"));
    if (!list.length) element(captions,"span").textContent=ui.empty;
    else {
      const select=index=>list.forEach((t,i)=>t.mode=i===index?"showing":"disabled");
      choice(captions,ui.off,!list.some(t=>t.mode==="showing"),()=>select(-1));
      list.forEach((t,i)=>choice(captions,t.label || t.language || "CC "+(i+1),t.mode==="showing",()=>select(i)));
    }
    panel.scrollTop=0;
  }
  button(top,ui.more,()=>{
    panel.hidden=false;
    notice.hidden=true;
    menu();
    reveal();
  }).textContent="•••";
  const clock = t => !Number.isFinite(t) ? "--:--" :
    [Math.floor(t/3600),Math.floor(t/60)%60,Math.floor(t)%60].slice(t<3600?1:0)
      .map(n=>String(n).padStart(2,"0")).join(":");
  function sync() {
    icon(play,video.paused?"play":"pause");
    icon(sound,video.muted?"muted":"sound");
    sound.setAttribute("aria-label",video.muted?ui.unmute:ui.sound);
    download.style.top="50%";
    center.hidden=!video.paused || node.clientHeight<142;
    back.hidden=forward.hidden=center.hidden || node.clientWidth<264 ||
      !Number.isFinite(video.duration) || !video.seekable.length;
    elapsed.textContent=clock(video.currentTime);
    duration.textContent=clock(video.duration);
    seek.disabled=!Number.isFinite(video.duration);
    download.hidden=video.duration===Infinity || /\.flv(?:[?#]|$)/i.test(result.source);
    seek.max=seek.disabled?"1":String(video.duration);
    seek.value=String(video.currentTime);
    drawRanges();
    const label=speed(video)+"×";
    if (rate.textContent!==label) rate.textContent=label;
    cc.setAttribute("aria-pressed",String(active || tracks().some(t=>t.mode==="showing")));
    cc.classList.toggle("on",active || tracks().some(t=>t.mode==="showing"));
  }
  function reveal() {
    clearTimeout(timeout);
    surface.classList.remove("off");
    if (!video.paused && panel.hidden && holding==null) timeout=setTimeout(()=>surface.classList.add("off"),2700);
  }
  let drag;
  if (ui.swipe !== false) surface.style.touchAction="pan-y pinch-zoom";
  function release() {
    clearTimeout(holdTimer);
    if (drag?.target!=null) {
      notice.hidden=true;
      reveal();
    }
    drag=null;
    if (holding!=null) {
      setSpeed(video,holding);
      notice.hidden=true;
      holding=null;
      boost.hidden=true;
      if (held && !video.paused) surface.classList.add("off");
      else reveal();
    }
  }
  listen(surface,"contextmenu",e=>e.preventDefault());
  listen(surface,"pointerdown",e=>{
    if (!e.isTrusted || !e.isPrimary || e.button!==0) return release();
    held=false;
    if (!panel.hidden || (e.target!==surface && !center.contains(e.target) &&
        !back.contains(e.target) && !forward.contains(e.target))) return;
    const box=surface.getBoundingClientRect();
    const x=e.clientX-box.left;
    const canSeek=ui.swipe!==false && x>24 && x<box.width-24 &&
      Number.isFinite(video.duration) && video.duration>0 && video.seekable.length>0;
    drag={id:e.pointerId,x:e.clientX,y:e.clientY,width:box.width,origin:video.currentTime,canSeek,
      source:video.currentSrc,span:Math.min(120,video.duration,Math.max(10,video.duration/10))};
    if (video.paused) return;
    holdTimer=setTimeout(()=>{
      holding=speed(video);
      held=setSpeed(video,holdRate);
      if (!held) return release();
      clearTimeout(timeout);
      surface.classList.add("off");
      boost.textContent=speed(video)+"×";
      boost.hidden=false;
    },420);
  });
  listen(surface,"pointermove",e=>{
    if (!drag || e.pointerId!==drag.id || holding!=null) return;
    const dx=e.clientX-drag.x, dy=e.clientY-drag.y;
    if (drag.target==null) {
      if (Math.hypot(dx,dy)<9) return;
      clearTimeout(holdTimer);
      held=true;
      if (!drag.canSeek || Math.abs(dx)<=Math.abs(dy)*1.3) return release();
      surface.setPointerCapture(e.pointerId);
      reveal();
      clearTimeout(timeout);
    }
    const ranges=video.seekable;
    if (!ranges.length || video.currentSrc!==drag.source) return release();
    const target=drag.origin+drag.span*Math.max(-1,Math.min(1,dx/drag.width));
    drag.target=Math.max(ranges.start(0),Math.min(target,ranges.end(ranges.length-1)));
    const delta=drag.target-drag.origin;
    hint(clock(drag.target)+"   "+(delta<0?"−":"+")+clock(Math.abs(delta)));
    clearTimeout(noteTimer);
  });
  listen(surface,"pointerup",e=>{
    const end=drag;
    release();
    if (end?.target!=null && e.pointerId===end.id && video.currentSrc===end.source &&
        video.seekable.length && Number.isFinite(video.duration)) video.currentTime=end.target;
  });
  for (const name of ["pointercancel","pointerleave","lostpointercapture"]) listen(surface,name,release);
  listen(window,"blur",release);
  listen(video,"pause",release);
  listen(document,"visibilitychange",release);
  listen(surface,"click",e=>{
    e.stopPropagation();
    if (!e.isTrusted || held || e.target!==surface) return;
    if (!panel.hidden) { panel.hidden=true; reveal(); return; }
    if (video.paused) toggle();
    else if (surface.classList.contains("off")) reveal();
    else surface.classList.add("off");
  });
  function position() {
    if (!video.isConnected || !node.isConnected || video.parentElement!==node.parentElement || video.mediaKeys) return remove();
    if (document.fullscreenElement===video || video.webkitDisplayingFullscreen) {
      video.controls=true;
      return;
    }
    if (expanded) return;
    const rect=video.getBoundingClientRect();
    const width=rect.width/sx, height=rect.height/sy;
    const r={left:rect.left+(rect.width-width)/2,top:rect.top+(rect.height-height)/2,width,height};
    if (r.width<200 || r.height<100 || getComputedStyle(video).visibility==="hidden") return remove();
    if (video.controls) video.controls=false;
    const base=node.offsetParent;
    const b=base?.getBoundingClientRect();
    const rootBase=!base || base===document.body && getComputedStyle(base).position==="static";
    const x=rootBase?r.left+scrollX:r.left-b.left+base.scrollLeft-base.clientLeft;
    const y=rootBase?r.top+scrollY:r.top-b.top+base.scrollTop-base.clientTop;
    for (const [prop,value] of Object.entries({left:x,top:y,width:r.width,height:r.height}))
      node.style.setProperty(prop,value+"px","important");
  }
  try {
    if (getComputedStyle(video).position==="static") override("position","relative");
    override("z-index","2147483645");
    video.controls=false;
    video.playsInline=true;
    video.after(node);
    const observer=new ResizeObserver(()=>ratio?resize():position());
    const sizes=new ResizeObserver(drawRanges);
    sizes.observe(coverage);
    controller.signal.addEventListener("abort",()=>sizes.disconnect());
    observer.observe(video);
    observer.observe(video.parentElement);
    controller.signal.addEventListener("abort",()=>observer.disconnect());
    listen(window,"resize",position);
    listen(document,"fullscreenchange",position);
    listen(video,"webkitendfullscreen",position);
    listen(window,"pagehide",remove);
    listen(video,"error",fallback);
    for (const event of ["play","pause","ended","volumechange","timeupdate","ratechange","loadedmetadata"])
      listen(video,event,()=>{sync();if (event==="pause" || event==="play") reveal();});
    document[key]={node, video, source:result.source, remove, expand, collapse,
      get expanded(){return expanded;},
      get visible(){return !surface.classList.contains("off") && panel.hidden;},
      frame(){
        if (!video.isConnected || video.mediaKeys || video.error) return null;
        const r=node.getBoundingClientRect();
        const viewport=window.visualViewport;
        const w=viewport?.width || innerWidth, h=viewport?.height || innerHeight;
        return {needsBuffer:needsBuffer(video),source:result.source,time:Math.round(video.currentTime*1000),duration:Number.isFinite(video.duration)?Math.round(video.duration*1000):0,
          playing:video.paused?0:1,x:(r.left-(viewport?.offsetLeft||0))/w,y:(r.top-(viewport?.offsetTop||0))/h,
          width:r.width/w,height:r.height/h,hide:panel.hidden?0:1,bar:surface.classList.contains("off")?0:44/h};
      },
      refresh(enabled,inLibrary,captions,cached){
      generated=enabled && Array.isArray(captions)?captions:[];
      downloaded=Array.isArray(cached)?cached:[];
      savedVideo=!!inLibrary;
      active=!!enabled;
      if (active) for (const t of tracks()) if (t.mode==="showing") t.mode="disabled";
      position(); sync();
      const intent=pending;
      pending=null;
      return intent;
    }};
    position(); sync(); reveal();
    result.inlineControls = nodeActive();
  } catch (_) { remove(); }
})
