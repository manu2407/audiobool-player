import { useMemo, useRef, useState } from 'react';
import {
  Compass,
  Expand,
  Loader2,
  Maximize2,
  Minus,
  Plus,
  RotateCcw,
} from 'lucide-react';
import type {
  Audiobook,
  GraphEdgeType,
  GraphNode,
  GraphNodeType,
} from '../types/audiobook';
import { buildRelationshipGraph } from '../utils/graph';
import {
  fetchLibexAuthorBooks,
  fetchLibexNarratorBooks,
  fetchLibexSeriesBooks,
} from '../services/libexApi';

interface RelationshipsViewProps {
  catalog: Audiobook[];
  focusAsin: string;
  selectedAsin: string | null;
  onChangeFocusAsin: (asin: string) => void;
  onSelectBook: (book: Audiobook) => void;
  onMergeLiveBooks: (books: Audiobook[]) => void;
  onExplorePreset: (preset: { query?: string; genre?: string; narrator?: string }) => void;
}

const EDGE_TYPES: Array<{ id: GraphEdgeType; label: string; stroke: string }> = [
  { id: 'author', label: 'Author', stroke: '#818CF8' },
  { id: 'series', label: 'Series', stroke: '#E5A93C' },
  { id: 'narrator', label: 'Narrator', stroke: '#38BDF8' },
  { id: 'genre', label: 'Genre', stroke: '#A78BFA' },
  { id: 'similar', label: 'Similar', stroke: '#64748B' },
];

function nodeAccent(type: GraphNodeType, isFocus?: boolean): {
  fill: string;
  stroke: string;
  text: string;
} {
  if (isFocus) {
    return { fill: '#1D2542', stroke: '#E5A93C', text: '#FFFFFF' };
  }
  switch (type) {
    case 'author':
      return { fill: '#151B30', stroke: '#818CF8', text: '#E0E7FF' };
    case 'series':
      return { fill: '#221C14', stroke: '#E5A93C', text: '#FDE68A' };
    case 'narrator':
      return { fill: '#10202C', stroke: '#38BDF8', text: '#E0F2FE' };
    case 'genre':
      return { fill: '#1B162C', stroke: '#A78BFA', text: '#EDE9FE' };
    case 'book':
    default:
      return { fill: '#121726', stroke: '#475569', text: '#E2E8F0' };
  }
}

export function RelationshipsView({
  catalog,
  focusAsin,
  selectedAsin,
  onChangeFocusAsin,
  onSelectBook,
  onMergeLiveBooks,
  onExplorePreset,
}: RelationshipsViewProps) {
  const [enabledEdges, setEnabledEdges] = useState<Set<GraphEdgeType>>(
    () => new Set<GraphEdgeType>(['author', 'series', 'narrator', 'genre', 'similar'])
  );
  const [hoveredNodeId, setHoveredNodeId] = useState<string | null>(null);
  const [activeHubNode, setActiveHubNode] = useState<GraphNode | null>(null);
  const [zoom, setZoom] = useState(1);
  const [pan, setPan] = useState({ x: 0, y: 0 });
  const [expandingId, setExpandingId] = useState<string | null>(null);
  const [expandMessage, setExpandMessage] = useState<string | null>(null);

  const panDragRef = useRef<{ startX: number; startY: number; origX: number; origY: number } | null>(
    null
  );

  const focusBook = useMemo(
    () => catalog.find((b) => b.asin === focusAsin) || catalog[0] || null,
    [catalog, focusAsin]
  );

  const graph = useMemo(() => {
    if (!focusBook) return { nodes: [], edges: [] };
    return buildRelationshipGraph(focusBook, catalog, enabledEdges, 10);
  }, [focusBook, catalog, enabledEdges]);

  const nodeMap = useMemo(() => {
    const m = new Map<string, GraphNode>();
    graph.nodes.forEach((n) => m.set(n.id, n));
    return m;
  }, [graph.nodes]);

  const highlightedIds = useMemo(() => {
    if (!hoveredNodeId) return null;
    const set = new Set<string>([hoveredNodeId]);
    graph.edges.forEach((e) => {
      if (e.source === hoveredNodeId) set.add(e.target);
      if (e.target === hoveredNodeId) set.add(e.source);
    });
    return set;
  }, [hoveredNodeId, graph.edges]);

  function toggleEdgeType(type: GraphEdgeType) {
    setEnabledEdges((prev) => {
      const next = new Set(prev);
      if (next.has(type) && next.size > 1) {
        next.delete(type);
      } else {
        next.add(type);
      }
      return next;
    });
  }

  function handleNodeClick(node: GraphNode) {
    if (node.type === 'book' && node.bookAsin) {
      const book = catalog.find((b) => b.asin === node.bookAsin);
      if (book) {
        onSelectBook(book);
        setActiveHubNode(null);
      }
    } else {
      setActiveHubNode(node);
    }
  }

  async function handleExpandHubLive(node: GraphNode) {
    setExpandingId(node.id);
    setExpandMessage(null);
    try {
      let fetched: Audiobook[] = [];
      if (node.type === 'author' && node.entityAsin) {
        fetched = await fetchLibexAuthorBooks(node.entityAsin);
      } else if (node.type === 'series' && node.entityAsin) {
        fetched = await fetchLibexSeriesBooks(node.entityAsin);
      } else if (node.type === 'narrator') {
        fetched = await fetchLibexNarratorBooks(node.label);
      }

      if (fetched.length > 0) {
        onMergeLiveBooks(fetched);
        setExpandMessage(
          `Expanded ${node.label} with ${fetched.length} connected titles from LibexDB.`
        );
      } else {
        setExpandMessage(`No additional unindexed titles found for ${node.label}.`);
      }
    } catch {
      setExpandMessage(`Unable to query live connections for ${node.label}.`);
    } finally {
      setExpandingId(null);
    }
  }

  if (!focusBook) return null;

  const peerBooks = graph.nodes.filter((n) => n.type === 'book' && !n.isFocus);
  const hubNodes = graph.nodes.filter((n) => n.type !== 'book');

  return (
    <div className="h-full flex flex-col lg:flex-row overflow-y-auto lg:overflow-hidden">
      {/* Left Graph Navigator & Controls (Stacks on mobile) */}
      <aside
        aria-label="Relationship graph controls"
        className="w-full lg:w-[276px] shrink-0 lg:h-full border-b lg:border-b-0 lg:border-r border-white/[0.08] bg-[#0C101A] lg:overflow-y-auto p-4 space-y-5 order-2 lg:order-1"
      >
        <div className="space-y-1.5">
          <h1 className="font-editorial text-lg font-semibold text-white">
            Relationship Graph
          </h1>
          <p className="text-xs text-[#8E9BB3] leading-relaxed">
            Traverse authors, series, narrators, and shared story themes around any focus title.
          </p>
        </div>

        {/* Focus Book Selector */}
        <div className="space-y-1.5">
          <label htmlFor="graph-focus-select" className="block text-xs font-medium text-[#CBD5E1]">
            Center Focus Book
          </label>
          <select
            id="graph-focus-select"
            value={focusBook.asin}
            onChange={(e) => {
              onChangeFocusAsin(e.target.value);
              const found = catalog.find((b) => b.asin === e.target.value);
              if (found) onSelectBook(found);
              setActiveHubNode(null);
            }}
            className="w-full px-2.5 py-2 rounded-lg bg-[#121725] border border-white/[0.1] text-xs text-[#EDF0F7] focus:outline-none focus:border-[#818CF8]"
          >
            {catalog.map((b) => (
              <option key={b.asin} value={b.asin}>
                {b.title}
              </option>
            ))}
          </select>
        </div>

        {/* Relation Layer Toggles */}
        <div className="pt-4 border-t border-white/[0.07] space-y-2">
          <p className="text-xs font-medium text-[#CBD5E1]">Visible Relationship Layers</p>
          <div className="space-y-1">
            {EDGE_TYPES.map((edge) => {
              const active = enabledEdges.has(edge.id);
              return (
                <button
                  key={edge.id}
                  type="button"
                  onClick={() => toggleEdgeType(edge.id)}
                  aria-pressed={active}
                  className={`w-full flex items-center justify-between px-2.5 py-1.5 rounded-md text-xs transition-colors ${
                    active
                      ? 'bg-white/[0.07] text-white'
                      : 'text-[#7D8AA3] hover:text-[#CBD5E1] hover:bg-white/[0.03]'
                  }`}
                >
                  <span className="inline-flex items-center gap-2">
                    <span
                      className="w-2.5 h-0.5 rounded-full"
                      style={{ backgroundColor: active ? edge.stroke : '#475569' }}
                    />
                    {edge.label}
                  </span>
                  <span className="font-mono text-[11px] text-[#7D8AA3]">
                    {active ? 'On' : 'Off'}
                  </span>
                </button>
              );
            })}
          </div>
        </div>

        {/* Connected Entity Hubs (with Live Expansion) */}
        <div className="pt-4 border-t border-white/[0.07] space-y-2">
          <p className="text-xs font-medium text-[#CBD5E1]">
            Direct Metadata Hubs ({hubNodes.length})
          </p>
          <div className="space-y-1.5">
            {hubNodes.map((hub) => {
              const canExpand =
                (hub.type === 'author' && Boolean(hub.entityAsin)) ||
                (hub.type === 'series' && Boolean(hub.entityAsin)) ||
                hub.type === 'narrator';
              return (
                <div
                  key={hub.id}
                  className="p-2.5 rounded-lg bg-[#111624] border border-white/[0.07] space-y-1.5"
                >
                  <div className="flex items-start justify-between gap-2">
                    <button
                      type="button"
                      onClick={() => setActiveHubNode(hub)}
                      className="text-left min-w-0 flex-1"
                    >
                      <p className="text-xs font-medium text-[#EDF0F7] truncate hover:text-[#A5B4FC]">
                        {hub.label}
                      </p>
                      <p className="text-[11px] text-[#7D8AA3]">
                        {hub.sublabel} · {hub.metric}
                      </p>
                    </button>
                  </div>
                  <div className="flex items-center gap-2 pt-0.5">
                    {canExpand && (
                      <button
                        type="button"
                        disabled={expandingId === hub.id}
                        onClick={() => handleExpandHubLive(hub)}
                        className="inline-flex items-center gap-1 text-[11px] text-[#A5B4FC] hover:text-white disabled:opacity-50"
                      >
                        {expandingId === hub.id ? (
                          <Loader2 className="w-3 h-3 animate-spin" />
                        ) : (
                          <Expand className="w-3 h-3" />
                        )}
                        Expand live from LibexDB
                      </button>
                    )}
                    {hub.type === 'genre' && (
                      <button
                        type="button"
                        onClick={() => onExplorePreset({ genre: hub.label })}
                        className="text-[11px] text-[#A5B4FC] hover:text-white"
                      >
                        Filter in Explore
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        </div>

        {/* Connected Peer Books Accessible List */}
        <div className="pt-4 border-t border-white/[0.07] space-y-2">
          <p className="text-xs font-medium text-[#CBD5E1]">
            Connected Audiobooks ({peerBooks.length})
          </p>
          <div className="space-y-1">
            {peerBooks.map((node) => (
              <div
                key={node.id}
                className="flex items-center justify-between gap-2 px-2 py-1.5 rounded-md hover:bg-white/[0.04]"
              >
                <button
                  type="button"
                  onClick={() => handleNodeClick(node)}
                  className="text-xs text-[#CBD5E1] hover:text-white truncate text-left flex-1"
                >
                  {node.label}
                </button>
                {node.bookAsin && (
                  <button
                    type="button"
                    onClick={() => {
                      onChangeFocusAsin(node.bookAsin!);
                      handleNodeClick(node);
                    }}
                    aria-label={`Center graph on ${node.label}`}
                    className="text-[11px] text-[#818CF8] hover:text-[#C7D2FE] shrink-0"
                    title="Re-center graph"
                  >
                    Focus
                  </button>
                )}
              </div>
            ))}
          </div>
        </div>
      </aside>

      {/* Main Interactive SVG Graph Canvas (Shown first on mobile) */}
      <div className="flex-1 min-w-0 min-h-[420px] lg:min-h-0 lg:h-full relative bg-[#080B11] overflow-hidden flex flex-col order-1 lg:order-2">
        {/* Canvas Floating Top Strip */}
        <div className="flex flex-wrap items-center justify-between gap-2.5 sm:gap-4 px-4 sm:px-5 py-2.5 sm:py-3 border-b border-white/[0.07] bg-[#0B0F19]/90 backdrop-blur-md z-10">
          <div className="flex items-center gap-3 text-xs text-[#94A0B8] min-w-0">
            <Compass className="w-4 h-4 text-[#E5A93C] shrink-0" />
            <span className="truncate">
              Centered on <strong className="text-white font-medium">{focusBook.title}</strong>
              <span className="mx-1.5 text-[#525E75]" aria-hidden="true">
                ·
              </span>
              <span className="font-mono tabular-nums">
                {graph.nodes.length} nodes · {graph.edges.length} links
              </span>
            </span>
          </div>

          <div className="flex items-center gap-1.5 shrink-0">
            <button
              type="button"
              onClick={() => setZoom((z) => Math.max(0.65, Number((z - 0.15).toFixed(2))))}
              aria-label="Zoom out graph"
              className="p-1.5 rounded-md border border-white/[0.09] bg-[#111521] text-[#CBD5E1] hover:text-white"
            >
              <Minus className="w-3.5 h-3.5" />
            </button>
            <span className="px-2 font-mono tabular-nums text-[11px] text-[#8E9BB3]">
              {Math.round(zoom * 100)}%
            </span>
            <button
              type="button"
              onClick={() => setZoom((z) => Math.min(1.65, Number((z + 0.15).toFixed(2))))}
              aria-label="Zoom in graph"
              className="p-1.5 rounded-md border border-white/[0.09] bg-[#111521] text-[#CBD5E1] hover:text-white"
            >
              <Plus className="w-3.5 h-3.5" />
            </button>
            <button
              type="button"
              onClick={() => {
                setZoom(1);
                setPan({ x: 0, y: 0 });
              }}
              aria-label="Reset graph viewport"
              className="p-1.5 rounded-md border border-white/[0.09] bg-[#111521] text-[#CBD5E1] hover:text-white ml-1"
              title="Reset view"
            >
              <RotateCcw className="w-3.5 h-3.5" />
            </button>
          </div>
        </div>

        {/* Status Toast for Live Expansion */}
        {expandMessage && (
          <div className="absolute top-14 left-5 z-20 px-3.5 py-2 rounded-lg bg-[#13192B]/95 border border-[#6366F1]/40 text-xs text-[#E0E7FF] backdrop-blur-md">
            {expandMessage}
          </div>
        )}

        {/* Active Hub Action Card */}
        {activeHubNode && (
          <div className="absolute bottom-5 left-5 z-20 max-w-sm rounded-xl border border-white/[0.12] bg-[#101522]/92 backdrop-blur-xl p-4 space-y-2.5 shadow-2xl">
            <div className="flex items-start justify-between gap-3">
              <div>
                <p className="text-[11px] text-[#A5B4FC]">{activeHubNode.sublabel}</p>
                <h3 className="text-sm font-semibold text-white">{activeHubNode.label}</h3>
              </div>
              <button
                type="button"
                onClick={() => setActiveHubNode(null)}
                aria-label="Close entity card"
                className="text-xs text-[#7D8AA3] hover:text-white"
              >
                Close
              </button>
            </div>
            <div className="flex flex-wrap items-center gap-2 pt-1">
              {((activeHubNode.type === 'author' && activeHubNode.entityAsin) ||
                (activeHubNode.type === 'series' && activeHubNode.entityAsin) ||
                activeHubNode.type === 'narrator') && (
                <button
                  type="button"
                  onClick={() => handleExpandHubLive(activeHubNode)}
                  disabled={expandingId === activeHubNode.id}
                  className="px-3 py-1.5 rounded-lg bg-[#6366F1] hover:bg-[#5558E6] text-white text-xs font-medium inline-flex items-center gap-1.5"
                >
                  {expandingId === activeHubNode.id ? (
                    <Loader2 className="w-3 h-3 animate-spin" />
                  ) : (
                    <Maximize2 className="w-3 h-3" />
                  )}
                  Expand Live Titles
                </button>
              )}
              <button
                type="button"
                onClick={() => {
                  if (activeHubNode.type === 'narrator') {
                    onExplorePreset({ narrator: activeHubNode.label });
                  } else if (activeHubNode.type === 'genre') {
                    onExplorePreset({ genre: activeHubNode.label });
                  } else {
                    onExplorePreset({ query: activeHubNode.label });
                  }
                }}
                className="px-3 py-1.5 rounded-lg border border-white/[0.12] text-[#EDF0F7] hover:bg-white/[0.06] text-xs"
              >
                Open in Explore
              </button>
            </div>
          </div>
        )}

        {/* Interactive Pan/Zoom SVG Surface */}
        <div
          data-testid="relationship-graph-canvas"
          className="flex-1 w-full h-full cursor-grab active:cursor-grabbing relative"
          onMouseDown={(e) => {
            if ((e.target as HTMLElement).closest('g[data-node="true"]')) return;
            panDragRef.current = {
              startX: e.clientX,
              startY: e.clientY,
              origX: pan.x,
              origY: pan.y,
            };
          }}
          onMouseMove={(e) => {
            if (!panDragRef.current) return;
            setPan({
              x: panDragRef.current.origX + (e.clientX - panDragRef.current.startX),
              y: panDragRef.current.origY + (e.clientY - panDragRef.current.startY),
            });
          }}
          onMouseUp={() => {
            panDragRef.current = null;
          }}
          onMouseLeave={() => {
            panDragRef.current = null;
          }}
        >
          <svg
            viewBox="0 0 1040 680"
            className="w-full h-full select-none"
            role="img"
            aria-label={`Audiobook relationship graph centered on ${focusBook.title}`}
          >
            <defs>
              <pattern
                id="graph-grid"
                width="36"
                height="36"
                patternUnits="userSpaceOnUse"
              >
                <circle cx="1" cy="1" r="0.85" fill="rgba(148,163,184,0.12)" />
              </pattern>
            </defs>

            <rect width="1040" height="680" fill="url(#graph-grid)" />

            <g
              transform={`translate(${pan.x + 520 * (1 - zoom)}, ${
                pan.y + 340 * (1 - zoom)
              }) scale(${zoom})`}
            >
              {/* Concentric orbital guide rings */}
              <ellipse
                cx={520}
                cy={340}
                rx={215}
                ry={165}
                fill="none"
                stroke="rgba(255,255,255,0.04)"
                strokeDasharray="4 6"
              />
              <ellipse
                cx={520}
                cy={340}
                rx={410}
                ry={285}
                fill="none"
                stroke="rgba(255,255,255,0.035)"
                strokeDasharray="4 8"
              />

              {/* Edges */}
              {graph.edges.map((edge) => {
                const src = nodeMap.get(edge.source);
                const tgt = nodeMap.get(edge.target);
                if (!src || !tgt) return null;
                const edgeSpec = EDGE_TYPES.find((et) => et.id === edge.type);
                const dimmed =
                  highlightedIds !== null &&
                  (!highlightedIds.has(edge.source) || !highlightedIds.has(edge.target));
                return (
                  <line
                    key={edge.id}
                    x1={src.x}
                    y1={src.y}
                    x2={tgt.x}
                    y2={tgt.y}
                    stroke={edgeSpec?.stroke || '#64748B'}
                    strokeWidth={dimmed ? 1 : edge.weight}
                    strokeOpacity={dimmed ? 0.12 : 0.58}
                    strokeDasharray={edge.type === 'similar' ? '5 4' : undefined}
                  />
                );
              })}

              {/* Nodes */}
              {graph.nodes.map((node) => {
                const colors = nodeAccent(node.type, node.isFocus);
                const isSelected = Boolean(node.bookAsin && node.bookAsin === selectedAsin);
                const dimmed = highlightedIds !== null && !highlightedIds.has(node.id);
                const width = node.isFocus ? 186 : node.type === 'book' ? 156 : 140;
                const height = node.isFocus ? 58 : 44;
                const shortLabel =
                  node.label.length > (node.isFocus ? 24 : 20)
                    ? `${node.label.slice(0, node.isFocus ? 23 : 19)}…`
                    : node.label;

                return (
                  <g
                    key={node.id}
                    data-node="true"
                    transform={`translate(${node.x}, ${node.y})`}
                    opacity={dimmed ? 0.25 : 1}
                    className="cursor-pointer"
                    onMouseEnter={() => setHoveredNodeId(node.id)}
                    onMouseLeave={() => setHoveredNodeId(null)}
                    onClick={() => handleNodeClick(node)}
                    onDoubleClick={() => {
                      if (node.bookAsin) onChangeFocusAsin(node.bookAsin);
                    }}
                  >
                    <rect
                      x={-width / 2}
                      y={-height / 2}
                      width={width}
                      height={height}
                      rx={node.type === 'book' ? 10 : 22}
                      fill={colors.fill}
                      stroke={isSelected ? '#A5B4FC' : colors.stroke}
                      strokeWidth={node.isFocus || isSelected ? 2 : 1.2}
                    />
                    <text
                      x={0}
                      y={node.isFocus ? -5 : -3}
                      textAnchor="middle"
                      fill={colors.text}
                      fontSize={node.isFocus ? 12.5 : 11}
                      fontWeight={node.isFocus ? 600 : 500}
                      fontFamily="Plus Jakarta Sans, sans-serif"
                    >
                      {shortLabel}
                    </text>
                    <text
                      x={0}
                      y={node.isFocus ? 14 : 12}
                      textAnchor="middle"
                      fill="#94A0B8"
                      fontSize={9.5}
                      fontFamily="JetBrains Mono, monospace"
                    >
                      {node.sublabel
                        ? `${node.sublabel.slice(0, 18)}${node.metric ? ` · ${node.metric}` : ''}`
                        : node.metric || ''}
                    </text>
                  </g>
                );
              })}
            </g>
          </svg>

          {/* Quiet Interaction Legend */}
          <div className="absolute bottom-4 right-5 px-3 py-1.5 rounded-lg bg-[#0D111C]/85 border border-white/[0.08] text-[11px] text-[#8E9BB3]">
            Click node to inspect · Double-click book node to re-center · Drag background to pan
          </div>
        </div>
      </div>
    </div>
  );
}
