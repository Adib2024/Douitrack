// Shared helpers for Douitrack Edge Functions.
import { createClient, SupabaseClient } from "npm:@supabase/supabase-js@2.45.4";

export const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });

function timingSafeEqual(a: string, b: string): boolean {
  const ea = new TextEncoder().encode(a);
  const eb = new TextEncoder().encode(b);
  let diff = ea.length ^ eb.length;
  const n = Math.max(ea.length, eb.length);
  for (let i = 0; i < n; i++) diff |= (ea[i] ?? 0) ^ (eb[i] ?? 0);
  return diff === 0;
}

/** Returns an error Response if the bearer token is missing/wrong, else null. */
export function checkAuth(req: Request): Response | null {
  const expected = Deno.env.get("INGEST_TOKEN");
  if (!expected) return json({ error: "server not configured" }, 500);
  const header = req.headers.get("Authorization") ?? "";
  const token = header.startsWith("Bearer ") ? header.slice(7).trim() : "";
  if (!token || !timingSafeEqual(token, expected)) return json({ error: "unauthorized" }, 401);
  return null;
}

export function admin(): SupabaseClient {
  return createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
    { auth: { persistSession: false } },
  );
}

export type Rule = { keyword: string; category: string };

const escapeRe = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

/** Lowercase, drop apostrophes ("WATSON'S" == "watsons"), collapse spaces — same as Kotlin. */
const normalize = (s: string) => s.toLowerCase().replace(/['’`]/g, "").replace(/\s+/g, " ").trim();

/** Same algorithm as the Kotlin CategoryRules: word-boundary match, longest keyword wins. */
export function categorise(merchant: string | null | undefined, rules: Rule[]): string | null {
  if (!merchant) return null;
  const m = normalize(merchant);
  let best: Rule | null = null;
  for (const r of rules) {
    const kw = normalize(r.keyword);
    if (!kw) continue;
    const re = new RegExp(`(^|[^a-z0-9])${escapeRe(kw)}($|[^a-z0-9])`);
    if (re.test(m) && (!best || kw.length > best.keyword.length)) best = { keyword: kw, category: r.category };
  }
  return best?.category ?? null;
}

/** Today's date (YYYY-MM-DD) in Malaysia time. */
export function myToday(): string {
  return new Date(Date.now() + 8 * 3600_000).toISOString().slice(0, 10);
}
