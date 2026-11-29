type Req = { method?: string; body?: unknown; headers?: Record<string,string|undefined> };
type Res = { status: (code:number)=>Res; json: (body:unknown)=>void; setHeader: (name:string,value:string)=>void };\nconst rateBuckets = new Map<string,{ started:number; count:number }>();

export default async function handler(req:Req,res:Res) {
  if (req.method !== "POST") return res.status(405).json({ error:"METHOD_NOT_ALLOWED" });
  const forwarded = req.headers?.["x-forwarded-for"] || "unknown";\n  const clientIp = String(forwarded).split(",")[0].trim();\n  const now = Date.now();\n  const bucket = rateBuckets.get(clientIp);\n  if (!bucket || now - bucket.started > 60_000) rateBuckets.set(clientIp,{started:now,count:1});\n  else if (bucket.count >= 20) return res.status(429).json({ error:"RATE_LIMITED", message:"Batas permintaan sementara tercapai. Coba lagi sebentar." });\n  else bucket.count += 1;\n  const origin = req.headers?.origin;
  const host = req.headers?.host;
  if (origin && host) {
    try { if (new URL(origin).host !== host) return res.status(403).json({ error:"ORIGIN_NOT_ALLOWED" }); }
    catch { return res.status(403).json({ error:"ORIGIN_NOT_ALLOWED" }); }
  }
  const provider = process.env.AI_PROVIDER || "openai";
  const key = provider === "openrouter" ? process.env.OPENROUTER_API_KEY : process.env.OPENAI_API_KEY;
  if (!key) return res.status(503).json({ error:"AI_NOT_CONFIGURED", message:"Tambahkan API key provider di environment server." });
  if (provider !== "openai" && provider !== "openrouter") return res.status(400).json({ error:"UNSUPPORTED_PROVIDER" });
  const body = (req.body && typeof req.body === "object" ? req.body : {}) as Record<string,unknown>;
  const moduleName = String(body.module || "").slice(0,80);
  const title = String(body.title || "").slice(0,160);
  const task = String(body.task || "").slice(0,4000);
  const input = String(body.input || "").slice(0,12000);
  const projectName = String(body.projectName || "").slice(0,120);
  if (!moduleName || !task) return res.status(400).json({ error:"INVALID_REQUEST" });
  const endpoint = provider === "openrouter" ? "https://openrouter.ai/api/v1/chat/completions" : "https://api.openai.com/v1/chat/completions";
  const model = process.env.AI_MODEL || (provider === "openrouter" ? "openai/gpt-4o-mini" : "gpt-4o-mini");
  try {
    const upstream = await fetch(endpoint, {
      method:"POST",
      headers:{ "Authorization":"Bearer "+key, "Content-Type":"application/json", ...(provider === "openrouter" ? {"HTTP-Referer":"https://replica-studio.ai","X-Title":"Replica Studio AI"} : {}) },
      body:JSON.stringify({
        model,
        temperature:0.3,
        messages:[
          { role:"system", content:"Kamu adalah asisten perencana produk. Bantu rekonstruksi fungsionalitas dan pola UX secara clean-room. Jangan menyalin source proprietary, merek, logo, aset, copy, konten, API privat, atau memberi instruksi melewati login/paywall/terms. Pisahkan fakta, asumsi, dan hal yang perlu divalidasi. Jangan mengarang sumber, ulasan, kutipan, atau angka. Jawab dalam Bahasa Indonesia dengan struktur yang bisa diedit." },
          { role:"user", content:"Proyek: "+projectName+"\nModul: "+moduleName+" — "+title+"\nTugas: "+task+"\n\nKonteks pengguna:\n"+input+"\n\nHasilkan draft terstruktur dan langkah berikutnya." }
        ]
      })
    });
    const data = await upstream.json() as { choices?: { message?: { content?: string } }[]; error?: { message?: string } };
    if (!upstream.ok) return res.status(502).json({ error:"PROVIDER_ERROR", message:data.error?.message || "Provider AI gagal memproses permintaan." });
    const output = data.choices?.[0]?.message?.content;
    if (!output) return res.status(502).json({ error:"EMPTY_RESPONSE" });
    return res.status(200).json({ output, provider, model });
  } catch {
    return res.status(502).json({ error:"UPSTREAM_UNAVAILABLE", message:"Provider AI tidak dapat dijangkau." });
  }
}
