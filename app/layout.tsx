import type { Metadata, Viewport } from "next";
import { THEME_BOOT_SCRIPT } from "@/utils/theme";
import PWA from "@/components/PWA";
import "./globals.css";

export const metadata: Metadata = {
  title: "JaText",
  description: "Minimal real-time texting.",
  manifest: "/manifest.json",
  icons: {
    icon: [
      { url: "/icon-192.png", sizes: "192x192", type: "image/png" },
      { url: "/icon-512.png", sizes: "512x512", type: "image/png" },
    ],
    apple: [{ url: "/icon-192.png" }],
  },
};

export const viewport: Viewport = {
  themeColor: "#f1f5f9",
  viewportFit: "cover",
};

export default function RootLayout({
  children,
}: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en" className="h-full" suppressHydrationWarning>
      <head>
        <script dangerouslySetInnerHTML={{ __html: THEME_BOOT_SCRIPT }} />
      </head>
      <body className="h-full bg-gradient-to-b from-slate-100 to-zinc-100 text-[#1D1D1F] antialiased dark:from-[#0a0d12] dark:to-[#14161a] dark:text-[#f5f5f7]">
        {children}
        <PWA />
      </body>
    </html>
  );
}
