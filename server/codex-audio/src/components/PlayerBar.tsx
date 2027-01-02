import { useEffect, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  List,
  Pause,
  Play,
  RotateCcw,
  RotateCw,
  Volume2,
  VolumeX,
  X,
} from 'lucide-react';
import type { KestrelBook, KestrelChapter } from '../services/kestrelApi';
import {
  fetchKestrelChapters,
  readPlaybackStateMap,
  savePlaybackState,
} from '../services/kestrelApi';
import { formatDuration } from '../utils/formatters';

interface PlayerBarProps {
  book: KestrelBook | null;
  onClose: () => void;
}

const SPEED_OPTIONS = [0.75, 1, 1.25, 1.5, 1.75, 2];

function formatTime(sec: number): string {
  const s = Math.max(0, Math.floor(sec || 0));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const remSec = s % 60;
  if (h > 0) {
    return `${h}:${String(m).padStart(2, '0')}:${String(remSec).padStart(2, '0')}`;
  }
  return `${m}:${String(remSec).padStart(2, '0')}`;
}

export function PlayerBar({ book, onClose }: PlayerBarProps) {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const [isPlaying, setIsPlaying] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [speedIdx, setSpeedIdx] = useState(1); // 1.0x default
  const [isMuted, setIsMuted] = useState(false);
  const [volume, setVolume] = useState(1);
  const [chapters, setChapters] = useState<KestrelChapter[]>([]);
  const [showChapters, setShowChapters] = useState(false);

  // Load book & resume position
  useEffect(() => {
    if (!book) return;
    const audio = audioRef.current;
    if (!audio) return;

    fetchKestrelChapters(book.id).then((ch) => setChapters(ch));

    const saved = readPlaybackStateMap()[book.id];
    const initialSec = saved?.positionSec || 0;
    const initialRate = saved?.rate || 1;

    const rateIdx = SPEED_OPTIONS.indexOf(initialRate);
    if (rateIdx !== -1) setSpeedIdx(rateIdx);

    audio.src = `/api/v1/books/${encodeURIComponent(book.id)}/stream`;
    audio.playbackRate = initialRate;

    function handleLoadedMetadata() {
      if (!audio) return;
      setDuration(audio.duration || book.durationSec || 0);
      if (initialSec > 0 && initialSec < (audio.duration || book.durationSec)) {
        audio.currentTime = initialSec;
      }
      audio.play().catch(() => setIsPlaying(false));
      setIsPlaying(true);
    }

    audio.addEventListener('loadedmetadata', handleLoadedMetadata);
    return () => {
      audio.removeEventListener('loadedmetadata', handleLoadedMetadata);
      audio.pause();
    };
  }, [book]);

  // Periodic position persistence
  useEffect(() => {
    if (!book || currentTime <= 0) return;
    const timer = setTimeout(() => {
      savePlaybackState(book, currentTime, SPEED_OPTIONS[speedIdx]);
    }, 2000);
    return () => clearTimeout(timer);
  }, [book, currentTime, speedIdx]);

  if (!book) return null;

  function togglePlay() {
    const audio = audioRef.current;
    if (!audio) return;
    if (isPlaying) {
      audio.pause();
      setIsPlaying(false);
      savePlaybackState(book!, currentTime, SPEED_OPTIONS[speedIdx]);
    } else {
      audio.play().then(() => setIsPlaying(true)).catch(() => {});
    }
  }

  function skip(seconds: number) {
    const audio = audioRef.current;
    if (!audio) return;
    const next = Math.max(0, Math.min(audio.duration || duration, audio.currentTime + seconds));
    audio.currentTime = next;
    setCurrentTime(next);
  }

  function handleSeek(val: number) {
    const audio = audioRef.current;
    if (!audio) return;
    audio.currentTime = val;
    setCurrentTime(val);
  }

  function cycleSpeed() {
    const nextIdx = (speedIdx + 1) % SPEED_OPTIONS.length;
    setSpeedIdx(nextIdx);
    const audio = audioRef.current;
    if (audio) {
      audio.playbackRate = SPEED_OPTIONS[nextIdx];
    }
  }

  function toggleMute() {
    const audio = audioRef.current;
    if (!audio) return;
    audio.muted = !isMuted;
    setIsMuted(!isMuted);
  }

  function handleVolume(val: number) {
    const audio = audioRef.current;
    if (!audio) return;
    audio.volume = val;
    setVolume(val);
    if (val === 0) setIsMuted(true);
    else if (isMuted) setIsMuted(false);
  }

  const currentChapter = chapters.find(
    (c) => currentTime >= c.startSec && currentTime < c.endSec
  );

  const totalDur = duration || book.durationSec || 1;
  const progressPct = Math.min(100, Math.max(0, (currentTime / totalDur) * 100));

  return (
    <>
      <audio
        ref={audioRef}
        onTimeUpdate={() => audioRef.current && setCurrentTime(audioRef.current.currentTime)}
        onEnded={() => setIsPlaying(false)}
        onPause={() => setIsPlaying(false)}
        onPlay={() => setIsPlaying(true)}
      />

      {/* Chapters Popover Modal */}
      <AnimatePresence>
        {showChapters && (
          <motion.div
            initial={{ opacity: 0, y: 12 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: 8 }}
            className="fixed bottom-24 right-4 sm:right-8 z-50 w-80 max-h-96 rounded-xl border border-white/[0.12] bg-[#0E121E] shadow-2xl p-4 flex flex-col"
          >
            <div className="flex items-center justify-between pb-3 border-b border-white/[0.08]">
              <span className="font-editorial text-sm font-semibold text-white">
                Chapters ({chapters.length})
              </span>
              <button
                type="button"
                onClick={() => setShowChapters(false)}
                className="p-1 rounded text-[#8E9BB3] hover:text-white"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="flex-1 overflow-y-auto divide-y divide-white/[0.05] mt-2 pr-1">
              {chapters.length === 0 ? (
                <p className="text-xs text-[#8E9BB3] py-4 text-center">No chapters extracted</p>
              ) : (
                chapters.map((c) => {
                  const isActive = currentChapter?.index === c.index;
                  return (
                    <button
                      key={c.index}
                      type="button"
                      onClick={() => {
                        handleSeek(c.startSec);
                        setShowChapters(false);
                      }}
                      className={`w-full flex items-center justify-between py-2 text-left text-xs transition-colors ${
                        isActive
                          ? 'text-[#E5A93C] font-semibold'
                          : 'text-[#CBD5E1] hover:text-white'
                      }`}
                    >
                      <span className="truncate pr-2">
                        {c.index}. {c.title}
                      </span>
                      <span className="font-mono text-[11px] text-[#8E9BB3] shrink-0">
                        {formatTime(c.startSec)}
                      </span>
                    </button>
                  );
                })
              )}
            </div>
          </motion.div>
        )}
      </AnimatePresence>

      {/* Floating Bottom Audio Dock */}
      <div className="fixed inset-x-0 bottom-0 z-50 border-t border-white/[0.1] bg-[#0A0D15]/95 backdrop-blur-xl px-4 py-2.5 sm:px-6 shadow-2xl">
        <div className="max-w-7xl mx-auto flex flex-col gap-1.5">
          {/* Scrubber Track */}
          <div className="flex items-center gap-3">
            <span className="font-mono text-[11px] text-[#8E9BB3] w-12 text-right">
              {formatTime(currentTime)}
            </span>
            <div className="relative flex-1 flex items-center group py-1 cursor-pointer">
              <input
                type="range"
                min={0}
                max={totalDur}
                step={1}
                value={currentTime}
                onChange={(e) => handleSeek(Number(e.target.value))}
                className="w-full h-1.5 bg-white/[0.15] rounded-full appearance-none accent-[#E5A93C] cursor-pointer"
                style={{
                  background: `linear-gradient(to right, #E5A93C ${progressPct}%, rgba(255,255,255,0.15) ${progressPct}%)`,
                }}
              />
            </div>
            <span className="font-mono text-[11px] text-[#8E9BB3] w-12">
              {formatTime(totalDur)}
            </span>
          </div>

          {/* Controls & Metadata Row */}
          <div className="flex items-center justify-between gap-4">
            {/* Book Info */}
            <div className="flex items-center gap-3 min-w-0 max-w-[280px] sm:max-w-sm">
              <img
                src={book.coverUrl || `/api/v1/books/${book.id}/cover`}
                alt=""
                className="w-10 h-10 rounded-lg object-cover shrink-0 border border-white/[0.1]"
                onError={(e) => {
                  (e.currentTarget as HTMLImageElement).src = '/src/assets/images/collection_reincarnation_1795360420801.jpg';
                }}
              />
              <div className="min-w-0">
                <p className="text-sm font-medium text-white truncate leading-tight">
                  {book.title}
                </p>
                <p className="text-xs text-[#8E9BB3] truncate mt-0.5">
                  {currentChapter ? currentChapter.title : book.author}
                </p>
              </div>
            </div>

            {/* Playback Controls */}
            <div className="flex items-center gap-2 sm:gap-4 shrink-0">
              <button
                type="button"
                onClick={() => skip(-15)}
                className="p-1.5 rounded-full text-[#CBD5E1] hover:text-white hover:bg-white/[0.08] transition-colors"
                title="Rewind 15 seconds"
              >
                <RotateCcw className="w-4 h-4" />
              </button>

              <button
                type="button"
                onClick={togglePlay}
                className="p-2.5 rounded-full bg-[#E5A93C] hover:bg-[#EEB64E] text-[#090C12] transition-colors shadow-lg shadow-[#E5A93C]/20"
                title={isPlaying ? 'Pause' : 'Play'}
              >
                {isPlaying ? <Pause className="w-5 h-5 fill-current" /> : <Play className="w-5 h-5 fill-current ml-0.5" />}
              </button>

              <button
                type="button"
                onClick={() => skip(15)}
                className="p-1.5 rounded-full text-[#CBD5E1] hover:text-white hover:bg-white/[0.08] transition-colors"
                title="Skip 15 seconds"
              >
                <RotateCw className="w-4 h-4" />
              </button>
            </div>

            {/* Right Side Options: Speed, Chapters, Volume, Close */}
            <div className="flex items-center gap-2 sm:gap-3 shrink-0">
              <button
                type="button"
                onClick={cycleSpeed}
                className="font-mono text-xs font-semibold px-2 py-1 rounded bg-white/[0.08] hover:bg-white/[0.14] text-[#EDF0F7] transition-colors"
                title="Playback Speed"
              >
                {SPEED_OPTIONS[speedIdx]}x
              </button>

              <button
                type="button"
                onClick={() => setShowChapters((prev) => !prev)}
                className={`p-1.5 rounded text-xs transition-colors ${
                  showChapters ? 'text-[#E5A93C] bg-white/[0.1]' : 'text-[#8E9BB3] hover:text-white'
                }`}
                title="Chapters"
              >
                <List className="w-4 h-4" />
              </button>

              <div className="hidden sm:flex items-center gap-1.5">
                <button
                  type="button"
                  onClick={toggleMute}
                  className="p-1 text-[#8E9BB3] hover:text-white"
                >
                  {isMuted || volume === 0 ? (
                    <VolumeX className="w-4 h-4 text-red-400" />
                  ) : (
                    <Volume2 className="w-4 h-4" />
                  )}
                </button>
                <input
                  type="range"
                  min={0}
                  max={1}
                  step={0.05}
                  value={isMuted ? 0 : volume}
                  onChange={(e) => handleVolume(Number(e.target.value))}
                  className="w-16 h-1 bg-white/[0.2] rounded-full accent-[#E5A93C] cursor-pointer"
                />
              </div>

              <button
                type="button"
                onClick={onClose}
                className="p-1.5 rounded text-[#8E9BB3] hover:text-white hover:bg-white/[0.08]"
                title="Close Player"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
          </div>
        </div>
      </div>
    </>
  );
}
