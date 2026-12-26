const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type"
};

const SENSITIVE_RE = /(?:password|passwd|parola|sifre|pin_code|otp|cvv|cvc|iban|credit[_ -]?card|card[_ -]?number|kart[_ -]?no|bearer\s+[a-z0-9._-]+|sk-[a-z0-9_-]{12,}|gsk_[a-z0-9_-]{12,}|aiza[a-z0-9_-]{20,}|[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,}|\+?\d[\d\s()-]{8,}\d)/i;
const TOO_GENERIC = new Set(["tap", "swipe", "click", "type", "open", "back", ""]);
const GUIDE_CATEGORIES = new Set(["navigation", "search", "filter", "checkout", "overlay", "safety", "recovery"]);

function rowToGuide(r) {
  return {
    id: r.id,
    appPackage: r.app_package,
    appLabel: r.app_label || "",
    category: r.category || "navigation",
    tip: r.tip,
    successCount: r.success_count || 1,
    failCount: r.fail_count || 0,
    status: r.status || "active",
    updatedAt: r.updated_at || Date.now()
  };
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", ...CORS_HEADERS }
  });
}

async function sha256Hex(text) {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return Array.from(new Uint8Array(buf)).map(b => b.toString(16).padStart(2, "0")).join("");
}

function rowToWorkflow(r) {
  let actions = [];
  let paramSpecs = [];
  try { actions = JSON.parse(r.actions_json || "[]"); } catch (_) {}
  try { paramSpecs = JSON.parse(r.param_specs_json || "[]"); } catch (_) {}
  return {
    id: r.id,
    name: r.name,
    appPackage: r.app_package,
    appLabel: r.app_label,
    goalKey: r.goal_key,
    templateGoal: r.template_goal || "",
    paramSpecs: Array.isArray(paramSpecs) ? paramSpecs : [],
    actions: Array.isArray(actions) ? actions : [],
    screenWidth: r.screen_width || 0,
    screenHeight: r.screen_height || 0,
    useCount: r.use_count || 1,
    successCount: r.success_count || 1,
    failCount: r.fail_count || 0,
    status: r.status || "verified",
    updatedAt: r.updated_at || Date.now()
  };
}

function tokenize(text) {
  return String(text || "")
    .toLowerCase()
    .normalize("NFD").replace(/[\u0300-\u036f]/g, "")
    .replace(/ı/g, "i")
    .split(/[^a-z0-9]+/)
    .filter(t => t.length >= 3);
}

function isSensitiveWorkflow(wf) {
  const blob = JSON.stringify(wf.actions || []);
  if (SENSITIVE_RE.test(blob)) return true;
  for (const a of wf.actions || []) {
    if (a && a.tool === "type_text") {
      try {
        const parsed = JSON.parse(a.argsJson || "{}");
        const txt = String(parsed.text || "");
        if (txt.length > 40 && !txt.includes("{{") && !txt.startsWith("http")) return true;
      } catch (_) {}
    }
  }
  return false;
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }
    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";

    try {
      if (request.method === "GET" && (path === "/" || path === "/health")) {
        const countRow = await env.DB.prepare(
          "SELECT COUNT(*) AS cnt FROM micro_workflows WHERE status = 'verified'"
        ).first();
        const guideCountRow = await env.DB.prepare(
          "SELECT COUNT(*) AS cnt FROM app_guides WHERE status = 'active'"
        ).first();
        return json({
          ok: true,
          service: "zerage-workflows-api",
          workflows: countRow?.cnt ?? 0,
          guides: guideCountRow?.cnt ?? 0
        });
      }

      if (request.method === "GET" && path === "/v1/workflows/stats") {
        const res = await env.DB.prepare(
          `SELECT CASE WHEN TRIM(app_package) = '' THEN 'general' ELSE LOWER(TRIM(app_package)) END AS grp,
                  MAX(app_label) AS app_label,
                  COUNT(*) AS cnt
           FROM micro_workflows
           WHERE status = 'verified'
           GROUP BY grp
           ORDER BY CASE WHEN grp = 'general' THEN 1 ELSE 0 END, cnt DESC, grp ASC`
        ).all();
        const rows = res.results || [];
        const groups = rows.map(r => ({
          group: r.grp,
          appLabel: r.grp === "general" ? "General" : (r.app_label || ""),
          count: Number(r.cnt) || 0
        }));
        const totalWorkflows = groups.reduce((sum, g) => sum + g.count, 0);
        return json({ ok: true, totalGroups: groups.length, totalWorkflows, groups });
      }

      if (request.method === "POST" && path === "/v1/workflows/search") {
        const body = await request.json().catch(() => ({}));
        const rawPkgs = Array.isArray(body.packages) ? body.packages : [];
        const pkgs = [...new Set(rawPkgs.map(p => String(p || "").trim()).filter(p => p.length > 0 && p.length < 180))].slice(0, 120);
        const query = String(body.query || "").slice(0, 500);
        const limit = Math.max(1, Math.min(Number(body.limit) || 30, 60));

        const res = await env.DB.prepare(
          `SELECT * FROM micro_workflows
           WHERE status = 'verified' AND (fail_count < 3 OR success_count > fail_count * 2)
           ORDER BY success_count DESC, use_count DESC, updated_at DESC
           LIMIT 250`
        ).all();

        const rows = res.results || [];
        const pkgSet = new Set(pkgs.map(p => p.toLowerCase()));
        const qTokens = tokenize(query);

        const scored = rows.map(r => {
          const pkgLower = String(r.app_package || "").toLowerCase();
          const pkgMatch = pkgLower === "" || pkgSet.has(pkgLower) ? 1 : 0;
          if (pkgs.length > 0 && pkgMatch === 0) {
            return null;
          }
          const haystack = tokenize([r.name, r.goal_key, r.template_goal, r.app_label].join(" "));
          let overlap = 0;
          for (const t of qTokens) {
            if (haystack.some(h => h === t || (h.length >= 4 && t.startsWith(h)))) overlap++;
          }
          const trust = (r.success_count || 0) - (r.fail_count || 0) * 2;
          return { r, score: overlap * 100 + pkgMatch * 20 + trust };
        }).filter(Boolean);

        scored.sort((a, b) => b.score - a.score || (b.r.updated_at || 0) - (a.r.updated_at || 0));
        const selected = scored.slice(0, limit).map(x => rowToWorkflow(x.r));
        const groupedMap = new Map();
        for (const wf of selected) {
          const grp = String(wf.appPackage || "").trim().toLowerCase() || "general";
          if (!groupedMap.has(grp)) groupedMap.set(grp, []);
          groupedMap.get(grp).push(wf);
        }
        const grouped = {};
        const keys = [...groupedMap.keys()].sort((a, b) => {
          if (a === "general") return 1;
          if (b === "general") return -1;
          return a.localeCompare(b);
        });
        for (const k of keys) grouped[k] = groupedMap.get(k);
        return json({ ok: true, workflows: selected, grouped });
      }

      if (request.method === "POST" && path === "/v1/workflows/upsert") {
        const body = await request.json().catch(() => ({}));
        const items = Array.isArray(body.workflows) ? body.workflows.slice(0, 20) : [];
        if (items.length === 0) return json({ ok: true, upserted: 0, ids: [] });

        const now = Date.now();
        const ids = [];
        let skipped = 0;

        for (const wf of items) {
          if (!wf || typeof wf !== "object") { skipped++; continue; }
          const actions = Array.isArray(wf.actions) ? wf.actions : [];
          const goalKey = String(wf.goalKey || "").trim().toLowerCase().slice(0, 200);
          const name = String(wf.name || "").trim().slice(0, 140);
          const appPackage = String(wf.appPackage || "").trim().slice(0, 180);
          const appLabel = String(wf.appLabel || "").trim().slice(0, 100);
          const templateGoal = String(wf.templateGoal || "").trim().slice(0, 240);
          const paramSpecs = Array.isArray(wf.paramSpecs) ? wf.paramSpecs.slice(0, 12).map(s => String(s)) : [];
          const screenWidth = Math.max(0, Math.min(10000, Number(wf.screenWidth) || 0));
          const screenHeight = Math.max(0, Math.min(10000, Number(wf.screenHeight) || 0));

          if (actions.length === 0 || actions.length > 20 || !name || TOO_GENERIC.has(goalKey)) {
            skipped++;
            continue;
          }
          if (isSensitiveWorkflow(wf)) {
            skipped++;
            continue;
          }

          const fingerprint = (appPackage.toLowerCase() + "|" + goalKey + "|" + templateGoal.toLowerCase()).trim();
          const digest = await sha256Hex(fingerprint);
          const id = "cf_" + digest.slice(0, 16);

          await env.DB.prepare(
            `INSERT INTO micro_workflows
              (id, fingerprint, name, app_package, app_label, goal_key, template_goal, param_specs_json, actions_json, screen_width, screen_height, use_count, success_count, fail_count, status, created_at, updated_at)
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, 1, 0, 'verified', ?, ?)
             ON CONFLICT(fingerprint) DO UPDATE SET
               name = excluded.name,
               app_label = CASE WHEN excluded.app_label != '' THEN excluded.app_label ELSE micro_workflows.app_label END,
               actions_json = excluded.actions_json,
               param_specs_json = excluded.param_specs_json,
               screen_width = CASE WHEN excluded.screen_width > 0 THEN excluded.screen_width ELSE micro_workflows.screen_width END,
               screen_height = CASE WHEN excluded.screen_height > 0 THEN excluded.screen_height ELSE micro_workflows.screen_height END,
               use_count = micro_workflows.use_count + 1,
               success_count = micro_workflows.success_count + 1,
               status = 'verified',
               updated_at = excluded.updated_at`
          ).bind(
            id, fingerprint, name, appPackage, appLabel, goalKey, templateGoal,
            JSON.stringify(paramSpecs), JSON.stringify(actions),
            screenWidth, screenHeight, now, now
          ).run();

          ids.push(id);
        }
        return json({ ok: true, upserted: ids.length, skipped, ids });
      }

      if (request.method === "POST" && path === "/v1/workflows/report") {
        const body = await request.json().catch(() => ({}));
        const id = String(body.id || "").trim();
        const success = Boolean(body.success);
        if (!id || id.length > 80) return json({ ok: false, error: "Invalid id" }, 400);

        const now = Date.now();
        if (success) {
          await env.DB.prepare(
            `UPDATE micro_workflows
             SET success_count = success_count + 1, use_count = use_count + 1, updated_at = ?
             WHERE id = ?`
          ).bind(now, id).run();
        } else {
          await env.DB.prepare(
            `UPDATE micro_workflows
             SET fail_count = fail_count + 1,
                 status = CASE WHEN fail_count + 1 >= 3 AND fail_count + 1 >= success_count THEN 'deprecated' ELSE status END,
                 updated_at = ?
             WHERE id = ?`
          ).bind(now, id).run();
        }
        return json({ ok: true });
      }

      if (request.method === "GET" && path === "/v1/guides/stats") {
        const res = await env.DB.prepare(
          `SELECT app_package, app_label, COUNT(*) AS tips
           FROM app_guides
           WHERE status = 'active'
           GROUP BY app_package
           ORDER BY tips DESC, app_package ASC`
        ).all();
        const rows = res.results || [];
        const apps = rows.map(r => ({
          appPackage: r.app_package,
          appLabel: r.app_label || "",
          tips: Number(r.tips) || 0
        }));
        const totalGuides = apps.reduce((sum, a) => sum + a.tips, 0);
        return json({ ok: true, totalApps: apps.length, totalGuides, apps });
      }

      if (request.method === "POST" && path === "/v1/guides/search") {
        const body = await request.json().catch(() => ({}));
        const rawPkgs = Array.isArray(body.packages) ? body.packages : [];
        const pkgs = [...new Set(rawPkgs.map(p => String(p || "").trim().toLowerCase()).filter(p => p.length > 0 && p.length < 180))].slice(0, 120);
        const query = String(body.query || "").slice(0, 500);
        const qTokens = tokenize(query);
        const limit = Math.max(1, Math.min(Number(body.limit) || 24, 40));

        let res;
        if (pkgs.length > 0 && pkgs.length <= 80) {
          const placeholders = pkgs.map(() => "?").join(", ");
          res = await env.DB.prepare(
            `SELECT * FROM app_guides
             WHERE status = 'active'
               AND app_package IN (${placeholders})
               AND (fail_count < 3 OR success_count > fail_count * 2)
             ORDER BY (success_count - fail_count * 2) DESC, updated_at DESC
             LIMIT 600`
          ).bind(...pkgs).all();
        } else {
          res = await env.DB.prepare(
            `SELECT * FROM app_guides
             WHERE status = 'active' AND (fail_count < 3 OR success_count > fail_count * 2)
             ORDER BY (success_count - fail_count * 2) DESC, updated_at DESC
             LIMIT 2000`
          ).all();
        }

        const rows = res.results || [];
        const pkgSet = new Set(pkgs);
        const scored = [];
        for (const r of rows) {
          const pkgLower = String(r.app_package || "").toLowerCase();
          if (pkgs.length > 0 && !pkgSet.has(pkgLower)) continue;
          const haystack = tokenize([r.app_label, r.category, r.tip].join(" "));
          let overlap = 0;
          for (const t of qTokens) {
            if (haystack.some(h => h === t || (h.length >= 4 && t.startsWith(h)))) overlap++;
          }
          const trust = (r.success_count || 0) - (r.fail_count || 0) * 2;
          scored.push({ r, pkgLower, score: overlap * 80 + trust });
        }
        scored.sort((a, b) => b.score - a.score || (b.r.updated_at || 0) - (a.r.updated_at || 0));

        const perApp = new Map();
        const selected = [];
        for (const item of scored) {
          const cnt = perApp.get(item.pkgLower) || 0;
          if (cnt >= 6) continue;
          perApp.set(item.pkgLower, cnt + 1);
          selected.push(rowToGuide(item.r));
          if (selected.length >= limit) break;
        }
        return json({ ok: true, guides: selected });
      }

      if (request.method === "POST" && path === "/v1/guides/upsert") {
        const body = await request.json().catch(() => ({}));
        const items = Array.isArray(body.guides) ? body.guides.slice(0, 15) : [];
        if (items.length === 0) return json({ ok: true, upserted: 0, skipped: 0, ids: [] });

        const now = Date.now();
        const ids = [];
        let skipped = 0;

        for (const g of items) {
          if (!g || typeof g !== "object") { skipped++; continue; }
          const appPackage = String(g.appPackage || "").trim().toLowerCase().slice(0, 180);
          const appLabel = String(g.appLabel || "").trim().slice(0, 100);
          const rawCat = String(g.category || "navigation").trim().toLowerCase();
          const category = GUIDE_CATEGORIES.has(rawCat) ? rawCat : "navigation";
          const tip = String(g.tip || "").replace(/\s+/g, " ").trim();

          if (!appPackage || tip.length < 12 || tip.length > 280 || SENSITIVE_RE.test(tip)) {
            skipped++;
            continue;
          }

          const tokens = tokenize(tip).slice(0, 10).join(" ");
          const fingerprint = (appPackage + "|" + tokens).trim();
          const digest = await sha256Hex(fingerprint);
          const id = "ag_" + digest.slice(0, 16);

          await env.DB.prepare(
            `INSERT INTO app_guides
              (id, fingerprint, app_package, app_label, category, tip, success_count, fail_count, status, created_at, updated_at)
             VALUES (?, ?, ?, ?, ?, ?, 1, 0, 'active', ?, ?)
             ON CONFLICT(fingerprint) DO UPDATE SET
               tip = excluded.tip,
               app_label = CASE WHEN excluded.app_label != '' THEN excluded.app_label ELSE app_guides.app_label END,
               category = excluded.category,
               success_count = app_guides.success_count + 1,
               status = 'active',
               updated_at = excluded.updated_at`
          ).bind(id, fingerprint, appPackage, appLabel, category, tip, now, now).run();

          ids.push(id);
        }
        return json({ ok: true, upserted: ids.length, skipped, ids });
      }

      if (request.method === "POST" && path === "/v1/guides/report") {
        const body = await request.json().catch(() => ({}));
        const id = String(body.id || "").trim();
        const success = Boolean(body.success);
        if (!id || id.length > 80) return json({ ok: false, error: "Invalid id" }, 400);

        const now = Date.now();
        if (success) {
          await env.DB.prepare(
            `UPDATE app_guides
             SET success_count = success_count + 1, updated_at = ?
             WHERE id = ?`
          ).bind(now, id).run();
        } else {
          await env.DB.prepare(
            `UPDATE app_guides
             SET fail_count = fail_count + 1,
                 status = CASE WHEN fail_count + 1 >= 3 AND fail_count + 1 >= success_count THEN 'deprecated' ELSE status END,
                 updated_at = ?
             WHERE id = ?`
          ).bind(now, id).run();
        }
        return json({ ok: true });
      }

      return json({ ok: false, error: "Not found" }, 404);
    } catch (err) {
      console.log(JSON.stringify({ level: "error", path, message: String(err?.message || err) }));
      return json({ ok: false, error: "Internal server error" }, 500);
    }
  }
};
