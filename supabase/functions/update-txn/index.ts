// PATCH (or POST) /update-txn  body: { id, category?, note?, amount?, source?, merchant?, date?, always?: boolean }
// always=true → upsert a category_rule for this merchant and re-categorise its Misc/Unverified txns.
// DELETE /update-txn?id=...  → delete a txn (e.g. a wrong manual entry).
import { admin, authUser, ID_RE, json, likeEscape } from "../_shared/common.ts";

Deno.serve(async (req) => {
  const uid = await authUser(req);
  if (uid instanceof Response) return uid;
  const db = admin();

  if (req.method === "DELETE") {
    const id = new URL(req.url).searchParams.get("id");
    if (!id || !ID_RE.test(id)) return json({ error: "id required" }, 400);
    const { error } = await db.from("txns").delete().eq("user_id", uid).eq("id", id);
    if (!error) await db.from("deleted_txns").upsert({ user_id: uid, id }, { onConflict: "user_id,id" });
    return error ? json({ error: error.message }, 500) : json({ ok: true });
  }
  // Android HttpURLConnection cannot send PATCH, so POST is accepted too.
  if (req.method !== "PATCH" && req.method !== "POST") return json({ error: "method not allowed" }, 405);

  let b: { id?: string; category?: string; note?: string | null; amount?: number; source?: string; merchant?: string; date?: string; always?: boolean };
  try { b = await req.json(); } catch { return json({ error: "invalid json" }, 400); }
  if (typeof b.id !== "string" || !ID_RE.test(b.id)) return json({ error: "id required" }, 400);

  const patch: Record<string, unknown> = {};
  if (typeof b.category === "string" && b.category) patch.category = b.category;
  if (b.note !== undefined) patch.note = typeof b.note === "string" && b.note.trim() ? b.note.trim().slice(0, 500) : null;
  if (typeof b.amount === "number" && Number.isFinite(b.amount)) patch.amount = Math.round(b.amount * 100) / 100;
  if (typeof b.source === "string" && b.source.trim()) patch.source = b.source.trim().slice(0, 40);   // "Paid with"
  if (typeof b.merchant === "string" && b.merchant.trim()) patch.merchant = b.merchant.trim().slice(0, 80);
  if (typeof b.date === "string" && /^\d{4}-\d{2}-\d{2}$/.test(b.date) && !Number.isNaN(Date.parse(b.date))) patch.date = b.date;
  if (Object.keys(patch).length === 0) return json({ error: "nothing to update" }, 400);

  const { data, error } = await db.from("txns").update(patch).eq("user_id", uid).eq("id", b.id).select("merchant").maybeSingle();
  if (error) return json({ error: error.message }, 500);
  if (!data) return json({ error: "not found" }, 404);

  let ruleAdded: string | null = null;
  let recategorised = 0;
  if (b.always && patch.category && data.merchant) {
    const keyword = String(data.merchant).toLowerCase().trim();
    const r1 = await db.from("category_rules").upsert({ user_id: uid, keyword, category: patch.category });
    if (r1.error) return json({ error: r1.error.message }, 500);
    ruleAdded = keyword;
    const r2 = await db.from("txns").update({ category: patch.category })
      .eq("user_id", uid).ilike("merchant", likeEscape(String(data.merchant))).in("category", ["Misc", "Unverified - check"]).select("id");
    recategorised = r2.data?.length ?? 0;
  }
  return json({ ok: true, ruleAdded, recategorised });
});
