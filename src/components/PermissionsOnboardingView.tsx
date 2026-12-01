import { useEffect, useMemo, useState } from "react";
import type { RequiredPermissionStatus } from "../services/storage";
import { RequiredPermissionsStore } from "../services/storage";

interface Props {
  status: RequiredPermissionStatus;
  onRefresh: () => void;
}

type StepId = "notifications" | "exactAlarms" | "callingAccount";
const STEPS: { id: StepId; title: string; description: string; detail: string; action: string }[] = [
  { id: "notifications", title: "Allow notifications", description: "Remindo shows an alert before a scheduled reminder call.", detail: "Allow notifications so reminder alerts can appear when the app is not open.", action: "Allow notifications" },
  { id: "exactAlarms", title: "Allow alarms & reminders", description: "Remindo needs permission to schedule reminders at the times you select.", detail: "Android will open Alarms & reminders. Enable Allow setting alarms and reminders, then return to Remindo.", action: "Open alarm access" },
  { id: "callingAccount", title: "Enable reminder calls", description: "Remindo uses Android Calling Accounts to show scheduled reminders as incoming reminder calls.", detail: "Enable Remindo in the Calling Accounts settings, then return to this page.", action: "Open calling accounts" },
];

export function PermissionsOnboardingView({ status, onRefresh }: Props) {
  const firstMissing = useMemo(() => STEPS.find((step) => !status[step.id])?.id ?? "notifications", [status]);
  const [activeStep, setActiveStep] = useState<StepId>(firstMissing);
  useEffect(() => setActiveStep(firstMissing), [firstMissing]);
  useEffect(() => {
    const refresh = () => onRefresh();
    window.addEventListener("focus", refresh);
    window.addEventListener("pageshow", refresh);
    window.addEventListener("remindo-permissions-updated", refresh);
    // Some Android manufacturers return from Telecom settings without
    // delivering a reliable WebView focus/pageshow event. Re-check while
    // this gate is visible so the dashboard opens as soon as access is enabled.
    const pollId = window.setInterval(refresh, 1200);
    return () => {
      window.removeEventListener("focus", refresh);
      window.removeEventListener("pageshow", refresh);
      window.removeEventListener("remindo-permissions-updated", refresh);
      window.clearInterval(pollId);
    };
  }, [onRefresh]);

  const step = STEPS.find((item) => item.id === activeStep) ?? STEPS[0];
  const stepIndex = STEPS.findIndex((item) => item.id === step.id);
  const completed = STEPS.filter((item) => status[item.id]).length;
  const act = () => {
    if (step.id === "notifications") RequiredPermissionsStore.requestNotifications();
    else if (step.id === "exactAlarms") RequiredPermissionsStore.openExactAlarmSettings();
    else RequiredPermissionsStore.openCallingAccountSetup();
  };

  return (
    <div className="flex min-h-[100dvh] w-full items-center justify-center bg-[#FADFB6] px-5 py-8 text-[#19191D]">
      <main className="w-full max-w-md">
        <header className="mb-7 text-center">
          <div className="mx-auto mb-4 flex h-14 w-14 items-center justify-center rounded-2xl bg-[#19191D] text-2xl font-bold text-[#FADFB6]">R</div>
          <p className="text-xs font-bold uppercase tracking-[0.2em] text-[#77716A]">Remindo setup</p>
          <h1 className="mt-2 text-[27px] font-bold tracking-tight">Required permissions</h1>
          <p className="mx-auto mt-2 max-w-sm text-sm leading-6 text-[#625D56]">Complete each step to unlock your Remindo dashboard.</p>
        </header>
        <div className="mb-5 flex items-center justify-between rounded-2xl bg-white/70 px-4 py-3">
          <span className="text-sm font-semibold">Setup progress</span>
          <span className="text-sm font-bold tabular-nums">{completed} of 3 complete</span>
        </div>
        <div className="mb-6 flex gap-2">
          {STEPS.map((item) => <div key={item.id} className={`h-1.5 flex-1 rounded-full ${status[item.id] ? "bg-[#287A4B]" : "bg-[#D8CBB9]"}`} />)}
        </div>
        <section className="rounded-[26px] border border-black/5 bg-white p-5 shadow-[0_16px_45px_rgba(25,25,29,0.08)]">
          <div className="mb-4 flex items-center justify-between">
            <span className="rounded-full bg-[#F3EEE6] px-3 py-1 text-xs font-bold text-[#6C6256]">STEP {stepIndex + 1} OF 3</span>
            <span className={`text-xs font-bold ${status[step.id] ? "text-[#287A4B]" : "text-[#9B6B20]"}`}>{status[step.id] ? "Granted" : "Required"}</span>
          </div>
          <h2 className="text-xl font-bold">{step.title}</h2>
          <p className="mt-2 text-sm leading-6 text-[#625D56]">{step.description}</p>
          <div className="mt-4 rounded-2xl bg-[#F8F5F0] p-4"><p className="text-sm leading-6 text-[#514B44]">{step.detail}</p></div>
          <button type="button" onClick={act} className="mt-5 min-h-[52px] w-full rounded-full bg-[#19191D] px-5 py-3 text-sm font-bold text-white"> {step.action} </button>
          <button type="button" onClick={onRefresh} className="mt-3 min-h-[44px] w-full rounded-full border border-[#D9D2C8] px-5 py-2 text-sm font-semibold text-[#49443E]">I've enabled it — check again</button>
        </section>
        <p className="mt-5 text-center text-xs leading-5 text-[#77716A]">Your dashboard stays locked until all required access is enabled. If you turn access off later, Remindo will show this page again.</p>
      </main>
    </div>
  );
}
