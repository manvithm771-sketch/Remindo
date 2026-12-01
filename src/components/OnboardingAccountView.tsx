import { useState, type FormEvent } from "react";
import type { UserAccount } from "../types/reminder";

interface OnboardingAccountViewProps {
  onComplete: (account: Omit<UserAccount, "createdAt">) => void;
}

const ALLOWED_EMAIL_REGEX = /^[^\s@]+@(gmail\.com|email\.com)$/i;
const PHONE_ALLOWED_CHARS_REGEX = /^[+\d\s()-]{7,20}$/;

function validatePhone(value: string): boolean {
  const trimmed = value.trim();
  if (!PHONE_ALLOWED_CHARS_REGEX.test(trimmed)) return false;
  const digits = trimmed.replace(/\D/g, "");
  return digits.length >= 7 && digits.length <= 15;
}

export function OnboardingAccountView({ onComplete }: OnboardingAccountViewProps) {
  const [firstName, setFirstName] = useState("");
  const [phoneNumber, setPhoneNumber] = useState("");
  const [email, setEmail] = useState("");
  const [city, setCity] = useState("");
  const [error, setError] = useState("");

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const trimmedName = firstName.trim();
    const trimmedPhone = phoneNumber.trim();
    const trimmedEmail = email.trim().toLowerCase();
    const trimmedCity = city.trim();

    if (!trimmedName) return setError("Please enter your first name.");
    if (!validatePhone(trimmedPhone)) return setError("Please enter a valid phone number.");
    if (!ALLOWED_EMAIL_REGEX.test(trimmedEmail)) return setError("Please enter a valid Gmail or email.com address.");
    if (!trimmedCity) return setError("Please enter your city.");

    setError("");
    onComplete({
      firstName: trimmedName,
      phoneNumber: trimmedPhone,
      email: trimmedEmail,
      city: trimmedCity,
    });
  };

  const inputClass = "absolute h-[5.9%] rounded-[18px] bg-transparent pl-[15.5%] pr-[4%] text-[clamp(13px,2.2vh,18px)] font-medium text-[#141A5E] placeholder:text-[#141A5E] placeholder:opacity-100 focus:outline-none";

  return (
    <div className="flex min-h-[100dvh] w-full items-center justify-center overflow-hidden bg-[#F8F9FB]">
      <div
        className="relative h-[100dvh] w-full max-w-[45dvh] shrink-0 overflow-hidden"
        style={{ aspectRatio: "720 / 1600" }}
      >
        <img
          src="./assets/aistudio/Create_account.png"
          alt="Remindo create account"
          draggable={false}
          className="absolute inset-0 h-full w-full select-none object-fill"
        />
        <form onSubmit={handleSubmit} noValidate className="absolute inset-0">
          <input
            aria-label="First Name"
            type="text"
            autoComplete="given-name"
            placeholder="First Name"
            value={firstName}
            onChange={(e) => setFirstName(e.target.value)}
            className={inputClass}
            style={{ left: "3.3%", top: "38.2%", width: "93.4%" }}
          />
          <input
            aria-label="Phone Number"
            type="tel"
            inputMode="tel"
            autoComplete="tel"
            placeholder="Phone Number"
            value={phoneNumber}
            onChange={(e) => setPhoneNumber(e.target.value)}
            className={inputClass}
            style={{ left: "3.3%", top: "46.7%", width: "93.4%" }}
          />
          <input
            aria-label="Email"
            type="email"
            inputMode="email"
            autoComplete="email"
            placeholder="Email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className={inputClass}
            style={{ left: "3.3%", top: "55.2%", width: "93.4%" }}
          />
          <input
            aria-label="Your City"
            type="text"
            autoComplete="address-level2"
            placeholder="Your City"
            value={city}
            onChange={(e) => setCity(e.target.value)}
            className={inputClass}
            style={{ left: "3.3%", top: "63.7%", width: "93.4%" }}
          />
          <button
            type="submit"
            aria-label="Create account"
            className="absolute border-0 bg-transparent"
            style={{ left: "8.5%", top: "73.5%", width: "83%", height: "6%" }}
          />
          {error && (
            <p
              role="alert"
              className="absolute left-[6%] right-[6%] top-[81.5%] text-center text-[clamp(11px,1.7vh,14px)] font-semibold text-[#C62828]"
            >
              {error}
            </p>
          )}
        </form>
      </div>
    </div>
  );
}
