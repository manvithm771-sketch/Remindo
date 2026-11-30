import { useState, type FormEvent } from "react";
import { Mail, Phone, User } from "lucide-react";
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

export function OnboardingAccountView({
  onComplete,
}: OnboardingAccountViewProps) {
  const [firstName, setFirstName] = useState("");
  const [phoneNumber, setPhoneNumber] = useState("");
  const [email, setEmail] = useState("");
  const [submitted, setSubmitted] = useState(false);

  const [nameError, setNameError] = useState<string | null>(null);
  const [phoneError, setPhoneError] = useState<string | null>(null);
  const [emailError, setEmailError] = useState<string | null>(null);

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setSubmitted(true);

    const trimmedName = firstName.trim();
    const trimmedPhone = phoneNumber.trim();
    const trimmedEmail = email.trim();

    const nextNameError = trimmedName ? null : "Please enter your first name.";
    const nextPhoneError = validatePhone(trimmedPhone)
      ? null
      : "Please enter a valid phone number.";
    const nextEmailError = ALLOWED_EMAIL_REGEX.test(trimmedEmail)
      ? null
      : "Invalid email";

    setNameError(nextNameError);
    setPhoneError(nextPhoneError);
    setEmailError(nextEmailError);

    if (nextNameError || nextPhoneError || nextEmailError) {
      return;
    }

    onComplete({
      firstName: trimmedName,
      phoneNumber: trimmedPhone,
      email: trimmedEmail.toLowerCase(),
    });
  };

  return (
    <div className="min-h-screen w-full bg-[#F8F9FB] text-[#141A5E] lg:grid lg:grid-cols-12">
      {/* Desktop Left Brand Showcase */}
      <aside className="hidden lg:col-span-5 lg:flex lg:flex-col lg:items-center lg:justify-center lg:bg-[#141A5E] lg:p-10">
        <div className="w-full max-w-[380px] overflow-hidden rounded-3xl shadow-2xl">
          <img
            src="./assets/aistudio/file_000000009e18820887c744f2f4318302_4b1252d3.png"
            alt="REMINDO"
            referrerPolicy="no-referrer"
            className="aspect-[875/472] w-full object-cover object-top select-none"
          />
        </div>
        <p className="mt-6 max-w-xs text-center text-sm leading-relaxed text-[#D8DEF7]">
          Set up your profile once to start scheduling spoken reminder calls and
          daily automations.
        </p>
      </aside>

      {/* Mobile Full-Bleed Screen Matching Uploaded Design + Desktop Right Form Column */}
      <div className="mx-auto flex min-h-screen w-full max-w-[460px] flex-col justify-between bg-[#F8F9FB] lg:col-span-7 lg:max-w-xl lg:justify-center">
        {/* Top Navy Curved Header With Uploaded REMINDO Artwork (Mobile/Tablet) */}
        <div className="w-full shrink-0 overflow-hidden lg:hidden">
          <div className="aspect-[875/472] w-full overflow-hidden rounded-b-[46px] bg-[#141A5E] shadow-[0_8px_24px_rgba(20,26,94,0.16)]">
            <img
              src="./assets/aistudio/file_000000009e18820887c744f2f4318302_4b1252d3.png"
              alt="REMINDO"
              referrerPolicy="no-referrer"
              className="h-full w-full object-cover object-top select-none"
            />
          </div>
        </div>

        {/* Center Create An Account Form */}
        <main className="flex flex-1 flex-col justify-center px-6 py-7 sm:px-8">
          <h1 className="text-center text-[27px] font-medium tracking-tight text-[#141A5E] text-balance sm:text-[30px]">
            Create An Account
          </h1>

          <form
            onSubmit={handleSubmit}
            noValidate
            className="mx-auto mt-7 w-full max-w-[380px] space-y-4"
          >
            {/* First Name */}
            <div>
              <label htmlFor="onboarding-first-name" className="sr-only">
                First Name
              </label>
              <div
                className={`flex min-h-[56px] items-center gap-3.5 rounded-[16px] border bg-white px-4 shadow-[0_6px_20px_rgba(16,24,64,0.07)] transition-colors focus-within:border-[#141A5E] ${
                  nameError ? "border-[#D92D20]" : "border-[#ECEFF5]"
                }`}
              >
                <User
                  className="h-5 w-5 shrink-0 fill-[#141A5E] text-[#141A5E]"
                  strokeWidth={1.8}
                  aria-hidden="true"
                />
                <input
                  id="onboarding-first-name"
                  type="text"
                  value={firstName}
                  autoComplete="given-name"
                  placeholder="First Name"
                  aria-invalid={Boolean(nameError)}
                  onChange={(e) => {
                    const next = e.target.value;
                    setFirstName(next);
                    if (submitted) {
                      setNameError(
                        next.trim() ? null : "Please enter your first name."
                      );
                    }
                  }}
                  className="w-full bg-transparent text-[15px] font-medium text-[#141A5E] placeholder:font-normal placeholder:text-[#232A6B]/70 focus:outline-none"
                />
              </div>
              {nameError && (
                <p
                  role="alert"
                  className="mt-1.5 pl-2 text-xs font-medium text-[#D92D20]"
                >
                  {nameError}
                </p>
              )}
            </div>

            {/* Phone Number */}
            <div>
              <label htmlFor="onboarding-phone" className="sr-only">
                Phone Number
              </label>
              <div
                className={`flex min-h-[56px] items-center gap-3.5 rounded-[16px] border bg-white px-4 shadow-[0_6px_20px_rgba(16,24,64,0.07)] transition-colors focus-within:border-[#141A5E] ${
                  phoneError ? "border-[#D92D20]" : "border-[#ECEFF5]"
                }`}
              >
                <Phone
                  className="h-5 w-5 shrink-0 fill-[#141A5E] text-[#141A5E]"
                  strokeWidth={1.8}
                  aria-hidden="true"
                />
                <input
                  id="onboarding-phone"
                  type="tel"
                  inputMode="tel"
                  value={phoneNumber}
                  autoComplete="tel"
                  placeholder="Phone Number"
                  aria-invalid={Boolean(phoneError)}
                  onChange={(e) => {
                    const next = e.target.value;
                    setPhoneNumber(next);
                    if (submitted) {
                      setPhoneError(
                        validatePhone(next)
                          ? null
                          : "Please enter a valid phone number."
                      );
                    }
                  }}
                  className="w-full bg-transparent text-[15px] font-medium text-[#141A5E] placeholder:font-normal placeholder:text-[#232A6B]/70 focus:outline-none"
                />
              </div>
              {phoneError && (
                <p
                  role="alert"
                  className="mt-1.5 pl-2 text-xs font-medium text-[#D92D20]"
                >
                  {phoneError}
                </p>
              )}
            </div>

            {/* Email (@gmail.com or @email.com required) */}
            <div>
              <label htmlFor="onboarding-email" className="sr-only">
                Email
              </label>
              <div
                className={`flex min-h-[56px] items-center gap-3.5 rounded-[16px] border bg-white px-4 shadow-[0_6px_20px_rgba(16,24,64,0.07)] transition-colors focus-within:border-[#141A5E] ${
                  emailError ? "border-[#D92D20]" : "border-[#ECEFF5]"
                }`}
              >
                <Mail
                  className="h-5 w-5 shrink-0 text-[#141A5E]"
                  strokeWidth={2.2}
                  aria-hidden="true"
                />
                <input
                  id="onboarding-email"
                  type="email"
                  inputMode="email"
                  value={email}
                  autoComplete="email"
                  placeholder="Email"
                  aria-invalid={Boolean(emailError)}
                  onChange={(e) => {
                    const next = e.target.value;
                    setEmail(next);
                    if (submitted) {
                      setEmailError(
                        ALLOWED_EMAIL_REGEX.test(next.trim())
                          ? null
                          : "Invalid email"
                      );
                    }
                  }}
                  className="w-full bg-transparent text-[15px] font-medium text-[#141A5E] placeholder:font-normal placeholder:text-[#232A6B]/70 focus:outline-none"
                />
              </div>
              {emailError && (
                <p
                  role="alert"
                  className="mt-1.5 pl-2 text-xs font-medium text-[#D92D20]"
                >
                  {emailError}
                </p>
              )}
            </div>

            <div className="pt-3">
              <button
                type="submit"
                className="mx-auto flex min-h-[54px] w-full max-w-[310px] items-center justify-center rounded-full bg-[#141A5E] px-8 py-3 text-[16px] font-medium text-white shadow-[0_10px_24px_rgba(20,26,94,0.28)] transition-transform duration-150 hover:bg-[#192172] active:scale-[0.98] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#141A5E]"
              >
                Create
              </button>
            </div>
          </form>
        </main>

        {/* Bottom Navy Curved Footer Bar (Mobile/Tablet) */}
        <div
          aria-hidden="true"
          className="h-[62px] w-full shrink-0 rounded-t-[44px] bg-[#141A5E] lg:hidden"
        />
      </div>
    </div>
  );
}
