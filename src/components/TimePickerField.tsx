import { useEffect, useRef, useState } from "react";
import { Clock } from "lucide-react";
import { playWheelTickSound, warmUpAudio } from "../services/soundEffects";

interface TimePickerFieldProps {
  label: string;
  hour24: number;
  minute: number;
  onChange: (hour24: number, minute: number) => void;
}

const DIAL_HOURS = [12, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11] as const;
const DIAL_MINUTES = [0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55] as const;

function to12Hour(hour24: number): { hour12: number; period: "AM" | "PM" } {
  const safe = ((hour24 % 24) + 24) % 24;
  return {
    hour12: safe % 12 === 0 ? 12 : safe % 12,
    period: safe >= 12 ? "PM" : "AM",
  };
}

function to24Hour(hour12: number, period: "AM" | "PM"): number {
  const clamped = Math.max(1, Math.min(12, hour12));
  let h24 = clamped % 12;
  if (period === "PM") h24 += 12;
  return h24;
}

export function TimePickerField({
  label,
  hour24,
  minute,
  onChange,
}: TimePickerFieldProps) {
  const { hour12, period } = to12Hour(hour24);
  const safeMinute = Math.max(0, Math.min(59, minute));

  const [hourDraft, setHourDraft] = useState(() =>
    String(hour12).padStart(2, "0")
  );
  const [minuteDraft, setMinuteDraft] = useState(() =>
    String(safeMinute).padStart(2, "0")
  );
  const [hourFocused, setHourFocused] = useState(false);
  const [minuteFocused, setMinuteFocused] = useState(false);

  const [clockOpen, setClockOpen] = useState(false);
  const [dialMode, setDialMode] = useState<"hour" | "minute">("hour");
  const [draftHour12, setDraftHour12] = useState(hour12);
  const [draftMinute, setDraftMinute] = useState(safeMinute);
  const [draftPeriod, setDraftPeriod] = useState<"AM" | "PM">(period);
  const [isDialDragging, setIsDialDragging] = useState(false);

  const dialRef = useRef<SVGSVGElement | null>(null);
  const minuteInputRef = useRef<HTMLInputElement | null>(null);
  const lastDialValRef = useRef<number>(-1);

  useEffect(() => {
    if (!hourFocused) {
      setHourDraft(String(hour12).padStart(2, "0"));
    }
  }, [hour12, hourFocused]);

  useEffect(() => {
    if (!minuteFocused) {
      setMinuteDraft(String(safeMinute).padStart(2, "0"));
    }
  }, [safeMinute, minuteFocused]);

  const commitHourDraft = (raw: string) => {
    const parsed = parseInt(raw, 10);
    if (Number.isFinite(parsed) && parsed >= 1 && parsed <= 12) {
      onChange(to24Hour(parsed, period), safeMinute);
      setHourDraft(String(parsed).padStart(2, "0"));
    } else {
      setHourDraft(String(hour12).padStart(2, "0"));
    }
  };

  const commitMinuteDraft = (raw: string) => {
    const parsed = parseInt(raw, 10);
    if (Number.isFinite(parsed) && parsed >= 0 && parsed <= 59) {
      onChange(hour24, parsed);
      setMinuteDraft(String(parsed).padStart(2, "0"));
    } else {
      setMinuteDraft(String(safeMinute).padStart(2, "0"));
    }
  };

  const stepHour = (delta: 1 | -1) => {
    warmUpAudio();
    const next12 = ((hour12 - 1 + delta + 12) % 12) + 1;
    playWheelTickSound(delta > 0 ? "up" : "down");
    onChange(to24Hour(next12, period), safeMinute);
  };

  const stepMinute = (delta: 1 | -1) => {
    warmUpAudio();
    const nextMin = (safeMinute + delta + 60) % 60;
    playWheelTickSound(delta > 0 ? "up" : "down");
    onChange(hour24, nextMin);
  };

  const setPeriod = (nextPeriod: "AM" | "PM") => {
    if (nextPeriod === period) return;
    warmUpAudio();
    playWheelTickSound(nextPeriod === "PM" ? "down" : "up");
    onChange(to24Hour(hour12, nextPeriod), safeMinute);
  };

  const openClockModal = () => {
    warmUpAudio();
    setDraftHour12(hour12);
    setDraftMinute(safeMinute);
    setDraftPeriod(period);
    setDialMode("hour");
    lastDialValRef.current = hour12;
    setClockOpen(true);
  };

  const updateFromPointer = (clientX: number, clientY: number) => {
    const svg = dialRef.current;
    if (!svg) return;
    const rect = svg.getBoundingClientRect();
    const cx = rect.left + rect.width / 2;
    const cy = rect.top + rect.height / 2;
    const dx = clientX - cx;
    const dy = clientY - cy;
    let angleDeg = (Math.atan2(dy, dx) * 180) / Math.PI + 90;
    if (angleDeg < 0) angleDeg += 360;

    if (dialMode === "hour") {
      const idx = Math.round(angleDeg / 30) % 12;
      const nextHour = idx === 0 ? 12 : idx;
      if (nextHour !== lastDialValRef.current) {
        lastDialValRef.current = nextHour;
        playWheelTickSound("up");
      }
      setDraftHour12(nextHour);
    } else {
      const nextMin = Math.round(angleDeg / 6) % 60;
      if (nextMin !== lastDialValRef.current) {
        lastDialValRef.current = nextMin;
        playWheelTickSound("down");
      }
      setDraftMinute(nextMin);
    }
  };

  const handAngleDeg =
    dialMode === "hour"
      ? (draftHour12 % 12) * 30
      : draftMinute * 6;
  const handRad = ((handAngleDeg - 90) * Math.PI) / 180;
  const dialCenter = 118;
  const numberRadius = 86;
  const tipX = dialCenter + numberRadius * Math.cos(handRad);
  const tipY = dialCenter + numberRadius * Math.sin(handRad);

  return (
    <div>
      <label className="block text-[14px] font-bold text-black">{label}</label>

      <div className="mt-1.5 flex min-h-[48px] w-full items-center gap-1.5 rounded-[14px] border-[1.5px] border-black bg-transparent px-3 py-1">
        {/* Direct digital HH : MM input */}
        <div className="flex items-center gap-1">
          <input
            type="text"
            inputMode="numeric"
            maxLength={2}
            aria-label="Hour"
            value={hourDraft}
            onFocus={(e) => {
              setHourFocused(true);
              e.currentTarget.select();
            }}
            onBlur={() => {
              setHourFocused(false);
              commitHourDraft(hourDraft);
            }}
            onChange={(e) => {
              const digits = e.target.value.replace(/\D/g, "").slice(0, 2);
              setHourDraft(digits);
              if (digits.length === 2) {
                const parsed = parseInt(digits, 10);
                if (parsed >= 1 && parsed <= 12) {
                  onChange(to24Hour(parsed, period), safeMinute);
                }
              }
            }}
            onKeyDown={(e) => {
              if (e.key === "ArrowUp") {
                e.preventDefault();
                stepHour(1);
              } else if (e.key === "ArrowDown") {
                e.preventDefault();
                stepHour(-1);
              } else if (e.key === ":" || e.key === "Enter") {
                e.preventDefault();
                commitHourDraft(hourDraft);
                minuteInputRef.current?.focus();
              }
            }}
            className="font-mono-tabular h-9 w-9 rounded-lg bg-black/[0.06] text-center text-[15px] font-bold text-black focus:bg-black/[0.12] focus:outline-none"
          />
          <span className="font-mono-tabular text-[15px] font-bold text-black">
            :
          </span>
          <input
            ref={minuteInputRef}
            type="text"
            inputMode="numeric"
            maxLength={2}
            aria-label="Minute"
            value={minuteDraft}
            onFocus={(e) => {
              setMinuteFocused(true);
              e.currentTarget.select();
            }}
            onBlur={() => {
              setMinuteFocused(false);
              commitMinuteDraft(minuteDraft);
            }}
            onChange={(e) => {
              const digits = e.target.value.replace(/\D/g, "").slice(0, 2);
              setMinuteDraft(digits);
              if (digits.length === 2) {
                const parsed = parseInt(digits, 10);
                if (parsed >= 0 && parsed <= 59) {
                  onChange(hour24, parsed);
                }
              }
            }}
            onKeyDown={(e) => {
              if (e.key === "ArrowUp") {
                e.preventDefault();
                stepMinute(1);
              } else if (e.key === "ArrowDown") {
                e.preventDefault();
                stepMinute(-1);
              }
            }}
            className="font-mono-tabular h-9 w-9 rounded-lg bg-black/[0.06] text-center text-[15px] font-bold text-black focus:bg-black/[0.12] focus:outline-none"
          />
        </div>

        {/* AM / PM toggle */}
        <div
          role="group"
          aria-label="AM or PM"
          className="ml-1.5 flex overflow-hidden rounded-lg border border-black/70"
        >
          {(["AM", "PM"] as const).map((p) => {
            const active = period === p;
            return (
              <button
                key={p}
                type="button"
                onClick={() => setPeriod(p)}
                className={`px-2.5 py-1 text-[12px] font-bold transition-colors focus-visible:outline-2 focus-visible:outline-black ${
                  active
                    ? "bg-black text-[#FADFB6]"
                    : "text-black hover:bg-black/10"
                }`}
              >
                {p}
              </button>
            );
          })}
        </div>

        {/* Interactive Analog Clock Picker Button */}
        <button
          type="button"
          onClick={openClockModal}
          aria-label="Open clock time picker"
          className="ml-auto flex h-9 w-9 items-center justify-center rounded-lg text-black transition-colors hover:bg-black/10 focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-black"
        >
          <Clock className="h-[18px] w-[18px]" />
        </button>
      </div>

      {clockOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Choose time"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-xs"
        >
          <div className="w-full max-w-sm rounded-[22px] border-[1.5px] border-black bg-[#FADFB6] p-5 shadow-xl">
            <h2 className="text-center text-base font-bold text-black">
              Select Time
            </h2>

            {/* Digital interactive readout inside clock dialog */}
            <div className="mt-3 flex items-center justify-center gap-2">
              <button
                type="button"
                onClick={() => {
                  setDialMode("hour");
                  lastDialValRef.current = draftHour12;
                }}
                className={`font-mono-tabular flex h-14 w-16 items-center justify-center rounded-xl border-[1.5px] text-2xl font-bold transition-colors ${
                  dialMode === "hour"
                    ? "border-[#F97316] bg-[#F97316] text-white"
                    : "border-black bg-[#F3E9D9] text-black hover:bg-black/5"
                }`}
              >
                {String(draftHour12).padStart(2, "0")}
              </button>

              <span className="font-mono-tabular text-2xl font-bold text-black">
                :
              </span>

              <button
                type="button"
                onClick={() => {
                  setDialMode("minute");
                  lastDialValRef.current = draftMinute;
                }}
                className={`font-mono-tabular flex h-14 w-16 items-center justify-center rounded-xl border-[1.5px] text-2xl font-bold transition-colors ${
                  dialMode === "minute"
                    ? "border-[#F97316] bg-[#F97316] text-white"
                    : "border-black bg-[#F3E9D9] text-black hover:bg-black/5"
                }`}
              >
                {String(draftMinute).padStart(2, "0")}
              </button>

              <div className="ml-1 flex flex-col overflow-hidden rounded-xl border-[1.5px] border-black">
                {(["AM", "PM"] as const).map((p) => {
                  const active = draftPeriod === p;
                  return (
                    <button
                      key={p}
                      type="button"
                      onClick={() => {
                        playWheelTickSound(p === "PM" ? "down" : "up");
                        setDraftPeriod(p);
                      }}
                      className={`h-7 px-3 text-xs font-bold transition-colors ${
                        active
                          ? "bg-black text-[#FADFB6]"
                          : "bg-[#F3E9D9] text-black hover:bg-black/10"
                      }`}
                    >
                      {p}
                    </button>
                  );
                })}
              </div>
            </div>

            {/* Interactive Circular Clock Dial */}
            <div className="mt-4 flex justify-center">
              <svg
                ref={dialRef}
                viewBox="0 0 236 236"
                className="h-[236px] w-[236px] touch-none select-none"
                onPointerDown={(e) => {
                  e.currentTarget.setPointerCapture(e.pointerId);
                  setIsDialDragging(true);
                  updateFromPointer(e.clientX, e.clientY);
                }}
                onPointerMove={(e) => {
                  if (!isDialDragging) return;
                  updateFromPointer(e.clientX, e.clientY);
                }}
                onPointerUp={() => {
                  if (!isDialDragging) return;
                  setIsDialDragging(false);
                  if (dialMode === "hour") {
                    setDialMode("minute");
                    lastDialValRef.current = draftMinute;
                  }
                }}
                onPointerCancel={() => setIsDialDragging(false)}
              >
                <circle
                  cx={dialCenter}
                  cy={dialCenter}
                  r={112}
                  fill="#F3E9D9"
                  stroke="#000000"
                  strokeWidth="1.5"
                />
                <line
                  x1={dialCenter}
                  y1={dialCenter}
                  x2={tipX}
                  y2={tipY}
                  stroke="#F97316"
                  strokeWidth="2.5"
                  strokeLinecap="round"
                />
                <circle cx={dialCenter} cy={dialCenter} r="4.5" fill="#F97316" />
                <circle cx={tipX} cy={tipY} r="18" fill="#F97316" />

                {dialMode === "hour"
                  ? DIAL_HOURS.map((num, idx) => {
                      const angle = ((idx * 30 - 90) * Math.PI) / 180;
                      const x = dialCenter + numberRadius * Math.cos(angle);
                      const y = dialCenter + numberRadius * Math.sin(angle);
                      const active = draftHour12 === num;
                      return (
                        <text
                          key={num}
                          x={x}
                          y={y}
                          textAnchor="middle"
                          dominantBaseline="central"
                          className="font-mono-tabular pointer-events-none text-[15px] font-bold"
                          fill={active ? "#FFFFFF" : "#000000"}
                        >
                          {num}
                        </text>
                      );
                    })
                  : DIAL_MINUTES.map((minVal, idx) => {
                      const angle = ((idx * 30 - 90) * Math.PI) / 180;
                      const x = dialCenter + numberRadius * Math.cos(angle);
                      const y = dialCenter + numberRadius * Math.sin(angle);
                      const active = draftMinute === minVal;
                      return (
                        <text
                          key={minVal}
                          x={x}
                          y={y}
                          textAnchor="middle"
                          dominantBaseline="central"
                          className="font-mono-tabular pointer-events-none text-[14px] font-bold"
                          fill={active ? "#FFFFFF" : "#000000"}
                        >
                          {String(minVal).padStart(2, "0")}
                        </text>
                      );
                    })}
              </svg>
            </div>

            <div className="mt-4 flex gap-2.5">
              <button
                type="button"
                onClick={() => setClockOpen(false)}
                className="min-h-[44px] flex-1 rounded-xl border-[1.5px] border-black text-sm font-semibold text-black hover:bg-black/5"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  onChange(to24Hour(draftHour12, draftPeriod), draftMinute);
                  setClockOpen(false);
                }}
                className="min-h-[44px] flex-1 rounded-xl bg-black text-sm font-semibold text-[#FADFB6] hover:opacity-90"
              >
                OK
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
