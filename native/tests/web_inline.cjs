// Run with Playwright and Chromium installed. Uses synthetic page content only.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const { chromium } = require("playwright");
const media = fs.readFileSync(__dirname + "/../resources/web/media.js", "utf8");
const inline = fs.readFileSync(__dirname + "/../resources/web/inline.js", "utf8");

(async () => {
  const browser = await chromium.launch({executablePath: process.env.CHROMIUM_BIN});
  try {
    const page = await browser.newPage({viewport:{width:390, height:780}});
    await page.route("**/*", route => route.abort());
    // Expose the closed root only in this test to use semantic locators.
    await page.evaluate(() => {
      const attach = Element.prototype.attachShadow;
      Element.prototype.attachShadow = function () { return attach.call(this, {mode:"open"}); };
    });
    await page.setContent(`<base href="https://example.org/">
      <style>body{margin:0;height:3000px}main{position:relative;margin-top:230px}
      video{display:block;width:100%;height:220px}</style>
      <main><video controls preload="none" src="movie.mp4"></video></main>`);
    const ui = {ticket:"test",orientation:"Rotate",directions:["System","Video","Landscape","Portrait"],lock:"Lock",unlock:"Unlock", hold:3, generate:"Generate", stop:"Stop", exit:"Exit", apply:"Apply",play:"Play", rate:"Speed", position:"Position", download:"Download",back:"Back",forward:"Forward",
      add:"Add to library",savedLabel:"Saved",settings:"Playback settings",close:"Close",zoom:"Zoom",ratio:"Ratio",longRate:"Hold",reset:"Reset",off:"Off",cc:"Subtitles", more:"More",fit:"Fit",fill:"Fill",stretch:"Stretch",empty:"No captions", sound:"Sound", full:"Full"};
    const scan = (enabled=true) => page.evaluate(media+"("+JSON.stringify(enabled?{ui}:{})+","+inline+")");
    const box = () => page.locator("video + div").boundingBox();
    const button = name => page.getByRole("button",{name,exact:true}).first();
    const video = page.locator("video");
    await scan();
    assert.equal((await box()).width,390);
    assert.equal(await video.evaluate(e=>e.controls),false);
    await page.evaluate(()=>window.scrollBy(0,120));
    assert.equal((await box()).y,110);
    await button("Speed").click();
    assert.equal((await scan()).rate,1.25);
    await video.evaluate(e=>{
      e.style.marginTop="11px";
      e.style.left="3px";
      e.style.borderTopLeftRadius="6px";
      document.body.style.overflowX="hidden";
    });
    await page.evaluate(()=>{
      const hidden=document.createElement("video");
      hidden.hidden=true;
      hidden.style.display="none";
      hidden.preload="none";
      hidden.src="preview.mp4";
      Object.defineProperty(hidden,"paused",{value:false});
      document.body.prepend(hidden);
    });
    assert.equal((await scan()).source,"https://example.org/movie.mp4");
    await page.locator("video[hidden]").evaluate(e=>e.remove());
    const originalPage = page.url();
    const before = await video.boundingBox();
    await button("Full").click();
    await page.setViewportSize({width:780,height:390});
    assert.equal((await scan()).expanded,1);
    await button("Exit").click();
    await page.setViewportSize({width:390,height:780});
    assert.equal((await scan()).expanded,0);
    assert.deepEqual(await video.boundingBox(),before);
    assert.deepEqual(await box(),before);
    await button("Full").click();
    assert.equal((await scan()).expanded,1);
    assert.equal((await box()).height,780);
    await button("Rotate").click();
    await button("Portrait").click();
    await button("Lock").click();
    assert.deepEqual((await scan()).rotation,{ticket:"test",locked:1,direction:3});
    assert.equal(await button("Rotate").isDisabled(),true);
    await button("Unlock").click();
    assert.equal((await box()).y,0);
    await button("More").click();
    await page.getByRole("textbox",{name:"Speed"}).fill("1.8");
    await button("Apply").click();
    assert.equal((await scan()).rate,1.8);
    assert.equal((await scan()).inlineIntent,undefined);
    await button("More").click();
    await page.getByRole("slider",{name:"Zoom"}).press("End");
    await button("Close").click();
    await button("Exit").click();
    assert.equal((await scan()).expanded,0);
    assert.equal((await box()).height,220);
    assert.deepEqual(await video.evaluate(e=>[e.style.marginTop,e.style.left,e.style.borderTopLeftRadius,
      document.body.style.overflowX,e.getBoundingClientRect().width]),["11px","3px","6px","hidden",390]);
    assert.equal(page.url(),originalPage);
    assert.equal((await scan()).inlineIntent,undefined);
    await button("Play").waitFor({state:"visible"});
    assert.equal(await button("Forward").count(),0);
    await video.evaluate(e=>Object.defineProperties(e,{
      duration:{value:60}, currentTime:{value:5,writable:true},
      seekable:{value:{length:1,start:()=>0,end:()=>60}}
    }));
    await scan();
    ui.active=true;
    ui.captionRanges=[{start:0,end:10000},{start:30000,end:45000}];
    ui.downloaded=[{start:15000,end:25000},{start:35000,end:41000}];
    await video.evaluate(e=>Object.defineProperty(e,"buffered",{value:{length:1,start:()=>42,end:()=>55}}));
    await scan();
    const pixels=await page.locator(".timeline canvas").evaluate(c=>{
      const pixel=(second,y)=>Array.from(c.getContext("2d").getImageData(Math.floor(c.width*second/60),y,1,1).data);
      return [pixel(2,1),pixel(2,9),pixel(7,1),pixel(20,1),pixel(43,1),pixel(43,9),pixel(20,9),pixel(32,9),pixel(50,9),pixel(27,1),pixel(27,9),pixel(37,1),pixel(37,9)];
    });
    const both=[221,221,221,255], light=[170,170,170,255], gray=[119,119,119,255], gap=[0,0,0,0];
    const white=[255,255,255,255];
    assert.deepEqual(pixels,[white,white,light,gray,both,both,gray,light,gray,gap,gap,both,both]);
    const rail=await page.locator(".timeline canvas").boundingBox();
    const slider=await page.locator(".timeline input").boundingBox();
    assert.equal(rail.y+rail.height/2,slider.y+slider.height/2);
    await page.mouse.click(rail.x+rail.width/2,rail.y+rail.height/2);
    assert.ok(Math.abs((await scan()).time-30000)<500);
    await video.evaluate(e=>e.currentTime=5);
    await scan();
    ui.active=false;
    ui.downloaded=[];
    await scan();
    await button("Forward").click();
    assert.equal((await scan()).time,15000);
    await button("Back").click();
    await button("Back").click();
    assert.equal((await scan()).time,0);
    assert.equal((await scan()).playing,false);
    await button("More").click();
    await button("Add to library").click();
    const saved = (await scan()).inlineIntent;
    assert.equal(saved.name,"save");
    assert.equal(saved.time,0);
    assert.equal(saved.cover,undefined);
    ui.saved=true;
    await scan();
    await button("More").click();
    assert.equal(await button("Saved").isDisabled(),true);
    await button("Close").click();
    const area=await box();
    const swipe=async (from,to,dy=0)=>{
      const y=area.y+area.height/2;
      await page.mouse.move(area.x+from,y);
      await page.mouse.down();
      await page.mouse.move(area.x+to,y+dy,{steps:8});
      if (from===80 && to===275) {
        const card=await page.locator(".scrub").boundingBox();
        assert.ok(card.width<200 && Math.abs(card.x+card.width/2-area.x-area.width/2)<1);
        assert.equal((await scan()).visibleControls,0);
        assert.match(await page.locator(".scrub span").textContent(),/00:05 +\+00:05/);
      }
      const before=await video.evaluate(e=>e.currentTime);
      await page.mouse.up();
      return before;
    };
    assert.equal(await swipe(80,275),0);
    assert.equal((await scan()).time,5000);
    await swipe(275,80);
    assert.equal((await scan()).time,0);
    await swipe(10,220);
    await swipe(80,110,65);
    assert.equal((await scan()).time,0);
    assert.equal((await scan()).playing,false);
    await button("Download").evaluate(e=>e.click());
    assert.equal((await scan()).inlineIntent,undefined);
    await button("Download").click();
    assert.equal((await scan()).inlineIntent.name,"download");
    assert.equal((await scan()).inlineIntent,undefined);
    await button("Subtitles").click();
    assert.equal((await scan()).inlineIntent.name,"generate");
    ui.active=true;
    await scan();
    await button("Subtitles").click();
    assert.equal((await scan()).inlineIntent.name,"stop");
    ui.active=false;
    assert.equal((await scan()).inlineIntent,undefined);
    await video.evaluate(e=>e.addTextTrack("subtitles","Captions","en"));
    await button("Subtitles").click();
    assert.equal((await scan()).captions,true);
    await button("More").click();
    await button("Fill").click();
    assert.equal((await scan()).fit,"cover");
    assert.equal((await scan()).inlineIntent,undefined);
    await button("More").click();
    await button("16:9").click();
    assert.equal(Math.round((await box()).width),390);
    await button("More").click();
    await button("Captions").click();
    assert.equal((await scan()).captions,true);
    await button("More").click();
    await button("Off").click();
    assert.equal((await scan()).captions,false);
    await button("More").click();
    await button("1.75×").click();
    assert.equal((await scan()).rate,1.75);
    await video.evaluate(e=>Object.defineProperty(e,"paused",{value:false,configurable:true}));
    await scan();
    assert.equal(await button("Forward").count(),0);
    const frame=await box();
    await page.mouse.move(frame.x+frame.width/2,frame.y+frame.height/2);
    await page.mouse.down();
    await page.waitForFunction(()=>document.querySelector("video").playbackRate===3,null,{timeout:2000});
    const boost = page.locator(".boost");
    assert.equal(await boost.textContent(),"3×");
    const badge = await boost.boundingBox();
    assert.ok(badge.width < 50);
    assert.equal(badge.x + badge.width/2, frame.x + frame.width/2);
    assert.equal(badge.y, frame.y + 12);
    assert.equal((await scan()).visibleControls,0);
    await page.mouse.up();
    assert.equal(await boost.isVisible(),false);
    assert.equal((await scan()).rate,1.75);
    await video.evaluate(e=>delete e.paused);
    await scan(false);
    assert.equal(await page.locator("main > div").count(),0);
    assert.equal(await video.evaluate(e=>e.controls),true);
    await scan();
    await video.evaluate(old=>{
      const e = document.createElement("video");
      e.preload="none";
      e.dataset.source="lazy.mp4";
      e.play = async () => { e.dataset.played = e.src; };
      old.replaceWith(e);
    });
    await scan();
    await button("Play").click();
    assert.equal((await scan()).inlineIntent,undefined);
    assert.equal(await video.getAttribute("data-played"),"https://example.org/lazy.mp4");
    assert.equal(page.url(),"about:blank");
    await video.evaluate(e=>{e.src="other.mp4";});
    await scan();
    assert.equal(await page.locator("main > div").count(),1);
    await video.evaluate(e=>Object.defineProperty(e,"duration",{value:Infinity}));
    assert.equal((await scan()).liveStream,1);
    assert.equal(await button("Download").count(),0);
    await button("More").click();
    assert.equal(await button("Add to library").count(),0);
    assert.equal(await button("Saved").count(),0);
    await button("Generate").click();
    assert.equal((await scan()).inlineIntent.name,"generate");
    await video.evaluate(e=>Object.defineProperty(e,"mediaKeys",{value:{}}));
    await scan();
    assert.equal(await page.locator("main > div").count(),0);
    // An MSE video may load a master, a rendition and an unrelated preview.
    await page.unrouteAll();
    await page.route("https://example.org/**",route=>route.fulfill({
      contentType:"text/html",body:'<video preload="none" controls style="width:360px;height:210px"></video>'}));
    await page.goto("https://example.org/watch");
    await page.evaluate(()=>{
      const movie=document.querySelector("video");
      Object.defineProperty(movie,"currentSrc",{value:"blob:https://example.org/video"});
      window.manifests=["/master.m3u8"];
      performance.getEntriesByType=()=>manifests.map(name=>({name}));
    });
    assert.equal((await scan()).inlineControls,true);
    await page.evaluate(()=>{
      window.firstLayer=document.querySelector("video + div");
      manifests.push("/rendition.m3u8");
    });
    const ambiguous=await scan();
    assert.equal(ambiguous.inlineControls,true);
    assert.equal(ambiguous.source,"");
    assert.ok(await page.evaluate(()=>firstLayer.isConnected && !document.querySelector("video").controls));
    await page.evaluate(()=>{manifests.length=1});
    assert.equal((await scan()).source,"https://example.org/master.m3u8");
    assert.ok(await page.evaluate(()=>firstLayer.isConnected));
    console.log("Inline geometry, controls, trusted clicks, lazy playback and cleanup passed");
  } finally {
    await browser.close();
  }
})();
