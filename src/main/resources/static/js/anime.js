// Anime page: search MyAnimeList, add results to my list, and edit my list in place.

const ANIME_STATUSES = [
    ["WATCHING", "Watching"],
    ["COMPLETED", "Completed"],
    ["ON_HOLD", "On Hold"],
    ["DROPPED", "Dropped"],
    ["PLAN_TO_WATCH", "Plan to Watch"]
];

async function saveAnime(data) {
    const res = await fetch("/api/anime/save", { method: "POST", body: new URLSearchParams(data) });
    if (res.status === 401) {
        location.href = "/login";
        return null;
    }
    const body = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(body.error || "Couldn't save that. Try again.");
    return body;
}


/* ---------- SEARCH ---------- */

const form = document.getElementById("animeSearch");
const queryInput = document.getElementById("animeQuery");
const message = document.getElementById("animeMessage");
const results = document.getElementById("animeResults");
let latest = 0;

function statusOptions(selected) {
    return ANIME_STATUSES.map(([value, label]) =>
        `<option value="${value}" ${value === selected ? "selected" : ""}>${label}</option>`).join("");
}

function scoreOptions(selected) {
    let html = `<option value="0">Score –</option>`;
    for (let n = 10; n >= 1; n--) html += `<option value="${n}" ${n === selected ? "selected" : ""}>${n}</option>`;
    return html;
}

function renderResults(list) {
    if (!list.length) {
        results.innerHTML = "";
        message.textContent = "No anime found. Try another spelling, or the Japanese title.";
        return;
    }
    message.textContent = "";
    results.innerHTML = list.map(a => {
        const meta = [a.type, a.episodes ? `${a.episodes} eps` : null, a.year].filter(Boolean).join(" · ");
        const inList = a.myStatus != null;
        return `
        <article class="anime-card" data-mal="${Number(a.id)}">
            <a class="anime-cover" href="https://myanimelist.net/anime/${Number(a.id)}" target="_blank" rel="noopener">
                ${a.image ? `<img src="${escapeHtml(a.image)}" alt="${escapeHtml(a.title)}" loading="lazy">` : ""}
            </a>
            <div class="anime-body">
                <h3 class="anime-title">${escapeHtml(a.title)}</h3>
                ${a.english ? `<p class="anime-alt">${escapeHtml(a.english)}</p>` : ""}
                <p class="anime-meta mono">${escapeHtml(meta)}${a.mean ? ` · MAL ${Number(a.mean).toFixed(2)}` : ""}</p>
                ${a.genres && a.genres.length ? `<p class="anime-genres">${a.genres.slice(0, 4).map(escapeHtml).join(", ")}</p>` : ""}
                <div class="anime-add">
                    <select class="row-select js-new-status" aria-label="Status">${statusOptions(a.myStatus || "PLAN_TO_WATCH")}</select>
                    <select class="row-select js-new-score" aria-label="Score">${scoreOptions(a.myScore)}</select>
                    <button type="button" class="button ${inList ? "in-list" : "primary"} js-add">${inList ? "✓ Saved" : "+ Add"}</button>
                </div>
                <p class="anime-error" role="status"></p>
            </div>
        </article>`;
    }).join("");
}

if (form) {
    form.addEventListener("submit", async event => {
        event.preventDefault();
        const q = queryInput.value.trim();
        if (q.length < 3) {
            message.textContent = "Type at least 3 letters.";
            return;
        }
        const mine = ++latest;
        message.textContent = "Searching MyAnimeList…";
        try {
            const res = await fetch(`/api/anime/search?q=${encodeURIComponent(q)}`);
            const data = await res.json().catch(() => ({}));
            if (mine !== latest) return;
            if (!res.ok) throw new Error(data.error || "Search failed. Try again.");
            renderResults(data.results || []);
        } catch (e) {
            if (mine === latest) {
                results.innerHTML = "";
                message.textContent = e.message;
            }
        }
    });

    // ?q=... in the address bar runs a search straight away.
    const startQuery = new URLSearchParams(location.search).get("q");
    if (startQuery && !queryInput.disabled) {
        queryInput.value = startQuery;
        form.requestSubmit();
    }
}

results.addEventListener("change", event => {
    // Changing a dropdown on a saved card turns the button back into "Save".
    const card = event.target.closest(".anime-card");
    const btn = card && card.querySelector(".js-add");
    if (btn && btn.classList.contains("in-list")) {
        btn.classList.replace("in-list", "primary");
        btn.textContent = "Save";
    }
});

results.addEventListener("click", async event => {
    const btn = event.target.closest(".js-add");
    if (!btn) return;
    if (!LOGGED_IN) {
        location.href = "/login";
        return;
    }
    const card = btn.closest(".anime-card");
    const error = card.querySelector(".anime-error");
    btn.disabled = true;
    error.textContent = "";
    try {
        const out = await saveAnime({
            malId: card.dataset.mal,
            status: card.querySelector(".js-new-status").value,
            score: card.querySelector(".js-new-score").value
        });
        if (out) {
            btn.classList.replace("primary", "in-list");
            btn.textContent = "✓ Saved";
            if (out.result === "added") document.getElementById("myAnime")?.classList.add("needs-refresh");
        }
    } catch (e) {
        error.textContent = e.message;
    } finally {
        btn.disabled = false;
    }
});


/* ---------- MY LIST ---------- */

async function saveRow(row, field, value) {
    try {
        await saveAnime({ malId: row.dataset.mal, [field]: value });
        row.classList.remove("save-failed");
        row.classList.add("saved");
        setTimeout(() => row.classList.remove("saved"), 900);
        return true;
    } catch (e) {
        row.classList.add("save-failed");
        return false;
    }
}

document.querySelectorAll(".js-anime-status").forEach(sel =>
    sel.addEventListener("change", () => saveRow(sel.closest("tr"), "status", sel.value)));

document.querySelectorAll(".js-anime-score").forEach(sel =>
    sel.addEventListener("change", () => saveRow(sel.closest("tr"), "score", sel.value)));

document.querySelectorAll(".js-anime-fav").forEach(btn =>
    btn.addEventListener("click", async () => {
        const next = !btn.classList.contains("on");
        if (await saveRow(btn.closest("tr"), "favorite", next)) {
            btn.classList.toggle("on", next);
            btn.setAttribute("aria-pressed", next);
        }
    }));

document.querySelectorAll(".js-anime-remove").forEach(btn =>
    btn.addEventListener("click", async () => {
        const row = btn.closest("tr");
        const title = row.querySelector(".row-title").textContent;
        if (!(await confirmDialog({ title: `Remove ${title}?`, message: "It comes off your anime list, along with your score.", confirmLabel: "Remove" }))) return;
        const res = await fetch("/api/anime/remove", {
            method: "POST",
            body: new URLSearchParams({ malId: row.dataset.mal })
        });
        if (res.ok) row.remove();
    }));
