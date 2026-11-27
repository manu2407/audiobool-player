export type DspPreset = "flat" | "vocal" | "night" | "warm";

export interface DspProfile {
  id: DspPreset;
  label: string;
  shortLabel: string;
  description: string;
  filter: string;
}

export const DSP_PROFILES: Record<DspPreset, DspProfile> = {
  flat: {
    id: "flat",
    label: "Studio Flat",
    shortLabel: "Flat",
    description: "Original unprocessed recording master",
    filter: "",
  },
  vocal: {
    id: "vocal",
    label: "Voice Clarity",
    shortLabel: "Vocal",
    description: "Boosts dialogue presence (2.2kHz), cuts sub-rumble and sibilance",
    filter: "lavfi=[highpass=f=120,lowpass=f=7500,equalizer=f=2200:width_type=h:width=1200:g=4]",
  },
  night: {
    id: "night",
    label: "Night Comfort",
    shortLabel: "Night",
    description: "Normalizes loud peaks so whispers and shouts stay level",
    filter: "lavfi=[dynaudnorm=f=150:g=15:m=10:r=0.9:b=1]",
  },
  warm: {
    id: "warm",
    label: "Warm Analog",
    shortLabel: "Warm",
    description: "Rich vintage low-mids with rolled-off fatiguing treble",
    filter: "lavfi=[equalizer=f=250:width_type=h:width=200:g=3.5,equalizer=f=4000:width_type=h:width=2000:g=-2.5]",
  },
};

export const DSP_ORDER: DspPreset[] = ["flat", "vocal", "night", "warm"];
