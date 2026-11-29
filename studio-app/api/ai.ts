declare const process: { env: Record<string, string | undefined> };
import { SKILLS } from "./skills.js";

type Req = { method?: string; body?: unknown; headers?: Record<string, string | undefined> };
type Res = { status: (code: number) => Res; json: (body: unknown) => void; setHeader: (name: string, value: string) => void };
const rateBuckets = new Map<string, { started: number; count: number }>();
const allowedModules = new Set(Object.keys(SKILLS));

export default async function handler(req: Req, res: Res) {
  const origin = req.headers?.origin;
  const host = req.headers?.host;
  const nativeOrigins = new Set(["http://localhost", "https://localhost", "capacitor://localhost", "ionic://localhost"]);
  if (origin) {
    try {
      const parsedOrigin = new URL(origin);
      if (parsedOrigin.host !== host && !nativeOrigins.has(origin)) return res.status(403).json({ error: "ORIGIN_NOT_ALLOWED" });
      res.setHeader("Access-Control-Allow-Origin", origin);
      res.setHeader("Vary", "Origin");
    } catch { return res.status(403).json({ error: "ORIGIN_NOT_ALLOWED" }); }
  }
  res.setHeader("Access-Control-Allow-Methods", "POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization");
  if (req.method === "OPTIONS") return res.status(204).json({});
  if (req.method !== "POST") return res.status(405).json({ error: "METHOD_NOT_ALLOWED" });
  const ip = String(req.headers?.["x-forwarded-for"] || "unknown").split(",")[0].trim();
  const now = Date.now();
  const bucket = rateBuckets.get(ip);
  if (!bucket || now - bucket.started > 60_000) rateBuckets.set(ip, { started: now, count: 1 });
  else if (bucket.count >= 20) return res.status(429).json({ error: "RATE_LIMITED", message: "Batas permintaan sementara tercapai. Coba lagi sebentar." });
  else bucket.count += 1;

  const provider = process.env.AI_PROVIDER || "openai";
  if (provider !== "openai" && provider !== "openrouter") return res.status(400).json({ error: "UNSUPPORTED_PROVIDER" });
  const key = provider === "openrouter" ? process.env.OPENROUTER_API_KEY : process.env.OPENAI_API_KEY;
  if (!key) return res.status(503).json({ error: "AI_NOT_CONFIGURED", message: "Tambahkan API key provider di environment server." });

  const body = (req.body && typeof req.body === "object" ? req.body : {}) as Record<string, unknown>;
  const moduleName = String(body.module || "");
  if (!allowedModules.has(moduleName)) return res.status(400).json({ error: "UNKNOWN_MODULE" });
  const title = String(body.title || "").slice(0, 160);
  const task = String(body.task || "").slice(0, 4000);
  const input = String(body.input || "").slice(0, 12000);
  const projectName = String(body.projectName || "").slice(0, 120);
  const projectContext = String(body.projectContext || "").slice(0, 24000);
  const skill = SKILLS[moduleName];
  const endpoint = provider === "openrouter" ? "https://openrouter.ai/api/v1/chat/completions" : "https://api.openai.com/v1/chat/completions";
  const model = process.env.AI_MODEL || (provider === "openrouter" ? "openai/gpt-4o-mini" : "gpt-4o-mini");
  try {
    const upstream = await fetch(endpoint, {
      method: "POST",
      headers: { Authorization: "Bearer " + key, "Content-Type": "application/json", ...(provider === "openrouter" ? { "HTTP-Referer": "https://replica-studio.ai", "X-Title": "Replica Studio AI" } : {}) },
      body: JSON.stringify({
        model, temperature: 0.2,
        messages: [
          { role: "system", content: "You are executing the user's selected Replica Skill. Follow the full skill specification below as the operating procedure. Produce concrete artifacts and sections required by its Output section. If a required source, file, screenshot, browser, repository operation, command execution, or external integration is unavailable, mark it BLOCKED / NEEDS INPUT and give the exact next action. Never pretend it was done. Never fabricate sources, measurements, reviews, test results, parity scores, or deployment status. Preserve clean-room, privacy, security, and user-approval rules. Reply in Bahasa Indonesia. Separate verified facts, assumptions, and blockers.\n\n--- FULL SKILL SPECIFICATION ---\n" + skill },
          { role: "user", content: "Project: " + projectName + "\nSelected module: " + moduleName + " — " + title + "\nModule task: " + task + "\n\nCurrent user input:\n" + input + "\n\nPrior project artifacts/context (source of truth; do not invent missing files):\n" + projectContext + "\n\nExecute this skill now. Return a structured, editable deliverable and a handoff to the next skill." }
        ]
      })
    });
    const data = await upstream.json() as { choices?: { message?: { content?: string } }[]; error?: { message?: string } };
    if (!upstream.ok) return res.status(502).json({ error: "PROVIDER_ERROR", message: data.error?.message || "Provider AI gagal memproses permintaan." });
    const output = data.choices?.[0]?.message?.content;
    if (!output) return res.status(502).json({ error: "EMPTY_RESPONSE" });
    return res.status(200).json({ output, provider, model, skill: moduleName });
  } catch {
    return res.status(502).json({ error: "UPSTREAM_UNAVAILABLE", message: "Provider AI tidak dapat dijangkau." });
  }
}
