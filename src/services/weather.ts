function conditionText(code: number): string {
  if (code === 0) return "clear skies";
  if (code === 1) return "mainly clear";
  if (code === 2) return "partly cloudy";
  if (code === 3) return "overcast";
  if (code === 45 || code === 48) return "foggy";
  if (code >= 51 && code <= 67) return "drizzle or rain";
  if (code >= 71 && code <= 77) return "snowfall";
  if (code >= 80 && code <= 82) return "rain showers";
  if (code >= 95 && code <= 99) return "thunderstorms";
  return "variable conditions";
}

interface GeocodingResponse {
  results?: Array<{
    latitude: number;
    longitude: number;
    name?: string;
  }>;
}

interface ForecastResponse {
  current: {
    temperature_2m: number;
    relative_humidity_2m: number;
    apparent_temperature: number;
    weather_code: number;
    wind_speed_10m: number;
  };
  daily: {
    temperature_2m_max: number[];
    temperature_2m_min: number[];
    precipitation_probability_max: number[];
    sunrise: string[];
    sunset: string[];
  };
}

export async function buildWeatherReport(city: string): Promise<string> {
  const trimmed = city.trim();
  if (!trimmed) {
    throw new Error("Enter a city first.");
  }

  const encodedCity = encodeURIComponent(trimmed);
  const geoRes = await fetch(
    `https://geocoding-api.open-meteo.com/v1/search?name=${encodedCity}&count=1&language=en&format=json`,
    { headers: { Accept: "application/json" } }
  );
  if (!geoRes.ok) {
    throw new Error(`Weather server returned HTTP ${geoRes.status}`);
  }

  const geo = (await geoRes.json()) as GeocodingResponse;
  if (!geo.results || geo.results.length === 0) {
    throw new Error("City not found. Check the spelling.");
  }

  const place = geo.results[0];
  const resolvedCity = place.name || trimmed;

  const forecastRes = await fetch(
    `https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}` +
      `&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m` +
      `&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset` +
      `&timezone=auto&forecast_days=1`,
    { headers: { Accept: "application/json" } }
  );
  if (!forecastRes.ok) {
    throw new Error(`Weather server returned HTTP ${forecastRes.status}`);
  }

  const forecast = (await forecastRes.json()) as ForecastResponse;
  const current = forecast.current;
  const daily = forecast.daily;

  const high = Math.trunc(daily.temperature_2m_max?.[0] ?? current.temperature_2m);
  const low = Math.trunc(daily.temperature_2m_min?.[0] ?? current.temperature_2m);
  const rain = Math.trunc(daily.precipitation_probability_max?.[0] ?? 0);
  const sunrise = (daily.sunrise?.[0] ?? "").slice(-5);
  const sunset = (daily.sunset?.[0] ?? "").slice(-5);
  const temp = Math.trunc(current.temperature_2m);
  const feels = Math.trunc(current.apparent_temperature);
  const humidity = Math.trunc(current.relative_humidity_2m);
  const wind = Math.trunc(current.wind_speed_10m);
  const condition = conditionText(current.weather_code);

  return `Here is today's weather report for ${resolvedCity}. The current temperature is ${temp} degrees Celsius, and the condition is ${condition}. It feels like ${feels} degrees. Today's high is ${high} degrees and low is ${low} degrees Celsius. The maximum chance of rain is ${rain} percent. Humidity is ${humidity} percent. Wind speed is ${wind} kilometres per hour. Sunrise is at ${sunrise} and sunset is at ${sunset}.`;
}

export interface WeatherSnapshot {
  city: string;
  temperatureC: number;
  condition: string;
}

export interface DetailedWeather {
  city: string;
  country: string;
  temperatureC: number;
  feelsLikeC: number;
  condition: string;
  highC: number;
  lowC: number;
  humidityPercent: number;
  windKmh: number;
  rainChancePercent: number;
  sunrise: string;
  sunset: string;
  spokenReport: string;
}

function titleCaseCondition(code: number): string {
  const raw = conditionText(code);
  return raw.replace(/\b\w/g, (ch) => ch.toUpperCase());
}

export async function fetchDetailedWeather(city: string): Promise<DetailedWeather> {
  const trimmed = city.trim() || "Bengaluru";
  const encodedCity = encodeURIComponent(trimmed);
  const geoRes = await fetch(
    `https://geocoding-api.open-meteo.com/v1/search?name=${encodedCity}&count=1&language=en&format=json`,
    { headers: { Accept: "application/json" } }
  );
  if (!geoRes.ok) {
    throw new Error(`Weather server returned HTTP ${geoRes.status}`);
  }
  const geo = (await geoRes.json()) as {
    results?: Array<{
      latitude: number;
      longitude: number;
      name?: string;
      country?: string;
    }>;
  };
  if (!geo.results || geo.results.length === 0) {
    throw new Error("City not found. Check the spelling.");
  }
  const place = geo.results[0];
  const resolvedCity = place.name || trimmed;
  const country = place.country || "";

  const forecastRes = await fetch(
    `https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}` +
      `&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m` +
      `&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset` +
      `&timezone=auto&forecast_days=1`,
    { headers: { Accept: "application/json" } }
  );
  if (!forecastRes.ok) {
    throw new Error(`Weather server returned HTTP ${forecastRes.status}`);
  }
  const forecast = (await forecastRes.json()) as ForecastResponse;
  const current = forecast.current;
  const daily = forecast.daily;

  const highC = Math.round(daily.temperature_2m_max?.[0] ?? current.temperature_2m);
  const lowC = Math.round(daily.temperature_2m_min?.[0] ?? current.temperature_2m);
  const rainChancePercent = Math.round(daily.precipitation_probability_max?.[0] ?? 0);
  const sunrise = (daily.sunrise?.[0] ?? "").slice(-5) || "--:--";
  const sunset = (daily.sunset?.[0] ?? "").slice(-5) || "--:--";
  const temperatureC = Math.round(current.temperature_2m);
  const feelsLikeC = Math.round(current.apparent_temperature);
  const humidityPercent = Math.round(current.relative_humidity_2m);
  const windKmh = Math.round(current.wind_speed_10m);
  const spokenCondition = conditionText(current.weather_code);
  const condition = titleCaseCondition(current.weather_code);

  const spokenReport = `Here is today's weather report for ${resolvedCity}. The current temperature is ${temperatureC} degrees Celsius, and the condition is ${spokenCondition}. It feels like ${feelsLikeC} degrees. Today's high is ${highC} degrees and low is ${lowC} degrees Celsius. The maximum chance of rain is ${rainChancePercent} percent. Humidity is ${humidityPercent} percent. Wind speed is ${windKmh} kilometres per hour. Sunrise is at ${sunrise} and sunset is at ${sunset}.`;

  return {
    city: resolvedCity,
    country,
    temperatureC,
    feelsLikeC,
    condition,
    highC,
    lowC,
    humidityPercent,
    windKmh,
    rainChancePercent,
    sunrise,
    sunset,
    spokenReport,
  };
}

export async function fetchWeatherSnapshot(city: string): Promise<WeatherSnapshot> {
  const trimmed = city.trim() || "Bengaluru";
  const encodedCity = encodeURIComponent(trimmed);
  const geoRes = await fetch(
    `https://geocoding-api.open-meteo.com/v1/search?name=${encodedCity}&count=1&language=en&format=json`,
    { headers: { Accept: "application/json" } }
  );
  if (!geoRes.ok) {
    throw new Error(`Weather server returned HTTP ${geoRes.status}`);
  }
  const geo = (await geoRes.json()) as GeocodingResponse;
  if (!geo.results || geo.results.length === 0) {
    throw new Error("City not found.");
  }
  const place = geo.results[0];
  const resolvedCity = place.name || trimmed;

  const forecastRes = await fetch(
    `https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}` +
      `&current=temperature_2m,weather_code&timezone=auto&forecast_days=1`,
    { headers: { Accept: "application/json" } }
  );
  if (!forecastRes.ok) {
    throw new Error(`Weather server returned HTTP ${forecastRes.status}`);
  }
  const forecast = (await forecastRes.json()) as ForecastResponse;
  return {
    city: resolvedCity,
    temperatureC: Math.round(forecast.current.temperature_2m),
    condition: titleCaseCondition(forecast.current.weather_code),
  };
}
