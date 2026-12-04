// PUT /budget  body: { income: number|null, lines: [{line, monthly}], categories: [{category, line|null, custom?}] }
// Replaces the caller's whole budget setup (lines in the given order, category -> line mapping, income).
import { admin, authUser, json } from "../_shared/common.ts";

type Line = { line?: unknown; monthly?: unknown };
type Cat = { category?: unknown; line?: unknown; custom?: unknown };

Deno.serve(async (req) => {
  if (req.method !== "PUT" && req.method !== "POST") return json({ error: "method not allowed" }, 405);
  const uid = await authUser(req);
  if (uid instanceof Response) return uid;

  let b: { income?: unknown; lines?: Line[]; categories?: Cat[] };
  try { b = await req.json(); } catch { return json({ error: "invalid json" }, 400); }
  if (!Array.isArray(b.lines) || !Array.isArray(b.categories)) return json({ error: "lines and categories required" }, 400);
  if (b.lines.length > 20 || b.categories.length > 100) return json({ error: "too many" }, 400);

  const name = (v: unknown) => typeof v === "string" ? v.trim().slice(0, 40) : "";
  const lines = b.lines.map((l, i) => ({ line: name(l.line), monthly: Number(l.monthly), sort: i + 1 }));
  if (lines.some((l) => !l.line || !Number.isFinite(l.monthly) || l.monthly < 0 || l.monthly > 1e7))
    return json({ error: "each line needs a name and an amount >= 0" }, 400);
  if (new Set(lines.map((l) => l.line.toLowerCase())).size !== lines.length) return json({ error: "duplicate line names" }, 400);
  const lineNames = new Set(lines.map((l) => l.line));

  const cats = b.categories.map((c) => ({
    category: name(c.category),
    line: typeof c.line === "string" && lineNames.has(c.line.trim()) ? c.line.trim() : null,
    custom: c.custom === true,
  })).filter((c) => c.category);
  if (new Set(cats.map((c) => c.category.toLowerCase())).size !== cats.length) return json({ error: "duplicate categories" }, 400);
  // Income is never part of a spending line.
  for (const c of cats) if (c.category === "Income") c.line = null;

  const income = b.income == null || b.income === "" ? null : Number(b.income);
  if (income !== null && (!Number.isFinite(income) || income < 0 || income > 1e8)) return json({ error: "bad income" }, 400);

  const { error } = await admin().rpc("save_budget", { p_user: uid, p_income: income, p_lines: lines, p_categories: cats });
  if (error) return json({ error: error.message }, 500);
  return json({ ok: true });
});
