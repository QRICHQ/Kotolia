// Exercise the same pull protocol as the two native clients, using a generated media blob.
const fs = require("node:fs");
const assert = require("node:assert/strict");
const {chromium} = require("playwright");
const script = name => fs.readFileSync(__dirname + "/../resources/web/" + name + ".js","utf8");
(async()=>{
  const browser = await chromium.launch({executablePath:process.env.CHROMIUM_BIN});
  try {
    const page = await browser.newPage();
    await page.route("https://example.org/",route=>route.fulfill({contentType:"text/html",body:"<html></html>"}));
    await page.goto("https://example.org/");
    await page.setContent('<video width="320" height="180" muted loop></video>');
    const size = await page.evaluate(async()=>{
      const ctx = new AudioContext();
      await ctx.resume();
      const oscillator = ctx.createOscillator(), sink = ctx.createMediaStreamDestination();
      oscillator.connect(sink);
      oscillator.start();
      const canvas=document.createElement("canvas");
      const stream=canvas.captureStream(12);
      stream.addTrack(sink.stream.getAudioTracks()[0]);
      const paint=setInterval(()=>{
        const context=canvas.getContext("2d");
        context.fillStyle="hsl("+performance.now()%360+" 50% 50%)";
        context.fillRect(0,0,300,150);
      },60);
      const recorder = new MediaRecorder(stream,{mimeType:"video/webm;codecs=vp8,opus"});
      const data = new Promise(resolve=>recorder.ondataavailable=e=>resolve(e.data));
      recorder.start();
      await new Promise(resolve=>setTimeout(resolve,1800));
      recorder.stop();
      const blob=await data;
      clearInterval(paint);
      await ctx.close();
      const video=document.querySelector("video");
      video.src=URL.createObjectURL(blob);
      await video.play();
      const track=video.addTextTrack("captions","Example","en");
      track.mode="hidden";
      track.addCue(new VTTCue(0,1,"Example"));
      return blob.size;
    });
    const scan=()=>page.evaluate(script("media")+"({})");
    const {webSource:key}=await scan();
    assert.ok(key);
    const start=kind=>page.evaluate(script("capture")+"("+JSON.stringify(key)+",'"+kind+"','test')");
    const session="document[Symbol.for('kotolia.webPlayer')].sessions.get('test')";
    async function drain(recording = false) {
      const parts=[];
      let bytes=0, stopped=false;
      for(let i=0;i<250;i++){
        const row=await page.evaluate(session+".read()");
        assert.ok(!row.error);
        if(row.done) {
          await page.evaluate(session+".cancel()");
          if(recording) assert.ok(stopped, "Recording ended before the stop request");
          return Buffer.concat(parts);
        }
        if(row.data) {
          const chunk=Buffer.from(row.data,"base64");
          parts.push(chunk);
          bytes+=chunk.length;
        }
        // Pull while recording just like the clients. Some encoders only flush
        // on stop, so reserve the last 100 polls for the final recording data.
        if(recording && !stopped && (bytes>500 || i===149)) {
          await page.evaluate(session+".stop()");
          stopped=true;
        }
        await page.waitForTimeout(20);
      }
      assert.fail("Session did not finish");
    }
    assert.equal(await start("download"),true);
    assert.equal((await drain()).length,size);
    await start("text");
    assert.match((await drain()).toString(),/00:00:00.000 --> 00:00:01.000\nExample/);
    for (const mode of ["audio","record"]) {
      assert.equal(await start(mode),true);
      const captured=await drain(true);
      assert.ok(captured.length>500, mode+" capture returned "+captured.length+" bytes");
    }
    assert.equal(await start("record"),true);
    await page.evaluate(()=>Object.defineProperty(document.querySelector("video"),"mediaKeys",{value:{}}));
    assert.equal((await scan()).webSource,undefined);
    assert.equal(await start("record"),false);
    await page.route("https://m.youtube.com/**",route=>route.fulfill({contentType:"text/html",body:
      '<video width="320" height="180" preload="none"></video>'+
      '<ytm-transcript-segment-renderer><span class="segment-timestamp">0:01</span>'+
      '<span class="segment-text">Demo transcript</span></ytm-transcript-segment-renderer>'}));
    await page.goto("https://m.youtube.com/watch?v=example");
    await page.evaluate(()=>{
      window.ytInitialPlayerResponse={videoDetails:{videoId:"example"}};
      Object.defineProperties(document.querySelector("video"),{
        currentSrc:{value:"blob:https://m.youtube.com/demo"},duration:{value:10,writable:true}
      });
    });
    const youtube=await scan();
    assert.ok(youtube.webSource);
    assert.equal(await start("text"),false);
    await page.evaluate(script("capture")+"("+JSON.stringify(youtube.webSource)+",'text','test')");
    assert.match((await drain()).toString(),/00:00:01.000 --> 00:00:09.000\nDemo transcript/);
    // Simulate a player that buffered the whole film before the viewer tapped CC.
    await page.evaluate(()=>{
      window.MediaSource=class extends EventTarget {
        addSourceBuffer() {
          return {buffered:{length:1,start:()=>0,end:()=>window.bufferEnd},appendBuffer() { window.appends++; }};
        }
      };
      URL.createObjectURL=()=>"blob:https://m.youtube.com/demo";
      window.appends=0;
    });
    await page.evaluate(script("youtube-audio"));
    await page.evaluate(()=>{
      const media=window.media=new MediaSource();
      URL.createObjectURL(media);
      const audio=media.addSourceBuffer('audio/webm; codecs="opus"');
      const video=document.querySelector("video");
      Object.defineProperties(video,{currentTime:{value:5,writable:true},paused:{value:false,writable:true}});
      const push=window.push=(time,data)=>{
        window.bufferEnd=time;
        audio.appendBuffer(new Uint8Array([0,...data]).subarray(1));
      };
      push(0,[26,69,223,163]);
      push(0,[31,67,182,117,1]);
      push(4,[31,67,182,117,2]);
      push(5,[3]);
      push(9,[31,67,182,117,4]);
      history.replaceState(null,"","/watch?v=example&t=5");
    });
    assert.equal((await scan()).webSource,youtube.webSource);
    assert.equal(await page.evaluate(()=>appends),5);
    const beginAudio=()=>page.evaluate(script("capture")+"("+JSON.stringify(youtube.webSource)+",'audio','test')");
    assert.equal(await beginAudio(),true);
    assert.deepEqual(await page.evaluate(session+".audioInfo()"),{format:"webm",startMs:4000,ahead:true});
    // Pausing does not prevent reading ahead. A seek within submitted data must not repeat it.
    await page.evaluate(()=>{document.querySelector("video").paused=true;});
    await page.evaluate(session+".read()");
    await page.evaluate(()=>{
      const v=document.querySelector("video");
      v.currentTime=9;
      v.dispatchEvent(new Event("seeked"));
      v.currentTime=5;
      v.dispatchEvent(new Event("seeked"));
      window.push(9.5,[5]);
      window.bufferEnd=10;
      window.media.readyState="ended";
    });
    assert.deepEqual([...(await drain())],[26,69,223,163,31,67,182,117,2,3,31,67,182,117,4,5]);
    // Live playback stays paced, even if the player has already buffered later clusters.
    await page.evaluate(()=>{
      const v=document.querySelector("video");
      v.duration=Infinity;
      v.paused=false;
      window.media.readyState="open";
    });
    await beginAudio();
    assert.equal((await page.evaluate(session+".audioInfo()")).ahead,false);
    await page.evaluate(session+".read()");
    await page.evaluate(session+".stop()");
    assert.deepEqual([...(await drain())],[26,69,223,163,31,67,182,117,2,3]);
    await page.evaluate(()=>{document.querySelector("video").duration=10;});
    await beginAudio();
    await page.evaluate(()=>document.querySelector("video").dispatchEvent(new Event("encrypted")));
    assert.equal((await page.evaluate(session+".read()")).error,true);
    await page.evaluate(()=>history.replaceState(null,"","/watch?v=another"));
    assert.notEqual((await scan()).webSource,youtube.webSource);
    assert.equal(await beginAudio(),false);
    console.log("Web media capture, complete blob transfer, caption cues and protected-media cleanup passed");
  } finally { await browser.close(); }
})();
