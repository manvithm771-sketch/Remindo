import { useEffect, useRef, useState } from "react";
import { playWheelTickSound, warmUpAudio } from "../services/soundEffects";

interface WaterQuantityFieldProps {
  id?: string;
  value: string;
  onChange: (value: string) => void;
}

const WHEEL_ITEM_HEIGHT = 44;

const HYDRATION_QUANTITIES: readonly string[] = [
  ...Array.from({ length: 18 }, (_, i) => `${100 + i * 50} mL`),
  ...Array.from({ length: 19 }, (_, i) => {
    const liters = 1 + i * 0.5;
    return `${Number.isInteger(liters) ? liters.toFixed(0) : liters.toFixed(1)} L`;
  }),
];

function findQuantityIndex(raw: string): number {
  const normalized = raw.trim().toLowerCase().replace(/\s+/g, " ");
  if (!normalized) return 3; // Default scroll position: 250 mL
  const exactIdx = HYDRATION_QUANTITIES.findIndex(
    (q) => q.toLowerCase() === normalized
  );
  return exactIdx >= 0 ? exactIdx : 3;
}

export function WaterQuantityField({
  id = "hydration-quantity",
  value,
  onChange,
}: WaterQuantityFieldProps) {
  const [modalOpen, setModalOpen] = useState(false);
  const [selectedIndex, setSelectedIndex] = useState(() =>
    findQuantityIndex(value)
  );

  const listRef = useRef<HTMLDivElement | null>(null);
  const scrollTimerRef = useRef<number | null>(null);
  const lastTickIndexRef = useRef<number>(selectedIndex);
  const dragStateRef = useRef<{
    active: boolean;
    moved: boolean;
    startY: number;
    startScrollTop: number;
  }>({ active: false, moved: false, startY: 0, startScrollTop: 0 });
  const suppressClickRef = useRef(false);
  const [dragging, setDragging] = useState(false);

  useEffect(() => {
    if (!modalOpen) return;
    const el = listRef.current;
    if (!el) return;
    lastTickIndexRef.current = selectedIndex;
    el.scrollTo({
      top: selectedIndex * WHEEL_ITEM_HEIGHT,
      behavior: "instant" as ScrollBehavior,
    });
  }, [modalOpen, selectedIndex]);

  useEffect(() => {
    return () => {
      if (scrollTimerRef.current !== null) {
        window.clearTimeout(scrollTimerRef.current);
      }
    };
  }, []);

  const openModal = () => {
    warmUpAudio();
    const idx = findQuantityIndex(value);
    setSelectedIndex(idx);
    lastTickIndexRef.current = idx;
    setModalOpen(true);
  };

  const snapToNearest = () => {
    const el = listRef.current;
    if (!el) return;
    const idx = Math.round(el.scrollTop / WHEEL_ITEM_HEIGHT);
    const clamped = Math.max(
      0,
      Math.min(HYDRATION_QUANTITIES.length - 1, idx)
    );
    if (clamped !== selectedIndex) {
      setSelectedIndex(clamped);
    }
    el.scrollTo({
      top: clamped * WHEEL_ITEM_HEIGHT,
      behavior: "smooth",
    });
  };

  const handleScroll = () => {
    const el = listRef.current;
    if (!el) return;

    const currentIdx = Math.max(
      0,
      Math.min(
        HYDRATION_QUANTITIES.length - 1,
        Math.round(el.scrollTop / WHEEL_ITEM_HEIGHT)
      )
    );
    if (currentIdx !== lastTickIndexRef.current) {
      const direction = currentIdx < lastTickIndexRef.current ? "up" : "down";
      lastTickIndexRef.current = currentIdx;
      playWheelTickSound(direction);
    }

    if (dragStateRef.current.active) return;

    if (scrollTimerRef.current !== null) {
      window.clearTimeout(scrollTimerRef.current);
    }
    scrollTimerRef.current = window.setTimeout(() => {
      snapToNearest();
    }, 80);
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    if (e.pointerType !== "mouse") return;
    const el = listRef.current;
    if (!el) return;
    warmUpAudio();
    dragStateRef.current = {
      active: true,
      moved: false,
      startY: e.clientY,
      startScrollTop: el.scrollTop,
    };
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    const st = dragStateRef.current;
    if (!st.active) return;
    const el = listRef.current;
    if (!el) return;
    const dy = e.clientY - st.startY;
    if (!st.moved && Math.abs(dy) > 4) {
      st.moved = true;
      suppressClickRef.current = true;
      setDragging(true);
      e.currentTarget.setPointerCapture(e.pointerId);
    }
    if (st.moved) {
      el.scrollTop = st.startScrollTop - dy;
    }
  };

  const handlePointerEnd = () => {
    const st = dragStateRef.current;
    if (!st.active) return;
    const wasMoved = st.moved;
    dragStateRef.current.active = false;
    dragStateRef.current.moved = false;
    setDragging(false);
    if (wasMoved) {
      snapToNearest();
      window.setTimeout(() => {
        suppressClickRef.current = false;
      }, 60);
    }
  };

  return (
    <div>
      <button
        id={id}
        type="button"
        onClick={openModal}
        className={`mt-1.5 flex min-h-[52px] w-full items-center rounded-xl border-[1.5px] border-black bg-transparent px-3.5 text-left text-[15px] transition-colors hover:bg-black/5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-black ${
          value ? "font-medium text-black" : "text-black/55"
        }`}
      >
        {value || "Tap to set quantity (100 mL – 10 L)"}
      </button>

      {modalOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Set water quantity"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-xs"
        >
          <div className="w-full max-w-sm rounded-[22px] border-[1.5px] border-black bg-[#FADFB6] p-5 shadow-xl">
            <h2 className="text-center text-base font-bold text-black">
              Water Quantity
            </h2>
            <p className="mt-0.5 text-center text-xs font-medium text-black/70">
              Scroll to choose between 100 mL and 10 L
            </p>

            <div className="mt-4 rounded-2xl border-[1.5px] border-black bg-[#F3E9D9]/55 px-3 py-2">
              <div className="relative h-[176px] overflow-hidden">
                <div
                  aria-hidden="true"
                  className="pointer-events-none absolute inset-x-1 top-1/2 z-0 h-[44px] -translate-y-1/2 rounded-lg border-y-[1.5px] border-black/80 bg-black/5"
                />
                <div
                  ref={listRef}
                  aria-label="Water quantity wheel"
                  onScroll={handleScroll}
                  onPointerDown={handlePointerDown}
                  onPointerMove={handlePointerMove}
                  onPointerUp={handlePointerEnd}
                  onPointerCancel={handlePointerEnd}
                  className={`relative z-10 h-full touch-pan-y select-none overflow-y-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden ${
                    dragging ? "cursor-grabbing" : "snap-y snap-mandatory cursor-grab"
                  }`}
                >
                  <div className="h-[66px]" />
                  {HYDRATION_QUANTITIES.map((qty, idx) => {
                    const active = idx === selectedIndex;
                    return (
                      <button
                        key={qty}
                        type="button"
                        onClick={() => {
                          if (suppressClickRef.current) return;
                          if (idx !== lastTickIndexRef.current) {
                            playWheelTickSound(
                              idx < lastTickIndexRef.current ? "up" : "down"
                            );
                            lastTickIndexRef.current = idx;
                          }
                          setSelectedIndex(idx);
                          listRef.current?.scrollTo({
                            top: idx * WHEEL_ITEM_HEIGHT,
                            behavior: "smooth",
                          });
                        }}
                        className={`font-mono-tabular flex h-[44px] w-full snap-center items-center justify-center text-[20px] transition-colors ${
                          active
                            ? "font-bold text-black"
                            : "font-medium text-black/45"
                        }`}
                      >
                        {qty}
                      </button>
                    );
                  })}
                  <div className="h-[66px]" />
                </div>
              </div>
            </div>

            <div className="mt-4 flex gap-2.5">
              <button
                type="button"
                onClick={() => setModalOpen(false)}
                className="min-h-[44px] flex-1 rounded-xl border-[1.5px] border-black text-sm font-semibold text-black hover:bg-black/5"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  const chosen = HYDRATION_QUANTITIES[selectedIndex] ?? "250 mL";
                  onChange(chosen);
                  setModalOpen(false);
                }}
                className="min-h-[44px] flex-1 rounded-xl bg-black text-sm font-semibold text-[#FADFB6] hover:opacity-90"
              >
                Set Quantity
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
