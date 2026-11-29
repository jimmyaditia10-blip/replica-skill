export function Logo({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 64 64" className={className} aria-hidden="true">
      <rect width="64" height="64" rx="16" fill="var(--primary)" />
      <rect x="14" y="14" width="22" height="22" rx="5" fill="none" stroke="var(--primary-foreground)" strokeWidth="5" />
      <rect x="28" y="28" width="22" height="22" rx="5" fill="var(--primary-foreground)" />
    </svg>
  );
}