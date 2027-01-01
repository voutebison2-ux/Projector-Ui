// Reports long videos to the launcher. Does nothing until a video plays, then reads it every 15 s.
(() => {
  if (window.__picWatching || !window.picWatch) return;
  window.__picWatching = true;
  let timer = 0, path = "", names = [];

  const text = s => { const e = document.querySelector(s); return e ? e.textContent.trim() : ""; };
  const longest = () => [...document.querySelectorAll("video")]
    .filter(v => isFinite(v.duration) && v.duration >= 900)
    .sort((a, b) => b.duration - a.duration)[0];

  const report = () => {
    const v = longest();
    if (!v) return;
    const m = navigator.mediaSession && navigator.mediaSession.metadata;
    const og = document.querySelector('meta[property="og:title"]');
    const now = [
      text('[data-uia="video-title"] h4') || text('[data-uia="video-title"]'),
      text(".atvwebplayersdk-title-text"),
      m && m.title, m && m.artist, m && m.album, og && og.content, document.title
    ].filter(Boolean).map(s => String(s).slice(0, 200));
    // Players hide their title while playing, so keep the fullest list seen on this page.
    if (path !== location.href) { path = location.href; names = []; }
    if (now.length > names.length) names = now;
    window.picWatch.postMessage(JSON.stringify({ t: v.currentTime, d: v.duration, names }));
  };
  const check = () => {
    report();
    const v = longest();
    if (!v || v.paused || v.ended) { clearInterval(timer); timer = 0; }
  };
  document.addEventListener("playing", e => {
    if (e.target.tagName !== "VIDEO") return;
    setTimeout(report, 3000);
    if (!timer) timer = setInterval(check, 15000);
  }, true);
  for (const name of ["pause", "ended"]) document.addEventListener(name, report, true);
})();
