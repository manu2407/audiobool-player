use axum::response::Html;

pub async fn serve_ui() -> Html<&'static str> {
    Html(UI_HTML)
}

const UI_HTML: &str = r#"<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>WDDP — Discovery Dashboard</title>
  <style>
    :root {
      --bg: #0f172a;
      --card-bg: #1e293b;
      --border: #334155;
      --text: #f8fafc;
      --text-muted: #94a3b8;
      --primary: #3b82f6;
      --primary-hover: #2563eb;
      --success: #10b981;
      --warning: #f59e0b;
      --danger: #ef4444;
      --accent: #8b5cf6;
    }
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
      background: var(--bg);
      color: var(--text);
      min-height: 100vh;
      display: flex;
      flex-direction: column;
    }
    header {
      background: var(--card-bg);
      border-bottom: 1px solid var(--border);
      padding: 16px 24px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      position: sticky;
      top: 0;
      z-index: 50;
    }
    .brand {
      display: flex;
      align-items: center;
      gap: 12px;
    }
    .brand h1 { font-size: 1.25rem; font-weight: 700; letter-spacing: -0.025em; }
    .badge {
      display: inline-flex;
      align-items: center;
      padding: 2px 8px;
      border-radius: 9999px;
      font-size: 0.75rem;
      font-weight: 600;
      text-transform: uppercase;
    }
    .badge-primary { background: rgba(59, 130, 246, 0.2); color: #60a5fa; border: 1px solid rgba(59, 130, 246, 0.4); }
    .badge-success { background: rgba(16, 185, 129, 0.2); color: #34d399; border: 1px solid rgba(16, 185, 129, 0.4); }
    .badge-warning { background: rgba(245, 158, 11, 0.2); color: #fbbf24; border: 1px solid rgba(245, 158, 11, 0.4); }
    .badge-danger { background: rgba(239, 68, 68, 0.2); color: #f87171; border: 1px solid rgba(239, 68, 68, 0.4); }
    nav { display: flex; gap: 8px; }
    .nav-btn {
      background: transparent;
      border: 1px solid transparent;
      color: var(--text-muted);
      padding: 8px 16px;
      border-radius: 8px;
      font-size: 0.875rem;
      font-weight: 500;
      cursor: pointer;
      transition: all 0.15s ease;
    }
    .nav-btn:hover { color: var(--text); background: rgba(255, 255, 255, 0.05); }
    .nav-btn.active { color: var(--text); background: var(--border); border-color: #475569; }
    main { flex: 1; max-width: 1200px; width: 100%; margin: 0 auto; padding: 24px; }
    .tab-content { display: none; }
    .tab-content.active { display: block; }
    .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 16px; margin-bottom: 24px; }
    .card {
      background: var(--card-bg);
      border: 1px solid var(--border);
      border-radius: 12px;
      padding: 20px;
    }
    .card h3 { font-size: 0.875rem; font-weight: 600; color: var(--text-muted); text-transform: uppercase; margin-bottom: 8px; }
    .card .value { font-size: 1.75rem; font-weight: 700; color: var(--text); }
    .section-title { font-size: 1.125rem; font-weight: 600; margin-bottom: 16px; display: flex; align-items: center; justify-content: space-between; }
    .table-container { background: var(--card-bg); border: 1px solid var(--border); border-radius: 12px; overflow: hidden; margin-bottom: 24px; }
    table { width: 100%; border-collapse: collapse; text-align: left; font-size: 0.875rem; }
    th { background: #162032; padding: 12px 16px; font-weight: 600; color: var(--text-muted); border-bottom: 1px solid var(--border); }
    td { padding: 12px 16px; border-bottom: 1px solid var(--border); }
    tr:last-child td { border-bottom: none; }
    .btn {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      padding: 8px 14px;
      border-radius: 8px;
      font-size: 0.875rem;
      font-weight: 500;
      border: none;
      cursor: pointer;
      transition: background 0.15s ease;
    }
    .btn-primary { background: var(--primary); color: white; }
    .btn-primary:hover { background: var(--primary-hover); }
    .btn-danger { background: rgba(239, 68, 68, 0.2); color: #f87171; border: 1px solid rgba(239, 68, 68, 0.4); }
    .btn-danger:hover { background: rgba(239, 68, 68, 0.3); }
    .btn-secondary { background: #334155; color: white; }
    .btn-secondary:hover { background: #475569; }
    input[type="text"], input[type="number"], select, textarea {
      width: 100%;
      background: #0f172a;
      border: 1px solid var(--border);
      border-radius: 8px;
      padding: 10px 12px;
      color: var(--text);
      font-size: 0.875rem;
      margin-bottom: 12px;
    }
    input:focus, select:focus, textarea:focus { outline: none; border-color: var(--primary); }
    .form-group { margin-bottom: 16px; }
    .form-group label { display: block; font-size: 0.8125rem; font-weight: 600; color: var(--text-muted); margin-bottom: 6px; }
    .toast {
      position: fixed;
      bottom: 24px;
      right: 24px;
      background: #1e293b;
      border: 1px solid var(--primary);
      color: white;
      padding: 12px 20px;
      border-radius: 8px;
      box-shadow: 0 10px 25px rgba(0,0,0,0.5);
      font-size: 0.875rem;
      display: none;
      z-index: 100;
    }
    .result-card {
      background: var(--card-bg);
      border: 1px solid var(--border);
      border-radius: 12px;
      padding: 16px;
      margin-bottom: 12px;
      display: flex;
      justify-content: space-between;
      align-items: center;
    }
    .result-info h4 { font-size: 1rem; margin-bottom: 4px; }
    .result-info p { font-size: 0.8125rem; color: var(--text-muted); }
  </style>
</head>
<body>

  <header>
    <div class="brand">
      <h1>WDDP Discovery</h1>
      <span class="badge badge-primary">v0.1.0</span>
      <span id="conn-badge" class="badge badge-success">Online</span>
    </div>
    <nav>
      <button class="nav-btn active" onclick="showTab('status')">Status</button>
      <button class="nav-btn" onclick="showTab('search')">Search</button>
      <button class="nav-btn" onclick="showTab('keys')">API Keys</button>
      <button class="nav-btn" onclick="showTab('settings')">Settings</button>
      <button class="nav-btn" onclick="showTab('library')">Library</button>
    </nav>
  </header>

  <main>
    <!-- TAB: STATUS -->
    <div id="tab-status" class="tab-content active">
      <div class="grid">
        <div class="card">
          <h3>Server Uptime</h3>
          <div class="value" id="val-uptime">0s</div>
        </div>
        <div class="card">
          <h3>Memory Usage</h3>
          <div class="value" id="val-memory">0 MB</div>
        </div>
        <div class="card">
          <h3>Active Searches</h3>
          <div class="value" id="val-searches">0</div>
        </div>
        <div class="card">
          <h3>Providers Online</h3>
          <div class="value" id="val-providers">13/13</div>
        </div>
      </div>

      <div class="section-title">
        <span>Provider Status & Health</span>
        <button class="btn btn-secondary" onclick="refreshStatus()">Refresh Now</button>
      </div>

      <div class="table-container">
        <table>
          <thead>
            <tr>
              <th>Provider</th>
              <th>Supported Media</th>
              <th>Status</th>
              <th>Magnets</th>
              <th>Failures</th>
            </tr>
          </thead>
          <tbody id="providers-table-body">
            <tr><td colspan="5" style="text-align:center;">Loading providers...</td></tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- TAB: SEARCH -->
    <div id="tab-search" class="tab-content">
      <div class="card" style="margin-bottom: 24px;">
        <h3 style="margin-bottom: 12px;">Discover Books & Audiobooks</h3>
        <div style="display:flex; gap: 12px; margin-bottom: 12px;">
          <input type="text" id="search-input" placeholder="Enter title, author, or keywords..." style="margin-bottom:0;" onkeydown="if(event.key==='Enter') executeSearch()">
          <select id="search-media" style="width: 160px; margin-bottom:0;">
            <option value="ebook">Ebook</option>
            <option value="audiobook">Audiobook</option>
          </select>
          <button class="btn btn-primary" onclick="executeSearch()" id="search-btn">Search</button>
        </div>
      </div>

      <div class="section-title">
        <span>Search Results</span>
        <span id="results-count" style="font-size:0.875rem; color:var(--text-muted);">0 results</span>
      </div>

      <div id="results-container">
        <p style="color:var(--text-muted); font-size:0.875rem;">Enter a query above to start discovery.</p>
      </div>
    </div>

    <!-- TAB: API KEYS -->
    <div id="tab-keys" class="tab-content">
      <div class="card" style="margin-bottom: 24px;">
        <h3>Create New API Key</h3>
        <div style="display:flex; gap: 12px; margin-top: 12px;">
          <input type="text" id="new-key-label" placeholder="Key Label (e.g. Mobile Reader, Readarr)" style="margin-bottom:0;">
          <button class="btn btn-primary" onclick="createApiKey()">Generate Key</button>
        </div>
      </div>

      <div id="new-key-alert" class="card" style="display:none; background:#1e1b4b; border-color:#6366f1; margin-bottom: 24px;">
        <h3 style="color:#a5b4fc;">New API Key Generated</h3>
        <p style="font-size:0.8125rem; color:#cbd5e1; margin-bottom:8px;">Copy this key now. It will not be shown again.</p>
        <div style="display:flex; gap:12px; align-items:center;">
          <input type="text" id="generated-key-display" readonly style="margin-bottom:0; font-family:monospace; font-weight:bold;">
          <button class="btn btn-primary" onclick="copyGeneratedKey()">Copy</button>
        </div>
      </div>

      <div class="section-title">Active API Keys</div>
      <div class="table-container">
        <table>
          <thead>
            <tr>
              <th>ID</th>
              <th>Label</th>
              <th>Created At</th>
              <th>Actions</th>
            </tr>
          </thead>
          <tbody id="keys-table-body">
            <tr><td colspan="4" style="text-align:center;">Loading API keys...</td></tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- TAB: SETTINGS -->
    <div id="tab-settings" class="tab-content">
      <div class="card" style="max-width: 600px;">
        <h3 style="margin-bottom: 16px;">Server Configuration</h3>
        <div class="form-group">
          <label>Access Mode</label>
          <select id="setting-access-mode">
            <option value="private">Private (Admin API Key Required)</option>
            <option value="family">Family (Open In-Network)</option>
            <option value="public">Public (Open with Rate Limits)</option>
          </select>
        </div>
        <div class="form-group">
          <label>Max Global Concurrency</label>
          <input type="number" id="setting-concurrency" value="4" min="1" max="16">
        </div>
        <div class="form-group">
          <label>Search Cache TTL (seconds)</label>
          <input type="number" id="setting-cache-ttl" value="600" min="60" max="86400">
        </div>
        <button class="btn btn-primary" onclick="saveSettings()">Save Settings</button>
      </div>
    </div>

    <!-- TAB: LIBRARY -->
    <div id="tab-library" class="tab-content">
      <div class="section-title">
        <span>Saved Metadata Library</span>
        <button class="btn btn-secondary" onclick="loadLibrary()">Refresh</button>
      </div>
      <div id="library-container">
        <p style="color:var(--text-muted); font-size:0.875rem;">Loading saved bookmarks...</p>
      </div>
    </div>
  </main>

  <div id="toast" class="toast">Action completed</div>

  <script>
    function showTab(tabName) {
      document.querySelectorAll('.tab-content').forEach(el => el.classList.remove('active'));
      document.querySelectorAll('.nav-btn').forEach(el => el.classList.remove('active'));
      document.getElementById('tab-' + tabName).classList.add('active');
      event.target.classList.add('active');

      if (tabName === 'status') refreshStatus();
      if (tabName === 'keys') loadApiKeys();
      if (tabName === 'settings') loadSettings();
      if (tabName === 'library') loadLibrary();
    }

    function showToast(msg) {
      const t = document.getElementById('toast');
      t.innerText = msg;
      t.style.display = 'block';
      setTimeout(() => { t.style.display = 'none'; }, 3000);
    }

    async function refreshStatus() {
      try {
        const [statusRes, provRes] = await Promise.all([
          fetch('/v1/status').then(r => r.json()),
          fetch('/v1/providers').then(r => r.json())
        ]);

        document.getElementById('val-uptime').innerText = statusRes.uptime_seconds + 's';
        document.getElementById('val-memory').innerText = statusRes.memory_mb.toFixed(1) + ' MB';
        document.getElementById('val-searches').innerText = statusRes.active_searches;

        let onlineCount = 0;
        let tbody = '';
        provRes.forEach(p => {
          if (p.status === 'online') onlineCount++;
          tbody += `<tr>
            <td><strong>${p.name}</strong></td>
            <td>${p.media_types.join(', ')}</td>
            <td><span class="badge badge-success">${p.status}</span></td>
            <td>${p.has_magnets ? '<span class="badge badge-primary">Yes</span>' : '<span style="color:var(--text-muted)">No</span>'}</td>
            <td>${statusRes.providers[p.id] ? statusRes.providers[p.id].failures : 0}</td>
          </tr>`;
        });

        document.getElementById('val-providers').innerText = `${onlineCount}/${provRes.length}`;
        document.getElementById('providers-table-body').innerHTML = tbody;
      } catch (err) {
        document.getElementById('conn-badge').className = 'badge badge-danger';
        document.getElementById('conn-badge').innerText = 'Offline';
      }
    }

    async function executeSearch() {
      const q = document.getElementById('search-input').value.trim();
      if (!q) return;
      const media = document.getElementById('search-media').value;
      const btn = document.getElementById('search-btn');
      btn.innerText = 'Searching...';
      btn.disabled = true;

      try {
        const res = await fetch('/v1/search', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            protocol: 'WDDP/1.0',
            query: { text: q, media_type: media },
            options: { max_results: 15 }
          })
        }).then(r => r.json());

        btn.innerText = 'Search';
        btn.disabled = false;

        const container = document.getElementById('results-container');
        document.getElementById('results-count').innerText = `${res.results.length} results`;

        if (!res.results || res.results.length === 0) {
          container.innerHTML = '<p style="color:var(--text-muted);">No results found.</p>';
          return;
        }

        let html = '';
        res.results.forEach(item => {
          const m = item.metadata;
          const magnetBtn = item.availability.magnet
            ? `<button class="btn btn-secondary" onclick="copyMagnet('${item.id}')">Copy Magnet</button>`
            : '';
          const saveBtn = `<button class="btn btn-primary" onclick="saveToLibrary('${item.id}', '${encodeURIComponent(m.title)}', '${encodeURIComponent(m.author || '')}')">Save</button>`;

          html += `<div class="result-card">
            <div class="result-info">
              <h4>${m.title}</h4>
              <p>Author: ${m.author || 'Unknown'} | Format: ${m.format || 'unknown'} | Provider: ${item.provider.name}</p>
            </div>
            <div style="display:flex; gap:8px;">
              ${magnetBtn}
              ${saveBtn}
            </div>
          </div>`;
        });
        container.innerHTML = html;
      } catch (e) {
        btn.innerText = 'Search';
        btn.disabled = false;
        showToast('Search failed: ' + e.message);
      }
    }

    async function copyMagnet(id) {
      try {
        const res = await fetch(`/v1/results/${id}/magnet`).then(r => r.json());
        if (res.magnet_uri) {
          navigator.clipboard.writeText(res.magnet_uri);
          showToast('Magnet URI copied to clipboard!');
        } else {
          showToast('No magnet URI available');
        }
      } catch (e) {
        showToast('Failed to fetch magnet');
      }
    }

    async function saveToLibrary(id, encTitle, encAuthor) {
      try {
        await fetch('/v1/library', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            metadata: {
              title: decodeURIComponent(encTitle),
              author: decodeURIComponent(encAuthor),
              format: 'saved'
            },
            reading_status: 'want_to_read',
            user_notes: '',
            rating: null
          })
        });
        showToast('Added to Saved Library!');
      } catch (e) {
        showToast('Failed to save to library');
      }
    }

    async function loadApiKeys() {
      try {
        const keys = await fetch('/v1/auth/keys').then(r => r.json());
        const tbody = document.getElementById('keys-table-body');
        if (!keys || keys.length === 0) {
          tbody.innerHTML = '<tr><td colspan="4" style="text-align:center; color:var(--text-muted);">No API keys generated yet.</td></tr>';
          return;
        }
        let html = '';
        keys.forEach(k => {
          html += `<tr>
            <td><code>${k.id}</code></td>
            <td><strong>${k.label}</strong></td>
            <td>${k.created_at}</td>
            <td><button class="btn btn-danger" onclick="revokeKey('${k.id}')">Revoke</button></td>
          </tr>`;
        });
        tbody.innerHTML = html;
      } catch (e) {
        showToast('Failed to load API keys');
      }
    }

    async function createApiKey() {
      const label = document.getElementById('new-key-label').value.trim();
      if (!label) return;
      try {
        const res = await fetch('/v1/auth/keys', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ label, user_id: 'admin' })
        }).then(r => r.json());

        document.getElementById('new-key-label').value = '';
        document.getElementById('new-key-alert').style.display = 'block';
        document.getElementById('generated-key-display').value = res.key;
        showToast('API key created successfully');
        loadApiKeys();
      } catch (e) {
        showToast('Failed to create API key');
      }
    }

    function copyGeneratedKey() {
      const el = document.getElementById('generated-key-display');
      navigator.clipboard.writeText(el.value);
      showToast('Key copied to clipboard!');
    }

    async function revokeKey(id) {
      if (!confirm('Are you sure you want to revoke this API key?')) return;
      try {
        await fetch(`/v1/auth/keys/${id}`, { method: 'DELETE' });
        showToast('API key revoked');
        loadApiKeys();
      } catch (e) {
        showToast('Failed to revoke API key');
      }
    }

    async function loadSettings() {
      try {
        const s = await fetch('/v1/settings').then(r => r.json());
        document.getElementById('setting-access-mode').value = s.access_mode || 'private';
      } catch (e) {
        showToast('Failed to load settings');
      }
    }

    async function saveSettings() {
      const access_mode = document.getElementById('setting-access-mode').value;
      try {
        await fetch('/v1/settings', {
          method: 'PATCH',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ access_mode })
        });
        showToast('Settings saved successfully!');
      } catch (e) {
        showToast('Failed to save settings');
      }
    }

    async function loadLibrary() {
      try {
        const items = await fetch('/v1/library').then(r => r.json());
        const container = document.getElementById('library-container');
        if (!items || items.length === 0) {
          container.innerHTML = '<p style="color:var(--text-muted);">No books saved in your library yet.</p>';
          return;
        }
        let html = '';
        items.forEach(it => {
          html += `<div class="result-card">
            <div class="result-info">
              <h4>${it.metadata.title}</h4>
              <p>Author: ${it.metadata.author} | Status: <span class="badge badge-primary">${it.reading_status}</span></p>
            </div>
            <button class="btn btn-danger" onclick="deleteLibraryItem('${it.id}')">Remove</button>
          </div>`;
        });
        container.innerHTML = html;
      } catch (e) {
        showToast('Failed to load library');
      }
    }

    async function deleteLibraryItem(id) {
      try {
        await fetch(`/v1/library/${id}`, { method: 'DELETE' });
        showToast('Item removed from library');
        loadLibrary();
      } catch (e) {
        showToast('Failed to remove item');
      }
    }

    // Auto-load status on first launch
    refreshStatus();
  </script>
</body>
</html>
"#;
