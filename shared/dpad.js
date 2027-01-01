(function () {
  const DEFAULT_DESIGNS = [
    { id: 1, file: '01-cinema-noir.html', name: 'Cinema Noir' },
    { id: 2, file: '02-glass-aurora.html', name: 'Liquid Glass Aurora' },
    { id: 3, file: '03-zen-paper.html', name: 'Kyoto Zen' },
    { id: 4, file: '04-braun-tactile.html', name: 'Braun Tactile' },
    { id: 5, file: '05-midnight-vinyl.html', name: 'Midnight Lounge' },
    { id: 6, file: '06-kinetic-poster.html', name: 'Kinetic Swiss Poster' },
    { id: 7, file: '07-horizon-dock.html', name: 'Horizon Canvas' },
    { id: 8, file: '08-cyber-prism.html', name: 'Obsidian Prism' },
    { id: 9, file: '09-nordic-mist.html', name: 'Nordic Fog' },
    { id: 10, file: '10-monolith-os.html', name: 'Monolith OS' }
  ];

  const isInIframe = (() => {
    try { return window.self !== window.top; } catch (e) { return true; }
  })();

  let state = {
    id: 1,
    total: 10,
    name: 'Projector Home',
    designs: DEFAULT_DESIGNS,
    currentFocused: null,
    hudTimer: null,
    toastTimer: null,
    hudEl: null,
    toastEl: null
  };

  function injectStyles() {
    if (document.getElementById('pui-shared-styles')) return;
    const style = document.createElement('style');
    style.id = 'pui-shared-styles';
    style.textContent = `
      [data-focusable] {
        cursor: pointer;
        outline: none;
        user-select: none;
        -webkit-tap-highlight-color: transparent;
      }
      .pui-hud {
        position: fixed;
        right: 22px;
        bottom: 18px;
        z-index: 9998;
        display: inline-flex;
        align-items: center;
        gap: 10px;
        padding: 7px 12px;
        border-radius: 999px;
        background: rgba(12, 12, 16, 0.72);
        backdrop-filter: blur(18px);
        -webkit-backdrop-filter: blur(18px);
        border: 1px solid rgba(255, 255, 255, 0.14);
        color: rgba(255, 255, 255, 0.88);
        font: 500 12px/1 'Inter', -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif;
        letter-spacing: 0.01em;
        box-shadow: 0 12px 32px rgba(0, 0, 0, 0.45);
        transition: opacity 0.4s ease, transform 0.4s ease;
        opacity: 1;
      }
      .pui-hud.is-hidden {
        opacity: 0;
        transform: translateY(6px);
        pointer-events: none;
      }
      .pui-hud-btn {
        background: rgba(255, 255, 255, 0.08);
        border: 1px solid rgba(255, 255, 255, 0.1);
        color: rgba(255, 255, 255, 0.92);
        border-radius: 999px;
        padding: 4px 8px;
        font: inherit;
        cursor: pointer;
        transition: background 0.2s ease, transform 0.15s ease;
      }
      .pui-hud-btn:hover {
        background: rgba(255, 255, 255, 0.2);
      }
      .pui-hud-sep {
        width: 1px;
        height: 12px;
        background: rgba(255, 255, 255, 0.18);
      }
      .pui-hud-title {
        font-weight: 600;
        color: #fff;
        white-space: nowrap;
      }
      .pui-hud-num {
        font-variant-numeric: tabular-nums;
        color: rgba(255, 255, 255, 0.62);
      }
      .pui-hud-hint {
        color: rgba(255, 255, 255, 0.52);
        white-space: nowrap;
      }
      .pui-toast {
        position: fixed;
        top: 28px;
        left: 50%;
        transform: translate(-50%, -14px) scale(0.96);
        z-index: 9999;
        display: inline-flex;
        align-items: center;
        gap: 10px;
        padding: 12px 22px;
        border-radius: 999px;
        background: rgba(14, 15, 20, 0.86);
        backdrop-filter: blur(22px);
        -webkit-backdrop-filter: blur(22px);
        border: 1px solid rgba(255, 255, 255, 0.18);
        color: #ffffff;
        font: 500 14px/1.2 'Inter', -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif;
        letter-spacing: 0.01em;
        box-shadow: 0 20px 48px rgba(0, 0, 0, 0.55);
        opacity: 0;
        pointer-events: none;
        transition: opacity 0.25s ease, transform 0.28s cubic-bezier(0.2, 0.8, 0.2, 1);
      }
      .pui-toast.is-visible {
        opacity: 1;
        transform: translate(-50%, 0) scale(1);
      }
      .pui-toast-dot {
        width: 8px;
        height: 8px;
        border-radius: 50%;
        background: var(--pui-accent, #ffffff);
        box-shadow: 0 0 12px var(--pui-accent, rgba(255,255,255,0.7));
      }
      .is-pressed {
        transform: scale(0.96) !important;
        transition: transform 0.12s ease !important;
      }
      @media (max-width: 900px) {
        .pui-hud-hint { display: none; }
      }
    `;
    document.head.appendChild(style);
  }

  function pad2(n) {
    return String(n).padStart(2, '0');
  }

  function updateClocks() {
    const now = new Date();
    const h24 = now.getHours();
    const h12 = h24 % 12 || 12;
    const min = pad2(now.getMinutes());
    const sec = pad2(now.getSeconds());
    const ampm = h24 >= 12 ? 'PM' : 'AM';

    const dateShort = now.toLocaleDateString('en-US', {
      weekday: 'short',
      month: 'short',
      day: 'numeric'
    });
    const dateLong = now.toLocaleDateString('en-US', {
      weekday: 'long',
      month: 'long',
      day: 'numeric'
    });
    const dayName = now.toLocaleDateString('en-US', { weekday: 'long' });

    document.querySelectorAll('[data-clock]').forEach((el) => {
      const fmt = el.getAttribute('data-clock-format');
      if (fmt === '12') {
        el.textContent = `${h12}:${min}`;
      } else {
        el.textContent = `${pad2(h24)}:${min}`;
      }
    });
    document.querySelectorAll('[data-ampm]').forEach((el) => {
      el.textContent = ampm;
    });
    document.querySelectorAll('[data-clock-seconds]').forEach((el) => {
      el.textContent = sec;
    });
    document.querySelectorAll('[data-date]').forEach((el) => {
      el.textContent = el.getAttribute('data-date-format') === 'long' ? dateLong : dateShort;
    });
    document.querySelectorAll('[data-day]').forEach((el) => {
      el.textContent = dayName;
    });
  }

  function getFocusableElements() {
    return Array.from(document.querySelectorAll('[data-focusable]')).filter((el) => {
      if (el.disabled || el.getAttribute('aria-disabled') === 'true') return false;
      const style = window.getComputedStyle(el);
      if (style.display === 'none' || style.visibility === 'hidden') return false;
      const rect = el.getBoundingClientRect();
      return rect.width > 0 && rect.height > 0;
    });
  }

  function setFocus(el, shouldScroll) {
    if (!el || el === state.currentFocused) return;
    const prev = state.currentFocused;
    if (prev) prev.classList.remove('is-focused');
    state.currentFocused = el;
    if (!el.hasAttribute('tabindex')) el.setAttribute('tabindex', '-1');
    el.classList.add('is-focused');
    if (!isInIframe) {
      try { el.focus({ preventScroll: !shouldScroll }); } catch (e) {}
    }
    el.dispatchEvent(new CustomEvent('projector:focus', {
      bubbles: true,
      detail: { el, prev }
    }));
  }

  function findNextInDirection(current, dir) {
    const items = getFocusableElements();
    if (!items.length) return null;
    if (!current || !items.includes(current)) return items[0];

    const cRect = current.getBoundingClientRect();
    const cx = cRect.left + cRect.width / 2;
    const cy = cRect.top + cRect.height / 2;

    let best = null;
    let bestScore = Infinity;

    for (const el of items) {
      if (el === current) continue;
      const r = el.getBoundingClientRect();
      const ex = r.left + r.width / 2;
      const ey = r.top + r.height / 2;
      const dx = ex - cx;
      const dy = ey - cy;

      let primary = 0;
      let ortho = 0;
      let overlap = false;

      if (dir === 'right') {
        if (dx <= 6) continue;
        primary = dx;
        ortho = Math.abs(dy);
        overlap = !(r.bottom < cRect.top || r.top > cRect.bottom);
      } else if (dir === 'left') {
        if (dx >= -6) continue;
        primary = -dx;
        ortho = Math.abs(dy);
        overlap = !(r.bottom < cRect.top || r.top > cRect.bottom);
      } else if (dir === 'down') {
        if (dy <= 6) continue;
        primary = dy;
        ortho = Math.abs(dx);
        overlap = !(r.right < cRect.left || r.left > cRect.right);
      } else if (dir === 'up') {
        if (dy >= -6) continue;
        primary = -dy;
        ortho = Math.abs(dx);
        overlap = !(r.right < cRect.left || r.left > cRect.right);
      }

      // Strongly reward row/column alignment and overlapping projections
      const penalty = overlap ? 0.55 : 2.35;
      const score = primary + ortho * penalty + Math.sqrt(primary * primary + ortho * ortho) * 0.15;

      if (score < bestScore) {
        bestScore = score;
        best = el;
      }
    }

    return best;
  }

  function showToast(message) {
    if (!state.toastEl) {
      const el = document.createElement('div');
      el.className = 'pui-toast';
      el.setAttribute('role', 'status');
      el.setAttribute('aria-live', 'polite');
      el.innerHTML = `<span class="pui-toast-dot"></span><span class="pui-toast-text"></span>`;
      document.body.appendChild(el);
      state.toastEl = el;
    }
    const textEl = state.toastEl.querySelector('.pui-toast-text');
    textEl.textContent = message;
    state.toastEl.classList.add('is-visible');
    clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(() => {
      state.toastEl.classList.remove('is-visible');
    }, 1800);
  }

  function activateElement(el) {
    if (!el) return;
    el.classList.add('is-pressed');
    setTimeout(() => el.classList.remove('is-pressed'), 140);

    const label = el.getAttribute('data-label') || el.getAttribute('aria-label') || el.textContent.trim().split('\n')[0];
    const customAction = el.getAttribute('data-action');
    const msg = customAction || (label ? `Launching ${label}…` : 'Selected');
    showToast(msg);

    el.dispatchEvent(new CustomEvent('projector:select', {
      bubbles: true,
      detail: { el, label, action: msg }
    }));
  }

  function goToDesign(targetId) {
    const wrapped = ((targetId - 1) % state.designs.length + state.designs.length) % state.designs.length;
    const target = state.designs[wrapped];
    if (!target) return;
    window.location.href = target.file;
  }

  function goToGallery() {
    window.location.href = '../index.html';
  }

  function toggleFullscreen() {
    if (!document.fullscreenElement) {
      const p = document.documentElement.requestFullscreen && document.documentElement.requestFullscreen();
      if (p && p.catch) p.catch(() => showToast('Press F11 for fullscreen'));
    } else if (document.exitFullscreen) {
      document.exitFullscreen().catch(() => {});
    }
  }

  function revealHud() {
    if (!state.hudEl) return;
    state.hudEl.classList.remove('is-hidden');
    clearTimeout(state.hudTimer);
    state.hudTimer = setTimeout(() => {
      state.hudEl.classList.add('is-hidden');
    }, 4000);
  }

  function buildHud() {
    if (isInIframe) return;
    const el = document.createElement('div');
    el.className = 'pui-hud';
    el.innerHTML = `
      <span class="pui-hud-num">${pad2(state.id)}/${pad2(state.total)}</span>
      <span class="pui-hud-title">${state.name}</span>
      <span class="pui-hud-sep"></span>
      <span class="pui-hud-hint">←→↑↓ Remote · [ ] Switch · F Full · G Gallery</span>
      <button class="pui-hud-btn" type="button" data-pui="prev" title="Previous design ([)">‹</button>
      <button class="pui-hud-btn" type="button" data-pui="next" title="Next design (])">›</button>
      <button class="pui-hud-btn" type="button" data-pui="fs" title="Fullscreen (F)">⛶</button>
      <button class="pui-hud-btn" type="button" data-pui="gallery" title="Gallery (G)">Gallery</button>
    `;
    el.addEventListener('click', (e) => {
      const btn = e.target.closest('[data-pui]');
      if (!btn) return;
      const act = btn.getAttribute('data-pui');
      if (act === 'prev') goToDesign(state.id - 1);
      if (act === 'next') goToDesign(state.id + 1);
      if (act === 'fs') toggleFullscreen();
      if (act === 'gallery') goToGallery();
    });
    document.body.appendChild(el);
    state.hudEl = el;
    revealHud();
  }

  function bindEvents() {
    if (isInIframe) return;

    document.addEventListener('mousemove', revealHud, { passive: true });
    document.addEventListener('mousedown', revealHud, { passive: true });

    document.addEventListener('mouseover', (e) => {
      const target = e.target.closest('[data-focusable]');
      if (target) setFocus(target, false);
    });

    document.addEventListener('click', (e) => {
      const target = e.target.closest('[data-focusable]');
      if (target && !e.target.closest('.pui-hud')) {
        setFocus(target, false);
        activateElement(target);
      }
    });

    document.addEventListener('keydown', (e) => {
      revealHud();
      const tag = (e.target && e.target.tagName) || '';
      if (tag === 'INPUT' || tag === 'TEXTAREA') return;

      const key = e.key;
      if (key === 'ArrowRight') {
        e.preventDefault();
        const next = findNextInDirection(state.currentFocused, 'right');
        if (next) setFocus(next, false);
      } else if (key === 'ArrowLeft') {
        e.preventDefault();
        const next = findNextInDirection(state.currentFocused, 'left');
        if (next) setFocus(next, false);
      } else if (key === 'ArrowDown') {
        e.preventDefault();
        const next = findNextInDirection(state.currentFocused, 'down');
        if (next) setFocus(next, false);
      } else if (key === 'ArrowUp') {
        e.preventDefault();
        const next = findNextInDirection(state.currentFocused, 'up');
        if (next) setFocus(next, false);
      } else if (key === 'Enter' || key === ' ') {
        if (state.currentFocused) {
          e.preventDefault();
          activateElement(state.currentFocused);
        }
      } else if (key === '[' || key === 'PageUp') {
        e.preventDefault();
        goToDesign(state.id - 1);
      } else if (key === ']' || key === 'PageDown') {
        e.preventDefault();
        goToDesign(state.id + 1);
      } else if (key >= '1' && key <= '9') {
        e.preventDefault();
        goToDesign(parseInt(key, 10));
      } else if (key === '0') {
        e.preventDefault();
        goToDesign(10);
      } else if (key === 'f' || key === 'F') {
        e.preventDefault();
        toggleFullscreen();
      } else if (key === 'g' || key === 'G') {
        e.preventDefault();
        goToGallery();
      } else if (key === 'Escape' && !document.fullscreenElement) {
        goToGallery();
      }
    });
  }

  function init(config) {
    state = Object.assign({}, state, config || {});
    if (!state.designs || !state.designs.length) state.designs = DEFAULT_DESIGNS;
    state.total = state.designs.length;

    const run = () => {
      injectStyles();
      if (window.ProjectorIcons) window.ProjectorIcons.mount();
      updateClocks();
      setInterval(updateClocks, 1000);
      buildHud();
      bindEvents();

      // Set initial focus
      const preferred = document.querySelector('[data-focus-default]') || getFocusableElements()[0];
      if (preferred) {
        setFocus(preferred, false);
      }
    };

    if (document.readyState === 'loading') {
      document.addEventListener('DOMContentLoaded', run);
    } else {
      run();
    }
  }

  window.ProjectorUI = {
    init,
    toast: showToast,
    setFocus,
    DESIGNS: DEFAULT_DESIGNS,
    isInIframe
  };
})();
