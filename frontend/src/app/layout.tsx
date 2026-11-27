import type { Metadata } from "next";
import { Inter, Manrope } from "next/font/google";
import { NextIntlClientProvider } from "next-intl";
import { getLocale } from "next-intl/server";
import { Suspense } from "react";
import { Faro } from "@/components/faro";
import { TooltipProvider } from "@/components/ui/tooltip";
import "./globals.css";

const inter = Inter({ subsets: ["latin"], variable: "--font-inter" });
const manrope = Manrope({ subsets: ["latin"], weight: ["600", "700"], variable: "--font-manrope" });

export const metadata: Metadata = { title: "Compass Admin" };

export default async function RootLayout({ children }: { children: React.ReactNode }) {
  const locale = await getLocale();
  return (
    <html lang={locale} className={`${inter.variable} ${manrope.variable}`}>
      <body>
        <NextIntlClientProvider>
          <TooltipProvider delayDuration={150}>{children}</TooltipProvider>
        </NextIntlClientProvider>
        <Suspense>
          <Faro />
        </Suspense>
      </body>
    </html>
  );
}
