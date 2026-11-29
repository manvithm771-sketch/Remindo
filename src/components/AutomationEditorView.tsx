import { useMemo, useState } from "react";
import { ChevronLeft, ChevronRight, Plus } from "lucide-react";
import { formatAutomationDaysLabel } from "../services/storage";
import type { AutomationItem } from "../types/reminder";
import { BrushStrokeRow } from "./BrushStrokeRow";

interface AutomationEditorViewProps {
  presetKind: "tablets" | "auto" | "hydration";
  automations: AutomationItem[];
  onBack: () => void;
  onAddItem: () => void;
  onEditItem: (item: AutomationItem) => void;
}

const WEEKDAY_INITIALS = ["M", "T", "W", "T", "F", "S", "S"];

function formatTime12(hour: number, minute: number): string {
  const d = new Date();
  d.setHours(hour, minute, 0, 0);
  return new Intl.DateTimeFormat("en-US", {
    hour: "numeric",
    minute: "2-digit",
    hour12: true,
  }).format(d);
}

interface CalendarCell {
  day: number;
  inCurrentMonth: boolean;
  dateKey: string;
}

function buildCalendarCells(year: number, month: number): CalendarCell[] {
  const firstDay = new Date(year, month, 1);
  // Monday = 0 ... Sunday = 6
  const startOffset = (firstDay.getDay() + 6) % 7;
  const daysInMonth = new Date(year, month + 1, 0).getDate();
  const prevMonthDays = new Date(year, month, 0).getDate();

  const cells: CalendarCell[] = [];
  for (let i = startOffset - 1; i >= 0; i--) {
    const d = prevMonthDays - i;
    const prevDate = new Date(year, month - 1, d);
    cells.push({
      day: d,
      inCurrentMonth: false,
      dateKey: `${prevDate.getFullYear()}-${prevDate.getMonth()}-${d}`,
    });
  }

  for (let d = 1; d <= daysInMonth; d++) {
    cells.push({
      day: d,
      inCurrentMonth: true,
      dateKey: `${year}-${month}-${d}`,
    });
  }

  const remainder = cells.length % 7;
  if (remainder !== 0) {
    const trailing = 7 - remainder;
    for (let d = 1; d <= trailing; d++) {
      const nextDate = new Date(year, month + 1, d);
      cells.push({
        day: d,
        inCurrentMonth: false,
        dateKey: `${nextDate.getFullYear()}-${nextDate.getMonth()}-${d}`,
      });
    }
  }
  return cells;
}

export function AutomationEditorView({
  presetKind,
  automations,
  onBack,
  onAddItem,
  onEditItem,
}: AutomationEditorViewProps) {
  const isTablets = presetKind === "tablets";
  const isHydration = presetKind === "hydration";
  const today = useMemo(() => new Date(), []);

  const [calYear, setCalYear] = useState(() => today.getFullYear());
  const [calMonth, setCalMonth] = useState(() => today.getMonth());
  const [selectedDay, setSelectedDay] = useState(() => today.getDate());

  const sectionItems = useMemo(() => {
    return automations
      .filter(
        (a) => a.type === "REMINDER" && (a.category ?? "auto") === presetKind
      )
      .sort((a, b) =>
        a.hour !== b.hour ? a.hour - b.hour : a.minute - b.minute
      );
  }, [automations, presetKind]);

  const calendarCells = useMemo(
    () => buildCalendarCells(calYear, calMonth),
    [calYear, calMonth]
  );

  const monthTitle = useMemo(() => {
    return new Intl.DateTimeFormat("en-US", {
      month: "long",
      year: "numeric",
    }).format(new Date(calYear, calMonth, 1));
  }, [calYear, calMonth]);

  const goPrevMonth = () => {
    if (calMonth === 0) {
      setCalMonth(11);
      setCalYear((y) => y - 1);
    } else {
      setCalMonth((m) => m - 1);
    }
    setSelectedDay(1);
  };

  const goNextMonth = () => {
    if (calMonth === 11) {
      setCalMonth(0);
      setCalYear((y) => y + 1);
    } else {
      setCalMonth((m) => m + 1);
    }
    setSelectedDay(1);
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
            className="absolute left-1 flex h-11 w-11 items-center justify-center rounded-xl text-[#2A3330] transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#4E9D80]"
          >
            <ChevronLeft className="h-6 w-6" />
          </button>
          <h1 className="text-[18px] font-medium tracking-tight text-[#1E2523]">
            {isTablets
              ? "Tablets Reminder"
              : isHydration
                ? "Hydration Reminder"
                : "Auto Reminder"}
          </h1>
        </header>

        {/* Month Controls */}
        <div className="flex items-center justify-end px-5 pt-0.5 pb-2.5">
          <div className="flex items-center gap-2 text-[13.5px] font-medium text-[#2A3330]">
            <button
              type="button"
              onClick={goPrevMonth}
              aria-label="Previous month"
              className="flex h-7 w-7 items-center justify-center rounded-full text-[#2A3330]/75 transition-colors hover:bg-[#4E9D80]/15"
            >
              <ChevronLeft className="h-4 w-4" />
            </button>
            <span className="min-w-[98px] text-center">{monthTitle}</span>
            <button
              type="button"
              onClick={goNextMonth}
              aria-label="Next month"
              className="flex h-7 w-7 items-center justify-center rounded-full text-[#2A3330]/75 transition-colors hover:bg-[#4E9D80]/15"
            >
              <ChevronRight className="h-4 w-4" />
            </button>
          </div>
        </div>

        {/* Calendar Grid */}
        <section aria-label="Calendar" className="px-4 pb-4">
          <div className="grid grid-cols-7 text-center text-[12px] font-medium text-[#2A3330]">
            {WEEKDAY_INITIALS.map((wd, idx) => (
              <div key={`${wd}-${idx}`} className="py-1">
                {wd}
              </div>
            ))}
          </div>

          <div className="mt-0.5 grid grid-cols-7 gap-y-1 text-center">
            {calendarCells.map((cell) => {
              const isSelected = cell.inCurrentMonth && cell.day === selectedDay;
              return (
                <div
                  key={cell.dateKey}
                  className="flex items-center justify-center"
                >
                  <button
                    type="button"
                    disabled={!cell.inCurrentMonth}
                    onClick={() => {
                      if (cell.inCurrentMonth) setSelectedDay(cell.day);
                    }}
                    className={`font-mono-tabular flex h-8 w-8 items-center justify-center rounded-full text-[13.5px] transition-all ${
                      isSelected
                        ? "bg-[#4E9D80] font-semibold text-white shadow-[0_0_0_4px_rgba(78,157,128,0.18)]"
                        : cell.inCurrentMonth
                        ? "font-normal text-[#2C312F] hover:bg-[#4E9D80]/12"
                        : "cursor-default font-normal text-[#BCC5C1]"
                    }`}
                  >
                    {cell.day}
                  </button>
                </div>
              );
            })}
          </div>
        </section>

        {/* Orange Add Button after Calendar */}
        <div className="px-5 pb-4">
          <button
            type="button"
            onClick={onAddItem}
            className="flex min-h-[50px] w-full items-center justify-center gap-2 rounded-[24px] bg-[#F97316] px-5 py-3 text-[15px] font-semibold text-white shadow-sm transition-colors hover:bg-[#EA580C] active:scale-[0.99] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#1E2523]"
          >
            <Plus className="h-5 w-5 stroke-[2.5]" />
            <span>
              {isTablets
                ? "Add Tablet Reminder"
                : isHydration
                  ? "Add Hydration Reminder"
                  : "Add Auto Reminder"}
            </span>
          </button>
        </div>

        {/* Bottom Frosted Mint Reminder Sheet */}
        <section className="flex flex-1 flex-col rounded-t-[30px] border-t border-white/80 bg-[#E6F4EE] bg-[radial-gradient(circle_at_72%_0%,rgba(164,214,192,0.78),rgba(232,245,239,0.92)_56%,rgba(247,251,249,0.98)_100%)] px-2.5 pt-5 pb-8 shadow-[0_-6px_26px_rgba(46,96,76,0.06)]">
          <div className="space-y-4">
            {sectionItems.map((item, index) => {
              const dayLabel =
                isTablets && item.mealTiming?.trim()
                  ? item.mealTiming.trim()
                  : isTablets || isHydration
                    ? "Every day"
                    : formatAutomationDaysLabel(item.days);
              const rightLabel = `${dayLabel}\n${formatTime12(item.hour, item.minute)}`;
              return (
                <div
                  key={item.id}
                  className={item.enabled ? undefined : "opacity-60"}
                >
                  <BrushStrokeRow
                    index={index}
                    title={item.title}
                    subtitle={rightLabel}
                    showSerialNumber={false}
                    onClick={() => onEditItem(item)}
                  />
                </div>
              );
            })}
          </div>
        </section>
      </div>
    </div>
  );
}
