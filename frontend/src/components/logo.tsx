export function Logo({ size = 28 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 48 48" aria-hidden className="shrink-0">
      <circle cx="24" cy="24" r="22" fill="var(--primary)" />
      <polygon points="24,9 29,24 24,39 19,24" fill="var(--background)" />
      <polygon points="24,9 29,24 19,24" fill="#9FD3C2" />
    </svg>
  );
}
