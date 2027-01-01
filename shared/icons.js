(function () {
  const ICONS = {
    // Streaming & Media Apps
    netflix: `<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M5.5 2h3.4l5.2 12.6V2h3.4v20h-3.3L8.9 9.1V22H5.5V2z"/></svg>`,
    youtube: `<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M22.2 6.8a2.8 2.8 0 0 0-2-2C18.4 4.3 12 4.3 12 4.3s-6.4 0-8.2.5a2.8 2.8 0 0 0-2 2C1.3 8.6 1.3 12 1.3 12s0 3.4.5 5.2a2.8 2.8 0 0 0 2 2c1.8.5 8.2.5 8.2.5s6.4 0 8.2-.5a2.8 2.8 0 0 0 2-2c.5-1.8.5-5.2.5-5.2s0-3.4-.5-5.2zM9.8 15.3V8.7l5.7 3.3-5.7 3.3z"/></svg>`,
    prime: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 14.5c4.5 3.6 11.5 3.6 16 0"/><path d="M17.5 14l2.8.4-.7 2.8"/><path d="M7.5 10.5V7.8a1.8 1.8 0 0 1 3.6 0v2.7"/><circle cx="15" cy="9" r="2"/></svg>`,
    disney: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3.5 11.5C6.5 6.8 11.2 4.5 15.8 5c2.7.3 4.7 2 4.7 4.1 0 3.2-4 5.7-9.6 5.9"/><path d="M8.5 8.2v10.2"/><path d="M5 17.5c3.5 1.8 8.8 2 14-.4"/></svg>`,
    plex: `<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M6.5 3h5.2l5.8 9-5.8 9H6.5l5.8-9-5.8-9z"/></svg>`,
    spotify: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9.5"/><path d="M7.5 9.8c3.1-.9 6.6-.7 9.4.7"/><path d="M8.3 13c2.5-.7 5.3-.5 7.6.6"/><path d="M9.1 16c1.9-.5 4-.3 5.7.5"/></svg>`,
    jellyfin: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" aria-hidden="true"><path d="M12 2.5C8.5 8 4.2 14.3 4.2 17.4c0 2.6 3.5 4.1 7.8 4.1s7.8-1.5 7.8-4.1c0-3.1-4.3-9.4-7.8-14.9z"/><path d="M12 9.4c-1.5 2.4-3.1 4.9-3.1 6.2 0 1 1.4 1.6 3.1 1.6s3.1-.6 3.1-1.6c0-1.3-1.6-3.8-3.1-6.2z"/></svg>`,
    kodi: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linejoin="round" aria-hidden="true"><path d="M12 2.2 21.8 12 12 21.8 2.2 12 12 2.2z"/><path d="M12 6.8v10.4"/><path d="M17.2 12 12 12"/><path d="M12 12l3.8-3.8"/></svg>`,
    twitch: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4.5 3h15v11.5L15 19h-4l-3.2 2.8V19H4.5V3z"/><path d="M11 7.5v4.5"/><path d="M15.5 7.5v4.5"/></svg>`,
    hbo: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3.5 8v8M3.5 12h4M7.5 8v8"/><circle cx="17.2" cy="12" r="3.4"/><circle cx="17.2" cy="12" r="1" fill="currentColor" stroke="none"/><path d="M10.2 8v8h2.1a2 2 0 0 0 0-4h-2.1m2.2 4a2 2 0 0 0 0-4"/></svg>`,
    appletv: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5.5 7.5h4.5M7.75 7.5v9"/><path d="m12.8 7.5 3 9 3-9"/><circle cx="19.5" cy="16" r="0.6" fill="currentColor" stroke="none"/></svg>`,
    steam: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="15.8" cy="8.2" r="3.2"/><circle cx="15.8" cy="8.2" r="1.1"/><circle cx="9.2" cy="15.6" r="2.6"/><path d="M3.2 12.6l5.4 2.2"/><path d="M13.3 10.1l-2.6 3.5"/><path d="M18.1 10.5l-6.6 6.2"/></svg>`,

    // System & Projector Controls
    wifi: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2.5 8.8a15.5 15.5 0 0 1 19 0"/><path d="M5.8 12.4a10.5 10.5 0 0 1 12.4 0"/><path d="M9.1 16a5.5 5.5 0 0 1 5.8 0"/><circle cx="12" cy="19.2" r="1" fill="currentColor" stroke="none"/></svg>`,
    bluetooth: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m7 7.5 10 9-5 4.5v-18l5 4.5-10 9"/></svg>`,
    hdmi: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3.5 8.5h17v4.2l-2.6 2.8H6.1l-2.6-2.8V8.5z"/><path d="M7.5 12h9"/></svg>`,
    usb: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 20V5"/><path d="m9 7.5 3-3 3 3"/><circle cx="12" cy="19.5" r="1.5" fill="currentColor" stroke="none"/><path d="M12 15.5 7.5 12V9.5"/><circle cx="7.5" cy="8.5" r="1.1"/><path d="M12 13.5l4.5-3.2V8"/><rect x="15.3" y="5.8" width="2.4" height="2.4" rx="0.4"/></svg>`,
    cast: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 16a5 5 0 0 1 5 5"/><path d="M3 12a9 9 0 0 1 9 9"/><path d="M3 8V6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-4"/><circle cx="3.8" cy="20.2" r="0.8" fill="currentColor" stroke="none"/></svg>`,
    focus: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 8V5a1 1 0 0 1 1-1h3"/><path d="M16 4h3a1 1 0 0 1 1 1v3"/><path d="M20 16v3a1 1 0 0 1-1 1h-3"/><path d="M8 20H5a1 1 0 0 1-1-1v-3"/><circle cx="12" cy="12" r="3"/></svg>`,
    keystone: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6.5 4.5h11l3 15h-17l3-15z"/><path d="M12 4.5v15" stroke-dasharray="2 2.4"/><path d="M5 12h14" stroke-dasharray="2 2.4"/></svg>`,
    brightness: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="4"/><path d="M12 2.5v2M12 19.5v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2.5 12h2M19.5 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg>`,
    volume: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M11 5.5 6.5 9H3.5v6h3L11 18.5v-13z"/><path d="M15.5 8.8a4.5 4.5 0 0 1 0 6.4"/><path d="M18.3 6a8.5 8.5 0 0 1 0 12"/></svg>`,
    settings: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.6 1.6 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.6 1.6 0 0 0-1.8-.3 1.6 1.6 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.6 1.6 0 0 0-1-1.5 1.6 1.6 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.6 1.6 0 0 0 .3-1.8 1.6 1.6 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.6 1.6 0 0 0 1.5-1 1.6 1.6 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.6 1.6 0 0 0 1.8.3H9a1.6 1.6 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.6 1.6 0 0 0 1 1.5 1.6 1.6 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.6 1.6 0 0 0-.3 1.8V9a1.6 1.6 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.6 1.6 0 0 0-1.5 1z"/></svg>`,
    search: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.8-3.8"/></svg>`,
    power: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3v9"/><path d="M17.6 6.4a8 8 0 1 1-11.2 0"/></svg>`,
    moon: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20.5 14.5A8.5 8.5 0 0 1 9.5 3.5a8.5 8.5 0 1 0 11 11z"/></svg>`,
    play: `<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M6.5 4.8v14.4a1 1 0 0 0 1.5.86l11.5-7.2a1 1 0 0 0 0-1.72L8 3.94a1 1 0 0 0-1.5.86z"/></svg>`,
    info: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 16v-4"/><circle cx="12" cy="8.2" r="0.6" fill="currentColor" stroke="none"/></svg>`,
    clock: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 7v5.2l3.4 2"/></svg>`,
    gamepad: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="2.5" y="7" width="19" height="10" rx="5"/><path d="M6.5 12h4M8.5 10v4"/><circle cx="15.5" cy="10.8" r="0.8" fill="currentColor" stroke="none"/><circle cx="17.8" cy="13.2" r="0.8" fill="currentColor" stroke="none"/></svg>`,

    // Extras for refined UI chrome
    home: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3.5 10.5 12 3.5l8.5 7"/><path d="M5.5 9.2V19a1.5 1.5 0 0 0 1.5 1.5h10a1.5 1.5 0 0 0 1.5-1.5V9.2"/></svg>`,
    film: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7.5 4v16M16.5 4v16M3 12h18M3 8h4.5M3 16h4.5M16.5 8H21M16.5 16H21"/></svg>`,
    music: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 18V6l11-2v12"/><circle cx="6.5" cy="18" r="2.5"/><circle cx="17.5" cy="16" r="2.5"/></svg>`,
    flame: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 21c4.1 0 7-2.9 7-6.8 0-3.2-2.2-5.7-4-8-.3 1.8-1.4 2.8-2.4 3.2.2-2.6-1.1-5-3.1-6.4.1 2.7-1.5 4.4-2.8 6C5.2 10.8 5 12.6 5 14.2 5 18.1 7.9 21 12 21z"/></svg>`,
    grid: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3.5" y="3.5" width="7" height="7" rx="1.5"/><rect x="13.5" y="3.5" width="7" height="7" rx="1.5"/><rect x="3.5" y="13.5" width="7" height="7" rx="1.5"/><rect x="13.5" y="13.5" width="7" height="7" rx="1.5"/></svg>`,
    sparkles: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3l1.6 4.9L18.5 9.5l-4.9 1.6L12 16l-1.6-4.9L5.5 9.5l4.9-1.6L12 3z"/><path d="M19 15l.7 2.1 2.1.7-2.1.7L19 20.6l-.7-2.1-2.1-.7 2.1-.7L19 15z"/></svg>`
  };

  function get(name) {
    return ICONS[name] || '';
  }

  function mount(root) {
    const scope = root || document;
    scope.querySelectorAll('[data-icon]').forEach((el) => {
      const name = el.getAttribute('data-icon');
      const svg = ICONS[name];
      if (svg) {
        el.innerHTML = svg;
      }
    });
  }

  window.ProjectorIcons = {
    icons: ICONS,
    get,
    mount
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', () => mount());
  } else {
    mount();
  }
})();
