// Accounts & net worth.
// GET  → { accounts:[{…, current, adjusted_by}], assets, debt, net }
//        current = the balance you entered, adjusted by payments recorded since then from this account's sources
//        (bank/e-wallet/cash: spending lowers it, income raises it; card: spending raises what you owe).
// POST { op:"save", data } | { op:"delete", id } | { op:"balance", id, balance }
import { admin, authUser, json } from "../_shared/common.ts";

const CARD_BILL = /master ?card|visa|credit card|kad kredit|amex|\bcc\b/i;
const KINDS = new Set(["bank", "ewallet", "card", "cash"]);
const r2 = (n: number) => Math.round(n * 100) / 100;

Deno.serve(async (req) => {
  const uid = await authUser(req);
  if (uid instanceof Response) return uid;
  const db = admin();

  if (req.method === "GET") {
    const { data: accs, error } = await db.from("accounts").select("*").eq("user_id", uid).order("sort").order("created_at");
    if (error) return json({ error: error.message }, 500);
    const since = (accs ?? []).reduce((m, a) => (a.balance_at < m ? a.balance_at : m), new Date().toISOString());
    const { data: txns, error: e2 } = await db.from("txns").select("amount, category, source, merchant, created_at")
      .eq("user_id", uid).gte("created_at", since);
    if (e2) return json({ error: e2.message }, 500);
    const out = (accs ?? []).map((a) => {
      const srcs = new Set((a.sources ?? []).map((s: string) => s.toLowerCase()));
      let adj = 0;
      // Card bill paid from another account ("payment to Maybank Master Card") lowers what you owe.
      const bank = String(a.name).trim().split(/\s+/)[0]?.toLowerCase() ?? "";
      // Notifications can arrive a minute or two after you read your balance in the bank app (and that
      // balance already includes them), so payments landing within 5 minutes of an update don't count.
      const from = Date.parse(a.balance_at) + 5 * 60_000;
      for (const t of txns ?? []) {
        if (Date.parse(t.created_at) <= from) continue;
        const m = String(t.merchant ?? "").toLowerCase();
        if (a.kind === "card" && t.category === "Transfer - own" && bank.length >= 3 && m.includes(bank) && CARD_BILL.test(m)
          && !srcs.has(String(t.source ?? "").toLowerCase())) { adj -= Number(t.amount); continue; }
        if (!t.source || !srcs.has(String(t.source).toLowerCase())) continue;
        const amt = Number(t.amount);
        if (a.kind === "card") adj += t.category === "Income" ? -amt : amt;      // owed
        else adj += t.category === "Income" ? amt : -amt;                         // money in the account
      }
      return { id: a.id, name: a.name, kind: a.kind, balance: Number(a.balance), balance_at: a.balance_at, sources: a.sources,
        card_limit: a.card_limit == null ? null : Number(a.card_limit), due_day: a.due_day, color: a.color,
        current: r2(Number(a.balance) + adj), adjusted_by: r2(adj) };
    });
    const assets = r2(out.filter((a) => a.kind !== "card").reduce((s, a) => s + a.current, 0));
    const debt = r2(out.filter((a) => a.kind === "card").reduce((s, a) => s + a.current, 0));
    return json({ accounts: out, assets, debt, net: r2(assets - debt) });
  }

  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);
  let b: { op?: string; id?: string; balance?: number; data?: Record<string, unknown> };
  try { b = await req.json(); } catch { return json({ error: "invalid json" }, 400); }

  if (b.op === "delete") {
    const { error } = await db.from("accounts").delete().eq("user_id", uid).eq("id", b.id ?? "");
    return error ? json({ error: error.message }, 500) : json({ ok: true });
  }
  if (b.op === "balance") {
    const bal = Number(b.balance);
    if (!b.id || !Number.isFinite(bal)) return json({ error: "id and balance required" }, 400);
    const { error } = await db.from("accounts").update({ balance: r2(bal), balance_at: new Date().toISOString() }).eq("user_id", uid).eq("id", b.id);
    return error ? json({ error: error.message }, 500) : json({ ok: true });
  }
  if (b.op !== "save" || !b.data) return json({ error: "op must be save, balance or delete" }, 400);
  const d = b.data;
  const name = typeof d.name === "string" ? d.name.trim().slice(0, 40) : "";
  const kind = String(d.kind ?? "");
  const balance = Number(d.balance);
  if (!name || !KINDS.has(kind) || !Number.isFinite(balance)) return json({ error: "name, kind and balance required" }, 400);
  const row: Record<string, unknown> = {
    name, kind,
    sources: Array.isArray(d.sources) ? d.sources.filter((s) => typeof s === "string").map((s) => String(s).slice(0, 40)).slice(0, 10) : [],
    card_limit: Number.isFinite(Number(d.card_limit)) && d.card_limit !== null ? r2(Number(d.card_limit)) : null,
    due_day: Number.isInteger(d.due_day) && (d.due_day as number) >= 1 && (d.due_day as number) <= 31 ? d.due_day : null,
    color: typeof d.color === "string" ? d.color.slice(0, 12) : null,
  };
  const id = typeof d.id === "string" && d.id ? d.id : null;
  if (id) {
    // Editing: only reset the adjustment point when the balance itself was changed.
    const { data: cur } = await db.from("accounts").select("balance").eq("user_id", uid).eq("id", id).maybeSingle();
    if (!cur) return json({ error: "not found" }, 404);
    if (Number(cur.balance) !== r2(balance)) { row.balance = r2(balance); row.balance_at = new Date().toISOString(); }
    const { error } = await db.from("accounts").update(row).eq("user_id", uid).eq("id", id);
    return error ? json({ error: error.message }, 500) : json({ ok: true, id });
  }
  const { data, error } = await db.from("accounts").insert({ ...row, balance: r2(balance), user_id: uid }).select("id").single();
  return error ? json({ error: error.message }, 500) : json({ ok: true, id: data.id });
});
