import { useEffect, useRef, useState } from "react";
import { ArrowRight, Check, ChevronLeft, Trash2 } from "lucide-react";
import { playWheelTickSound, warmUpAudio } from "../services/soundEffects";
import { formatAutomationDaysLabel } from "../services/storage";
import type { AutomationItem } from "../types/reminder";

interface AutomationItemEditorViewProps {
  presetKind: "tablets" | "auto" | "hydration";
  item: AutomationItem | null;
  onBack: () => void;
  onSave: (item: AutomationItem) => void;
  onDelete: (id: string) => void;
  onToast: (message: string) => void;
}

const WHEEL_ITEM_HEIGHT = 44;
const HOURS_12 = Array.from({ length: 12 }, (_, i) => i + 1);
const MINUTES_60 = Array.from({ length: 60 }, (_, i) => i);
const PERIODS = ["AM", "PM"] as const;
const CALL_DAYS = [
  { value: 1, short: "M", label: "Monday" },
  { value: 2, short: "T", label: "Tuesday" },
  { value: 3, short: "W", label: "Wednesday" },
  { value: 4, short: "T", label: "Thursday" },
  { value: 5, short: "F", label: "Friday" },
  { value: 6, short: "S", label: "Saturday" },
  { value: 0, short: "S", label: "Sunday" },
] as const;
const ALL_DAY_VALUES = [1, 2, 3, 4, 5, 6, 0];

function generateId(): string {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

function to12HourParts(hour24: number, minute: number) {
  return {
    hourIdx: (hour24 % 12 === 0 ? 12 : hour24 % 12) - 1,
    minIdx: Math.min(59, Math.max(0, minute)),
    periodIdx: hour24 >= 12 ? 1 : 0,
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

function WheelColumn<T extends string | number>({
  items,
  selectedIndex,
  formatItem,
  label,
  onSelectIndex,
}: {
  items: readonly T[];
  selectedIndex: number;
  formatItem: (val: T) => string;
  label: string;
  onSelectIndex: (index: number) => void;
}) {
  const listRef = useRef<HTMLDivElement | null>(null);
  const scrollTimerRef = useRef<number | null>(null);
  const lastTickIndexRef = useRef<number>(selectedIndex);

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

    if (scrollTimerRef.current !== null) {
      window.clearTimeout(scrollTimerRef.current);
    }
    scrollTimerRef.current = window.setTimeout(() => {
      const idx = Math.round(el.scrollTop / WHEEL_ITEM_HEIGHT);
      const clamped = Math.max(0, Math.min(items.length - 1, idx));
      if (clamped !== selectedIndex) {
        onSelectIndex(clamped);
      }
      el.scrollTo({
        top: clamped * WHEEL_ITEM_HEIGHT,
        behavior: "smooth",
      });
    }, 80);
  };

  return (
    <div className="relative h-[176px] flex-1 overflow-hidden">
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-x-1 top-1/2 z-0 h-[44px] -translate-y-1/2 rounded-lg border-y border-[#4E9D80]/45 bg-[#4E9D80]/10"
      />
      <div
        ref={listRef}
        aria-label={label}
        onScroll={handleScroll}
        className="relative z-10 h-full snap-y snap-mandatory overflow-y-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
      >
        <div className="h-[66px]" />
        {items.map((item, idx) => {
          const active = idx === selectedIndex;
          return (
            <button
              key={String(item)}
              type="button"
              onClick={() => {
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
              className={`font-mono-tabular flex h-[44px] w-full snap-center items-center justify-center text-[20px] transition-colors ${
                active ? "font-bold text-[#1E2523]" : "font-medium text-[#1E2523]/40"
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

export function AutomationItemEditorView({
  presetKind,
  item,
  onBack,
  onSave,
  onDelete,
  onToast,
}: AutomationItemEditorViewProps) {
  const isTablets = presetKind === "tablets";
  const isHydration = presetKind === "hydration";
  const isAuto = !isTablets && !isHydration;

  const initialParts = to12HourParts(item?.hour ?? 7, item?.minute ?? 0);
  const [titleInput, setTitleInput] = useState(item?.title ?? "");
  const [noteInput, setNoteInput] = useState(
    isHydration ? (item?.subtitle?.trim() || item?.title || "") : (item?.subtitle ?? "")
  );
  const [selectedDays, setSelectedDays] = useState<number[]>(() =>
    item?.days && item.days.length > 0 ? item.days : ALL_DAY_VALUES
  );
  const [wheelHourIdx, setWheelHourIdx] = useState(initialParts.hourIdx);
  const [wheelMinIdx, setWheelMinIdx] = useState(initialParts.minIdx);
  const [wheelPeriodIdx, setWheelPeriodIdx] = useState(initialParts.periodIdx);

  const sliderTrackRef = useRef<HTMLDivElement | null>(null);
  const startClientXRef = useRef(0);
  const startDragXRef = useRef(0);
  const completionTimerRef = useRef<number | null>(null);
  const [dragX, setDragX] = useState(0);
  const [dragProgress, setDragProgress] = useState(0);
  const [isDragging, setIsDragging] = useState(false);
  const [slideStatus, setSlideStatus] = useState<"idle" | "waiting" | "added">(
    "idle"
  );

  const KNOB_SIZE = 48;
  const TRACK_PAD = 5;

  useEffect(() => {
    warmUpAudio();
    return () => {
      if (completionTimerRef.current !== null) {
        window.clearTimeout(completionTimerRef.current);
      }
    };
  }, []);

  const pageTitle = item
    ? isTablets
      ? "Edit Tablet Reminder"
      : isHydration
        ? "Edit Hydration Reminder"
        : "Edit Auto Reminder"
    : isTablets
      ? "Add Tablet Reminder"
      : isHydration
        ? "Add Hydration Reminder"
        : "Add Auto Reminder";

  const actionLabel = item
    ? "Save Reminder"
    : isTablets
      ? "Add Tablet Reminder"
      : isHydration
        ? "Add Hydration Reminder"
        : "Add Auto Reminder";

  const nameLabel = isTablets ? "Tablet Name" : "Reminder Name";

  const namePlaceholder = isTablets
    ? "e.g. Aspirin Med"
    : "e.g. Morning Meditation";

  const noteLabel = isTablets ? "Why you take" : "Quantity";

  const notePlaceholder = isTablets
    ? "e.g. Fever / Blood pressure"
    : "e.g. 250 ml";

  const validateFields = (): {
    trimmedTitle: string;
    trimmedNote: string;
  } | null => {
    const trimmedTitle = titleInput.trim();
    const trimmedNote = noteInput.trim();

    if (isHydration) {
      if (!trimmedNote) {
        onToast("Enter quantity.");
        return null;
      }
    } else if (!trimmedTitle) {
      onToast(isTablets ? "Enter tablet name." : "Enter reminder name.");
      return null;
    }

    if (isAuto && selectedDays.length === 0) {
      onToast("Select at least one day.");
      return null;
    }

    return { trimmedTitle, trimmedNote };
  };

  const toggleDay = (dayValue: number) => {
    warmUpAudio();
    setSelectedDays((prev) => {
      const exists = prev.includes(dayValue);
      playWheelTickSound(exists ? "down" : "up");
      if (exists) {
        return prev.filter((d) => d !== dayValue);
      }
      return ALL_DAY_VALUES.filter((d) => d === dayValue || prev.includes(d));
    });
  };

  const commitItem = (trimmedTitle: string, trimmedNote: string) => {
    const { hour, minute } = from12HourParts(
      wheelHourIdx,
      wheelMinIdx,
      wheelPeriodIdx
    );

    try {
      onSave({
        id: item?.id ?? generateId(),
        type: "REMINDER",
        category: presetKind,
        title: isHydration ? trimmedNote : trimmedTitle,
        subtitle: isTablets ? trimmedNote : "",
        city: "",
        hour,
        minute,
        days: isAuto ? selectedDays : undefined,
        language: "en",
        enabled: true,
      });
    } catch (err) {
      onToast(err instanceof Error ? err.message : "Could not save reminder.");
    }
  };

  const getMaxDragX = (): number => {
    const width = sliderTrackRef.current?.clientWidth ?? 0;
    return Math.max(0, width - KNOB_SIZE - TRACK_PAD * 2);
  };

  const triggerSlideComplete = (maxDragX: number) => {
    const validated = validateFields();
    if (!validated) {
      setIsDragging(false);
      setDragX(0);
      setDragProgress(0);
      return;
    }
    setIsDragging(false);
    setDragX(maxDragX);
    setDragProgress(1);
    setSlideStatus("waiting");
    playWheelTickSound("up");
    completionTimerRef.current = window.setTimeout(() => {
      setSlideStatus("added");
      commitItem(validated.trimmedTitle, validated.trimmedNote);
    }, 1000);
  };

  const handleKnobPointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (slideStatus !== "idle") return;
    warmUpAudio();
    e.currentTarget.setPointerCapture(e.pointerId);
    startClientXRef.current = e.clientX;
    startDragXRef.current = dragX;
    setIsDragging(true);
  };

  const handleKnobPointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!isDragging || slideStatus !== "idle") return;
    const maxDragX = getMaxDragX();
    if (maxDragX <= 0) return;
    const delta = e.clientX - startClientXRef.current;
    const nextX = Math.max(0, Math.min(maxDragX, startDragXRef.current + delta));
    setDragX(nextX);
    setDragProgress(nextX / maxDragX);
    if (nextX >= maxDragX - 4) {
      triggerSlideComplete(maxDragX);
    }
  };

  const handleKnobPointerEnd = () => {
    if (!isDragging || slideStatus !== "idle") return;
    const maxDragX = getMaxDragX();
    if (maxDragX > 0 && dragX >= maxDragX * 0.85) {
      triggerSlideComplete(maxDragX);
    } else {
      setIsDragging(false);
      setDragX(0);
      setDragProgress(0);
    }
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
  };

  return (
    <div className="flex min-h-screen flex-col bg-[#F5FAF7] bg-[radial-gradient(circle_at_68%_12%,rgba(182,226,207,0.55),rgba(246,251,249,1)_52%)] text-[#1E2523]">
      <div className="mx-auto flex w-full max-w-md flex-1 flex-col">
        {/* Top Bar */}
        <header className="relative flex items-center justify-center px-5 pt-6 pb-4">
          <button
            type="button"
            onClick={onBack}
            aria-label="Back"
            className="absolute left-5 flex h-10 w-10 items-center justify-center rounded-xl text-[#2A3330] transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#4E9D80]"
          >
            <ChevronLeft className="h-6 w-6" />
          </button>

          <h1 className="text-[18px] font-semibold tracking-tight text-[#1E2523]">
            {pageTitle}
          </h1>

          {item && (
            <button
              type="button"
              onClick={() => {
                onDelete(item.id);
                onToast("Reminder deleted.");
              }}
              aria-label="Delete reminder"
              className="absolute right-5 flex h-10 w-10 items-center justify-center rounded-xl text-red-600 transition-colors hover:bg-red-50"
            >
              <Trash2 className="h-4 w-4" />
            </button>
          )}
        </header>

        {/* Full-Page Form */}
        <form
          onSubmit={handleSubmit}
          className="flex flex-1 flex-col justify-between px-5 pt-2 pb-8"
        >
          <div className="space-y-4">
            {!isHydration && (
              <div>
                <label
                  htmlFor="full-auto-title"
                  className="block text-[13px] font-semibold text-[#2A3330]"
                >
                  {nameLabel}
                </label>
                <input
                  id="full-auto-title"
                  type="text"
                  autoFocus
                  value={titleInput}
                  onChange={(e) => setTitleInput(e.target.value)}
                  placeholder={namePlaceholder}
                  className="mt-1.5 min-h-[52px] w-full rounded-2xl border border-[#4E9D80]/45 bg-white px-4 text-[15px] text-[#1E2523] placeholder:text-[#66736E]/65 focus:border-[#4E9D80] focus:outline-none"
                />
              </div>
            )}

            {isAuto && (
              <div>
                <p className="block text-[13px] font-semibold text-[#2A3330]">
                  What days in call
                </p>
                <div className="mt-1.5 rounded-2xl border border-[#4E9D80]/45 bg-white px-3.5 py-3 shadow-[0_4px_14px_rgba(45,88,70,0.04)]">
                  <div className="mb-2.5 flex items-center justify-between gap-2">
                    <span className="text-[12px] font-medium text-[#66736E]">
                      {selectedDays.length === 0
                        ? "Select days"
                        : formatAutomationDaysLabel(selectedDays)}
                    </span>
                    {selectedDays.length < 7 && (
                      <button
                        type="button"
                        onClick={() => {
                          warmUpAudio();
                          playWheelTickSound("up");
                          setSelectedDays(ALL_DAY_VALUES);
                        }}
                        className="text-[12px] font-semibold text-[#4E9D80] transition-opacity hover:opacity-80"
                      >
                        Every day
                      </button>
                    )}
                  </div>
                  <div className="grid grid-cols-7 gap-1.5">
                    {CALL_DAYS.map((day) => {
                      const active = selectedDays.includes(day.value);
                      return (
                        <button
                          key={day.value}
                          type="button"
                          aria-label={day.label}
                          aria-pressed={active}
                          onClick={() => toggleDay(day.value)}
                          className={`flex h-9 w-full items-center justify-center rounded-full text-[13px] transition-all active:scale-95 ${
                            active
                              ? "bg-[#4E9D80] font-semibold text-white shadow-[0_2px_8px_rgba(78,157,128,0.28)]"
                              : "bg-[#F1F6F3] font-medium text-[#2A3330] hover:bg-[#E4EFEA]"
                          }`}
                        >
                          {day.short}
                        </button>
                      );
                    })}
                  </div>
                </div>
              </div>
            )}

            {(isTablets || isHydration) && (
              <div>
                <label
                  htmlFor="full-auto-note"
                  className="block text-[13px] font-semibold text-[#2A3330]"
                >
                  {noteLabel}
                </label>
                <input
                  id="full-auto-note"
                  type="text"
                  autoFocus={isHydration}
                  value={noteInput}
                  onChange={(e) => setNoteInput(e.target.value)}
                  placeholder={notePlaceholder}
                  className="mt-1.5 min-h-[52px] w-full rounded-2xl border border-[#4E9D80]/45 bg-white px-4 text-[15px] text-[#1E2523] placeholder:text-[#66736E]/65 focus:border-[#4E9D80] focus:outline-none"
                />
              </div>
            )}

            <div>
              <p className="text-[13px] font-semibold text-[#2A3330]">
                Daily Call Time
              </p>
              <div className="mt-1.5 flex items-center gap-1 rounded-2xl border border-[#4E9D80]/40 bg-white px-3 py-2 shadow-[0_4px_14px_rgba(45,88,70,0.04)]">
                <WheelColumn
                  label="Hour"
                  items={HOURS_12}
                  selectedIndex={wheelHourIdx}
                  formatItem={(v) => String(v).padStart(2, "0")}
                  onSelectIndex={setWheelHourIdx}
                />
                <span className="font-mono-tabular text-xl font-bold text-[#1E2523]">
                  :
                </span>
                <WheelColumn
                  label="Minute"
                  items={MINUTES_60}
                  selectedIndex={wheelMinIdx}
                  formatItem={(v) => String(v).padStart(2, "0")}
                  onSelectIndex={setWheelMinIdx}
                />
                <WheelColumn
                  label="Period"
                  items={PERIODS}
                  selectedIndex={wheelPeriodIdx}
                  formatItem={(v) => String(v)}
                  onSelectIndex={setWheelPeriodIdx}
                />
              </div>
            </div>
          </div>

          <div className="pt-6">
            <div
              ref={sliderTrackRef}
              aria-label={`Swipe right to ${actionLabel}`}
              className="relative flex h-[58px] w-full select-none items-center justify-center overflow-hidden rounded-[28px] bg-[#F97316] shadow-sm"
            >
              <span
                className="pointer-events-none text-[15px] font-semibold text-white transition-opacity duration-150"
                style={{
                  opacity:
                    slideStatus === "idle"
                      ? Math.max(0.2, 1 - dragProgress * 1.35)
                      : 1,
                }}
              >
                {slideStatus === "idle"
                  ? actionLabel
                  : slideStatus === "waiting"
                    ? item
                      ? "Saving..."
                      : "Adding..."
                    : item
                      ? "Reminder saved"
                      : "Reminder added"}
              </span>

              <div
                role="slider"
                aria-valuemin={0}
                aria-valuemax={100}
                aria-valuenow={
                  slideStatus === "idle" ? Math.round(dragProgress * 100) : 100
                }
                aria-label={`Swipe right to ${actionLabel}`}
                tabIndex={0}
                onPointerDown={handleKnobPointerDown}
                onPointerMove={handleKnobPointerMove}
                onPointerUp={handleKnobPointerEnd}
                onPointerCancel={handleKnobPointerEnd}
                onKeyDown={(e) => {
                  if (
                    (e.key === "Enter" || e.key === " ") &&
                    slideStatus === "idle"
                  ) {
                    e.preventDefault();
                    triggerSlideComplete(getMaxDragX());
                  }
                }}
                style={{
                  transform:
                    slideStatus === "idle"
                      ? `translateX(${dragX}px)`
                      : undefined,
                }}
                className={`absolute top-[5px] flex h-[48px] w-[48px] touch-none items-center justify-center rounded-full bg-white text-[#F97316] shadow-md ${
                  slideStatus === "idle"
                    ? "left-[5px] cursor-grab active:cursor-grabbing"
                    : "right-[5px]"
                } ${
                  !isDragging && slideStatus === "idle"
                    ? "transition-transform duration-200 ease-out"
                    : ""
                }`}
              >
                {slideStatus === "idle" ? (
                  <ArrowRight className="h-5 w-5 stroke-[2.5]" />
                ) : (
                  <Check className="h-5 w-5 stroke-[2.75]" />
                )}
              </div>
            </div>
          </div>
        </form>
      </div>
    </div>
  );
}
