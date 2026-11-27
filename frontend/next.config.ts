import type { NextConfig } from "next";
import createNextIntlPlugin from "next-intl/plugin";

const nextConfig: NextConfig = {
  output: "standalone",
  // Partial Prerendering: the static shell is prerendered, data areas stream into Suspense boundaries.
  cacheComponents: true,
  // Links prefetch the route's App Shell, including cached session data; prefetch={true} adds URL data.
  partialPrefetching: true,
  experimental: {
    serverActions: { bodySizeLimit: "50mb" },
    // Saves the render-blocking stylesheet round trip on first load (the CSS is small).
    inlineCss: true,
  },
  async headers() {
    return [
      {
        source: "/:path*",
        headers: [
          { key: "X-Content-Type-Options", value: "nosniff" },
          { key: "X-Frame-Options", value: "DENY" },
          { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
        ],
      },
    ];
  },
};

export default createNextIntlPlugin()(nextConfig);
