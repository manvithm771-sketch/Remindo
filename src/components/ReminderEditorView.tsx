import { useEffect, useRef, useState } from "react";
import { ArrowRight, Check, ChevronLeft, ChevronRight } from "lucide-react";
import { playWheelTickSound, warmUpAudio } from "../services/soundEffects";
import type { ReminderItem } from "../types/reminder";

interface ReminderEditorViewProps {
  item: ReminderItem | null;
  onBack: () => void;
  onSave: (item: ReminderItem) => void;
  onToast: (message: string) => void;
}

const WHEEL_ITEM_HEIGHT = 44;
const HOURS_12 = Array.from({ length: 12 }, (_, i) => i + 1);
const MINUTES_60 = Array.from({ length: 60 }, (_, i) => i);
const PERIODS = ["AM", "PM"] as const;
const WEEKDAYS = ["Su", "Mo", "Tu", "We", "Th", "Fr", "Sa"];

function toDateInputValue(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  const d = String(date.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

function toTimeInputValue(date: Date): string {
  const h = String(date.getHours()).padStart(2, "0");
  const min = String(date.getMinutes()).padStart(2, "0");
  return `${h}:${min}`;
}

function formatDisplayDate(dateStr: string): string {
  const [y, m, d] = dateStr.split("-").map(Number);
  const dt = new Date(y || 2026, (m || 1) - 1, d || 1);
  return new Intl.DateTimeFormat("en-US", {
    weekday: "short",
    day: "numeric",
    month: "short",
    year: "numeric",
  }).format(dt);
}

function formatDisplayTime(timeStr: string): string {
  const [h, m] = timeStr.split(":").map(Number);
  const dt = new Date();
  dt.setHours(h ?? 8, m ?? 0, 0, 0);
  return new Intl.DateTimeFormat("en-US", {
    hour: "numeric",
    minute: "2-digit",
    hour12: true,
  }).format(dt);
}

function parse24To12(timeStr: string): {
  hour12: number;
  minute: number;
  period: "AM" | "PM";
} {
  const [hRaw, mRaw] = timeStr.split(":").map(Number);
  const h24 = Number.isFinite(hRaw) ? hRaw : 8;
  const minute = Number.isFinite(mRaw) ? mRaw : 0;
  const period: "AM" | "PM" = h24 >= 12 ? "PM" : "AM";
  const hour12 = h24 % 12 === 0 ? 12 : h24 % 12;
  return { hour12, minute, period };
}

function format12To24(
  hour12: number,
  minute: number,
  period: "AM" | "PM"
): string {
  let h24 = hour12 % 12;
  if (period === "PM") h24 += 12;
  return `${String(h24).padStart(2, "0")}:${String(minute).padStart(2, "0")}`;
}

function generateId(): string {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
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
        className="pointer-events-none absolute inset-x-1 top-1/2 z-0 h-[44px] -translate-y-1/2 rounded-lg border-y-[1.5px] border-black/80 bg-black/5"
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
                active ? "font-bold text-black" : "font-medium text-black/45"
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

export function ReminderEditorView({
  item,
  onBack,
  onSave,
  onToast,
}: ReminderEditorViewProps) {
  const initialDate = new Date(item?.timeMillis ?? Date.now() + 5 * 60 * 1000);

  const [title, setTitle] = useState(item?.title ?? "");
  const [description, setDescription] = useState(item?.description ?? "");
  const [dateStr, setDateStr] = useState(toDateInputValue(initialDate));
  const [timeStr, setTimeStr] = useState(toTimeInputValue(initialDate));

  const [calendarOpen, setCalendarOpen] = useState(false);
  const [calYear, setCalYear] = useState(() => initialDate.getFullYear());
  const [calMonth, setCalMonth] = useState(() => initialDate.getMonth());

  const [timeWheelOpen, setTimeWheelOpen] = useState(false);
  const [wheelHourIdx, setWheelHourIdx] = useState(0);
  const [wheelMinIdx, setWheelMinIdx] = useState(0);
  const [wheelPeriodIdx, setWheelPeriodIdx] = useState(0);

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
    return () => {
      if (completionTimerRef.current !== null) {
        window.clearTimeout(completionTimerRef.current);
      }
    };
  }, []);

  const openCalendar = () => {
    const [y, m] = dateStr.split("-").map(Number);
    setCalYear(y || initialDate.getFullYear());
    setCalMonth((m || 1) - 1);
    setCalendarOpen(true);
  };

  const openTimeWheel = () => {
    warmUpAudio();
    const { hour12, minute, period } = parse24To12(timeStr);
    setWheelHourIdx(hour12 - 1);
    setWheelMinIdx(minute);
    setWheelPeriodIdx(period === "PM" ? 1 : 0);
    setTimeWheelOpen(true);
  };

  const validateFields = (): {
    trimmedTitle: string;
    trimmedDescription: string;
  } | null => {
    const trimmedTitle = title.trim();
    if (!trimmedTitle) {
      onToast("Enter a reminder name.");
      return null;
    }
    const trimmedDescription = description.trim();
    if (!trimmedDescription) {
      onToast("Enter what says in call.");
      return null;
    }
    return { trimmedTitle, trimmedDescription };
  };

  const commitReminder = (
    trimmedTitle: string,
    trimmedDescription: string
  ) => {
    const [year, month, day] = dateStr.split("-").map(Number);
    const [hours, minutes] = timeStr.split(":").map(Number);
    const scheduled = new Date(
      year || initialDate.getFullYear(),
      (month || initialDate.getMonth() + 1) - 1,
      day || initialDate.getDate(),
      hours ?? 8,
      minutes ?? 0,
      0,
      0
    );

    onSave({
      id: item?.id ?? generateId(),
      title: trimmedTitle,
      description: trimmedDescription,
      timeMillis: scheduled.getTime(),
      language: "en",
      repeat: item?.repeat ?? "None",
      enabled: true,
    });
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
      commitReminder(validated.trimmedTitle, validated.trimmedDescription);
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

  const daysInMonth = new Date(calYear, calMonth + 1, 0).getDate();
  const firstWeekday = new Date(calYear, calMonth, 1).getDay();
  const monthLabel = new Intl.DateTimeFormat("en-US", {
    month: "long",
    year: "numeric",
  }).format(new Date(calYear, calMonth, 1));

  return (
    <div className="flex min-h-screen flex-col bg-[#FADFB6]">
      <header className="mx-auto flex w-full max-w-3xl items-center gap-2 px-5 pt-6 pb-3 md:px-8">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back"
          className="flex h-11 w-11 items-center justify-center rounded-xl text-black transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-black"
        >
          <ChevronLeft className="h-7 w-7" />
        </button>
        <h1 className="text-[27px] font-bold tracking-tight text-black">
          {item ? "Edit Reminder" : "Add Reminder"}
        </h1>
      </header>

      <main className="mx-auto w-full max-w-3xl flex-1 px-5 pt-3 pb-10 md:px-8">
        <form onSubmit={handleSubmit} className="space-y-5">
          <div>
            <label
              htmlFor="reminder-title"
              className="block text-[14px] font-bold text-black"
            >
              Reminder Name
            </label>
            <input
              id="reminder-title"
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="e.g. Electricity bill"
              className="mt-1.5 min-h-[52px] w-full rounded-xl border-[1.5px] border-black bg-transparent px-3.5 text-[15px] text-black placeholder:text-black/55 focus:border-black focus:outline-none"
            />
          </div>

          <div>
            <label
              htmlFor="reminder-description"
              className="block text-[14px] font-bold text-black"
            >
              What says in call
            </label>
            <textarea
              id="reminder-description"
              rows={3}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Write what you want to hear during the call"
              className="mt-1.5 min-h-[104px] w-full resize-y rounded-xl border-[1.5px] border-black bg-transparent p-3.5 text-[15px] text-black placeholder:text-black/55 focus:border-black focus:outline-none"
            />
          </div>

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label className="block text-[14px] font-bold text-black">
                Date
              </label>
              <button
                type="button"
                onClick={openCalendar}
                className="font-mono-tabular mt-1.5 flex min-h-[48px] w-full items-center rounded-[14px] border-[1.5px] border-black bg-transparent px-3.5 text-left text-sm font-medium text-black transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-black"
              >
                {formatDisplayDate(dateStr)}
              </button>
            </div>

            <div>
              <label className="block text-[14px] font-bold text-black">
                Time
              </label>
              <button
                type="button"
                onClick={openTimeWheel}
                className="font-mono-tabular mt-1.5 flex min-h-[48px] w-full items-center rounded-[14px] border-[1.5px] border-black bg-transparent px-3.5 text-left text-sm font-medium text-black transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-black"
              >
                {formatDisplayTime(timeStr)}
              </button>
            </div>
          </div>

          <div
            ref={sliderTrackRef}
            aria-label={item ? "Swipe to Edit Reminder" : "Swipe to Add Reminder"}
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
                ? item
                  ? "Edit Reminder"
                  : "Add Reminder"
                : slideStatus === "waiting"
                ? item
                  ? "Updating..."
                  : "Adding..."
                : item
                ? "Reminder updated"
                : "Reminder added"}
            </span>

            <div
              role="slider"
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={
                slideStatus === "idle" ? Math.round(dragProgress * 100) : 100
              }
              aria-label={
                item
                  ? "Swipe right to edit reminder"
                  : "Swipe right to add reminder"
              }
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
        </form>
      </main>

      {calendarOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Choose date"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-xs"
        >
          <div className="w-full max-w-sm rounded-[22px] border-[1.5px] border-black bg-[#FADFB6] p-5 shadow-xl">
            <div className="flex items-center justify-between pb-3">
              <button
                type="button"
                aria-label="Previous month"
                onClick={() => {
                  if (calMonth === 0) {
                    setCalMonth(11);
                    setCalYear((y) => y - 1);
                  } else {
                    setCalMonth((m) => m - 1);
                  }
                }}
                className="flex h-9 w-9 items-center justify-center rounded-lg border border-black/40 text-black hover:bg-black/5"
              >
                <ChevronLeft className="h-5 w-5" />
              </button>
              <span className="text-base font-bold text-black">
                {monthLabel}
              </span>
              <button
                type="button"
                aria-label="Next month"
                onClick={() => {
                  if (calMonth === 11) {
                    setCalMonth(0);
                    setCalYear((y) => y + 1);
                  } else {
                    setCalMonth((m) => m + 1);
                  }
                }}
                className="flex h-9 w-9 items-center justify-center rounded-lg border border-black/40 text-black hover:bg-black/5"
              >
                <ChevronRight className="h-5 w-5" />
              </button>
            </div>

            <div className="grid grid-cols-7 gap-1 text-center text-xs font-bold text-black/70">
              {WEEKDAYS.map((wd) => (
                <div key={wd} className="py-1">
                  {wd}
                </div>
              ))}
            </div>

            <div className="mt-1 grid grid-cols-7 gap-1 text-center">
              {Array.from({ length: firstWeekday }).map((_, i) => (
                <div key={`empty-${i}`} className="h-9" />
              ))}
              {Array.from({ length: daysInMonth }, (_, i) => i + 1).map(
                (dayNum) => {
                  const candidate = `${calYear}-${String(calMonth + 1).padStart(
                    2,
                    "0"
                  )}-${String(dayNum).padStart(2, "0")}`;
                  const isSelected = candidate === dateStr;
                  return (
                    <button
                      key={dayNum}
                      type="button"
                      onClick={() => {
                        setDateStr(candidate);
                        setCalendarOpen(false);
                      }}
                      className={`font-mono-tabular flex h-9 items-center justify-center rounded-lg text-sm font-semibold transition-colors ${
                        isSelected
                          ? "bg-black text-[#FADFB6]"
                          : "text-black hover:bg-black/10"
                      }`}
                    >
                      {dayNum}
                    </button>
                  );
                }
              )}
            </div>

            <button
              type="button"
              onClick={() => setCalendarOpen(false)}
              className="mt-4 min-h-[42px] w-full rounded-xl border-[1.5px] border-black text-sm font-semibold text-black hover:bg-black/5"
            >
              Cancel
            </button>
          </div>
        </div>
      )}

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
                  const next = format12To24(
                    HOURS_12[wheelHourIdx] ?? 8,
                    MINUTES_60[wheelMinIdx] ?? 0,
                    PERIODS[wheelPeriodIdx] ?? "AM"
                  );
                  setTimeStr(next);
                  setTimeWheelOpen(false);
                }}
                className="min-h-[44px] flex-1 rounded-xl bg-black text-sm font-semibold text-[#FADFB6] hover:opacity-90"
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
