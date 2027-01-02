export type DestinationId =
  | 'discover'
  | 'explore'
  | 'library'
  | 'downloads'
  | 'collections'
  | 'rankings'
  | 'relationships'
  | 'catalogue'
  | 'info'
  | 'app';

export interface AuthorRef {
  asin: string | null;
  name: string;
}

export interface NarratorRef {
  name: string;
}

export interface GenreRef {
  asin: string | null;
  name: string;
  betterType: 'genre' | 'tag' | string;
}

export interface SeriesRef {
  asin: string | null;
  name: string;
  position: string | null;
}

export interface Audiobook {
  asin: string;
  title: string;
  subtitle: string | null;
  description: string;
  summary: string;
  region: string;
  regions: string[];
  publisher: string | null;
  isbn: string | null;
  language: string;
  rating: number | null;
  numRatings: number;
  numReviews: number;
  bookFormat: string;
  releaseDate: string | null;
  explicit: boolean;
  hasPdf: boolean;
  whisperSync: boolean;
  isVvab: boolean;
  imageUrl: string | null;
  lengthMinutes: number | null;
  link: string | null;
  contentType: string;
  plans: string[];
  authors: AuthorRef[];
  narrators: NarratorRef[];
  genres: GenreRef[];
  series: SeriesRef[];
}

export interface ChapterItem {
  title: string;
  lengthMs: number;
  startOffsetMs: number;
}

export interface LibexStats {
  books: number;
  distinctBookAsins: number;
  authors: number;
  narrators: number;
  series: number;
  booksWithChapters: number;
}

export type DurationBucket = 'all' | 'short' | 'medium' | 'long' | 'epic';

export type ExploreSortOption =
  | 'relevance'
  | 'bayesian'
  | 'popular'
  | 'rating'
  | 'longest'
  | 'newest'
  | 'title';

export interface ExploreFilters {
  query: string;
  genres: string[];
  minRating: number;
  duration: DurationBucket;
  narrator: string;
  language: string;
  region: string;
  whisperSyncOnly: boolean;
  hasPdfOnly: boolean;
  sortBy: ExploreSortOption;
}

export type RankingDimension =
  | 'quality_adjusted'
  | 'highest_rated'
  | 'most_popular'
  | 'most_reviewed'
  | 'longest'
  | 'newest'
  | 'narrators'
  | 'series';

export interface RankedBookEntry {
  book: Audiobook;
  rank: number;
  bayesianScore: number;
  rawRank: number;
  rankDelta: number;
}

export interface NarratorRankingEntry {
  name: string;
  bookCount: number;
  totalRatings: number;
  avgRating: number;
  bayesianScore: number;
  totalMinutes: number;
  topBooks: Audiobook[];
}

export interface SeriesRankingEntry {
  key: string;
  asin: string | null;
  name: string;
  bookCount: number;
  totalRatings: number;
  avgRating: number;
  bayesianScore: number;
  totalMinutes: number;
  books: Audiobook[];
}

export type GraphNodeType = 'book' | 'author' | 'series' | 'narrator' | 'genre';

export type GraphEdgeType = 'author' | 'series' | 'narrator' | 'genre' | 'similar';

export interface GraphNode {
  id: string;
  type: GraphNodeType;
  label: string;
  sublabel?: string;
  x: number;
  y: number;
  isFocus?: boolean;
  bookAsin?: string;
  entityAsin?: string | null;
  metric?: string;
}

export interface GraphEdge {
  id: string;
  source: string;
  target: string;
  type: GraphEdgeType;
  label: string;
  weight: number;
}

export interface RelationshipGraphData {
  nodes: GraphNode[];
  edges: GraphEdge[];
}

export interface UserCollection {
  id: string;
  name: string;
  description: string;
  asins: string[];
  createdAt: string;
  isEditorial?: boolean;
  bannerImage?: string;
  themeQuery?: string;
}

export interface RecentQuery {
  id: string;
  label: string;
  query: string;
  genre?: string;
  timestamp: string;
}
