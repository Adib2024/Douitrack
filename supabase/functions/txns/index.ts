// GET /txns?month=YYYY-MM  → all txns of that month (newest first), for the Activity screen.
import { admin, authUser, json, myToday } from "../_shared/common.ts";

Deno.serve(async (req) => {
  if (req.method !== "GET") return json({ error: "method not allowed" }, 405);
  const uid = await authUser(req);
  if (uid instanceof Response) return uid;

  const month = new URL(req.url).searchParams.get("month") ?? myToday().slice(0, 7);
  if (!/^\d{4}-\d{2}$/.test(month)) return json({ error: "bad month" }, 400);
  const [y, m] = month.split("-").map(Number);
  const nextMonth = new Date(Date.UTC(y, m, 1)).toISOString().slice(0, 10);

  const { data, error } = await admin().from("txns")
    .select("id, date, amount, merchant, category, source, note, origin, raw, created_at, currency, foreign_amount")
    .eq("user_id", uid)
    .gte("date", `${month}-01`).lt("date", nextMonth)
    .order("date", { ascending: false }).order("created_at", { ascending: false })
    .limit(2000);
  if (error) return json({ error: error.message }, 500);
  return json({ month, txns: (data ?? []).map((t) => ({ ...t, amount: Number(t.amount), foreign_amount: t.foreign_amount === null ? null : Number(t.foreign_amount) })) });
});
