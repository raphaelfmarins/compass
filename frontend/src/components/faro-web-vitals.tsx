"use client";

import { useEffect } from "react";
import { sanitizeUrl } from "@/lib/telemetry-url";

/**
 * Sends Web Vitals (LCP, INP, CLS, FCP, TTFB) to Grafana Faro. Only measurements leave the browser, with URLs stripped
 * of query and ids; no user meta, console, errors or geolocation. The SDK loads after hydration, off the critical path.
 */
export function FaroWebVitals({ url }: { url: string }) {
  useEffect(() => {
    void import("@grafana/faro-web-sdk").then(({ initializeFaro, TransportItemType, WebVitalsInstrumentation }) => {
      initializeFaro({
        url,
        app: { name: "compass-web" },
        instrumentations: [new WebVitalsInstrumentation()],
        trackGeolocation: false,
        pageTracking: { generatePageId: (location) => sanitizeUrl(location.href) },
        beforeSend: (item) => {
          if (item.type !== TransportItemType.MEASUREMENT) return null;
          const page = item.meta.page && { ...item.meta.page, url: sanitizeUrl(item.meta.page.url ?? "") };
          return { ...item, meta: { ...item.meta, page } };
        },
      });
    });
  }, [url]);
  return null;
}
