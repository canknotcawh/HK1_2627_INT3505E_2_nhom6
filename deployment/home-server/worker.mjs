export default {
  async fetch(request, env) {
    const origin = new URL(request.url);
    const path = origin.pathname;
    const isDocumentation = /^\/(?:swagger-ui(?:\.html|\/|$)|v3\/api-docs(?:\/|$)|openapi(?:\/|$))/.test(path);

    if (env.DOCS_WORKER === "true") {
      if (path === "/") {
        return Response.redirect(new URL("/swagger-ui/index.html", request.url), 302);
      }
      if (!isDocumentation && !path.startsWith("/api/v1/")) {
        return new Response("Not found", { status: 404 });
      }
    } else if (isDocumentation) {
      return new Response("Not found", { status: 404 });
    }

    origin.protocol = "http:";
    origin.hostname = "localhost";
    origin.port = "8080";

    const upstream = new Request(origin, request);
    upstream.headers.delete("X-Forwarded-For");
    upstream.headers.delete("X-Real-IP");
    const clientIp = request.headers.get("CF-Connecting-IP");
    if (clientIp) {
      upstream.headers.set("X-Forwarded-For", clientIp);
    }

    return env.LMS_API.fetch(upstream, { redirect: "manual" });
  },
};
