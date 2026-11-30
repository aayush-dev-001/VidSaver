/* VidSaver UI. Talks to Python through window.pywebview.api; falls back to a mock API in a plain browser
   (open index.html?mock) so the design can be previewed without the app. Every string that comes from a
   website (titles, channels, errors) goes through esc() before it touches innerHTML. */
(() => {
  "use strict";
  const $ = (s, r = document) => r.querySelector(s);
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const esc = (v) => String(v ?? "").replace(/[&<>"'`]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;", "`": "&#96;" }[c]));
  const safeUrl = (u) => (/^https:\/\//i.test(u || "") ? esc(u) : "");
  const isUrl = (s) => /^https?:\/\/\S+\.\S+/i.test((s || "").trim());

  const fmtBytes = (b) => { if (!b) return "—"; const u = ["B", "KB", "MB", "GB"]; let i = 0; while (b >= 1024 && i < 3) { b /= 1024; i++; } return `${b.toFixed(b >= 100 || i < 2 ? 0 : 1)} ${u[i]}`; };
  const fmtDur = (s) => { if (!s && s !== 0) return ""; s = Math.round(s); const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), x = s % 60; return h ? `${h}:${String(m).padStart(2, "0")}:${String(x).padStart(2, "0")}` : `${m}:${String(x).padStart(2, "0")}`; };
  const fmtViews = (n) => !n ? "" : n >= 1e9 ? (n / 1e9).toFixed(1) + "B views" : n >= 1e6 ? (n / 1e6).toFixed(1) + "M views" : n >= 1e3 ? Math.round(n / 1e3) + "K views" : n + " views";
  const fmtDate = (d) => d && d.length === 8 ? new Date(`${d.slice(0, 4)}-${d.slice(4, 6)}-${d.slice(6)}`).toLocaleDateString(undefined, { year: "numeric", month: "short", day: "numeric" }) : "";
  const shortPath = (p) => { const parts = String(p || "").split(/[\\/]/).filter(Boolean); return parts.length > 3 ? "…/" + parts.slice(-3).join("/") : String(p || ""); };
  const ago = (t) => { const s = Date.now() / 1000 - t; return s < 60 ? "just now" : s < 3600 ? `${Math.floor(s / 60)} min ago` : s < 86400 ? `${Math.floor(s / 3600)} h ago` : new Date(t * 1000).toLocaleDateString(); };

  const QUAL = [
    { k: "2160", label: "4K", sub: "2160p", pip: "VP9/AV1" }, { k: "1440", label: "1440p", sub: "2K", pip: "VP9/AV1" },
    { k: "1080", label: "1080p", sub: "Full HD", pip: "H.264" }, { k: "720", label: "720p", sub: "HD", pip: "H.264" },
    { k: "480", label: "480p", sub: "SD", pip: "H.264" }, { k: "360", label: "360p", sub: "Data saver", pip: "H.264" },
  ];
  const KBPS = [320, 192, 128];
  const LANGS = ["en", "hi", "es", "ar", "pt", "fr", "de", "ja", "ko", "ru", "id", "ta", "te", "bn", "ur", "mr"];
  const I = {
    film: '<svg viewBox="0 0 24 24"><rect x="3" y="4" width="18" height="16" rx="2.5"/><path d="M3 9h18M3 15h18M7.5 4v16M16.5 4v16"/></svg>',
    note: '<svg viewBox="0 0 24 24"><path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/></svg>',
    x: '<svg viewBox="0 0 24 24"><path d="M6 6l12 12M18 6 6 18"/></svg>',
    open: '<svg viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg>',
    folder: '<svg viewBox="0 0 24 24"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/></svg>',
    retry: '<svg viewBox="0 0 24 24"><path d="M4 4v6h6M20 20v-6h-6"/><path d="M5.6 15A8 8 0 0 0 19 17M18.4 9A8 8 0 0 0 5 7"/></svg>',
    link: '<svg viewBox="0 0 24 24"><path d="M10 14a4.5 4.5 0 0 0 6.4 0l3-3a4.5 4.5 0 0 0-6.4-6.4l-1 1M14 10a4.5 4.5 0 0 0-6.4 0l-3 3a4.5 4.5 0 0 0 6.4 6.4l1-1"/></svg>',
    warn: '<svg viewBox="0 0 24 24"><path d="M12 9v4m0 4h.01M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z"/></svg>',
    reel: '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="1.5"/><circle cx="12" cy="7" r="2"/><circle cx="16.5" cy="14.5" r="2"/><circle cx="7.5" cy="14.5" r="2"/></svg>',
  };

  const S = { settings: {}, history: [], info: null, url: "", tab: "video", quality: "1080", kbps: 192, subs: false, thumb: false,
              langs: ["en", "hi"], sel: new Set(), jobs: new Map(), lastClip: "", analyzing: false };
  let api = null;

  /* ------------------------------------------------------------ theme */
  const mq = matchMedia("(prefers-color-scheme: light)");
  function applyTheme() {
    const t = S.settings.theme || "system";
    document.documentElement.dataset.theme = t === "system" ? (mq.matches ? "light" : "dark") : t;
  }
  mq.addEventListener?.("change", applyTheme);

  /* ------------------------------------------------------------ toasts */
  function toast(msg, kind = "") {
    const el = document.createElement("div"); el.className = `toast ${kind}`;
    el.innerHTML = `<i></i><div>${esc(msg)}</div>`; $("#toasts").append(el);
    setTimeout(() => { el.classList.add("out"); setTimeout(() => el.remove(), 320); }, 3600);
  }

  /* ------------------------------------------------------------ navigation */
  function show(view) {
    $$(".nav").forEach((b) => b.classList.toggle("on", b.dataset.view === view));
    $$(".view").forEach((v) => v.classList.toggle("on", v.id === `view-${view}`));
    if (view === "library") renderLibrary();
  }
  $$(".nav").forEach((b) => b.addEventListener("click", () => show(b.dataset.view)));

  /* ------------------------------------------------------------ analyze */
  async function analyze(url) {
    url = (url ?? $("#url").value).trim();
    if (!isUrl(url)) { toast("That doesn't look like a link. Paste a full https:// address.", "bad"); $("#url").focus(); return; }
    $("#url").value = url; S.url = url; S.analyzing = true; $("#clipChip").hidden = true;
    const btn = $("#analyzeBtn"); btn.classList.add("loading"); btn.disabled = true;
    $("#result").innerHTML = `<div class="result skel"><div class="frame"><div class="film"><div class="shot"></div></div>
        <div class="bar" style="width:70%"></div><div class="bar" style="width:40%"></div>
        <div class="loading-copy">▸ threading the projector…</div></div>
        <div class="panel"><div class="bar" style="height:38px;margin:0"></div><div class="tiles">${"<div class='tile skel'><div class='bar' style='margin:0;width:60%'></div><div class='bar' style='margin:12px 0 0;width:40%'></div></div>".repeat(6)}</div></div></div>`;
    const res = await api.analyze(url, $("#playlist").checked);
    S.analyzing = false; btn.classList.remove("loading"); btn.disabled = false;
    if (!res.ok) {
      S.info = null;
      $("#result").innerHTML = `<div class="err">${I.warn}<div><b>Couldn't read this link</b><p>${esc(res.error)}</p></div></div>`;
      return;
    }
    S.info = res.info; document.body.classList.add("has-result");
    S.sel = new Set((S.info.entries || []).map((e) => e.index));
    const maxH = S.info.max_height || 9999;
    if (!S.info.is_playlist && +S.quality > maxH) S.quality = String(QUAL.map((q) => +q.k).find((h) => h <= maxH) || 360);
    renderResult();
  }

  function sizeFor(k) {
    const sz = S.info?.sizes || {};
    if (S.tab === "audio") return S.info?.duration ? S.info.duration * S.kbps * 125 : null;
    return sz[k] || null;
  }

  function renderResult() {
    const i = S.info; if (!i) return;
    const pl = i.is_playlist;
    const tagL = pl ? `<span class="tag l">PLAYLIST · ${i.count}</span>` : (i.max_height ? `<span class="tag l">${i.max_height >= 2160 ? "4K" : i.max_height + "p"}</span>` : "");
    const by = [i.uploader && `<b>${esc(i.uploader)}</b>`, fmtViews(i.views), fmtDate(i.upload_date)].filter(Boolean).map((x) => `<span>${x}</span>`).join("");
    const maxH = i.max_height || 9999;
    const tiles = S.tab === "video"
      ? QUAL.map((q) => {
          const dis = !pl && +q.k > maxH;
          const sz = pl ? null : sizeFor(q.k);
          return `<button class="tile ${S.quality === q.k ? "on" : ""}" data-q="${q.k}" ${dis ? "disabled" : ""}>
            <span class="pip">${q.pip}</span><b>${q.label}</b><small>${q.sub}</small>
            <div class="size ${sz ? "" : "na"}">${pl ? "per video" : dis ? "not offered" : sz ? "≈ " + fmtBytes(sz) : "size n/a"}</div></button>`;
        }).join("")
      : KBPS.map((k) => {
          const sz = pl ? null : (i.duration ? i.duration * k * 125 : null);
          return `<button class="tile ${S.kbps === k ? "on" : ""}" data-k="${k}"><span class="pip">MP3</span><b>${k}</b><small>kbps${k === 320 ? " · best" : k === 128 ? " · small" : ""}</small>
            <div class="size ${sz ? "" : "na"}">${pl ? "per track" : sz ? "≈ " + fmtBytes(sz) : "—"}</div></button>`;
        }).join("");
    const langs = LANGS.slice(0, 8).map((l) => `<button class="lang ${S.langs.includes(l) ? "on" : ""}" data-l="${l}">${l.toUpperCase()}</button>`).join("");
    const plist = pl ? `<div class="pl"><div class="pl-head"><span><b class="num" id="selCount">${S.sel.size}</b> of ${i.count} selected</span>
        <span><button data-all="1">Select all</button><button data-all="0">None</button></span></div>
        <div class="pl-list">${(i.entries || []).map((e) => `<div class="pl-item ${S.sel.has(e.index) ? "" : "off"}" data-i="${e.index}">
          <span class="check"></span><span class="ix">${e.index}</span>${safeUrl(e.thumbnail) ? `<img loading="lazy" src="${safeUrl(e.thumbnail)}" alt="">` : "<img alt=''>"}
          <span class="t">${esc(e.title)}</span><span class="d">${fmtDur(e.duration)}</span></div>`).join("")}</div></div>` : "";
    $("#result").innerHTML = `<div class="result">
      <article class="frame">
        <div class="film"><div class="shot">${safeUrl(i.thumbnail) ? `<img src="${safeUrl(i.thumbnail)}" alt="">` : ""}${tagL}${i.duration ? `<span class="tag">${fmtDur(i.duration)}</span>` : ""}</div></div>
        <div class="meta"><h2>${esc(i.title)}</h2><div class="by">${by}</div>${plist}</div>
      </article>
      <aside class="panel">
        <div class="tabs"><button data-tab="video" class="${S.tab === "video" ? "on" : ""}">${I.film}Video · MP4</button><button data-tab="audio" class="${S.tab === "audio" ? "on" : ""}">${I.note}Audio · MP3</button></div>
        <div class="tiles">${tiles}</div>
        <div class="opts">
          <div class="optrow"><label class="switch"><input type="checkbox" id="optSubs" ${S.subs ? "checked" : ""}><i></i><span>Subtitles</span></label>
            <div class="langs" id="optLangs" ${S.subs ? "" : "hidden"}>${langs}</div></div>
          <label class="switch"><input type="checkbox" id="optThumb" ${S.thumb ? "checked" : ""}><i></i><span>Save thumbnail (JPG)</span></label>
          <div class="saveto">${I.folder}<span class="mono" title="${esc(S.settings.folder)}">${esc(shortPath(S.settings.folder))}</span><button id="chgFolder">Change</button></div>
        </div>
        <div class="cta"><button class="go" id="dlBtn">${I.open.replace("M8 5v14l11-7z", "M12 3v12m0 0-5-5m5 5 5-5M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2")}<span>Download</span></button>
          <div class="sum" id="sum"></div></div>
      </aside></div>`;
    updateSummary();
  }

  function updateSummary() {
    const i = S.info; if (!i) return;
    const pl = i.is_playlist, n = pl ? S.sel.size : 1;
    let label, size = null;
    if (S.tab === "audio") { label = `MP3 · ${S.kbps} kbps`; if (!pl && i.duration) size = i.duration * S.kbps * 125; }
    else { const q = QUAL.find((x) => x.k === S.quality); label = `MP4 · ${q ? q.label : S.quality}`; if (!pl) size = sizeFor(S.quality); }
    $("#sum").innerHTML = `<b>${pl ? `${n} video${n === 1 ? "" : "s"}` : size ? "≈ " + fmtBytes(size) : "Ready"}</b>${esc(label)}`;
    $("#dlBtn").disabled = pl && n === 0;
  }

  $("#result").addEventListener("click", async (e) => {
    const t = e.target.closest("button, .pl-item"); if (!t) return;
    if (t.dataset.tab) { S.tab = t.dataset.tab; renderResult(); return; }
    if (t.dataset.q) { S.quality = t.dataset.q; $$(".tile").forEach((x) => x.classList.toggle("on", x === t)); updateSummary(); return; }
    if (t.dataset.k) { S.kbps = +t.dataset.k; $$(".tile").forEach((x) => x.classList.toggle("on", x === t)); updateSummary(); return; }
    if (t.dataset.l) { const l = t.dataset.l; S.langs = S.langs.includes(l) ? S.langs.filter((x) => x !== l) : [...S.langs, l]; t.classList.toggle("on"); return; }
    if (t.dataset.all) { S.sel = t.dataset.all === "1" ? new Set(S.info.entries.map((x) => x.index)) : new Set(); $$(".pl-item").forEach((x) => x.classList.toggle("off", !S.sel.has(+x.dataset.i))); $("#selCount").textContent = S.sel.size; updateSummary(); return; }
    if (t.classList.contains("pl-item")) { const ix = +t.dataset.i; S.sel.has(ix) ? S.sel.delete(ix) : S.sel.add(ix); t.classList.toggle("off", !S.sel.has(ix)); $("#selCount").textContent = S.sel.size; updateSummary(); return; }
    if (t.id === "chgFolder") { const f = await api.pick_folder(); if (f) { S.settings.folder = f; renderResult(); } return; }
    if (t.id === "dlBtn") startDownload();
  });
  $("#result").addEventListener("change", (e) => {
    if (e.target.id === "optSubs") { S.subs = e.target.checked; $("#optLangs").hidden = !S.subs; }
    if (e.target.id === "optThumb") S.thumb = e.target.checked;
  });

  function compactItems(set) {
    const a = [...set].sort((x, y) => x - y), out = []; let s = null, p = null;
    for (const n of a) { if (s === null) s = p = n; else if (n === p + 1) p = n; else { out.push(s === p ? `${s}` : `${s}-${p}`); s = p = n; } }
    if (s !== null) out.push(s === p ? `${s}` : `${s}-${p}`);
    return out.join(",");
  }

  async function startDownload() {
    const i = S.info; if (!i) return;
    const pl = i.is_playlist, count = pl ? S.sel.size : 1;
    await api.start({ url: S.url, quality: S.tab === "audio" ? "mp3" : S.quality, audio_kbps: S.kbps, playlist: pl,
                      items: pl && S.sel.size < i.count ? compactItems(S.sel) : null, subtitles: S.subs, sub_langs: S.langs,
                      save_thumb: S.thumb, title: i.title, thumb_url: i.thumbnail, count });
    toast(pl ? `Queued ${count} video${count === 1 ? "" : "s"}` : "Download started", "ok");
    $("#activeHead").scrollIntoView({ behavior: "smooth", block: "start" });
  }

  /* ------------------------------------------------------------ jobs */
  function jobRow(j, lib = false) {
    const st = j.status, p = j.percent;
    const q = j.quality === "mp3" ? `MP3 ${j.audio_kbps || ""}` : (QUAL.find((x) => x.k === j.quality)?.label || "Best");
    let line;
    if (st === "queued") line = `<span>waiting for a free slot</span>`;
    else if (st === "running") line = j.phase === "post" ? `<span>processing · merging &amp; converting</span>`
      : `<span class="num">${p != null ? p.toFixed(0) + "%" : "…"}</span>${j.speed ? `<span class="num">${fmtBytes(j.speed)}/s</span>` : ""}${j.eta ? `<span class="num">${fmtDur(j.eta)} left</span>` : ""}${(j.count || 1) > 1 ? `<span class="num">${j.index || 1}/${j.count}</span>` : ""}`;
    else if (st === "done") line = `<span class="st-ok">✓ saved</span>${j.size ? `<span class="num">${fmtBytes(j.size)}</span>` : ""}${j.finished ? `<span>${ago(j.finished)}</span>` : ""}${j.warning ? `<span class="st-bad">${esc(j.warning)}</span>` : ""}`;
    else if (st === "failed") line = `<span class="st-bad">${esc(j.error || "failed")}</span>`;
    else line = `<span>cancelled</span>`;
    const file = (j.files || [])[0] || "";
    const acts = st === "running" || st === "queued"
      ? `<button class="icon-btn" data-act="cancel" title="Cancel">${I.x}</button>`
      : st === "done" ? `${(j.files || []).length === 1 ? `<button class="icon-btn amber" data-act="open" title="Open">${I.open}</button>` : ""}<button class="icon-btn" data-act="reveal" title="Show in folder">${I.folder}</button>`
      : `<button class="icon-btn" data-act="retry" title="Try again">${I.retry}</button>`;
    const thumb = safeUrl(j.thumb || j.thumb_url || "");
    const pc = st === "done" ? 100 : (p ?? 0);
    return `<div class="job ${st}" data-id="${esc(j.id)}" data-file="${esc(file)}" data-folder="${esc(j.folder || "")}" data-url="${esc(j.url || "")}">
      <div class="th">${thumb ? `<img src="${thumb}" alt="">` : ""}</div>
      <div style="min-width:0"><h4 title="${esc(j.title)}">${esc(j.title)}</h4>
        <div class="line"><span class="q">${esc(q)}</span>${line}</div>
        ${lib ? "" : `<div class="prog ${st === "running" && p == null ? "ind" : ""}"><i style="width:${pc}%"></i></div>`}</div>
      <div class="acts">${acts}</div></div>`;
  }

  function renderJobs() {
    const list = [...S.jobs.values()].sort((a, b) => b.created - a.created);
    const seen = new Set($$(".job", $("#jobs")).map((x) => x.dataset.id));
    $("#jobs").innerHTML = list.map((j) => jobRow(j)).join("");
    $$(".job", $("#jobs")).forEach((x) => { if (seen.has(x.dataset.id)) x.classList.add("noanim"); });
    const active = list.filter((j) => j.status === "running" || j.status === "queued").length;
    $("#activeHead").hidden = list.length === 0;
    $("#activeCount").textContent = active ? `${active} rolling` : `${list.length} finished`;
    $("#activeBadge").hidden = !active; $("#activeBadge").textContent = active;
    document.body.classList.toggle("busy", active > 0);
  }

  function patchJob(j) {
    const el = $(`.job[data-id="${CSS.escape(j.id)}"]`, $("#jobs"));
    if (!el || j.status !== "running" || j.phase === "post") { renderJobs(); return; }
    const tmp = document.createElement("div"); tmp.innerHTML = jobRow(j);
    const nu = tmp.firstElementChild; nu.classList.add("noanim"); el.replaceWith(nu);
  }

  async function onJobAction(e) {
    const b = e.target.closest("[data-act]"); if (!b) return;
    const row = b.closest(".job"), id = row.dataset.id;
    const act = b.dataset.act;
    if (act === "cancel") api.cancel_job(id);
    if (act === "open") api.open_path(row.dataset.file);
    if (act === "reveal") api.reveal(row.dataset.file || row.dataset.folder);
    if (act === "retry") { $("#url").value = row.dataset.url; show("download"); analyze(row.dataset.url); }
  }
  $("#jobs").addEventListener("click", onJobAction);
  $("#lib").addEventListener("click", onJobAction);

  window.VS = {
    onEvent(kind, d) {
      if (kind === "job") {
        const prev = S.jobs.get(d.id) || {};
        const j = { ...prev, ...d, thumb: prev.thumb || d.thumb_url };
        if (d.status !== "running") j.phase = null;
        S.jobs.set(d.id, j);
        if (d.status === "done") { toast(`Saved: ${d.title}`, "ok"); S.history.unshift(j); }
        if (d.status === "failed") { toast(`Failed: ${d.error || d.title}`, "bad"); S.history.unshift(j); }
        renderJobs();
      } else if (kind === "progress") {
        const j = S.jobs.get(d.id); if (!j) return;
        Object.assign(j, { percent: d.percent, speed: d.speed, eta: d.eta, index: d.index, count: Math.max(j.count || 1, d.count || 1), title: d.title || j.title,
                           phase: d.status === "finished" ? "post" : "dl", thumb: j.thumb || d.thumbnail });
        patchJob(j);
      }
    },
  };

  /* ------------------------------------------------------------ library */
  function renderLibrary() {
    const q = $("#libSearch").value.trim().toLowerCase();
    const items = S.history.filter((h) => !q || (h.title || "").toLowerCase().includes(q));
    $("#lib").innerHTML = items.length ? items.map((h) => jobRow({ ...h, thumb: h.thumb || h.thumb_url }, true)).join("")
      : `<div class="empty">${I.reel}<b>${q ? "Nothing matches" : "Your library is empty"}</b><span>${q ? "Try another word." : "Finished downloads show up here."}</span></div>`;
  }
  $("#libSearch").addEventListener("input", renderLibrary);
  $("#clearHist").addEventListener("click", async () => { await api.clear_history(); S.history = []; renderLibrary(); toast("Library cleared"); });

  /* ------------------------------------------------------------ settings */
  function seg(el, opts, cur, onPick) {
    el.innerHTML = opts.map(([v, l]) => `<button data-v="${esc(v)}" class="${String(v) === String(cur) ? "on" : ""}">${esc(l)}</button>`).join("");
    el.onclick = (e) => { const b = e.target.closest("button"); if (!b) return; $$("button", el).forEach((x) => x.classList.toggle("on", x === b)); onPick(b.dataset.v); };
  }
  async function save(patch) { S.settings = await api.set_settings(patch); }
  function renderSettings(boot) {
    const s = S.settings;
    $("#setFolder").textContent = s.folder;
    seg($("#setQuality"), QUAL.map((q) => [q.k, q.label]), s.quality, (v) => { save({ quality: v }); S.quality = v; });
    seg($("#setKbps"), KBPS.map((k) => [k, `${k} kbps`]), s.audio_kbps, (v) => { save({ audio_kbps: +v }); S.kbps = +v; });
    seg($("#setConc"), [[1, "One"], [2, "Two"], [3, "Three"]], s.concurrent, (v) => save({ concurrent: +v }));
    seg($("#setTheme"), [["system", "System"], ["dark", "Dark"], ["light", "Light"]], s.theme, async (v) => { await save({ theme: v }); applyTheme(); });
    $("#setSubs").checked = !!s.subtitles; $("#setThumb").checked = !!s.thumbnail; $("#setClip").checked = !!s.watch_clipboard;
    $("#setLangs").innerHTML = LANGS.map((l) => `<button class="lang ${(s.sub_langs || []).includes(l) ? "on" : ""}" data-l="${l}">${l.toUpperCase()}</button>`).join("");
    if (boot) {
      $("#engineInfo").textContent = `yt-dlp ${boot.engine} · ffmpeg ${boot.tools.ffmpeg ? "✓" : "✗"} · deno ${boot.tools.deno ? "✓" : "✗"}`;
      $("#engineMini").textContent = boot.engine.slice(2);
      $("#engineDot").classList.toggle("warn", !(boot.tools.ffmpeg && boot.tools.deno));
    }
  }
  $("#setLangs").addEventListener("click", (e) => { const b = e.target.closest("[data-l]"); if (!b) return; b.classList.toggle("on"); const langs = $$(".lang.on", $("#setLangs")).map((x) => x.dataset.l); S.langs = langs; save({ sub_langs: langs }); });
  $("#setSubs").addEventListener("change", (e) => { save({ subtitles: e.target.checked }); S.subs = e.target.checked; });
  $("#setThumb").addEventListener("change", (e) => { save({ thumbnail: e.target.checked }); S.thumb = e.target.checked; });
  $("#setClip").addEventListener("change", (e) => save({ watch_clipboard: e.target.checked }));
  $("#setFolderBtn").addEventListener("click", async () => { const f = await api.pick_folder(); if (f) { S.settings.folder = f; $("#setFolder").textContent = f; } });
  $("#licBtn").addEventListener("click", () => api.open_licenses());
  $("#updBtn").addEventListener("click", async () => {
    const b = $("#updBtn"); b.classList.add("loading"); b.disabled = true;
    const r = await api.update_engine(); b.classList.remove("loading"); b.disabled = false;
    if (!r.ok) toast("Update failed: " + r.error, "bad");
    else if (r.changed) toast(`Engine ${r.version} installed — restart VidSaver to use it.`, "ok");
    else toast(`Already on the newest engine (${r.version}).`);
  });

  /* ------------------------------------------------------------ input: paste, clipboard, drag & drop, keys */
  $("#urlForm").addEventListener("submit", (e) => { e.preventDefault(); analyze(); });
  $("#pasteBtn").addEventListener("click", async () => { const t = await api.clipboard(); if (isUrl(t)) analyze(t); else toast("No link on the clipboard.", "bad"); });
  $("#playlist").addEventListener("change", () => { if (S.info && S.url) analyze(S.url); });
  async function checkClipboard() {
    if (!S.settings.watch_clipboard || S.analyzing) return;
    const t = await api.clipboard();
    if (isUrl(t) && t !== S.lastClip && t !== S.url) {
      S.lastClip = t;
      const c = $("#clipChip"); c.hidden = false;
      c.innerHTML = `${I.link}<b>Link on your clipboard</b><span class="mono">${esc(t)}</span><span>Analyze →</span>`;
      c.onclick = () => analyze(t);
    }
  }
  window.addEventListener("focus", checkClipboard);
  document.addEventListener("keydown", (e) => {
    if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "v" && document.activeElement?.tagName !== "INPUT") {
      e.preventDefault(); api.clipboard().then((t) => { if (isUrl(t)) { show("download"); analyze(t); } });
    }
  });
  let dragDepth = 0;
  window.addEventListener("dragenter", (e) => { e.preventDefault(); dragDepth++; $("#drop").hidden = false; });
  window.addEventListener("dragleave", () => { if (--dragDepth <= 0) { dragDepth = 0; $("#drop").hidden = true; } });
  window.addEventListener("dragover", (e) => e.preventDefault());
  window.addEventListener("drop", (e) => {
    e.preventDefault(); dragDepth = 0; $("#drop").hidden = true;
    const t = (e.dataTransfer.getData("text/uri-list") || e.dataTransfer.getData("text/plain") || "").split("\n")[0].trim();
    if (isUrl(t)) { show("download"); analyze(t); } else toast("Drop a link (not a file).", "bad");
  });
  if (!/Mac/i.test(navigator.platform)) $("#kbdMod").textContent = "Ctrl";

  /* ------------------------------------------------------------ boot */
  async function boot() {
    const b = await api.boot();
    S.settings = b.settings; S.history = b.history || [];
    S.quality = String(b.settings.quality || "1080"); S.kbps = +b.settings.audio_kbps || 192;
    S.subs = !!b.settings.subtitles; S.thumb = !!b.settings.thumbnail; S.langs = b.settings.sub_langs || ["en"];
    applyTheme(); renderSettings(b); renderJobs();
    setTimeout(checkClipboard, 400);
  }

  function mockApi() {
    const info = { title: "Big Buck Bunny 60fps 4K — Official Blender Foundation Short Film", uploader: "Blender", duration: 635, views: 23612114,
      upload_date: "20141110", thumbnail: "https://i.ytimg.com/vi/aqz-KE-bpKQ/maxresdefault.jpg", is_playlist: false, max_height: 2160, count: 1,
      sizes: { best: 743e6, 2160: 743e6, 1440: 343e6, 1080: 288e6, 720: 181e6, 480: 59e6, 360: 28e6, mp3: 15e6 } };
    const settings = { folder: "/Users/you/Downloads/VidSaver", theme: new URLSearchParams(location.search).get("theme") || "dark", quality: "1080", audio_kbps: 192,
      subtitles: false, sub_langs: ["en", "hi"], thumbnail: false, concurrent: 2, watch_clipboard: false };
    return {
      boot: async () => ({ settings, history: [{ id: "h1", title: "Sintel — Open Movie by Blender Foundation", quality: "720", status: "done", size: 181e6, finished: Date.now() / 1000 - 5400, files: ["/x/Sintel.mp4"], thumb: "https://i.ytimg.com/vi/eRsGyueVLvQ/hqdefault.jpg" },
        { id: "h2", title: "Tears of Steel", quality: "mp3", audio_kbps: 320, status: "done", size: 14e6, finished: Date.now() / 1000 - 90000, files: ["/x/t.mp3"], thumb: "https://i.ytimg.com/vi/R6MlUcmOul8/hqdefault.jpg" }],
        engine: "2026.11.23", platform: "darwin", tools: { ffmpeg: true, deno: true } }),
      analyze: async () => { await new Promise((r) => setTimeout(r, 300)); return { ok: true, info }; },
      start: async (req) => { const id = "j" + Math.random().toString(16).slice(2, 8); VS.onEvent("job", { id, title: req.title, status: "running", quality: req.quality, audio_kbps: req.audio_kbps, created: Date.now() / 1000, thumb_url: req.thumb_url, count: 1, files: [] });
        let p = 0; const t = setInterval(() => { p += 9; VS.onEvent("progress", { id, status: "downloading", percent: Math.min(p, 100), speed: 4.2e6, eta: Math.max(0, (100 - p) / 9), index: 1, count: 1 }); if (p >= 100) { clearInterval(t); VS.onEvent("job", { id, status: "done", size: 288e6, finished: Date.now() / 1000, files: ["/x/a.mp4"] }); } }, 400); return id; },
      cancel_job: async () => {}, set_settings: async (p) => Object.assign(settings, p), pick_folder: async () => null, clipboard: async () => "",
      open_path: async () => {}, reveal: async () => {}, open_licenses: async () => {}, update_engine: async () => ({ ok: true, changed: false, version: "2026.11.23" }), clear_history: async () => {},
    };
  }

  const params = new URLSearchParams(location.search);
  if (window.pywebview?.api) { api = window.pywebview.api; boot(); }
  else if (params.has("mock")) { api = mockApi(); boot().then(() => { if (params.has("demo")) { $("#url").value = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"; analyze().then(() => { if (params.get("demo") === "dl") startDownload(); }); } }); }
  else window.addEventListener("pywebviewready", () => { api = window.pywebview.api; boot(); });
})();
