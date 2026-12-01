import { useMemo, useState } from "react";
import { CalendarDays, ChevronLeft, ChevronRight } from "lucide-react";
import type { AutomationItem, ReminderItem } from "../types/reminder";
import { formatAutomationDaysLabel } from "../services/storage";

interface RemindersCalendarViewProps {
  reminders: ReminderItem[];
  automations: AutomationItem[];
  onBack: () => void;
}

type CalendarEntry = {
  id: string;
  title: string;
  time: string;
  kind: string;
  enabled: boolean;
};

const WEEKDAYS = ["Su", "Mo", "Tu", "We", "Th", "Fr", "Sa"];

function dateKey(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
}

function timeLabel(hour: number, minute: number): string {
  const d = new Date();
  d.setHours(hour, minute, 0, 0);
  return new Intl.DateTimeFormat("en-US", { hour: "numeric", minute: "2-digit", hour12: true }).format(d);
}

function occursOnAutomation(item: AutomationItem, date: Date): boolean {
  const start = new Date(item.startAt ?? 0);
  start.setHours(0, 0, 0, 0);
  const day = new Date(date);
  day.setHours(0, 0, 0, 0);
  if (day.getTime() < start.getTime()) return false;
  if (!item.days || item.days.length === 0 || item.days.length >= 7) return true;
  return item.days.includes(date.getDay());
}

function occursOnReminder(item: ReminderItem, date: Date): boolean {
  const occurrenceStart = new Date(item.startAt ?? item.timeMillis);
  occurrenceStart.setHours(0, 0, 0, 0);
  const day = new Date(date);
  day.setHours(0, 0, 0, 0);
  if (day.getTime() < occurrenceStart.getTime()) return false;
  if (item.repeat === "Daily") return true;
  if (item.repeat === "Weekly") return day.getDay() === new Date(item.startAt ?? item.timeMillis).getDay();
  return dateKey(new Date(item.timeMillis)) === dateKey(date);
}

export function RemindersCalendarView({ reminders, automations, onBack }: RemindersCalendarViewProps) {
  const today = new Date();
  const [selectedDateKey, setSelectedDateKey] = useState(() => dateKey(today));
  const [calYear, setCalYear] = useState(() => today.getFullYear());
  const [calMonth, setCalMonth] = useState(() => today.getMonth());

  const entriesByDate = useMemo(() => {
    const map = new Map<string, CalendarEntry[]>();
    const add = (key: string, entry: CalendarEntry) => {
      const list = map.get(key) ?? [];
      list.push(entry);
      map.set(key, list);
    };
    const daysInMonth = new Date(calYear, calMonth + 1, 0).getDate();
    for (let dayNum = 1; dayNum <= daysInMonth; dayNum++) {
      const date = new Date(calYear, calMonth, dayNum);
      const key = dateKey(date);
      for (const item of reminders) {
        if (!occursOnReminder(item, date)) continue;
        const when = new Date(item.timeMillis);
        add(key, {
          id: item.id,
          title: item.title,
          time: timeLabel(when.getHours(), when.getMinutes()),
          kind: "Normal reminder",
          enabled: item.enabled,
        });
      }
      for (const item of automations) {
        if (!occursOnAutomation(item, date)) continue;
        const kind = item.type === "WEATHER"
          ? "Weather"
          : item.category === "tablets"
            ? "Tablet"
            : item.category === "hydration"
              ? "Hydration"
              : "Auto reminder";
        add(key, {
          id: item.id,
          title: item.title,
          time: timeLabel(item.hour, item.minute),
          kind,
          enabled: item.enabled,
        });
      }
    }
    for (const list of map.values()) list.sort((a, b) => a.time.localeCompare(b.time));
    return map;
  }, [reminders, automations, calYear, calMonth]);

  const selectedEntries = entriesByDate.get(selectedDateKey) ?? [];
  const daysInMonth = new Date(calYear, calMonth + 1, 0).getDate();
  const firstWeekday = new Date(calYear, calMonth, 1).getDay();
  const monthLabel = new Intl.DateTimeFormat("en-US", { month: "long", year: "numeric" }).format(new Date(calYear, calMonth, 1));

  return (
    <div className="flex min-h-screen flex-col bg-[#F5FAF7] bg-[radial-gradient(circle_at_68%_12%,rgba(182,226,207,0.55),rgba(246,251,249,1)_52%)] text-[#1E2523]">
      <header className="mx-auto flex w-full max-w-3xl items-center justify-between gap-3 pl-1 pr-5 pt-3 pb-1 md:pl-2 md:pr-8">
        <div className="flex min-w-0 items-center gap-1">
          <button type="button" onClick={onBack} aria-label="Back" className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl text-[#1E2523] transition-colors hover:bg-[#4E9D80]/12">
            <ChevronLeft className="h-7 w-7" />
          </button>
          <h1 className="truncate text-[27px] font-bold tracking-tight text-[#1E2523]">Reminders Calendar</h1>
        </div>
      </header>

      <main className="mx-auto flex w-full max-w-3xl flex-1 flex-col px-5 pt-0 pb-10 md:px-8">
        <section aria-label="Calendar" className="pt-1 pb-2">
          <div className="flex items-center justify-between pb-2">
            <button type="button" aria-label="Previous month" onClick={() => {
              if (calMonth === 0) { setCalMonth(11); setCalYear(y => y - 1); }
              else setCalMonth(m => m - 1);
            }} className="flex h-9 w-9 items-center justify-center rounded-xl border border-[#4E9D80]/30 bg-[#E6F4EE]/70 text-[#1E2523]">
              <ChevronLeft className="h-5 w-5" />
            </button>
            <span className="text-base font-bold text-[#1E2523]">{monthLabel}</span>
            <button type="button" aria-label="Next month" onClick={() => {
              if (calMonth === 11) { setCalMonth(0); setCalYear(y => y + 1); }
              else setCalMonth(m => m + 1);
            }} className="flex h-9 w-9 items-center justify-center rounded-xl border border-[#4E9D80]/30 bg-[#E6F4EE]/70 text-[#1E2523]">
              <ChevronRight className="h-5 w-5" />
            </button>
          </div>

          <div className="grid grid-cols-7 gap-1 text-center text-xs font-bold text-[#66736E]">
            {WEEKDAYS.map(wd => <div key={wd} className="py-1">{wd}</div>)}
          </div>
          <div className="mt-1 grid grid-cols-7 gap-1 text-center">
            {Array.from({ length: firstWeekday }).map((_, i) => <div key={`empty-${i}`} className="h-11" />)}
            {Array.from({ length: daysInMonth }, (_, i) => i + 1).map(dayNum => {
              const key = dateKey(new Date(calYear, calMonth, dayNum));
              const selected = key === selectedDateKey;
              const count = entriesByDate.get(key)?.length ?? 0;
              return (
                <button key={key} type="button" onClick={() => setSelectedDateKey(key)}
                  className={`font-mono-tabular relative flex h-11 flex-col items-center justify-center rounded-xl text-sm font-semibold transition-colors ${selected ? "bg-[#4E9D80] text-white shadow-xs" : "text-[#1E2523] hover:bg-[#E6F4EE]"}`}>
                  <span>{dayNum}</span>
                  {count > 0 && <span className={`mt-0.5 text-[10px] font-bold leading-none ${selected ? "text-white/95" : "text-[#4E9D80]"}`}>{count}</span>}
                </button>
              );
            })}
          </div>
        </section>

        <section aria-label="Reminders on selected date" className="mt-4 flex flex-1 flex-col">
          {selectedEntries.length === 0 ? (
            <div className="flex flex-1 flex-col items-center justify-center py-12 text-center">
              <div className="flex h-12 w-12 items-center justify-center rounded-full border border-[#4E9D80]/30 bg-[#E6F4EE] text-[#2A3330]">
                <CalendarDays className="h-5 w-5" />
              </div>
              <p className="mt-3 text-base font-bold text-[#1E2523]">No reminders on this day</p>
            </div>
          ) : (
            <ul className="space-y-3">
              {selectedEntries.map((entry, index) => (
                <li key={`${entry.id}-${index}`} className={`rounded-2xl border border-[#4E9D80]/25 bg-[#E6F4EE]/85 px-4 py-3 shadow-sm ${entry.enabled ? "" : "opacity-55"}`}>
                  <div className="flex items-center justify-between gap-3">
                    <div className="min-w-0">
                      <p className="truncate text-[15px] font-bold text-[#1E2523]">{entry.title}</p>
                      <p className="mt-1 text-xs font-medium text-[#66736E]">{entry.kind}{entry.enabled ? "" : " · Paused"}</p>
                    </div>
                    <span className="shrink-0 text-sm font-semibold text-[#1E2523]">{entry.time}</span>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </section>
      </main>
    </div>
  );
}
