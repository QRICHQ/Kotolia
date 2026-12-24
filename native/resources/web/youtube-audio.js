// WebKit can return silence from createMediaElementSource for a MediaSource video.
// Keep a bounded window of the player's clear WebM audio in this document only.
// Nothing is fetched, decoded or passed to the app until the user starts captions.
(() => {
  if (window!==top || location.protocol!=="https:" || !/^(m\.|www\.)?youtube\.com$/.test(location.hostname)) return;
  const slot=Symbol.for("kotolia.youtubeAudio");
  const types=[window.MediaSource,window.ManagedMediaSource].filter(Boolean);
  if (!types.length || document[slot]) return;
  const urls=new Map(), protectedMedia=new WeakSet();
  const limit=2*1024*1024;
  let current;
  const create=URL.createObjectURL;
  URL.createObjectURL=function(object) {
    const url=create.apply(this,arguments);
    if (types.some(type=>object instanceof type)) {
      // Sites commonly revoke the URL immediately after attaching it.
      if (urls.size>=8) urls.delete(urls.keys().next().value);
      urls.set(url,object);
      object.addEventListener("sourceclose",()=>{
        urls.delete(url);
        if (current?.media===object) current=null;
      },{once:true});
    }
    return url;
  };
  document.addEventListener("encrypted",event=>{
    const media=urls.get(event.target.currentSrc);
    if (!media) return;
    protectedMedia.add(media);
    if (current?.media===media) current=null;
  },true);
  window.addEventListener("pagehide",()=>{current=null;urls.clear();});

  function observe(media,buffer) {
    const append=buffer.appendBuffer;
    buffer.appendBuffer=function(input) {
      const result=append.apply(this,arguments);
      try {
        // Never let a failed observation interrupt the site's append.
        if (protectedMedia.has(media) || !input.byteLength) return result;
        if (input.byteLength>limit) throw Error();
        const bytes=ArrayBuffer.isView(input)?new Uint8Array(input.buffer,input.byteOffset,input.byteLength):new Uint8Array(input);
        const tag=bytes.length>=4?new DataView(bytes.buffer,bytes.byteOffset,4).getUint32(0):0;
        if (tag===0x1a45dfa3) {
          // One initialization segment, with no WebM ContentEncodings.
          if (bytes.length>65536 || bytes.some((b,i)=>b===0x6d && bytes[i+1]===0x80)) throw Error();
          current={media,buffer,parts:[],size:0,index:0,header:new Blob([bytes])};
        } else if (current?.buffer===buffer) {
          const ranges=buffer.buffered;
          const start=ranges.length?ranges.end(ranges.length-1):0;
          const data=new Blob([bytes]);
          const {parts}=current;
          parts.push({data,start,cluster:tag===0x1f43b675,id:++current.index});
          current.size+=data.size;
          while (current.size>limit || parts.length>2048) current.size-=parts.shift().data.size;
        }
      } catch {
        if (current?.buffer===buffer) current=null;
      }
      return result;
    };
  }
  const installed=new Set();
  for (const type of types) {
    const add=type.prototype.addSourceBuffer;
    if (!add || installed.has(add)) continue;
    const wrapped=function(mime) {
      const buffer=add.apply(this,arguments);
      try {
        if (/^audio\/webm\b.*opus/i.test(mime)) observe(this,buffer);
      } catch { /* A browser can forbid overriding native methods. */ }
      return buffer;
    };
    installed.add(wrapped);
    type.prototype.addSourceBuffer=wrapped;
  }

  document[slot]=(video,signal)=>{
    const media=urls.get(video.currentSrc);
    const channel=current;
    if (!channel || channel.media!==media || video.mediaKeys || video.closest(".ad-showing")) return;
    const {parts,header,buffer}=channel;
    const details=video.closest("#movie_player")?.getPlayerResponse?.()?.videoDetails;
    const ahead=Number.isFinite(video.duration) && video.duration>0 && !details?.isLive;
    function cluster() {
      for (let i=parts.length-1;i>=0;i--) {
        if (parts[i].cluster && parts[i].start<=video.currentTime+0.1) return parts[i];
      }
    }
    const first=cluster();
    if (!first) return;
    let next=first.id;
    // A seek inside submitted audio only moves the caption cursor. Never decode
    // the same WebM clusters twice into one run.
    if (!ahead) video.addEventListener("seeked",()=>{next=cluster()?.id ?? 0;},{signal});
    return {header,start:first.start,ahead,pump(put) {
      if (current!==channel || protectedMedia.has(media) || video.mediaKeys || video.closest(".ad-showing") ||
          !next || next<parts[0]?.id) throw Error();
      if (video.seeking) return false;
      const pending=[];
      for (let i=next-parts[0].id;i<parts.length;i++) {
        const part=parts[i];
        if (!ahead && !video.ended && part.start>video.currentTime+0.5) break;
        pending.push(part.data);
        next=part.id+1;
      }
      if (pending.length) put(new Blob(pending));
      // Flush the last utterance before playback ends. An empty queue alone
      // only means we caught up with the network, not that this film is over.
      if (!ahead || buffer.updating || media.readyState!=="ended") return false;
      const ranges=buffer.buffered;
      for (let i=0;i<ranges.length;i++) {
        if (ranges.start(i)<=video.currentTime+0.1 && ranges.end(i)>=video.duration-0.1) return true;
      }
      return false;
    }};
  };
})();
