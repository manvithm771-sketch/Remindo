import { useEffect, useMemo, useState } from "react";
import type { RequiredPermissionStatus } from "../services/storage";
import { RequiredPermissionsStore } from "../services/storage";

interface Props {
  status: RequiredPermissionStatus;
  onRefresh: () => void;
}

type StepId = "notifications" | "exactAlarms" | "phoneState" | "callingAccount";
const STEPS: { id: StepId; title: string; description: string; detail: string; action: string }[] = [
  { id: "notifications", title: "Allow notifications", description: "Remindo shows an alert before a scheduled reminder call.", detail: "Remindo needs permission to send notifications.", action: "Allow notifications" },
  { id: "exactAlarms", title: "Allow alarms & reminders", description: "Remindo needs permission to schedule reminders at the times you select.", detail: "This permission allows Remindo to schedule your reminders at the exact times you choose.", action: "Open alarm access" },
  { id: "phoneState", title: "Allow phone status access", description: "Android requires this permission for Remindo to verify that its Calling Account is enabled.", detail: "Remindo uses this permission to check whether its reminder-calling account is enabled. This helps ensure your scheduled reminder calls can work correctly.", action: "Allow phone status access" },
  { id: "callingAccount", title: "Enable reminder calls", description: "Remindo uses Android Calling Accounts to show scheduled reminders as incoming reminder calls.", detail: "Enable Remindo in Android's Calling Accounts settings. This allows your scheduled reminder as incoming reminder calls.", action: "Open calling accounts" },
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
    else if (step.id === "phoneState") RequiredPermissionsStore.requestPhoneStatePermission();
    else RequiredPermissionsStore.openCallingAccountSetup();
  };

  return (
    <div className="flex min-h-[100dvh] w-full items-center justify-center bg-[#FADFB6] px-5 py-8 text-[#19191D]">
      <main className="w-full max-w-md">
        <header className="mb-7 text-center">
          <h1 className="mt-2 text-[27px] font-bold tracking-tight">Required permissions</h1>
        </header>
        <div className="mb-5 flex items-center justify-between rounded-2xl bg-white/70 px-4 py-3">
          <span className="text-sm font-semibold">Setup progress</span>
          <span className="text-sm font-bold tabular-nums">{completed} of 4 complete</span>
        </div>
        <div className="mb-6 flex gap-2">
          {STEPS.map((item) => <div key={item.id} className={`h-1.5 flex-1 rounded-full ${status[item.id] ? "bg-[#287A4B]" : "bg-[#D8CBB9]"}`} />)}
        </div>
        <section className="rounded-[26px] border border-black/5 bg-white p-5 shadow-[0_16px_45px_rgba(25,25,29,0.08)]">
          <div className="mb-4 flex items-center justify-between">
            <span className="rounded-full bg-[#F3EEE6] px-3 py-1 text-xs font-bold text-[#6C6256]">STEP {stepIndex + 1} OF 4</span>
            <span className={`text-xs font-bold ${status[step.id] ? "text-[#287A4B]" : "text-[#9B6B20]"}`}>{status[step.id] ? "Granted" : "Required"}</span>
          </div>
          <h2 className="text-xl font-bold">{step.title}</h2>
          <p className="mt-2 text-sm leading-6 text-[#625D56]">{step.description}</p>
          <div className="mt-4 rounded-2xl bg-[#F8F5F0] p-4"><p className="text-sm leading-6 text-[#514B44]">{step.detail}</p></div>
          <button type="button" onClick={act} className="mt-5 min-h-[52px] w-full rounded-full bg-[#19191D] px-5 py-3 text-sm font-bold text-white"> {step.action} </button>
        </section>
      </main>
    </div>
  );
}
