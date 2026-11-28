import { useCallback, useEffect, useRef, useState } from "react";
import {
  ChevronLeft,
  MapPin,
  RefreshCw,
} from "lucide-react";
import { formatAutomationDaysLabel } from "../services/storage";
import {
  fetchDetailedWeather,
  type DetailedWeather,
  type HourlyWeatherSlot,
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

function HourlyWeatherIcon({ slot }: { slot: HourlyWeatherSlot }) {
  if (slot.kind === "sunrise") {
    return (
      <svg viewBox="0 0 36 36" className="h-[34px] w-[34px]" aria-hidden="true">
        <path
          d="M9.5 22.5a8.5 8.5 0 0 1 17 0Z"
          fill="#F59E6C"
        />
        <path
          d="M5 23h9.5l3.5-3.5L21.5 23H31"
          fill="none"
          stroke="#FFFFFF"
          strokeWidth="2.4"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </svg>
    );
  }

  if (slot.kind === "sunset") {
    return (
      <svg viewBox="0 0 36 36" className="h-[34px] w-[34px]" aria-hidden="true">
        <path
          d="M9.5 22a8.5 8.5 0 0 1 17 0Z"
          fill="#EE7B7B"
        />
        <path
          d="M5 22.5h9.5l3.5 3.5 3.5-3.5H31"
          fill="none"
          stroke="#FFFFFF"
          strokeWidth="2.4"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </svg>
    );
  }

  const code = slot.weatherCode;
  const isNight = Boolean(slot.isNight);

  if (code >= 95) {
    return (
      <svg viewBox="0 0 36 36" className="h-[34px] w-[34px]" aria-hidden="true">
        <path
          d="M25.5 21.5H11a5.5 5.5 0 0 1-.6-11A7 7 0 0 1 24 11.2a4.8 4.8 0 0 1 1.5 10.3Z"
          fill="#787F85"
        />
        <path
          d="M27.5 20.5H15.5a4.5 4.5 0 0 1-.3-9 5.5 5.5 0 0 1 10.5.8 4 4 0 0 1 1.8 8.2Z"
          fill="#62686E"
          opacity="0.6"
        />
        <polygon points="18,16.5 13.8,24 17.5,24 15.8,30.5 22,21.5 18.2,21.5" fill="#FFE135" />
        <line x1="12.5" y1="26" x2="11" y2="29.5" stroke="#D9EFFF" strokeWidth="1.8" strokeLinecap="round" />
        <line x1="22.8" y1="25.5" x2="21.3" y2="29" stroke="#D9EFFF" strokeWidth="1.8" strokeLinecap="round" />
        <line x1="26.2" y1="24.5" x2="24.8" y2="27.8" stroke="#D9EFFF" strokeWidth="1.8" strokeLinecap="round" />
      </svg>
    );
  }

  if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) {
    return (
      <svg viewBox="0 0 36 36" className="h-[34px] w-[34px]" aria-hidden="true">
        <path
          d="M25.5 21.5H11a5.5 5.5 0 0 1-.6-11A7 7 0 0 1 24 11.2a4.8 4.8 0 0 1 1.5 10.3Z"
          fill="#DCE6E1"
        />
        <line x1="13" y1="24.5" x2="11.2" y2="29.2" stroke="#7DD3FC" strokeWidth="2" strokeLinecap="round" />
        <line x1="18.5" y1="24.5" x2="16.7" y2="29.2" stroke="#7DD3FC" strokeWidth="2" strokeLinecap="round" />
        <line x1="24" y1="24.5" x2="22.2" y2="29.2" stroke="#7DD3FC" strokeWidth="2" strokeLinecap="round" />
      </svg>
    );
  }

  if (code >= 71 && code <= 77) {
    return (
      <svg viewBox="0 0 36 36" className="h-[34px] w-[34px]" aria-hidden="true">
        <path
          d="M25.5 21.5H11a5.5 5.5 0 0 1-.6-11A7 7 0 0 1 24 11.2a4.8 4.8 0 0 1 1.5 10.3Z"
          fill="#FFFFFF"
        />
        <circle cx="13" cy="26.5" r="1.6" fill="#E0F2FE" />
        <circle cx="18.5" cy="28" r="1.6" fill="#E0F2FE" />
        <circle cx="23.5" cy="26.2" r="1.6" fill="#E0F2FE" />
      </svg>
    );
  }

  if (code === 0 || code === 1) {
    if (isNight) {
      return (
        <svg viewBox="0 0 36 36" className="h-[34px] w-[34px]" aria-hidden="true">
          <path
            d="M21.8 9.2a9 9 0 1 0 5.5 14.5 7.4 7.4 0 0 1-5.5-14.5Z"
            fill="#FDE68A"
          />
        </svg>
      );
    }
    return (
      <svg viewBox="0 0 36 36" className="h-[34px] w-[34px]" aria-hidden="true">
        <circle cx="18" cy="18" r="7.8" fill="#FFD54F" />
        <circle cx="18" cy="18" r="10.2" fill="#FFD54F" opacity="0.22" />
      </svg>
    );
  }

  if (code === 2) {
    return (
      <svg viewBox="0 0 36 36" className="h-[34px] w-[34px]" aria-hidden="true">
        {isNight ? (
          <path
            d="M22.8 8.8a6.8 6.8 0 1 0 4.2 11 5.6 5.6 0 0 1-4.2-11Z"
            fill="#FDE68A"
          />
        ) : (
          <circle cx="23" cy="14" r="5.6" fill="#FFD54F" />
        )}
        <path
          d="M24.8 25.5H10.5a5 5 0 0 1-.5-10 6.5 6.5 0 0 1 12.6.6 4.5 4.5 0 0 1 2.2 9.4Z"
          fill="#FFFFFF"
        />
      </svg>
    );
  }

  return (
    <svg viewBox="0 0 36 36" className="h-[34px] w-[34px]" aria-hidden="true">
      <path
        d="M26.5 23.5H12.5a4.8 4.8 0 0 1-.4-9.6 6.2 6.2 0 0 1 11.8.8 4.4 4.4 0 0 1 2.6 8.8Z"
        fill="#DCE6E1"
      />
      <path
        d="M24.5 25H10a5.2 5.2 0 0 1-.5-10.3A6.8 6.8 0 0 1 22.8 15.2a4.6 4.6 0 0 1 1.7 9.8Z"
        fill="#FFFFFF"
      />
    </svg>
  );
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

  const hourlyScrollRef = useRef<HTMLDivElement | null>(null);
  const dragStateRef = useRef<{
    isDragging: boolean;
    startX: number;
    scrollLeft: number;
  }>({ isDragging: false, startX: 0, scrollLeft: 0 });

  const loadWeather = useCallback(async (targetCity: string) => {
    setLoading(true);
    setErrorMsg(null);
    try {
      const data = await fetchDetailedWeather(targetCity);
      setWeather(data);
      if (hourlyScrollRef.current) {
        hourlyScrollRef.current.scrollLeft = 0;
      }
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

  const handleMouseDown = (e: React.MouseEvent<HTMLDivElement>) => {
    const el = hourlyScrollRef.current;
    if (!el) return;
    dragStateRef.current = {
      isDragging: true,
      startX: e.pageX - el.offsetLeft,
      scrollLeft: el.scrollLeft,
    };
  };

  const handleMouseMove = (e: React.MouseEvent<HTMLDivElement>) => {
    const el = hourlyScrollRef.current;
    if (!el || !dragStateRef.current.isDragging) return;
    e.preventDefault();
    const x = e.pageX - el.offsetLeft;
    const walk = x - dragStateRef.current.startX;
    el.scrollLeft = dragStateRef.current.scrollLeft - walk;
  };

  const stopDragging = () => {
    dragStateRef.current.isDragging = false;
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
                        src="/automation-assets/weather-sun-cloud.png"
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

            {/* Active Swipeable Hourly Weather Box (same style & colour) */}
            <section
              aria-label="Hourly weather forecast"
              className="relative overflow-hidden rounded-[22px] bg-[linear-gradient(180deg,#4A6B55_0%,#4E6F5A_45%,#52735E_100%)] shadow-[0_6px_20px_rgba(38,60,48,0.14)] select-none"
            >
              {/* Misty grassy meadow top strip from uploaded weather box */}
              <div
                aria-hidden="true"
                className="pointer-events-none absolute inset-x-0 top-0 h-[30px] overflow-hidden"
              >
                <img
                  src="/assets/aistudio/Screenshot_20261125_152809_Weather_90342155.jpg"
                  alt=""
                  className="h-auto w-full object-cover object-top"
                />
                <div className="absolute inset-0 bg-[linear-gradient(180deg,rgba(74,107,85,0)_0%,rgba(74,107,85,0.45)_50%,#4B6C56_82%,#4B6C56_100%)]" />
              </div>

              <div className="relative z-10 pt-[26px]">
                <p className="px-5 pb-3 text-[15.5px] font-bold leading-snug tracking-[-0.01em] text-white">
                  {weather
                    ? weather.hourlySummary
                    : "Loading hourly forecast..."}
                </p>

                <div className="mx-5 h-px bg-white/40" />

                <div
                  ref={hourlyScrollRef}
                  onMouseDown={handleMouseDown}
                  onMouseMove={handleMouseMove}
                  onMouseUp={stopDragging}
                  onMouseLeave={stopDragging}
                  className="no-scrollbar flex cursor-grab touch-pan-x items-start overflow-x-auto px-3.5 pt-3.5 pb-4 active:cursor-grabbing"
                >
                  {weather && weather.hourlySlots.length > 0 ? (
                    weather.hourlySlots.map((slot) => (
                      <div
                        key={slot.id}
                        className="flex w-[58px] shrink-0 flex-col items-center text-center"
                      >
                        <span className="whitespace-nowrap text-[12px] font-semibold tracking-tight text-white/95">
                          {slot.timeLabel}
                        </span>
                        <div className="my-2 flex h-[34px] w-[34px] items-center justify-center">
                          <HourlyWeatherIcon slot={slot} />
                        </div>
                        {slot.kind === "weather" ? (
                          <span className="font-mono-tabular text-[18px] font-bold leading-none text-white">
                            {slot.temperatureC}°
                          </span>
                        ) : (
                          <span className="mt-0.5 text-[13.5px] font-bold leading-tight text-white">
                            {slot.kind === "sunrise" ? "Sunrise" : "Sunset"}
                          </span>
                        )}
                      </div>
                    ))
                  ) : (
                    <div className="flex w-full items-center justify-between px-2 py-3">
                      {Array.from({ length: 6 }).map((_, idx) => (
                        <div
                          key={idx}
                          className="flex w-[50px] flex-col items-center gap-2.5 opacity-60"
                        >
                          <div className="h-3 w-10 rounded bg-white/30" />
                          <div className="h-7 w-7 rounded-full bg-white/25" />
                          <div className="h-4 w-7 rounded bg-white/30" />
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>
            </section>

            {/* Add weather Button directly after Rain / Hourly Box (no call icon) */}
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
