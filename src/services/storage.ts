import type {
  AutomationItem,
  CallHistoryItem,
  CallHistorySource,
  CallHistoryStatus,
  ReminderItem,
  RepeatMode,
  TodoItem,
  UserAccount,
  VoiceSettings,
  WeatherSettings,
} from "../types/reminder";

const REMINDERS_KEY = "pixel_call_reminders_items";
const AUTOMATIONS_KEY = "pixel_daily_automations_items";
const TODOS_KEY = "pixel_call_todo_items";
const CALL_HISTORY_KEY = "pixel_call_reminder_history";
const WEATHER_KEY = "call_reminder_weather_prefs";
const VOICE_KEY = "call_reminder_voice_settings";
const CALL_ALERT_ENABLED_KEY = "call_reminder_web_account_enabled";
const USER_ACCOUNT_KEY = "remindo_user_account";
const PROFILE_NAME_KEY = "remindo_profile_name";
const PROFILE_HANDLE_KEY = "remindo_profile_handle";

declare global {
  interface Window {
    RemindoNative?: {
      getInstallIdentity(): string;
      getReminders(): string;
      replaceReminders(raw: string): string;
      getTodos(): string;
      replaceTodos(raw: string): string;
      getCallHistory(): string;
      replaceCallHistory(raw: string): string;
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
      getRequiredPermissionStatus(): string;
      requestNotificationPermission(): boolean;
      requestPhoneStatePermission(): boolean;
      openExactAlarmPermissionSettings(): boolean;
      openCallingAccountSetup(): boolean;
      openVoicePicker(): boolean;
      speakText(text: string, rate: number, pitch: number, utteranceId: string): boolean;
      stopSpeech(): void;
      getUserAccount?(): string;
      saveUserAccount?(raw: string): string;
    };
  }
}


export interface InstallIdentityInfo {
  installationId: string;
  firstInstalledAt: number;
  appVersion: string;
  storageScope: "this-device-installation";
}

/**
 * Local-only installation identity. It is not a hardware identifier and is
 * never sent to a server. A fresh installation on another phone gets a new ID.
 */
export const InstallIdentityStore = {
  get(): InstallIdentityInfo | null {
    if (!isNativeAndroid()) return null;
    return nativeJson<InstallIdentityInfo | null>(
      () => window.RemindoNative!.getInstallIdentity(),
      null
    );
  },
};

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
      startAt: Number(item.startAt ?? item.timeMillis ?? Date.now()),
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
      startAt: Number(item.startAt ?? 0),
      type: item.type === "WEATHER" ? "WEATHER" : "REMINDER",
      category:
        item.category === "tablets"
          ? "tablets"
          : item.category === "hydration"
            ? "hydration"
            : "auto",
      title: String(item.title ?? ""),
      subtitle: item.subtitle ? String(item.subtitle) : "",
      mealTiming: item.mealTiming ? String(item.mealTiming) : "",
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

export interface RequiredPermissionStatus {
  notifications: boolean;
  exactAlarms: boolean;
  phoneState: boolean;
  callingAccount: boolean;
}

export const RequiredPermissionsStore = {
  isNative(): boolean {
    return isNativeAndroid();
  },
  get(): RequiredPermissionStatus {
    if (!isNativeAndroid()) return { notifications: true, exactAlarms: true, phoneState: true, callingAccount: true };
    return nativeJson<RequiredPermissionStatus>(
      () => window.RemindoNative!.getRequiredPermissionStatus(),
      { notifications: false, exactAlarms: false, phoneState: false, callingAccount: false }
    );
  },
  requestNotifications(): void {
    window.RemindoNative?.requestNotificationPermission();
  },
  requestPhoneStatePermission(): void {
    window.RemindoNative?.requestPhoneStatePermission();
  },
  openExactAlarmSettings(): void {
    window.RemindoNative?.openExactAlarmPermissionSettings();
  },
  openCallingAccountSetup(): void {
    window.RemindoNative?.openCallingAccountSetup();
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

export const TodoStore = {
  all(): TodoItem[] {
    let items: TodoItem[];
    if (isNativeAndroid()) {
      items = nativeJson<TodoItem[]>(() => window.RemindoNative!.getTodos(), []);
      // Import legacy browser data once, then remove the duplicate copy.
      if (items.length === 0) {
        const legacy = safeParse<TodoItem[]>(localStorage.getItem(TODOS_KEY), []);
        if (legacy.length > 0) {
          const saved = window.RemindoNative!.replaceTodos(JSON.stringify(legacy));
          items = nativeJson<TodoItem[]>(() => saved, legacy);
        }
      }
      localStorage.removeItem(TODOS_KEY);
    } else {
      items = safeParse<TodoItem[]>(localStorage.getItem(TODOS_KEY), []);
    }
    if (!Array.isArray(items)) return [];
    return items.map((item) => {
      const createdAt = Number(item.createdAt ?? Date.now());
      return {
        id: String(item.id ?? ""),
        title: String(item.title ?? ""),
        completed: Boolean(item.completed),
        missed: Boolean(item.missed),
        createdAt,
        dueAt:
          typeof item.dueAt === "number" && Number.isFinite(item.dueAt)
            ? item.dueAt
            : undefined,
      };
    });
  },

  saveAll(items: TodoItem[]): void {
    if (isNativeAndroid()) {
      const saved = window.RemindoNative!.replaceTodos(JSON.stringify(items));
      if (saved.startsWith('{"error"')) throw new Error("Unable to save tasks on this device.");
    } else {
      localStorage.setItem(TODOS_KEY, JSON.stringify(items));
    }
  },

  add(title: string, dueAt?: number): TodoItem[] {
    const trimmed = title.trim();
    if (!trimmed) return this.all();
    const id =
      typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
        ? crypto.randomUUID()
        : `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
    const now = Date.now();
    const next: TodoItem[] = [
      {
        id,
        title: trimmed,
        completed: false,
        createdAt: now,
        ...(dueAt !== undefined ? { dueAt } : {}),
      },
      ...this.all(),
    ];
    this.saveAll(next);
    return next;
  },

  toggle(id: string): TodoItem[] {
    const next = this.all().map((item) =>
      item.id === id ? { ...item, completed: !item.completed } : item
    );
    this.saveAll(next);
    return next;
  },

  updateTitle(id: string, title: string): TodoItem[] {
    const trimmed = title.trim();
    if (!trimmed) return this.all();
    const next = this.all().map((item) =>
      item.id === id ? { ...item, title: trimmed } : item
    );
    this.saveAll(next);
    return next;
  },

  delete(id: string): TodoItem[] {
    const next = this.all().filter((item) => item.id !== id);
    this.saveAll(next);
    return next;
  },

  clearCompleted(): TodoItem[] {
    const next = this.all().filter((item) => !item.completed);
    this.saveAll(next);
    return next;
  },

  markCompleted(id: string): TodoItem[] {
    const next = this.all().map((item) =>
      item.id === id ? { ...item, completed: true } : item
    );
    this.saveAll(next);
    return next;
  },

  markMissed(id: string): TodoItem[] {
    const missedTime = Date.now() - 36 * 3600 * 1000;
    const next = this.all().map((item) =>
      item.id === id
        ? {
            ...item,
            completed: false,
            missed: true,
            createdAt: missedTime,
            ...(item.dueAt !== undefined ? { dueAt: missedTime } : {}),
          }
        : item
    );
    this.saveAll(next);
    return next;
  },
};

const MAX_CALL_HISTORY = 200;

function normalizeSource(value: unknown): CallHistorySource {
  if (
    value === "reminder" ||
    value === "automation" ||
    value === "weather" ||
    value === "test"
  ) {
    return value;
  }
  return "reminder";
}

function normalizeStatus(value: unknown): CallHistoryStatus {
  if (value === "answered" || value === "declined" || value === "ringing") {
    return value;
  }
  return "ringing";
}

export const CallHistoryStore = {
  all(): CallHistoryItem[] {
    let items: CallHistoryItem[];
    if (isNativeAndroid()) {
      items = nativeJson<CallHistoryItem[]>(() => window.RemindoNative!.getCallHistory(), []);
      // Preserve entries created by the earlier browser-only implementation.
      if (items.length === 0) {
        const legacy = safeParse<CallHistoryItem[]>(localStorage.getItem(CALL_HISTORY_KEY), []);
        if (legacy.length > 0) {
          const saved = window.RemindoNative!.replaceCallHistory(JSON.stringify(legacy));
          items = nativeJson<CallHistoryItem[]>(() => saved, legacy);
        }
      }
      localStorage.removeItem(CALL_HISTORY_KEY);
    } else {
      items = safeParse<CallHistoryItem[]>(localStorage.getItem(CALL_HISTORY_KEY), []);
    }
    if (!Array.isArray(items)) return [];
    return items
      .map((item) => ({
        id: String(item.id ?? ""),
        title: String(item.title ?? "Reminder"),
        message: String(item.message ?? ""),
        source: normalizeSource(item.source),
        status: normalizeStatus(item.status),
        calledAt: Number(item.calledAt ?? Date.now()),
        durationSeconds:
          typeof item.durationSeconds === "number" &&
          Number.isFinite(item.durationSeconds)
            ? Math.max(0, Math.floor(item.durationSeconds))
            : undefined,
      }))
      .sort((a, b) => b.calledAt - a.calledAt);
  },

  saveAll(items: CallHistoryItem[]): void {
    const serialized = JSON.stringify(items.slice(0, MAX_CALL_HISTORY));
    if (isNativeAndroid()) {
      const saved = window.RemindoNative!.replaceCallHistory(serialized);
      if (saved.startsWith('{"error"')) throw new Error("Unable to save call history on this device.");
    } else {
      localStorage.setItem(CALL_HISTORY_KEY, serialized);
    }
  },

  add(entry: Omit<CallHistoryItem, "id" | "calledAt"> & { id?: string; calledAt?: number }): {
    items: CallHistoryItem[];
    created: CallHistoryItem;
  } {
    const id =
      entry.id ||
      (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
        ? crypto.randomUUID()
        : `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`);
    const created: CallHistoryItem = {
      id,
      title: entry.title.trim() || "Reminder",
      message: entry.message.trim(),
      source: entry.source,
      status: entry.status,
      calledAt: entry.calledAt ?? Date.now(),
      durationSeconds: entry.durationSeconds,
    };
    const next = [created, ...this.all()].slice(0, MAX_CALL_HISTORY);
    this.saveAll(next);
    return { items: next, created };
  },

  updateStatus(
    id: string,
    status: CallHistoryStatus,
    durationSeconds?: number
  ): CallHistoryItem[] {
    const next = this.all().map((item) =>
      item.id === id
        ? {
            ...item,
            status,
            durationSeconds:
              durationSeconds !== undefined ? durationSeconds : item.durationSeconds,
          }
        : item
    );
    this.saveAll(next);
    return next;
  },

  delete(id: string): CallHistoryItem[] {
    const next = this.all().filter((item) => item.id !== id);
    this.saveAll(next);
    return next;
  },

  clear(): CallHistoryItem[] {
    this.saveAll([]);
    return [];
  },
};

export const UserAccountStore = {
  get(): UserAccount | null {
    const rawNative =
      typeof window !== "undefined" && window.RemindoNative?.getUserAccount
        ? nativeJson<Partial<UserAccount> | null>(
            () => window.RemindoNative!.getUserAccount!(),
            null
          )
        : null;
    // On Android, native installation storage is authoritative. Never let a
    // stale WebView localStorage record bypass first-launch account setup.
    const parsed = isNativeAndroid()
      ? rawNative
      : safeParse<Partial<UserAccount> | null>(
          typeof localStorage !== "undefined"
            ? localStorage.getItem(USER_ACCOUNT_KEY)
            : null,
          null
        );

    if (
      !parsed ||
      typeof parsed.firstName !== "string" ||
      !parsed.firstName.trim() ||
      typeof parsed.phoneNumber !== "string" ||
      !parsed.phoneNumber.trim() ||
      typeof parsed.email !== "string" ||
      !parsed.email.trim()
    ) {
      return null;
    }

    return {
      firstName: parsed.firstName.trim(),
      phoneNumber: parsed.phoneNumber.trim(),
      email: parsed.email.trim(),
      city: String(parsed.city ?? ""),
      createdAt: Number(parsed.createdAt ?? Date.now()),
    };
  },

  save(account: Omit<UserAccount, "createdAt">): UserAccount {
    const record: UserAccount = {
      firstName: account.firstName.trim(),
      phoneNumber: account.phoneNumber.trim(),
      email: account.email.trim().toLowerCase(),
      city: account.city.trim(),
      createdAt: Date.now(),
    };
    const serialized = JSON.stringify(record);
    if (isNativeAndroid()) {
      if (!window.RemindoNative?.saveUserAccount) {
        throw new Error("Secure local account storage is unavailable.");
      }
      const saved = nativeJson<Partial<UserAccount> | null>(
        () => window.RemindoNative!.saveUserAccount!(serialized),
        null
      );
      if (
        !saved ||
        saved.firstName !== record.firstName ||
        saved.phoneNumber !== record.phoneNumber ||
        saved.email !== record.email ||
        String(saved.city ?? "") !== record.city
      ) {
        throw new Error("Your account could not be saved on this device. Please try again.");
      }
    } else {
      localStorage.setItem(USER_ACCOUNT_KEY, serialized);
    }
    try {
      if (!localStorage.getItem(PROFILE_NAME_KEY)) {
        localStorage.setItem(PROFILE_NAME_KEY, record.firstName);
      }
      if (!localStorage.getItem(PROFILE_HANDLE_KEY)) {
        localStorage.setItem(PROFILE_HANDLE_KEY, record.email);
      }
      window.dispatchEvent(new Event("remindo-profile-updated"));
    } catch {
      // Profile display cache is optional; the native account record is authoritative.
    }
    return record;
  },
};
