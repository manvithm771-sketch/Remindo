import { ChevronLeft, Plus } from "lucide-react";
import type { ReminderItem } from "../types/reminder";
import { BrushStrokeRow } from "./BrushStrokeRow";

interface RemindersListViewProps {
  reminders: ReminderItem[];
  onBack: () => void;
  onCreate: () => void;
  onEdit: (item: ReminderItem) => void;
  onToggleEnabled: (id: string, enabled: boolean) => void;
  onDelete: (id: string) => void;
}

function formatFullDateTime(timeMillis: number): string {
  const date = new Date(timeMillis);
  const datePart = new Intl.DateTimeFormat("en-US", {
    weekday: "short",
    day: "numeric",
    month: "short",
  }).format(date);
  const timePart = new Intl.DateTimeFormat("en-US", {
    hour: "numeric",
    minute: "2-digit",
    hour12: true,
  }).format(date);
  return `${datePart}  •  ${timePart}`;
}

export function RemindersListView({
  reminders,
  onBack,
  onCreate,
  onEdit,
  onToggleEnabled,
  onDelete,
}: RemindersListViewProps) {
  const sorted = [...reminders].sort((a, b) => a.timeMillis - b.timeMillis);

  return (
    <div className="automation-paper-bg flex min-h-[calc(100vh-80px)] flex-col">
      <header className="mx-auto w-full max-w-3xl pl-1 pr-5 pt-6 pb-3 md:pl-2 md:pr-8">
        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={onBack}
            aria-label="Back"
            className="flex h-11 w-11 items-center justify-center rounded-xl text-[#19191D] transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#3478F6]"
          >
            <ChevronLeft className="h-7 w-7" />
          </button>
          <h1 className="text-[27px] font-bold tracking-tight text-[#19191D]">
            Reminders
          </h1>
        </div>
        <p className="mt-1 pl-4 text-sm text-[#7E7E86] md:pl-6">
          Manage every reminder in one place.
        </p>
      </header>

      <main className="mx-auto w-full max-w-3xl flex-1 space-y-4 px-5 pt-3 pb-28 md:px-8">
        <button
          type="button"
          onClick={onCreate}
          className="flex min-h-[48px] w-full items-center justify-center gap-2 rounded-[14px] bg-[#3478F6] px-4 py-2.5 text-sm font-medium text-white shadow-xs transition-opacity hover:opacity-95 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#19191D]"
        >
          <Plus className="h-4 w-4" />
          <span>Create reminder</span>
        </button>

        {sorted.length === 0 ? (
          <div className="rounded-[18px] border border-[#E5E4EA] bg-[#F3E9D9] p-5 shadow-xs">
            <p className="text-lg font-bold text-[#19191D]">No reminders yet</p>
            <p className="mt-1.5 text-[13px] text-[#7E7E86]">
              Add a reminder and choose when your call should arrive.
            </p>
          </div>
        ) : (
          <div className="space-y-4">
            {sorted.map((item, index) => (
              <div key={item.id} className="space-y-2">
                <BrushStrokeRow
                  index={index}
                  title={item.title}
                  subtitle={formatFullDateTime(item.timeMillis)}
                  onClick={() => onEdit(item)}
                />

                <div className="flex items-center justify-between gap-3 pl-12">
                  <div className="flex items-center gap-2 text-xs font-medium text-[#19191D]/70">
                    <span>{item.repeat === "None" ? "One-time" : item.repeat}</span>
                    <span aria-hidden="true">·</span>
                    <span>{item.enabled ? "Active" : "Paused"}</span>
                  </div>

                  <div className="flex items-center gap-2">
                    <label className="relative inline-flex min-h-[40px] min-w-[48px] cursor-pointer items-center justify-end">
                      <input
                        type="checkbox"
                        checked={item.enabled}
                        onChange={(e) => onToggleEnabled(item.id, e.target.checked)}
                        aria-label={`Toggle ${item.title}`}
                        className="peer sr-only"
                      />
                      <span className="h-7 w-12 rounded-full bg-[#7E7E86]/40 transition-colors peer-checked:bg-[#3478F6] peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-[#3478F6]" />
                      <span className="pointer-events-none absolute right-6 h-5 w-5 rounded-full bg-white shadow-xs transition-transform peer-checked:translate-x-5" />
                    </label>

                    <button
                      type="button"
                      onClick={() => onEdit(item)}
                      className="min-h-[40px] rounded-[12px] border border-[#E5E4EA] bg-[#F3E9D9] px-3.5 py-1.5 text-xs font-medium text-[#19191D] transition-colors hover:bg-white/80"
                    >
                      Edit
                    </button>
                    <button
                      type="button"
                      onClick={() => onDelete(item.id)}
                      className="min-h-[40px] rounded-[12px] border border-[#E5E4EA] bg-[#F3E9D9] px-3.5 py-1.5 text-xs font-medium text-[#19191D] transition-colors hover:bg-white/80"
                    >
                      Delete
                    </button>
                  </div>
                </div>
              </div>
            ))}
          </div>
        )}
      </main>
    </div>
  );
}
