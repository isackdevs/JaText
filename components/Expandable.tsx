"use client";

import type { ReactNode } from "react";

/**
 * Animated open/close for a list row. The grid-rows trick animates the height
 * from 0 to the content's natural size, so no fixed height is needed.
 */
export default function Expandable({
  open,
  children,
}: {
  open: boolean;
  children: ReactNode;
}) {
  return (
    <div
      className={`grid transition-[grid-template-rows,opacity] duration-200 ease-out ${
        open ? "grid-rows-[1fr] opacity-100" : "grid-rows-[0fr] opacity-0"
      }`}
      aria-hidden={!open}
    >
      <div className="min-h-0 overflow-hidden">{children}</div>
    </div>
  );
}
