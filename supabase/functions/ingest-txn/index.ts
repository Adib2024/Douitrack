// POST /ingest-txn  body: Txn | Txn[]  → upsert. Re-applies category_rules when category is Misc/empty.
import { admin, categorise, checkAuth, json } from "../_shared/common.ts";

type Txn = {
  id: string; date: string; amount: number; merchant?: string | null; category?: string | null;
  source?: string | null; note?: string | null; origin?: string | null; raw?: string | null;
};

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);
  const denied = checkAuth(req);
  if (denied) return denied;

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
    const { data, error } = await db.from("category_rules").select("keyword, category");
    if (error) return json({ error: error.message }, 500);
    rules = data ?? [];
  }

  const rows = items.map((t) => {
    let category = t.category || "Misc";
    if (category === "Misc") category = categorise(t.merchant, rules) ?? "Misc";
    return {
      id: t.id, date: t.date, amount: Math.round(t.amount * 100) / 100,
      merchant: t.merchant?.slice(0, 200) ?? null, category,
      source: t.source ?? null, note: t.note?.slice(0, 500) ?? null,
      origin: t.origin ?? "notif", raw: t.raw?.slice(0, 2000) ?? null,
    };
  });

  const { error } = await db.from("txns").upsert(rows, { onConflict: "id" });
  if (error) return json({ error: error.message }, 500);
  return json({ ok: true, count: rows.length, categories: rows.map((r) => ({ id: r.id, category: r.category })) });
});
