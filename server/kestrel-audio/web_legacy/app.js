/* ==========================================================================
   Kestrel Audiobook Server — Modern Client Application
   Integrated with RaveBSD Discovery & High-Speed Engine
   ========================================================================== */

const TOKEN_KEY = 'kestrel.token';
const STATE_KEY = 'kestrel.client.playback';
const RATES = [0.75, 1, 1.25, 1.5, 1.75, 2, 2.5];

const state = {
  books: [],
  wishlist: [],
  downloads: [],
  format: 'all',
  activeBook: null,
  tracks: [],
  trackIdx: 0,
  rateIdx: 1,
  activeProvider: 'all',
  discoverResults: [],
  loadingDownloads: false,
  scannedFromCatalog: null,
  previousCatalogState: null,
};

const $ = (id) => document.getElementById(id);

function getToken() {
  return localStorage.getItem(TOKEN_KEY) || '';
}

function readClientMap() {
  try {
    return JSON.parse(localStorage.getItem(STATE_KEY) || '{}');
  } catch {
    return {};
  }
}

function saveClientPos(book, sec, rate, trackIdx) {
  if (!book || !book.id) return;
  const map = readClientMap();
  const globalSec = trackGlobalSec(trackIdx) + Math.max(0, Math.round(sec || 0));
  map[book.id] = {
    bookId: book.id,
    title: book.title,
    author: book.author,
    coverUrl: book.coverUrl || `/api/v1/books/${book.id}/cover`,
    positionSec: Math.max(0, Math.round(sec || 0)),
    trackIdx: trackIdx || 0,
    globalSec,
    durationSec: book.durationSec || 0,
    rate,
    updatedAt: new Date().toISOString(),
  };
  localStorage.setItem(STATE_KEY, JSON.stringify(map));
}

function clearClientPos(bookId) {
  const map = readClientMap();
  if (map[bookId]) {
    delete map[bookId];
    localStorage.setItem(STATE_KEY, JSON.stringify(map));
  }
}

function trackGlobalSec(trackIdx) {
  let total = 0;
  for (let i = 0; i < trackIdx && i < state.tracks.length; i++) {
    total += state.tracks[i].durationSec || 0;
  }
  return total;
}

function fmtClock(sec) {
  sec = Math.max(0, Math.floor(sec || 0));
  const h = Math.floor(sec / 3600);
  const m = Math.floor((sec % 3600) / 60);
  const s = sec % 60;
  return h > 0
    ? `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
    : `${m}:${String(s).padStart(2, '0')}`;
}

function fmtMin(min) {
  if (!min) return '—';
  const h = Math.floor(min / 60);
  const m = Math.round(min % 60);
  return h > 0 ? `${h}h ${m}m` : `${m}m`;
}

function fmtBytes(bytes) {
  const n = Number(bytes || 0);
  if (!n) return '—';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let i = 0;
  let v = n;
  while (v >= 1024 && i < units.length - 1) {
    v /= 1024;
    i++;
  }
  return `${v.toFixed(v >= 10 || i === 0 ? 0 : 1)} ${units[i]}`;
}

function fmtSpeed(bps) {
  if (!bps) return '0 KB/s';
  return `${fmtBytes(bps)}/s`;
}

function fmtEta(sec) {
  if (sec === null || sec === undefined || sec < 0) return '—';
  if (sec < 60) return `${Math.round(sec)}s`;
  if (sec < 3600) return `${Math.round(sec / 60)}m`;
  return `${Math.floor(sec / 3600)}h ${Math.round((sec % 3600) / 60)}m`;
}

function escapeHtml(str) {
  return String(str || '').replace(/[&<>"']/g, (c) => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;',
  }[c]));
}

function toast(msg, isError = false) {
  const el = $('toast');
  el.textContent = msg;
  el.style.borderColor = isError ? 'rgba(239, 68, 68, 0.4)' : 'rgba(255, 255, 255, 0.15)';
  el.classList.remove('hidden');
  clearTimeout(toast._t);
  toast._t = setTimeout(() => el.classList.add('hidden'), 3200);
}

async function api(path, opts = {}) {
  const headers = new Headers(opts.headers || {});
  const tok = getToken();
  if (tok) headers.set('Authorization', `Bearer ${tok}`);
  if (opts.body && !(opts.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  const res = await fetch(path, { ...opts, headers });
  if (res.status === 204) return null;
  if (res.status === 401) {
    toast('Authentication required — set token in Server & Auth', true);
    switchTab('settings');
    throw new Error('Unauthorized');
  }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.message || `HTTP ${res.status}`);
  return data;
}

function streamUrl(bookId, trackIdx = 0) {
  const tok = getToken();
  const params = new URLSearchParams();
  if (trackIdx > 0) params.set('track', String(trackIdx));
  if (tok) params.set('token', tok);
  const qs = params.toString();
  return `/api/v1/books/${bookId}/stream${qs ? `?${qs}` : ''}`;
}

// ---------------------------------------------------------------- Navigation
function switchTab(tab) {
  document.querySelectorAll('.nav-btn').forEach((b) => b.classList.toggle('active', b.dataset.tab === tab));
  document.querySelectorAll('.view').forEach((v) => v.classList.toggle('active', v.id === `view-${tab}`));

  const titles = {
    library: { title: 'Audiobook Library', sub: 'Your indexed collection on SSD' },
    discover: { title: 'Discover & Search', sub: 'Search AudiobookBay, Archive.org & LibriVox via RaveBSD' },
    downloads: { title: 'Download Engine', sub: 'Background BitTorrent & direct HTTP tasks' },
    wishlist: { title: 'Wishlist Queue', sub: 'Saved audiobooks to acquire' },
    settings: { title: 'Server & Runtime', sub: 'Hardware budget, authentication & diagnostics' },
  };

  const meta = titles[tab] || { title: 'Kestrel', sub: '' };
  $('page-title').textContent = meta.title;
  $('page-subtitle').textContent = meta.sub;

  if (tab === 'downloads') loadDownloads(true);
  if (tab === 'discover' && !state.discoverResults.length) runDiscoverSearch();
}

// ---------------------------------------------------------------- Data Loaders
async function loadAll() {
  try {
    const h = await api('/api/v1/health');
    $('meta-rss').textContent = `${h.rssMb} / ${h.maxRamMb} MB`;
    $('server-config-json').textContent = JSON.stringify(h, null, 2);
  } catch {}

  try {
    const [bRes, wRes] = await Promise.all([
      api('/api/v1/books'),
      api('/api/v1/wishlist'),
    ]);
    state.books = bRes.books || [];
    state.wishlist = wRes.items || [];
    $('nav-books-count').textContent = state.books.length;
    $('nav-wish-count').textContent = state.wishlist.length;
    renderLibrary();
    renderWishlist();
  } catch {}

  loadDownloads(false);
}

async function loadDownloads(force) {
  if (state.loadingDownloads) return;
  state.loadingDownloads = true;
  try {
    const res = await api('/api/v1/downloads');
    state.downloads = res.jobs || [];
    const active = state.downloads.filter((j) =>
      ['queued', 'resolving', 'downloading', 'importing'].includes(j.status)
    ).length;
    $('nav-downloads-count').textContent = active;
    $('nav-downloads-count').classList.toggle('alert', active > 0);
    if (force || $('view-downloads').classList.contains('active')) {
      renderDownloads();
    }
  } catch {}
  state.loadingDownloads = false;
}

// ---------------------------------------------------------------- Library View
function renderResumeBar() {
  const bar = $('client-resume-bar');
  const map = readClientMap();
  const byId = new Map(state.books.map((b) => [b.id, b]));
  const items = Object.values(map)
    .filter((x) => byId.has(x.bookId) && (x.globalSec || x.positionSec) > 1)
    .sort((a, b) => (b.updatedAt || '').localeCompare(a.updatedAt || ''))
    .slice(0, 3);

  if (!items.length) {
    bar.classList.add('hidden');
    return;
  }

  bar.classList.remove('hidden');
  bar.innerHTML = `
    <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:12px;">
      <div>
        <strong style="font-size:14px;color:var(--ink);">Continue Listening</strong>
        <span class="muted" style="font-size:12px;margin-left:6px;">· Remembers where you left off</span>
      </div>
      <button class="btn btn-secondary" style="padding:4px 10px;font-size:11.5px;" id="btn-clear-history">Clear History</button>
    </div>
    <div style="display:grid;grid-template-columns:repeat(auto-fill, minmax(260px, 1fr));gap:12px;">
      ${items.map((x) => {
        const pct = x.durationSec > 0 ? Math.min(100, Math.round(((x.globalSec || x.positionSec) / x.durationSec) * 100)) : 0;
        return `
          <div class="result-card" style="padding:12px;cursor:pointer;" data-resume="${x.bookId}">
            <img class="result-cover" src="${escapeHtml(x.coverUrl)}" onerror="this.src='/img/favicon.png'" />
            <div class="result-details" style="flex:1;">
              <div class="result-title truncate">${escapeHtml(x.title)}</div>
              <div class="muted" style="font-size:12px;">${escapeHtml(x.author || '')}</div>
              <div class="muted mono" style="color:var(--accent);font-size:11px;margin-top:2px;">
                Resume at ${fmtClock(x.globalSec || x.positionSec)} (${pct}%)
              </div>
            </div>
            <button class="play-circle-btn" style="width:36px;height:36px;flex-shrink:0;">
              <svg fill="currentColor" viewBox="0 0 24 24"><path d="M8 5v14l11-7z"></path></svg>
            </button>
          </div>`;
      }).join('')}
    </div>`;

  bar.querySelector('#btn-clear-history').onclick = (e) => {
    e.stopPropagation();
    localStorage.removeItem(STATE_KEY);
    renderResumeBar();
    toast('Listening history cleared');
  };

  bar.querySelectorAll('[data-resume]').forEach((card) => {
    card.onclick = () => {
      const book = byId.get(card.dataset.resume);
      if (book) playBook(book);
    };
  });
}

function renderLibrary() {
  renderResumeBar();
  const q = $('lib-search').value.trim().toLowerCase();
  const sort = $('lib-sort').value;

  let list = state.books.filter((b) => {
    if (state.format !== 'all' && b.format !== state.format) return false;
    if (!q) return true;
    return [b.title, b.author, b.narrator, b.series]
      .filter(Boolean)
      .some((v) => String(v).toLowerCase().includes(q));
  });

  list.sort((a, b) => {
    if (sort === 'author') return a.author.localeCompare(b.author);
    if (sort === 'title') return a.title.localeCompare(b.title);
    if (sort === 'duration') return (b.durationSec || 0) - (a.durationSec || 0);
    if (sort === 'added') return (b.addedAt || '').localeCompare(a.addedAt || '');
    return (
      (a.series || '~~~').localeCompare(b.series || '~~~') ||
      (a.seriesPosition || 9999) - (b.seriesPosition || 9999)
    );
  });

  const grid = $('library-grid');
  if (!list.length) {
    grid.innerHTML = `
      <div class="empty-state" style="grid-column: 1 / -1;">
        <svg fill="none" stroke="currentColor" stroke-width="1.5" viewBox="0 0 24 24"><path d="M12 6.253v13m0-13C10.832 5.477 9.246 5 7.5 5S4.168 5.477 3 6.253v13C4.168 18.477 5.754 18 7.5 18s3.332.477 4.5 1.253m0-13C13.168 5.477 14.754 5 16.5 5c1.747 0 3.332.477 4.5 1.253v13C19.832 18.477 18.247 18 16.5 18c-1.746 0-3.332.477-4.5 1.253"></path></svg>
        <h3>Your Library is Empty</h3>
        <p>Drop audiobooks into your server library folder (<code>/srv/audiobooks</code>) and click <strong>Rescan</strong>, or use <strong>Discover & Search</strong> to download books straight from AudiobookBay and archives.</p>
        <button class="btn btn-primary" onclick="switchTab('discover')">Explore Audiobooks</button>
      </div>`;
    return;
  }

  grid.innerHTML = list
    .map((b) => {
      const coverSrc = b.coverUrl || `/api/v1/books/${b.id}/cover`;
      const initials = (b.title || 'AB').slice(0, 2).toUpperCase();
      const trackLabel = b.trackCount > 1 ? ` · ${b.trackCount} tracks` : '';

      return `
        <article class="book-card">
          <div class="book-cover-wrap">
            <img class="book-cover-img" src="${escapeHtml(coverSrc)}" alt="${escapeHtml(b.title)}"
                 onerror="this.style.display='none'; this.nextElementSibling.style.display='flex';" />
            <div class="book-cover-fallback" style="display:none;">${escapeHtml(initials)}</div>
            <div class="book-cover-overlay">
              <button class="play-circle-btn" data-play="${b.id}" title="Play Audiobook">
                <svg fill="currentColor" viewBox="0 0 24 24"><path d="M8 5v14l11-7z"></path></svg>
              </button>
            </div>
          </div>

          <div class="book-info">
            ${b.series ? `<div class="book-series-pill truncate">${escapeHtml(b.series)}${b.seriesPosition ? ' #' + b.seriesPosition : ''}</div>` : ''}
            <div class="book-title truncate" title="${escapeHtml(b.title)}">${escapeHtml(b.title)}</div>
            <div class="book-author truncate">${escapeHtml(b.author)}</div>
          </div>

          <div class="book-footer">
            <span class="mono">${fmtClock(b.durationSec)}${trackLabel}</span>
            <div style="display:flex;gap:6px;align-items:center;">
              <span class="format-pill">${escapeHtml(b.format.toUpperCase())}</span>
              <button class="btn btn-secondary" style="padding:4px 8px;font-size:11px;" data-edit="${b.id}">Details</button>
            </div>
          </div>
        </article>`;
    })
    .join('');

  grid.querySelectorAll('[data-play]').forEach((btn) => {
    btn.onclick = (e) => {
      e.stopPropagation();
      playBook(state.books.find((b) => b.id === btn.dataset.play));
    };
  });

  grid.querySelectorAll('[data-edit]').forEach((btn) => {
    btn.onclick = (e) => {
      e.stopPropagation();
      openEditModal(state.books.find((b) => b.id === btn.dataset.edit));
    };
  });
}

// Standard formula for matching a curated catalog book against AudiobookBay:
// 1. Strip series annotations e.g. "(The Dune Saga, Book 1)" or "[Audiobook]"
// 2. Strip standard subtitle suffixes like ": A Novel", ": A Memoir"
// 3. Strip trailing volume numbers e.g. " 2", " II", " Book 2", " Vol 2"
// 4. Sanitize author handles: replace hyphens/underscores with spaces, remove wrapping X- or non-alphanumeric noise
// 5. For distinctive titles (>= 3 words), omit author from primary ABB search to avoid WordPress tokenizer/negation failures
function cleanAuthorName(author) {
  if (!author) return '';
  let a = String(author)
    .split(/[,&]|\band\b/i)[0]
    .replace(/^(by|written by)\s+/i, '')
    .trim();
  // Strip enclosing hyphens/decorations e.g. "X-RHODEN-X" -> "RHODEN" or replace '-' with space
  a = a.replace(/^[xX-_]+|[xX-_]+$/g, '').replace(/[-_]+/g, ' ').trim();
  return a;
}

function buildScanFormula(title, author) {
  if (!title) return cleanAuthorName(author || '');

  let cleanTitle = String(title)
    .replace(/\s*\([^)]*\)/g, '')
    .replace(/\s*\[[^\]]*\]/g, '')
    .replace(/\s*\{[^}]*\}/g, '')
    .trim();

  cleanTitle = cleanTitle
    .replace(/:\s*(A Novel|A Memoir|An Autobiography|The Graphic Novel|Book \d+|Part \d+|Volume \d+).*$/i, '')
    .trim();

  if (cleanTitle.includes(':')) {
    const parts = cleanTitle.split(':');
    if (parts[0].trim().length >= 4) {
      cleanTitle = parts[0].trim();
    }
  }

  // Strip trailing volume digits like " 2" or " Vol 2" or " Book 2"
  cleanTitle = cleanTitle
    .replace(/\s+(?:Book|Vol\.?|Volume|Part)?\s*(\d+|[IVXLCDM]+)$/i, '')
    .trim();

  const words = cleanTitle.split(/\s+/).filter(Boolean);
  // If the title is already distinct (3 or more words), don't append author to avoid ABB/WordPress syntax failures
  if (words.length >= 3) {
    return cleanTitle;
  }

  const cleanAuthor = cleanAuthorName(author);
  if (!cleanAuthor) return cleanTitle;
  return `${cleanTitle} ${cleanAuthor}`.replace(/\s+/g, ' ').trim();
}

function setProviderFilter(prov) {
  state.activeProvider = prov;
  const container = $('source-filter-pills');
  if (container) {
    container.querySelectorAll('.filter-pill').forEach((p) => {
      p.classList.toggle('active', p.dataset.provider === prov);
    });
  }
}

// ---------------------------------------------------------------- Discover View (RaveBSD)
async function runDiscoverSearch(isScan = false) {
  const q = $('disc-q').value.trim();
  const provider = state.activeProvider;
  const area = $('discover-results-area');

  if (!isScan && !state.scannedFromCatalog) {
    state.scannedFromCatalog = null;
  }

  if (!q) {
    area.innerHTML = '<div class="muted" style="padding:24px;text-align:center;">Enter a search term above.</div>';
    return;
  }

  area.innerHTML = `
    <div style="padding:48px 20px;text-align:center;display:flex;flex-direction:column;align-items:center;gap:12px;">
      <span class="pulse-dot" style="width:12px;height:12px;background:var(--accent);"></span>
      <div style="font-size:14px;color:var(--ink);font-weight:600;">Searching ${provider === 'audiobookbay' ? 'AudiobookBay via VPN' : provider === 'libexdb' ? 'LibexDB Catalog' : 'RaveBSD Index'}…</div>
      <div class="muted" style="font-size:12px;">${provider === 'libexdb' ? 'Browsing curated catalog metadata, authors, and book IDs' : 'Resolving torrent magnets, trackers, and direct streaming links'}</div>
    </div>`;

  try {
    let items = [];
    if (provider === 'libexdb') {
      // LibexDB catalog exploration
      const res = await api(`/api/v1/discover/search?q=${encodeURIComponent(q)}&mode=all&region=us`);
      const books = Array.isArray(res.items) ? res.items : (res.items?.books || []);
      items = books.map((b) => ({
        asin: b.asin || '',
        title: b.title || 'Untitled',
        author: (b.authors || []).map((a) => a.name || a).join(', '),
        authors: (b.authors || []).map((a) => a.name || a),
        narrator: (b.narrators || []).map((n) => n.name || n).join(', '),
        format: 'Catalog',
        filesizeDisplay: fmtMin(b.lengthMinutes),
        source: 'LibexDB Catalog',
        sourcePage: '',
        coverUrl: b.imageUrl,
        isCatalog: true,
      }));
      state.previousCatalogState = { q, results: items };
    } else {
      // Unified RaveBSD query
      const provParam = provider === 'all' ? 'all' : provider;
      const res = await api(`/api/v1/sources/search?q=${encodeURIComponent(q)}&provider=${provParam}`);
      items = (res.results || []).map((r) => {
        const m = r.metadata || {};
        return {
          title: m.title || 'Untitled',
          author: m.author || '',
          authors: m.author ? [m.author] : [],
          narrator: m.narrator || '',
          format: (m.format || 'm4b').toUpperCase(),
          filesizeDisplay: m.filesize_display || (m.filesize_bytes ? fmtBytes(m.filesize_bytes) : '—'),
          source: r.provider?.name || 'RaveBSD',
          sourceId: r.provider?.id || '',
          sourcePage: r.links?.source_page || '',
          coverUrl: r.links?.cover_url || null,
          hasMagnet: !!r.links?.magnet_uri || r.availability?.magnet,
          hasDirect: !!r.links?.direct_url,
          rawResult: r,
        };
      });

      // Automatic fallback if ABB returns 0 results:
      // Strip author handles, trailing volume numbers, and punctuation negation
      if (items.length === 0 && (provider === 'audiobookbay' || provider === 'all')) {
        const fallbackQ = q
          .replace(/[xX-_]+[a-zA-Z0-9]+[xX-_]+/g, '')
          .replace(/\s+(?:Book|Vol\.?|Volume|Part)?\s*(\d+|[IVXLCDM]+)$/i, '')
          .replace(/[-_]+/g, ' ')
          .replace(/\s+/g, ' ')
          .trim();
        if (fallbackQ && fallbackQ.toLowerCase() !== q.toLowerCase() && fallbackQ.length >= 3) {
          try {
            const fbRes = await api(`/api/v1/sources/search?q=${encodeURIComponent(fallbackQ)}&provider=${provParam}`);
            const fbItems = (fbRes.results || []).map((r) => {
              const m = r.metadata || {};
              return {
                title: m.title || 'Untitled',
                author: m.author || '',
                authors: m.author ? [m.author] : [],
                narrator: m.narrator || '',
                format: (m.format || 'm4b').toUpperCase(),
                filesizeDisplay: m.filesize_display || (m.filesize_bytes ? fmtBytes(m.filesize_bytes) : '—'),
                source: r.provider?.name || 'RaveBSD',
                sourceId: r.provider?.id || '',
                sourcePage: r.links?.source_page || '',
                coverUrl: r.links?.cover_url || null,
                hasMagnet: !!r.links?.magnet_uri || r.availability?.magnet,
                hasDirect: !!r.links?.direct_url,
                rawResult: r,
              };
            });
            if (fbItems.length > 0) {
              items = fbItems;
              toast(`Found ${items.length} release(s) via core title fallback`);
              if (state.scannedFromCatalog) {
                state.scannedFromCatalog.query = `${q} ➔ (auto-fallback: "${fallbackQ}")`;
              }
            }
          } catch (_) {}
        }
      }
    }

    state.discoverResults = items;
    renderDiscoverResults();
  } catch (err) {
    area.innerHTML = `
      <div class="panel" style="border-color:rgba(239, 68, 68, 0.3);background:var(--danger-soft);">
        <strong style="color:#fca5a5;">Search failed:</strong>
        <span class="muted" style="margin-left:8px;color:#fecdd3;">${escapeHtml(err.message)}</span>
      </div>`;
  }
}

function renderDiscoverResults() {
  const area = $('discover-results-area');
  const items = state.discoverResults;

  if (!items.length) {
    area.innerHTML = `
      <div class="empty-state">
        <svg fill="none" stroke="currentColor" stroke-width="1.5" viewBox="0 0 24 24"><path d="M9.172 16.172a4 4 0 015.656 0M9 10h.01M15 10h.01M21 12a9 9 0 11-18 0 9 9 0 0118 0z"></path></svg>
        <h3>No matching audiobooks found</h3>
        <p>Try searching for a simpler title, author last name, or toggle "All Sources" to search both torrents and archive libraries.</p>
        ${state.previousCatalogState ? `<button class="btn btn-secondary" id="btn-back-to-catalog" style="margin-top:14px;">← Back to Catalog</button>` : ''}
      </div>`;
    const btnBack = $('btn-back-to-catalog');
    if (btnBack) {
      btnBack.onclick = () => {
        state.scannedFromCatalog = null;
        setProviderFilter('libexdb');
        $('disc-q').value = state.previousCatalogState.q || '';
        state.discoverResults = state.previousCatalogState.results || [];
        renderDiscoverResults();
      };
    }
    return;
  }

  let bannerHtml = '';
  if (state.scannedFromCatalog) {
    bannerHtml = `
      <div class="scan-banner">
        <div style="display:flex;align-items:center;gap:12px;">
          <span style="font-size:22px;">🎯</span>
          <div>
            <div style="font-size:13.5px;font-weight:600;color:var(--ink);">
              Targeted Scan for: <span style="color:#38bdf8;">${escapeHtml(state.scannedFromCatalog.title)}</span>
            </div>
            <div class="muted" style="font-size:11.5px;margin-top:2px;">
              Formula: <code style="color:#7dd3fc;background:rgba(56,189,248,0.12);padding:2px 6px;border-radius:4px;">${escapeHtml(state.scannedFromCatalog.query)}</code>
              ${state.scannedFromCatalog.author ? ` · Author: <strong>${escapeHtml(state.scannedFromCatalog.author)}</strong>` : ''} · Scanned via VPN
            </div>
          </div>
        </div>
        ${state.previousCatalogState ? `<button class="btn btn-secondary" id="btn-back-to-catalog" style="font-size:12px;padding:6px 14px;">← Back to Catalog</button>` : ''}
      </div>`;
  }

  const cardsHtml = items
    .map((item, idx) => {
      const initials = (item.title || 'AB').slice(0, 2).toUpperCase();
      const isTorrent = item.hasMagnet || (item.source && item.source.toLowerCase().includes('bay'));
      const badgeClass = isTorrent ? 'abb' : item.isCatalog ? 'catalog' : 'archive';
      const badgeIcon = isTorrent ? '⚡ Torrent' : item.isCatalog ? '📖 Metadata' : '📦 Direct Zip';

      let actionsHtml = '';
      if (item.isCatalog) {
        actionsHtml = `
          <button class="btn btn-secondary" data-wish-item="${idx}" title="Save to wishlist queue">+ Wishlist</button>
          <button class="btn btn-primary btn-scan-book" data-scan-catalog="${idx}" title="Scan AudiobookBay specifically for this book using formula">
            <svg fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24" style="width:14px;height:14px;"><path d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z"></path></svg>
            <span>Scan AudiobookBay</span>
          </button>
        `;
      } else {
        actionsHtml = `
          <button class="btn btn-secondary" data-wish-item="${idx}">+ Wishlist</button>
          <button class="btn btn-primary" data-acquire-item="${idx}">
            <svg fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24"><path d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-4l-4 4m0 0l-4-4m4 4V4"></path></svg>
            <span>Download</span>
          </button>
        `;
      }

      return `
        <div class="result-card">
          <div class="result-main">
            <img class="result-cover" src="${escapeHtml(item.coverUrl || '')}" alt="${escapeHtml(item.title)}"
                 onerror="this.outerHTML='<div class=result-cover style=display:flex;align-items:center;justify-content:center;font-weight:700;color:var(--dim)>${escapeHtml(initials)}</div>'" />
            <div class="result-details">
              <div class="result-title truncate" title="${escapeHtml(item.title)}">${escapeHtml(item.title)}</div>
              <div class="result-meta-line">
                <span style="font-weight:500;color:var(--ink);">${escapeHtml(item.author || 'Unknown Author')}</span>
                ${item.narrator ? `<span class="dim">·</span><span>Narrated by ${escapeHtml(item.narrator)}</span>` : ''}
                <span class="dim">·</span>
                <span class="mono">${escapeHtml(item.filesizeDisplay)}</span>
                <span class="format-pill">${escapeHtml(item.format)}</span>
                <span class="source-badge ${badgeClass}">${badgeIcon}</span>
              </div>
            </div>
          </div>

          <div style="display:flex;gap:8px;align-items:center;flex-shrink:0;">
            ${actionsHtml}
          </div>
        </div>`;
    })
    .join('');

  area.innerHTML = bannerHtml + cardsHtml;

  const btnBack = $('btn-back-to-catalog');
  if (btnBack) {
    btnBack.onclick = () => {
      if (!state.previousCatalogState) return;
      state.scannedFromCatalog = null;
      setProviderFilter('libexdb');
      $('disc-q').value = state.previousCatalogState.q || '';
      state.discoverResults = state.previousCatalogState.results || [];
      renderDiscoverResults();
    };
  }

  area.querySelectorAll('[data-scan-catalog]').forEach((btn) => {
    btn.onclick = () => scanForCatalogBook(items[Number(btn.dataset.scanCatalog)]);
  });

  area.querySelectorAll('[data-acquire-item]').forEach((btn) => {
    btn.onclick = () => acquireItem(items[Number(btn.dataset.acquireItem)], btn);
  });

  area.querySelectorAll('[data-wish-item]').forEach((btn) => {
    btn.onclick = () => addWishlistItem(items[Number(btn.dataset.wishItem)], btn);
  });
}

async function scanForCatalogBook(item) {
  if (!item) return;
  const formula = buildScanFormula(item.title, item.author);

  state.previousCatalogState = {
    q: $('disc-q').value,
    results: [...state.discoverResults],
  };

  state.scannedFromCatalog = {
    title: item.title,
    author: item.author,
    query: formula,
    coverUrl: item.coverUrl,
  };

  setProviderFilter('audiobookbay');
  $('disc-q').value = formula;
  toast(`Scanning AudiobookBay for "${item.title}"…`);
  await runDiscoverSearch(true);
}

async function acquireItem(item, btn) {
  if (!item) return;

  btn.disabled = true;
  btn.innerHTML = `<span>Resolving…</span>`;

  try {
    let magnet = null;
    let directUrl = null;

    if (item.sourcePage) {
      const resolved = await api('/api/v1/sources/resolve', {
        method: 'POST',
        body: JSON.stringify({ sourcePage: item.sourcePage, title: item.title }),
      });
      magnet = resolved.magnetUri || null;
      directUrl = resolved.directUrl || null;
    }

    btn.innerHTML = `<span>Starting…</span>`;

    const job = await api('/api/v1/acquire', {
      method: 'POST',
      body: JSON.stringify({
        title: item.title,
        author: item.author || '',
        narrator: item.narrator || '',
        coverUrl: item.coverUrl || null,
        sourcePage: item.sourcePage || null,
        magnet,
        directUrl,
        source: item.source || 'ravebsd',
      }),
    });

    toast(`Started download: "${job.title}"`);
    btn.innerHTML = `<span style="color:#000;">Queued ✓</span>`;
    loadDownloads(true);
  } catch (err) {
    toast(`Download error: ${err.message}`, true);
    btn.disabled = false;
    btn.innerHTML = `<span>Download</span>`;
  }
}

async function addWishlistItem(item, btn) {
  if (!item) return;
  try {
    const asin = item.asin || item.id || ('kest_' + Math.random().toString(36).slice(2, 10));
    const authors = Array.isArray(item.authors)
      ? item.authors
      : item.author
      ? [item.author]
      : [];

    await api('/api/v1/wishlist', {
      method: 'POST',
      body: JSON.stringify({
        asin: asin,
        region: item.region || 'us',
        title: item.title || 'Untitled',
        authors: authors,
        seriesName: item.seriesName || null,
        seriesPosition: item.seriesPosition || null,
        shelf: 'Up Next',
        priority: 'normal',
        notes: item.narrator ? `Narrator: ${item.narrator}` : '',
      }),
    });
    btn.textContent = 'Saved ✓';
    btn.disabled = true;
    toast(`Saved "${item.title}" to Wishlist`);
    loadAll();
  } catch (err) {
    toast(`Wishlist error: ${err.message}`, true);
  }
}

// ---------------------------------------------------------------- Downloads View
function renderDownloads() {
  const el = $('downloads-list');
  if (!state.downloads.length) {
    el.innerHTML = `
      <div class="empty-state">
        <svg fill="none" stroke="currentColor" stroke-width="1.5" viewBox="0 0 24 24"><path d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-4l-4 4m0 0l-4-4m4 4V4"></path></svg>
        <h3>No Active Downloads</h3>
        <p>Go to <strong>Discover & Search</strong> to find audiobooks and download them in one click.</p>
        <button class="btn btn-primary" onclick="switchTab('discover')">Find Audiobooks</button>
      </div>`;
    return;
  }

  el.innerHTML = state.downloads
    .map((j) => {
      const pct = j.totalBytes > 0 ? Math.min(100, Math.round((j.progressBytes / j.totalBytes) * 100)) : 0;
      const status = j.status || 'queued';

      const statusLabels = {
        queued: 'Queued in line',
        resolving: 'Resolving swarm magnet…',
        downloading: 'Downloading files',
        importing: 'Importing & indexing chapters…',
        imported: 'Imported to Library',
        failed: 'Download Failed',
        paused: 'Paused',
        cancelled: 'Cancelled',
      };

      const isCompleted = status === 'imported';
      const isFailed = status === 'failed';
      const isPaused = status === 'paused';
      const isActive = ['queued', 'resolving', 'downloading'].includes(status);

      return `
        <div class="download-card">
          <div class="download-card-header">
            <div class="download-title-block">
              <div class="download-title">${escapeHtml(j.title)}</div>
              <div class="download-meta">
                <span>${escapeHtml(j.author || 'Unknown')}</span>
                <span class="dim">·</span>
                <span style="font-weight:600;color:${isCompleted ? 'var(--ok)' : isFailed ? 'var(--danger)' : 'var(--accent)'};">${statusLabels[status] || status}</span>
                ${j.totalBytes > 0 ? `<span class="dim">·</span><span class="mono">${fmtBytes(j.progressBytes)} / ${fmtBytes(j.totalBytes)}</span>` : ''}
                ${status === 'downloading' ? `<span class="dim">·</span><span class="mono" style="color:var(--info);">${fmtSpeed(j.speedBps)}</span>` : ''}
                ${status === 'downloading' && j.etaSec ? `<span class="dim">·</span><span class="mono">ETA ${fmtEta(j.etaSec)}</span>` : ''}
              </div>
            </div>

            <div style="display:flex;gap:8px;align-items:center;">
              ${isActive ? `
                <button class="btn btn-secondary" style="padding:5px 12px;font-size:12px;" data-dl-pause="${j.id}">Pause</button>
                <button class="btn btn-danger" style="padding:5px 12px;font-size:12px;" data-dl-cancel="${j.id}">Cancel</button>
              ` : isPaused || isFailed ? `
                <button class="btn btn-primary" style="padding:5px 12px;font-size:12px;" data-dl-resume="${j.id}">${isFailed ? 'Retry' : 'Resume'}</button>
                <button class="btn btn-danger" style="padding:5px 12px;font-size:12px;" data-dl-cancel="${j.id}">Cancel</button>
              ` : isCompleted ? `
                ${j.bookId ? `<button class="btn btn-primary" style="padding:5px 14px;font-size:12px;" data-dl-play="${j.bookId}">▶ Play Now</button>` : ''}
                <button class="btn btn-secondary" style="padding:5px 12px;font-size:12px;" data-dl-remove="${j.id}">Clear</button>
              ` : `
                <button class="btn btn-secondary" style="padding:5px 12px;font-size:12px;" data-dl-remove="${j.id}">Clear</button>
              `}
            </div>
          </div>

          <div class="progress-track">
            <div class="progress-bar ${isCompleted ? 'completed' : ''}" style="width:${pct}%"></div>
          </div>

          ${j.error ? `<div class="muted" style="color:#fca5a5;font-size:12px;">Error: ${escapeHtml(j.error)}</div>` : ''}
        </div>`;
    })
    .join('');

  el.querySelectorAll('[data-dl-pause]').forEach((b) => {
    b.onclick = async () => {
      await api(`/api/v1/downloads/${b.dataset.dlPause}/pause`, { method: 'POST' });
      loadDownloads(true);
    };
  });

  el.querySelectorAll('[data-dl-resume]').forEach((b) => {
    b.onclick = async () => {
      await api(`/api/v1/downloads/${b.dataset.dlResume}/resume`, { method: 'POST' });
      loadDownloads(true);
    };
  });

  el.querySelectorAll('[data-dl-cancel]').forEach((b) => {
    b.onclick = async () => {
      await api(`/api/v1/downloads/${b.dataset.dlCancel}`, { method: 'DELETE' });
      loadDownloads(true);
    };
  });

  el.querySelectorAll('[data-dl-remove]').forEach((b) => {
    b.onclick = async () => {
      await api(`/api/v1/downloads/${b.dataset.dlRemove}`, { method: 'DELETE' });
      loadDownloads(true);
    };
  });

  el.querySelectorAll('[data-dl-play]').forEach((b) => {
    b.onclick = async () => {
      let book = state.books.find((x) => x.id === b.dataset.dlPlay);
      if (!book) {
        await loadAll();
        book = state.books.find((x) => x.id === b.dataset.dlPlay);
      }
      if (book) playBook(book);
      else toast('Audiobook indexing in progress — please wait a moment');
    };
  });
}

// ---------------------------------------------------------------- Wishlist View
function renderWishlist() {
  const el = $('wishlist-list');
  const sort = $('wish-sort').value;
  const items = [...state.wishlist].sort((a, b) => {
    if (sort === 'title') return a.title.localeCompare(b.title);
    if (sort === 'priority') {
      const prio = { high: 0, normal: 1, low: 2 };
      return (prio[a.priority] ?? 1) - (prio[b.priority] ?? 1);
    }
    return (a.seriesName || '~~~').localeCompare(b.seriesName || '~~~');
  });

  if (!items.length) {
    el.innerHTML = `
      <div class="empty-state">
        <svg fill="none" stroke="currentColor" stroke-width="1.5" viewBox="0 0 24 24"><path d="M5 5a2 2 0 012-2h10a2 2 0 012 2v16l-7-3.5L5 21V5z"></path></svg>
        <h3>Your Wishlist is Empty</h3>
        <p>Save upcoming books you want to listen to while browsing Discover.</p>
        <button class="btn btn-primary" onclick="switchTab('discover')">Explore Books</button>
      </div>`;
    return;
  }

  el.innerHTML = items
    .map((w, idx) => `
      <div class="result-card">
        <div class="result-main">
          <div class="result-details">
            <div class="result-title">${escapeHtml(w.title)}</div>
            <div class="result-meta-line">
              <span>${escapeHtml((w.authors || []).join(', ') || 'Unknown')}</span>
              ${w.seriesName ? `<span class="dim">·</span><span>${escapeHtml(w.seriesName)}</span>` : ''}
              <span class="dim">·</span>
              <span class="format-pill">${escapeHtml(w.shelf || 'Up Next')}</span>
            </div>
          </div>
        </div>

        <div style="display:flex;gap:8px;align-items:center;">
          <button class="btn btn-primary btn-scan-book" data-scan-wish="${idx}" style="font-size:12px;padding:6px 12px;" title="Scan AudiobookBay specifically for this saved book">
            <svg fill="none" stroke="currentColor" stroke-width="2" viewBox="0 0 24 24" style="width:13px;height:13px;"><path d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z"></path></svg>
            <span>Scan AudiobookBay</span>
          </button>
          <select data-wish-prio="${escapeHtml(w.asin || w.id)}" style="padding:6px 10px;font-size:12px;">
            <option value="high" ${w.priority === 'high' ? 'selected' : ''}>High</option>
            <option value="normal" ${w.priority === 'normal' ? 'selected' : ''}>Normal</option>
            <option value="low" ${w.priority === 'low' ? 'selected' : ''}>Low</option>
          </select>
          <button class="btn btn-danger" style="padding:6px 10px;" data-wish-del="${escapeHtml(w.asin || w.id)}">✕</button>
        </div>
      </div>`)
    .join('');

  el.querySelectorAll('[data-scan-wish]').forEach((btn) => {
    btn.onclick = async () => {
      const w = items[Number(btn.dataset.scanWish)];
      if (!w) return;
      const formula = buildScanFormula(w.title, (w.authors || []).join(', '));
      setProviderFilter('audiobookbay');
      $('disc-q').value = formula;
      state.scannedFromCatalog = {
        title: w.title,
        author: (w.authors || []).join(', '),
        query: formula,
      };
      switchTab('discover');
      toast(`Scanning AudiobookBay for "${w.title}"…`);
      await runDiscoverSearch(true);
    };
  });

  el.querySelectorAll('[data-wish-prio]').forEach((sel) => {
    sel.onchange = async () => {
      await api(`/api/v1/wishlist/${sel.dataset.wishPrio}`, {
        method: 'PATCH',
        body: JSON.stringify({ priority: sel.value }),
      });
      toast('Updated priority');
      loadAll();
    };
  });

  el.querySelectorAll('[data-wish-del]').forEach((btn) => {
    btn.onclick = async () => {
      await api(`/api/v1/wishlist/${btn.dataset.wishDel}`, { method: 'DELETE' });
      toast('Removed from wishlist');
      loadAll();
    };
  });
}

// ---------------------------------------------------------------- Audio Player
async function playBook(book, seekSec) {
  if (!book) return;
  state.activeBook = book;

  const bar = $('player-bar');
  bar.classList.remove('hidden');
  $('player-title').textContent = book.title;
  $('player-sub').textContent = book.author;
  $('player-thumb').src = book.coverUrl || `/api/v1/books/${book.id}/cover`;
  $('player-thumb').onerror = () => { $('player-thumb').src = '/img/favicon.png'; };

  let tracks = [];
  try {
    const res = await api(`/api/v1/books/${book.id}/tracks`);
    tracks = res.tracks || [];
  } catch {}

  if (!tracks.length) {
    tracks = [{
      index: 0,
      path: book.filePath,
      format: book.format,
      sizeBytes: book.fileSizeBytes,
      durationSec: book.durationSec,
    }];
  }
  state.tracks = tracks;

  const saved = readClientMap()[book.id];
  let startTrack = saved?.trackIdx || 0;
  let startAt = saved?.positionSec || 0;

  if (typeof seekSec === 'number') {
    const mapped = trackForGlobal(seekSec);
    startTrack = mapped.index;
    startAt = mapped.offset;
  }
  if (startTrack >= tracks.length) startTrack = 0;

  loadTrack(startTrack, startAt, true);
}

function trackForGlobal(sec) {
  let remaining = Math.max(0, sec || 0);
  for (let i = 0; i < state.tracks.length; i++) {
    const dur = state.tracks[i].durationSec || 0;
    if (remaining < dur || i === state.tracks.length - 1) {
      return { index: i, offset: Math.min(remaining, Math.max(0, dur - 0.5)) };
    }
    remaining -= dur;
  }
  return { index: 0, offset: 0 };
}

function loadTrack(idx, seekSec, autoplay) {
  if (!state.activeBook || !state.tracks[idx]) return;
  state.trackIdx = idx;
  const track = state.tracks[idx];
  const audio = $('audio-el');

  $('player-sub').textContent = `${state.activeBook.author} · Part ${idx + 1}/${state.tracks.length}`;
  audio.src = streamUrl(state.activeBook.id, idx);

  audio.onloadedmetadata = () => {
    $('scrubber').max = Math.floor(audio.duration || track.durationSec || 100);
    $('time-dur').textContent = fmtClock(audio.duration || track.durationSec);
    if (seekSec > 0 && seekSec < (audio.duration || track.durationSec) - 2) {
      audio.currentTime = seekSec;
    }
    audio.playbackRate = RATES[state.rateIdx];
    if (autoplay) audio.play().catch(() => {});
  };
  audio.load();
}

// ---------------------------------------------------------------- Metadata & Chapters Modal
async function openEditModal(book) {
  if (!book) return;
  $('edit-id').value = book.id;
  $('edit-title').value = book.title;
  $('edit-author').value = book.author;
  $('edit-narrator').value = book.narrator || '';
  $('edit-series').value = book.series || '';
  $('edit-pos').value = book.seriesPosition ?? '';
  $('edit-desc').value = book.description || '';
  $('edit-chapters').innerHTML = '<div class="muted" style="padding:12px;">Reading chapter index…</div>';
  $('book-modal').classList.remove('hidden');

  try {
    const ch = await api(`/api/v1/books/${book.id}/chapters`);
    if (ch.chapters?.length) {
      $('edit-chapters').innerHTML = ch.chapters
        .map((c) => `
          <button type="button" class="chapter-item" data-seek="${c.startSec}">
            <span>${c.index}. ${escapeHtml(c.title)}</span>
            <span class="mono muted">${fmtClock(c.startSec)}</span>
          </button>`)
        .join('');

      $('edit-chapters').querySelectorAll('[data-seek]').forEach((btn) => {
        btn.onclick = () => {
          playBook(book, Number(btn.dataset.seek));
          $('book-modal').classList.add('hidden');
        };
      });
    } else {
      $('edit-chapters').innerHTML = '<div class="muted" style="padding:12px;">No embedded chapter markers in this audio file.</div>';
    }
  } catch {
    $('edit-chapters').innerHTML = '<div class="muted" style="padding:12px;">No chapters available.</div>';
  }
}

// ---------------------------------------------------------------- Events & Listeners
document.querySelectorAll('.nav-btn').forEach((btn) => {
  btn.onclick = () => switchTab(btn.dataset.tab);
});

document.querySelectorAll('#format-tabs .seg-btn').forEach((btn) => {
  btn.onclick = () => {
    state.format = btn.dataset.fmt;
    document.querySelectorAll('#format-tabs .seg-btn').forEach((b) => b.classList.toggle('active', b === btn));
    renderLibrary();
  };
});

$('source-filter-pills').querySelectorAll('.filter-pill').forEach((pill) => {
  pill.onclick = () => {
    setProviderFilter(pill.dataset.provider);
    state.scannedFromCatalog = null;
    runDiscoverSearch();
  };
});

$('lib-search').oninput = renderLibrary;
$('lib-sort').onchange = renderLibrary;
$('wish-sort').onchange = renderWishlist;

$('btn-rescan').onclick = async () => {
  toast('Scanning /srv/audiobooks for new files…');
  const r = await api('/api/v1/books/rescan', { method: 'POST' });
  toast(`Library refreshed: ${r.indexed} audiobooks indexed`);
  loadAll();
};

$('btn-open-upload').onclick = () => $('upload-modal').classList.remove('hidden');
$('btn-close-upload').onclick = $('btn-cancel-upload').onclick = () => $('upload-modal').classList.add('hidden');

$('upload-form').onsubmit = async (e) => {
  e.preventDefault();
  const file = $('upload-file').files[0];
  if (!file) return;
  const fd = new FormData();
  fd.append('file', file);
  toast('Uploading audiobook directly to disk…');
  await api('/api/v1/books/upload', { method: 'POST', body: fd });
  $('upload-modal').classList.add('hidden');
  $('upload-form').reset();
  toast('Audiobook uploaded and ready to stream!');
  loadAll();
};

$('btn-close-edit').onclick = $('btn-cancel-edit').onclick = () => $('book-modal').classList.add('hidden');

$('edit-form').onsubmit = async (e) => {
  e.preventDefault();
  const id = $('edit-id').value;
  await api(`/api/v1/books/${id}`, {
    method: 'PATCH',
    body: JSON.stringify({
      title: $('edit-title').value,
      author: $('edit-author').value,
      narrator: $('edit-narrator').value,
      series: $('edit-series').value || null,
      seriesPosition: $('edit-pos').value ? Number($('edit-pos').value) : null,
      description: $('edit-desc').value || null,
    }),
  });
  $('book-modal').classList.add('hidden');
  toast('Metadata updated');
  loadAll();
};

$('btn-delete-book').onclick = async () => {
  if (!confirm('Are you sure you want to delete this audiobook from the server?')) return;
  await api(`/api/v1/books/${$('edit-id').value}`, { method: 'DELETE' });
  $('book-modal').classList.add('hidden');
  toast('Audiobook deleted from server');
  loadAll();
};

$('discover-form').onsubmit = (e) => {
  e.preventDefault();
  runDiscoverSearch();
};

$('btn-refresh-downloads').onclick = () => loadDownloads(true);

// Direct Magnet Downloader Handlers
const magnetInput = $('magnet-input');
const magnetTitleInput = $('magnet-title-input');
const magnetAuthorInput = $('magnet-author-input');
const btnStartMagnet = $('btn-start-magnet-download');

function autoExtractMagnetName(val) {
  if (!val || !val.startsWith('magnet:')) return;
  try {
    const url = new URL(val.replace('magnet:?', 'http://fake/?'));
    const dn = url.searchParams.get('dn');
    if (dn && !magnetTitleInput.value) {
      magnetTitleInput.value = dn.replace(/[._+]/g, ' ').trim();
    }
  } catch {
    const m = val.match(/[?&]dn=([^&]+)/);
    if (m && !magnetTitleInput.value) {
      magnetTitleInput.value = decodeURIComponent(m[1]).replace(/[._+]/g, ' ').trim();
    }
  }
}

if (magnetInput) {
  magnetInput.oninput = () => autoExtractMagnetName(magnetInput.value.trim());
  magnetInput.onpaste = () => setTimeout(() => autoExtractMagnetName(magnetInput.value.trim()), 50);
}

if (btnStartMagnet) {
  btnStartMagnet.onclick = async () => {
    const magnet = magnetInput.value.trim();
    if (!magnet || !magnet.startsWith('magnet:')) {
      toast('Please enter a valid magnet: URI', true);
      magnetInput.focus();
      return;
    }
    let title = magnetTitleInput.value.trim();
    if (!title) {
      autoExtractMagnetName(magnet);
      title = magnetTitleInput.value.trim() || 'Audiobook Torrent';
    }
    const author = magnetAuthorInput.value.trim();

    btnStartMagnet.disabled = true;
    const origHtml = btnStartMagnet.innerHTML;
    btnStartMagnet.textContent = 'Adding...';

    try {
      const payload = { title, magnet };
      if (author) payload.author = author;
      await api('/api/v1/acquire', {
        method: 'POST',
        body: JSON.stringify(payload)
      });
      toast(`Started download for "${title}"`);
      magnetInput.value = '';
      magnetTitleInput.value = '';
      magnetAuthorInput.value = '';
      loadDownloads(true);
    } catch (err) {
      toast(`Download failed: ${err.message}`, true);
    } finally {
      btnStartMagnet.disabled = false;
      btnStartMagnet.innerHTML = origHtml;
    }
  };
}

$('token-input').value = getToken();
$('btn-save-token').onclick = () => {
  localStorage.setItem(TOKEN_KEY, $('token-input').value.trim());
  toast('API Token saved');
  loadAll();
};

// Audio Player Handlers
const audio = $('audio-el');

audio.ontimeupdate = () => {
  $('scrubber').value = Math.floor(audio.currentTime);
  $('time-cur').textContent = fmtClock(audio.currentTime);
  if (state.activeBook && Math.floor(audio.currentTime) % 3 === 0) {
    saveClientPos(state.activeBook, audio.currentTime, RATES[state.rateIdx], state.trackIdx);
  }
};

audio.onplay = () => {
  $('play-icon').classList.add('hidden');
  $('pause-icon').classList.remove('hidden');
};

audio.onpause = () => {
  $('play-icon').classList.remove('hidden');
  $('pause-icon').classList.add('hidden');
  renderResumeBar();
};

audio.onended = () => {
  if (!state.activeBook) return;
  if (state.trackIdx + 1 < state.tracks.length) {
    loadTrack(state.trackIdx + 1, 0, true);
  } else {
    clearClientPos(state.activeBook.id);
    renderResumeBar();
  }
};

audio.onerror = () => {
  if (state.activeBook) {
    toast(`Could not play track ${state.trackIdx + 1}`, true);
  }
};

$('btn-play-pause').onclick = () => (audio.paused ? audio.play() : audio.pause());
$('btn-back-15').onclick = () => { audio.currentTime = Math.max(0, audio.currentTime - 15); };
$('btn-fwd-30').onclick = () => { audio.currentTime = Math.min(audio.duration || 0, audio.currentTime + 30); };
$('scrubber').oninput = (e) => { audio.currentTime = Number(e.target.value); };

$('btn-rate').onclick = () => {
  state.rateIdx = (state.rateIdx + 1) % RATES.length;
  audio.playbackRate = RATES[state.rateIdx];
  $('btn-rate').textContent = `${RATES[state.rateIdx]}x`;
};

$('btn-chapters-toggle').onclick = () => {
  if (state.activeBook) openEditModal(state.activeBook);
};

$('btn-close-player').onclick = () => {
  audio.pause();
  $('player-bar').classList.add('hidden');
  state.activeBook = null;
  state.tracks = [];
  renderResumeBar();
};

// Start
loadAll();
setInterval(() => loadDownloads(false), 3000);
