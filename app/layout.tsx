import type { Metadata, Viewport } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "JaText",
  description: "Minimal real-time texting.",
};

export const viewport: Viewport = {
  themeColor: "#f1f5f9",
};

export default function RootLayout({
  children,
}: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en" className="h-full">
      <body className="h-full bg-gradient-to-b from-slate-100 to-zinc-100 text-[#1D1D1F] antialiased">
        {children}
      </body>
    </html>
  );
}
