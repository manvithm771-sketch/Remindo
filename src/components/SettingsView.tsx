import { useEffect, useState, type ReactNode } from "react";
import {
  ChevronLeft,
  ChevronRight,
  HelpCircle,
  Info,
  Mic,
} from "lucide-react";
import type {
  ActiveScreen,
  IncomingCallPayload,
  VoiceSettings,
  WeatherSettings,
} from "../types/reminder";
import { buildWeatherReport } from "../services/weather";
import { CallingAccountStore, ProfileImageStore } from "../services/storage";

interface SettingsViewProps {
  screen: ActiveScreen;
  weatherSettings: WeatherSettings;
  voiceSettings: VoiceSettings;
  onNavigate: (screen: ActiveScreen) => void;
  onSaveWeather: (settings: WeatherSettings) => void;
  onSaveVoice: (settings: VoiceSettings) => void;
  onTriggerCall: (payload: IncomingCallPayload) => void;
  onToast: (message: string) => void;
  accountName?: string;
  accountEmail?: string;
}

const GENERAL_OPTIONS: Array<{
  title: string;
  subtitle: string;
  target: ActiveScreen;
}> = [
  {
    title: "Weather-call settings",
    subtitle: "City and daily 8:00 AM spoken report",
    target: { kind: "weather-settings" },
  },
  {
    title: "Voice",
    subtitle: "Choose and preview your phone's offline English voice",
    target: { kind: "voice-settings" },
  },
  {
    title: "Calling account setup",
    subtitle: "Enable reminder calls on this device",
    target: { kind: "calling-setup" },
  },
  {
    title: "Privacy & permissions",
    subtitle: "What this app can and cannot access",
    target: { kind: "privacy" },
  },
  {
    title: "About Call Reminder",
    subtitle: "App information and help",
    target: { kind: "about" },
  },
];

const PREF_PROFILE_NAME_KEY = "remindo_profile_name";
const PREF_PROFILE_HANDLE_KEY = "remindo_profile_handle";

function SettingsSubHeader({
  title,
  subtitle,
  onBack,
}: {
  title: string;
  subtitle: string;
  onBack: () => void;
}) {
  return (
    <header className="mx-auto w-full max-w-md px-4 pt-5 pb-3">
      <div className="flex items-center gap-2.5">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back"
          className="flex h-10 w-10 items-center justify-center rounded-full bg-[#242426] text-white transition-colors hover:bg-[#2F2F33] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#BAFB1D]"
        >
          <ChevronLeft className="h-5 w-5" />
        </button>
        <h1 className="text-[22px] font-semibold tracking-tight text-white">
          {title}
        </h1>
      </div>
      <p className="mt-1.5 pl-1 text-xs text-[#8E8E93]">{subtitle}</p>
    </header>
  );
}

function SettingsToggle({
  checked,
  label,
  onChange,
}: {
  checked: boolean;
  label: string;
  onChange: (checked: boolean) => void;
}) {
  return (
    <label className="relative inline-flex min-h-[40px] min-w-[52px] cursor-pointer items-center justify-end">
      <input
        type="checkbox"
        checked={checked}
        onChange={(e) => onChange(e.target.checked)}
        aria-label={label}
        className="peer sr-only"
      />
      <span
        className={`h-[28px] w-[50px] rounded-full transition-colors ${
          checked ? "bg-[#BAFB1D]" : "bg-[#3A3A3D]"
        }`}
      />
      <span
        className={`pointer-events-none absolute top-[9px] h-[22px] w-[22px] rounded-full bg-white shadow-xs transition-transform ${
          checked ? "right-[3px]" : "right-[25px]"
        }`}
      />
    </label>
  );
}

function SettingsNavRow({
  icon,
  label,
  onClick,
}: {
  icon: ReactNode;
  label: string;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="flex min-h-[78px] w-full items-center justify-between gap-4 px-6 py-2 text-left transition-colors hover:bg-white/[0.04] focus-visible:outline-2 focus-visible:outline-inset focus-visible:outline-white"
    >
      <span className="flex min-w-0 items-center gap-3.5">
        <span className="shrink-0 text-white/45">{icon}</span>
        <span className="truncate text-[19px] font-normal text-white/90">
          {label}
        </span>
      </span>
      <ChevronRight className="h-[22px] w-[22px] shrink-0 text-white/45" />
    </button>
  );
}

export function SettingsView({
  screen,
  weatherSettings,
  voiceSettings,
  onNavigate,
  onSaveWeather,
  onTriggerCall,
  onToast,
  accountName,
  accountEmail,
}: SettingsViewProps) {
  const [city, setCity] = useState(weatherSettings.city);
  const [weatherEnabled, setWeatherEnabled] = useState(weatherSettings.enabled);
  const [testingWeather, setTestingWeather] = useState(false);
  const [voiceLabel, setVoiceLabel] = useState(voiceSettings.voiceLabel);

  useEffect(() => {
    setVoiceLabel(voiceSettings.voiceLabel);
    const refreshVoice = () => {
      try {
        const raw = window.RemindoNative?.getVoiceSettings();
        if (raw) setVoiceLabel((JSON.parse(raw) as VoiceSettings).voiceLabel);
      } catch {
        // Keep the last known label if Android voice settings cannot be read.
      }
    };
    window.addEventListener("remindo-voice-updated", refreshVoice);
    return () => window.removeEventListener("remindo-voice-updated", refreshVoice);
  }, [voiceSettings.voiceLabel]);

  const [accountEnabled, setAccountEnabled] = useState(() =>
    CallingAccountStore.isRegistered()
  );

  useEffect(() => {
    const refreshAccount = () => setAccountEnabled(CallingAccountStore.isRegistered());
    window.addEventListener("focus", refreshAccount);
    document.addEventListener("visibilitychange", refreshAccount);
    return () => {
      window.removeEventListener("focus", refreshAccount);
      document.removeEventListener("visibilitychange", refreshAccount);
    };
  }, []);

  const [profileName, setProfileName] = useState<string>(
    () => localStorage.getItem(PREF_PROFILE_NAME_KEY) || accountName || "Your profile"
  );
  const [profileHandle, setProfileHandle] = useState<string>(
    () => localStorage.getItem(PREF_PROFILE_HANDLE_KEY) || accountEmail || ""
  );
  const profileAvatar = "./settings-avatar.png";
  const [profileImage, setProfileImage] = useState(() => ProfileImageStore.get() || profileAvatar);
  const [profileImageModalOpen, setProfileImageModalOpen] = useState(false);
  const [draftProfileImage, setDraftProfileImage] = useState(profileImage);
  const [profileImageBusy, setProfileImageBusy] = useState(false);
  const [profileModalOpen, setProfileModalOpen] = useState(false);
  const [draftName, setDraftName] = useState(profileName);
  const [draftHandle, setDraftHandle] = useState(profileHandle);

  useEffect(() => {
    setCity(weatherSettings.city);
    setWeatherEnabled(weatherSettings.enabled);
  }, [weatherSettings]);

  if (screen.kind === "general-settings") {
    return (
      <div className="flex min-h-[calc(100vh-80px)] flex-col bg-[#0F0F10]">
        <SettingsSubHeader
          title="General settings"
          subtitle="Manage your Call Reminder preferences."
          onBack={() => onNavigate({ kind: "settings" })}
        />

        <main className="mx-auto w-full max-w-md flex-1 space-y-3 px-4 pt-2 pb-28">
          <div className="divide-y divide-[#2B2B2E] overflow-hidden rounded-[20px] bg-[#1C1C1E]">
            {GENERAL_OPTIONS.map((opt) => (
              <button
                key={opt.title}
                type="button"
                onClick={() => onNavigate(opt.target)}
                className="flex min-h-[64px] w-full items-center justify-between gap-3 px-4 py-3.5 text-left transition-colors hover:bg-white/[0.04]"
              >
                <div className="min-w-0 flex-1">
                  <p className="text-[15px] font-semibold text-white">
                    {opt.title}
                  </p>
                  <p className="mt-0.5 text-xs text-[#8E8E93]">{opt.subtitle}</p>
                </div>
                <ChevronRight className="h-4 w-4 shrink-0 text-[#8E8E93]" />
              </button>
            ))}
          </div>
        </main>
      </div>
    );
  }

  if (screen.kind === "weather-settings") {
    const handleSaveWeather = () => {
      const trimmed = city.trim();
      if (weatherEnabled && !trimmed) {
        onToast("Enter a city first.");
        return;
      }
      onSaveWeather({
        city: trimmed,
        language: "en",
        enabled: weatherEnabled,
      });
      onToast(
        weatherEnabled
          ? "Daily weather call scheduled."
          : "Weather call disabled."
      );
      onNavigate({ kind: "settings" });
    };

    const handleTestWeather = async () => {
      const trimmed = city.trim();
      if (!trimmed) {
        onToast("Enter a city first.");
        return;
      }
      onSaveWeather({
        city: trimmed,
        language: "en",
        enabled: weatherEnabled,
      });
      setTestingWeather(true);
      onToast("Fetching weather. The call will arrive when ready.");
      try {
        const report = await buildWeatherReport(trimmed);
        onTriggerCall({
          id: `weather-test-${Date.now()}`,
          title: "Weather",
          spokenMessage: report,
        });
      } catch (err) {
        onToast(
          err instanceof Error
            ? err.message
            : "Could not fetch weather for that city."
        );
      } finally {
        setTestingWeather(false);
      }
    };

    return (
      <div className="flex min-h-[calc(100vh-80px)] flex-col bg-[#0F0F10]">
        <SettingsSubHeader
          title="Weather-call settings"
          subtitle="Your weather report is spoken only during the incoming call."
          onBack={() => onNavigate({ kind: "general-settings" })}
        />

        <main className="mx-auto w-full max-w-md flex-1 space-y-3.5 px-4 pt-2 pb-28">
          <div className="rounded-[20px] bg-[#1C1C1E] p-5">
            <label
              htmlFor="weather-city"
              className="block text-xs font-semibold text-[#8E8E93]"
            >
              CITY
            </label>
            <input
              id="weather-city"
              type="text"
              value={city}
              onChange={(e) => setCity(e.target.value)}
              placeholder="Enter city (e.g. Bengaluru)"
              className="mt-1.5 min-h-[48px] w-full rounded-xl border border-[#2C2C2E] bg-[#121214] px-3.5 text-[15px] text-white placeholder:text-[#6E6E73] focus:border-[#BAFB1D] focus:outline-none"
            />

            <p className="mt-4 text-xs font-semibold text-[#8E8E93]">
              DAILY CALL TIME
            </p>
            <p className="mt-1 text-base font-semibold text-white">
              8:00 AM every day
            </p>

            <div className="mt-4 flex items-center justify-between gap-3">
              <span className="text-sm font-medium text-[#F2F2F5]">
                Enable daily weather call
              </span>
              <SettingsToggle
                checked={weatherEnabled}
                label="Enable daily weather call"
                onChange={setWeatherEnabled}
              />
            </div>
          </div>

          <button
            type="button"
            onClick={handleSaveWeather}
            className="min-h-[50px] w-full rounded-full bg-white px-4 py-2.5 text-sm font-semibold text-[#111112] transition-opacity hover:opacity-95"
          >
            Save weather-call settings
          </button>

          <button
            type="button"
            disabled={testingWeather}
            onClick={handleTestWeather}
            className="min-h-[50px] w-full rounded-full border border-[#2C2C2E] bg-[#1C1C1E] px-4 py-2.5 text-sm font-medium text-white transition-colors hover:bg-[#242426] disabled:opacity-60"
          >
            {testingWeather ? "Fetching weather..." : "Test weather call now"}
          </button>
        </main>
      </div>
    );
  }

  if (screen.kind === "voice-settings") {
    return (
      <div className="flex min-h-[calc(100vh-80px)] flex-col bg-[#0F0F10]">
        <SettingsSubHeader
          title="Voice"
          subtitle="Choose the offline English voice used for reminders and spoken prompts."
          onBack={() => onNavigate({ kind: "general-settings" })}
        />
        <main className="mx-auto w-full max-w-md flex-1 px-4 pt-4 pb-28">
          <section className="rounded-[20px] bg-[#1C1C1E] p-5">
            <p className="text-xs font-semibold tracking-wide text-[#8E8E93]">CURRENT VOICE</p>
            <p className="mt-2 text-base font-semibold text-white">{voiceLabel}</p>
            <p className="mt-2 text-xs leading-relaxed text-[#8E8E93]">
              Voice choices come from your phone's installed offline text-to-speech voices.
              Remindo uses the same selected voice for reminder calls and native spoken prompts.
              Voice gender and naturalness depend on the voice data installed on your phone, so preview before saving.
            </p>
          </section>
          <button
            type="button"
            onClick={() => {
              if (window.RemindoNative) window.RemindoNative.openVoicePicker();
              else onToast("Voice selection is available in the Android app.");
            }}
            className="mt-4 min-h-[50px] w-full rounded-full bg-white px-4 py-2.5 text-sm font-semibold text-[#111112]"
          >
            Choose and preview voices
          </button>
        </main>
      </div>
    );
  }

  if (screen.kind === "calling-setup") {
    const steps = [
      {
        title: "1. Register the reminder account",
        desc: "Register the Android reminder-call provider, then enable it in system Calling Accounts.",
      },
      {
        title: "2. Allow browser notifications",
        desc: "Android schedules reminder alerts with AlarmManager, including when the app is closed.",
      },
      {
        title: "3. Verify “Call Reminder – Reminder Alerts”",
        desc: accountEnabled
          ? "Local reminder-call alerts are enabled on this device."
          : "Tap the setup button below to activate local call alerts.",
      },
      {
        title: "4. Send a test incoming call",
        desc: "Confirm the incoming-call interface and spoken alert work as expected.",
      },
    ];

    const handleEnableAccount = async () => {
      if (window.RemindoNative) {
        window.RemindoNative.registerCallingAccount();
        onToast("Android Calling Accounts opened. Enable “Call Reminder – Reminder Alerts”, then return here.");
        return;
      }
      CallingAccountStore.setRegistered(true);
      setAccountEnabled(true);
      if (typeof window !== "undefined" && "Notification" in window && Notification.permission === "default") {
        try {
          await Notification.requestPermission();
        } catch {
          // Continue gracefully
        }
      }
      onToast("Reminder call account enabled.");
    };

    const handleSendTestCall = () => {
      onTriggerCall({
        id: `test-call-${Date.now()}`,
        title: "Call Reminder Test",
        spokenMessage:
          "This is a test reminder call. Your spoken alerts are ready.",
      });
    };

    return (
      <div className="flex min-h-[calc(100vh-80px)] flex-col bg-[#0F0F10]">
        <SettingsSubHeader
          title="Calling account setup"
          subtitle="Manage local incoming-call alerts and spoken reminder playback."
          onBack={() => onNavigate({ kind: "general-settings" })}
        />

        <main className="mx-auto w-full max-w-md flex-1 space-y-3.5 px-4 pt-2 pb-28">
          <div className="space-y-3.5 rounded-[20px] bg-[#1C1C1E] p-5">
            {steps.map((step) => (
              <div key={step.title}>
                <p className="text-[15px] font-semibold text-white">
                  {step.title}
                </p>
                <p className="mt-0.5 text-xs text-[#8E8E93]">{step.desc}</p>
              </div>
            ))}
          </div>

          <button
            type="button"
            onClick={handleEnableAccount}
            className="min-h-[50px] w-full rounded-full bg-white px-4 py-2.5 text-sm font-semibold text-[#111112] transition-opacity hover:opacity-95"
          >
            {window.RemindoNative
              ? "Register account and open Android settings"
              : accountEnabled
                ? "Reminder account enabled"
                : "Enable reminder call alerts"}
          </button>

          <button
            type="button"
            onClick={handleSendTestCall}
            className="min-h-[50px] w-full rounded-full border border-[#2C2C2E] bg-[#1C1C1E] px-4 py-2.5 text-sm font-medium text-white transition-colors hover:bg-[#242426]"
          >
            Send test incoming call
          </button>
        </main>
      </div>
    );
  }

  if (screen.kind === "privacy") {
    const policy = [
      "Remindo is intended to help users organise reminders, routines and to-do tasks.",
      "Use the app lawfully and only for its intended personal productivity purposes.",
      "You are responsible for the accuracy of information you enter into the app.",
      "Keep your device protected with an appropriate screen lock.",
      "Do not share your device with people you do not trust if your reminders contain private information.",
      "Reminder and task information may be stored locally on your device.",
      "Uninstalling the app or clearing its data may remove locally stored information.",
      "Keep your own copy of any information you cannot afford to lose.",
      "The app may require Android permissions for its reminder and alert features to function.",
      "If you deny or revoke a required permission, some features may not work as expected.",
      "Android battery optimisation or background restrictions may delay or prevent scheduled alerts.",
      "You are responsible for checking that reminders are configured with the correct time and details.",
      "Tablet reminders are prompts only and are not medical advice.",
      "Always follow instructions provided by your qualified healthcare professional for medicines.",
      "Hydration reminders are general prompts and are not personalised medical guidance.",
      "Weather information requires an internet connection and may be delayed, incomplete or inaccurate.",
      "Do not rely on the weather report as the sole source for safety-critical decisions.",
      "Spoken alerts depend on Android call handling, device settings and available text-to-speech voices.",
      "Remindo does not guarantee uninterrupted operation on every Android device or software version.",
      "App features and this policy may be updated as Remindo develops.",
      "You should review this page after app updates for changes to the policy.",
      "For problems, use the app's available support or feedback channel when provided."
    ];

    return (
      <div
        className="relative flex min-h-screen flex-col overflow-y-auto bg-[#080809] text-white"
        style={{ backgroundImage: "radial-gradient(ellipse at 50% 8%, rgba(205,207,212,0.20) 0%, rgba(115,117,123,0.25) 34%, transparent 66%), linear-gradient(145deg, #111114 0%, #030304 48%, #17181b 100%)" }}
      >
        <SettingsSubHeader
          title="User Policy"
          subtitle="Please read these guidelines for using Remindo."
          onBack={() => onNavigate({ kind: "settings" })}
        />
        <main className="mx-auto w-full max-w-3xl flex-1 px-5 pt-3 pb-12">
          <section className="rounded-[22px] border border-white/[0.08] bg-[#222226]/90 p-5 shadow-[inset_0_1px_2px_rgba(255,255,255,0.05),0_8px_24px_rgba(0,0,0,0.2)]">
            <ol className="list-decimal space-y-3 pl-5 text-[14px] leading-relaxed text-white/75">
              {policy.map((line) => <li key={line} className="pl-1">{line}</li>)}
            </ol>
          </section>
        </main>
      </div>
    );
  }

  if (screen.kind === "about") {
    const faqs = [
      {
        question: "What does Remindo do?",
        answer: "Remindo helps you organise reminders, daily routines and to-do tasks, with scheduled reminder alerts and spoken messages where supported by your device."
      },
      {
        question: "How do Tablet, Auto and Hydration reminders work?",
        answer: "Create an automation, choose its details and start date, then save it. The reminder is scheduled to repeat daily until you delete or disable it."
      },
      {
        question: "Can I change or delete a reminder?",
        answer: "Yes. Open the relevant reminder page, select the reminder and use its available edit or delete controls. Deleting a reminder stops its future scheduled occurrences."
      },
      {
        question: "Does Remindo need an internet connection?",
        answer: "Most reminder and to-do features are designed to work on your device. The Weather Report feature needs an internet connection to retrieve current weather information."
      },
      {
        question: "Why do reminder calls or spoken alerts sometimes not work?",
        answer: "Android permissions, battery restrictions, calling-account setup and the text-to-speech voice installed on your phone can affect alerts. Check the required permissions and Android settings if an alert does not behave as expected."
      }
    ];

    return (
      <div
        className="relative flex min-h-screen flex-col overflow-y-auto bg-[#080809] text-white"
        style={{ backgroundImage: "radial-gradient(ellipse at 50% 8%, rgba(205,207,212,0.20) 0%, rgba(115,117,123,0.25) 34%, transparent 66%), linear-gradient(145deg, #111114 0%, #030304 48%, #17181b 100%)" }}
      >
        <SettingsSubHeader
          title="FAQ"
          subtitle="Answers to common questions about Remindo."
          onBack={() => onNavigate({ kind: "settings" })}
        />
        <main className="mx-auto w-full max-w-3xl flex-1 space-y-3 px-5 pt-3 pb-12">
          {faqs.map((faq, index) => (
            <section key={faq.question} className="rounded-[22px] border border-white/[0.08] bg-[#222226]/90 p-5 shadow-[inset_0_1px_2px_rgba(255,255,255,0.05),0_8px_24px_rgba(0,0,0,0.2)]">
              <h2 className="text-[16px] font-semibold leading-snug text-white">
                {index + 1}. {faq.question}
              </h2>
              <p className="mt-2 text-[14px] leading-relaxed text-white/65">{faq.answer}</p>
            </section>
          ))}
        </main>
      </div>
    );
  }

  return (
    <div
      className="relative flex min-h-screen flex-col overflow-hidden bg-black text-white"
    >
      <header className="relative mx-auto flex w-full max-w-3xl items-center justify-center px-5 pt-7 pb-2">
        <button
          type="button"
          onClick={() => onNavigate({ kind: "automation" })}
          aria-label="Back"
          className="absolute left-5 top-8 flex h-12 w-12 items-center justify-center text-white transition-colors hover:text-white/75"
        >
          <ChevronLeft className="h-7 w-7" />
        </button>
        <h1 className="pt-2 text-[25px] font-semibold tracking-tight text-white">Settings</h1>
      </header>

      <main className="mx-auto flex w-full max-w-3xl flex-1 flex-col px-5">
        <section className="flex flex-col items-center pt-[52px] pb-[82px] text-center">
          <button
            type="button"
            onClick={() => {
              setDraftProfileImage(profileImage);
              setProfileImageModalOpen(true);
            }}
            aria-label="Change profile photo"
            className="rounded-full focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-white"
          >
            <img
              src={profileImage}
              alt={profileName}
              className="h-[190px] w-[190px] rounded-full border border-white/15 object-cover shadow-[0_12px_36px_rgba(0,0,0,0.35)]"
            />
          </button>
          <div className="mt-8 flex max-w-full items-center justify-center gap-3">
            <h2 className="max-w-[70%] truncate text-[30px] font-semibold tracking-tight text-white">{profileName}</h2>
            <button
              type="button"
              onClick={() => {
                setDraftName(profileName);
                setDraftHandle(profileHandle);
                setProfileModalOpen(true);
              }}
              className="rounded-full border border-white/15 bg-white/[0.08] px-3.5 py-1.5 text-[13px] font-medium text-white/90 transition-colors hover:bg-white/[0.14]"
            >
              Edit
            </button>
          </div>
          <p className="mt-1 max-w-full truncate text-[19px] text-white/45">{profileHandle}</p>
        </section>

        <section aria-label="Settings options" className="overflow-hidden rounded-[26px] border border-white/[0.08] bg-[#222226]/90 shadow-[inset_0_1px_2px_rgba(255,255,255,0.07),0_12px_35px_rgba(0,0,0,0.28)]">
          <SettingsNavRow
            icon={<Mic className="h-[22px] w-[22px]" />}
            label="Voice"
            onClick={() => onToast("Voice settings are coming soon.")}
          />
          <div className="h-px bg-white/[0.07]" />
          <SettingsNavRow
            icon={<HelpCircle className="h-[22px] w-[22px]" />}
            label="FAQ"
            onClick={() => onNavigate({ kind: "about" })}
          />
          <div className="h-px bg-white/[0.07]" />
          <SettingsNavRow
            icon={<Info className="h-[22px] w-[22px]" />}
            label="User policy"
            onClick={() => onNavigate({ kind: "privacy" })}
          />
        </section>
      </main>

      {profileImageModalOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="profile-photo-modal-title"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-5 backdrop-blur-sm"
        >
          <div className="w-full max-w-sm rounded-[26px] border border-white/[0.10] bg-[#222226] p-5 text-center shadow-[0_20px_70px_rgba(0,0,0,0.55)]">
            <h2 id="profile-photo-modal-title" className="text-[20px] font-semibold text-white">Profile photo</h2>
            <p className="mt-1 text-[13px] text-white/50">Choose a photo from your phone.</p>
            <img
              src={draftProfileImage}
              alt="Profile photo preview"
              className="mx-auto mt-5 h-40 w-40 rounded-full border border-white/15 object-cover"
            />
            <label className="mt-5 flex min-h-[48px] w-full cursor-pointer items-center justify-center rounded-full border border-white/15 bg-white/[0.08] px-4 text-sm font-semibold text-white hover:bg-white/[0.14]">
              {profileImageBusy ? "Preparing photo..." : "Select from photos"}
              <input
                type="file"
                accept="image/*"
                className="sr-only"
                disabled={profileImageBusy}
                onChange={async (event) => {
                  const file = event.currentTarget.files?.[0];
                  event.currentTarget.value = "";
                  if (!file) return;
                  if (!file.type.startsWith("image/")) {
                    onToast("Choose an image file.");
                    return;
                  }
                  setProfileImageBusy(true);
                  try {
                    const objectUrl = URL.createObjectURL(file);
                    const image = new Image();
                    image.onload = () => {
                      try {
                        const maxSide = 640;
                        const scale = Math.min(1, maxSide / Math.max(image.naturalWidth, image.naturalHeight));
                        const canvas = document.createElement("canvas");
                        canvas.width = Math.max(1, Math.round(image.naturalWidth * scale));
                        canvas.height = Math.max(1, Math.round(image.naturalHeight * scale));
                        const context = canvas.getContext("2d");
                        if (!context) throw new Error("Photo could not be processed.");
                        context.drawImage(image, 0, 0, canvas.width, canvas.height);
                        setDraftProfileImage(canvas.toDataURL("image/jpeg", 0.82));
                        URL.revokeObjectURL(objectUrl);
                        setProfileImageBusy(false);
                      } catch (error) {
                        URL.revokeObjectURL(objectUrl);
                        setProfileImageBusy(false);
                        onToast(error instanceof Error ? error.message : "Photo could not be processed.");
                      }
                    };
                    image.onerror = () => {
                      URL.revokeObjectURL(objectUrl);
                      setProfileImageBusy(false);
                      onToast("This photo could not be opened. Choose another image.");
                    };
                    image.src = objectUrl;
                  } catch {
                    setProfileImageBusy(false);
                    onToast("Could not open your phone's photos.");
                  }
                }}
              />
            </label>
            <div className="mt-6 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setProfileImageModalOpen(false)}
                className="min-h-[44px] rounded-xl px-4 py-2 text-sm font-medium text-white/55 hover:bg-white/5"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={profileImageBusy || draftProfileImage === profileAvatar}
                onClick={() => {
                  try {
                    ProfileImageStore.save(draftProfileImage);
                    setProfileImage(draftProfileImage);
                    setProfileImageModalOpen(false);
                    onToast("Profile photo updated.");
                  } catch {
                    onToast("Could not save this photo. Choose a smaller image.");
                  }
                }}
                className="min-h-[44px] rounded-full bg-white px-6 py-2 text-sm font-semibold text-[#111112] disabled:opacity-40"
              >
                Next
              </button>
            </div>
          </div>
        </div>
      )}

      {profileModalOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="profile-modal-title"
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/70 p-5 backdrop-blur-sm"
        >
          <form
            onSubmit={(e) => {
              e.preventDefault();
              const nextName = draftName.trim();
              const nextEmail = draftHandle.trim();
              if (!nextName) {
                onToast("Enter your name.");
                return;
              }
              if (!nextEmail) {
                onToast("Enter your email.");
                return;
              }
              setProfileName(nextName);
              setProfileHandle(nextEmail);
              localStorage.setItem(PREF_PROFILE_NAME_KEY, nextName);
              localStorage.setItem(PREF_PROFILE_HANDLE_KEY, nextEmail);
              window.dispatchEvent(new Event("remindo-profile-updated"));
              setProfileModalOpen(false);
              onToast("Profile updated.");
            }}
            className="w-full max-w-sm rounded-[26px] border border-white/[0.10] bg-[#222226] p-5 shadow-[0_20px_70px_rgba(0,0,0,0.55)]"
          >
            <h2 id="profile-modal-title" className="text-[20px] font-semibold text-white">Edit profile</h2>
            <p className="mt-1 text-[13px] text-white/50">Update your account name and email.</p>
            <div className="mt-5 space-y-4">
              <div>
                <label htmlFor="profile-name" className="block text-xs font-semibold tracking-wide text-white/55">NAME</label>
                <input id="profile-name" type="text" autoComplete="name" value={draftName} onChange={(e) => setDraftName(e.target.value)} className="mt-1.5 min-h-[48px] w-full rounded-xl border border-white/10 bg-[#121214] px-3.5 text-[15px] text-white focus:border-white/50 focus:outline-none" />
              </div>
              <div>
                <label htmlFor="profile-email" className="block text-xs font-semibold tracking-wide text-white/55">EMAIL</label>
                <input id="profile-email" type="email" autoComplete="email" value={draftHandle} onChange={(e) => setDraftHandle(e.target.value)} className="mt-1.5 min-h-[48px] w-full rounded-xl border border-white/10 bg-[#121214] px-3.5 text-[15px] text-white focus:border-white/50 focus:outline-none" />
              </div>
            </div>
            <div className="mt-6 flex justify-end gap-2">
              <button type="button" onClick={() => setProfileModalOpen(false)} className="min-h-[44px] rounded-xl px-4 py-2 text-sm font-medium text-white/55 hover:bg-white/5">Cancel</button>
              <button type="submit" className="min-h-[44px] rounded-full bg-white px-6 py-2 text-sm font-semibold text-[#111112]">Save</button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
