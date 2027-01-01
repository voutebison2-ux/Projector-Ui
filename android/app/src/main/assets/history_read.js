// Reads the titles on a service's own "what you watched" page and loads more of it on each call.
(() => {
  const HISTORY = {
    "netflix.com": '.retableRow .title a, .retableRow a[href*="/title/"], main a[href*="/title/"]',
    "primevideo.com": '[data-automation-id^="wh-"] a[href*="/detail/"], [data-automation-id="activity-history-items"] a[href*="/detail/"]',
    "crunchyroll.com": 'main a[href*="/series/"], .erc-history-content a[href*="/series/"]'
  };
  const site = Object.keys(HISTORY).find(h => location.hostname === h || location.hostname.endsWith("." + h));
  if (!site) return "[]";
  const names = new Set();
  let entries = [];
  for (const a of document.querySelectorAll(HISTORY[site])) {
    const image = a.querySelector("img[alt]");
    const name = (a.textContent.trim() || a.getAttribute("aria-label") || (image && image.alt) || "").replace(/\s+/g, " ");
    if (name.length < 2 || name.length > 200 || names.has(name)) continue;
    names.add(name);
    entries.push(name);
  }
  const more = [...document.querySelectorAll("button")].find(b =>
    !b.disabled && /^(show|load|view|see) more$|^(afficher|voir|charger) plus$|^mehr (an)?zeigen$|^(mostrar|ver) más$|^mostra altro$/i.test(b.textContent.trim()));
  if (more) more.click();
  window.scrollTo(0, document.documentElement.scrollHeight);
  return JSON.stringify(entries.slice(0, 3000));
})();
