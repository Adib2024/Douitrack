// Instalments (SPayLater, Atome, card instalments…): one txn becomes N monthly parts.
// POST   { id, parts }   split txn `id` into `parts` parts (part 1 keeps its date; the rest move a month each)
// GET                    active plans: [{ plan_id, merchant, total, parts:[{id,date,amount,part}] }]
// DELETE ?plan=<id>      undo: merge the parts back into one txn
import { admin, authUser, json, myToday } from "../_shared/common.ts";

const addMonths = (iso: string, n: number) => {
  const [y, m, d] = iso.split("-").map(Number);
  const last = new Date(Date.UTC(y, m - 1 + n + 1, 0)).getUTCDate(); // clamp 31st -> month end
  return new Date(Date.UTC(y, m - 1 + n, Math.min(d, last))).toISOString().slice(0, 10);
};

Deno.serve(async (req) => {
  const uid = await authUser(req);
  if (uid instanceof Response) return uid;
  const db = admin();

  if (req.method === "GET") {
    const { data, error } = await db.from("txns").select("id, date, amount, merchant, category, source, plan_id, part, parts, plan_total")
      .eq("user_id", uid).not("plan_id", "is", null).order("date");
    if (error) return json({ error: error.message }, 500);
    const plans = new Map<string, any>();
    for (const t of data ?? []) {
      const p = plans.get(t.plan_id) ?? { plan_id: t.plan_id, merchant: t.merchant, category: t.category, source: t.source,
        total: Number(t.plan_total), count: t.parts, parts: [] };
      p.parts.push({ id: t.id, date: t.date, amount: Number(t.amount), part: t.part });
      plans.set(t.plan_id, p);
    }
    const today = myToday();
    const list = [...plans.values()].map((p) => ({ ...p, paid: p.parts.filter((x: any) => x.date <= today).length }))
      .sort((a, b) => (a.paid === a.count ? 1 : 0) - (b.paid === b.count ? 1 : 0));
    return json({ plans: list });
  }

  if (req.method === "DELETE") {
    const plan = new URL(req.url).searchParams.get("plan");
    if (!plan) return json({ error: "plan required" }, 400);
    const { data } = await db.from("txns").select("*").eq("user_id", uid).eq("plan_id", plan).order("part");
    if (!data?.length) return json({ error: "not found" }, 404);
    const first = data[0];
    const { error: e1 } = await db.from("txns").delete().eq("user_id", uid).eq("plan_id", plan);
    if (e1) return json({ error: e1.message }, 500);
    const { user_id: _u, part: _p, parts: _n, plan_total: _t, plan_id: _i, created_at: _c, ...rest } = first;
    const { error: e2 } = await db.from("txns").insert({ ...rest, user_id: uid, id: plan, amount: Number(first.plan_total),
      note: first.note?.replace(/^Part \d+ of \d+ ?·? ?/, "") || null });
    return e2 ? json({ error: e2.message }, 500) : json({ ok: true });
  }

  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);
  let b: { id?: string; parts?: number };
  try { b = await req.json(); } catch { return json({ error: "invalid json" }, 400); }
  const n = Number(b.parts);
  if (!b.id || !Number.isInteger(n) || n < 2 || n > 36) return json({ error: "id and parts (2-36) required" }, 400);

  const { data: t, error } = await db.from("txns").select("*").eq("user_id", uid).eq("id", b.id).maybeSingle();
  if (error) return json({ error: error.message }, 500);
  if (!t) return json({ error: "not found" }, 404);
  if (t.plan_id) return json({ error: "already in instalments" }, 400);

  const total = Number(t.amount);
  const cents = Math.round(total * 100);
  const base = Math.floor(cents / n);
  const { user_id: _u, created_at: _c, ...rest } = t;
  const rows = Array.from({ length: n }, (_, i) => ({
    ...rest,
    user_id: uid,
    id: `${t.id}#${i + 1}`,
    date: addMonths(t.date, i),
    amount: (i === n - 1 ? cents - base * (n - 1) : base) / 100, // last part absorbs rounding
    plan_id: t.id, part: i + 1, parts: n, plan_total: total,
    note: `Part ${i + 1} of ${n}` + (t.note ? ` · ${t.note}` : ""),
  }));
  const { error: e1 } = await db.from("txns").insert(rows);
  if (e1) return json({ error: e1.message }, 500);
  await db.from("txns").delete().eq("user_id", uid).eq("id", t.id);
  return json({ ok: true, plan_id: t.id, parts: rows.map((r) => ({ id: r.id, date: r.date, amount: r.amount })) });
});
