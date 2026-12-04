// POST /ingest-txn  body: Txn | Txn[]  → upsert. Re-applies category_rules when category is Misc/empty.
import { admin, authUser, categorise, json } from "../_shared/common.ts";

type Txn = {
  id: string; date: string; amount: number; merchant?: string | null; category?: string | null;
  source?: string | null; note?: string | null; origin?: string | null; raw?: string | null;
  currency?: string | null; foreign_amount?: number | null;
};

/** MYR per unit of `cur` on `date` (ECB reference rate via Frankfurter). null if unavailable. */
const fxCache = new Map<string, number | null>();
async function myrRate(cur: string, date: string): Promise<number | null> {
  const key = `${cur}:${date}`;
  if (fxCache.has(key)) return fxCache.get(key)!;
  let rate: number | null = null;
  try {
    const r = await fetch(`https://api.frankfurter.app/${date}?from=${encodeURIComponent(cur)}&to=MYR`, { signal: AbortSignal.timeout(4000) });
    if (r.ok) rate = Number((await r.json())?.rates?.MYR) || null;
  } catch { rate = null; }
  fxCache.set(key, rate);
  return rate;
}

const CUR_RE = /^[A-Z]{3}$/;

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);
  const uid = await authUser(req);
  if (uid instanceof Response) return uid;

  let body: unknown;
  try { body = await req.json(); } catch { return json({ error: "invalid json" }, 400); }
  const items = (Array.isArray(body) ? body : [body]) as Txn[];
  if (items.length === 0 || items.length > 500) return json({ error: "1-500 txns per request" }, 400);

  for (const t of items) {
    if (typeof t?.id !== "string" || !t.id || t.id.length > 128) return json({ error: "bad id" }, 400);
    if (typeof t.date !== "string" || !DATE_RE.test(t.date)) return json({ error: `bad date for ${t.id}` }, 400);
    if (typeof t.amount !== "number" || !Number.isFinite(t.amount) || Math.abs(t.amount) >= 1e8)
      return json({ error: `bad amount for ${t.id}` }, 400);
  }

  const db = admin();
  const needRules = items.some((t) => !t.category || t.category === "Misc");
  let rules: { keyword: string; category: string }[] = [];
  if (needRules) {
    const { data, error } = await db.from("category_rules").select("keyword, category").eq("user_id", uid);
    if (error) return json({ error: error.message }, 500);
    rules = data ?? [];
  }

  const rows = await Promise.all(items.map(async (t) => {
    let category = t.category || "Misc";
    if (category === "Misc") category = categorise(t.merchant, rules) ?? "Misc";
    // Foreign card spend: the app sends an estimate; replace it with that day's rate when we can.
    const cur = typeof t.currency === "string" && CUR_RE.test(t.currency) ? t.currency : "MYR";
    const foreign = cur !== "MYR" && typeof t.foreign_amount === "number" && Number.isFinite(t.foreign_amount) ? t.foreign_amount : null;
    let amount = t.amount;
    if (foreign !== null) {
      const rate = await myrRate(cur, t.date);
      if (rate) amount = foreign * rate;
    }
    return {
      user_id: uid, id: t.id, date: t.date, amount: Math.round(amount * 100) / 100,
      currency: foreign !== null ? cur : "MYR", foreign_amount: foreign,
      merchant: t.merchant?.slice(0, 200) ?? null, category,
      source: t.source ?? null, note: t.note?.slice(0, 500) ?? null,
      origin: t.origin ?? "notif", raw: t.raw?.slice(0, 2000) ?? null,
    };
  }));

  const { error } = await db.from("txns").upsert(rows, { onConflict: "user_id,id" });
  if (error) return json({ error: error.message }, 500);

  // Money in from someone who owes you for a split bill → mark them paid; it's a repayment, not income.
  for (const r of rows.filter((x) => x.category === "Income")) {
    const { data: open } = await db.from("split_people").select("id, name, share, paid, paid_txn, splits!inner(user_id, title)")
      .eq("splits.user_id", uid).or(`paid.eq.false,paid_txn.eq.${r.id}`);
    const payer = String(r.merchant ?? "").toUpperCase();
    const match = (open ?? []).find((p: any) => p.paid_txn === r.id) ?? (open ?? []).find((p: any) =>
      !p.paid && Math.abs(Number(p.share) - r.amount) < 0.01 &&
      String(p.name).toUpperCase().split(/\s+/).some((w: string) => w.length >= 3 && payer.includes(w)));
    if (!match) continue;
    await db.from("split_people").update({ paid: true, paid_txn: r.id, paid_at: new Date().toISOString() }).eq("id", match.id);
    await db.from("txns").update({ category: "Transfer - own", note: `Paid back · ${(match as any).splits.title}` }).eq("user_id", uid).eq("id", r.id);
    r.category = "Transfer - own";
  }
  return json({ ok: true, count: rows.length, categories: rows.map((r) => ({ id: r.id, category: r.category })) });
});
