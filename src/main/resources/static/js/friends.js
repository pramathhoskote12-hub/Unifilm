// Friend buttons. Two kinds:
//  - <div class="friend-box" data-username data-state>: the box on a profile, redrawn after each click.
//  - <button data-friend-action data-username>: one-off buttons on the Friends page (page reloads after).

async function friendAction(action, username) {
    const res = await fetch(`/api/friends/${action}`, {
        method: "POST",
        body: new URLSearchParams({ username })
    });
    let data = {};
    try { data = await res.json(); } catch (e) { /* not JSON */ }
    if (res.status === 401) {
        location.href = "/login";
        return null;
    }
    if (!res.ok) throw new Error(data.error || "That didn't work. Try again.");
    return data.state;
}

function confirmUnfriend(name) {
    return confirmDialog({
        title: `Unfriend ${name}?`,
        message: "Their picks will stop showing up for you. You can send a new request any time.",
        confirmLabel: "Unfriend"
    });
}

function drawFriendBox(box) {
    const state = box.dataset.state;
    const name = escapeHtml(box.dataset.username);
    const views = {
        none: `<button type="button" class="button primary" data-act="request">+ Add friend</button>`,
        outgoing: `<span class="friend-note">Request sent</span>
                   <button type="button" class="link-button" data-act="cancel">Cancel</button>`,
        incoming: `<span class="friend-note">${name} wants to be friends</span>
                    <button type="button" class="button primary" data-act="accept">Accept</button>
                    <button type="button" class="link-button" data-act="decline">Decline</button>`,
        friends: `<span class="friend-note friends-yes">✓ Friends</span>
                  <button type="button" class="link-button" data-act="remove">Unfriend</button>`,
        guest: `<a class="button" href="/login">Log in to add friends</a>`
    };
    box.innerHTML = (views[state] || "") + `<span class="friend-error" role="status"></span>`;
}

document.querySelectorAll(".friend-box").forEach(box => {
    drawFriendBox(box);
    box.addEventListener("click", async event => {
        const btn = event.target.closest("[data-act]");
        if (!btn) return;
        const act = btn.dataset.act;
        if (act === "remove" && !(await confirmUnfriend(box.dataset.username))) return;
        btn.disabled = true;
        try {
            const state = await friendAction(act, box.dataset.username);
            if (state) {
                box.dataset.state = state;
                drawFriendBox(box);
            }
        } catch (e) {
            btn.disabled = false;
            box.querySelector(".friend-error").textContent = e.message;
        }
    });
});

document.querySelectorAll("[data-friend-action]").forEach(btn => {
    btn.addEventListener("click", async () => {
        const act = btn.dataset.friendAction;
        if (act === "remove" && !(await confirmUnfriend(btn.dataset.username))) return;
        btn.disabled = true;
        try {
            if (await friendAction(act, btn.dataset.username)) location.reload();
        } catch (e) {
            btn.disabled = false;
            noticeDialog(e.message);
        }
    });
});

// "Add a friend by username" form on the Friends page.
const addForm = document.getElementById("addFriendForm");
if (addForm) {
    addForm.addEventListener("submit", async event => {
        event.preventDefault();
        const input = addForm.querySelector("input");
        const note = document.getElementById("addFriendNote");
        const name = input.value.trim().replace(/^@/, "");
        if (!name) return;
        note.textContent = "Sending…";
        try {
            const state = await friendAction("request", name);
            if (!state) return;
            note.textContent = state === "friends" ? `You and ${name} are now friends.`
                : state === "outgoing" ? `Request sent to ${name}.` : "";
            setTimeout(() => location.reload(), 700);
        } catch (e) {
            note.textContent = e.message;
        }
    });
}
