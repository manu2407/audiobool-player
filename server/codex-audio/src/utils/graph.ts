import type {
  Audiobook,
  GraphEdge,
  GraphEdgeType,
  GraphNode,
  RelationshipGraphData,
} from '../types/audiobook';

export interface BookSimilarityResult {
  book: Audiobook;
  score: number;
  reasons: string[];
}

export function computeBookSimilarity(a: Audiobook, b: Audiobook): { score: number; reasons: string[] } {
  if (a.asin === b.asin) return { score: 0, reasons: [] };

  let score = 0;
  const reasons: string[] = [];

  const aSeries = new Set(a.series.map((s) => s.name.toLowerCase()));
  const sharedSeries = b.series.filter((s) => aSeries.has(s.name.toLowerCase()));
  if (sharedSeries.length > 0) {
    score += 45;
    reasons.push(`Same series: ${sharedSeries[0].name}`);
  }

  const aAuthors = new Set(a.authors.map((au) => au.name.toLowerCase()));
  const sharedAuthors = b.authors.filter((au) => aAuthors.has(au.name.toLowerCase()));
  if (sharedAuthors.length > 0) {
    score += 30;
    reasons.push(`Same author: ${sharedAuthors[0].name}`);
  }

  const aNarrators = new Set(a.narrators.map((n) => n.name.toLowerCase()));
  const sharedNarrators = b.narrators.filter((n) => aNarrators.has(n.name.toLowerCase()));
  if (sharedNarrators.length > 0) {
    score += 24;
    reasons.push(`Narrated by ${sharedNarrators[0].name}`);
  }

  const aGenres = new Set(a.genres.map((g) => g.name.toLowerCase()));
  const bGenres = new Set(b.genres.map((g) => g.name.toLowerCase()));
  const sharedGenres = b.genres.filter((g) => aGenres.has(g.name.toLowerCase()));
  const unionSize = new Set([...aGenres, ...bGenres]).size;
  if (sharedGenres.length > 0 && unionSize > 0) {
    const jaccard = sharedGenres.length / unionSize;
    score += Math.round(jaccard * 30);
    reasons.push(`Shared tags: ${sharedGenres.slice(0, 2).map((g) => g.name).join(', ')}`);
  }

  return { score, reasons };
}

export function findSimilarBooks(
  focusBook: Audiobook,
  catalog: Audiobook[],
  limit = 6
): BookSimilarityResult[] {
  return catalog
    .filter((candidate) => candidate.asin !== focusBook.asin)
    .map((book) => {
      const { score, reasons } = computeBookSimilarity(focusBook, book);
      return { book, score, reasons };
    })
    .filter((item) => item.score > 0)
    .sort((a, b) => b.score - a.score || b.book.numRatings - a.book.numRatings)
    .slice(0, limit);
}

/**
 * Deterministic radial-layered graph layout around the focus audiobook:
 * - Center (500, 340): Focus Audiobook
 * - Inner Ring (r ≈ 185): Direct Metadata Hubs (Authors, Series, Narrators, Primary Genres)
 * - Outer Ring (r ≈ 335): Connected Peer Audiobooks (linked through hubs or direct similarity)
 */
export function buildRelationshipGraph(
  focusBook: Audiobook,
  catalog: Audiobook[],
  enabledEdges: Set<GraphEdgeType>,
  maxPeerBooks = 10
): RelationshipGraphData {
  const cx = 520;
  const cy = 340;
  const nodesMap = new Map<string, GraphNode>();
  const edgesMap = new Map<string, GraphEdge>();

  const focusId = `book:${focusBook.asin}`;
  nodesMap.set(focusId, {
    id: focusId,
    type: 'book',
    label: focusBook.title,
    sublabel: focusBook.authors[0]?.name || 'Audiobook',
    x: cx,
    y: cy,
    isFocus: true,
    bookAsin: focusBook.asin,
    metric: focusBook.rating ? `${focusBook.rating.toFixed(2)}★` : undefined,
  });

  interface HubSpec {
    id: string;
    type: 'author' | 'series' | 'narrator' | 'genre';
    label: string;
    sublabel: string;
    entityAsin?: string | null;
    edgeType: GraphEdgeType;
    matchingBooks: Audiobook[];
  }

  const hubs: HubSpec[] = [];

  if (enabledEdges.has('author')) {
    for (const author of focusBook.authors.slice(0, 2)) {
      const matches = catalog.filter(
        (b) =>
          b.asin !== focusBook.asin &&
          b.authors.some((a) => a.name.toLowerCase() === author.name.toLowerCase())
      );
      hubs.push({
        id: `author:${author.name.toLowerCase()}`,
        type: 'author',
        label: author.name,
        sublabel: 'Author',
        entityAsin: author.asin,
        edgeType: 'author',
        matchingBooks: matches,
      });
    }
  }

  if (enabledEdges.has('series')) {
    for (const ser of focusBook.series.slice(0, 2)) {
      const matches = catalog.filter(
        (b) =>
          b.asin !== focusBook.asin &&
          b.series.some((s) => s.name.toLowerCase() === ser.name.toLowerCase())
      );
      hubs.push({
        id: `series:${ser.name.toLowerCase()}`,
        type: 'series',
        label: ser.name,
        sublabel: ser.position ? `Series · #${ser.position}` : 'Series',
        entityAsin: ser.asin,
        edgeType: 'series',
        matchingBooks: matches,
      });
    }
  }

  if (enabledEdges.has('narrator')) {
    for (const narr of focusBook.narrators.slice(0, 2)) {
      const matches = catalog.filter(
        (b) =>
          b.asin !== focusBook.asin &&
          b.narrators.some((n) => n.name.toLowerCase() === narr.name.toLowerCase())
      );
      hubs.push({
        id: `narrator:${narr.name.toLowerCase()}`,
        type: 'narrator',
        label: narr.name,
        sublabel: 'Narrator',
        edgeType: 'narrator',
        matchingBooks: matches,
      });
    }
  }

  if (enabledEdges.has('genre')) {
    const pickedGenres = focusBook.genres.slice(0, 2);
    for (const genre of pickedGenres) {
      const matches = catalog.filter(
        (b) =>
          b.asin !== focusBook.asin &&
          b.genres.some((g) => g.name.toLowerCase() === genre.name.toLowerCase())
      );
      hubs.push({
        id: `genre:${genre.name.toLowerCase()}`,
        type: 'genre',
        label: genre.name,
        sublabel: 'Genre / Theme',
        entityAsin: genre.asin,
        edgeType: 'genre',
        matchingBooks: matches,
      });
    }
  }

  // Place inner hubs evenly around focus node
  const hubCount = Math.max(1, hubs.length);
  const innerRadiusX = 215;
  const innerRadiusY = 165;
  const hubAngles = new Map<string, number>();

  hubs.forEach((hub, index) => {
    const angle = -Math.PI / 2 + (index * 2 * Math.PI) / hubCount;
    hubAngles.set(hub.id, angle);
    const x = Math.round(cx + Math.cos(angle) * innerRadiusX);
    const y = Math.round(cy + Math.sin(angle) * innerRadiusY);

    nodesMap.set(hub.id, {
      id: hub.id,
      type: hub.type,
      label: hub.label,
      sublabel: hub.sublabel,
      x,
      y,
      entityAsin: hub.entityAsin,
      metric: `${hub.matchingBooks.length + 1} titles`,
    });

    const edgeId = `${focusId}->${hub.id}`;
    edgesMap.set(edgeId, {
      id: edgeId,
      source: focusId,
      target: hub.id,
      type: hub.edgeType,
      label: hub.edgeType,
      weight: 2,
    });
  });

  // Collect peer books linked via hubs or direct similarity
  const peerCandidates = new Map<
    string,
    { book: Audiobook; hubIds: Array<{ hubId: string; type: GraphEdgeType }>; simScore: number }
  >();

  for (const hub of hubs) {
    const topMatches = [...hub.matchingBooks]
      .sort((a, b) => b.numRatings - a.numRatings)
      .slice(0, 4);
    for (const book of topMatches) {
      const existing = peerCandidates.get(book.asin) || {
        book,
        hubIds: [],
        simScore: computeBookSimilarity(focusBook, book).score,
      };
      existing.hubIds.push({ hubId: hub.id, type: hub.edgeType });
      peerCandidates.set(book.asin, existing);
    }
  }

  if (enabledEdges.has('similar')) {
    const similar = findSimilarBooks(focusBook, catalog, 5);
    for (const item of similar) {
      const existing = peerCandidates.get(item.book.asin) || {
        book: item.book,
        hubIds: [],
        simScore: item.score,
      };
      peerCandidates.set(item.book.asin, existing);
    }
  }

  const selectedPeers = Array.from(peerCandidates.values())
    .sort((a, b) => b.hubIds.length - a.hubIds.length || b.simScore - a.simScore)
    .slice(0, maxPeerBooks);

  // Place outer peer books evenly on outer ellipse, sorted by preferred hub angle for minimal crossing
  const peersWithPreferredAngle = selectedPeers.map((peer, idx) => {
    if (peer.hubIds.length > 0) {
      const avgAngle =
        peer.hubIds.reduce((sum, h) => sum + (hubAngles.get(h.hubId) || 0), 0) /
        peer.hubIds.length;
      return { peer, preferredAngle: avgAngle };
    }
    return { peer, preferredAngle: (idx / Math.max(1, selectedPeers.length)) * 2 * Math.PI };
  });

  peersWithPreferredAngle.sort((a, b) => a.preferredAngle - b.preferredAngle);

  const outerRadiusX = 410;
  const outerRadiusY = 285;
  const peerTotal = Math.max(1, peersWithPreferredAngle.length);

  peersWithPreferredAngle.forEach(({ peer }, idx) => {
    const angle = -Math.PI / 2 + (idx * 2 * Math.PI) / peerTotal + 0.14;
    const x = Math.round(cx + Math.cos(angle) * outerRadiusX);
    const y = Math.round(cy + Math.sin(angle) * outerRadiusY);
    const bookNodeId = `book:${peer.book.asin}`;

    nodesMap.set(bookNodeId, {
      id: bookNodeId,
      type: 'book',
      label: peer.book.title,
      sublabel: peer.book.authors[0]?.name || 'Audiobook',
      x,
      y,
      bookAsin: peer.book.asin,
      metric: peer.book.rating ? `${peer.book.rating.toFixed(2)}★` : undefined,
    });

    for (const link of peer.hubIds) {
      const edgeId = `${link.hubId}->${bookNodeId}`;
      edgesMap.set(edgeId, {
        id: edgeId,
        source: link.hubId,
        target: bookNodeId,
        type: link.type,
        label: link.type,
        weight: 1.5,
      });
    }

    if (enabledEdges.has('similar') && peer.hubIds.length === 0) {
      const edgeId = `${focusId}->${bookNodeId}`;
      edgesMap.set(edgeId, {
        id: edgeId,
        source: focusId,
        target: bookNodeId,
        type: 'similar',
        label: 'similar',
        weight: 1,
      });
    }
  });

  return {
    nodes: Array.from(nodesMap.values()),
    edges: Array.from(edgesMap.values()),
  };
}
