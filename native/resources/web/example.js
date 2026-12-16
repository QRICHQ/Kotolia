// @kotolia-host video.example.com
// Replace the host above when importing a file. The in-app editor sets it for you.
const plugin = {
  detectVideos(api) {
    const attr = "data-video-url";
    const links = Array.from(document.querySelectorAll("a[" + attr + "]"),
      el => el.getAttribute(attr));
    const videos = api.media.map(el => ({
      url: api.url(el.getAttribute(attr)),
      current: el === api.player,
      quality: el.getAttribute("data-quality") || ""
    }));
    return [...videos, ...links, ...api.defaults];
  },

  detectSubtitles(api) {
    // Keep the built-in track and resource candidates.
    return api.subtitles;
  }
};
