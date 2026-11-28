import type {
  AutomationItem,
  ReminderItem,
  RepeatMode,
  VoiceSettings,
  WeatherSettings,
} from "../types/reminder";

const REMINDERS_KEY = "pixel_call_reminders_items";
const AUTOMATIONS_KEY = "pixel_daily_automations_items";
const WEATHER_KEY = "call_reminder_weather_prefs";
const VOICE_KEY = "call_reminder_voice_settings";
const CALL_ALERT_ENABLED_KEY = "call_reminder_web_account_enabled";

declare global {
  interface Window {
    RemindoNative?: {
      getReminders(): string;
      replaceReminders(raw: string): string;
      getAutomations(): string;
      replaceAutomations(raw: string): string;
      getWeatherSettings(): string;
      saveWeatherSettings(raw: string): string;
      getVoiceSettings(): string;
      saveVoiceSettings(raw: string): string;
      requestIncomingCall(title: string, spokenMessage: string): boolean;
      testWeatherCall(city: string): boolean;
      openCallingAccounts(): boolean;
      registerCallingAccount(): boolean;
      isCallingAccountEnabled(): boolean;
      openVoicePicker(): boolean;
    };
  }
}

function nativeJson<T>(method: (() => string) | undefined, fallback: T): T {
  try {
    const raw = method?.();
    return raw ? (JSON.parse(raw) as T) : fallback;
  } catch {
    return fallback;
  }
}

function isNativeAndroid(): boolean {
  return typeof window !== "undefined" && Boolean(window.RemindoNative);
}

function safeParse<T>(raw: string | null, fallback: T): T {
  if (!raw) return fallback;
  try {
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

export function advanceOccurrence(timeMillis: number, repeat: RepeatMode, now = Date.now()): number {
  if (repeat === "None") return timeMillis;
  const date = new Date(timeMillis);
  while (date.getTime() <= now) {
    if (repeat === "Daily") {
      date.setDate(date.getDate() + 1);
    } else if (repeat === "Weekly") {
      date.setDate(date.getDate() + 7);
    } else {
      break;
    }
  }
  return date.getTime();
}

export const ReminderStore = {
  all(): ReminderItem[] {
    const items = typeof window !== "undefined" && window.RemindoNative
      ? nativeJson<ReminderItem[]>(() => window.RemindoNative!.getReminders(), [])
      : safeParse<ReminderItem[]>(localStorage.getItem(REMINDERS_KEY), []);
    if (!Array.isArray(items)) return [];
    return items.map((item) => ({
      id: String(item.id ?? ""),
      title: String(item.title ?? ""),
      timeMillis: Number(item.timeMillis ?? Date.now()),
      language: String(item.language ?? "en"),
      repeat: (item.repeat === "Daily" || item.repeat === "Weekly" ? item.repeat : "None") as RepeatMode,
      enabled: item.enabled !== false,
      description: String(item.description ?? ""),
    }));
  },

  saveAll(items: ReminderItem[]): void {
    if (isNativeAndroid()) window.RemindoNative!.replaceReminders(JSON.stringify(items));
    else localStorage.setItem(REMINDERS_KEY, JSON.stringify(items));
  },

  save(item: ReminderItem): ReminderItem[] {
    const items = this.all();
    const idx = items.findIndex((x) => x.id === item.id);
    if (idx >= 0) {
      items[idx] = item;
    } else {
      items.push(item);
    }
    this.saveAll(items);
    return items;
  },

  delete(id: string): ReminderItem[] {
    const next = this.all().filter((x) => x.id !== id);
    this.saveAll(next);
    return next;
  },

  setEnabled(id: string, enabled: boolean): ReminderItem[] {
    const items = this.all();
    const idx = items.findIndex((x) => x.id === id);
    if (idx >= 0) {
      items[idx] = { ...items[idx], enabled };
      this.saveAll(items);
    }
    return items;
  },
};

const DAY_ORDER = [1, 2, 3, 4, 5, 6, 0] as const;
const DAY_SHORT_NAMES = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"] as const;

export function formatAutomationDaysLabel(days?: number[]): string {
  if (!days || days.length === 0 || days.length >= 7) {
    return "Every day";
  }
  const unique = Array.from(
    new Set(days.filter((d) => Number.isInteger(d) && d >= 0 && d <= 6))
  );
  if (unique.length === 0 || unique.length >= 7) {
    return "Every day";
  }
  const ordered = DAY_ORDER.filter((d) => unique.includes(d));
  if (
    ordered.length === 5 &&
    ordered.every((d, i) => d === [1, 2, 3, 4, 5][i])
  ) {
    return "Weekdays";
  }
  if (ordered.length === 2 && ordered[0] === 6 && ordered[1] === 0) {
    return "Weekends";
  }
  return ordered.map((d) => DAY_SHORT_NAMES[d]).join(", ");
}

export const AutomationStore = {
  TYPE_REMINDER: "REMINDER" as const,
  TYPE_WEATHER: "WEATHER" as const,

  all(): AutomationItem[] {
    const items = typeof window !== "undefined" && window.RemindoNative
      ? nativeJson<AutomationItem[]>(() => window.RemindoNative!.getAutomations(), [])
      : safeParse<AutomationItem[]>(localStorage.getItem(AUTOMATIONS_KEY), []);
    if (!Array.isArray(items)) return [];
    return items.map((item) => ({
      id: String(item.id ?? ""),
      type: item.type === "WEATHER" ? "WEATHER" : "REMINDER",
      category:
        item.category === "tablets"
          ? "tablets"
          : item.category === "hydration"
            ? "hydration"
            : "auto",
      title: String(item.title ?? ""),
      subtitle: item.subtitle ? String(item.subtitle) : "",
      city: String(item.city ?? ""),
      hour: Math.min(23, Math.max(0, Number(item.hour ?? 8))),
      minute: Math.min(59, Math.max(0, Number(item.minute ?? 0))),
      days: Array.isArray(item.days)
        ? Array.from(
            new Set(
              item.days
                .map((d) => Number(d))
                .filter((d) => Number.isInteger(d) && d >= 0 && d <= 6)
            )
          )
        : undefined,
      language: String(item.language ?? "en"),
      enabled: item.enabled !== false,
    }));
  },

  persist(items: AutomationItem[]): void {
    if (isNativeAndroid()) window.RemindoNative!.replaceAutomations(JSON.stringify(items));
    else localStorage.setItem(AUTOMATIONS_KEY, JSON.stringify(items));
  },

  save(item: AutomationItem): AutomationItem[] {
    if (item.type !== "REMINDER" && item.type !== "WEATHER") {
      throw new Error("Unsupported automation type");
    }
    if (item.hour < 0 || item.hour > 23 || item.minute < 0 || item.minute > 59) {
      throw new Error("Invalid daily automation time");
    }
    if (item.type === "WEATHER" && !item.city.trim()) {
      throw new Error("A city is required for a weather automation");
    }
    if (item.type === "REMINDER" && !item.title.trim()) {
      throw new Error("A reminder title is required");
    }

    const items = this.all();
    const idx = items.findIndex((x) => x.id === item.id);
    if (idx >= 0) {
      items[idx] = item;
    } else {
      items.push(item);
    }
    this.persist(items);
    return items;
  },

  delete(id: string): AutomationItem[] {
    const next = this.all().filter((x) => x.id !== id);
    this.persist(next);
    return next;
  },

  setEnabled(id: string, enabled: boolean): AutomationItem[] {
    const items = this.all();
    const idx = items.findIndex((x) => x.id === id);
    if (idx >= 0) {
      items[idx] = { ...items[idx], enabled };
      this.persist(items);
    }
    return items;
  },
};

export const WeatherSettingsStore = {
  get(): WeatherSettings {
    const parsed = typeof window !== "undefined" && window.RemindoNative
      ? nativeJson<Partial<WeatherSettings>>(() => window.RemindoNative!.getWeatherSettings(), {})
      : safeParse<Partial<WeatherSettings>>(localStorage.getItem(WEATHER_KEY), {});
    return {
      city: String(parsed.city ?? ""),
      language: String(parsed.language ?? "en"),
      enabled: Boolean(parsed.enabled ?? false),
    };
  },

  save(settings: WeatherSettings): void {
    if (isNativeAndroid()) window.RemindoNative!.saveWeatherSettings(JSON.stringify(settings));
    else localStorage.setItem(WEATHER_KEY, JSON.stringify(settings));
  },
};

export const VoiceSettingsStore = {
  get(): VoiceSettings {
    const parsed = typeof window !== "undefined" && window.RemindoNative
      ? nativeJson<Partial<VoiceSettings>>(() => window.RemindoNative!.getVoiceSettings(), {})
      : safeParse<Partial<VoiceSettings>>(localStorage.getItem(VOICE_KEY), {});
    return {
      voiceName: parsed.voiceName ?? null,
      voiceLabel: String(parsed.voiceLabel ?? "Automatic device voice"),
    };
  },

  save(settings: VoiceSettings): void {
    if (isNativeAndroid()) window.RemindoNative!.saveVoiceSettings(JSON.stringify(settings));
    else localStorage.setItem(VOICE_KEY, JSON.stringify(settings));
  },
};

export const CallingAccountStore = {
  isRegistered(): boolean {
    if (isNativeAndroid()) {
      try {
        return window.RemindoNative!.isCallingAccountEnabled();
      } catch {
        // A device may restrict Telecom account-status queries.
        // Settings must still render when that status is unavailable.
        return false;
      }
    }
    try {
      return localStorage.getItem(CALL_ALERT_ENABLED_KEY) === "true";
    } catch {
      return false;
    }
  },

  setRegistered(enabled: boolean): void {
    localStorage.setItem(CALL_ALERT_ENABLED_KEY, enabled ? "true" : "false");
  },
};
