// Small helpers shared by every page.

function escapeHtml(text) {
    return String(text ?? "").replace(/[&<>"']/g, c => ({
        "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
    }[c]));
}

function postForm(url, data) {
    return fetch(url, { method: "POST", body: new URLSearchParams(data) });
}

function posterUrl(path, size = "w342") {
    return path ? `https://image.tmdb.org/t/p/${size}${path}` : null;
}

function yearOf(movie) {
    return movie.release_date ? movie.release_date.substring(0, 4) : "—";
}

function ratingOf(movie) {
    return movie.vote_average ? movie.vote_average.toFixed(1) : "–";
}


/* Live search box with a dropdown of the top 5 matches.
   Enter goes to the full results page. Used on the home and search pages. */
function setupSearchBox({ showSuggestions = true, onEnter = null } = {}) {

    const input = document.getElementById("searchBar");
    const results = document.getElementById("searchResults");
    const clear = document.getElementById("clearSearch");
    if (!input) return;

    let timer = null;
    let latest = 0;

    function hide() {
        results.innerHTML = "";
        results.classList.remove("open");
    }

    function updateClear() {
        clear.hidden = input.value.trim() === "";
    }

    async function search(term) {
        const mine = ++latest;
        results.innerHTML = `<p class="search-message">Looking…</p>`;
        results.classList.add("open");

        try {
            const res = await fetch(`/api/movies/search?query=${encodeURIComponent(term)}`);
            if (!res.ok) throw new Error(`status ${res.status}`);
            const data = await res.json();
            if (mine !== latest) return;    // an older request finished late, ignore it
            render(data.results || []);
        } catch (error) {
            console.error("Live search failed:", error);
            if (mine === latest) {
                results.innerHTML = `<p class="search-message">Search isn't working right now. Try again in a bit.</p>`;
            }
        }
    }

    function render(movies) {
        if (!movies.length) {
            results.innerHTML = `<p class="search-message">Nothing found. Check the spelling?</p>`;
            return;
        }

        const top = movies
            .slice()
            .sort((a, b) => (b.popularity || 0) - (a.popularity || 0))
            .slice(0, 5);

        results.innerHTML = top.map(m => {
            const img = posterUrl(m.poster_path, "w92");
            return `
                <a class="suggestion" href="/movie/${Number(m.id)}">
                    ${img ? `<img src="${img}" alt="" loading="lazy">` : `<span class="no-poster small">no poster</span>`}
                    <span class="suggestion-info">
                        <span class="suggestion-title">${escapeHtml(m.title)}</span>
                        <span class="mono">${yearOf(m)} · ★ ${ratingOf(m)}</span>
                    </span>
                </a>`;
        }).join("") + `
            <a class="suggestion-all" href="/search?query=${encodeURIComponent(input.value.trim())}">
                See all results for “${escapeHtml(input.value.trim())}” →
            </a>`;
    }

    input.addEventListener("input", () => {
        updateClear();
        clearTimeout(timer);
        const term = input.value.trim();
        if (!term || !showSuggestions) {
            hide();
            return;
        }
        timer = setTimeout(() => search(term), 300);
    });

    input.addEventListener("keydown", e => {
        if (e.key === "Escape") {
            hide();
        }
        if (e.key === "Enter" && onEnter) {
            onEnter(input.value.trim());
        } else if (e.key === "Enter" && input.value.trim()) {
            window.location.href = `/search?query=${encodeURIComponent(input.value.trim())}`;
        }
    });

    clear.addEventListener("click", () => {
        input.value = "";
        hide();
        updateClear();
        input.focus();
    });

    // Clicking somewhere else closes the dropdown.
    document.addEventListener("click", e => {
        if (!e.target.closest(".search-container")) hide();
    });

    updateClear();
}


/* Cast a monthly-pick vote. Returns true if it worked. */
async function voteForMonthlyPick(movie) {
    const res = await postForm("/api/monthly-pick/vote", {
        movieId: movie.id,
        title: movie.title,
        posterPath: movie.poster_path || ""
    });
    if (res.status === 401) {
        window.location.href = "/login";
        return false;
    }
    return res.ok;
}
