import { useCallback, useEffect, useState } from "react";
import { ChevronLeft, MapPin, RefreshCw } from "lucide-react";
import { formatAutomationDaysLabel } from "../services/storage";
import {
  fetchDetailedWeather,
  type DetailedWeather,
} from "../services/weather";
import type { AutomationItem, WeatherSettings } from "../types/reminder";
import { BrushStrokeRow } from "./BrushStrokeRow";

interface WeatherReportViewProps {
  weatherSettings: WeatherSettings;
  weatherAutomations: AutomationItem[];
  onBack: () => void;
  onSaveWeather: (settings: WeatherSettings) => void;
  onOpenAddWeather: () => void;
  onEditWeatherAutomation: (item: AutomationItem) => void;
  onToast: (message: string) => void;
}

function formatTime12(hour: number, minute: number): string {
  const d = new Date();
  d.setHours(hour, minute, 0, 0);
  return new Intl.DateTimeFormat("en-US", {
    hour: "numeric",
    minute: "2-digit",
    hour12: true,
  }).format(d);
}

export function WeatherReportView({
  weatherSettings,
  weatherAutomations,
  onBack,
  onSaveWeather,
  onOpenAddWeather,
  onEditWeatherAutomation,
  onToast,
}: WeatherReportViewProps) {
  const [cityInput, setCityInput] = useState(
    () => weatherSettings.city.trim() || "Bengaluru"
  );
  const [weather, setWeather] = useState<DetailedWeather | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const loadWeather = useCallback(async (targetCity: string) => {
    setLoading(true);
    setErrorMsg(null);
    try {
      const data = await fetchDetailedWeather(targetCity);
      setWeather(data);
    } catch (err) {
      setErrorMsg(
        err instanceof Error ? err.message : "Could not load weather."
      );
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const initialCity = weatherSettings.city.trim() || "Bengaluru";
    setCityInput(initialCity);
    void loadWeather(initialCity);
  }, [weatherSettings.city, loadWeather]);

  const handleCitySubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = cityInput.trim();
    if (!trimmed) {
      onToast("Enter a city first.");
      return;
    }
    onSaveWeather({
      city: trimmed,
      language: "en",
      enabled: weatherSettings.enabled,
    });
    void loadWeather(trimmed);
  };

  return (
    <div className="flex min-h-screen flex-col bg-[#F5FAF7] bg-[radial-gradient(circle_at_68%_12%,rgba(182,226,207,0.55),rgba(246,251,249,1)_52%)] text-[#1E2523]">
      <div className="mx-auto flex w-full max-w-md flex-1 flex-col">
        {/* Top Bar */}
        <header className="relative flex items-center justify-center px-5 pt-6 pb-4">
          <button
            type="button"
            onClick={onBack}
            aria-label="Back"
            className="absolute left-1 flex h-11 w-11 items-center justify-center rounded-xl text-[#2A3330] transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#4E9D80]"
          >
            <ChevronLeft className="h-6 w-6" />
          </button>

          <h1 className="text-[18px] font-semibold tracking-tight text-[#1E2523]">
            Weather
          </h1>

          <button
            type="button"
            onClick={() => void loadWeather(cityInput)}
            aria-label="Refresh weather"
            className="absolute right-5 flex h-10 w-10 items-center justify-center rounded-xl text-[#2A3330] transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#4E9D80]"
          >
            <RefreshCw
              className={`h-4 w-4 ${loading ? "animate-spin" : ""}`}
            />
          </button>
        </header>

        <div className="flex flex-1 flex-col px-5 pt-1 pb-8">
          <div className="space-y-4">
            {/* City Input */}
            <form onSubmit={handleCitySubmit}>
              <div className="relative">
                <MapPin className="pointer-events-none absolute top-1/2 left-3.5 h-4 w-4 -translate-y-1/2 text-[#F97316]" />
                <input
                  type="text"
                  value={cityInput}
                  onChange={(e) => setCityInput(e.target.value)}
                  placeholder="Enter city (e.g. Bengaluru)"
                  aria-label="City"
                  className="min-h-[48px] w-full bg-transparent pr-3.5 pl-9 text-[16px] font-bold text-black placeholder:text-black/50 focus:outline-none"
                />
              </div>
            </form>

            {/* Current Weather Hero (unboxed) */}
            <div aria-label="Current weather details" className="px-1">
              {loading && !weather ? (
                <div className="flex flex-col items-center justify-center py-6 text-center">
                  <RefreshCw className="h-6 w-6 animate-spin text-[#4E9D80]" />
                  <p className="mt-2 text-sm font-medium text-[#66736E]">
                    Fetching live weather...
                  </p>
                </div>
              ) : errorMsg && !weather ? (
                <div className="py-6 text-center">
                  <p className="text-sm font-semibold text-red-600">
                    {errorMsg}
                  </p>
                  <button
                    type="button"
                    onClick={() => void loadWeather(cityInput)}
                    className="mt-3 rounded-full bg-[#4E9D80]/12 px-4 py-2 text-xs font-semibold text-[#4E9D80]"
                  >
                    Try again
                  </button>
                </div>
              ) : (
                weather && (
                  <>
                    <div className="flex items-center gap-4 py-2">
                      <img
                        src="./automation-assets/weather-sun-cloud.png"
                        alt=""
                        className="h-[74px] w-auto shrink-0 object-contain"
                      />
                      <div>
                        <p className="font-mono-tabular text-[42px] font-bold leading-none text-[#1E2523]">
                          {weather.temperatureC}°C
                        </p>
                        <p className="mt-1.5 text-[13px] font-medium text-[#66736E]">
                          Feels like {weather.feelsLikeC}°C
                        </p>
                      </div>
                    </div>

                    {errorMsg && (
                      <p className="mt-2 text-xs font-medium text-red-600">
                        {errorMsg}
                      </p>
                    )}
                  </>
                )
              )}
            </div>

            {/* Add weather Button */}
            <div>
              <button
                type="button"
                onClick={onOpenAddWeather}
                className="flex min-h-[54px] w-full items-center justify-center rounded-[28px] bg-[#F97316] px-5 py-3.5 text-[15.5px] font-semibold text-white shadow-sm transition-colors hover:bg-[#EA580C] active:scale-[0.99] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#1E2523]"
              >
                Add weather
              </button>
            </div>

            {weatherAutomations.length > 0 && (
              <div className="-mx-2.5 space-y-4 pt-2">
                {[...weatherAutomations]
                  .sort((a, b) =>
                    a.hour !== b.hour ? a.hour - b.hour : a.minute - b.minute
                  )
                  .map((auto, index) => {
                    const dayLabel = formatAutomationDaysLabel(auto.days);
                    const rightLabel = `${dayLabel}\n${formatTime12(auto.hour, auto.minute)}`;
                    return (
                      <div
                        key={auto.id}
                        className={auto.enabled ? undefined : "opacity-60"}
                      >
                        <BrushStrokeRow
                          index={index}
                          title={`Weather Report ${auto.city}`}
                          subtitle={rightLabel}
                          showSerialNumber={false}
                          onClick={() => onEditWeatherAutomation(auto)}
                        />
                      </div>
                    );
                  })}
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
