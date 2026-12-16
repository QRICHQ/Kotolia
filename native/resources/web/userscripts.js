// Kotolia userscripts run with page privileges. No native bridge is installed.
((scripts) => {
  if (!/^https?:$/.test(location.protocol)) return;
  const once = Symbol.for("kotolia.userscripts.started");
  if (document[once]) return;
  document[once] = true;
  const href = location.href.split("#")[0];
  const glob = (pattern, text) => {
    let position = 0;
    const pieces = pattern.split("*");
    for (let i = 0; i < pieces.length; i++) {
      const part = pieces[i];
      const index = i === pieces.length - 1 ? text.length - part.length : text.indexOf(part, position);
      if (index < position || (!i && index !== 0) || !text.startsWith(part, index)) return false;
      position = index + part.length;
    }
    return true;
  };
  function match(rule) {
    if (rule === "<all_urls>") return true;
    const m = /^(\*|https?):\/\/([^/]+)(\/.*)$/i.exec(rule);
    if (!m || (m[1] !== "*" && m[1].toLowerCase() + ":" !== location.protocol)) return false;
    const host = m[2].toLowerCase();
    if (host !== "*" && host !== location.host && host !== location.hostname &&
        !(host.startsWith("*.") && (location.hostname === host.slice(2) ||
            location.hostname.endsWith(host.slice(1))))) return false;
    return glob(m[3], location.pathname + location.search);
  }
  function included(pattern) {
    if (pattern.startsWith("/") && pattern.endsWith("/")) {
      try { return new RegExp(pattern.slice(1,-1),"i").test(href); }
      catch { return false; }
    }
    return glob(pattern,href);
  }
  function metadata(source) {
    const block = /^\s*\/\/\s*==UserScript==\s*$([\s\S]*?)^\s*\/\/\s*==\/UserScript==\s*$/m.exec(source);
    if (!block) return;
    const tags = Object.create(null);
    for (const line of block[1].split("\n")) {
      const field = /^\s*\/\/\s*@([\w:-]+)(?:\s+(.*))?$/.exec(line.trim());
      if (field) (tags[field[1]] ||= []).push((field[2] || "").trim());
    }
    const list = key => tags[key] || [];
    if (!tags.name || (tags.noframes && window.top !== window)) return;
    if (!(list("match").some(match) || list("include").some(included))) return;
    if (list("exclude-match").some(match) || list("exclude").some(included)) return;
    return {list, tags, header:block[0]};
  }

  const commands = new Map();
  let nextID = 0;
  function renderCommands() {
    if (!document.body) return;
    document.getElementById("kotolia-user-commands")?.remove();
    if (!commands.size) return;
    const panel = document.createElement("details");
    panel.id = "kotolia-user-commands";
    panel.style.cssText = "position:fixed;left:8px;bottom:100px;z-index:2147483646;padding:9px;background:#222;color:white;border-radius:10px;max-width:75vw";
    const title = document.createElement("summary");
    title.textContent = "GM";
    panel.append(title);
    for (const {label, fn} of commands.values()) {
      const button = document.createElement("button");
      button.textContent = label;
      button.style.display = "block";
      button.onclick = e => { if (e.isTrusted) { panel.open = false; fn(e); } };
      panel.append(button);
    }
    document.body.append(panel);
  }
  function request(options, connects) {
    const xhr = new XMLHttpRequest();
    const url = new URL(options.url, href);
    if (!/^https?:$/.test(url.protocol) || url.username || url.password) throw new TypeError("Invalid URL");
    if (url.origin !== location.origin && !connects.some(x => x === "*" || x === url.hostname ||
        url.hostname.endsWith("." + x.replace(/^\*\./,"")))) throw new TypeError("Host not declared");
    xhr.open(options.method || "GET", url.href);
    xhr.timeout = options.timeout || 30000;
    if (options.responseType) xhr.responseType = options.responseType;
    for (const [k,v] of Object.entries(options.headers || {})) xhr.setRequestHeader(k,v);
    for (const event of ["load","abort","error","timeout","progress","readystatechange","loadstart","loadend"])
      xhr["on" + event] = e => {
        if (!options["on" + event]) return;
        const data = {readyState:xhr.readyState, status:xhr.status, statusText:xhr.statusText,
          response:xhr.response, finalUrl:xhr.responseURL, responseHeaders:xhr.getAllResponseHeaders(),
          loaded:e.loaded, total:e.total, context:options.context};
        if (!xhr.responseType || xhr.responseType === "text") data.responseText = xhr.responseText;
        options["on" + event](data);
      };
    xhr.send(options.data ?? null);
    return {abort:() => xhr.abort()};
  }
  async function dependency(raw) {
    const url = new URL(raw);
    if (url.protocol !== "https:" || url.username || url.password) throw new TypeError("HTTPS required");
    const integrity = url.hash.slice(1).replace(/^sha(256|384|512)=/, "sha$1-");
    if (integrity && !/^sha(256|384|512)-[A-Za-z0-9+/]+=*$/.test(integrity)) throw new Error("Invalid hash");
    const response = await fetch(url, {credentials:"omit",referrerPolicy:"no-referrer",integrity});
    if (!response.ok || Number(response.headers.get("Content-Length")) > 2097152) throw new Error("Resource unavailable");
    const reader = response.body.getReader(), chunks = [];
    let size = 0;
    for (;;) {
      const {value,done} = await reader.read();
      if (done) break;
      if ((size += value.byteLength) > 2097152) { await reader.cancel(); throw new Error("Resource too large"); }
      chunks.push(value);
    }
    return new Blob(chunks, {type:response.headers.get("Content-Type") || "application/octet-stream"});
  }
  async function execute(source, {list,tags,header}) {
    const grants = list("grant"), name = tags.name[0], ns = list("namespace")[0] || "";
    const prefix = "kotolia.gm." + JSON.stringify([ns,name]) + ".";
    const info = {scriptHandler:"Kotolia", version:"1", scriptMetaStr:header,
      script:{name, namespace:ns, version:list("version")[0] || "", description:list("description")[0] || "",
        matches:list("match"), includes:list("include"), excludes:list("exclude"), runAt:list("run-at")[0] || "document-idle"}};
    const resources = new Map(), listeners = new Map();
    const parse = (raw,fallback) => { try { return raw === null ? fallback : JSON.parse(raw); } catch { return fallback; } };
    const get = (key,fallback) => parse(localStorage.getItem(prefix + key),fallback);
    const notify = (key,old,value,remote) => {
      for (const [k,fn] of listeners.values()) if (key === k) fn(key,old,value,remote);
    };
    const put = (key,value) => {
      const old = get(key);
      if (value === undefined) localStorage.removeItem(prefix+key);
      else localStorage.setItem(prefix+key,JSON.stringify(value));
      notify(key,old,value,false);
    };
    const keys = () => Object.keys(localStorage).filter(k=>k.startsWith(prefix)).map(k=>k.slice(prefix.length));
    const add = (parent,tag,attrs) => {
      if (typeof parent === "string") { attrs = tag; tag = parent; parent = document.head || document.documentElement; }
      const el = document.createElement(tag);
      for (const [key,value] of Object.entries(attrs || {})) {
        if (key === "textContent") el.textContent = value; else el.setAttribute(key,value);
      }
      parent.appendChild(el);
      return el;
    };
    const tabKey = prefix + "tab";
    const legacy = {
      getTab:callback=>{
        const tab = parse(sessionStorage.getItem(tabKey),{});
        callback?.(tab);
        return tab;
      },
      saveTab:tab=>sessionStorage.setItem(tabKey,JSON.stringify(tab)),
      notification:(input,title,image,onclick)=>{
        const options = typeof input === "string" ? {text:input,title,onclick} : input;
        const banner = document.createElement("button");
        banner.textContent = [options.title, options.text].filter(Boolean).join(" · ");
        banner.style.cssText = "position:fixed;top:10px;left:5%;max-width:90%;padding:12px;background:#222;color:#fff;border:0;border-radius:12px;z-index:2147483646";
        const close = ()=>{ if (banner.isConnected) { banner.remove(); options.ondone?.(); } };
        banner.onclick = e=>{ if (e.isTrusted) { options.onclick?.(e); close(); } };
        (document.body || document.documentElement).appendChild(banner);
        setTimeout(close,Math.max(1000,Math.min(30000,Number(options.timeout)||5000)));
        return {remove:close};
      },
      getValue:get, setValue:put, deleteValue:key=>put(key), listValues:keys,
      getValues:(names=keys())=>Object.fromEntries((Array.isArray(names)?names:Object.keys(names)).map(k=>[k,get(k,Array.isArray(names) ? undefined : names[k])])),
      setValues:values=>Object.entries(values).forEach(([k,v])=>put(k,v)),
      deleteValues:names=>names.forEach(k=>put(k)),
      addValueChangeListener:(key,fn)=>{
        if (!listeners.size) window.addEventListener("storage",e=>{
          if (e.key?.startsWith(prefix)) notify(e.key.slice(prefix.length),parse(e.oldValue),parse(e.newValue),true);
        });
        listeners.set(++nextID,[key,fn]); return nextID;
      },
      removeValueChangeListener:id=>listeners.delete(id),
      addStyle:css=>add("style",{textContent:css}), addElement:add,
      registerMenuCommand:(label,fn)=>{ commands.set(++nextID,{label,fn});renderCommands();return nextID; },
      unregisterMenuCommand:id=>{ commands.delete(id);renderCommands(); },
      getResourceText:key=>resources.get(key)?.text, getResourceURL:key=>resources.get(key)?.url,
      openInTab:url=>{const link=new URL(url,href);if (/^https?:$/.test(link.protocol)) return window.open(link.href,"_blank","noopener");},
      setClipboard:text=>navigator.clipboard.writeText(String(text)),
      xmlHttpRequest:opts=>request(opts,list("connect")),
      download:(o,file)=>{const a=document.createElement("a");a.href=typeof o==="string"?o:o.url;
        if (!/^(https?:|blob:)$/.test(a.protocol)) throw new TypeError("Invalid download");
        a.download=file||o.name||"";a.rel="noopener";a.click();},
      log:()=>{}, info
    };
    const GM = {info}, bindings = {GM, GM_info:info};
    for (const grant of grants) {
      if (grant === "unsafeWindow") bindings.unsafeWindow = window;
      const method = grant.slice(3).replace("xmlhttpRequest","xmlHttpRequest").replace("getResourceUrl","getResourceURL");
      if (!Object.prototype.hasOwnProperty.call(legacy,method) || method === "info") continue;
      if (grant.startsWith("GM_")) bindings[grant] = legacy[method];
      if (grant.startsWith("GM.")) GM[grant.slice(3)] = async (...args)=>legacy[method](...args);
    }
    if (GM.xmlHttpRequest) GM.xmlHttpRequest = opts => {
      let handle;
      const promise = new Promise((resolve,reject)=>{
        const wrapped = {...opts};
        for (const k of ["onload","onerror","onabort","ontimeout"]) wrapped[k] = r=>{
          (k==="onload"?resolve:reject)(r); opts[k]?.(r);
        };
        handle = request(wrapped,list("connect"));
      });
      promise.abort = ()=>handle?.abort();
      return promise;
    };
    if (list("require").length + list("resource").length > 16) throw new Error("Too many dependencies");
    for (const entry of list("resource")) {
      const [key,url] = entry.split(/\s+/);
      const blob = await dependency(url);
      resources.set(key,{text:await blob.text(),url:URL.createObjectURL(blob)});
    }
    const lines = [];
    for (const url of list("require")) lines.push(await (await dependency(url)).text());
    lines.push(source);
    const run = new Function(...Object.keys(bindings),lines.join("\n;\n"));
    await run.call(window,...Object.values(bindings));
  }
  document.addEventListener("DOMContentLoaded",renderCommands,{once:true});
  for (const source of scripts) {
    const meta = metadata(source);
    if (!meta) continue;
    const start = () => execute(source,meta).catch(()=>{});
    const when = meta.list("run-at")[0] || "document-idle";
    if (when === "document-start") start();
    else if (when === "document-body" && !document.body) {
      const observer = new MutationObserver(()=>{ if (document.body) {observer.disconnect();start();} });
      observer.observe(document,{childList:true,subtree:true});
    } else if (when === "document-end" && document.readyState === "loading")
      document.addEventListener("DOMContentLoaded",start,{once:true});
    else if (when === "document-idle" && document.readyState !== "complete")
      window.addEventListener("load",start,{once:true});
    else start();
  }
})
