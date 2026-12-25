// POST /ingest-txn  body: Txn | Txn[]  → upsert. Re-applies category_rules when category is Misc/Unverified/empty.
import { admin, authUser, categorise, ID_RE, json } from "../_shared/common.ts";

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

/** "app" = an app that charged your card (Setel, TNG, Grab…), "card" = the card's own alert. */
const APP_VIA_CARD = /using your (?:bank |credit |debit )?card|returned to your (?:debit or credit |bank )?card|paid (?:with|by) (?:your )?(?:bank |credit |debit )?card|charged to your (?:\w+ )?card/i;
const CARD_SRC = /\bCC\b|debit|card|kad/i;
const CARD_RAW = /card transaction|with your (?:\w+ )*(?:master ?card|visa|debit card|credit card|card)|kad (?:kredit|debit)/i;
/** Card alert that is a pre-authorisation hold by the app: "SETEL FUEL PASSTHROU" RM40 vs Setel RM14.75. */
const HOLD_APPS: [RegExp, RegExp][] = [[/setel/i, /setel|fuel pass ?thro/i]];
function isHold(card: { merchant?: string | null; amount: unknown }, app: { source?: string | null; merchant?: string | null; amount: unknown }): boolean {
  if (Number(card.amount) < Number(app.amount)) return false;
  const appName = `${app.source ?? ""} ${app.merchant ?? ""}`;
  return HOLD_APPS.some(([a, c]) => a.test(appName) && c.test(card.merchant ?? ""));
}

function payKind(t: { source?: string | null; raw?: string | null; category?: string | null }): "app" | "card" | null {
  if (t.category === "Income") return null;
  const raw = t.raw ?? "";
  if (APP_VIA_CARD.test(raw)) return "app";
  if (CARD_SRC.test(t.source ?? "") || CARD_RAW.test(raw)) return "card";
  return null;
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);
  const uid = await authUser(req);
  if (uid instanceof Response) return uid;

  let body: unknown;
  try { body = await req.json(); } catch { return json({ error: "invalid json" }, 400); }
  const items = (Array.isArray(body) ? body : [body]) as Txn[];
  if (items.length === 0 || items.length > 500) return json({ error: "1-500 txns per request" }, 400);

  for (const t of items) {
    if (typeof t?.id !== "string" || !ID_RE.test(t.id)) return json({ error: "bad id" }, 400);
    if (typeof t.date !== "string" || !DATE_RE.test(t.date)) return json({ error: `bad date for ${t.id}` }, 400);
    if (typeof t.amount !== "number" || !Number.isFinite(t.amount) || Math.abs(t.amount) >= 1e8)
      return json({ error: `bad amount for ${t.id}` }, 400);
  }

  const db = admin();
  // Deleted by the user before? Don't bring it back (the notification may be read again).
  const { data: gone } = await db.from("deleted_txns").select("id").eq("user_id", uid).in("id", items.map((t) => t.id));
  const goneIds = new Set((gone ?? []).map((g: { id: string }) => g.id));
  const deleted = items.filter((t) => goneIds.has(t.id));
  items.splice(0, items.length, ...items.filter((t) => !goneIds.has(t.id)));
  if (items.length === 0)
    return json({ ok: true, count: 0, deleted: deleted.map((t) => t.id), categories: deleted.map((t) => ({ id: t.id, category: t.category ?? "Misc" })) });
  const RULED = new Set(["Misc", "Unverified - check"]);
  const needRules = items.some((t) => !t.category || RULED.has(t.category));
  let rules: { keyword: string; category: string }[] = [];
  if (needRules) {
    const { data, error } = await db.from("category_rules").select("keyword, category").eq("user_id", uid);
    if (error) return json({ error: error.message }, 500);
    rules = data ?? [];
  }

  const rows = await Promise.all(items.map(async (t) => {
    let category = t.category || "Misc";
    // Remembered shops and people ("Nazli = Makan") win over Misc and "paid to a person".
    if (RULED.has(category)) category = categorise(t.merchant, rules) ?? category;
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

  // One purchase, two notifications: a wallet/app that charged your card ("Setel: paid RM14.75 using
  // your bank card") plus the card's own alert for the same amount. Keep the app's row (better merchant
  // and category), take the card as its source, and drop the card alert.
  const merged = new Map<string, string>(); // dropped id -> kept row's category
  // One query for every day in this batch instead of one per row; kept up to date as rows merge.
  const payRows = rows.filter((r) => payKind(r) && r.amount > 0);
  const byDate = new Map<string, any[]>();
  if (payRows.length) {
    const { data: days } = await db.from("txns").select("id, date, amount, merchant, source, raw, category, merged_ids")
      .eq("user_id", uid).in("date", [...new Set(payRows.map((r) => r.date))]);
    for (const o of days ?? []) byDate.set(o.date, [...(byDate.get(o.date) ?? []), o]);
  }
  for (const r of payRows) {
    const kind = payKind(r)!;
    // Same day: same amount, or a card hold by the same app (Setel blocks RM40, then charges what you pumped).
    const sameDay = (byDate.get(r.date) ?? []).filter((o: any) => o.id !== r.id);
    const others = sameDay.filter((o: any) => {
      if (Math.abs(Number(o.amount) - r.amount) < 0.005) return true;
      const [app, card] = kind === "app" ? [r, o] : [o, r];
      return isHold(card, app);
    });
    const absorbedBy = sameDay.find((o: any) => (o.merged_ids ?? []).includes(r.id));
    const forget = (id: string) => byDate.set(r.date, (byDate.get(r.date) ?? []).filter((o: any) => o.id !== id));
    if (absorbedBy) {                                   // already merged earlier: don't bring it back
      await db.from("txns").delete().eq("user_id", uid).eq("id", r.id);
      forget(r.id); merged.set(r.id, absorbedBy.category); continue;
    }
    // Prefer an exact amount match, then a hold.
    others.sort((a: any, b: any) => Math.abs(Number(a.amount) - r.amount) - Math.abs(Number(b.amount) - r.amount));
    const partner = others.find((o: any) => payKind(o) === (kind === "app" ? "card" : "app") && !(o.merged_ids ?? []).length);
    if (!partner) continue;
    const [keep, drop] = kind === "app" ? [r, partner] : [partner, r];
    const source = kind === "app" ? partner.source : r.source;
    await db.from("txns").update({ source, merged_ids: [drop.id] }).eq("user_id", uid).eq("id", keep.id);
    await db.from("txns").delete().eq("user_id", uid).eq("id", drop.id);
    forget(drop.id);
    const k = (byDate.get(r.date) ?? []).find((o: any) => o.id === keep.id);
    if (k) { k.merged_ids = [drop.id]; k.source = source; }
    merged.set(drop.id, keep.category);
  }

  // Moving your own money (GXBank → MAE, MAE → BSN) sends two alerts: "transfer successful" out of one account
  // and "funds received" into the other. Only the first is marked Transfer - own; pair the money-in with it so it
  // doesn't count as income. Same amount, within an hour, either order.
  const legs = rows.filter((r) => (r.category === "Income" || r.category === "Transfer - own") && r.amount > 0);
  if (legs.length) {
    const since = new Date(Date.now() - 3600_000).toISOString();
    const { data: recent } = await db.from("txns").select("id, amount, category, created_at")
      .eq("user_id", uid).in("category", ["Income", "Transfer - own"]).gte("created_at", since)
      .in("amount", [...new Set(legs.map((r) => r.amount))]);
    const used = new Set<string>();
    for (const r of legs) {
      const want = r.category === "Income" ? "Transfer - own" : "Income";
      const other = (recent ?? []).find((o: any) => o.id !== r.id && !used.has(o.id) && o.category === want &&
        Math.abs(Number(o.amount) - r.amount) < 0.005);
      if (!other) continue;
      used.add(other.id); used.add(r.id);
      const incomeId = r.category === "Income" ? r.id : other.id;
      await db.from("txns").update({ category: "Transfer - own" }).eq("user_id", uid).eq("id", incomeId);
      if (r.category === "Income") r.category = "Transfer - own";
    }
  }

  // Money in from someone who owes you for a split bill → mark them paid; it's a repayment, not income.
  const incomes = rows.filter((x) => x.category === "Income");
  let open: any[] = [];
  if (incomes.length) {                                 // ids passed ID_RE, so they're safe inside the filter
    const { data } = await db.from("split_people").select("id, name, share, paid, paid_txn, splits!inner(user_id, title)")
      .eq("splits.user_id", uid).or(`paid.eq.false,paid_txn.in.(${incomes.map((r) => r.id).join(",")})`);
    open = data ?? [];
  }
  for (const r of incomes) {
    const payer = String(r.merchant ?? "").toUpperCase();
    const match = open.find((p: any) => p.paid_txn === r.id) ?? open.find((p: any) =>
      !p.paid && Math.abs(Number(p.share) - r.amount) < 0.01 &&
      String(p.name).toUpperCase().split(/\s+/).some((w: string) => w.length >= 3 && payer.includes(w)));
    if (!match) continue;
    await db.from("split_people").update({ paid: true, paid_txn: r.id, paid_at: new Date().toISOString() }).eq("id", match.id);
    match.paid = true; match.paid_txn = r.id;
    await db.from("txns").update({ category: "Transfer - own", note: `Paid back · ${(match as any).splits.title}` }).eq("user_id", uid).eq("id", r.id);
    r.category = "Transfer - own";
  }
  return json({ ok: true, count: rows.length, merged: [...merged.keys()], deleted: deleted.map((t) => t.id),
    categories: [...rows.map((r) => ({ id: r.id, category: merged.get(r.id) ?? r.category })),
      ...deleted.map((t) => ({ id: t.id, category: t.category ?? "Misc" }))] });
});
