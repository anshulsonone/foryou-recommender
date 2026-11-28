const $ = (s) => document.querySelector(s);
const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const NOW = new Date("2026-11-01T12:00:00Z");

async function api(path, body) {
  const res = await fetch("/api" + path, {
    method: body ? "POST" : "GET",
    headers: body ? { "Content-Type": "application/json" } : {},
    body: body ? JSON.stringify(body) : undefined,
  });
  if (!res.ok) throw new Error(await res.text());
  return res.json();
}

let topics = {};
let personas = [];
let current = "maya";
let lastInterests = {};

const SIGNAL = {
  continue_reading: "scroll progress",
  based_on_reads: "cosine to your liked-articles centroid",
  trending: "relevance × log(views) × freshness",
  explore: "unfamiliar topics × diversity",
  new_articles: "freshness",
};

function ago(iso) {
  const d = Math.max(0, Math.round((NOW - new Date(iso)) / 86400000));
  return d === 0 ? "today" : d === 1 ? "1 day ago" : `${d} days ago`;
}

function tchips(ts) {
  return `<div class="tchips">${ts.map((t) => `<span class="tchip" style="background:${topics[t]?.color}">${esc(topics[t]?.name || t)}</span>`).join("")}</div>`;
}

function card(c, sectionId) {
  const t = topics[c.topics[0]] || {};
  const t2 = topics[c.topics[1]] || t;
  const prog = sectionId === "continue_reading" && c.breakdown.progress ? `<span class="prog" style="width:${c.breakdown.progress * 100}%"></span>` : "";
  const ORDER = ["similarity", "relevance", "freshness", "diversity"];
  const bd = Object.entries(c.breakdown).filter(([k]) => ORDER.includes(k))
    .sort(([a], [b]) => ORDER.indexOf(a) - ORDER.indexOf(b))
    .map(([k, v]) => `${k.slice(0, 3)} ${v < 1.01 ? v.toFixed(2) : v.toFixed(1)}`).join(" · ");
  return `<article class="c fade-up">
    <div class="cover" data-open="${c.id}" style="background:linear-gradient(135deg, ${t.color}, ${t2.color === t.color ? "color-mix(in oklab," + t.color + " 55%, #000)" : t2.color})">
      ${t.emoji || "📄"}<span class="score">${c.score.toFixed(1)}</span>${prog}</div>
    <div class="body">
      ${tchips(c.topics)}
      <div class="ttl" data-open="${c.id}">${esc(c.title)}</div>
      <div class="meta">${esc(c.authorName)} · ${ago(c.publishedOn)} · ${c.readMinutes} min</div>
      <div class="why">${esc(c.why)}</div>
      ${bd ? `<div class="bd">${bd}</div>` : ""}
    </div>
    <div class="acts">
      <button data-act="LIKE" data-id="${c.id}" title="Like (+4)">♥</button>
      <button data-act="SAVE" data-id="${c.id}" title="Save (+4)">🔖</button>
      <button data-act="SHARE" data-id="${c.id}" title="Share (+5)">↗</button>
      <button data-act="READ" data-id="${c.id}" title="Read to the end (+3)">✓</button>
      <button data-act="HIDE" data-id="${c.id}" title="Not interested">⊘</button>
    </div></article>`;
}

function render(f) {
  // rows
  $("#feed").innerHTML = f.sections.map((s) => {
    const sig = s.id.startsWith("interest_") ? "relevance × freshness × diversity" : SIGNAL[s.id] || "";
    return `<section><div class="row-h"><h2>${esc(s.title)}</h2><span class="sig">${esc(sig)}</span></div>
      <div class="cards">${s.cards.map((c) => card(c, s.id)).join("")}</div></section>`;
  }).join("");

  // interests
  const max = Math.max(1, ...f.interests.map((i) => i.score));
  $("#interests").innerHTML = f.interests.length
    ? f.interests.map((i) => {
        const t = topics[i.topic] || {};
        return `<div class="int ${i.top ? "" : "dim"}"><span class="name">${t.emoji || ""} ${esc(t.name || i.topic)}</span>
          <div class="bar"><i style="width:${(i.score / max) * 100}%; background:${t.color}"></i></div><span class="val">${i.score.toFixed(2)}</span></div>`;
      }).join("")
    : `<div class="empty">No history yet: cold start.<br>Rows fall back to trending, explore and new.</div>`;

  // activity
  $("#activity").innerHTML = f.activity.length
    ? f.activity.map((a) => `<div class="act"><span class="a">${esc(a.action)}</span><span class="t" title="${esc(a.title)}">${esc(a.title)}</span>
        <span class="c">${a.contribution > 0 ? "+" + a.contribution.toFixed(2) : ""}</span></div>`).join("")
    : `<div class="empty">Nothing yet.</div>`;

  renderMap(f);
  bind();
}

function renderMap(f) {
  const W = 300, H = 230, P = 14;
  const xs = f.map.map((p) => p.x).concat(f.userPoint ? [f.userPoint[0]] : []);
  const ys = f.map.map((p) => p.y).concat(f.userPoint ? [f.userPoint[1]] : []);
  const [x0, x1, y0, y1] = [Math.min(...xs), Math.max(...xs), Math.min(...ys), Math.max(...ys)];
  const sx = (x) => P + ((x - x0) / (x1 - x0 || 1)) * (W - 2 * P);
  const sy = (y) => H - P - ((y - y0) / (y1 - y0 || 1)) * (H - 2 * P);
  let svg = `<svg viewBox="0 0 ${W} ${H}" role="img" aria-label="Article embeddings projected to 2D">`;
  for (const p of f.map) {
    const c = topics[p.topic]?.color || "#888";
    svg += `<circle cx="${sx(p.x)}" cy="${sy(p.y)}" r="${p.liked ? 5.5 : 4}" fill="${c}" opacity="${p.liked ? 1 : 0.55}"
      ${p.liked ? `stroke="var(--text)" stroke-width="1.6"` : ""}><title>${esc(p.title)}</title></circle>`;
  }
  if (f.userPoint) {
    const ux = sx(f.userPoint[0]), uy = sy(f.userPoint[1]);
    svg += `<path d="${star(ux, uy, 10, 4.2)}" fill="var(--accent)" stroke="var(--surface)" stroke-width="1.5"/>
      <text x="${ux + 12}" y="${uy + 4}" font-size="11" font-weight="700" fill="var(--text)">you</text>`;
  }
  $("#map").innerHTML = svg + "</svg>";
  $("#mapLegend").innerHTML = (f.userPoint ? `<span>★ your centroid (${f.likedCount} liked/saved)</span>` : `<span>Like or save something to place your centroid</span>`) +
    Object.values(topics).map((t) => `<span><i style="background:${t.color}"></i>${esc(t.name)}</span>`).join("");
}

function star(cx, cy, R, r) {
  let d = "";
  for (let i = 0; i < 10; i++) {
    const rad = i % 2 ? r : R, a = (Math.PI / 5) * i - Math.PI / 2;
    d += `${i ? "L" : "M"}${(cx + rad * Math.cos(a)).toFixed(1)},${(cy + rad * Math.sin(a)).toFixed(1)}`;
  }
  return d + "Z";
}

function bind() {
  document.querySelectorAll("[data-act]").forEach((b) => (b.onclick = () => act(b.dataset.id, b.dataset.act)));
  document.querySelectorAll("[data-open]").forEach((b) => (b.onclick = () => act(b.dataset.open, "CLICK")));
}

function toast(msg) {
  const t = $("#toast");
  t.textContent = msg;
  t.classList.add("show");
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => t.classList.remove("show"), 2600);
}

const VERB = { LIKE: "Liked", SAVE: "Saved", SHARE: "Shared", READ: "Finished", HIDE: "Hidden", CLICK: "Opened (40% read)" };

async function act(articleId, action) {
  const before = lastInterests;
  const f = await api(`/users/${current}/events`, { articleId, action });
  const deltas = f.interests.map((i) => [i.topic, i.score - (before[i.topic] || 0)]).filter(([, d]) => d > 0.005)
    .map(([t, d]) => `${topics[t]?.name || t} +${d.toFixed(2)}`);
  toast(`${VERB[action]}${deltas.length ? " · " + deltas.join(", ") : action === "HIDE" ? " · won't be shown again" : ""}`);
  load(f);
}

function load(f) {
  lastInterests = Object.fromEntries(f.interests.map((i) => [i.topic, i.score]));
  render(f);
}

async function selectPersona(id) {
  current = id;
  document.querySelectorAll(".persona").forEach((p) => p.classList.toggle("active", p.dataset.id === id));
  load(await api(`/users/${id}/feed`));
}

async function init() {
  (await api("/topics")).forEach((t) => (topics[t.id] = t));
  personas = await api("/personas");
  $("#personas").innerHTML = personas.map((p) => `<button class="persona" data-id="${p.id}"><span class="av">${esc(p.name[0])}</span>
    <span><b>${esc(p.name)}</b><span>${esc(p.blurb)}</span></span></button>`).join("");
  document.querySelectorAll(".persona").forEach((p) => (p.onclick = () => selectPersona(p.dataset.id)));
  $("#resetBtn").onclick = async () => { load(await api(`/users/${current}/reset`, {})); toast("History reset"); };
  selectPersona("maya");
}

init();
