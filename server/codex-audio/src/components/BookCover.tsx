import { useState } from 'react';
import { BookOpen } from 'lucide-react';

interface BookCoverProps {
  src: string | null | undefined;
  title: string;
  author?: string;
  className?: string;
  sizes?: string;
}

function hashTone(title: string): string {
  let hash = 0;
  for (let i = 0; i < title.length; i++) {
    hash = (hash * 31 + title.charCodeAt(i)) | 0;
  }
  const palettes = [
    'from-[#171E30] via-[#101524] to-[#0B0E17]',
    'from-[#1F1A2E] via-[#131424] to-[#0B0E17]',
    'from-[#1B222C] via-[#111622] to-[#0B0E17]',
    'from-[#261E19] via-[#15151F] to-[#0B0E17]',
  ];
  return palettes[Math.abs(hash) % palettes.length];
}

export function BookCover({ src, title, author, className = '' }: BookCoverProps) {
  const [failed, setFailed] = useState(false);

  if (!src || failed) {
    return (
      <div
        className={`relative overflow-hidden bg-gradient-to-br ${hashTone(title)} border border-white/10 flex flex-col justify-between p-3 select-none ${className}`}
        role="img"
        aria-label={`${title} cover`}
      >
        <div className="flex items-center justify-between text-[#94A0B8]">
          <BookOpen className="w-3.5 h-3.5 opacity-70" />
          <span className="font-mono text-[10px] tracking-wider opacity-60">AUDIO</span>
        </div>
        <div className="space-y-1">
          <p className="font-editorial text-xs font-medium text-[#EDF0F7] line-clamp-3 leading-snug">
            {title}
          </p>
          {author && (
            <p className="text-[11px] text-[#94A0B8] truncate">{author}</p>
          )}
        </div>
      </div>
    );
  }

  return (
    <div className={`relative overflow-hidden bg-[#121622] ${className}`}>
      <img
        src={src}
        alt={`${title} audiobook cover`}
        referrerPolicy="no-referrer"
        loading="lazy"
        onError={() => setFailed(true)}
        className="w-full h-full object-cover transition-transform duration-300 ease-out group-hover:scale-[1.03]"
      />
    </div>
  );
}
