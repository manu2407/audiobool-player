import type { DiscoveryBook, DiscoveryPlugin } from "./types";

export const DEFAULT_PLUGINS: DiscoveryPlugin[] = [
  {
    id: "librivox",
    name: "LibriVox",
    description: "Free public-domain audiobooks read by volunteers worldwide",
    enabled: true,
  },
  {
    id: "archive_org",
    name: "Internet Archive",
    description: "Millions of free audio recordings, radio programs, and audiobooks",
    enabled: true,
  },
  {
    id: "gutendex",
    name: "Project Gutenberg",
    description: "Classic literature catalog and metadata via Gutendex",
    enabled: true,
  },
  {
    id: "open_library",
    name: "Open Library",
    description: "Millions of book covers, authors, and bibliographic records",
    enabled: false,
  },
];

export const FEATURED_CLASSICS: DiscoveryBook[] = [
  {
    source_id: "librivox",
    remote_id: "adventures_sherlock_holmes_1311_librivox",
    title: "The Adventures of Sherlock Holmes",
    author: "Sir Arthur Conan Doyle",
    description:
      "Twelve classic short stories featuring the world's most famous consulting detective, including 'A Scandal in Bohemia' and 'The Red-Headed League'.",
    cover_url: "https://archive.org/services/img/adventures_sherlock_holmes_1311_librivox",
    detail_url: "https://archive.org/details/adventures_sherlock_holmes_1311_librivox",
    stream_url: "https://archive.org/download/adventures_sherlock_holmes_1311_librivox/adventuresofshe_01_doyle_64kb.mp3",
    duration_label: "10h 42m",
  },
  {
    source_id: "librivox",
    remote_id: "pride_and_prejudice_librivox",
    title: "Pride and Prejudice",
    author: "Jane Austen",
    description:
      "A romantic clash of wits and manners between the spirited Elizabeth Bennet and the enigmatic Mr. Darcy in early 19th-century England.",
    cover_url: "https://archive.org/services/img/pride_and_prejudice_librivox",
    detail_url: "https://archive.org/details/pride_and_prejudice_librivox",
    stream_url: "https://archive.org/download/pride_and_prejudice_librivox/pride_prejudice_01_austen_64kb.mp3",
    duration_label: "11h 05m",
  },
  {
    source_id: "librivox",
    remote_id: "frankenstein_1011_librivox",
    title: "Frankenstein; or, The Modern Prometheus",
    author: "Mary Wollstonecraft Shelley",
    description:
      "The foundational masterpiece of science fiction and horror following Victor Frankenstein and the sentient creature he brings to life.",
    cover_url: "https://archive.org/services/img/frankenstein_1011_librivox",
    detail_url: "https://archive.org/details/frankenstein_1011_librivox",
    stream_url: "https://archive.org/download/frankenstein_1011_librivox/frankenstein_01_shelley_64kb.mp3",
    duration_label: "8h 35m",
  },
  {
    source_id: "librivox",
    remote_id: "alices_adventures_in_wonderland_librivox",
    title: "Alice's Adventures in Wonderland",
    author: "Lewis Carroll",
    description:
      "A young girl falls down a rabbit hole into a fantasy realm of anthropomorphic creatures, nonsensical poetry, and whimsical riddles.",
    cover_url: "https://archive.org/services/img/alices_adventures_in_wonderland_librivox",
    detail_url: "https://archive.org/details/alices_adventures_in_wonderland_librivox",
    stream_url: "https://archive.org/download/alices_adventures_in_wonderland_librivox/alices_adventures_in_wonderland_01_carroll_64kb.mp3",
    duration_label: "2h 44m",
  },
  {
    source_id: "librivox",
    remote_id: "timemachine_version2_librivox",
    title: "The Time Machine",
    author: "H. G. Wells",
    description:
      "An English inventor journeys to the year 802,701 AD to discover humanity divided into the gentle Eloi and the subterranean Morlocks.",
    cover_url: "https://archive.org/services/img/timemachine_version2_librivox",
    detail_url: "https://archive.org/details/timemachine_version2_librivox",
    stream_url: "https://archive.org/download/timemachine_version2_librivox/timemachine_01_wells_64kb.mp3",
    duration_label: "3h 48m",
  },
  {
    source_id: "librivox",
    remote_id: "count_monte_cristo_0711_librivox",
    title: "The Count of Monte Cristo",
    author: "Alexandre Dumas",
    description:
      "Falsely imprisoned sailor Edmond Dantès escapes, acquires a vast fortune, and sets out to exact calculated retribution upon his betrayers.",
    cover_url: "https://archive.org/services/img/count_monte_cristo_0711_librivox",
    detail_url: "https://archive.org/details/count_monte_cristo_0711_librivox",
    stream_url: "https://archive.org/download/count_monte_cristo_0711_librivox/count_of_monte_cristo_001_dumas_64kb.mp3",
    duration_label: "54h 12m",
  },
];

function sanitizeQuery(q: string): string {
  return q
    .replace(/[^\w\s\-']/g, " ")
    .trim()
    .replace(/\s+/g, " ");
}

export async function searchLibriVox(query: string, limit = 20): Promise<DiscoveryBook[]> {
  const clean = sanitizeQuery(query);
  if (!clean) return FEATURED_CLASSICS;

  const url =
    `https://archive.org/advancedsearch.php?` +
    new URLSearchParams({
      q: `collection:librivoxaudio AND (title:(${clean}) OR creator:(${clean}))`,
      "fl[]": "identifier,title,creator,description,downloads",
      rows: String(Math.min(50, limit)),
      page: "1",
      output: "json",
    });

  const res = await fetch(url, { signal: AbortSignal.timeout(10000) });
  if (!res.ok) throw new Error(`LibriVox search failed (${res.status})`);
  const data = await res.json();
  const docs = data?.response?.docs ?? [];

  return docs
    .filter((d: any) => d.identifier && d.title)
    .map((d: any) => ({
      source_id: "librivox" as const,
      remote_id: d.identifier,
      title: Array.isArray(d.title) ? d.title[0] : String(d.title),
      author: Array.isArray(d.creator) ? d.creator[0] : (d.creator ?? "LibriVox Volunteer"),
      description: Array.isArray(d.description) ? d.description[0] : (d.description ?? ""),
      cover_url: `https://archive.org/services/img/${d.identifier}`,
      detail_url: `https://archive.org/details/${d.identifier}`,
    }));
}

export async function searchArchiveAudio(query: string, limit = 20): Promise<DiscoveryBook[]> {
  const clean = sanitizeQuery(query);
  if (!clean) return [];

  const url =
    `https://archive.org/advancedsearch.php?` +
    new URLSearchParams({
      q: `mediatype:audio AND (title:(${clean}) OR creator:(${clean}))`,
      "fl[]": "identifier,title,creator,description,downloads",
      rows: String(Math.min(50, limit)),
      page: "1",
      output: "json",
    });

  const res = await fetch(url, { signal: AbortSignal.timeout(10000) });
  if (!res.ok) throw new Error(`Archive search failed (${res.status})`);
  const data = await res.json();
  const docs = data?.response?.docs ?? [];

  return docs
    .filter((d: any) => d.identifier && d.title)
    .map((d: any) => ({
      source_id: "archive_org" as const,
      remote_id: d.identifier,
      title: Array.isArray(d.title) ? d.title[0] : String(d.title),
      author: Array.isArray(d.creator) ? d.creator[0] : (d.creator ?? "Internet Archive"),
      description: Array.isArray(d.description) ? d.description[0] : (d.description ?? ""),
      cover_url: `https://archive.org/services/img/${d.identifier}`,
      detail_url: `https://archive.org/details/${d.identifier}`,
    }));
}

export async function searchGutendex(query: string): Promise<DiscoveryBook[]> {
  const clean = sanitizeQuery(query);
  if (!clean) return [];

  const url = `https://gutendex.com/books/?search=${encodeURIComponent(clean)}`;
  const res = await fetch(url, { signal: AbortSignal.timeout(10000) });
  if (!res.ok) throw new Error(`Gutendex search failed (${res.status})`);
  const data = await res.json();
  const results = data?.results ?? [];

  return results.slice(0, 25).map((b: any) => {
    const author = b.authors?.[0]?.name ? b.authors[0].name.replace(/,\s*/g, " ") : "Unknown";
    const coverUrl = b.formats?.["image/jpeg"] ?? null;
    return {
      source_id: "gutendex" as const,
      remote_id: String(b.id),
      title: b.title ?? "Untitled",
      author,
      description: b.subjects?.slice(0, 3).join(" · ") || "Project Gutenberg Classic",
      cover_url: coverUrl,
      detail_url: `https://www.gutenberg.org/ebooks/${b.id}`,
    };
  });
}

export async function searchOpenLibrary(query: string): Promise<DiscoveryBook[]> {
  const clean = sanitizeQuery(query);
  if (!clean) return [];

  const url = `https://openlibrary.org/search.json?q=${encodeURIComponent(clean)}&limit=25`;
  const res = await fetch(url, { signal: AbortSignal.timeout(10000) });
  if (!res.ok) throw new Error(`Open Library search failed (${res.status})`);
  const data = await res.json();
  const docs = data?.docs ?? [];

  return docs.slice(0, 25).map((d: any) => {
    const coverUrl = d.cover_i ? `https://covers.openlibrary.org/b/id/${d.cover_i}-M.jpg` : null;
    return {
      source_id: "open_library" as const,
      remote_id: d.key ?? String(d.cover_i || Math.random()),
      title: d.title ?? "Untitled",
      author: d.author_name?.[0] ?? "Unknown Author",
      description: d.first_sentence?.[0] || d.subject?.slice(0, 3).join(" · ") || "Open Library metadata",
      cover_url: coverUrl,
      detail_url: d.key ? `https://openlibrary.org${d.key}` : "https://openlibrary.org",
    };
  });
}

export async function resolveStreamUrl(remoteId: string): Promise<string | null> {
  const featured = FEATURED_CLASSICS.find((f) => f.remote_id === remoteId);
  if (featured?.stream_url) return featured.stream_url;

  try {
    const res = await fetch(`https://archive.org/metadata/${remoteId}/files`, {
      signal: AbortSignal.timeout(8000),
    });
    if (!res.ok) return null;
    const data = await res.json();
    const files: Array<{ name: string; format?: string }> = data?.result ?? [];

    const audioFile =
      files.find((f) => f.name.endsWith("64kb.mp3")) ||
      files.find((f) => f.name.endsWith(".mp3") && !f.name.includes("_sample")) ||
      files.find((f) => f.name.endsWith(".m4b"));

    if (audioFile) {
      return `https://archive.org/download/${remoteId}/${encodeURIComponent(audioFile.name)}`;
    }
  } catch {
    // Return null on network error
  }
  return null;
}
