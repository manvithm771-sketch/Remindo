import { useState } from "react";
import { CalendarDays, ChevronLeft, ChevronRight } from "lucide-react";
import type { TodoItem } from "../types/reminder";
import { TodoTaskCard, type TodoCardStatus } from "./TodoTaskCard";

interface TodoCalendarViewProps {
  todos: TodoItem[];
  onBack: () => void;
}

const WEEKDAYS = ["Su", "Mo", "Tu", "We", "Th", "Fr", "Sa"];

function toDateKey(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  const d = String(date.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

export function TodoCalendarView({ todos, onBack }: TodoCalendarViewProps) {
  const today = new Date();
  const [selectedDateKey, setSelectedDateKey] = useState<string>(() =>
    toDateKey(today)
  );
  const [calYear, setCalYear] = useState(() => today.getFullYear());
  const [calMonth, setCalMonth] = useState(() => today.getMonth());

  const tasksByDate = new Map<string, TodoItem[]>();
  for (const item of todos) {
    if (item.dueAt === undefined) continue;
    const key = toDateKey(new Date(item.dueAt));
    const list = tasksByDate.get(key);
    if (list) {
      list.push(item);
    } else {
      tasksByDate.set(key, [item]);
    }
  }

  const selectedTasks = tasksByDate.get(selectedDateKey) ?? [];
  const daysInMonth = new Date(calYear, calMonth + 1, 0).getDate();
  const firstWeekday = new Date(calYear, calMonth, 1).getDay();
  const monthLabel = new Intl.DateTimeFormat("en-US", {
    month: "long",
    year: "numeric",
  }).format(new Date(calYear, calMonth, 1));

  const startOfToday = new Date(
    today.getFullYear(),
    today.getMonth(),
    today.getDate()
  ).getTime();

  return (
    <div className="flex min-h-screen flex-col bg-[#F5FAF7] bg-[radial-gradient(circle_at_68%_12%,rgba(182,226,207,0.55),rgba(246,251,249,1)_52%)] text-[#1E2523]">
      <header className="mx-auto flex w-full max-w-3xl items-center justify-between gap-3 pl-1 pr-5 pt-3 pb-1 md:pl-2 md:pr-8">
        <div className="flex min-w-0 items-center gap-1">
          <button
            type="button"
            onClick={onBack}
            aria-label="Back"
            className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl text-[#1E2523] transition-colors hover:bg-[#4E9D80]/12 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#4E9D80]"
          >
            <ChevronLeft className="h-7 w-7" />
          </button>
          <div className="min-w-0">
            <h1 className="truncate text-[27px] font-bold tracking-tight text-[#1E2523]">
              To do list Calendar
            </h1>
          </div>
        </div>
      </header>

      <main className="mx-auto flex w-full max-w-3xl flex-1 flex-col px-5 pt-0 pb-10 md:px-8">
        <section aria-label="Calendar" className="pt-1 pb-2">
          <div className="flex items-center justify-center gap-1 pb-2">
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
              className="flex h-8 w-8 items-center justify-center rounded-full bg-transparent text-[#1E2523] transition-colors hover:bg-transparent"
            >
              <ChevronLeft className="h-5 w-5" />
            </button>
            <span className="min-w-[142px] text-center text-base font-bold text-[#1E2523]">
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
              className="flex h-9 w-9 items-center justify-center rounded-xl border border-[#4E9D80]/30 bg-[#E6F4EE]/70 text-[#1E2523] transition-colors hover:bg-[#E6F4EE]"
            >
              <ChevronRight className="h-5 w-5" />
            </button>
          </div>

          <div className="grid grid-cols-7 gap-1 text-center text-xs font-bold text-[#66736E]">
            {WEEKDAYS.map((wd) => (
              <div key={wd} className="py-1">
                {wd}
              </div>
            ))}
          </div>

          <div className="mt-1 grid grid-cols-7 gap-1 text-center">
            {Array.from({ length: firstWeekday }).map((_, i) => (
              <div key={`empty-${i}`} className="h-11" />
            ))}
            {Array.from({ length: daysInMonth }, (_, i) => i + 1).map(
              (dayNum) => {
                const candidate = `${calYear}-${String(calMonth + 1).padStart(
                  2,
                  "0"
                )}-${String(dayNum).padStart(2, "0")}`;
                const isSelected = candidate === selectedDateKey;
                const taskCount = tasksByDate.get(candidate)?.length ?? 0;

                return (
                  <button
                    key={dayNum}
                    type="button"
                    onClick={() => setSelectedDateKey(candidate)}
                    className={`font-mono-tabular relative flex h-11 flex-col items-center justify-center rounded-xl text-sm font-semibold transition-colors ${
                      isSelected
                        ? "bg-[#4E9D80] text-white shadow-xs"
                        : "text-[#1E2523] hover:bg-[#E6F4EE]"
                    }`}
                  >
                    <span>{dayNum}</span>
                    {taskCount > 0 && (
                      <span
                        className={`mt-0.5 text-[10px] font-bold leading-none ${
                          isSelected ? "text-white/95" : "text-[#4E9D80]"
                        }`}
                      >
                        {taskCount}
                      </span>
                    )}
                  </button>
                );
              }
            )}
          </div>
        </section>

        <section
          aria-label="Tasks on selected date"
          className="mt-4 flex flex-1 flex-col"
        >
          {selectedTasks.length === 0 ? (
            <div className="flex flex-1 flex-col items-center justify-center py-12 text-center">
              <div className="flex h-12 w-12 items-center justify-center rounded-full border border-[#4E9D80]/30 bg-[#E6F4EE] text-[#2A3330]">
                <CalendarDays className="h-5 w-5" />
              </div>
              <p className="mt-3 text-base font-bold text-[#1E2523]">
                No tasks on this day
              </p>
            </div>
          ) : (
            <ul className="space-y-3.5">
              {selectedTasks.map((item, index) => {
                const status: TodoCardStatus = item.completed
                  ? "Completed"
                  : (item.dueAt ?? item.createdAt) < startOfToday
                    ? "Missed"
                    : "Pending";
                return (
                  <TodoTaskCard
                    key={item.id}
                    item={item}
                    index={index}
                    status={status}
                  />
                );
              })}
            </ul>
          )}
        </section>
      </main>
    </div>
  );
}
