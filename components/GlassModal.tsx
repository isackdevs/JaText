"use client";

import { useEffect, useState } from "react";
import { createPortal } from "react-dom";
import { X } from "lucide-react";

export default function GlassModal({
  title,
  onClose,
  children,
  width = 420,
}: {
  title: string;
  onClose: () => void;
  children: React.ReactNode;
  width?: number;
}) {
  const [mounted, setMounted] = useState(false);
  useEffect(() => setMounted(true), []);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") onClose();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);

  if (!mounted) return null;

  // Render on document.body so backdrop-filtered ancestors (the glass
  // sidebar) cannot trap the fixed positioning.
  return createPortal(
    <div
      className="fixed inset-0 z-[100] flex animate-[jatext-fade-in_0.2s_ease-out] items-center justify-center bg-black/25 px-4 backdrop-blur-sm dark:bg-black/55"
      onClick={onClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        style={{ maxWidth: width }}
        className="w-full animate-[jatext-modal-in_0.26s_cubic-bezier(0.34,1.3,0.5,1)] overflow-hidden rounded-3xl border border-white/80 bg-white/85 shadow-[inset_0_1px_0_rgba(255,255,255,0.9),0_24px_64px_rgba(0,0,0,0.18)] backdrop-blur-2xl dark:border-white/10 dark:bg-[#16181d]/95 dark:shadow-[0_24px_64px_rgba(0,0,0,0.6)]"
      >
        <div className="flex items-center justify-between px-5 pb-1 pt-4">
          <h2 className="text-[17px] font-semibold">{title}</h2>
          <button
            onClick={onClose}
            title="Close"
            className="flex h-8 w-8 items-center justify-center rounded-full text-black/45 transition-all duration-150 hover:bg-black/5 active:scale-90 dark:text-white/50 dark:hover:bg-white/10"
          >
            <X size={17} />
          </button>
        </div>
        {children}
      </div>
    </div>,
    document.body
  );
}
