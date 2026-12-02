const run = document.getElementById("run");
const result = document.getElementById("result");

async function probe(label, path, options, expected, checkBody) {
  const uri = new URL(path, location.origin);
  uri.searchParams.set("check", crypto.randomUUID());
  const started = performance.now();
  const abort = new AbortController();
  const timeout = setTimeout(() => abort.abort(), 12_000);
  try {
    const response = await fetch(uri, {
      ...options, signal: abort.signal, cache: "no-store", redirect: "error", credentials: "omit"
    });
    const valid = response.status === expected && (!checkBody || await checkBody(response));
    const timing = performance.getEntriesByName(uri.href).at(-1);
    const protocol = timing?.nextHopProtocol ? ` over ${timing.nextHopProtocol}` : "";
    return `${label} — ${valid ? "reached relay" : "unexpected response"}, HTTP ${response.status}${protocol} (${Math.round(performance.now() - started)} ms)`;
  } catch {
    return `${label} — ${abort.signal.aborted ? "timed out" : "connection failed"}`;
  } finally {
    clearTimeout(timeout);
  }
}

run.addEventListener("click", async () => {
  run.disabled = true;
  result.textContent = "Checking…";
  try {
    const health = await probe("Health GET", "/health", {}, 200, async response =>
      (await response.json()).service === "droplet-relay");
    result.textContent = health + "\nOpening test session…";
    const post = await probe("Open relay POST", "/v1/rooms/" + "0".repeat(32) + "/http",
      { method: "POST", headers: { Authorization: "Bearer " + "a".repeat(43) } }, 401);
    result.textContent = health + "\n" + post;
  } finally {
    run.disabled = false;
  }
});
