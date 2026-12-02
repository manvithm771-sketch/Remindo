export type RepeatMode = "None" | "Daily" | "Weekly";

export interface ReminderItem {
  id: string;
  title: string;
  timeMillis: number;
  startAt?: number;
  language: string;
  repeat: RepeatMode;
  enabled: boolean;
  description: string;
}

export type AutomationType = "REMINDER" | "WEATHER";

export interface AutomationItem {
  id: string;
  startAt?: number;
  type: AutomationType;
  category?: "tablets" | "auto" | "hydration";
  title: string;
  subtitle?: string;
  mealTiming?: string;
  city: string;
  hour: number;
  minute: number;
  days?: number[];
  language: string;
  enabled: boolean;
}

export interface WeatherSettings {
  city: string;
  language: string;
  enabled: boolean;
}

export interface VoiceSettings {
  voiceName: string | null;
  voiceLabel: string;
}

export interface TodoItem {
  id: string;
  title: string;
  completed: boolean;
  missed?: boolean;
  createdAt: number;
  dueAt?: number;
}

export type CallHistorySource = "reminder" | "automation" | "weather" | "test";

export type CallHistoryStatus = "ringing" | "answered" | "declined";

export interface CallHistoryItem {
  id: string;
  title: string;
  message: string;
  source: CallHistorySource;
  status: CallHistoryStatus;
  calledAt: number;
  durationSeconds?: number;
}

export type TabId = "reminder" | "automation" | "todo";

export type ActiveScreen =
  | { kind: "home" }
  | { kind: "call-history" }
  | { kind: "reminders-calendar" }
  | { kind: "settings" }
  | { kind: "general-settings" }
  | { kind: "weather-settings" }
  | { kind: "voice-settings" }
  | { kind: "calling-setup" }
  | { kind: "privacy" }
  | { kind: "about" }
  | { kind: "reminders" }
  | { kind: "detail"; item: ReminderItem; index: number }
  | { kind: "editor"; item: ReminderItem | null }
  | { kind: "automation" }
  | { kind: "weather-report" }
  | { kind: "add-weather"; item?: AutomationItem | null }
  | { kind: "automation-editor"; presetKind: "tablets" | "auto" | "hydration" }
  | {
      kind: "automation-item-editor";
      presetKind: "tablets" | "auto" | "hydration";
      item: AutomationItem | null;
    }
  | { kind: "todo" }
  | { kind: "todo-editor" }
  | { kind: "todo-calendar" }
  | { kind: "todo-progress" };

export interface IncomingCallPayload {
  id: string;
  historyId?: string;
  title: string;
  spokenMessage: string;
  source: CallHistorySource;
}

export interface UserAccount {
  firstName: string;
  phoneNumber: string;
  email: string;
  city: string;
  createdAt: number;
}
