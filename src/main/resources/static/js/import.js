// "Bring your list" page: send the file or username, then poll the server for progress.

const result = document.getElementById("result");
const forms = document.querySelectorAll(".source-part");
let polling = null;

const ENDPOINTS = {
    lbFileForm: "/api/import/letterboxd/file",
    lbUserForm: "/api/import/letterboxd/user",
    malFileForm: "/api/import/mal/file",
    malUserForm: "/api/import/mal/user"
};

// Show the chosen file's name on the "Choose file" button.
document.querySelectorAll(".file-pick input").forEach(input =>
    input.addEventListener("change", () => {
        input.nextElementSibling.textContent = input.files[0] ? input.files[0].name : "Choose a file…";
    }));

forms.forEach(form =>
    form.addEventListener("submit", async event => {
        event.preventDefault();
        if (polling) return;   // one import at a time

        const body = new FormData(form);   // before disabling: disabled fields aren't sent
        setBusy(true);
        showStart(form);

        try {
            const res = await fetch(ENDPOINTS[form.id], { method: "POST", body });
            if (res.status === 401) {
                window.location.href = "/login";
                return;
            }
            const data = await res.json();
            if (!res.ok) throw new Error(data.error || "Couldn't start the import.");
            poll(data.jobId);
        } catch (error) {
            showFailure(error.message);
            setBusy(false);
        }
    }));

function setBusy(busy) {
    forms.forEach(f => f.querySelectorAll("button, input").forEach(el => el.disabled = busy));
}

function showStart(form) {
    result.hidden = false;
    result.classList.remove("failed");
    document.getElementById("resultTitle").textContent = "Reading your list…";
    document.getElementById("meterFill").style.width = "0%";
    document.getElementById("resultCount").textContent = "";
    document.getElementById("resultFacts").innerHTML = "";
    document.getElementById("notFoundBox").hidden = true;
    document.getElementById("resultActions").hidden = true;
    result.scrollIntoView({ behavior: "smooth", block: "start" });
}

function poll(jobId) {
    polling = setInterval(async () => {
        try {
            const res = await fetch(`/api/import/jobs/${jobId}`);
            if (!res.ok) throw new Error("Lost track of the import. Check your list to see what came through.");
            const job = await res.json();
            render(job);
            if (job.state !== "running") stop();
        } catch (error) {
            showFailure(error.message);
            stop();
        }
    }, 1000);
}

function stop() {
    clearInterval(polling);
    polling = null;
    setBusy(false);
}

function render(job) {
    const pct = job.total ? Math.round(job.done / job.total * 100) : 0;
    document.getElementById("meterFill").style.width = `${job.state === "done" ? 100 : pct}%`;

    if (job.state === "failed") {
        showFailure(job.message);
        return;
    }

    document.getElementById("resultTitle").textContent =
        job.state === "done" ? "Done." : job.total ? `Matching movies from ${job.source}…` : "Reading your list…";
    document.getElementById("resultCount").textContent =
        job.total ? `${job.done} of ${job.total} checked` : "";

    const facts = [];
    facts.push(`<li><b>${job.added}</b> added to your list</li>`);
    if (job.alreadyOnList) facts.push(`<li><b>${job.alreadyOnList}</b> were already on it, left as they were</li>`);
    if (job.skippedNotMovies) facts.push(`<li><b>${job.skippedNotMovies}</b> skipped because they aren't movies</li>`);
    if (job.notFound.length) facts.push(`<li><b>${job.notFound.length}</b> couldn't be matched on TMDB</li>`);
    if (job.message) facts.push(`<li>${escapeHtml(job.message)}</li>`);
    document.getElementById("resultFacts").innerHTML = facts.join("");

    const box = document.getElementById("notFoundBox");
    box.hidden = job.notFound.length === 0;
    document.getElementById("notFoundSummary").textContent =
        `Titles we couldn't match (${job.notFound.length})`;
    document.getElementById("notFoundList").innerHTML =
        job.notFound.map(t => `<li><a href="/search?query=${encodeURIComponent(t.replace(/ \(\d{4}\)$/, ""))}">${escapeHtml(t)}</a></li>`).join("");

    if (job.state === "done") {
        document.getElementById("profileLink").href = job.profileUrl;
        document.getElementById("resultActions").hidden = job.added === 0 && job.alreadyOnList === 0;
    }
}

function showFailure(message) {
    result.hidden = false;
    result.classList.add("failed");
    document.getElementById("resultTitle").textContent = "That didn't work.";
    document.getElementById("resultCount").textContent = "";
    document.getElementById("resultFacts").innerHTML = `<li>${escapeHtml(message || "Something went wrong.")}</li>`;
}
