export type RepeatMode = "None" | "Daily" | "Weekly";

export interface ReminderItem {
  id: string;
  title: string;
  timeMillis: number;
  language: string;
  repeat: RepeatMode;
  enabled: boolean;
  description: string;
}

export type AutomationType = "REMINDER" | "WEATHER";

export interface AutomationItem {
  id: string;
  type: AutomationType;
  category?: "tablets" | "auto" | "hydration";
  title: string;
  subtitle?: string;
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

export type TabId = "reminder" | "automation" | "settings";

export type ActiveScreen =
  | { kind: "home" }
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
  | { kind: "settings" }
  | { kind: "general-settings" }
  | { kind: "weather-settings" }
  | { kind: "voice-settings" }
  | { kind: "calling-setup" }
  | { kind: "privacy" }
  | { kind: "about" };

export interface IncomingCallPayload {
  id: string;
  title: string;
  spokenMessage: string;
  source: "reminder" | "automation" | "weather" | "test";
}
