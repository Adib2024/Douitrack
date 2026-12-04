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

  const [budgets, cats, rules, txns, recent, user] = await Promise.all([
    db.from("budgets").select("line, monthly, sort").eq("user_id", uid).order("sort"),
    db.from("user_categories").select("category, line, is_custom").eq("user_id", uid),
    db.from("category_rules").select("keyword, category").eq("user_id", uid).order("keyword"),
    db.from("txns").select("date, amount, category").eq("user_id", uid).gte("date", from).lt("date", nextMonth),
    db.from("txns").select("*").eq("user_id", uid).lte("date", today).order("date", { ascending: false }).order("created_at", { ascending: false }).limit(20),
    db.from("users").select("monthly_income").eq("id", uid).maybeSingle(),
  ]);
  for (const r of [budgets, cats, rules, txns, recent, user]) if (r.error) return json({ error: r.error.message }, 500);

  const lineOf = new Map<string, string | null>((cats.data ?? []).map((c) => [c.category, c.line]));
  // Categories missing from the mapping count toward "Lain-lain" (or the last line) so nothing silently disappears.
  const lineNames = (budgets.data ?? []).map((b) => b.line);
  const fallback = lineNames.includes("Lain-lain") ? "Lain-lain" : (lineNames[lineNames.length - 1] ?? null);
  const counted = (cat: string) => lineOf.has(cat) ? lineOf.get(cat) : fallback;

  const spent = new Map<string, number>();
  const byCategory = new Map<string, number>();
  let todayTotal = 0, weekTotal = 0, outOfBudget = 0, incomeTotal = 0;
  for (const x of txns.data ?? []) {
    const amt = Number(x.amount);
    if (x.category === "Income") { if (x.date >= monthStart && x.date < nextMonth) incomeTotal += amt; continue; }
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

  return json({
    month, today, weekStart,
    lines,
    totalSpent: r2(lines.reduce((s, l) => s + l.spent, 0)),
    totalBudget: r2(lines.reduce((s, l) => s + l.budget, 0)),
    todayTotal: r2(todayTotal), weekTotal: r2(weekTotal), outOfBudget: r2(outOfBudget),
    incomeTotal: r2(incomeTotal),
    monthlyIncome: user.data?.monthly_income == null ? null : Number(user.data.monthly_income),
    byCategory: Object.fromEntries([...byCategory].map(([k, v]) => [k, r2(v)])),
    recent: (recent.data ?? []).map(({ raw: _raw, user_id: _u, ...rest }) => ({ ...rest, amount: Number(rest.amount) })),
    categories: (cats.data ?? []).map((c) => ({ category: c.category, line: c.line, custom: c.is_custom })),
    rules: rules.data,
  });
});
