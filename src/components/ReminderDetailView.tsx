import { ChevronLeft, Pencil, Trash2 } from "lucide-react";
import type { ReminderItem } from "../types/reminder";
import { BrushStrokeRow } from "./BrushStrokeRow";

interface ReminderDetailViewProps {
  item: ReminderItem;
  index: number;
  onBack: () => void;
  onEdit: (item: ReminderItem) => void;
  onDelete: (id: string) => void;
}

function formatDate(timeMillis: number): string {
  const d = new Date(timeMillis);
  const weekday = new Intl.DateTimeFormat("en-US", { weekday: "short" }).format(d);
  const month = new Intl.DateTimeFormat("en-US", { month: "short" }).format(d);
  const day = d.getDate();
  const year = d.getFullYear();
  return `${weekday}, ${month} ${day} ${year}`;
}

function formatTime(timeMillis: number): string {
  return new Intl.DateTimeFormat("en-US", {
    hour: "numeric",
    minute: "2-digit",
    hour12: true,
  }).format(new Date(timeMillis));
}

export function ReminderDetailView({
  item,
  index,
  onBack,
  onEdit,
  onDelete,
}: ReminderDetailViewProps) {
  return (
    <div className="automation-paper-bg flex min-h-screen flex-col">
      <header className="mx-auto flex w-full max-w-3xl items-center gap-2 px-5 pt-6 pb-3 md:px-8">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back"
          className="flex h-11 w-11 items-center justify-center rounded-xl text-[#19191D] transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#3478F6]"
        >
          <ChevronLeft className="h-7 w-7" />
        </button>
        <h1 className="text-[27px] font-bold tracking-tight text-[#19191D]">
          Reminder details
        </h1>
      </header>

      <main className="mx-auto w-full max-w-3xl flex-1 space-y-5 px-5 pt-3 pb-10 md:px-8">
        <BrushStrokeRow
          index={index}
          title={item.title}
          subtitle={formatTime(item.timeMillis)}
        />

        <div className="rounded-[18px] border border-[#E5E4EA] bg-[#F3E9D9] p-5 shadow-xs space-y-4">
          <div>
            <p className="text-[12px] font-bold tracking-wide text-[#7E7E86]">
              CALL MESSAGE
            </p>
            <p className="mt-1.5 text-[16px] leading-relaxed text-[#19191D]">
              {item.description || "No description added."}
            </p>
          </div>

          <div className="h-px bg-[#E5E4EA]" />

          <div className="grid grid-cols-2 gap-4">
            <div>
              <p className="text-[12px] font-bold tracking-wide text-[#7E7E86]">
                DATE
              </p>
              <p className="font-mono-tabular mt-1 text-[15px] font-medium text-[#19191D]">
                {formatDate(item.timeMillis)}
              </p>
            </div>

            <div>
              <p className="text-[12px] font-bold tracking-wide text-[#7E7E86]">
                TIME
              </p>
              <p className="font-mono-tabular mt-1 text-[15px] font-medium text-[#19191D]">
                {formatTime(item.timeMillis)}
              </p>
            </div>
          </div>
        </div>

        <div className="space-y-3">
          <button
            type="button"
            onClick={() => onEdit(item)}
            className="flex min-h-[48px] w-full items-center justify-center gap-2 rounded-[14px] bg-[#F97316] px-4 py-3 text-sm font-medium text-white shadow-xs transition-colors hover:bg-[#EA580C] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#19191D]"
          >
            <Pencil className="h-4 w-4" />
            <span>Edit Reminder</span>
          </button>

          <button
            type="button"
            onClick={() => onDelete(item.id)}
            className="flex min-h-[48px] w-full items-center justify-center gap-2 rounded-[14px] border border-[#E5E4EA] bg-[#F3E9D9] px-4 py-3 text-sm font-medium text-[#B95B1F] shadow-xs transition-colors hover:bg-white/80 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#19191D]"
          >
            <Trash2 className="h-4 w-4" />
            <span>Delete reminder</span>
          </button>
        </div>
      </main>
    </div>
  );
}
