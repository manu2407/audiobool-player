import test from 'node:test';
import assert from 'node:assert/strict';
import type { Audiobook } from '../types/audiobook';
import {
  aggregateNarratorRankings,
  aggregateSeriesRankings,
  computeBayesianScore,
  DEFAULT_EXPLORE_FILTERS,
  filterBooks,
  rankBooks,
} from './rankings';

function makeBook(overrides: Partial<Audiobook>): Audiobook {
  return {
    asin: 'B000000001',
    title: 'Sample Title',
    subtitle: null,
    description: 'Epic fantasy adventure',
    summary: 'Epic fantasy adventure',
    region: 'us',
    regions: ['us'],
    publisher: 'Audible Studios',
    isbn: null,
    language: 'english',
    rating: 4.7,
    numRatings: 10000,
    numReviews: 500,
    bookFormat: 'unabridged',
    releaseDate: '2024-01-10T00:00:00Z',
    explicit: false,
    hasPdf: false,
    whisperSync: true,
    isVvab: false,
    imageUrl: null,
    lengthMinutes: 900,
    link: null,
    contentType: 'Product',
    plans: [],
    authors: [{ asin: 'A1', name: 'Author One' }],
    narrators: [{ name: 'Travis Baldree' }],
    genres: [{ asin: 'G1', name: 'Fantasy', betterType: 'genre' }],
    series: [{ asin: 'S1', name: 'Cradle', position: '1' }],
    ...overrides,
  };
}

test('Bayesian quality score prevents 12-review 4.9★ book from outranking 20,000-review 4.7★ book', () => {
  const highVolume = computeBayesianScore(4.7, 20000, 4.45, 1500);
  const lowVolume = computeBayesianScore(4.9, 12, 4.45, 1500);

  assert.ok(highVolume > lowVolume, `Expected ${highVolume} > ${lowVolume}`);
  assert.ok(highVolume > 4.65);
  assert.ok(lowVolume < 4.5);
});

test('rankBooks differentiates quality_adjusted vs highest_rated and computes rankDelta', () => {
  const books = [
    makeBook({ asin: 'LOW', title: 'Niche Gem', rating: 4.92, numRatings: 12 }),
    makeBook({ asin: 'HIGH', title: 'Proven Classic', rating: 4.82, numRatings: 45000 }),
    makeBook({ asin: 'MID', title: 'Solid Hit', rating: 4.6, numRatings: 8000 }),
  ];

  const qualityRanked = rankBooks(books, 'quality_adjusted', 1500);
  assert.equal(qualityRanked[0].book.asin, 'HIGH');
  assert.equal(qualityRanked[0].rank, 1);
  assert.equal(qualityRanked[0].rawRank, 2);
  assert.equal(qualityRanked[0].rankDelta, 1);

  const rawRanked = rankBooks(books, 'highest_rated', 1500);
  assert.equal(rawRanked[0].book.asin, 'LOW');
});

test('rankBooks handles longest and newest dimensions accurately', () => {
  const books = [
    makeBook({ asin: 'SHORT_NEW', lengthMinutes: 420, releaseDate: '2026-06-01T00:00:00Z' }),
    makeBook({ asin: 'LONG_OLD', lengthMinutes: 3100, releaseDate: '2018-01-01T00:00:00Z' }),
  ];

  assert.equal(rankBooks(books, 'longest')[0].book.asin, 'LONG_OLD');
  assert.equal(rankBooks(books, 'newest')[0].book.asin, 'SHORT_NEW');
});

test('filterBooks combines query, genre, duration, minRating, and flags', () => {
  const books = [
    makeBook({
      asin: 'B1',
      title: 'Dungeon Crawler Carl',
      rating: 4.84,
      lengthMinutes: 811,
      whisperSync: true,
      genres: [{ asin: 'G1', name: 'Science Fiction & Fantasy', betterType: 'genre' }],
    }),
    makeBook({
      asin: 'B2',
      title: 'The Way of Kings',
      rating: 4.81,
      lengthMinutes: 2730,
      whisperSync: false,
      genres: [{ asin: 'G2', name: 'Epic Fantasy', betterType: 'genre' }],
    }),
  ];

  const epics = filterBooks(books, { ...DEFAULT_EXPLORE_FILTERS, duration: 'epic' });
  assert.equal(epics.length, 1);
  assert.equal(epics[0].asin, 'B2');

  const synced = filterBooks(books, {
    ...DEFAULT_EXPLORE_FILTERS,
    query: 'carl',
    whisperSyncOnly: true,
  });
  assert.equal(synced.length, 1);
  assert.equal(synced[0].asin, 'B1');
});

test('aggregateNarratorRankings and aggregateSeriesRankings aggregate counts and totals', () => {
  const books = [
    makeBook({
      asin: 'B1',
      numRatings: 10000,
      rating: 4.8,
      lengthMinutes: 600,
      narrators: [{ name: 'Jeff Hays' }],
      series: [{ asin: 'S1', name: 'Dungeon Crawler Carl', position: '1' }],
    }),
    makeBook({
      asin: 'B2',
      numRatings: 15000,
      rating: 4.9,
      lengthMinutes: 700,
      narrators: [{ name: 'Jeff Hays' }],
      series: [{ asin: 'S1', name: 'Dungeon Crawler Carl', position: '2' }],
    }),
  ];

  const narrators = aggregateNarratorRankings(books);
  assert.equal(narrators.length, 1);
  assert.equal(narrators[0].name, 'Jeff Hays');
  assert.equal(narrators[0].bookCount, 2);
  assert.equal(narrators[0].totalRatings, 25000);
  assert.equal(narrators[0].totalMinutes, 1300);

  const series = aggregateSeriesRankings(books);
  assert.equal(series.length, 1);
  assert.equal(series[0].name, 'Dungeon Crawler Carl');
  assert.equal(series[0].books[0].asin, 'B1');
  assert.equal(series[0].books[1].asin, 'B2');
});
