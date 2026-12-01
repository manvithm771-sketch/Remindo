import { useState, type FormEvent } from "react";
import type { UserAccount } from "../types/reminder";

const REGISTRATION_ENDPOINT = "https://script.google.com/macros/s/AKfycbxSOQbmxVbQ7jn9YQ4eqiLFXB3bWyGKnA0WJRI_bcpw52sVUTAHqHyHl8BGtBOowgTm/exec";

interface OnboardingAccountViewProps {
  onComplete: (account: Omit<UserAccount, "createdAt">) => void;
}

const ALLOWED_EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/i;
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

  const [isSubmitting, setIsSubmitting] = useState(false);

  const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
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
    setIsSubmitting(true);
    try {
      // Apps Script accepts this simple text/plain POST without a browser CORS preflight.
      // Its response is opaque in no-cors mode, so successful delivery must be verified in the Sheet.
      await fetch(REGISTRATION_ENDPOINT, {
        method: "POST",
        mode: "no-cors",
        headers: { "Content-Type": "text/plain;charset=UTF-8" },
        body: JSON.stringify({
          name: trimmedName,
          email: trimmedEmail,
          phone: trimmedPhone,
          city: trimmedCity,
        }),
      });

      onComplete({
        firstName: trimmedName,
        phoneNumber: trimmedPhone,
        email: trimmedEmail,
        city: trimmedCity,
      });
    } catch {
      setError("Registration could not be sent. Check your internet connection and try again.");
    } finally {
      setIsSubmitting(false);
    }
  };

  const fieldStyle = { left: "3.3%", width: "93.4%", height: "6.5%" };
  const coverStyle = { left: "12.5%", right: "2.5%", top: "13%", bottom: "13%", background: "#FFFFFF" };
  const inputAreaStyle = { left: "12.5%", right: "2.5%", top: 0, bottom: 0 };
  const inputClass = "absolute inset-0 h-full w-full box-border border-0 bg-transparent px-0 py-0 text-[clamp(13px,2.2vh,18px)] leading-normal font-medium text-[#141A5E] focus:outline-none";

  const renderField = (
    top: string,
    label: string,
    type: string,
    value: string,
    onChange: (value: string) => void,
    autoComplete: string,
    inputMode?: "tel" | "email",
  ) => (
    <div className="absolute" style={{ ...fieldStyle, top }}>
      {/* The artwork already contains printed field labels. This white inset clears only that text area,
          preserving the original field shape, icon, shadows, and overall artwork. */}
      <div aria-hidden="true" className="absolute" style={coverStyle} />
      <div className="absolute" style={inputAreaStyle}>
        <input
          aria-label={label}
          type={type}
          inputMode={inputMode}
          autoComplete={autoComplete}
          value={value}
          onChange={(event) => onChange(event.target.value)}
          className={inputClass}
        />
      </div>
    </div>
  );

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
          {renderField("36.5%", "First Name", "text", firstName, setFirstName, "given-name")}
          {renderField("45.7%", "Phone Number", "tel", phoneNumber, setPhoneNumber, "tel", "tel")}
          {renderField("55.0%", "Email", "email", email, setEmail, "email", "email")}
          {renderField("64.1%", "Your City", "text", city, setCity, "address-level2")}
          <button
            type="submit"
            disabled={isSubmitting}
            aria-label="Create account"
            className="absolute border-0 bg-transparent"
            style={{ left: "8.5%", top: "73.6%", width: "83%", height: "6.5%" }}
          />
          {error && (
            <p
              role="alert"
              className="absolute left-[6%] right-[6%] top-[82.0%] text-center text-[clamp(11px,1.7vh,14px)] font-semibold text-[#C62828]"
            >
              {error}
            </p>
          )}
        </form>
      </div>
    </div>
  );
}
