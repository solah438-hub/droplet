export default {
  fetch(request, env) {
    const { pathname } = new URL(request.url);
    if (request.method === "GET" && ["/connection-check", "/connection-check/", "/connection-check/check.js"].includes(pathname)) {
      return env.ASSETS.fetch(request);
    }
    if (request.method === "GET" && ["/connection-check", "/connection-check/", "/connection-check/check.js"].includes(pathname)) {
      return env.ASSETS.fetch(request);
    }
    if ((pathname === "/health" && request.method === "GET") ||
        (request.method === "GET" && /^\/v1\/rooms\/[a-f0-9]{32}\/(host|phone)$/.test(pathname)) ||
        (request.method === "POST" && /^\/v1\/enrollments\/[a-f0-9]{32}$/.test(pathname)) ||
        (/^\/v1\/rooms\/[a-f0-9]{32}\/http(?:\/[a-f0-9]{32})?$/.test(pathname) &&
          ["GET", "POST", "DELETE"].includes(request.method))) {
      return env.RELAY.fetch(request);
    }
    return new Response("Not found", { status: 404 });
  }
};
