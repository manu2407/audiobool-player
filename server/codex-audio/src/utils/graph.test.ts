import test from 'node:test';
import assert from 'node:assert/strict';
import type { Audiobook, GraphEdgeType } from '../types/audiobook';
import { buildRelationshipGraph, computeBookSimilarity, findSimilarBooks } from './graph';

function makeBook(overrides: Partial<Audiobook>): Audiobook {
  return {
    asin: 'B1',
    title: 'Book One',
    subtitle: null,
    description: '',
    summary: '',
    region: 'us',
    regions: ['us'],
    publisher: null,
    isbn: null,
    language: 'english',
    rating: 4.8,
    numRatings: 5000,
    numReviews: 300,
    bookFormat: 'unabridged',
    releaseDate: '2023-01-01T00:00:00Z',
    explicit: false,
    hasPdf: false,
    whisperSync: true,
    isVvab: false,
    imageUrl: null,
    lengthMinutes: 800,
    link: null,
    contentType: 'Product',
    plans: [],
    authors: [{ asin: 'A1', name: 'Will Wight' }],
    narrators: [{ name: 'Travis Baldree' }],
    genres: [
      { asin: 'G1', name: 'Fantasy', betterType: 'genre' },
      { asin: 'G2', name: 'Progression', betterType: 'tag' },
    ],
    series: [{ asin: 'S1', name: 'Cradle', position: '1' }],
    ...overrides,
  };
}

test('computeBookSimilarity scores series + author + narrator overlap highest', () => {
  const b1 = makeBook({ asin: 'B1', title: 'Unsouled' });
  const b2 = makeBook({
    asin: 'B2',
    title: 'Soulsmith',
    series: [{ asin: 'S1', name: 'Cradle', position: '2' }],
  });
  const b3 = makeBook({
    asin: 'B3',
    title: 'Beware of Chicken',
    authors: [{ asin: 'A2', name: 'Casualfarmer' }],
    series: [{ asin: 'S2', name: 'Beware of Chicken', position: '1' }],
  });

  const simSameSeries = computeBookSimilarity(b1, b2);
  const simSameNarrator = computeBookSimilarity(b1, b3);

  assert.ok(simSameSeries.score > simSameNarrator.score);
  assert.ok(simSameNarrator.reasons.some((r) => r.includes('Travis Baldree')));
});

test('findSimilarBooks excludes focus book and sorts descending by similarity', () => {
  const b1 = makeBook({ asin: 'B1', title: 'Unsouled' });
  const b2 = makeBook({ asin: 'B2', title: 'Soulsmith' });
  const b3 = makeBook({
    asin: 'B3',
    title: 'Unrelated Mystery',
    authors: [{ asin: 'A9', name: 'Other Author' }],
    narrators: [{ name: 'Other Voice' }],
    genres: [{ asin: 'G9', name: 'Mystery', betterType: 'genre' }],
    series: [],
  });

  const similar = findSimilarBooks(b1, [b1, b2, b3], 5);
  assert.equal(similar.length, 1);
  assert.equal(similar[0].book.asin, 'B2');
});

test('buildRelationshipGraph creates deduplicated nodes and respects enabled edge filters', () => {
  const b1 = makeBook({ asin: 'B1', title: 'Unsouled' });
  const b2 = makeBook({ asin: 'B2', title: 'Soulsmith' });
  const b3 = makeBook({
    asin: 'B3',
    title: 'Beware of Chicken',
    authors: [{ asin: 'A2', name: 'Casualfarmer' }],
    series: [{ asin: 'S2', name: 'Beware of Chicken', position: '1' }],
  });

  const allTypes = new Set<GraphEdgeType>(['author', 'series', 'narrator', 'genre', 'similar']);
  const graph = buildRelationshipGraph(b1, [b1, b2, b3], allTypes, 8);

  const focusNode = graph.nodes.find((n) => n.isFocus);
  assert.ok(focusNode);
  assert.equal(focusNode.bookAsin, 'B1');

  // Verify narrator hub connects both B1 and B3
  const narratorHub = graph.nodes.find((n) => n.type === 'narrator' && n.label === 'Travis Baldree');
  assert.ok(narratorHub);
  assert.ok(graph.edges.some((e) => e.source === narratorHub.id && e.target === 'book:B3'));

  // Verify toggling off 'narrator' removes narrator nodes and edges
  const withoutNarrator = buildRelationshipGraph(
    b1,
    [b1, b2, b3],
    new Set<GraphEdgeType>(['series']),
    8
  );
  assert.equal(withoutNarrator.nodes.filter((n) => n.type === 'narrator').length, 0);
  assert.ok(withoutNarrator.nodes.some((n) => n.type === 'series'));
});
