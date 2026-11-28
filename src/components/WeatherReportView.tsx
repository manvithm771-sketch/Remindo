import { useCallback, useEffect, useState } from "react";
import {
  ChevronLeft,
  CloudRain,
  Droplets,
  MapPin,
  PhoneCall,
  RefreshCw,
  Sunrise,
  Sunset,
  Wind,
} from "lucide-react";
import {
  fetchDetailedWeather,
  type DetailedWeather,
} from "../services/weather";
import type { IncomingCallPayload, WeatherSettings } from "../types/reminder";

interface WeatherReportViewProps {
  weatherSettings: WeatherSettings;
  onBack: () => void;
  onSaveWeather: (settings: WeatherSettings) => void;
  onTriggerCall: (payload: IncomingCallPayload) => void;
  onToast: (message: string) => void;
}

export function WeatherReportView({
  weatherSettings,
  onBack,
  onSaveWeather,
  onTriggerCall,
  onToast,
}: WeatherReportViewProps) {
  const [cityInput, setCityInput] = useState(
    () => weatherSettings.city.trim() || "Bengaluru"
  );
  const [weather, setWeather] = useState<DetailedWeather | null>(null);
  const [loading, setLoading] = useState(true);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [callingReport, setCallingReport] = useState(false);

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

  const handleWeatherReportCall = async () => {
    const targetCity = cityInput.trim() || weather?.city || "Bengaluru";
    setCallingReport(true);
    try {
      const data = await fetchDetailedWeather(targetCity);
      setWeather(data);
      onSaveWeather({
        city: data.city,
        language: "en",
        enabled: weatherSettings.enabled,
      });
      onTriggerCall({
        id: `weather-report-${Date.now()}`,
        title: "Weather Report",
        spokenMessage: data.spokenReport,
        source: "weather",
      });
    } catch (err) {
      onToast(
        err instanceof Error
          ? err.message
          : "Could not fetch weather for that city."
      );
    } finally {
      setCallingReport(false);
    }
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
            className="absolute left-5 flex h-10 w-10 items-center justify-center rounded-xl text-[#2A3330] transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#4E9D80]"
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

        <div className="flex flex-1 flex-col justify-between px-5 pt-1 pb-8">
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

            {/* Main Weather Display Card */}
            <section
              aria-label="Current weather details"
              className="rounded-[24px] border border-[#4E9D80]/35 bg-white p-5 shadow-[0_6px_22px_rgba(45,88,70,0.06)]"
            >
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
            </section>

            {/* Remaining details in box */}
            {weather && (
              <section
                aria-label="Additional weather details"
                className="rounded-[24px] border border-[#4E9D80]/35 bg-white p-5 shadow-[0_6px_22px_rgba(45,88,70,0.06)]"
              >
                <div className="grid grid-cols-3 gap-2">
                  <div className="rounded-2xl bg-[#F4FAF7] px-3 py-3">
                    <p className="flex items-center gap-1 text-[11px] font-semibold text-[#66736E]">
                      <CloudRain className="h-3 w-3 text-[#4E9D80]" />
                      Rain
                    </p>
                    <p className="font-mono-tabular mt-1 text-[15px] font-bold text-[#1E2523]">
                      {weather.rainChancePercent}%
                    </p>
                  </div>

                  <div className="rounded-2xl bg-[#F4FAF7] px-3 py-3">
                    <p className="flex items-center gap-1 text-[11px] font-semibold text-[#66736E]">
                      <Droplets className="h-3 w-3 text-[#4E9D80]" />
                      Humidity
                    </p>
                    <p className="font-mono-tabular mt-1 text-[15px] font-bold text-[#1E2523]">
                      {weather.humidityPercent}%
                    </p>
                  </div>

                  <div className="rounded-2xl bg-[#F4FAF7] px-3 py-3">
                    <p className="flex items-center gap-1 text-[11px] font-semibold text-[#66736E]">
                      <Wind className="h-3 w-3 text-[#4E9D80]" />
                      Wind
                    </p>
                    <p className="font-mono-tabular mt-1 text-[15px] font-bold text-[#1E2523]">
                      {weather.windKmh} km/h
                    </p>
                  </div>
                </div>

                <div className="mt-3 flex items-center justify-between rounded-2xl bg-[#F4FAF7] px-4 py-2.5 text-[12.5px] font-medium text-[#2A3330]">
                  <span className="flex items-center gap-1.5">
                    <Sunrise className="h-4 w-4 text-[#F97316]" />
                    Sunrise {weather.sunrise}
                  </span>
                  <span className="flex items-center gap-1.5">
                    <Sunset className="h-4 w-4 text-[#F97316]" />
                    Sunset {weather.sunset}
                  </span>
                </div>
              </section>
            )}
          </div>

          {/* Bottom Weather Report Button */}
          <div className="pt-6">
            <button
              type="button"
              disabled={callingReport}
              onClick={() => void handleWeatherReportCall()}
              className="flex min-h-[56px] w-full items-center justify-center gap-2.5 rounded-[28px] bg-[#F97316] px-5 py-3.5 text-[15.5px] font-semibold text-white shadow-sm transition-colors hover:bg-[#EA580C] active:scale-[0.99] disabled:opacity-60 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#1E2523]"
            >
              <PhoneCall className="h-5 w-5" />
              <span>
                {callingReport ? "Preparing Weather Report..." : "Weather Report"}
              </span>
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
