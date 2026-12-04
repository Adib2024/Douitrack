// Split bills.
// GET → { splits:[{ id, txn_id, title, total, my_share, created_at, people:[{id,name,share,paid,paid_at}] }], owed }
// POST { op:"create", txn_id, people:[{name, share}], my_share } → only your share stays on the payment
// POST { op:"paid", person_id, paid }   mark someone paid / unpaid by hand
// POST { op:"delete", id }              undo the split (payment goes back to its full amount)
import { admin, authUser, json } from "../_shared/common.ts";

const r2 = (n: number) => Math.round(n * 100) / 100;

Deno.serve(async (req) => {
  const uid = await authUser(req);
  if (uid instanceof Response) return uid;
  const db = admin();

  if (req.method === "GET") {
    const { data, error } = await db.from("splits").select("id, txn_id, title, total, my_share, created_at, split_people(id, name, share, paid, paid_at)")
      .eq("user_id", uid).order("created_at", { ascending: false });
    if (error) return json({ error: error.message }, 500);
    const splits = (data ?? []).map((s: any) => ({
      id: s.id, txn_id: s.txn_id, title: s.title, total: Number(s.total), my_share: Number(s.my_share), created_at: s.created_at,
      people: (s.split_people ?? []).map((p: any) => ({ ...p, share: Number(p.share) })),
    }));
    const owed = r2(splits.flatMap((s) => s.people).filter((p) => !p.paid).reduce((a, p) => a + p.share, 0));
    return json({ splits, owed });
  }
  if (req.method !== "POST") return json({ error: "method not allowed" }, 405);
  let b: any;
  try { b = await req.json(); } catch { return json({ error: "invalid json" }, 400); }

  if (b.op === "paid") {
    const { data: p } = await db.from("split_people").select("id, splits!inner(user_id)").eq("id", b.person_id ?? "").eq("splits.user_id", uid).maybeSingle();
    if (!p) return json({ error: "not found" }, 404);
    const { error } = await db.from("split_people").update({ paid: b.paid === true, paid_at: b.paid === true ? new Date().toISOString() : null }).eq("id", p.id);
    return error ? json({ error: error.message }, 500) : json({ ok: true });
  }
  if (b.op === "delete") {
    const { data: s } = await db.from("splits").select("id, txn_id").eq("user_id", uid).eq("id", b.id ?? "").maybeSingle();
    if (!s) return json({ error: "not found" }, 404);
    const { data: t } = await db.from("txns").select("full_amount").eq("user_id", uid).eq("id", s.txn_id).maybeSingle();
    if (t?.full_amount != null) await db.from("txns").update({ amount: t.full_amount, full_amount: null }).eq("user_id", uid).eq("id", s.txn_id);
    const { error } = await db.from("splits").delete().eq("id", s.id);
    return error ? json({ error: error.message }, 500) : json({ ok: true });
  }
  if (b.op !== "create") return json({ error: "op must be create, paid or delete" }, 400);

  const people = Array.isArray(b.people) ? b.people : [];
  const myShare = Number(b.my_share);
  if (!b.txn_id || people.length < 1 || people.length > 20 || !Number.isFinite(myShare) || myShare < 0)
    return json({ error: "txn_id, people and my_share required" }, 400);
  const { data: t } = await db.from("txns").select("id, amount, full_amount, merchant, note").eq("user_id", uid).eq("id", b.txn_id).maybeSingle();
  if (!t) return json({ error: "payment not found" }, 404);
  const total = Number(t.full_amount ?? t.amount);
  const clean = people.map((p: any) => ({ name: String(p.name ?? "").trim().slice(0, 40), share: r2(Number(p.share)) }))
    .filter((p: any) => p.name && Number.isFinite(p.share) && p.share > 0);
  if (!clean.length) return json({ error: "add at least one person with a share" }, 400);
  if (Math.abs(clean.reduce((a: number, p: any) => a + p.share, 0) + myShare - total) > 0.05)
    return json({ error: "shares must add up to the payment" }, 400);

  const { data: s, error } = await db.from("splits").upsert({ user_id: uid, txn_id: t.id, title: t.merchant ?? t.note ?? "Shared bill", total, my_share: r2(myShare) },
    { onConflict: "user_id,txn_id" }).select("id").single();
  if (error) return json({ error: error.message }, 500);
  await db.from("split_people").delete().eq("split_id", s.id);
  const { error: e2 } = await db.from("split_people").insert(clean.map((p: any) => ({ ...p, split_id: s.id })));
  if (e2) return json({ error: e2.message }, 500);
  await db.from("txns").update({ amount: r2(myShare), full_amount: total }).eq("user_id", uid).eq("id", t.id);
  return json({ ok: true, id: s.id });
});
