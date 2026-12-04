// GET /summary?month=YYYY-MM  → per budget line spent/budget, today & week totals,
// last 20 txns, plus categories + rules so the app can cache them.
import { admin, authUser, json, myToday } from "../_shared/common.ts";

Deno.serve(async (req) => {
  if (req.method !== "GET") return json({ error: "method not allowed" }, 405);
  const uid = await authUser(req);
  if (uid instanceof Response) return uid;
  const db = admin();

  const today = myToday();
  const month = new URL(req.url).searchParams.get("month") ?? today.slice(0, 7);
  if (!/^\d{4}-\d{2}$/.test(month)) return json({ error: "bad month" }, 400);
  const monthStart = `${month}-01`;
  const [y, m] = month.split("-").map(Number);
  const nextMonth = new Date(Date.UTC(y, m, 1)).toISOString().slice(0, 10);

  const t = new Date(today + "T00:00:00Z");
  const weekStart = new Date(t.getTime() - ((t.getUTCDay() + 6) % 7) * 86400_000).toISOString().slice(0, 10); // Monday
  const from = weekStart < monthStart ? weekStart : monthStart;

  const [budgets, cats, rules, txns, recent] = await Promise.all([
    db.from("budgets").select("line, monthly").eq("user_id", uid),
    db.from("categories").select("category, line"),
    db.from("category_rules").select("keyword, category").eq("user_id", uid).order("keyword"),
    db.from("txns").select("date, amount, category").eq("user_id", uid).gte("date", from).lt("date", nextMonth),
    db.from("txns").select("*").eq("user_id", uid).order("date", { ascending: false }).order("created_at", { ascending: false }).limit(20),
  ]);
  for (const r of [budgets, cats, rules, txns, recent]) if (r.error) return json({ error: r.error.message }, 500);

  const lineOf = new Map<string, string | null>((cats.data ?? []).map((c) => [c.category, c.line]));
  // Unknown categories count toward Lain-lain so nothing silently disappears.
  const counted = (cat: string) => lineOf.has(cat) ? lineOf.get(cat) : "Lain-lain";

  const spent = new Map<string, number>();
  const byCategory = new Map<string, number>();
  let todayTotal = 0, weekTotal = 0, outOfBudget = 0;
  for (const x of txns.data ?? []) {
    const amt = Number(x.amount);
    const line = counted(x.category);
    const inMonth = x.date >= monthStart && x.date < nextMonth;
    if (inMonth) byCategory.set(x.category, (byCategory.get(x.category) ?? 0) + amt);
    if (!line) { if (inMonth) outOfBudget += amt; continue; }
    if (inMonth) spent.set(line, (spent.get(line) ?? 0) + amt);
    if (x.date === today) todayTotal += amt;
    if (x.date >= weekStart && x.date <= today) weekTotal += amt;
  }
  const r2 = (n: number) => Math.round(n * 100) / 100;
  const lines = (budgets.data ?? []).map((b) => ({
    line: b.line, budget: Number(b.monthly), spent: r2(spent.get(b.line) ?? 0),
  }));
  const order = ["Makan", "Minyak & tol", "Bil & langganan", "Lain-lain", "Kereta & kesihatan"];
  lines.sort((a, b) => order.indexOf(a.line) - order.indexOf(b.line));

  return json({
    month, today, weekStart,
    lines,
    totalSpent: r2(lines.reduce((s, l) => s + l.spent, 0)),
    totalBudget: r2(lines.reduce((s, l) => s + l.budget, 0)),
    todayTotal: r2(todayTotal), weekTotal: r2(weekTotal), outOfBudget: r2(outOfBudget),
    byCategory: Object.fromEntries([...byCategory].map(([k, v]) => [k, r2(v)])),
    recent: (recent.data ?? []).map(({ raw: _raw, user_id: _u, ...rest }) => ({ ...rest, amount: Number(rest.amount) })),
    categories: cats.data, rules: rules.data,
  });
});
