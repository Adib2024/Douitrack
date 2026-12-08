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

async function sha256hex(s: string): Promise<string> {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s));
  return Array.from(new Uint8Array(d)).map((b) => b.toString(16).padStart(2, "0")).join("");
}

let ownerId: string | null = null;

/**
 * Who is calling? The owner uses the INGEST_TOKEN secret; everyone else a personal token,
 * stored only as a SHA-256 hash in `users`. Returns the user id, or an error Response.
 */
export async function authUser(req: Request): Promise<string | Response> {
  const header = req.headers.get("Authorization") ?? "";
  const token = header.startsWith("Bearer ") ? header.slice(7).trim() : "";
  if (!token || token.length > 512) return json({ error: "unauthorized" }, 401);
  const db = admin();
  const expected = Deno.env.get("INGEST_TOKEN");
  if (expected && timingSafeEqual(token, expected)) {
    if (!ownerId) {
      const { data } = await db.from("users").select("id").eq("is_owner", true).limit(1).maybeSingle();
      ownerId = data?.id ?? null;
    }
    return ownerId ?? json({ error: "server not configured" }, 500);
  }
  const { data } = await db.from("users").select("id").eq("token_hash", await sha256hex(token)).maybeSingle();
  return data?.id ?? json({ error: "unauthorized" }, 401);
}

export function admin(): SupabaseClient {
  return createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
    { auth: { persistSession: false } },
  );
}

/** Escape % _ \\ so a value is matched literally by ilike. */
export const likeEscape = (s: string) => s.replace(/[\\%_]/g, (c) => "\\" + c);

/** Transaction ids are hashes or "manual-<uuid>" (instalment parts add "#n"): letters, digits and - _ . : # only. */
export const ID_RE = /^[A-Za-z0-9_.:#-]{1,128}$/;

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
    const re = new RegExp(`(^|[^a-z0-9])${escapeRe(kw)}s?($|[^a-z0-9])`);   // "mcdonald" matches "McDonalds"
    if (re.test(m) && (!best || kw.length > best.keyword.length)) best = { keyword: kw, category: r.category };
  }
  return best?.category ?? null;
}

/** Today's date (YYYY-MM-DD) in Malaysia time. */
export function myToday(): string {
  return new Date(Date.now() + 8 * 3600_000).toISOString().slice(0, 10);
}
