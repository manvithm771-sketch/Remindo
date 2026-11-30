import { useEffect, useRef, useState, type ReactNode } from "react";
import {
  Camera,
  Check,
  ChevronLeft,
  ChevronRight,
  HelpCircle,
  Image as ImageIcon,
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
import { CallingAccountStore } from "../services/storage";

interface SettingsViewProps {
  screen: ActiveScreen;
  weatherSettings: WeatherSettings;
  voiceSettings: VoiceSettings;
  onNavigate: (screen: ActiveScreen) => void;
  onSaveWeather: (settings: WeatherSettings) => void;
  onSaveVoice: (settings: VoiceSettings) => void;
  onTriggerCall: (payload: IncomingCallPayload) => void;
  onToast: (message: string) => void;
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
const PREF_PROFILE_AVATAR_KEY = "remindo_profile_avatar";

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
      className="flex min-h-[54px] w-full items-center justify-between gap-3 px-4 py-3 text-left transition-colors hover:bg-white/[0.04] focus-visible:outline-2 focus-visible:outline-inset focus-visible:outline-[#BAFB1D]"
    >
      <span className="flex min-w-0 items-center gap-3.5">
        <span className="shrink-0 text-[#94949B]">{icon}</span>
        <span className="truncate text-[14.5px] font-normal text-[#F2F2F5]">
          {label}
        </span>
      </span>
      <ChevronRight className="h-4 w-4 shrink-0 text-[#8E8E93]" />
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
    () => localStorage.getItem(PREF_PROFILE_NAME_KEY) || "Budiarti Ramlan"
  );
  const [profileHandle, setProfileHandle] = useState<string>(
    () => localStorage.getItem(PREF_PROFILE_HANDLE_KEY) || "@budiarti12"
  );
  const [profileAvatar, setProfileAvatar] = useState<string>(
    () => localStorage.getItem(PREF_PROFILE_AVATAR_KEY) || "./settings-avatar.png"
  );
  const [profileModalOpen, setProfileModalOpen] = useState(false);
  const [draftName, setDraftName] = useState(profileName);
  const [draftHandle, setDraftHandle] = useState(profileHandle);
  const [draftAvatar, setDraftAvatar] = useState(profileAvatar);

  const [photoSourceOpen, setPhotoSourceOpen] = useState(false);
  const [pendingPhotoSrc, setPendingPhotoSrc] = useState<string | null>(null);
  const [photoZoom, setPhotoZoom] = useState(1);

  const cameraFileInputRef = useRef<HTMLInputElement | null>(null);
  const photosFileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    setCity(weatherSettings.city);
    setWeatherEnabled(weatherSettings.enabled);
  }, [weatherSettings]);

  const handleSelectedFile = (file: File | undefined) => {
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === "string") {
        setPhotoZoom(1);
        setPendingPhotoSrc(reader.result);
      }
    };
    reader.readAsDataURL(file);
  };

  const handleApplyPendingPhoto = () => {
    if (!pendingPhotoSrc) return;
    const img = new window.Image();
    img.onload = () => {
      const size = 320;
      const canvasEl = document.createElement("canvas");
      canvasEl.width = size;
      canvasEl.height = size;
      const ctx = canvasEl.getContext("2d");
      if (!ctx) return;

      const minDim = Math.min(img.naturalWidth, img.naturalHeight);
      const cropSize = minDim / photoZoom;
      const sx = (img.naturalWidth - cropSize) / 2;
      const sy = (img.naturalHeight - cropSize) / 2;

      ctx.drawImage(img, sx, sy, cropSize, cropSize, 0, 0, size, size);
      const finalUrl = canvasEl.toDataURL("image/jpeg", 0.88);
      setDraftAvatar(finalUrl);
      setProfileAvatar(finalUrl);
      try {
        localStorage.setItem(PREF_PROFILE_AVATAR_KEY, finalUrl);
      } catch {
        // Ignore storage quota error
      }
      setPendingPhotoSrc(null);
      onToast("Profile photo updated.");
    };
    img.src = pendingPhotoSrc;
  };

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
          source: "weather",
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
        source: "test",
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
    const items = [
      "No access to Contacts",
      "No access to SMS",
      "No access to Camera",
      "No access to Microphone",
      "No access to Location / GPS",
      "Weather uses your manually entered city",
      "Reminder data is stored locally on this device",
    ];

    return (
      <div className="flex min-h-[calc(100vh-80px)] flex-col bg-[#0F0F10]">
        <SettingsSubHeader
          title="Privacy & Policy"
          subtitle="Call Reminder is designed to use only what its features need."
          onBack={() => onNavigate({ kind: "settings" })}
        />

        <main className="mx-auto w-full max-w-md flex-1 px-4 pt-2 pb-28">
          <div className="space-y-3 rounded-[20px] bg-[#1C1C1E] p-5">
            {items.map((line) => (
              <div key={line} className="flex items-center gap-2.5">
                <Check className="h-4 w-4 shrink-0 text-[#BAFB1D]" />
                <span className="text-sm text-[#F2F2F5]">{line}</span>
              </div>
            ))}

            <p className="pt-2 text-xs leading-relaxed text-[#8E8E93]">
              The app uses internet access to retrieve weather information. It
              does not place real telephone calls; it presents a local
              reminder-call interface and speaks your reminder aloud.
            </p>
          </div>
        </main>
      </div>
    );
  }

  if (screen.kind === "about") {
    return (
      <div className="flex min-h-[calc(100vh-80px)] flex-col bg-[#0F0F10]">
        <SettingsSubHeader
          title="FAQ & About"
          subtitle="Call Reminder by Pixel"
          onBack={() => onNavigate({ kind: "settings" })}
        />

        <main className="mx-auto w-full max-w-md flex-1 space-y-3 px-4 pt-2 pb-28">
          <div className="rounded-[20px] bg-[#1C1C1E] p-5">
            <h2 className="text-[20px] font-semibold text-white">
              Call Reminder
            </h2>
            <p className="mt-0.5 text-xs text-[#8E8E93]">Version 0.1</p>
            <p className="mt-3 text-sm leading-relaxed text-[#F2F2F5]">
              Call Reminder helps you stay organised with scheduled reminder
              calls and spoken alerts after you answer.
            </p>
          </div>

          <button
            type="button"
            onClick={() => onNavigate({ kind: "privacy" })}
            className="min-h-[50px] w-full rounded-full border border-[#2C2C2E] bg-[#1C1C1E] px-4 py-2.5 text-sm font-medium text-white transition-colors hover:bg-[#242426]"
          >
            Terms of service
          </button>

          <button
            type="button"
            onClick={() => onNavigate({ kind: "calling-setup" })}
            className="min-h-[50px] w-full rounded-full border border-[#2C2C2E] bg-[#1C1C1E] px-4 py-2.5 text-sm font-medium text-white transition-colors hover:bg-[#242426]"
          >
            Calling account setup
          </button>
        </main>
      </div>
    );
  }

  if (pendingPhotoSrc) {
    return (
      <div className="fixed inset-0 z-50 flex flex-col bg-[#0F0F10]">
        <header className="mx-auto flex w-full max-w-md items-center gap-2 px-4 pt-5 pb-3">
          <button
            type="button"
            onClick={() => setPendingPhotoSrc(null)}
            aria-label="Back"
            className="flex h-10 w-10 items-center justify-center rounded-xl text-white transition-colors hover:bg-white/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#BAFB1D]"
          >
            <ChevronLeft className="h-6 w-6" />
          </button>
          <h1 className="text-[22px] font-semibold tracking-tight text-white">
            Set profile photo
          </h1>
        </header>

        <main className="mx-auto flex w-full max-w-md flex-1 flex-col items-center justify-between px-5 pt-6 pb-8">
          <div className="flex flex-1 flex-col items-center justify-center w-full">
            <div className="h-[230px] w-[230px] overflow-hidden rounded-full border-2 border-[#BAFB1D] bg-[#1C1C1E] shadow-xl">
              <img
                src={pendingPhotoSrc}
                alt="Selected profile preview"
                style={{ transform: `scale(${photoZoom})` }}
                className="h-full w-full object-cover transition-transform duration-100"
              />
            </div>

            <div className="mt-8 w-full max-w-xs rounded-[20px] bg-[#1C1C1E] px-4 py-3.5">
              <div className="flex items-center justify-between text-xs font-semibold text-[#8E8E93]">
                <span>ZOOM</span>
                <span className="font-mono-tabular text-white">
                  {photoZoom.toFixed(1)}x
                </span>
              </div>
              <input
                type="range"
                min={1}
                max={2.5}
                step={0.1}
                value={photoZoom}
                onChange={(e) => setPhotoZoom(Number(e.target.value))}
                aria-label="Zoom profile photo"
                className="mt-2 w-full accent-[#BAFB1D]"
              />
            </div>
          </div>

          <div className="flex w-full gap-3 pt-4">
            <button
              type="button"
              onClick={() => setPendingPhotoSrc(null)}
              className="min-h-[50px] flex-1 rounded-full border border-[#2C2C2E] bg-[#1C1C1E] px-4 py-2.5 text-sm font-medium text-white hover:bg-[#242426]"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={handleApplyPendingPhoto}
              className="min-h-[50px] flex-1 rounded-full bg-white px-4 py-2.5 text-sm font-semibold text-[#111112] hover:opacity-95"
            >
              Set photo
            </button>
          </div>
        </main>
      </div>
    );
  }

  return (
    <div className="flex min-h-[calc(100vh-80px)] flex-col bg-[#0F0F10]">
      <main className="mx-auto w-full max-w-md flex-1 space-y-3.5 px-4 pt-4 pb-28">
        {/* Top Bar: Centered Settings Title (no upper back button) */}
        <header className="flex items-center justify-center pt-1 pb-2">
          <h1 className="text-[18px] font-semibold tracking-tight text-white">
            Settings
          </h1>
        </header>

        {/* Card 1: Profile Card */}
        <button
          type="button"
          onClick={() => {
            setDraftName(profileName);
            setDraftHandle(profileHandle);
            setDraftAvatar(profileAvatar);
            setProfileModalOpen(true);
          }}
          className="flex min-h-[72px] w-full items-center justify-between gap-3 rounded-[20px] bg-[#1C1C1E] px-4 py-3 text-left transition-colors hover:bg-[#222225] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#BAFB1D]"
        >
          <span className="flex min-w-0 items-center gap-3.5">
            <img
              src={profileAvatar}
              alt={profileName}
              className="h-11 w-11 shrink-0 rounded-full object-cover"
            />
            <span className="min-w-0">
              <span className="block truncate text-[15px] font-semibold text-white">
                {profileName}
              </span>
              <span className="block truncate text-[12.5px] text-[#8E8E93]">
                {profileHandle}
              </span>
            </span>
          </span>
          <ChevronRight className="h-4 w-4 shrink-0 text-[#8E8E93]" />
        </button>

        {/* Card 2: Voice */}
        <section className="divide-y divide-[#2B2B2E] overflow-hidden rounded-[20px] bg-[#1C1C1E]">
          <SettingsNavRow
            icon={<Mic className="h-[18px] w-[18px]" />}
            label="Voice"
            onClick={() => onNavigate({ kind: "voice-settings" })}
          />
        </section>

        {/* Card 3: FAQ + Terms of service */}
        <section className="divide-y divide-[#2B2B2E] overflow-hidden rounded-[20px] bg-[#1C1C1E]">
          <SettingsNavRow
            icon={<HelpCircle className="h-[18px] w-[18px]" />}
            label="FAQ"
            onClick={() => onNavigate({ kind: "about" })}
          />

          <SettingsNavRow
            icon={<Info className="h-[18px] w-[18px]" />}
            label="Terms of service"
            onClick={() => onNavigate({ kind: "privacy" })}
          />
        </section>
      </main>

      <input
        ref={photosFileInputRef}
        type="file"
        accept="image/*"
        className="hidden"
        onChange={(e) => {
          const file = e.target.files?.[0];
          e.target.value = "";
          handleSelectedFile(file);
        }}
      />

      {profileModalOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="profile-modal-title"
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/65 p-4 backdrop-blur-xs"
        >
          <form
            onSubmit={(e) => {
              e.preventDefault();
              const nextName = draftName.trim() || "Budiarti Ramlan";
              const nextHandle = draftHandle.trim() || "@budiarti12";
              setProfileName(nextName);
              setProfileHandle(nextHandle);
              setProfileAvatar(draftAvatar);
              localStorage.setItem(PREF_PROFILE_NAME_KEY, nextName);
              localStorage.setItem(PREF_PROFILE_HANDLE_KEY, nextHandle);
              window.dispatchEvent(new Event("remindo-profile-updated"));
              try {
                localStorage.setItem(PREF_PROFILE_AVATAR_KEY, draftAvatar);
              } catch {
                // Ignore storage quota error
              }
              setProfileModalOpen(false);
              onToast("Profile updated.");
            }}
            className="w-full max-w-md rounded-[22px] border border-[#2C2C2E] bg-[#1C1C1E] p-5 shadow-xl"
          >
            <h2
              id="profile-modal-title"
              className="text-lg font-semibold text-white"
            >
              Edit profile
            </h2>

            <div className="mt-4 flex flex-col items-center">
              <button
                type="button"
                onClick={() => photosFileInputRef.current?.click()}
                aria-label="Edit profile image"
                className="group relative flex flex-col items-center focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#BAFB1D]"
              >
                <img
                  src={draftAvatar}
                  alt={draftName}
                  className="h-20 w-20 rounded-full border-2 border-[#3A3A3D] object-cover transition-opacity group-hover:opacity-85"
                />
                <span className="absolute right-0 bottom-6 flex h-7 w-7 items-center justify-center rounded-full border border-[#1C1C1E] bg-[#BAFB1D] text-[#111112] shadow-xs">
                  <Camera className="h-3.5 w-3.5" />
                </span>
                <span className="mt-2 text-xs font-medium text-[#BAFB1D]">
                  Edit profile image
                </span>
              </button>
            </div>

            <div className="mt-4 space-y-3">
              <div>
                <label
                  htmlFor="profile-name"
                  className="block text-xs font-semibold text-[#8E8E93]"
                >
                  NAME
                </label>
                <input
                  id="profile-name"
                  type="text"
                  value={draftName}
                  onChange={(e) => setDraftName(e.target.value)}
                  className="mt-1 min-h-[46px] w-full rounded-xl border border-[#2C2C2E] bg-[#121214] px-3.5 text-sm text-white focus:border-[#BAFB1D] focus:outline-none"
                />
              </div>
              <div>
                <label
                  htmlFor="profile-handle"
                  className="block text-xs font-semibold text-[#8E8E93]"
                >
                  USERNAME
                </label>
                <input
                  id="profile-handle"
                  type="text"
                  value={draftHandle}
                  onChange={(e) => setDraftHandle(e.target.value)}
                  className="mt-1 min-h-[46px] w-full rounded-xl border border-[#2C2C2E] bg-[#121214] px-3.5 text-sm text-white focus:border-[#BAFB1D] focus:outline-none"
                />
              </div>
            </div>
            <div className="mt-5 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setProfileModalOpen(false)}
                className="min-h-[42px] rounded-xl px-4 py-2 text-sm font-medium text-[#8E8E93] hover:bg-white/5"
              >
                Cancel
              </button>
              <button
                type="submit"
                className="min-h-[42px] rounded-full bg-white px-5 py-2 text-sm font-semibold text-[#111112]"
              >
                Save
              </button>
            </div>
          </form>
        </div>
      )}

      {photoSourceOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="photo-source-title"
          className="fixed inset-0 z-50 flex items-end justify-center bg-black/70 p-4 backdrop-blur-xs sm:items-center"
        >
          <div className="w-full max-w-md rounded-[22px] border border-[#2C2C2E] bg-[#1C1C1E] p-4 shadow-xl">
            <h3
              id="photo-source-title"
              className="px-1 pb-3 text-base font-semibold text-white"
            >
              Profile image
            </h3>

            <div className="divide-y divide-[#2B2B2E] overflow-hidden rounded-[16px] bg-[#242426]">
              <button
                type="button"
                onClick={() => {
                  setPhotoSourceOpen(false);
                  cameraFileInputRef.current?.click();
                }}
                className="flex min-h-[54px] w-full items-center gap-3.5 px-4 py-3 text-left text-[15px] font-medium text-white transition-colors hover:bg-white/5"
              >
                <Camera className="h-5 w-5 text-[#BAFB1D]" />
                <span>Open camera</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  setPhotoSourceOpen(false);
                  photosFileInputRef.current?.click();
                }}
                className="flex min-h-[54px] w-full items-center gap-3.5 px-4 py-3 text-left text-[15px] font-medium text-white transition-colors hover:bg-white/5"
              >
                <ImageIcon className="h-5 w-5 text-[#BAFB1D]" />
                <span>Open photos</span>
              </button>
            </div>

            <button
              type="button"
              onClick={() => setPhotoSourceOpen(false)}
              className="mt-3 min-h-[46px] w-full rounded-full bg-[#2B2B2E] px-4 py-2 text-sm font-medium text-[#F2F2F5] hover:bg-[#343438]"
            >
              Cancel
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
