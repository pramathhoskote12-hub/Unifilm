// Search + browse page.
//
// With search text: TMDB's title search, filtered and sorted here in the browser
// (TMDB's search can only filter by year).
// Without search text: TMDB's "discover", which filters and sorts on their side.
// Genre links on movie pages land here as /search?genre=53.

const input = document.getElementById("searchBar");
const list = document.getElementById("fullResults");
const moreButton = document.getElementById("loadMore");
const form = document.getElementById("filters");

const fields = {
    genre: document.getElementById("fGenre"),
    from: document.getElementById("fFrom"),
    to: document.getElementById("fTo"),
    rating: document.getElementById("fRating"),
    sort: document.getElementById("fSort")
};

let genreNames = {};      // id -> name
let state = {};           // what's on screen now
let page = 0;
let totalPages = 1;
let loaded = [];          // movies fetched so far (search mode keeps them to re-filter)
let busy = false;


/* ---------- reading / writing the URL ---------- */

function readUrl() {
    const p = new URLSearchParams(window.location.search);
    return {
        query: (p.get("query") || "").trim(),
        genre: p.get("genre") || "",
        from: p.get("from") || "",
        to: p.get("to") || "",
        rating: p.get("rating") || "",
        sort: p.get("sort") || ""
    };
}

function writeUrl(s) {
    const p = new URLSearchParams();
    for (const [k, v] of Object.entries(s)) if (v) p.set(k, v);
    const qs = p.toString();
    history.replaceState(null, "", qs ? `/search?${qs}` : "/search");
}

function fillForm(s) {
    input.value = s.query;
    for (const k of Object.keys(fields)) fields[k].value = s[k];
}

function readForm() {
    return {
        query: input.value.trim(),
        genre: fields.genre.value,
        from: fields.from.value.trim(),
        to: fields.to.value.trim(),
        rating: fields.rating.value,
        sort: fields.sort.value
    };
}


/* ---------- titles ---------- */

function describe(s) {
    const kicker = document.getElementById("searchKicker");
    const title = document.getElementById("searchTitle");
    const genre = s.genre && genreNames[s.genre];

    if (s.query) {
        kicker.textContent = genre ? `${genre} results for` : "Results for";
        title.textContent = `“${s.query}”`;
        document.title = `${s.query} · UniFilm search`;
    } else {
        kicker.textContent = "Browse";
        title.textContent = genre ? `${genre} films` : "All films";
        document.title = `${genre ? genre + " films" : "Browse films"} · UniFilm`;
    }
}


/* ---------- loading ---------- */

function start(s) {
    state = s;
    page = 0;
    totalPages = 1;
    loaded = [];
    writeUrl(s);
    describe(s);
    list.innerHTML = `<li class="search-message">Loading…</li>`;
    loadNext();
}

async function loadNext() {
    if (busy || page >= totalPages) return;
    busy = true;
    moreButton.disabled = true;

    try {
        // In search mode, keep fetching pages until there's enough to show after filtering.
        let added = 0;
        do {
            const data = await fetchPage(page + 1);
            page = data.page || page + 1;
            totalPages = Math.min(data.total_pages || 1, 50);
            const fresh = data.results || [];
            loaded.push(...fresh);
            added += state.query ? fresh.filter(passes).length : fresh.length;
        } while (state.query && added < 10 && page < totalPages && page < 6);

        render();
    } catch (error) {
        console.error(error);
        list.innerHTML = `<li class="search-message">The movie database didn't answer. <button type="button" class="link-button" onclick="start(state)">Try again</button></li>`;
    } finally {
        busy = false;
        moreButton.disabled = false;
    }
}

async function fetchPage(n) {
    const s = state;
    let url;
    if (s.query) {
        const oneYear = s.from && s.from === s.to ? `&year=${encodeURIComponent(s.from)}` : "";
        url = `/api/movies/search/page?query=${encodeURIComponent(s.query)}${oneYear}&page=${n}`;
    } else {
        const p = new URLSearchParams({ page: n, sort: s.sort || "popularity.desc" });
        if (s.genre) p.set("genre", s.genre);
        if (s.from) p.set("yearFrom", s.from);
        if (s.to) p.set("yearTo", s.to);
        if (s.rating) p.set("minRating", s.rating);
        url = `/api/movies/discover?${p}`;
    }
    const res = await fetch(url);
    if (!res.ok) throw new Error(`status ${res.status}`);
    return res.json();
}


/* ---------- filtering (search mode) + drawing ---------- */

function yearNumber(m) {
    return m.release_date ? Number(m.release_date.substring(0, 4)) : null;
}

function passes(m) {
    const s = state;
    const y = yearNumber(m);
    if (s.genre && !(m.genre_ids || []).includes(Number(s.genre))) return false;
    if (s.from && (!y || y < Number(s.from))) return false;
    if (s.to && (!y || y > Number(s.to))) return false;
    if (s.rating && (m.vote_average || 0) < Number(s.rating)) return false;
    return true;
}

const SORTERS = {
    "vote_average.desc": (a, b) => (b.vote_average || 0) - (a.vote_average || 0),
    "primary_release_date.desc": (a, b) => (b.release_date || "").localeCompare(a.release_date || ""),
    "primary_release_date.asc": (a, b) => (a.release_date || "9999").localeCompare(b.release_date || "9999"),
    "title.asc": (a, b) => (a.title || "").localeCompare(b.title || "")
};

function render() {
    let movies = loaded;
    if (state.query) {
        movies = loaded.filter(passes);
        if (SORTERS[state.sort]) movies = movies.slice().sort(SORTERS[state.sort]);
    }
    // TMDB sometimes repeats a movie across pages.
    const seen = new Set();
    movies = movies.filter(m => !seen.has(m.id) && seen.add(m.id));

    if (!movies.length) {
        list.innerHTML = `<li class="search-message">${
            state.query ? "Nothing matches that with these filters. Try loosening them." : "No films match these filters."
        }</li>`;
    } else {
        list.innerHTML = movies.map(m => {
            const img = posterUrl(m.poster_path, "w185");
            const genres = (m.genre_ids || []).map(id => genreNames[id]).filter(Boolean).slice(0, 3);
            return `
                <li>
                    <a class="result" href="/movie/${Number(m.id)}">
                        ${img ? `<img src="${img}" alt="" loading="lazy">` : `<span class="no-poster">no poster</span>`}
                        <span class="result-info">
                            <span class="result-title">${escapeHtml(m.title)}</span>
                            <span class="mono result-meta">${yearOf(m)} · ★ ${ratingOf(m)}${genres.length ? " · " + genres.map(escapeHtml).join(", ") : ""}</span>
                            <span class="result-overview">${escapeHtml(m.overview || "No summary on TMDB yet.")}</span>
                        </span>
                    </a>
                </li>`;
        }).join("");
    }

    moreButton.hidden = page >= totalPages;
}


/* ---------- wiring ---------- */

let filterTimer = null;

form.addEventListener("change", () => start(readForm()));
form.addEventListener("submit", e => {
    e.preventDefault();
    start(readForm());
});
// Typing a year: wait until they stop before reloading.
[fields.from, fields.to].forEach(f => f.addEventListener("input", () => {
    clearTimeout(filterTimer);
    filterTimer = setTimeout(() => start(readForm()), 700);
}));

document.getElementById("fReset").addEventListener("click", () => {
    const query = input.value.trim();
    fillForm({ query, genre: "", from: "", to: "", rating: "", sort: "" });
    start(readForm());
});

moreButton.addEventListener("click", loadNext);

setupSearchBox({ showSuggestions: false, onEnter: () => start(readForm()) });
document.getElementById("clearSearch").addEventListener("click", () => start(readForm()));


async function init() {
    try {
        const data = await (await fetch("/api/movies/genres")).json();
        for (const g of data.genres || []) {
            genreNames[g.id] = g.name;
            fields.genre.insertAdjacentHTML("beforeend", `<option value="${Number(g.id)}">${escapeHtml(g.name)}</option>`);
        }
    } catch (error) {
        console.error("Could not load genres:", error);
    }

    const s = readUrl();
    fillForm(s);
    start(s);
}

init();
