import { useEffect, useRef, useState } from "react";
import { playWheelTickSound, warmUpAudio } from "../services/soundEffects";

interface TimePickerFieldProps {
  label: string;
  hour24: number;
  minute: number;
  isEmpty?: boolean;
  selectedDate?: string;
  allowPastTime?: boolean;
  onChange: (hour24: number, minute: number) => void;
}

const WHEEL_ITEM_HEIGHT = 44;
const HOURS_12 = Array.from({ length: 12 }, (_, i) => i + 1);
const MINUTES_60 = Array.from({ length: 60 }, (_, i) => i);
const PERIODS = ["AM", "PM"] as const;

function to12HourParts(hour24: number, minute: number) {
  const safeH = ((hour24 % 24) + 24) % 24;
  return {
    hourIdx: (safeH % 12 === 0 ? 12 : safeH % 12) - 1,
    minIdx: Math.min(59, Math.max(0, minute)),
    periodIdx: safeH >= 12 ? 1 : 0,
  };
}

function from12HourParts(
  hourIdx: number,
  minIdx: number,
  periodIdx: number
): { hour: number; minute: number } {
  const h12 = HOURS_12[hourIdx] ?? 8;
  let hour24 = h12 % 12;
  if (periodIdx === 1) hour24 += 12;
  return { hour: hour24, minute: MINUTES_60[minIdx] ?? 0 };
}

function formatDisplayTime(hour24: number, minute: number): string {
  const dt = new Date();
  dt.setHours(hour24, minute, 0, 0);
  return new Intl.DateTimeFormat("en-US", {
    hour: "numeric",
    minute: "2-digit",
    hour12: true,
  }).format(dt);
}

function WheelColumn<T extends string | number>({
  items,
  selectedIndex,
  formatItem,
  label,
  onSelectIndex,
  isItemDisabled,
}: {
  items: readonly T[];
  selectedIndex: number;
  formatItem: (val: T) => string;
  label: string;
  onSelectIndex: (index: number) => void;
  isItemDisabled?: (index: number) => boolean;
}) {
  const listRef = useRef<HTMLDivElement | null>(null);
  const scrollTimerRef = useRef<number | null>(null);
  const lastTickIndexRef = useRef<number>(selectedIndex);
  const dragStateRef = useRef<{
    active: boolean;
    moved: boolean;
    startY: number;
    startScrollTop: number;
  }>({ active: false, moved: false, startY: 0, startScrollTop: 0 });
  const suppressClickRef = useRef(false);
  const [dragging, setDragging] = useState(false);

  useEffect(() => {
    const el = listRef.current;
    if (!el) return;
    lastTickIndexRef.current = selectedIndex;
    el.scrollTo({
      top: selectedIndex * WHEEL_ITEM_HEIGHT,
      behavior: "instant" as ScrollBehavior,
    });
  }, [selectedIndex]);

  useEffect(() => {
    return () => {
      if (scrollTimerRef.current !== null) {
        window.clearTimeout(scrollTimerRef.current);
      }
    };
  }, []);

  const snapToNearest = () => {
    const el = listRef.current;
    if (!el) return;
    const idx = Math.max(0, Math.min(items.length - 1, Math.round(el.scrollTop / WHEEL_ITEM_HEIGHT)));
    let clamped = idx;
    if (isItemDisabled?.(clamped)) {
      for (let distance = 1; distance < items.length; distance++) {
        const before = idx - distance;
        const after = idx + distance;
        if (before >= 0 && !isItemDisabled(before)) {
          clamped = before;
          break;
        }
        if (after < items.length && !isItemDisabled(after)) {
          clamped = after;
          break;
        }
      }
    }
    if (clamped !== selectedIndex) onSelectIndex(clamped);
    el.scrollTo({ top: clamped * WHEEL_ITEM_HEIGHT, behavior: "smooth" });
  };

  const handleScroll = () => {
    const el = listRef.current;
    if (!el) return;

    const currentIdx = Math.max(
      0,
      Math.min(items.length - 1, Math.round(el.scrollTop / WHEEL_ITEM_HEIGHT))
    );
    if (currentIdx !== lastTickIndexRef.current) {
      const direction = currentIdx < lastTickIndexRef.current ? "up" : "down";
      lastTickIndexRef.current = currentIdx;
      playWheelTickSound(direction);
    }

    if (dragStateRef.current.active) return;

    if (scrollTimerRef.current !== null) {
      window.clearTimeout(scrollTimerRef.current);
    }
    scrollTimerRef.current = window.setTimeout(() => {
      snapToNearest();
    }, 80);
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (e.pointerType !== "mouse") return;
    const el = listRef.current;
    if (!el) return;
    warmUpAudio();
    dragStateRef.current = {
      active: true,
      moved: false,
      startY: e.clientY,
      startScrollTop: el.scrollTop,
    };
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const st = dragStateRef.current;
    if (!st.active) return;
    const el = listRef.current;
    if (!el) return;
    const dy = e.clientY - st.startY;
    if (!st.moved && Math.abs(dy) > 4) {
      st.moved = true;
      suppressClickRef.current = true;
      setDragging(true);
      e.currentTarget.setPointerCapture(e.pointerId);
    }
    if (st.moved) {
      el.scrollTop = st.startScrollTop - dy;
    }
  };

  const handlePointerEnd = () => {
    const st = dragStateRef.current;
    if (!st.active) return;
    const wasMoved = st.moved;
    dragStateRef.current.active = false;
    dragStateRef.current.moved = false;
    setDragging(false);
    if (wasMoved) {
      snapToNearest();
      window.setTimeout(() => {
        suppressClickRef.current = false;
      }, 60);
    }
  };

  return (
    <div className="relative h-[176px] flex-1 overflow-hidden">
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-x-1 top-1/2 z-0 h-[44px] -translate-y-1/2 rounded-lg border-y-[1.5px] border-black/80 bg-black/5"
      />
      <div
        ref={listRef}
        aria-label={label}
        onScroll={handleScroll}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerEnd}
        onPointerCancel={handlePointerEnd}
        className={`relative z-10 h-full touch-pan-y select-none overflow-y-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden ${
          dragging ? "cursor-grabbing" : "snap-y snap-mandatory cursor-grab"
        }`}
      >
        <div className="h-[66px]" />
        {items.map((item, idx) => {
          const active = idx === selectedIndex;
          const disabled = isItemDisabled?.(idx) ?? false;
          return (
            <button
              key={String(item)}
              type="button"
              onClick={() => {
                if (suppressClickRef.current || disabled) return;
                if (idx !== lastTickIndexRef.current) {
                  playWheelTickSound(
                    idx < lastTickIndexRef.current ? "up" : "down"
                  );
                  lastTickIndexRef.current = idx;
                }
                onSelectIndex(idx);
                listRef.current?.scrollTo({
                  top: idx * WHEEL_ITEM_HEIGHT,
                  behavior: "smooth",
                });
              }}
              disabled={disabled}
              aria-disabled={disabled}
              className={`font-mono-tabular flex h-[44px] w-full snap-center items-center justify-center text-[20px] transition-colors ${
                disabled ? "cursor-not-allowed text-black/15" : active ? "font-bold text-black" : "font-medium text-black/45"
              }`}
            >
              {formatItem(item)}
            </button>
          );
        })}
        <div className="h-[66px]" />
      </div>
    </div>
  );
}

export function TimePickerField({
  label,
  hour24,
  minute,
  isEmpty = false,
  selectedDate,
  allowPastTime = false,
  onChange,
}: TimePickerFieldProps) {
  const [timeWheelOpen, setTimeWheelOpen] = useState(false);
  const initialParts = to12HourParts(hour24, minute);
  const [wheelHourIdx, setWheelHourIdx] = useState(initialParts.hourIdx);
  const [wheelMinIdx, setWheelMinIdx] = useState(initialParts.minIdx);
  const [wheelPeriodIdx, setWheelPeriodIdx] = useState(initialParts.periodIdx);

  const isTimeSelectable = (hour24: number, minute: number) => {
    const now = new Date();
    const currentMinute = new Date(now);
    currentMinute.setSeconds(0, 0);
    const candidate = selectedDate
      ? (() => {
          const [year, month, day] = selectedDate.split("-").map(Number);
          return new Date(year, month - 1, day, hour24, minute, 0, 0);
        })()
      : new Date(now.getFullYear(), now.getMonth(), now.getDate(), hour24, minute, 0, 0);
    if (selectedDate) {
      const selectedDayStart = new Date(candidate.getFullYear(), candidate.getMonth(), candidate.getDate()).getTime();
      const todayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
      if (selectedDayStart > todayStart) return true;
    }
    if (allowPastTime && candidate.getTime() < currentMinute.getTime()) return true;
    const minimum = currentMinute.getTime() + 2 * 60 * 1000;
    return candidate.getTime() >= minimum;
  };

  const openTimeWheel = () => {
    warmUpAudio();
    const parts = to12HourParts(hour24, minute);
    setWheelHourIdx(parts.hourIdx);
    setWheelMinIdx(parts.minIdx);
    setWheelPeriodIdx(parts.periodIdx);
    setTimeWheelOpen(true);
  };

  return (
    <div>
      <label className="block text-[14px] font-bold text-black">{label}</label>
      <button
        type="button"
        onClick={openTimeWheel}
        aria-label={label}
        className="font-mono-tabular mt-1.5 flex min-h-[48px] w-full items-center rounded-[14px] border-[1.5px] border-black bg-transparent px-3.5 text-left text-sm font-medium text-black transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-black"
      >
        {isEmpty ? "" : formatDisplayTime(hour24, minute)}
      </button>

      {timeWheelOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Choose time"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-xs"
        >
          <div className="w-full max-w-sm rounded-[22px] border-[1.5px] border-black bg-[#FADFB6] p-5 shadow-xl">
            <h2 className="text-center text-base font-bold text-black">
              Set Time
            </h2>
            <p className="mt-0.5 text-center text-xs font-medium text-black/70">
              Scroll up or down to set hour, minute, and AM/PM
            </p>

            <div className="mt-4 flex items-center gap-2 rounded-2xl border-[1.5px] border-black bg-[#F3E9D9]/55 px-2 py-2">
              <WheelColumn
                label="Hour"
                items={HOURS_12}
                selectedIndex={wheelHourIdx}
                formatItem={(v) => String(v).padStart(2, "0")}
                onSelectIndex={setWheelHourIdx}
              />
              <span className="font-mono-tabular text-xl font-bold text-black">
                :
              </span>
              <WheelColumn
                label="Minute"
                items={MINUTES_60}
                selectedIndex={wheelMinIdx}
                formatItem={(v) => String(v).padStart(2, "0")}
                onSelectIndex={setWheelMinIdx}
                isItemDisabled={(idx) => {
                  const candidate = from12HourParts(wheelHourIdx, idx, wheelPeriodIdx);
                  return !isTimeSelectable(candidate.hour, candidate.minute);
                }}
              />
              <WheelColumn
                label="Period"
                items={PERIODS}
                selectedIndex={wheelPeriodIdx}
                formatItem={(v) => String(v)}
                onSelectIndex={setWheelPeriodIdx}
              />
            </div>

            <div className="mt-4 flex gap-2.5">
              <button
                type="button"
                onClick={() => setTimeWheelOpen(false)}
                className="min-h-[44px] flex-1 rounded-xl border-[1.5px] border-black text-sm font-semibold text-black hover:bg-black/5"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  const next = from12HourParts(
                    wheelHourIdx,
                    wheelMinIdx,
                    wheelPeriodIdx
                  );
                  if (!isTimeSelectable(next.hour, next.minute)) return;
                  onChange(next.hour, next.minute);
                  setTimeWheelOpen(false);
                }}
                disabled={!isTimeSelectable(from12HourParts(wheelHourIdx, wheelMinIdx, wheelPeriodIdx).hour, from12HourParts(wheelHourIdx, wheelMinIdx, wheelPeriodIdx).minute)}
                className="min-h-[44px] flex-1 rounded-xl bg-black text-sm font-semibold text-[#FADFB6] hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-40"
              >
                Set Time
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
