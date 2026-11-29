// Home page: search, the trending film strip and the monthly pick vote.

setupSearchBox();


/* ---------- TRENDING FILM STRIP ---------- */

let trending = [];

async function loadTrending() {
    const list = document.getElementById("trendingList");

    try {
        const res = await fetch("/api/movies/trending");
        if (!res.ok) throw new Error(`status ${res.status}`);
        const data = await res.json();
        trending = (data.results || []).slice(0, 10);
    } catch (error) {
        console.error("Could not load trending movies:", error);
        list.innerHTML = `<li class="strip-loading">Couldn't load this week's list. Refresh to try again.</li>`;
        return;
    }

    list.innerHTML = trending.map((m, i) => {
        const img = posterUrl(m.poster_path, "w342");
        return `
            <li class="frame">
                <a class="frame-link" href="/movie/${Number(m.id)}">
                    <span class="frame-rank">${i + 1}</span>
                    ${img
                        ? `<img src="${img}" alt="Poster for ${escapeHtml(m.title)}" loading="lazy">`
                        : `<span class="no-poster">${escapeHtml(m.title)}</span>`}
                    <span class="frame-title">${escapeHtml(m.title)}</span>
                    <span class="frame-meta mono">${yearOf(m)} · ★ ${ratingOf(m)}</span>
                </a>
                <button type="button" class="frame-vote" data-index="${i}">Vote</button>
            </li>`;
    }).join("");

    list.querySelectorAll(".frame-vote").forEach(btn =>
        btn.addEventListener("click", async () => {
            if (!LOGGED_IN) {
                window.location.href = "/login";
                return;
            }
            btn.disabled = true;
            if (await voteForMonthlyPick(trending[Number(btn.dataset.index)])) {
                await loadPick();
            }
            btn.disabled = false;
        }));

    markMyVote();
}


/* ---------- MONTHLY PICK ---------- */

let myVoteId = null;

async function loadPick() {
    const podium = document.getElementById("podium");

    let data;
    try {
        const res = await fetch("/api/monthly-pick");
        if (!res.ok) throw new Error(`status ${res.status}`);
        data = await res.json();
    } catch (error) {
        console.error("Could not load the monthly pick:", error);
        podium.innerHTML = `<li class="podium-empty">Couldn't load the votes right now.</li>`;
        return;
    }

    document.getElementById("pickMonth").textContent = data.month;

    const days = data.daysLeft === 0 ? "last day to vote"
        : data.daysLeft === 1 ? "1 day left" : `${data.daysLeft} days left`;
    const votes = data.totalVotes === 1 ? "1 vote" : `${data.totalVotes} votes`;
    document.getElementById("pickFacts").textContent = `${votes} so far · ${days}`;

    const mine = document.getElementById("pickMine");
    myVoteId = data.myVote ? data.myVote.movieId : null;

    if (!data.loggedIn) {
        mine.innerHTML = `<a href="/login">Log in</a> to vote.`;
    } else if (data.myVote) {
        mine.innerHTML = `You voted for <b>${escapeHtml(data.myVote.title)}</b>.
            <button type="button" class="link-button" id="unvote">Take it back</button>`;
        document.getElementById("unvote").addEventListener("click", async () => {
            await postForm("/api/monthly-pick/unvote", {});
            loadPick();
        });
    } else {
        mine.textContent = "You haven't voted yet this month.";
    }

    if (!data.top.length) {
        podium.innerHTML = `<li class="podium-empty">No votes yet. Yours could be the first.</li>`;
    } else {
        podium.innerHTML = data.top.map((m, i) => {
            const img = posterUrl(m.posterPath, "w185");
            return `
                <li class="podium-spot place-${i + 1}">
                    <a href="/movie/${Number(m.movieId)}">
                        ${img ? `<img src="${img}" alt="" loading="lazy">` : `<span class="no-poster">${escapeHtml(m.title)}</span>`}
                    </a>
                    <span class="podium-place">${["1st", "2nd", "3rd"][i]}</span>
                    <a class="podium-title" href="/movie/${Number(m.movieId)}">${escapeHtml(m.title)}</a>
                    <span class="podium-votes mono">${m.votes} ${m.votes === 1 ? "vote" : "votes"}</span>
                </li>`;
        }).join("");
    }

    markMyVote();
}

// Show which trending poster you voted for.
function markMyVote() {
    document.querySelectorAll(".frame-vote").forEach(btn => {
        const movie = trending[Number(btn.dataset.index)];
        const isMine = movie && movie.id === myVoteId;
        btn.classList.toggle("voted", isMine);
        btn.textContent = isMine ? "✓ Your vote" : "Vote";
    });
}


loadTrending();
loadPick();
