const assert = require("node:assert/strict");
const vm = require("node:vm");
const fs = require("node:fs");
const source = fs.readFileSync(__dirname + "/../resources/web/userscripts.js","utf8");
function environment(path="/watch?id=7",frame=false) {
  const events = {};
  const head = { nodes:[], appendChild(el){this.nodes.push(el)} };
  const window = {addEventListener:(event,fn)=>{events[event]=fn}};
  window.top = frame ? {} : window;
  const document = {readyState:"loading", body:{}, head, createElement:tag=>({tag}), addEventListener:window.addEventListener};
  const localStorage = Object.create({getItem(k){return this[k]??null},setItem(k,v){this[k]=v},removeItem(k){delete this[k]}});
  const ctx = {window,location:new URL("https://m.example.org"+path),document,localStorage,URL};
  return {ctx,events,inject:vm.runInNewContext(source,ctx)};
}
const script = (lines, body) => ["// ==UserScript==","// @name Sample",...lines.map(l=>"// @"+l),"// ==/UserScript==",body].join("\n");
const match = "match https://*.example.org/watch*";
const all = [
 script([match,"run-at document-start","grant GM_addStyle","grant GM_getValue","grant GM_setValue"],
   'GM_addStyle("body{}"); GM_setValue("n", 17); document.n = GM_getValue("n");document.name=GM_info.script.name'),
 script([match,"exclude *?id=7","run-at document-start"],"document.bad = true"),
 script(["match https://example.org/*","run-at document-start"],"document.bad = true"),
 script([match,"run-at document-start"],"throw Error('test')"),
 script([match,"run-at document-end","grant none"],"document.end = typeof GM_setValue"),
 script(["include https://m.example.org/*","grant GM.getValue"],"GM.getValue('n').then(n=>document.idle=n)"),
 script([match,"noframes","run-at document-start"],"document.topOnly = true")
];
(async()=>{
  const {ctx,events,inject} = environment();
  inject(all);
  assert.equal(ctx.document.n,17);
  assert.equal(ctx.document.name,"Sample");
  assert.equal(ctx.document.head.nodes[0].textContent,"body{}");
  assert.equal(ctx.document.bad,undefined);
  assert.equal(ctx.document.end,undefined);
  assert(ctx.document.topOnly);
  events.DOMContentLoaded();
  assert.equal(ctx.document.end,"undefined");
  events.load();
  await new Promise(resolve=>setImmediate(resolve));
  assert.equal(ctx.document.idle,17);
  inject(all);
  assert.equal(ctx.document.head.nodes.length,1);
  const frame=environment("/watch",true);
  frame.inject(all);
  assert(!frame.ctx.document.topOnly);
  const other=environment("/other");
  other.inject(all);
  assert.equal(other.ctx.document.n,undefined);
  const regexp=environment("/watch");
  regexp.inject([script(["include /example[.]org/", "run-at document-start"],"document.ran = true")]);
  assert.equal(regexp.ctx.document.ran,true);
  const hidden=environment();
  hidden.inject([script([match,"exclude-match *://*.example.org/*","run-at document-start"],"document.bad = true")]);
  assert.equal(hidden.ctx.document.bad,undefined);
  console.log("Userscript matching, grants, storage, timing, error isolation and frame exclusions passed");
})().catch(e=>{console.error(e);process.exitCode=1});
