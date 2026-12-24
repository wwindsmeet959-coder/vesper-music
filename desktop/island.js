const island = document.querySelector("#island");
const image = document.querySelector("#artwork");
const title = document.querySelector("#title");
const artist = document.querySelector("#artist");
const lyricText = document.querySelector("#lyricText");
const play = document.querySelector("#play");
let expanded = false;

function setExpanded(value) {
  expanded = !!value;
  island.classList.toggle("expanded", expanded);
  document.querySelector("#expand").setAttribute("aria-label", expanded ? "Collapse player" : "Expand player");
  window.vesperIsland.setExpanded(expanded);
}

window.vesperIsland.onState((state) => {
  const root = document.documentElement;
  root.style.setProperty("--island-accent", state.accent || "#087cff");
  root.style.setProperty("--island-accent-secondary", state.accentSecondary || "#00a5ff");
  title.textContent = state.title || "Nothing playing";
  artist.textContent = state.artist || "Vesper";
  lyricText.textContent = state.lyric || "Lyrics unavailable";
  play.textContent = state.playing ? "Ⅱ" : "▶";
  play.setAttribute("aria-label", state.playing ? "Pause" : "Play");
  if (state.artwork && image.src !== state.artwork) {
    image.onload = () => { image.style.display = "block"; document.querySelector("#coverFallback").style.display = "none"; };
    image.onerror = () => { image.style.display = "none"; document.querySelector("#coverFallback").style.display = "grid"; };
    image.src = state.artwork;
  } else if (!state.artwork) {
    image.removeAttribute("src");
    image.style.display = "none";
    document.querySelector("#coverFallback").style.display = "grid";
  }
});

document.querySelector("#expand").addEventListener("click", () => setExpanded(!expanded));
document.querySelector("#openPlayer").addEventListener("click", () => window.vesperIsland.command("open"));
document.querySelector("#openPlayerFromTrack").addEventListener("click", () => window.vesperIsland.command("open"));
document.querySelectorAll("[data-command]").forEach((button) => button.addEventListener("click", () => window.vesperIsland.command(button.dataset.command)));
document.querySelector("#lyrics").addEventListener("click", () => window.vesperIsland.command("lyrics"));
island.addEventListener("dblclick", (event) => {
  if (event.target.closest("button")) return;
  setExpanded(!expanded);
});
document.addEventListener("keydown", (event) => {
  if (event.key === "Escape" && expanded) setExpanded(false);
});
