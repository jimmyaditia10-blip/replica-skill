import { Link } from "@tanstack/react-router";
import { LayoutGrid, Settings, LogOut } from "lucide-react";
import type { ReactNode } from "react";
import { supabase } from "@/integrations/supabase/client";
import { useAuth } from "@/hooks/use-auth";
import { AuthScreen } from "./AuthScreen";
import { Logo } from "./Logo";

export function AppShell({ children, title }: { children: ReactNode; title?: string }) {
  const { user, loading } = useAuth();
  if (loading) return <div className="grid min-h-dvh place-items-center text-muted-foreground">Memuat…</div>;
  if (!user) return <AuthScreen />;
  return (
    <div className="min-h-dvh pb-24">
      <header className="sticky top-0 z-20 border-b border-border bg-background/85 backdrop-blur">
        <div className="mx-auto grid max-w-3xl grid-cols-[minmax(0,1fr)_auto] items-center gap-3 px-4 py-3">
          <Link to="/" className="flex min-w-0 items-center gap-2">
            <Logo className="size-7 shrink-0" />
            <span className="truncate font-display text-base font-semibold">{title ?? "Replica AI Builder"}</span>
          </Link>
          <button aria-label="Keluar" onClick={() => supabase.auth.signOut()} className="rounded-md p-2 text-muted-foreground hover:bg-accent">
            <LogOut className="size-4" />
          </button>
        </div>
      </header>
      <main className="mx-auto max-w-3xl px-4 py-5">{children}</main>
      <nav className="fixed inset-x-0 bottom-0 z-20 border-t border-border bg-card/95 backdrop-blur">
        <div className="mx-auto grid max-w-3xl grid-cols-2">
          <Link to="/" className="flex flex-col items-center gap-1 py-3 text-xs text-muted-foreground" activeProps={{ className: "text-primary" }} activeOptions={{ exact: true }}>
            <LayoutGrid className="size-5" />Proyek
          </Link>
          <Link to="/settings" className="flex flex-col items-center gap-1 py-3 text-xs text-muted-foreground" activeProps={{ className: "text-primary" }}>
            <Settings className="size-5" />Pengaturan AI
          </Link>
        </div>
      </nav>
    </div>
  );
}