import { render } from "@testing-library/react";
import { NextIntlClientProvider } from "next-intl";
import messages from "../../messages/en-US.json";
import { TooltipProvider } from "@/components/ui/tooltip";

function Providers({ children }: { children: React.ReactNode }) {
  return (
    <NextIntlClientProvider locale="en-US" timeZone="UTC" messages={messages}>
      <TooltipProvider delayDuration={0}>{children}</TooltipProvider>
    </NextIntlClientProvider>
  );
}

/** Renders with the app's providers; `rerender` keeps them, so tests can pass new props. */
export function renderWithIntl(ui: React.ReactElement) {
  return render(ui, { wrapper: Providers });
}
