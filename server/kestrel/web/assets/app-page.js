window.__KESTREL_APP_PAGE__ = function (React, jsxRuntime, icons) {
  var useState = React.useState;
  var useEffect = React.useEffect;
  var h = React.createElement;

  var _copied = useState(null);
  var copiedKey = _copied[0];
  var setCopiedKey = _copied[1];

  var _info = useState(null);
  var info = _info[0];
  var setInfo = _info[1];

  var _sizeLabel = useState("6.7 MB");
  var sizeLabel = _sizeLabel[0];
  var setSizeLabel = _sizeLabel[1];

  var _showAllNotes = useState(false);
  var showAllNotes = _showAllNotes[0];
  var setShowAllNotes = _showAllNotes[1];

  var _benchTab = useState("runtime");
  var benchTab = _benchTab[0];
  var setBenchTab = _benchTab[1];

  var tailscaleUrl = "http://100.126.177.17:8484";
  var originUrl = typeof window !== "undefined" ? window.location.origin : tailscaleUrl;
  var showLocalUrl = originUrl && originUrl !== tailscaleUrl;
  var apkPath = (info && info.apkUrl) || "/BookPlayer.apk";
  var directApkUrl = originUrl + apkPath;
  var versionText = info ? "v" + info.versionName : "v0.5.0";
  var buildText = info && info.versionCode ? "Build " + info.versionCode : "Build 12";
  var changelog = (info && info.changelog) || [];
  var visibleNotes = showAllNotes ? changelog : changelog.slice(0, 4);

  useEffect(function () {
    fetch("/app-version.json", { cache: "no-store" })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (d) { if (d) setInfo(d); })
      .catch(function () {});

    fetch("/BookPlayer.apk", { method: "HEAD", cache: "no-store" })
      .then(function (r) {
        var len = Number(r.headers.get("content-length") || 0);
        if (len > 0) {
          setSizeLabel((len / (1024 * 1024)).toFixed(1) + " MB");
        }
      })
      .catch(function () {});
  }, []);

  function copyText(key, text) {
    function markCopied() {
      setCopiedKey(key);
      setTimeout(function () { setCopiedKey(null); }, 1800);
    }
    if (navigator.clipboard && window.isSecureContext) {
      navigator.clipboard.writeText(text).then(markCopied).catch(fallbackCopy);
    } else {
      fallbackCopy();
    }
    function fallbackCopy() {
      try {
        var el = document.createElement("textarea");
        el.value = text;
        el.setAttribute("readonly", "");
        el.style.position = "fixed";
        el.style.opacity = "0";
        document.body.appendChild(el);
        el.select();
        document.execCommand("copy");
        document.body.removeChild(el);
        markCopied();
      } catch (_) {}
    }
  }

  var ringBars = [28, 44, 68, 92, 76, 54, 86, 98, 64, 48, 82, 58, 36, 62, 42];

  var benchmarkTabs = {
    runtime: {
      caption: "Android 16 Emulator · 50-Book Library & Active Playback",
      cards: [
        {
          label: "Folder Scan (50 Books)",
          delta: "1.88x faster · -46.7%",
          oldLabel: "5.20 s",
          newLabel: "2.77 s",
          oldPct: 100,
          newPct: 53,
          note: "Faster metadata indexing and lean SQLite row projection."
        },
        {
          label: "Active Playback Java Heap",
          delta: "-14.5% · -2.5 MB",
          oldLabel: "17.0 MB",
          newLabel: "14.6 MB",
          oldPct: 100,
          newPct: 86,
          note: "Live progress split out from books flow cuts 2-second GC churn."
        },
        {
          label: "Scroll Tail Spike (p99)",
          delta: "-65.4% · -80% uploads",
          oldLabel: "350 ms",
          newLabel: "121 ms",
          oldPct: 100,
          newPct: 35,
          note: "Lifecycle-aware collectors and fewer bitmap uploads while scrolling."
        },
        {
          label: "Total Process RAM (Playing)",
          delta: "-4.4% · -4.5 MB PSS",
          oldLabel: "101.5 MB",
          newLabel: "97.1 MB",
          oldPct: 100,
          newPct: 96,
          note: "Smaller R8 code segment (-1.1 MB Code PSS) and trimmed UI tree."
        },
        {
          label: "Active Playback Jank",
          delta: "-3.26 pp · -73% uploads",
          oldLabel: "97.9%",
          newLabel: "94.6%",
          oldPct: 98,
          newPct: 95,
          note: "17 fewer janky frames over 20s playback + Settings traversal."
        },
        {
          label: "First Cold Boot",
          delta: "-99 ms · -4.9%",
          oldLabel: "2,039 ms",
          newLabel: "1,940 ms",
          oldPct: 100,
          newPct: 95,
          note: "Lighter DEX payload loads faster on fresh install."
        }
      ]
    },
    engine: {
      caption: "Rust Core & Binary Footprint · v0.1.0 vs v0.5.0",
      cards: [
        {
          label: "Paged Library Search (5k Books)",
          delta: "70.0x faster · -98.6%",
          oldLabel: "10.01 ms",
          newLabel: "0.14 ms",
          oldPct: 100,
          newPct: 2,
          note: "SQLite v12 indexes eliminate temp B-tree sorts completely."
        },
        {
          label: "Chapter Title Search (5k Books)",
          delta: "69.3x faster · -98.6%",
          oldLabel: "16.45 ms",
          newLabel: "0.24 ms",
          oldPct: 100,
          newPct: 2,
          note: "Indexed chapter lookup avoids full-table scans on search."
        },
        {
          label: "Full 5,000-Book Scan",
          delta: "1.58x faster · -36.6%",
          oldLabel: "25.71 ms",
          newLabel: "16.31 ms",
          oldPct: 100,
          newPct: 63,
          note: "BOOK_LIST_SELECT skips heavy blurb/description blobs on lists."
        },
        {
          label: "Release Bytecode (classes.dex)",
          delta: "-8.3% · -3,498 methods",
          oldLabel: "5.06 MB",
          newLabel: "4.64 MB",
          oldPct: 100,
          newPct: 92,
          note: "Tighter R8 keep rules + removed dead discovery/paywall code."
        },
        {
          label: "Native Rust Engine (.so)",
          delta: "-6.8% · -204 KB",
          oldLabel: "3.00 MB",
          newLabel: "2.80 MB",
          oldPct: 100,
          newPct: 93,
          note: "Stripped FRB glue & migrated workspace natively to shrovia_jni."
        },
        {
          label: "APK & Codebase Trim",
          delta: "-12,533 net lines",
          oldLabel: "7.31 MB",
          newLabel: "6.96 MB",
          oldPct: 100,
          newPct: 95,
          note: "345 KB smaller compressed APK; god-files split -89.6%."
        }
      ]
    }
  };

  var activeBench = benchmarkTabs[benchTab] || benchmarkTabs.runtime;

  return h("div", { className: "sv-shell" }, [
    /* Top Mobile-First Migration Alert */
    h("div", { className: "sv-alert", role: "note", key: "alert" }, [
      h("span", { className: "sv-alert-pill" }, "Clean Install Required"),
      h("p", { className: "sv-alert-copy" }, [
        "Please ",
        h("strong", {}, "delete the old BookPlayer beta app"),
        " (",
        h("code", {}, "com.book.player"),
        ") before installing — the new ",
        h("strong", {}, "Shrovia"),
        " app (",
        h("code", {}, "com.SHROVIA.player"),
        ") is hosted here now."
      ])
    ]),

    /* Open Orbital Masthead */
    h("section", { className: "sv-masthead", key: "masthead" }, [
      h("div", { className: "sv-mast-copy" }, [
        h("div", { className: "sv-kicker-row" }, [
          h("span", { className: "sv-kicker" }, [
            h("span", { className: "sv-pulse" }),
            "ŚROTA · ŚRAVANA"
          ]),
          h("span", { className: "sv-ver-chip" }, versionText + " · " + buildText),
          h("span", { className: "sv-arch-chip" }, "ARM64")
        ]),
        h("h1", { className: "sv-headline" }, [
          "Listen anywhere. ",
          h("span", { className: "sv-headline-grad" }, "Own every story.")
        ]),
        h("p", { className: "sv-lead" },
          "Shrovia pairs a native Rust audio engine with Kestrel streaming. Play local M4B/MP3 folders or stream across Tailscale with chapter countdowns and offline sync."
        ),
        h("div", { className: "sv-cta-group" }, [
          h("a", {
            href: apkPath,
            download: "Shrovia-" + versionText + ".apk",
            className: "sv-cta-primary"
          }, [
            h(icons.Download, { className: "h-4 w-4 shrink-0" }),
            h("span", {}, "Install Shrovia " + versionText),
            h("span", { className: "sv-cta-badge" }, sizeLabel)
          ]),
          h("button", {
            type: "button",
            className: "sv-cta-secondary",
            onClick: function () { copyText("apk", directApkUrl); }
          }, [
            copiedKey === "apk"
              ? h(icons.Check, { className: "h-4 w-4 text-cyan-300 shrink-0" })
              : h(icons.Copy, { className: "h-4 w-4 shrink-0" }),
            h("span", {}, copiedKey === "apk" ? "Download Link Copied" : "Copy APK URL")
          ])
        ])
      ]),

      /* Orbital Emblem Card (Compact & Fluid on Mobile) */
      h("div", { className: "sv-orbit-card", key: "orbit" }, [
        h("div", { className: "sv-orbit-ring-bg" }),
        h("div", { className: "sv-orbit-top" }, [
          h("span", { className: "sv-orbit-tag" }, "SHROVIA AUDIO CORE"),
          h("span", { className: "sv-orbit-live" }, [
            h("span", { className: "sv-orbit-live-dot" }),
            "Kestrel Ready"
          ])
        ]),
        h("div", { className: "sv-orbit-center" }, [
          h("div", { className: "sv-disc" }, [
            h("div", { className: "sv-disc-inner" }, [
              h("svg", {
                viewBox: "0 0 24 24",
                fill: "currentColor",
                className: "h-5 w-5",
                "aria-hidden": "true"
              }, h("polygon", { points: "7 5 19 12 7 19 7 5" }))
            ])
          ]),
          h("div", { className: "sv-orbit-meta" }, [
            h("div", { className: "sv-orbit-name" }, "Shrovia Player"),
            h("div", { className: "sv-orbit-sub" }, "Local Folders + Kestrel HTTP 206")
          ])
        ]),
        h("div", { className: "sv-eq" }, ringBars.map(function (pct, idx) {
          return h("span", {
            key: idx,
            className: idx < 9 ? "on" : "",
            style: { height: pct + "%" }
          });
        })),
        h("div", { className: "sv-specs" }, [
          h("div", { className: "sv-spec" }, [
            h("span", { className: "sv-spec-k" }, "Package"),
            h("span", { className: "sv-spec-v" }, sizeLabel)
          ]),
          h("div", { className: "sv-spec" }, [
            h("span", { className: "sv-spec-k" }, "Buffer"),
            h("span", { className: "sv-spec-v" }, "30–120s")
          ]),
          h("div", { className: "sv-spec" }, [
            h("span", { className: "sv-spec-k" }, "Formats"),
            h("span", { className: "sv-spec-v" }, "M4B · MP3 · OPUS")
          ])
        ])
      ])
    ]),

    /* v0.5.0 vs v0.1.0 Benchmark Grid */
    h("section", { className: "sv-section sv-bench-sec", key: "benchmark" }, [
      h("div", { className: "sv-bench-head" }, [
        h("div", {}, [
          h("div", { className: "sv-bench-kicker" }, "v0.5 Structural Upgrade · Measured Proof"),
          h("h2", { className: "sv-section-title" }, "Why Shrovia v0.5.0 Is Faster & Leaner")
        ]),
        h("div", { className: "sv-bench-tabs", role: "tablist", "aria-label": "Benchmark categories" }, [
          h("button", {
            type: "button",
            role: "tab",
            "aria-selected": benchTab === "runtime",
            className: "sv-bench-tab" + (benchTab === "runtime" ? " active" : ""),
            onClick: function () { setBenchTab("runtime"); }
          }, "Android Runtime"),
          h("button", {
            type: "button",
            role: "tab",
            "aria-selected": benchTab === "engine",
            className: "sv-bench-tab" + (benchTab === "engine" ? " active" : ""),
            onClick: function () { setBenchTab("engine"); }
          }, "SQLite & Binary")
        ])
      ]),
      h("p", { className: "sv-bench-caption" }, activeBench.caption),
      h("div", { className: "sv-bench-grid" }, activeBench.cards.map(function (c) {
        return h("article", { key: c.label, className: "sv-bench-card" }, [
          h("div", { className: "sv-bench-top" }, [
            h("h3", { className: "sv-bench-label" }, c.label),
            h("span", { className: "sv-bench-delta" }, c.delta)
          ]),
          h("div", { className: "sv-bench-bars" }, [
            h("div", { className: "sv-bench-row" }, [
              h("span", { className: "sv-bench-ver is-old" }, "v0.1"),
              h("div", { className: "sv-bench-rail" },
                h("div", { className: "sv-bench-fill is-old", style: { width: c.oldPct + "%" } })
              ),
              h("span", { className: "sv-bench-val is-old" }, c.oldLabel)
            ]),
            h("div", { className: "sv-bench-row" }, [
              h("span", { className: "sv-bench-ver is-new" }, "v0.5"),
              h("div", { className: "sv-bench-rail" },
                h("div", { className: "sv-bench-fill is-new", style: { width: c.newPct + "%" } })
              ),
              h("span", { className: "sv-bench-val is-new" }, c.newLabel)
            ])
          ]),
          h("p", { className: "sv-bench-note" }, c.note)
        ]);
      }))
    ]),

    /* Quick Connect Endpoints */
    h("section", { className: "sv-section", key: "connect" }, [
      h("div", { className: "sv-section-head" }, [
        h("h2", { className: "sv-section-title" }, "Server Addresses"),
        h("span", { className: "sv-section-hint" }, "Tap to copy into Settings → Kestrel Server")
      ]),
      h("div", { className: "sv-endpoint-grid" }, [
        h("button", {
          type: "button",
          className: "sv-endpoint-tile",
          onClick: function () { copyText("ts", tailscaleUrl); }
        }, [
          h("div", { className: "sv-endpoint-text" }, [
            h("span", { className: "sv-endpoint-kind" }, "Tailscale · Cellular & Remote"),
            h("code", { className: "sv-endpoint-val" }, tailscaleUrl)
          ]),
          h("span", { className: "sv-copy-badge" }, [
            copiedKey === "ts"
              ? h(icons.Check, { className: "h-3.5 w-3.5" })
              : h(icons.Copy, { className: "h-3.5 w-3.5" }),
            copiedKey === "ts" ? "Copied" : "Copy"
          ])
        ]),
        showLocalUrl && h("button", {
          type: "button",
          className: "sv-endpoint-tile",
          onClick: function () { copyText("local", originUrl); }
        }, [
          h("div", { className: "sv-endpoint-text" }, [
            h("span", { className: "sv-endpoint-kind" }, "Current Host · Home Wi-Fi / LAN"),
            h("code", { className: "sv-endpoint-val" }, originUrl)
          ]),
          h("span", { className: "sv-copy-badge" }, [
            copiedKey === "local"
              ? h(icons.Check, { className: "h-3.5 w-3.5" })
              : h(icons.Copy, { className: "h-3.5 w-3.5" }),
            copiedKey === "local" ? "Copied" : "Copy"
          ])
        ])
      ])
    ]),

    /* Mobile-Friendly 3-Step Switch Guide */
    h("section", { className: "sv-section", key: "steps" }, [
      h("div", { className: "sv-section-head" }, [
        h("h2", { className: "sv-section-title" }, "Switch in 30 Seconds"),
        h("span", { className: "sv-section-hint" }, "Android 8+ · Clean install")
      ]),
      h("div", { className: "sv-rail" }, [
        h("article", { className: "sv-step-card" }, [
          h("div", { className: "sv-step-num" }, "01"),
          h("h3", { className: "sv-step-h" }, "Uninstall Old Beta"),
          h("p", { className: "sv-step-p" }, "Long-press the older BookPlayer beta icon and uninstall it first so the new com.SHROVIA.player package installs cleanly.")
        ]),
        h("article", { className: "sv-step-card" }, [
          h("div", { className: "sv-step-num" }, "02"),
          h("h3", { className: "sv-step-h" }, "Install Shrovia APK"),
          h("p", { className: "sv-step-p" }, "Tap Install Shrovia above and allow installs from your browser once prompted. Only " + sizeLabel + " to download.")
        ]),
        h("article", { className: "sv-step-card" }, [
          h("div", { className: "sv-step-num" }, "03"),
          h("h3", { className: "sv-step-h" }, "Stream or Pick Folders"),
          h("p", { className: "sv-step-p" }, "Choose Kestrel Server in onboarding (paste the Tailscale URL above) or grant access to your local audiobook folder.")
        ])
      ])
    ]),

    /* Release Notes */
    h("section", { className: "sv-section", key: "notes" }, [
      h("div", { className: "sv-section-head" }, [
        h("h2", { className: "sv-section-title" }, "Release Highlights"),
        info && info.publishedAt && h("span", { className: "sv-section-hint" }, versionText + " · " + info.publishedAt)
      ]),
      h("div", { className: "sv-notes-box" }, [
        changelog.length === 0
          ? h("p", { className: "sv-notes-empty" }, "Loading latest release notes…")
          : h("ul", { className: "sv-notes-list" }, visibleNotes.map(function (item, idx) {
              return h("li", { key: idx, className: idx === 0 ? "is-featured" : "" }, [
                h("span", { className: idx === 0 ? "sv-tag-new" : "sv-dot-item" }, idx === 0 ? "Latest" : ""),
                h("span", { className: "sv-note-text" }, item)
              ]);
            })),
        changelog.length > 4 && h("button", {
          type: "button",
          className: "sv-notes-toggle",
          onClick: function () { setShowAllNotes(!showAllNotes); }
        }, showAllNotes ? "Show fewer notes" : "View all " + changelog.length + " changes")
      ])
    ])
  ]);
};
