// Plan tab: savings goals and items (cost per day).
// GET                       { goals:[{…, auto_saved, total_saved}], items:[…] }
// POST { kind:"goal"|"item", op:"save", data }    insert or update (data.id to update)
// POST { kind:"goal"|"item", op:"delete", id }
// POST { kind:"goal", op:"add", id, amount }      put money toward a goal
import { admin, authUser, json } from "../_shared/common.ts";

const str = (v: unknown, max = 60) => typeof v === "string" ? v.trim().slice(0, max) : "";
const num = (v: unknown) => typeof v === "number" && Number.isFinite(v) ? Math.round(v * 100) / 100 : NaN;
const DATE = /^\d{4}-\d{2}-\d{2}$/;

Deno.serve(async (req) => {
  const uid = await authUser(req);
  if (uid instanceof Response) return uid;
  const db = admin();

  if (req.method === "GET") {
    const [g, i, tabung] = await Promise.all([
      db.from("goals").select("*").eq("user_id", uid).order("created_at"),
      db.from("items").select("*").eq("user_id", uid).order("bought_on", { ascending: false }),
      db.from("txns").select("date, amount, created_at").eq("user_id", uid).eq("merchant", "MAE Tabung"),
    ]);
    for (const r of [g, i, tabung]) if (r.error) return json({ error: r.error.message }, 500);
    const goals = (g.data ?? []).map((x) => {
      const since = String(x.created_at).slice(0, 10);
      const auto = x.auto_tabung
        ? (tabung.data ?? []).filter((t) => t.date >= since).reduce((s, t) => s + Number(t.amount), 0) : 0;
      const saved = Number(x.saved);
      return { id: x.id, name: x.name, target: Number(x.target), saved, auto_saved: Math.round(auto * 100) / 100,
        total_saved: Math.round((saved + auto) * 100) / 100, target_date: x.target_date, icon: x.icon, auto_tabung: x.auto_tabung, created_at: x.created_at };
    });
    const items = (i.data ?? []).map((x) => ({ id: x.id, name: x.name, price: Number(x.price), bought_on: x.bought_on, icon: x.icon }));
    return json({ goals, items });
  }

  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);
  let b: { kind?: string; op?: string; id?: string; amount?: number; data?: Record<string, unknown> };
  try { b = await req.json(); } catch { return json({ error: "invalid json" }, 400); }
  const table = b.kind === "goal" ? "goals" : b.kind === "item" ? "items" : null;
  if (!table) return json({ error: "kind must be goal or item" }, 400);

  if (b.op === "delete") {
    if (!b.id) return json({ error: "id required" }, 400);
    const { error } = await db.from(table).delete().eq("user_id", uid).eq("id", b.id);
    return error ? json({ error: error.message }, 500) : json({ ok: true });
  }
  if (b.op === "add" && table === "goals") {
    const amt = num(b.amount);
    if (!b.id || !Number.isFinite(amt)) return json({ error: "id and amount required" }, 400);
    const { data: g } = await db.from("goals").select("saved").eq("user_id", uid).eq("id", b.id).maybeSingle();
    if (!g) return json({ error: "not found" }, 404);
    const { error } = await db.from("goals").update({ saved: Math.max(0, Number(g.saved) + amt) }).eq("user_id", uid).eq("id", b.id);
    return error ? json({ error: error.message }, 500) : json({ ok: true });
  }
  if (b.op !== "save" || !b.data) return json({ error: "op must be save, add or delete" }, 400);

  const d = b.data;
  let row: Record<string, unknown>;
  if (table === "goals") {
    const target = num(d.target), saved = Number.isFinite(num(d.saved)) ? num(d.saved) : 0;
    if (!str(d.name) || !(target > 0)) return json({ error: "name and target required" }, 400);
    row = { name: str(d.name), target, saved: Math.max(0, saved), icon: str(d.icon, 20) || null, auto_tabung: d.auto_tabung === true,
      target_date: typeof d.target_date === "string" && DATE.test(d.target_date) ? d.target_date : null };
  } else {
    const price = num(d.price);
    if (!str(d.name) || !(price >= 0) || typeof d.bought_on !== "string" || !DATE.test(d.bought_on))
      return json({ error: "name, price and bought_on required" }, 400);
    row = { name: str(d.name), price, bought_on: d.bought_on, icon: str(d.icon, 20) || null };
  }
  const id = typeof d.id === "string" && d.id ? d.id : null;
  const q = id
    ? db.from(table).update(row).eq("user_id", uid).eq("id", id).select("id").maybeSingle()
    : db.from(table).insert({ ...row, user_id: uid }).select("id").single();
  const { data, error } = await q;
  if (error) return json({ error: error.message }, 500);
  return json({ ok: true, id: data?.id });
});
