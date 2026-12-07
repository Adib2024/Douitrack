// GET /txns?month=YYYY-MM  → all txns of that month (newest first), for the Activity screen.
// GET /txns?q=text          → up to 200 txns from any month whose merchant, note, category or source contains text.
import { admin, authUser, json, likeEscape, myToday } from "../_shared/common.ts";

Deno.serve(async (req) => {
  if (req.method !== "GET") return json({ error: "method not allowed" }, 405);
  const uid = await authUser(req);
  if (uid instanceof Response) return uid;

  const COLS = "id, date, amount, merchant, category, source, note, origin, raw, created_at, currency, foreign_amount";
  const fix = (rows: any[]) => rows.map((t) => ({ ...t, amount: Number(t.amount), foreign_amount: t.foreign_amount === null ? null : Number(t.foreign_amount) }));
  const qRaw = new URL(req.url).searchParams.get("q");
  if (qRaw !== null) {
    // Letters, digits, spaces and a little punctuation only: keeps the filter below literal.
    const q = qRaw.normalize("NFKC").replace(/[^\p{L}\p{N} &'-]/gu, " ").replace(/\s+/g, " ").trim().slice(0, 50);
    if (q.length < 2) return json({ q, txns: [] });
    const pat = `%${likeEscape(q)}%`;
    // One plain ilike per column (no hand-built filter string), merged and sorted here.
    const results = await Promise.all(["merchant", "note", "category", "source"].map((c) =>
      admin().from("txns").select(COLS).eq("user_id", uid).ilike(c, pat)
        .order("date", { ascending: false }).order("created_at", { ascending: false }).limit(200)));
    const failed = results.find((r) => r.error);
    if (failed) return json({ error: failed.error!.message }, 500);
    const seen = new Map<string, any>();
    for (const r of results) for (const t of r.data ?? []) seen.set(t.id, t);
    const data = [...seen.values()]
      .sort((a, b) => b.date.localeCompare(a.date) || String(b.created_at).localeCompare(String(a.created_at))).slice(0, 200);
    return json({ q, txns: fix(data) });
  }

  const month = new URL(req.url).searchParams.get("month") ?? myToday().slice(0, 7);
  if (!/^\d{4}-\d{2}$/.test(month)) return json({ error: "bad month" }, 400);
  const [y, m] = month.split("-").map(Number);
  const nextMonth = new Date(Date.UTC(y, m, 1)).toISOString().slice(0, 10);

  const { data, error } = await admin().from("txns")
    .select(COLS)
    .eq("user_id", uid)
    .gte("date", `${month}-01`).lt("date", nextMonth)
    .order("date", { ascending: false }).order("created_at", { ascending: false })
    .limit(2000);
  if (error) return json({ error: error.message }, 500);
  return json({ month, txns: fix(data ?? []) });
});
