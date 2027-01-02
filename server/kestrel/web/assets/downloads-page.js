window.__KESTREL_DOWNLOADS_PAGE__ = function (React, jsxRuntime, props, api, icons) {
  var useState = React.useState;
  var useEffect = React.useEffect;
  var useRef = React.useRef;
  var h = React.createElement;
  var hs = React.createElement;

  var downloads = props.downloads || [];
  var health = props.health;
  var onRefreshDownloads = props.onRefreshDownloads;
  var initialSearchQuery = props.initialSearchQuery;
  var onClearInitialSearch = props.onClearInitialSearch;

  var _query = useState(initialSearchQuery || "");
  var query = _query[0];
  var setQuery = _query[1];

  var _customTitle = useState("");
  var customTitle = _customTitle[0];
  var setCustomTitle = _customTitle[1];

  var _searching = useState(false);
  var searching = _searching[0];
  var setSearching = _searching[1];

  var _acquiring = useState(false);
  var acquiring = _acquiring[0];
  var setAcquiring = _acquiring[1];

  var _results = useState([]);
  var results = _results[0];
  var setResults = _results[1];

  var _hasSearched = useState(false);
  var hasSearched = _hasSearched[0];
  var setHasSearched = _hasSearched[1];

  var _searchErr = useState(null);
  var searchErr = _searchErr[0];
  var setSearchErr = _searchErr[1];

  var _actionErr = useState(null);
  var actionErr = _actionErr[0];
  var setActionErr = _actionErr[1];

  var _queuingId = useState(null);
  var queuingId = _queuingId[0];
  var setQueuingId = _queuingId[1];

  var _queuedIds = useState(function () { return new Set(); });
  var queuedIds = _queuedIds[0];
  var setQueuedIds = _queuedIds[1];

  var _copiedId = useState(null);
  var copiedId = _copiedId[0];
  var setCopiedId = _copiedId[1];

  var _fmtFilter = useState("ALL");
  var fmtFilter = _fmtFilter[0];
  var setFmtFilter = _fmtFilter[1];

  var _sortBy = useState("relevance");
  var sortBy = _sortBy[0];
  var setSortBy = _sortBy[1];

  var _qFilter = useState("ALL");
  var qFilter = _qFilter[0];
  var setQFilter = _qFilter[1];
  var searchEpochRef = useRef(0);

  var trimmed = query.trim();
  var lower = trimmed.toLowerCase();
  var isMagnetMode = lower.startsWith("magnet:") || lower.startsWith("http://") || lower.startsWith("https://");

  function runSearch(term) {
    var q = (term || "").trim();
    if (!q) return;
    var epoch = ++searchEpochRef.current;
    setSearching(true);
    setSearchErr(null);
    setHasSearched(true);
    api.searchAbb(q)
      .then(function (list) { if (epoch === searchEpochRef.current) setResults(list || []); })
      .catch(function (err) {
        if (epoch === searchEpochRef.current) {
          setSearchErr((err && err.message) || "Discovery search failed. Please try again.");
          setResults([]);
        }
      })
      .finally(function () { if (epoch === searchEpochRef.current) setSearching(false); });
  }

  useEffect(function () {
    if (initialSearchQuery && initialSearchQuery.trim()) {
      var q = initialSearchQuery.trim();
      setQuery(q);
      runSearch(q);
      if (onClearInitialSearch) onClearInitialSearch();
    }
  }, [initialSearchQuery]);

  function handleOmniSubmit(e) {
    e.preventDefault();
    if (!trimmed) return;
    if (isMagnetMode) {
      setAcquiring(true);
      setActionErr(null);
      api.queueMagnet(trimmed, customTitle.trim() || undefined)
        .then(function () {
          setQuery("");
          setCustomTitle("");
          onRefreshDownloads();
        })
        .catch(function (err) {
          setActionErr((err && err.message) || "Failed to start magnet download");
        })
        .finally(function () { setAcquiring(false); });
    } else {
      runSearch(trimmed);
    }
  }

  function handleQueueResult(item) {
    setQueuingId(item.id);
    setActionErr(null);
    api.queueAbb(item)
      .then(function () {
        setQueuedIds(function (prev) {
          var next = new Set(prev);
          next.add(item.id);
          return next;
        });
        onRefreshDownloads();
      })
      .catch(function (err) {
        setActionErr((err && err.message) || "Failed to start download");
      })
      .finally(function () { setQueuingId(null); });
  }

  function copyMagnet(id, magnet) {
    if (!magnet || !navigator.clipboard) return;
    navigator.clipboard.writeText(magnet).then(function () {
      setCopiedId(id);
      setTimeout(function () { setCopiedId(null); }, 1800);
    }).catch(function (err) { setActionErr((err && err.message) || "Copy failed"); });
  }

  function parseBytes(str) {
    if (!str) return 0;
    var m = String(str).match(/([\d.]+)\s*(kb|mb|gb)/i);
    if (!m) return 0;
    var val = parseFloat(m[1]);
    var unit = m[2].toLowerCase();
    if (unit === "gb") return val * 1024 * 1024;
    if (unit === "mb") return val * 1024;
    return val;
  }

  function parseKbps(str) {
    if (!str) return 0;
    var m = String(str).match(/(\d+)/);
    return m ? parseInt(m[1], 10) : 0;
  }

  var filteredResults = results.filter(function (item) {
    if (fmtFilter === "ALL") return true;
    var fmt = ((item.metadata && item.metadata.format) || "").toUpperCase();
    return fmt.indexOf(fmtFilter) !== -1;
  }).slice();

  if (sortBy === "bitrate") {
    filteredResults.sort(function (a, b) {
      return parseKbps(b.metadata && b.metadata.bitrate) - parseKbps(a.metadata && a.metadata.bitrate);
    });
  } else if (sortBy === "size") {
    filteredResults.sort(function (a, b) {
      return parseBytes(a.metadata && a.metadata.filesize_display) - parseBytes(b.metadata && b.metadata.filesize_display);
    });
  }

  var activeDownloads = downloads.filter(function (d) {
    return d.status !== "complete" && d.status !== "imported";
  });
  var totalSpeedBps = activeDownloads.reduce(function (acc, d) {
    return acc + (d.speedBps || d.downloadSpeedBps || 0);
  }, 0);

  var filteredQueue = downloads.filter(function (d) {
    var done = d.status === "complete" || d.status === "imported";
    if (qFilter === "ACTIVE") return !done;
    if (qFilter === "DONE") return done;
    return true;
  });

  var ramPct = health && health.maxRamMb ? Math.min(100, Math.round((health.rssMb / health.maxRamMb) * 100)) : 0;

  return h("div", { className: "kd-wrap" },
    hs("div", { className: "kd-console" }, [
      /* Zone 1: Command Header & Telemetry */
      hs("div", { className: "kd-header", key: "hdr" }, [
        hs("div", {}, [
          h("h1", { className: "kd-title" }, "Downloads & Acquisition"),
          h("div", { className: "kd-sub" }, "AudiobookBay discovery · Native librqbit v9.1 · Auto-import to library")
        ]),
        hs("div", { className: "kd-telemetry" }, [
          hs("div", { className: "kd-tbox" }, [
            h("span", { className: "kd-tdot" }),
            "librqbit v9.1"
          ]),
          hs("div", { className: "kd-tbox" }, [
            "Down: ",
            h("strong", { style: { color: "#fff" } }, api.formatSpeed(totalSpeedBps))
          ]),
          health && hs("div", { className: "kd-tbox" }, [
            h("span", {}, "RAM " + health.rssMb + "/" + health.maxRamMb + " MB"),
            h("div", { className: "kd-rambar" },
              h("div", { className: "kd-ramfill", style: { width: ramPct + "%" } })
            )
          ])
        ])
      ]),

      actionErr && hs("div", { className: "kd-error", key: "err" }, [
        h("span", {}, actionErr),
        h("button", {
          type: "button",
          className: "kd-omni-clear",
          onClick: function () { setActionErr(null); }
        }, h(icons.Close, { className: "w-4 h-4" }))
      ]),

      /* Zone 2: Smart Omnibar */
      hs("div", { className: "kd-omni-wrap", key: "omni" }, [
        hs("form", { className: "kd-omni", onSubmit: handleOmniSubmit }, [
          h("span", { className: "kd-omni-mode" + (isMagnetMode ? " magnet" : "") },
            isMagnetMode ? "Magnet" : "Search"
          ),
          h("input", {
            type: "text",
            value: query,
            onChange: function (e) { setQuery(e.target.value); },
            placeholder: "Search AudiobookBay by title/author, or paste magnet:?xt=...",
            className: "kd-omni-input" + (isMagnetMode ? " mono" : "")
          }),
          isMagnetMode && h("input", {
            type: "text",
            value: customTitle,
            onChange: function (e) { setCustomTitle(e.target.value); },
            placeholder: "Optional book title",
            className: "kd-omni-title"
          }),
          trimmed && h("button", {
            type: "button",
            className: "kd-omni-clear",
            onClick: function () { setQuery(""); setCustomTitle(""); }
          }, h(icons.Close, { className: "w-4 h-4" })),
          hs("button", {
            type: "submit",
            disabled: !trimmed || searching || acquiring,
            className: "kd-omni-btn" + (isMagnetMode ? " magnet" : "")
          }, [
            (searching || acquiring)
              ? h(icons.Loader, { className: "w-4 h-4 animate-spin" })
              : isMagnetMode
                ? h(icons.Download, { className: "w-4 h-4" })
                : h(icons.Search, { className: "w-4 h-4" }),
            isMagnetMode
              ? (acquiring ? "Acquiring..." : "Download to Server")
              : (searching ? "Searching..." : "Search Releases")
          ])
        ]),
        hs("div", { className: "kd-omni-hint" }, [
          h("span", {}, "Auto-detects AudiobookBay search queries vs magnet:? / torrent URLs."),
          h("span", {}, "Provider: audiobookbay · Auto-imports to /srv/audiobooks")
        ])
      ]),

      /* Zone 3: Split Workspace */
      hs("div", { className: "kd-body", key: "body" }, [
        /* Left: Search Results */
        hs("div", { className: "kd-results-pane" }, [
          results.length > 0 && hs("div", { className: "kd-toolbar" }, [
            hs("div", { className: "kd-chips" }, [
              h("button", {
                type: "button",
                className: "kd-chip" + (fmtFilter === "ALL" ? " active" : ""),
                onClick: function () { setFmtFilter("ALL"); }
              }, "All (" + results.length + ")"),
              h("button", {
                type: "button",
                className: "kd-chip" + (fmtFilter === "M4B" ? " active" : ""),
                onClick: function () { setFmtFilter("M4B"); }
              }, "M4B"),
              h("button", {
                type: "button",
                className: "kd-chip" + (fmtFilter === "MP3" ? " active" : ""),
                onClick: function () { setFmtFilter("MP3"); }
              }, "MP3"),
              query.trim() && h("a", {
                href: "https://forum.mobilism.org/search.php?keywords=" + encodeURIComponent(query.trim()) + "&sr=topics",
                target: "_blank",
                rel: "noopener noreferrer",
                className: "kd-chip",
                style: { textDecoration: "none" },
                title: "Open Mobilism search for this query in your browser"
              }, "Mobilism ↗")
            ]),
            hs("select", {
              className: "kd-sort",
              value: sortBy,
              onChange: function (e) { setSortBy(e.target.value); }
            }, [
              h("option", { value: "relevance" }, "Sort: Relevance"),
              h("option", { value: "bitrate" }, "Sort: Highest Bitrate"),
              h("option", { value: "size" }, "Sort: Smallest Size")
            ])
          ]),

          searching && hs("div", { className: "kd-empty" }, [
            h(icons.Loader, { className: "w-7 h-7 animate-spin mx-auto text-[#3e7bfa]" }),
            h("div", { className: "kd-empty-title" }, "Searching AudiobookBay..."),
            h("div", { className: "kd-empty-sub" }, "Querying WDDP discovery index for matching releases.")
          ]),

          !searching && searchErr && hs("div", { className: "kd-empty" }, [
            h("div", { className: "kd-empty-title", style: { color: "#fca5a5" } }, "Search Error"),
            h("div", { className: "kd-empty-sub" }, searchErr)
          ]),

          !searching && !searchErr && hasSearched && results.length === 0 && hs("div", { className: "kd-empty" }, [
            h(icons.Search, { className: "w-7 h-7 mx-auto text-[#5b667e]" }),
            h("div", { className: "kd-empty-title" }, "No Matching Releases Found"),
            h("div", { className: "kd-empty-sub" }, "Try searching only the primary book title without author names or subtitles."),
            h("a", {
              href: "https://forum.mobilism.org/search.php?keywords=" + encodeURIComponent(query.trim()) + "&sr=topics",
              target: "_blank",
              rel: "noopener noreferrer",
              style: { display: "inline-block", marginTop: "10px", fontSize: "12px", color: "#93c5fd", textDecoration: "underline" }
            }, "Search Mobilism in your browser ↗")
          ]),

          !searching && !hasSearched && results.length === 0 && hs("div", { className: "kd-empty" }, [
            h(icons.Search, { className: "w-7 h-7 mx-auto text-[#5b667e]" }),
            h("div", { className: "kd-empty-title" }, "Ready to Discover Audiobooks"),
            h("div", { className: "kd-empty-sub" }, "Enter a book title above to search AudiobookBay, or paste any magnet:? link directly.")
          ]),

          !searching && filteredResults.length > 0 && h("div", { className: "kd-res-list" },
            filteredResults.map(function (item) {
              var meta = item.metadata || {};
              var links = item.links || {};
              var fmt = (meta.format || "").toUpperCase();
              var isM4b = fmt.indexOf("M4B") !== -1;
              var isQueuing = queuingId === item.id;
              var isQueued = queuedIds.has(item.id);
              var isCopied = copiedId === item.id;

              return hs("div", { key: item.id, className: "kd-res-row" + (isM4b ? " best" : "") }, [
                hs("div", { style: { minWidth: 0, flex: 1 } }, [
                  hs("div", { className: "kd-badges" }, [
                    meta.format && h("span", { className: "kd-fmt" + (isM4b ? "" : " mp3") }, meta.format),
                    meta.bitrate && h("span", { className: "kd-spec" }, meta.bitrate),
                    meta.filesize_display && h("span", { className: "kd-spec" }, meta.filesize_display),
                    isM4b && h("span", { className: "kd-pick" }, "M4B"),
                    links.source_page && hs("a", {
                      href: links.source_page,
                      target: "_blank",
                      rel: "noopener noreferrer",
                      className: "kd-source-link"
                    }, ["Source", h(icons.ExternalLink, { className: "w-3 h-3" })])
                  ]),
                  h("div", { className: "kd-res-title" }, meta.title || "Untitled Release"),
                  hs("div", { className: "kd-res-meta" }, [
                    meta.author && h("span", {}, "By " + meta.author),
                    meta.author && meta.narrator && h("span", {}, " · "),
                    meta.narrator && h("span", {}, "Narrated by " + meta.narrator)
                  ])
                ]),
                hs("div", { className: "kd-res-actions" }, [
                  links.magnet_uri && hs("button", {
                    type: "button",
                    className: "kd-btn-copy",
                    onClick: function () { copyMagnet(item.id, links.magnet_uri); },
                    title: "Copy magnet link"
                  }, [
                    isCopied ? h(icons.Check, { className: "w-3.5 h-3.5 text-emerald-400" }) : h(icons.Copy, { className: "w-3.5 h-3.5" }),
                    isCopied ? "Copied" : "Copy"
                  ]),
                  hs("button", {
                    type: "button",
                    disabled: isQueuing || isQueued,
                    onClick: function () { handleQueueResult(item); },
                    className: "kd-btn-dl" + (isQueued ? " queued" : "")
                  }, [
                    isQueuing
                      ? h(icons.Loader, { className: "w-3.5 h-3.5 animate-spin" })
                      : isQueued
                        ? h(icons.Check, { className: "w-3.5 h-3.5" })
                        : h(icons.Download, { className: "w-3.5 h-3.5" }),
                    isQueuing ? "Queueing..." : (isQueued ? "In Queue" : "Download")
                  ])
                ])
              ]);
            })
          )
        ]),

        /* Right: Sticky Live Queue */
        hs("div", { className: "kd-queue-pane" }, [
          hs("div", { className: "kd-qhead" }, [
            h("h2", { className: "kd-qtitle" }, "Live Queue (" + downloads.length + ")"),
            hs("div", { className: "kd-chips" }, [
              h("button", {
                type: "button",
                className: "kd-chip" + (qFilter === "ALL" ? " active" : ""),
                onClick: function () { setQFilter("ALL"); }
              }, "All"),
              h("button", {
                type: "button",
                className: "kd-chip" + (qFilter === "ACTIVE" ? " active" : ""),
                onClick: function () { setQFilter("ACTIVE"); }
              }, "Active"),
              h("button", {
                type: "button",
                className: "kd-chip" + (qFilter === "DONE" ? " active" : ""),
                onClick: function () { setQFilter("DONE"); }
              }, "Imported")
            ])
          ]),

          filteredQueue.length === 0
            ? hs("div", { className: "kd-empty" }, [
                h(icons.Download, { className: "w-7 h-7 mx-auto text-[#5b667e]" }),
                h("div", { className: "kd-empty-title" }, "No Downloads in This View"),
                h("div", { className: "kd-empty-sub" }, "Search AudiobookBay on the left or paste a magnet link to start downloading.")
              ])
            : h("div", { className: "kd-qlist" },
                filteredQueue.map(function (dl) {
                  var done = dl.status === "complete" || dl.status === "imported";
                  var paused = dl.status === "paused";
                  var pct = Number(api.calcProgress(dl)) || 0;
                  var speed = dl.speedBps || dl.downloadSpeedBps || 0;
                  var peers = dl.peers || 0;
                  var stClass = done ? "done" : (paused ? "paused" : "dl");
                  var fillClass = done ? "done" : (paused ? "paused" : "");

                  return hs("div", { key: dl.id, className: "kd-qitem" }, [
                    hs("div", { className: "kd-qtop" }, [
                      h("span", { className: "kd-qname", title: dl.title }, dl.title),
                      h("span", { className: "kd-qstatus " + stClass }, dl.status)
                    ]),
                    h("div", { className: "kd-ptrack" },
                      h("div", { className: "kd-pfill " + fillClass, style: { width: pct + "%" } })
                    ),
                    hs("div", { className: "kd-qfoot" }, [
                      h("span", {},
                        done
                          ? "100% · Ready in Library"
                          : pct.toFixed(1) + "% · " + api.formatSpeed(speed) + " · " + peers + "p · " + api.formatEta(dl.etaSec)
                      ),
                      hs("div", { className: "kd-qbtns" }, [
                        !done && h("button", {
                          type: "button",
                          className: "kd-qbtn",
                          title: paused ? "Resume" : "Pause",
                          onClick: function () {
                            (paused ? api.resumeDl(dl.id) : api.pauseDl(dl.id)).then(onRefreshDownloads).catch(function (err) { setActionErr((err && err.message) || "Download action failed"); });
                          }
                        }, paused ? h(icons.Play, { className: "w-3.5 h-3.5" }) : h(icons.Pause, { className: "w-3.5 h-3.5" })),
                        h("button", {
                          type: "button",
                          className: "kd-qbtn del",
                          title: "Delete Download",
                          onClick: function () {
                            api.deleteDl(dl.id).then(onRefreshDownloads).catch(function (err) { setActionErr((err && err.message) || "Delete failed"); });
                          }
                        }, h(icons.Trash, { className: "w-3.5 h-3.5" }))
                      ])
                    ])
                  ]);
                })
              )
        ])
      ])
    ])
  );
};
