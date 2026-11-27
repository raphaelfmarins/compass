import { render } from "@testing-library/react";
import { NextIntlClientProvider } from "next-intl";
import messages from "../../messages/en-US.json";
import { TooltipProvider } from "@/components/ui/tooltip";

export function renderWithIntl(ui: React.ReactElement) {
  return render(
    <NextIntlClientProvider locale="en-US" timeZone="UTC" messages={messages}>
      <TooltipProvider delayDuration={0}>{ui}</TooltipProvider>
    </NextIntlClientProvider>,
  );
}
