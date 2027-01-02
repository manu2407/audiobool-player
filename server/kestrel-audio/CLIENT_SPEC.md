# Kestrel Client Architecture & Integration Specification

> **Version**: 1.0  
> **Target Audience**: Mobile App Developers (Android/iOS/Flutter), Web Frontend Authors, Embedded Audio Engineers  
> **Core Principle**: Pure Stateless Server + Client-Owned Playback & State Doctrine  

---

## 1. Executive Architecture: The Stateless Server Doctrine

Unlike traditional monolithic media servers (such as Plex or Audiobookshelf) which maintain database rows for every user session, progress timestamp, playback history, and listening device, **Kestrel operates on a pure stateless, client-driven philosophy**:

```mermaid
flowchart TD
    subgraph Client ["Client Device (Phone / Tablet / Web)"]
        UI["Audiobook Player UI"]
        DB[("Local Storage\nSQLite / Room / CoreData")]
        Engine["Audio Engine\n(ExoPlayer / AVPlayer / WebAudio)"]
        UI <--> Engine
        Engine <--> DB
    end

    subgraph Server ["Kestrel Audio Server (Rust Axum)"]
        REST["REST API Layer\n(/api/v1/books)"]
        Streamer["O(1) Ranged Audio Streamer\n(HTTP 206 Partial Content)"]
        FS[("NVMe / SSD Storage\nOriginal Audio Files")]
        REST --> FS
        Streamer --> FS
    end

    REST -- "JSON Metadata" --> UI
    Streamer -- "64KB Range Chunks" --> Engine
```

### Why the Server Stores Zero Playback State
1. **Extreme Resource Efficiency**: Because the server does not track playhead positions, sessions, or user history, its memory consumption remains static at **~25–40 MB of RAM**, even under multiple concurrent streams.
2. **Zero Transcoding**: Audio files (`.m4b`, `.mp3`, `.m4a`, `.opus`) are read straight from disk with no CPU transcoding overhead.
3. **Instant Seeking ($O(1)$)**: The client requests byte ranges using standard HTTP headers (`Range: bytes=X-Y`). The server seeks the open file handle on the NVMe/SSD instantaneously and returns `HTTP 206 Partial Content`.
4. **Offline Resilience & Simplicity**: If the network connection drops or the server restarts, the client never loses its place because the source of truth for playback history is stored locally on the device.

---

## 2. Authentication: The Dual-Access Model

Kestrel features a dual-access security model designed around the technical limitations of native media playback stacks:

| Access Type | Target Endpoints | Transport Method | Example |
| :--- | :--- | :--- | :--- |
| **REST API** | `/api/v1/books`, `/api/v1/discover`, `/api/v1/downloads` | HTTP Header | `Authorization: Bearer <TOKEN>` |
| **Audio Stream** | `/api/v1/books/{id}/stream` | Query Parameter | `?token=<TOKEN>` |
| **Book Cover** | `/api/v1/books/{id}/cover` | Query Parameter | `?token=<TOKEN>` |

> [!NOTE]
> **Why `?token=` in Stream URLs?**  
> Native mobile frameworks (Android `MediaPlayer`/`ExoPlayer`, iOS `AVPlayer`) and HTML `<audio>` elements cannot reliably pass custom HTTP headers during low-level HTTP Range streaming. Kestrel’s constant-time authentication guard accepts `?token=` on streaming endpoints specifically to support standard media framework tags.

---

## 3. Client-Side Data Schema (Source of Truth)

Because the server does not store user state, every client application must maintain a local persistence store (such as SQLite, Room, CoreData, or LocalStorage).

### Recommended Client SQLite Schema

```sql
CREATE TABLE IF NOT EXISTS listening_history (
    book_id         TEXT PRIMARY KEY,
    title           TEXT NOT NULL,
    author          TEXT,
    cover_url       TEXT,
    current_track   INTEGER NOT NULL DEFAULT 0,
    track_offset_s  INTEGER NOT NULL DEFAULT 0,
    global_offset_s INTEGER NOT NULL DEFAULT 0,
    total_duration_s INTEGER NOT NULL DEFAULT 0,
    playback_rate   REAL NOT NULL DEFAULT 1.0,
    is_completed    BOOLEAN NOT NULL DEFAULT 0,
    last_listened_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS bookmarks (
    id              TEXT PRIMARY KEY,
    book_id         TEXT NOT NULL,
    track_index     INTEGER NOT NULL,
    offset_seconds  INTEGER NOT NULL,
    note            TEXT,
    created_at      TEXT NOT NULL,
    FOREIGN KEY(book_id) REFERENCES listening_history(book_id) ON DELETE CASCADE
);
```

### JSON Data Contract (Local Model)
```json
{
  "bookId": "46414edb-c86d-423f-b9f8-09311eca0ccd",
  "title": "The Stubborn Skill-Grinder in a Time Loop 2: A LitRPG Adventure",
  "author": "X-RHODEN-X",
  "coverUrl": "http://192.168.122.100:8484/api/v1/books/46414edb-c86d-423f-b9f8-09311eca0ccd/cover?token=secret",
  "currentTrack": 0,
  "trackOffsetSec": 1420,
  "globalOffsetSec": 1420,
  "totalDurationSec": 59843,
  "playbackRate": 1.25,
  "isCompleted": false,
  "lastListenedAt": "2026-11-22T10:15:30Z"
}
```

---

## 4. Multi-Track & Playhead Math (The Client Algorithms)

Many audiobooks consist of multiple physical files (e.g., `CD01.mp3`, `CD02.mp3` or chapter files). Kestrel models these as ordered tracks accessible via `?track=N`.

### Mathematical Foundations

Let a book consist of $M$ tracks: $T_0, T_1, \dots, T_{M-1}$, where each track $T_i$ has duration $d_i$ seconds.

#### 1. Global Offset Calculation
When track $k$ is playing at second $s_k$, the total global progress $G$ across the entire book is:
$$G = \left( \sum_{i=0}^{k-1} d_i \right) + s_k$$

#### 2. Reverse Translation (Seek to Global Second $G^*$)
When the user scrubs the master progress bar to target second $G^*$:
Find the track index $k$ such that:
$$\sum_{i=0}^{k-1} d_i \le G^* < \sum_{i=0}^{k} d_i$$
The local track offset $s_k^*$ is then:
$$s_k^* = G^* - \sum_{i=0}^{k-1} d_i$$

### Reference Implementation (JavaScript / TypeScript)

```typescript
interface Track {
  trackNumber: number;
  filename: string;
  durationSec: number;
  fileSizeBytes: number;
}

// Translate global position to specific track + track offset
function resolveGlobalPosition(tracks: Track[], targetGlobalSec: number) {
  let accumulatedSec = 0;
  for (let i = 0; i < tracks.length; i++) {
    const trackDuration = tracks[i].durationSec || 0;
    if (targetGlobalSec < accumulatedSec + trackDuration || i === tracks.length - 1) {
      return {
        trackIndex: i,
        trackOffsetSec: Math.max(0, targetGlobalSec - accumulatedSec)
      };
    }
    accumulatedSec += trackDuration;
  }
  return { trackIndex: 0, trackOffsetSec: 0 };
}

// Calculate cumulative seconds before trackIndex
function getAccumulatedSeconds(tracks: Track[], trackIndex: number): number {
  let total = 0;
  for (let i = 0; i < trackIndex && i < tracks.length; i++) {
    total += tracks[i].durationSec || 0;
  }
  return total;
}
```

---

## 5. Playback Lifecycle & State Machine

The client application must follow this exact lifecycle to guarantee a glitch-free, seamless experience:

```mermaid
stateDiagram-v2
    [*] --> Idle: App Launch
    Idle --> Loading: User taps Book Card
    Loading --> FetchMeta: GET /api/v1/books/{id}/tracks
    FetchMeta --> CheckStorage: Read Local DB for Last Position
    CheckStorage --> SeekAndPlay: Position exists (Track k, Offset s)
    CheckStorage --> PlayFromStart: First time (Track 0, Offset 0)
    
    state PlayingState {
        SeekAndPlay --> Streaming: Set Audio Source URL
        PlayFromStart --> Streaming: Set Audio Source URL
        Streaming --> Playing: HTTP 206 Range Stream
        Playing --> Buffering: Scrub / Network lag
        Buffering --> Playing: Buffer ready
        Playing --> DebounceSave: Every 3–5 seconds
        DebounceSave --> Playing
    }

    Playing --> TrackEnded: onEnded event
    TrackEnded --> NextTrack: If trackIndex + 1 < trackCount
    NextTrack --> Streaming: Load trackIndex + 1 at offset 0
    TrackEnded --> Completed: If trackIndex is last track
    Completed --> Idle: Mark is_completed = 1

    Playing --> Paused: User pause / incoming call
    Paused --> SaveImmediate: Write position to Local DB
    SaveImmediate --> Idle
```

### Critical Rules for the Client
1. **Debounced Position Saving**: Do not write to local SQLite on every millisecond audio tick. Save progress every **3 to 5 seconds** during active playback.
2. **Immediate Save on Interruption**: Hook into lifecycle events (`onPause`, `onDestroy`, incoming phone calls, audio focus loss) to write the exact `currentTime` immediately.
3. **Seamless Track Advance**: Listen for the player's `ENDED` event. If `trackIndex + 1 < tracks.length`, increment the track index, update the stream URL to `?track=${trackIndex + 1}&token=...`, reset `currentTime` to `0`, and start playing immediately without user intervention.
4. **Resume Threshold**: If the user has finished $\ge 98\%$ of the audiobook, consider it completed and resume at second `0` rather than the trailing credits.

---

## 6. End-to-End Client Implementation Blueprints

### A. Android Implementation (Kotlin + Jetpack Media3 / ExoPlayer)

```kotlin
class KestrelAudioPlayer(
    private val context: Context,
    private val serverBaseUrl: String,
    private val apiToken: String?
) {
    private val player: ExoPlayer = ExoPlayer.Builder(context).build()
    private var currentBookId: String? = null
    private var currentTrackIndex: Int = 0

    fun playBook(bookId: String, trackIndex: Int = 0, startOffsetMs: Long = 0L) {
        currentBookId = bookId
        currentTrackIndex = trackIndex

        val streamUrl = buildStreamUrl(bookId, trackIndex)
        val mediaItem = MediaItem.Builder()
            .setUri(streamUrl)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setIsPlayable(true)
                    .build()
            )
            .build()

        player.setMediaItem(mediaItem, startOffsetMs)
        player.prepare()
        player.play()
        
        setupProgressReporting()
    }

    private fun buildStreamUrl(bookId: String, track: Int): String {
        val base = "$serverBaseUrl/api/v1/books/$bookId/stream?track=$track"
        return if (!apiToken.isNullOrBlank()) "$base&token=$apiToken" else base
    }

    private fun setupProgressReporting() {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    advanceToNextTrack()
                }
            }
        })
    }

    private fun advanceToNextTrack() {
        // Fetch track list, increment currentTrackIndex, and playBook()
    }
}
```

### B. iOS Implementation (Swift + AVFoundation)

```swift
import AVFoundation

class KestrelPlayerManager: ObservableObject {
    private var player: AVPlayer?
    private var timeObserverToken: Any?
    private let serverUrl: String
    private let token: String?

    init(serverUrl: String, token: String? = nil) {
        self.serverUrl = serverUrl
        self.token = token
    }

    func play(bookId: String, track: Int = 0, resumeSeconds: Double = 0.0) {
        var urlString = "\(serverUrl)/api/v1/books/\(bookId)/stream?track=\(track)"
        if let token = token, !token.isEmpty {
            urlString += "&token=\(token)"
        }

        guard let url = URL(string: urlString) else { return }
        
        let playerItem = AVPlayerItem(url: url)
        player = AVPlayer(playerItem: playerItem)

        if resumeSeconds > 0 {
            let targetTime = CMTime(seconds: resumeSeconds, preferredTimescale: 600)
            player?.seek(to: targetTime, toleranceBefore: .zero, toleranceAfter: .zero)
        }

        player?.play()
        startProgressTracking(bookId: bookId, track: track)
    }

    private func startProgressTracking(bookId: String, track: Int) {
        let interval = CMTime(seconds: 3.0, preferredTimescale: CMTimeScale(NSEC_PER_SEC))
        timeObserverToken = player?.addPeriodicTimeObserver(forInterval: interval, queue: .main) { time in
            let seconds = CMTimeGetSeconds(time)
            // Persist (bookId, track, seconds) to local CoreData / UserDefaults
        }
    }
}
```

### C. Web / PWA Implementation (HTML5 `<audio>`)

```html
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <title>Kestrel Web Player</title>
</head>
<body>
  <audio id="audio-player" controls preload="metadata"></audio>

  <script>
    const SERVER = "http://192.168.122.100:8484";
    const TOKEN = "<YOUR_KESTREL_API_TOKEN>";
    const audio = document.getElementById("audio-player");

    function playAudiobook(bookId, track = 0, startSec = 0) {
      const url = `${SERVER}/api/v1/books/${bookId}/stream?track=${track}&token=${TOKEN}`;
      audio.src = url;

      audio.onloadedmetadata = () => {
        if (startSec > 0) {
          audio.currentTime = startSec;
        }
        audio.play();
      };

      // Auto-save progress every 3 seconds
      audio.ontimeupdate = () => {
        if (Math.floor(audio.currentTime) % 3 === 0) {
          localStorage.setItem(`pos_${bookId}`, JSON.stringify({
            track,
            pos: audio.currentTime,
            updatedAt: Date.now()
          }));
        }
      };
    }
  </script>
</body>
</html>
```

---

## 7. Complete REST API Reference for Client Apps

| Method | Endpoint | Description | Auth Required |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/health` | Service uptime and status | No |
| `GET` | `/api/v1/books` | Get all indexed audiobooks | Bearer Header |
| `GET` | `/api/v1/books/{id}` | Single book details | Bearer Header |
| `GET` | `/api/v1/books/{id}/tracks`| Track list for multi-file book | Bearer Header |
| `GET` | `/api/v1/books/{id}/chapters`| Parsed chapter timestamps | Bearer Header |
| `GET` | `/api/v1/books/{id}/cover` | Book cover image binary | Bearer or `?token=` |
| `GET/HEAD` | `/api/v1/books/{id}/stream` | Stream audio (HTTP 206 Range) | `?token=` or Bearer |
| `GET` | `/api/v1/discover/search` | Search curated LibexDB catalog | Bearer Header |
| `GET` | `/api/v1/sources/search` | Search ABB/WDDP sources | Bearer Header |
| `POST`| `/api/v1/acquire` | Trigger torrent/direct download | Bearer Header |
| `GET` | `/api/v1/downloads` | Active/completed downloads | Bearer Header |
| `GET/POST`| `/api/v1/wishlist` | Saved wishlist queue | Bearer Header |

---

## Summary Checklist for Mobile App Developers

When connecting your custom app to Kestrel:
- [x] Configure base URL (LAN IP `http://192.168.0.x:8484` or Tailscale IP `http://100.x.y.z:8484`).
- [x] Pass `Authorization: Bearer <token>` on JSON queries (`/books`, `/tracks`).
- [x] Pass `?token=<token>&track=N` on the direct audio stream URL.
- [x] Implement local SQLite table to store playhead position, volume, and playback speed.
- [x] Calculate global seconds from track array so scrubbing across multi-part audiobooks feels seamless.
- [x] Hook `onEnded` to automatically increment track and continue playback.
