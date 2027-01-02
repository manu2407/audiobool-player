import type { Audiobook, UserCollection } from '../types/audiobook';

export interface HeroTheme {
  id: string;
  kicker: string;
  title: string;
  subtitle: string;
  image: string;
  exploreQuery: string;
  exploreGenre?: string;
  spotlightAsins: string[];
  dimensionSummary: string;
}

export const HERO_THEMES: HeroTheme[] = [
  {
    id: 'progression-fantasy',
    kicker: 'Featured Discovery Theme',
    title: 'The Architecture of Progression Fantasy',
    subtitle:
      'High-stakes cultivation systems, dungeon crawls, and iterative magic frameworks mapped across series, narrators, and Bayesian rating density.',
    image: '/src/assets/images/hero_progression_fantasy_1795360417949.jpg',
    exploreQuery: '',
    exploreGenre: 'Fantasy',
    spotlightAsins: ['B08V8B2CGV', 'B0753JV43L', 'B08W8DGK3X'],
    dimensionSummary: 'LitRPG · Cultivation · Unabridged Series',
  },
  {
    id: 'epic-worldbuilding',
    kicker: 'Editorial Spotlight',
    title: 'Epic World-Building & Political Intrigue',
    subtitle:
      'Forty-hour architectural sagas anchored by interlocking magic economies, multi-narrator ensembles, and multi-decade series lineages.',
    image: '/src/assets/images/hero_epic_worldbuilding_1795360416545.jpg',
    exploreQuery: 'Sanderson',
    exploreGenre: 'Epic',
    spotlightAsins: ['B003ZWFO7E', 'B002V0QR5Q', 'B0036NHZ10'],
    dimensionSummary: '35h+ Epics · Multi-Voice · High Consensus',
  },
  {
    id: 'orbital-scifi',
    kicker: 'Curated Dimension',
    title: 'Hard Science Fiction & Orbital Odysseys',
    subtitle:
      'First-contact engineering puzzles, von Neumann probes, and planetary epics celebrated for crisp solo narration and dense technical realism.',
    image: '/src/assets/images/hero_scifi_odyssey_1795360447540.jpg',
    exploreQuery: '',
    exploreGenre: 'Science Fiction',
    spotlightAsins: ['B08G9PRS1K', 'B01L082HJ2', 'B00B5H5B9I'],
    dimensionSummary: 'Space Opera · Hard Sci-Fi · Ray Porter & Tim Gerard Reynolds',
  },
];

export interface EditorialShelf {
  id: string;
  title: string;
  subtitle: string;
  bannerImage?: string;
  filter: (book: Audiobook) => boolean;
  explorePreset: { query?: string; genre?: string; narrator?: string };
}

export const EDITORIAL_SHELVES: EditorialShelf[] = [
  {
    id: 'progression-essentials',
    title: 'Progression Fantasy Essentials',
    subtitle: 'Foundational LitRPG, cultivation arcs, and dungeon epics with sustained series momentum.',
    filter: (b) => {
      const text = `${b.title} ${b.description} ${b.genres.map((g) => g.name).join(' ')}`.toLowerCase();
      return (
        text.includes('dungeon') ||
        text.includes('cradle') ||
        text.includes('unsouled') ||
        text.includes('soulsmith') ||
        text.includes('blackflame') ||
        text.includes('litrpg') ||
        text.includes('cultivation') ||
        text.includes('arcane') ||
        text.includes('mother of learning') ||
        text.includes('wandering inn')
      );
    },
    explorePreset: { query: 'Fantasy', genre: 'Fantasy' },
  },
  {
    id: 'transmigration-reincarnation',
    title: 'Transmigration, Time-Loops & Second Lives',
    subtitle: 'Portal worlds, temporal loops, and reincarnated protagonists rewriting destiny.',
    bannerImage: '/src/assets/images/collection_reincarnation_1795360420801.jpg',
    filter: (b) => {
      const text = `${b.title} ${b.description} ${b.summary}`.toLowerCase();
      return (
        text.includes('reincarnat') ||
        text.includes('time loop') ||
        text.includes('another world') ||
        text.includes('isekai') ||
        text.includes('he who fights') ||
        text.includes('beginning after') ||
        text.includes('beware of chicken') ||
        text.includes('mother of learning') ||
        text.includes('wandering inn')
      );
    },
    explorePreset: { query: 'world' },
  },
  {
    id: 'epic-worldbuilding',
    title: 'Monumental World-Building',
    subtitle: 'Long-form fantasy and speculative universes exceeding 20 hours of dense lore.',
    filter: (b) =>
      (b.lengthMinutes || 0) >= 1200 &&
      b.genres.some((g) => g.name.toLowerCase().includes('fantasy') || g.name.toLowerCase().includes('epic')),
    explorePreset: { genre: 'Fantasy' },
  },
  {
    id: 'narrator-driven',
    title: 'Narrator-Driven Discoveries',
    subtitle: 'Landmark vocal performances by Jeff Hays, Travis Baldree, Ray Porter, Steven Pacey, and Michael Kramer.',
    bannerImage: '/src/assets/images/collection_narrator_craft_1795360492382.jpg',
    filter: (b) =>
      b.narrators.some((n) =>
        ['Jeff Hays', 'Travis Baldree', 'Ray Porter', 'Steven Pacey', 'Michael Kramer', 'Tim Gerard Reynolds'].includes(
          n.name
        )
      ),
    explorePreset: { narrator: 'Travis Baldree' },
  },
];

export function buildDefaultCollections(catalog: Audiobook[]): UserCollection[] {
  const byTitleMatch = (terms: string[]) =>
    catalog
      .filter((b) =>
        terms.some((t) => b.title.toLowerCase().includes(t.toLowerCase()))
      )
      .map((b) => b.asin);

  return [
    {
      id: 'col-progression',
      name: 'Progression & Cultivation Canon',
      description:
        'Core progression fantasy milestones curated for power-system depth and voice performance.',
      asins: byTitleMatch(['Dungeon Crawler', 'Unsouled', 'Soulsmith', 'Blackflame', 'He Who Fights', 'Mother of Learning', 'Beware of Chicken']),
      createdAt: '2026-11-01T00:00:00Z',
      isEditorial: true,
      bannerImage: '/src/assets/images/hero_progression_fantasy_1795360417949.jpg',
    },
    {
      id: 'col-narrator-craft',
      name: 'Masterclass Voice Performances',
      description:
        'Audiobooks where narrator craft elevates ensemble dialogue, comedic timing, and tonal range.',
      asins: byTitleMatch(['Dungeon Crawler Carl', 'Project Hail Mary', 'The Blade Itself', 'Legends & Lattes', 'Red Rising', 'We Are Legion']),
      createdAt: '2026-11-04T00:00:00Z',
      isEditorial: true,
      bannerImage: '/src/assets/images/collection_narrator_craft_1795360492382.jpg',
    },
    {
      id: 'col-reincarnation',
      name: 'Second Lives & Portal Realms',
      description:
        'Stories centered on transmigration, recursion, and outsiders navigating alien magical orders.',
      asins: byTitleMatch(['He Who Fights', 'Beware of Chicken', 'The Beginning After', 'The Wandering Inn', 'Mother of Learning', 'Piranesi']),
      createdAt: '2026-11-08T00:00:00Z',
      isEditorial: true,
      bannerImage: '/src/assets/images/collection_reincarnation_1795360420801.jpg',
    },
    {
      id: 'col-watchlist',
      name: 'Research Watchlist',
      description:
        'Your personal saved shelf for titles under active metadata comparison and series tracking.',
      asins: byTitleMatch(['The Way of Kings', 'Project Hail Mary', 'The Name of the Wind', 'The Aspect of Essence']),
      createdAt: '2026-11-15T00:00:00Z',
      isEditorial: false,
    },
  ];
}

export interface ExploreMood {
  id: string;
  title: string;
  tagline: string;
  bannerImage: string;
  accent: string;
  match: (book: Audiobook) => boolean;
}

export const EXPLORE_MOODS: ExploreMood[] = [
  {
    id: 'progression-litrpg',
    title: 'Progression & LitRPG',
    tagline: 'Level-up magic, dungeon survival, and relentless character growth.',
    bannerImage: '/src/assets/images/hero_progression_fantasy_1795360417949.jpg',
    accent: '#E5A93C',
    match: (b) => {
      const t = `${b.title} ${b.description} ${b.genres.map((g) => g.name).join(' ')}`.toLowerCase();
      return (
        t.includes('dungeon') ||
        t.includes('cradle') ||
        t.includes('unsouled') ||
        t.includes('soulsmith') ||
        t.includes('blackflame') ||
        t.includes('litrpg') ||
        t.includes('cultivation') ||
        t.includes('arcane') ||
        t.includes('mother of learning') ||
        t.includes('wandering inn') ||
        t.includes('beginning after')
      );
    },
  },
  {
    id: 'epic-fantasy',
    title: 'Epic Worlds & Sagas',
    tagline: 'Sweeping kingdoms, intricate magic systems, and unforgettable journeys.',
    bannerImage: '/src/assets/images/hero_epic_worldbuilding_1795360416545.jpg',
    accent: '#818CF8',
    match: (b) =>
      b.genres.some((g) => {
        const n = g.name.toLowerCase();
        return n.includes('epic') || n.includes('fantasy');
      }) && (b.lengthMinutes || 0) >= 1100,
  },
  {
    id: 'scifi-space',
    title: 'Sci-Fi & Space Odysseys',
    tagline: 'First contact, clever survival engineering, and galactic empires.',
    bannerImage: '/src/assets/images/hero_scifi_odyssey_1795360447540.jpg',
    accent: '#38BDF8',
    match: (b) =>
      b.genres.some((g) => {
        const n = g.name.toLowerCase();
        return n.includes('science fiction') || n.includes('space opera') || n.includes('hard science');
      }) && !b.genres.some((g) => g.name.toLowerCase() === 'epic'),
  },
  {
    id: 'portal-reincarnation',
    title: 'Second Lives & Portals',
    tagline: 'Time loops, alternate realms, and outsiders rewriting the rules.',
    bannerImage: '/src/assets/images/collection_reincarnation_1795360420801.jpg',
    accent: '#A78BFA',
    match: (b) => {
      const t = `${b.title} ${b.description} ${b.summary}`.toLowerCase();
      return (
        t.includes('reincarnat') ||
        t.includes('time loop') ||
        t.includes('another world') ||
        t.includes('he who fights') ||
        t.includes('beware of chicken') ||
        t.includes('beginning after') ||
        t.includes('mother of learning') ||
        t.includes('wandering inn') ||
        t.includes('piranesi')
      );
    },
  },
  {
    id: 'masterclass-voices',
    title: 'Voice Masterpieces',
    tagline: 'Performances celebrated for extraordinary narration and vocal range.',
    bannerImage: '/src/assets/images/collection_narrator_craft_1795360492382.jpg',
    accent: '#F59E0B',
    match: (b) =>
      b.narrators.some((n) =>
        [
          'Jeff Hays',
          'Travis Baldree',
          'Ray Porter',
          'Steven Pacey',
          'Michael Kramer',
          'Kate Reading',
          'Tim Gerard Reynolds',
        ].includes(n.name)
      ),
  },
  {
    id: 'dark-gritty',
    title: 'Dark, Gritty & Sharp',
    tagline: 'Morally grey antiheroes, brutal stakes, and razor-sharp wit.',
    bannerImage: '/src/assets/images/hero_epic_worldbuilding_1795360416545.jpg',
    accent: '#F87171',
    match: (b) => {
      const t = `${b.title} ${b.description} ${b.genres.map((g) => g.name).join(' ')}`.toLowerCase();
      return (
        t.includes('abercrombie') ||
        t.includes('red rising') ||
        t.includes('golden son') ||
        t.includes('locke lamora') ||
        t.includes('dark humor') ||
        t.includes('thriller') ||
        t.includes('demon')
      );
    },
  },
];

