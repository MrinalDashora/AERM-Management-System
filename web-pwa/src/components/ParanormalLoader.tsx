import React, { useEffect, useMemo, useState } from 'react';

export type ParanormalToolMode = 'emf' | 'spirit_box' | 'thermal' | 'evp';

const ALL_MODES: ParanormalToolMode[] = ['emf', 'spirit_box', 'thermal', 'evp'];

const EMF_QUIPS = [
  'Scanning EMF anomalies...',
  'Calibrating K-II Field Meter...',
  'Checking 5-LED baseline...',
  'Syncing workspace frequencies...',
];

const SPIRIT_QUIPS = [
  'Sweeping FM Spirit Box...',
  'Locking onto team signal...',
  'Filtering white noise...',
  'Tuning AERM channel...',
];

const THERMAL_QUIPS = [
  'Detecting cold spots...',
  'Calibrating IR thermal grid...',
  'Scanning room ambient temp...',
  'Stabilizing thermal sync...',
];

const EVP_QUIPS = [
  'Capturing EVP waveform...',
  'Amplifying workspace telemetry...',
  'Decoding frequency spikes...',
  'Syncing live field logs...',
];

interface ParanormalLoaderProps {
  message?: string;
  compact?: boolean;
  mode?: ParanormalToolMode;
}

export const ParanormalLoader: React.FC<ParanormalLoaderProps> = ({
  message,
  compact = false,
  mode,
}) => {
  const activeMode = useMemo<ParanormalToolMode>(
    () => mode ?? ALL_MODES[Math.floor(Math.random() * ALL_MODES.length)],
    [mode]
  );

  const [tick, setTick] = useState(0);

  useEffect(() => {
    const interval = window.setInterval(() => {
      setTick((t) => t + 1);
    }, 260);
    return () => window.clearInterval(interval);
  }, []);

  // Deterministic pseudo-random wave per tick for realistic sensor jitter
  const emfLevel = useMemo(() => {
    const pattern = [1, 2, 3, 2, 4, 5, 4, 3, 2, 4, 5, 3, 1, 2];
    return pattern[tick % pattern.length];
  }, [tick]);

  const emfMg = useMemo(() => {
    const base = [0.6, 1.8, 4.2, 2.5, 9.4, 16.8, 12.1, 5.6, 2.1, 10.3, 18.4, 6.2, 0.9, 1.9];
    return base[tick % base.length].toFixed(1);
  }, [tick]);

  const spiritFreq = useMemo(() => {
    const freq = 87.5 + ((tick * 1.3) % 20.5);
    return freq.toFixed(1);
  }, [tick]);

  const thermalTemp = useMemo(() => {
    const temps = [22.4, 21.8, 20.1, 18.6, 16.2, 14.3, 13.7, 15.1, 17.9, 20.4];
    return temps[tick % temps.length];
  }, [tick]);

  const quip = useMemo(() => {
    if (message) return message;
    const pool =
      activeMode === 'emf'
        ? EMF_QUIPS
        : activeMode === 'spirit_box'
        ? SPIRIT_QUIPS
        : activeMode === 'thermal'
        ? THERMAL_QUIPS
        : EVP_QUIPS;
    return pool[Math.floor(tick / 6) % pool.length];
  }, [activeMode, message, tick]);

  const emfColors = [
    { on: 'bg-emerald-500 shadow-[0_0_12px_rgba(16,185,129,0.85)]', off: 'bg-emerald-950/50 border-emerald-500/30' },
    { on: 'bg-lime-400 shadow-[0_0_12px_rgba(163,230,53,0.85)]', off: 'bg-lime-950/50 border-lime-500/30' },
    { on: 'bg-yellow-400 shadow-[0_0_12px_rgba(250,204,21,0.85)]', off: 'bg-yellow-950/50 border-yellow-500/30' },
    { on: 'bg-orange-500 shadow-[0_0_12px_rgba(249,115,22,0.85)]', off: 'bg-orange-950/50 border-orange-500/30' },
    { on: 'bg-red-500 shadow-[0_0_14px_rgba(239,68,68,0.95)]', off: 'bg-red-950/50 border-red-500/30' },
  ];

  if (compact) {
    return (
      <div className="inline-flex items-center gap-2.5 px-3 py-1.5 rounded-xl bg-[var(--bg-subtle)] border border-[var(--border)]">
        <div className="flex items-center gap-1">
          {emfColors.map((c, idx) => (
            <span
              key={idx}
              className={`w-2 h-2 rounded-full border transition-all duration-150 ${
                idx < emfLevel ? `${c.on} border-transparent scale-110` : c.off
              }`}
            />
          ))}
        </div>
        <span className="font-mono-aerm text-[11px] font-semibold text-[var(--ink-secondary)]">
          {emfMg} mG • {quip}
        </span>
      </div>
    );
  }

  return (
    <div className="w-full max-w-xs aerm-card p-5 space-y-4 text-center shadow-xl border-[var(--primary)]/25">
      {/* Tool Header */}
      <div className="flex items-center justify-between text-[10px] font-mono-aerm uppercase tracking-wider text-[var(--ink-secondary)]">
        <span className="inline-flex items-center gap-1.5">
          <span className="w-2 h-2 rounded-full bg-emerald-400 animate-ping" />
          {activeMode === 'emf' && 'K-II EMF METER'}
          {activeMode === 'spirit_box' && 'SPIRIT BOX SB-7'}
          {activeMode === 'thermal' && 'IR THERMAL PROBE'}
          {activeMode === 'evp' && 'EVP WAVEFORM REC'}
        </span>
        <span className="text-[var(--primary)] font-bold">AERM SYNC</span>
      </div>

      {/* 1. K-II 5-LED EMF METER */}
      {activeMode === 'emf' && (
        <div className="rounded-2xl bg-slate-950/95 border border-slate-800 p-4 space-y-3">
          <div className="flex items-center justify-between gap-2 px-1">
            {emfColors.map((c, idx) => {
              const lit = idx < emfLevel;
              return (
                <div key={idx} className="flex flex-col items-center gap-1.5 flex-1">
                  <span
                    className={`w-6 h-6 rounded-full border transition-all duration-150 ${
                      lit ? `${c.on} border-white/40 scale-110` : `${c.off} opacity-50`
                    }`}
                  />
                  <span className="text-[9px] font-mono-aerm text-slate-400">
                    {['1.5', '2.5', '10', '20', '20+'][idx]}
                  </span>
                </div>
              );
            })}
          </div>
          <div className="flex items-baseline justify-center gap-1.5 pt-1 border-t border-slate-800/80">
            <span className="font-mono-aerm text-2xl font-bold text-emerald-400 tabular-nums">
              {emfMg}
            </span>
            <span className="font-mono-aerm text-xs text-slate-400">mG</span>
          </div>
        </div>
      )}

      {/* 2. SPIRIT BOX FREQUENCY SWEEP */}
      {activeMode === 'spirit_box' && (
        <div className="rounded-2xl bg-slate-950/95 border border-slate-800 p-4 space-y-3">
          <div className="flex items-baseline justify-center gap-1.5">
            <span className="font-mono-aerm text-3xl font-bold text-cyan-400 tabular-nums tracking-tight">
              {spiritFreq}
            </span>
            <span className="font-mono-aerm text-xs text-cyan-300/70">MHz FM</span>
          </div>
          <div className="relative h-5 rounded-lg bg-slate-900 border border-slate-800 overflow-hidden flex items-center px-2">
            <div className="w-full flex justify-between opacity-30">
              {Array.from({ length: 15 }).map((_, i) => (
                <span key={i} className="w-0.5 h-2.5 bg-cyan-300" />
              ))}
            </div>
            <span
              className="absolute top-0 bottom-0 w-1 bg-rose-500 shadow-[0_0_10px_rgba(244,63,94,0.9)] transition-all duration-200"
              style={{ left: `${((Number(spiritFreq) - 87.5) / 20.5) * 92 + 4}%` }}
            />
          </div>
        </div>
      )}

      {/* 3. THERMAL COLD SPOT IR SCANNER */}
      {activeMode === 'thermal' && (
        <div className="rounded-2xl bg-slate-950/95 border border-slate-800 p-4 space-y-2.5">
          <div className="relative w-16 h-16 mx-auto flex items-center justify-center">
            <span className="absolute inset-0 rounded-full border-2 border-cyan-400/40 animate-ping" />
            <span
              className={`w-12 h-12 rounded-full flex items-center justify-center font-mono-aerm text-xs font-bold border transition-colors duration-200 ${
                thermalTemp < 16
                  ? 'bg-cyan-500/20 border-cyan-400 text-cyan-300 shadow-[0_0_16px_rgba(34,211,238,0.6)]'
                  : 'bg-amber-500/20 border-amber-400 text-amber-300'
              }`}
            >
              {thermalTemp.toFixed(1)}°
            </span>
          </div>
          <div className="font-mono-aerm text-[11px] font-semibold text-cyan-300">
            {thermalTemp < 16 ? 'COLD SPOT DETECTED' : 'AMBIENT SCANNING'}
          </div>
        </div>
      )}

      {/* 4. EVP AUDIO OSCILLOSCOPE */}
      {activeMode === 'evp' && (
        <div className="rounded-2xl bg-slate-950/95 border border-slate-800 p-4 space-y-2.5">
          <div className="h-12 flex items-center justify-center gap-1">
            {Array.from({ length: 14 }).map((_, i) => {
              const h = 18 + Math.abs(Math.sin((tick + i * 0.7) * 0.9)) * 78;
              return (
                <span
                  key={i}
                  className="w-1.5 rounded-full bg-gradient-to-t from-emerald-500 to-cyan-300 transition-all duration-150"
                  style={{ height: `${Math.round(h)}%` }}
                />
              );
            })}
          </div>
          <div className="font-mono-aerm text-[11px] text-emerald-300 tabular-nums">
            -{Math.max(12, 48 - emfLevel * 6)} dB • {(180 + (tick * 37) % 420)} Hz
          </div>
        </div>
      )}

      <div className="space-y-1">
        <p className="text-xs font-semibold text-[var(--ink)]">{quip}</p>
        <p className="text-[11px] text-[var(--ink-secondary)]">AERM Paranormal Workspace</p>
      </div>
    </div>
  );
};
