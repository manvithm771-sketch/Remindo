import { ChevronLeft, History } from "lucide-react";
import type { CallHistoryItem } from "../types/reminder";

interface CallHistoryViewProps {
  history: CallHistoryItem[];
  onBack: () => void;
}

function formatCallTimestamp(timestamp: number): string {
  const date = new Date(timestamp);
  const now = new Date();
  const sameDay =
    date.getFullYear() === now.getFullYear() &&
    date.getMonth() === now.getMonth() &&
    date.getDate() === now.getDate();

  const yesterday = new Date(now);
  yesterday.setDate(now.getDate() - 1);
  const isYesterday =
    date.getFullYear() === yesterday.getFullYear() &&
    date.getMonth() === yesterday.getMonth() &&
    date.getDate() === yesterday.getDate();

  const time = new Intl.DateTimeFormat("en-US", {
    hour: "numeric",
    minute: "2-digit",
    hour12: true,
  }).format(date);

  if (sameDay) return `Today ${time}`;
  if (isYesterday) return `Yesterday ${time}`;

  const day = new Intl.DateTimeFormat("en-US", {
    month: "short",
    day: "numeric",
  }).format(date);
  return `${day} ${time}`;
}

function statusLabel(status: CallHistoryItem["status"]): string {
  switch (status) {
    case "answered":
      return "Answered";
    case "declined":
      return "Declined";
    default:
      return "Triggered";
  }
}

export function CallHistoryView({
  history,
  onBack,
}: CallHistoryViewProps) {
  return (
    <div className="flex min-h-screen flex-col bg-[#F5FAF7] bg-[radial-gradient(circle_at_68%_12%,rgba(182,226,207,0.55),rgba(246,251,249,1)_52%)] text-[#1E2523]">
      <header className="mx-auto flex w-full max-w-3xl items-center justify-between gap-3 pl-1 pr-5 pt-6 pb-3 md:pl-2 md:pr-8">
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
              Call History
            </h1>
          </div>
        </div>
      </header>

      <main className="mx-auto flex w-full max-w-3xl flex-1 flex-col px-5 pt-2 pb-10 md:px-8">
        {history.length === 0 ? (
          <div className="flex flex-1 flex-col items-center justify-center py-20 text-center">
            <div className="flex h-14 w-14 items-center justify-center rounded-full border border-[#4E9D80]/30 bg-[#E6F4EE] text-[#2A3330]">
              <History className="h-6 w-6" />
            </div>
            <p className="mt-4 text-lg font-bold text-[#1E2523]">
              No call history yet
            </p>
            <p className="mt-1 max-w-xs text-sm text-[#66736E]">
              Reminder calls will appear here once they ring.
            </p>
          </div>
        ) : (
          <ul className="space-y-3">
            {history.map((item) => {
              const isAnswered = item.status === "answered";
              const isDeclined = item.status === "declined";

              return (
                <li
                  key={item.id}
                  className="rounded-[18px] border border-[#4E9D80]/25 bg-white/85 px-4 py-3 shadow-xs backdrop-blur-xs"
                >
                  <div className="flex min-h-[54px] justify-between gap-3">
                    <p className="min-w-0 flex-1 self-start text-[16px] font-bold leading-snug text-[#1E2523] break-words">
                      {item.title}
                    </p>

                    <div className="font-mono-tabular flex shrink-0 flex-col items-end justify-end self-end text-right leading-tight">
                      <span
                        className={`text-[12px] font-bold ${
                          isAnswered
                            ? "text-emerald-700"
                            : isDeclined
                              ? "text-red-700"
                              : "text-[#2E7D60]"
                        }`}
                      >
                        {statusLabel(item.status)}
                      </span>
                      <span className="mt-0.5 text-[11.5px] font-medium text-[#66736E]">
                        {formatCallTimestamp(item.calledAt)}
                      </span>
                    </div>
                  </div>
                </li>
              );
            })}
          </ul>
        )}
      </main>
    </div>
  );
}
