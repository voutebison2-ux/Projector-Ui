(function () {
  const DATA = {
    netflix: {
      name: 'Netflix',
      color: '#E50914',
      section: 'Continue Watching',
      summary: 'Continue: Dune: Part Two · 48m left',
      items: [
        { title: 'Dune: Part Two', meta: '48 min left', tag: 'Resume', progress: 64, gradA: '#7C2D12', gradB: '#180B08' },
        { title: 'Severance', meta: 'S2 · E4 · 22 min left', tag: 'Next Up', progress: 52, gradA: '#1E3A5F', gradB: '#0B1220' },
        { title: 'Past Lives', meta: '38 min left', tag: 'Resume', progress: 41, gradA: '#581C4C', gradB: '#120A16' }
      ]
    },
    youtube: {
      name: 'YouTube',
      color: '#FF3B30',
      section: 'New from Subscriptions',
      summary: 'New: MKBHD Studio Tour · 14:22',
      items: [
        { title: 'MKBHD · Studio Tour', meta: '14:22 · 2h ago', tag: 'New', progress: 0, gradA: '#7F1D1D', gradB: '#14090A' },
        { title: 'Veritasium · Dark Matter', meta: '21:08 · Today', tag: 'New', progress: 18, gradA: '#1D4ED8', gradB: '#0A1024' },
        { title: 'AD · Kyoto Home', meta: '11:45 · Yesterday', tag: 'Watch', progress: 0, gradA: '#78350F', gradB: '#170E07' }
      ]
    },
    prime: {
      name: 'Prime',
      color: '#00A8E1',
      section: 'Your Watchlist',
      summary: 'Continue: Fallout S1 · E6 · 31m left',
      items: [
        { title: 'Fallout', meta: 'S1 · E6 · 31 min left', tag: 'Resume', progress: 45, gradA: '#0E7490', gradB: '#07151B' },
        { title: 'The Boys', meta: 'S4 · E2 · Resume', tag: 'Resume', progress: 28, gradA: '#1E3A8A', gradB: '#0A0F24' },
        { title: 'Interstellar', meta: 'Watchlist · 2h 49m', tag: 'Movie', progress: 0, gradA: '#334155', gradB: '#0B1018' }
      ]
    },
    disney: {
      name: 'Disney+',
      color: '#3B82F6',
      section: 'Jump Back In',
      summary: 'Continue: Andor S2 · E3 · 19m left',
      items: [
        { title: 'Andor', meta: 'S2 · E3 · 19 min left', tag: 'Resume', progress: 68, gradA: '#1D4ED8', gradB: '#091124' },
        { title: 'Inside Out 2', meta: 'Watchlist · 1h 36m', tag: 'Family', progress: 0, gradA: '#6D28D9', gradB: '#120A22' },
        { title: 'The Bear', meta: 'S3 · E5 · 14 min left', tag: 'Resume', progress: 55, gradA: '#0F766E', gradB: '#081817' }
      ]
    },
    plex: {
      name: 'Plex',
      color: '#E5A00D',
      section: 'Recently Added',
      summary: 'Library: Blade Runner 2049 · 2h 44m',
      items: [
        { title: 'Blade Runner 2049', meta: 'Local Library · 2h 44m', tag: 'Library', progress: 22, gradA: '#B45309', gradB: '#171006' },
        { title: 'Arrival', meta: 'Local Library · 1h 56m', tag: 'Library', progress: 0, gradA: '#475569', gradB: '#0C1016' },
        { title: 'Spirited Away', meta: 'Local Library · 2h 05m', tag: 'Library', progress: 0, gradA: '#0F766E', gradB: '#081715' }
      ]
    },
    spotify: {
      name: 'Spotify',
      color: '#1DB954',
      section: 'Jump Back In',
      summary: 'Listening: Midnight Jazz · 42 tracks',
      items: [
        { title: 'Midnight Jazz', meta: 'Playlist · 42 tracks', tag: 'Playlist', progress: 36, gradA: '#15803D', gradB: '#07170D' },
        { title: 'Nils Frahm — All Melody', meta: 'Album · Resume', tag: 'Album', progress: 58, gradA: '#047857', gradB: '#061511' },
        { title: 'Late Night Focus', meta: 'Mix · 1h 18m', tag: 'Mix', progress: 0, gradA: '#1E40AF', gradB: '#091024' }
      ]
    },
    hdmi: {
      name: 'HDMI',
      color: '#A78BFA',
      section: 'Connected Devices',
      summary: 'Ready: PlayStation 5 on HDMI 1',
      items: [
        { title: 'PlayStation 5', meta: 'HDMI 1 · Ready to switch', tag: 'Ready', progress: 0, gradA: '#4338CA', gradB: '#0E0B24' },
        { title: 'MacBook Pro', meta: 'HDMI 2 · Connected', tag: 'Connected', progress: 0, gradA: '#6D28D9', gradB: '#120A24' },
        { title: 'Screen Mirror', meta: 'AirPlay & Cast · Ready', tag: 'Wireless', progress: 0, gradA: '#0E7490', gradB: '#07171E' }
      ]
    },
    resume: {
      name: 'Resume',
      color: '#FFFFFF',
      section: 'Continue Watching',
      summary: 'Last watched: Dune: Part Two · 48m left',
      items: [
        { title: 'Dune: Part Two', meta: 'Netflix · 48 min left', tag: 'Resume', progress: 64, gradA: '#7C2D12', gradB: '#180B08' }
      ]
    }
  };

  function get(key) {
    return DATA[key] || DATA.netflix;
  }

  function bindShelf(options) {
    const {
      gridEl,
      sectionEl,
      initialKey = 'netflix',
      cardClass = 'shelf-card',
      onUpdate
    } = options;

    function updateCards(key) {
      const entry = get(key);
      if (sectionEl) sectionEl.textContent = entry.section;
      if (gridEl) {
        const cards = gridEl.querySelectorAll('.' + cardClass);
        entry.items.forEach((item, idx) => {
          const card = cards[idx];
          if (!card) return;
          const titleEl = card.querySelector('[data-slot="title"]');
          const metaEl = card.querySelector('[data-slot="meta"]');
          const tagEl = card.querySelector('[data-slot="tag"]');
          const progEl = card.querySelector('[data-slot="progress"]');
          const progWrap = card.querySelector('[data-slot="progress-wrap"]');
          const artEl = card.querySelector('[data-slot="art"]');

          if (titleEl) titleEl.textContent = item.title;
          if (metaEl) metaEl.textContent = item.meta;
          if (tagEl) tagEl.textContent = item.tag;
          if (progEl) progEl.style.width = `${item.progress || 0}%`;
          if (progWrap) progWrap.style.opacity = item.progress > 0 ? '1' : '0';
          if (artEl) {
            artEl.style.background = `radial-gradient(circle at 78% 22%, ${item.gradA}, transparent 68%), linear-gradient(155deg, ${item.gradA}55, ${item.gradB})`;
          }
          const actVerb = key === 'hdmi' ? 'Switching to' : 'Playing';
          card.setAttribute('data-label', item.title);
          card.setAttribute('data-action', `${actVerb} ${item.title}…`);
        });
      }
      if (onUpdate) onUpdate(entry, key);
    }

    updateCards(initialKey);

    document.addEventListener('projector:focus', (e) => {
      const key = e.detail.el.getAttribute('data-app');
      if (key && DATA[key]) {
        updateCards(key);
      }
    });

    return { updateCards };
  }

  window.ProjectorContent = {
    data: DATA,
    get,
    bindShelf
  };
})();
