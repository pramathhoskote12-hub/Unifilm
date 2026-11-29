// Profile sidebar: opens from the avatar in the top bar.
(function () {

    const avatar = document.getElementById("navAvatar");
    const drawer = document.getElementById("sideDrawer");
    const scrim = document.getElementById("drawerScrim");
    const close = document.getElementById("drawerClose");

    if (!avatar || !drawer) return;

    function setOpen(open) {
        drawer.classList.toggle("open", open);
        drawer.setAttribute("aria-hidden", String(!open));
        drawer.inert = !open;   // keeps Tab from wandering into the hidden menu
        avatar.setAttribute("aria-expanded", String(open));
        scrim.hidden = !open;
        document.body.classList.toggle("drawer-locked", open);
        if (open) {
            close.focus();
        } else {
            avatar.focus();
        }
    }

    avatar.addEventListener("click", () => setOpen(!drawer.classList.contains("open")));
    close.addEventListener("click", () => setOpen(false));
    scrim.addEventListener("click", () => setOpen(false));

    document.addEventListener("keydown", e => {
        if (e.key === "Escape" && drawer.classList.contains("open")) {
            setOpen(false);
        }
    });

    // Close after following an in-page link (e.g. My list on your own profile).
    drawer.querySelectorAll("a").forEach(a =>
        a.addEventListener("click", () => setOpen(false)));

})();
