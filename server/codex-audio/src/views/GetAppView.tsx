import { Download, Smartphone, Copy, Check } from 'lucide-react';
import { useEffect, useState } from 'react';

interface AppVersionManifest {
  versionCode: number;
  versionName: string;
  apkUrl: string;
  publishedAt?: string;
  changelog?: string[];
}

export function GetAppView() {
  const [copied, setCopied] = useState(false);
  const [manifest, setManifest] = useState<AppVersionManifest | null>(null);
  const tailscaleUrl = 'http://100.126.177.17:8484';

  useEffect(() => {
    fetch('/app-version.json')
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        if (data) setManifest(data as AppVersionManifest);
      })
      .catch(() => {});
  }, []);

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(tailscaleUrl);
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    } catch {}
  };

  return (
    <div className="mx-auto max-w-3xl space-y-6 px-4 py-8">
      <div className="rounded-3xl border border-white/10 bg-white/[0.04] p-7 backdrop-blur-xl">
        <div className="mb-4 flex flex-wrap items-center gap-2">
          <span className="inline-flex items-center gap-2 rounded-full border border-sky-400/30 bg-sky-400/10 px-3 py-1 text-xs font-semibold uppercase tracking-wider text-sky-300">
            <Smartphone className="h-3.5 w-3.5" />
            Android Client
          </span>
          {manifest && (
            <span className="rounded-full border border-emerald-400/30 bg-emerald-400/10 px-3 py-1 text-xs font-semibold text-emerald-300">
              v{manifest.versionName} (Build {manifest.versionCode})
            </span>
          )}
        </div>

        <h1 className="text-2xl font-bold tracking-tight text-white">
          BookPlayer for Android
        </h1>
        <p className="mt-2 text-sm text-slate-300">
          Download the latest APK directly from your Kestrel server — works over Tailscale or home Wi-Fi.
        </p>

        <div className="mt-6 flex flex-wrap items-center gap-3">
          <a
            href={manifest?.apkUrl || '/BookPlayer.apk'}
            download="BookPlayer-release-beta.apk"
            className="inline-flex items-center gap-2.5 rounded-2xl bg-sky-500 px-6 py-3.5 text-sm font-bold text-slate-950 shadow-lg shadow-sky-500/25 transition hover:bg-sky-400"
          >
            <Download className="h-4 w-4" />
            Download BookPlayer.apk
          </a>
        </div>

        {manifest?.changelog && manifest.changelog.length > 0 && (
          <div className="mt-6 rounded-2xl border border-white/10 bg-black/30 p-4">
            <div className="text-xs font-semibold uppercase tracking-wider text-slate-400">
              What&apos;s New {manifest.publishedAt ? `· ${manifest.publishedAt}` : ''}
            </div>
            <ul className="mt-2.5 space-y-1.5 text-sm text-slate-200">
              {manifest.changelog.map((item, idx) => (
                <li key={idx} className="flex items-start gap-2">
                  <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-sky-400" />
                  <span>{item}</span>
                </li>
              ))}
            </ul>
          </div>
        )}

        <div className="mt-4 rounded-2xl border border-white/10 bg-black/30 p-4">
          <div className="text-xs font-semibold uppercase tracking-wider text-slate-400">
            Tailscale Server URL
          </div>
          <div className="mt-2 flex items-center justify-between gap-3">
            <code className="text-sm font-semibold text-sky-300">{tailscaleUrl}</code>
            <button
              type="button"
              onClick={handleCopy}
              className="inline-flex items-center gap-1.5 rounded-xl border border-white/15 bg-white/5 px-3 py-1.5 text-xs font-semibold text-slate-200 hover:bg-white/10"
            >
              {copied ? <Check className="h-3.5 w-3.5 text-emerald-400" /> : <Copy className="h-3.5 w-3.5" />}
              {copied ? 'Copied' : 'Copy'}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
